from __future__ import annotations

import json
import os
import subprocess
import sys
import unittest
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[3]))
from scripts.ci import owned_x86sim_device as owned  # noqa: E402

NONCE = "0123456789abcdef0123456789abcdef"
CLAIM = {"task": {"GITHUB_JOB": "ios-kmp"}, "cycle": "apple-aggregate", "nonce": NONCE}
NAME = "parlor-ci-0123456789abcd"


def phone(name: str, model: str = owned.MODEL) -> dict:
    return {"id": "device-a64-" + owned.x86sim_slug(name), "name": name, "model": model, "os": "iOS 27.2", "state": "running"}


class FakeX86sim:
    def __init__(self, existing=(), create_code=0, delete_code=0, delete_removes=True, created_model=owned.MODEL,
                 delete_output="{}"):
        self.devices = [phone(name) for name in existing]
        self.calls = []
        self.create_code, self.delete_code, self.delete_output = create_code, delete_code, delete_output
        self.delete_removes, self.created_model = delete_removes, created_model

    def inventory(self) -> dict:
        return {"schema": 1, "phones": [dict(item) for item in self.devices], "limits": {}}

    def run(self, *args: str, timeout: int = 180) -> tuple[int, str]:
        self.calls.append(args)
        if args[:2] == ("device", "create"):
            if self.create_code == 0:
                self.devices.append(phone(args[-1], self.created_model))
            return self.create_code, ""
        if args[:2] == ("device", "delete"):
            if self.delete_removes:
                self.devices = [item for item in self.devices if item["name"] != args[2]]
            return self.delete_code, self.delete_output
        raise AssertionError(args)


class OwnedX86simDeviceTest(unittest.TestCase):
    def test_create_journals_intent_then_cleanup_deletes_only_the_owned_device(self) -> None:
        with TemporaryDirectory() as directory:
            prefix = Path(directory) / "p-apple-aggregate"
            backend = FakeX86sim(existing=["ci-dev"])
            self.assertEqual(owned.create(prefix, CLAIM, backend, "24B8117"), NAME)
            plan = json.loads(Path(str(prefix) + "-simulator-plan.json").read_text())
            self.assertEqual(plan["baseline"], ["ci-dev"])
            self.assertEqual(backend.calls[0], ("device", "create", "--model", owned.MODEL, "--ios", "24B8117", NAME))
            receipt = owned.cleanup(prefix, CLAIM, backend)
            self.assertEqual(receipt["result"], "PASS")
            self.assertEqual(backend.calls[-1], ("device", "delete", NAME, "--stop", "--json"))
            self.assertEqual([item["name"] for item in backend.devices], ["ci-dev"])
            self.assertTrue(Path(str(prefix) + "-simulator-adopted.json").is_file())

    def test_no_intent_is_not_created_and_absent_device_is_idempotent(self) -> None:
        with TemporaryDirectory() as directory:
            prefix = Path(directory) / "p-apple-aggregate"
            self.assertEqual(owned.cleanup(prefix, CLAIM, FakeX86sim())["result"], "NOT_CREATED")
            backend = FakeX86sim(create_code=1)
            with self.assertRaisesRegex(RuntimeError, "valid successful receipt"):
                owned.create(prefix, CLAIM, backend, "24B8117")
            self.assertTrue(owned.cleanup(prefix, CLAIM, backend)["already_absent"])

    def test_refuses_reuse_foreign_identity_and_surviving_device(self) -> None:
        with TemporaryDirectory() as directory:
            prefix = Path(directory) / "p-apple-aggregate"
            with self.assertRaisesRegex(RuntimeError, "existing x86sim device"):
                owned.create(prefix, CLAIM, FakeX86sim(existing=[NAME]), "24B8117")
            with self.assertRaisesRegex(RuntimeError, "runtime build"):
                owned.create(Path(directory) / "q", CLAIM, FakeX86sim(), "24B8117; rm")
            backend = FakeX86sim(delete_removes=False)
            owned.create(Path(directory) / "r", CLAIM, backend, "24B8117")
            with self.assertRaisesRegex(RuntimeError, "remains after delete"):
                owned.cleanup(Path(directory) / "r", CLAIM, backend)
            with self.assertRaisesRegex(RuntimeError, "historical journal"):
                owned.create(Path(directory) / "r", CLAIM, FakeX86sim(), "24B8117")
            other = dict(CLAIM, nonce="f" * 32)
            with self.assertRaisesRegex(RuntimeError, "another cycle"):
                owned.cleanup(Path(directory) / "r", other, backend)
            with self.assertRaisesRegex(RuntimeError, "disagrees"):
                owned.create(Path(directory) / "s", CLAIM, FakeX86sim(created_model="iPad Pro"), "24B8117")

    def test_inventory_shape_is_strict(self) -> None:
        with self.assertRaisesRegex(RuntimeError, "Invalid x86sim device inventory"):
            owned.phones({"schema": 2, "phones": []})
        with self.assertRaisesRegex(RuntimeError, "identity"):
            owned.phones({"schema": 1, "phones": [{"id": "device-a64-x", "name": "y"}]})
        with self.assertRaisesRegex(RuntimeError, "Duplicate"):
            owned.phones({"schema": 1, "phones": [phone("a"), phone("a")]})
        with self.assertRaisesRegex(RuntimeError, "nonce"):
            owned.device_name({"nonce": "../x"})

    def test_exit_3_with_only_the_overlay_work_folder_left_removes_exactly_that_folder(self) -> None:
        # ios-linux/darwinkit#2 (was ios-on-linux#16): run 48920759307 job 150463671436 exited 3 with only this folder left.
        with TemporaryDirectory() as directory:
            cache = Path(directory).resolve() / "cache"
            workdir = cache / f"a64prefix-{NAME}.workdir"
            (workdir / "private/work").mkdir(parents=True)
            (cache / "a64prefix-other.workdir").mkdir()
            left = [f"{workdir} holds a root-owned folder (overlayfs's work dir) and the installed Darling predates"]
            calls = []

            def sudo(argv, **kwargs):
                calls.append(argv)
                subprocess.run(["rm", "-rf", "--", argv[-1]], check=True)
                return subprocess.CompletedProcess(argv, 0)

            with patch.dict(os.environ, {"X86SIM_CACHE": str(cache)}):
                prefix = Path(directory) / "p-apple-aggregate"
                backend = FakeX86sim(delete_code=3, delete_output=json.dumps({"schema": 1, "phone": NAME, "left": left}))
                owned.create(prefix, CLAIM, backend, "24B8117")
                receipt = owned.cleanup(prefix, CLAIM, backend, run=sudo)
                self.assertEqual(receipt["result"], "PASS")
                self.assertEqual(receipt["actions"][-1]["result"], "removed")
                self.assertEqual(receipt["actions"][-1]["issue"], owned.OVERLAY_WORKDIR_ISSUE)
                self.assertEqual(calls, [["sudo", "-n", "rm", "-rf", "--one-file-system", "--", str(workdir)]])
                self.assertFalse(workdir.exists())
                self.assertTrue((cache / "a64prefix-other.workdir").is_dir())
                for output in ("{}", "not json", json.dumps({"phone": NAME, "left": ["/elsewhere holds"]}),
                               json.dumps({"phone": "other", "left": left}),
                               json.dumps({"phone": NAME, "left": left + ["something else was left"]})):
                    with self.subTest(output=output):
                        prefix = Path(directory) / ("q" + str(len(calls)) + str(abs(hash(output))))
                        backend = FakeX86sim(delete_code=3, delete_output=output)
                        owned.create(prefix, CLAIM, backend, "24B8117")
                        with self.assertRaisesRegex(RuntimeError, "deletion returned failure"):
                            owned.cleanup(prefix, CLAIM, backend, run=sudo)
                self.assertEqual(len(calls), 1)

    def test_overlay_work_folder_removal_refuses_redirection_and_foreign_names(self) -> None:
        with TemporaryDirectory() as directory:
            cache = Path(directory).resolve() / "cache"
            cache.mkdir()
            refuse = lambda *args, **kwargs: self.fail("no privileged removal")  # noqa: E731
            with patch.dict(os.environ, {"X86SIM_CACHE": str(cache)}):
                self.assertEqual(owned.remove_overlay_workdir(NAME, run=refuse), "absent")
                (cache / f"a64prefix-{NAME}.workdir").symlink_to("/")
                with self.assertRaisesRegex(RuntimeError, "Redirected"):
                    owned.remove_overlay_workdir(NAME, run=refuse)
                for name in ("../x", "parlor-installed-48920759307-1", "UPPER", "a--b"):
                    with self.subTest(name=name), self.assertRaisesRegex(RuntimeError, "exact owned"):
                        owned.remove_overlay_workdir(name, run=refuse)
            for value in ("", "relative/cache"):
                with patch.dict(os.environ, {"X86SIM_CACHE": value}), self.assertRaisesRegex(RuntimeError, "cache"):
                    owned.remove_overlay_workdir(NAME, run=refuse)

    def test_owned_name_fits_the_x86sim_slug_and_long_names_map_to_its_truncated_folder(self) -> None:
        # x86sim cuts the device-a64-<slug> folder to 24 characters (run 48920803629 job 150459483965).
        self.assertEqual(owned.device_name(CLAIM), NAME)
        self.assertEqual(len(NAME), owned.MAX_SLUG)
        self.assertEqual(owned.x86sim_slug(NAME), NAME)
        long_name = "parlor-installed-48920759307-1"
        self.assertEqual(owned.x86sim_slug(long_name), "parlor-installed-4892075")
        self.assertEqual(owned.phones({"schema": 1, "phones": [
            {"id": "device-a64-parlor-installed-4892075", "name": long_name}]})[0]["name"], long_name)
        for identifier in ("device-a64-" + long_name, "device-a64-parlor-installed-48920-2"):
            with self.assertRaisesRegex(RuntimeError, "identity"):
                owned.phones({"schema": 1, "phones": [{"id": identifier, "name": long_name}]})


if __name__ == "__main__":
    unittest.main()
