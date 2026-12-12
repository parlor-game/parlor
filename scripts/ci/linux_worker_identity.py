"""Read/stop attested Apple-toolchain workers on reviewed ubuntu-24.04 CI hosts.

Process ownership for the Apple-on-Linux lanes (xtool, kotlin-linux-apple, x86sim). Identity is /proc state read twice around the
executable link; a signal is delivered only through a pidfd opened for, and
re-attested as, that exact process lifetime, so a recycled PID is never signalled.
No PID/PGID kill fallback, process launch, or environment logging occurs.
"""
from __future__ import annotations

import errno
import os
import signal as signals
from pathlib import Path
from typing import NamedTuple

MAX_PROCESSES = 4096
TRACKING_KEY = b"RUNNER_TRACKING_ID="
MAX_ENVIRONMENT_BYTES = 4 * 1024 * 1024
MAX_STATUS_BYTES = 64 * 1024


class ProcessIdentity(NamedTuple):
    pid: int
    uid: int
    started: tuple[int, int]
    command: str
    token: tuple[int, ...]

    @property
    def lifetime(self) -> tuple:
        return self.pid, self.uid, self.started


def parse_tracking_id(environment: bytes) -> str | None:
    values = [entry[len(TRACKING_KEY):] for entry in environment.split(b"\0") if entry.startswith(TRACKING_KEY)]
    if len(values) > 1:
        raise RuntimeError("Ambiguous process tracking marker")
    if not values:
        return None
    try:
        return values[0].decode("ascii")
    except UnicodeError as error:
        raise RuntimeError("Invalid process tracking marker") from error


class LinuxWorkerBackend:
    def __init__(self, proc: Path = Path("/proc")) -> None:
        self.proc = proc
        self.ticks = os.sysconf("SC_CLK_TCK")
        self.boot = self._boot_time()
        if not hasattr(os, "pidfd_open") or not hasattr(signals, "pidfd_send_signal"):
            raise RuntimeError("Linux pidfd signalling is required for worker cleanup")
        own = self.read(os.getpid())
        if own is None or own.uid != os.getuid() or own.token[0] != os.getpid():
            raise RuntimeError("Linux process identity capability check failed")

    def _read(self, pid: int, name: str, limit: int) -> bytes | None:
        try:
            with open(self.proc / str(pid) / name, "rb") as handle:
                data = handle.read(limit + 1)
        except (FileNotFoundError, ProcessLookupError):
            return None
        except OSError as error:
            if error.errno in (errno.ESRCH, errno.ENOENT):
                return None
            raise RuntimeError("Cannot read native process identity") from error
        if len(data) > limit:
            raise RuntimeError("Excessive native process record")
        return data

    def _boot_time(self) -> int:
        with open(self.proc / "stat", "rb") as handle:
            for line in handle.read(MAX_STATUS_BYTES).splitlines():
                if line.startswith(b"btime "):
                    return int(line.split()[1])
        raise RuntimeError("Missing host boot time")

    def _basic(self, pid: int):
        stat = self._read(pid, "stat", 4096)
        status = self._read(pid, "status", MAX_STATUS_BYTES)
        if stat is None or status is None:
            return None
        text = stat.decode("utf-8", "replace")
        close = text.rfind(")")
        fields = text[close + 2:].split()
        if close < 0 or len(fields) < 20 or int(text[:text.index(" ")]) != pid:
            raise RuntimeError("Cannot parse native process identity")
        if fields[0] in ("Z", "X"):
            return None  # Exited; only its reaper can collect it.
        uid = None
        for line in status.splitlines():
            if line.startswith(b"Uid:"):
                parts = line.split()
                uid = int(parts[2])  # Effective UID.
        if uid is None:
            raise RuntimeError("Cannot read native process owner")
        return uid, int(fields[19])  # Start time in clock ticks since boot (field 22).

    def _started(self, ticks: int) -> tuple[int, int]:
        seconds, remainder = divmod(ticks, self.ticks)
        return self.boot + seconds, remainder * 1000000 // self.ticks

    def _path(self, pid: int) -> str:
        try:
            return os.readlink(self.proc / str(pid) / "exe")
        except (FileNotFoundError, ProcessLookupError):
            raise RuntimeError("Native worker exited during executable attestation") from None
        except OSError as error:
            raise RuntimeError("Cannot attest native worker executable") from error

    def read(self, pid: int) -> ProcessIdentity | None:
        for _ in range(3):
            before = self._basic(pid)
            if before is None:
                return None
            if before[0] != os.getuid():
                raise RuntimeError("Refusing another user's worker")
            try:
                command = self._path(pid)
            except RuntimeError:
                if self._basic(pid) is None:
                    return None
                raise
            after = self._basic(pid)
            if after is None:
                return None
            if before != after:
                continue
            return ProcessIdentity(pid, after[0], self._started(after[1]), command, (pid, after[1]))
        raise RuntimeError("Unstable native worker identity; no signal authorized")

    def _pids(self) -> list[int]:
        pids = [int(name) for name in os.listdir(self.proc) if name.isdigit()]
        if len(pids) > MAX_PROCESSES:
            raise RuntimeError("Cannot obtain bounded native worker inventory")
        return [pid for pid in pids if pid > 0 and pid != os.getpid()]

    def lifetimes(self) -> list[tuple]:
        result = []
        for pid in self._pids():
            info = self._basic(pid)
            if info is not None and info[0] == os.getuid():
                result.append((pid, info[0], self._started(info[1])))
        return result

    def snapshot(self, application: Path, baseline: set[tuple]) -> list[ProcessIdentity]:
        result = []
        for pid in self._pids():
            info = self._basic(pid)
            if info is None or info[0] != os.getuid():
                continue
            if (pid, info[0], self._started(info[1])) in baseline:
                continue
            try:
                path = Path(self._path(pid))
            except RuntimeError:
                if self._basic(pid) is None:
                    continue
                try:
                    os.readlink(self.proc / str(pid) / "exe")
                except FileNotFoundError:
                    continue  # A live task without an executable (kernel thread) is never a worker.
                except OSError:
                    pass
                raise
            if application not in path.parents:
                continue
            identity = self.read(pid)
            if identity is not None and application in Path(identity.command).parents:
                result.append(identity)
        return result

    def tracking_id(self, identity: ProcessIdentity) -> str | None:
        if self.read(identity.pid) != identity:
            raise RuntimeError("Worker changed before tracking attestation")
        environment = self._read(identity.pid, "environ", MAX_ENVIRONMENT_BYTES)
        if environment is None:
            raise RuntimeError("Cannot attest worker tracking marker")
        tracking = parse_tracking_id(environment)
        if self.read(identity.pid) != identity:
            raise RuntimeError("Worker changed during tracking attestation")
        return tracking

    def signal(self, identity: ProcessIdentity, signum: int) -> bool:
        if signum not in (15, 9):
            raise RuntimeError("Unsupported worker cleanup signal")
        try:
            descriptor = os.pidfd_open(identity.pid)
        except ProcessLookupError:
            return False
        try:
            # The pidfd pins one process; attesting after opening proves it is this lifetime.
            current = self.read(identity.pid)
            if current is None:
                return False
            if current != identity:
                raise RuntimeError("Worker identity changed; no signal authorized")
            try:
                signals.pidfd_send_signal(descriptor, signum)
            except ProcessLookupError:
                return False
            return True
        finally:
            os.close(descriptor)
