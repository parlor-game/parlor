from __future__ import annotations

import json
import os
from pathlib import Path
import subprocess
import textwrap
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

from scripts.release import workflow_contract


ROOT = Path(__file__).resolve().parents[3]
WORKFLOW = ROOT / ".github/workflows/production-verification.yml"


class AndroidSdkProvisioningTest(unittest.TestCase):
    """Execute the actual setup Bash with synthetic SDK tools; no emulator/network."""

    def setup_run(self, lane: str, *, scope: str = "full", invalid_api: int = 34,
                  revision: str | None = None, missing: bool = False,
                  installer_exit: int = 0) -> tuple[subprocess.CompletedProcess, list[str]]:
        block = workflow_contract.validation_step(workflow_contract.validation_job(WORKFLOW.read_text(), "desktop-android"), "Install pinned Android SDK packages")
        script = textwrap.dedent(block.split("        run: |\n", 1)[1])
        # Only hardware admission is simulated. Retain the real installer,
        # shell error handling, package selection and revision predicates.
        for command in ("test -c /dev/kvm", "sudo chmod 0666 /dev/kvm",
                        "test -r /dev/kvm", "test -w /dev/kvm"):
            self.assertEqual(script.count(command), 1)
            script = script.replace(command, 'test "$PARLOR_ANDROID_LANE" != common-and-package', 1)
        with TemporaryDirectory(prefix="parlor-sdk-control-") as temporary:
            scratch = Path(temporary)
            sdk = scratch / "sdk"
            manager = sdk / "cmdline-tools/latest/bin/sdkmanager"
            manager.parent.mkdir(parents=True)
            manager.write_text("#!/usr/bin/env python3\n" + textwrap.dedent('''\
                import json, os, pathlib, sys
                pathlib.Path(os.environ['CALLS']).write_text(json.dumps(sys.argv[1:]))
                if int(os.environ['INSTALLER_EXIT']):
                    sys.exit(int(os.environ['INSTALLER_EXIT']))
                for package in sys.argv[1:]:
                    if package.startswith('system-images;'):
                        api = package.split(';')[1].removeprefix('android-')
                        invalid = api == os.environ['INVALID_API']
                        if invalid and os.environ['MISSING'] == '1':
                            continue
                        directory = pathlib.Path(os.environ['ANDROID_HOME']) / package.replace(';', '/')
                        directory.mkdir(parents=True, exist_ok=True)
                        revision = os.environ['REVISION'] if invalid else {'34': '14', '35': '9'}[api]
                        (directory / 'source.properties').write_text('Pkg.Revision=' + revision + '\\n')
                '''))
            manager.chmod(0o700)
            calls = scratch / "calls.json"
            env = dict(os.environ, ANDROID_HOME=str(sdk), CALLS=str(calls),
                       PARLOR_ANDROID_LANE=lane, PARLOR_ANDROID_SCOPE=scope,
                       INVALID_API=str(invalid_api), REVISION=revision or {34: "14", 35: "9"}[invalid_api],
                       MISSING="1" if missing else "0",
                       INSTALLER_EXIT=str(installer_exit))
            result = subprocess.run(["bash", "-c", script], cwd=ROOT, env=env,
                                    capture_output=True, text=True, timeout=15)
            return result, json.loads(calls.read_text()) if calls.exists() else []

    def test_installs_exact_packages_for_each_lane_before_build(self) -> None:
        for lane, scope, apis in (
            ("common-and-package", "full", ()),
            ("managed-release", "full", (35,)),
            ("managed-navigation", "", (34,)),
            ("process-restart", "", (34,)),
            ("diagnostic", "android-cleanup-only", (35, 34)),
        ):
            with self.subTest(lane=lane):
                result, calls = self.setup_run(lane, scope=scope)
                self.assertEqual(result.returncode, 0, result.stderr)
                self.assertTrue(calls[0].startswith("--sdk_root="))
                expected = ["platforms;android-36", "build-tools;36.0.0"]
                if apis:
                    expected.extend(["platform-tools", "emulator"])
                    expected.extend(f"system-images;android-{api};google_apis;x86_64" for api in apis)
                self.assertEqual(calls[1:], expected)

    def test_unknown_lane_or_other_diagnostic_scope_fails_before_install(self) -> None:
        for lane, scope in (("unknown", "full"), ("diagnostic", "linux-process-probe")):
            with self.subTest(lane=lane, scope=scope):
                result, calls = self.setup_run(lane, scope=scope)
                self.assertNotEqual(result.returncode, 0)
                self.assertEqual(calls, [])

    def test_installer_error_is_not_retried_or_ignored(self) -> None:
        result, _ = self.setup_run("managed-release", installer_exit=23)
        self.assertEqual(result.returncode, 23)

    def test_unreviewed_revision_fails_before_build(self) -> None:
        self.assertNotEqual(self.setup_run("managed-navigation", revision="15")[0].returncode, 0)
        self.assertNotEqual(self.setup_run("managed-release", invalid_api=35, revision="10")[0].returncode, 0)

    def test_missing_navigation_properties_fails_before_build(self) -> None:
        result, _ = self.setup_run("managed-navigation", missing=True)
        self.assertNotEqual(result.returncode, 0)

    def test_duplicate_navigation_revision_fails_before_build(self) -> None:
        result, _ = self.setup_run("managed-navigation", revision="14\nPkg.Revision=14")
        self.assertNotEqual(result.returncode, 0)

    def test_workflow_keeps_bounded_lane_setup_and_revision_guards(self) -> None:
        workflow = WORKFLOW.read_text()
        block = workflow_contract.validation_step(workflow_contract.validation_job(workflow, "desktop-android"), "Install pinned Android SDK packages")
        workflow_contract.verify_android_sdk_provisioning(workflow)
        for original, replacement in (
            ("common-and-package) image_apis=()", "common-and-package) image_apis=(35 34)"),
            ("managed-navigation|process-restart) image_apis=(34)", "managed-navigation|process-restart) image_apis=(35)"),
            ("managed-release) image_apis=(35)", "managed-release) image_apis=(35 34)"),
            ('packages+=("$image_package")', 'packages+=("platform-tools")'),
            ('--sdk_root="${ANDROID_HOME}"', '--sdk_root="/tmp/other-sdk"'),
            ("--kill-after=10s 600s", "--kill-after=10s 3600s"),
            ("timeout-minutes: 11", "timeout-minutes: 90"),
            ('.toolchains.android_navigation_device"', '.toolchains.android_managed_device"'),
            ('test "$image_revision" =', 'echo "$image_revision" ='),
        ):
            with self.subTest(original=original):
                self.assertIn(original, block)
                changed = workflow.replace(block, block.replace(original, replacement, 1), 1)
                with self.assertRaisesRegex(RuntimeError, "SDK provisioning"):
                    workflow_contract.verify_android_sdk_provisioning(changed)

    def test_disabled_candidate_keeps_both_image_guards_without_enabling_publication(self) -> None:
        workflow = (ROOT / ".github/workflows/testing-candidate.yml").read_text()
        workflow_contract.verify_android_sdk_provisioning(workflow, "preflight")
        block = workflow_contract.validation_step(workflow_contract.validation_job(workflow, "preflight"),
                                                  "Install pinned Android SDK packages")
        self.assertIn("    if: ${{ always() && false }}", workflow_contract.validation_job(workflow, "preflight"))
        changed = workflow.replace(block, block.replace('"$navigation_device_image"', '"platform-tools"', 1), 1)
        with self.assertRaisesRegex(RuntimeError, "SDK provisioning"):
            workflow_contract.verify_android_sdk_provisioning(changed, "preflight")

    def test_navigation_policy_rejects_unreviewed_api_revision_and_abi(self) -> None:
        policy = json.loads((ROOT / "config/release-policy.json").read_text())
        workflow_contract.verify_policy()
        for field, bad in (("api_level", 35), ("system_image_revision", "15"),
                           ("abi", "arm64-v8a"), ("system_image_package", "unreviewed")):
            candidate = json.loads(json.dumps(policy))
            candidate["toolchains"]["android_navigation_device"][field] = bad
            with self.subTest(field=field), patch.object(Path, "read_text", return_value=json.dumps(candidate)):
                with self.assertRaisesRegex(RuntimeError, "navigation managed device"):
                    workflow_contract.verify_policy()

    def test_gradle_explicitly_preserves_both_x64_device_lanes(self) -> None:
        source = (ROOT / "composeApp/build.gradle.kts").read_text()
        for name, api in (("pixel2Api35", 35), ("pixel2Api34", 34)):
            block = source.split(f'create("{name}") {{', 1)[1].split("}", 1)[0]
            self.assertIn(f"apiLevel = {api}", block)
            self.assertIn('testedAbi = "x86_64"', block)
            self.assertIn('systemImageSource = "google"', block)
            self.assertIn("require64Bit = true", block)
