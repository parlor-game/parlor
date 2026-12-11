from __future__ import annotations

import os
import subprocess
import sys
import time
import unittest
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[3]))
from scripts.ci import linux_worker_identity as linux  # noqa: E402

TRACKING = "github_01234567-89ab-cdef-0123-456789abcdef"


def fake_proc(root: Path, pid: int, *, uid: int, ticks: int, exe: str | None, state: str = "S",
              environ: bytes = b"") -> None:
    folder = root / str(pid)
    folder.mkdir(parents=True)
    fields = [state, "1"] + ["0"] * 17 + [str(ticks)] + ["0"] * 10
    (folder / "stat").write_text(f"{pid} (worker) " + " ".join(fields))
    (folder / "status").write_text(f"Name:\tworker\nUid:\t{uid}\t{uid}\t{uid}\t{uid}\n")
    (folder / "environ").write_bytes(environ)
    if exe is not None:
        (folder / "exe").symlink_to(exe)


class LinuxWorkerIdentityTest(unittest.TestCase):
    def backend(self, root: Path) -> linux.LinuxWorkerBackend:
        (root / "stat").write_text("cpu 0 0 0 0\nbtime 1000\n")
        backend = object.__new__(linux.LinuxWorkerBackend)
        backend.proc, backend.ticks, backend.boot = root, 100, 1000
        return backend

    def test_tracking_marker_must_be_unique_ascii(self) -> None:
        self.assertEqual(linux.parse_tracking_id(b"A=1\0RUNNER_TRACKING_ID=" + TRACKING.encode() + b"\0"), TRACKING)
        self.assertIsNone(linux.parse_tracking_id(b"A=1\0B=2\0"))
        with self.assertRaisesRegex(RuntimeError, "Ambiguous"):
            linux.parse_tracking_id(b"RUNNER_TRACKING_ID=a\0RUNNER_TRACKING_ID=b\0")
        with self.assertRaisesRegex(RuntimeError, "Invalid"):
            linux.parse_tracking_id(b"RUNNER_TRACKING_ID=\xff\0")

    def test_identity_snapshot_and_tracking_use_exact_proc_state(self) -> None:
        with TemporaryDirectory() as directory:
            root = Path(directory)
            tools = root / "tools"
            backend = self.backend(root)
            uid = os.getuid()
            fake_proc(root, 4001, uid=uid, ticks=250, exe=str(tools / "x86sim" / "bin" / "x86sim"),
                      environ=b"RUNNER_TRACKING_ID=" + TRACKING.encode() + b"\0")
            fake_proc(root, 4002, uid=uid, ticks=260, exe="/usr/bin/bash")
            fake_proc(root, 4003, uid=uid, ticks=270, exe=None)  # Kernel-thread-like: never a worker.
            fake_proc(root, 4004, uid=uid, ticks=280, exe=str(tools / "zombie"), state="Z")
            identity = backend.read(4001)
            self.assertEqual(identity.started, (1002, 500000))
            self.assertEqual(identity.token, (4001, 250))
            self.assertEqual(backend.tracking_id(identity), TRACKING)
            self.assertEqual([item.pid for item in backend.snapshot(tools, set())], [4001])
            self.assertEqual(backend.snapshot(tools, {(4001, uid, (1002, 500000))}), [])
            self.assertIsNone(backend.read(4004))
            self.assertIsNone(backend.read(4999))

    def test_foreign_owner_and_oversized_records_fail_closed(self) -> None:
        with TemporaryDirectory() as directory:
            root = Path(directory)
            backend = self.backend(root)
            fake_proc(root, 5001, uid=os.getuid() + 1, ticks=1, exe="/x")
            with self.assertRaisesRegex(RuntimeError, "another user's worker"):
                backend.read(5001)
            fake_proc(root, 5002, uid=os.getuid(), ticks=1, exe="/x",
                      environ=b"A" * (linux.MAX_ENVIRONMENT_BYTES + 1))
            with self.assertRaisesRegex(RuntimeError, "Excessive"):
                backend.tracking_id(backend.read(5002))
            with patch.object(linux, "MAX_PROCESSES", 1):
                fake_proc(root, 5003, uid=os.getuid(), ticks=1, exe="/x")
                with self.assertRaisesRegex(RuntimeError, "bounded"):
                    backend.lifetimes()

    def test_signal_refuses_a_changed_lifetime(self) -> None:
        with TemporaryDirectory() as directory:
            root = Path(directory)
            backend = self.backend(root)
            fake_proc(root, os.getpid(), uid=os.getuid(), ticks=10, exe="/x")
            stale = linux.ProcessIdentity(os.getpid(), os.getuid(), (1000, 0), "/x", (os.getpid(), 9))
            with patch.object(linux.os, "pidfd_open", return_value=os.open(os.devnull, os.O_RDONLY)), \
                    patch.object(linux.signals, "pidfd_send_signal") as send:
                with self.assertRaisesRegex(RuntimeError, "no signal authorized"):
                    backend.signal(stale, 15)
                send.assert_not_called()
            with self.assertRaisesRegex(RuntimeError, "Unsupported"):
                backend.signal(stale, 2)

    def test_unreadable_executable_fails_closed_unless_baselined(self) -> None:
        with TemporaryDirectory() as directory:
            root = Path(directory)
            backend = self.backend(root)
            fake_proc(root, 4101, uid=os.getuid(), ticks=300, exe="/usr/lib/systemd/systemd")
            real = os.readlink

            def denied(path, *args, **kwargs):
                if str(path).endswith("/4101/exe"):
                    raise PermissionError(13, "Permission denied", str(path))
                return real(path, *args, **kwargs)

            with patch.object(linux.os, "readlink", side_effect=denied):
                with self.assertRaisesRegex(RuntimeError, "Cannot attest"):
                    backend.snapshot(root / "tools", set())
                baseline = set(backend.lifetimes())
                self.assertEqual(backend.snapshot(root / "tools", baseline), [])

    @unittest.skipUnless(sys.platform.startswith("linux"), "Linux /proc and pidfd host")
    def test_live_child_is_attested_tracked_and_stopped_only_once(self) -> None:
        environment = dict(os.environ, RUNNER_TRACKING_ID=TRACKING)
        backend = linux.LinuxWorkerBackend()
        # Pre-existing same-user tasks (for example a non-dumpable `systemd --user`
        # whose /proc/<pid>/exe is EACCES) belong to the baseline, exactly as in a job.
        baseline = set(backend.lifetimes())
        child = subprocess.Popen(["sleep", "30"], env=environment)
        try:
            time.sleep(0.2)
            identity = backend.read(child.pid)
            self.assertEqual(backend.tracking_id(identity), TRACKING)
            self.assertIn(child.pid, [item.pid for item in backend.snapshot(Path(identity.command).parent, baseline)])
            self.assertTrue(backend.signal(identity, 15))
            self.assertEqual(child.wait(5), -15)
            self.assertIsNone(backend.read(child.pid))
            self.assertFalse(backend.signal(identity, 15))
        finally:
            if child.poll() is None:
                child.kill()
                child.wait()


if __name__ == "__main__":
    unittest.main()
