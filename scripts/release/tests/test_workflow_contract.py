from __future__ import annotations

import json
import os
import subprocess
import re
import textwrap
import unittest
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest.mock import patch

import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import workflow_contract  # noqa: E402


class WorkflowContractTest(unittest.TestCase):
    def test_apple_linux_lanes_reject_runner_privilege_secret_dependency_and_upload_drift(self) -> None:
        workflows = workflow_contract.ROOT / ".github/workflows"
        inputs = (workflows / "apple-linux-inputs.yml").read_text()
        verification = (workflows / "production-verification.yml").read_text()
        workflow_contract.verify_apple_linux_workflow("apple-linux-inputs.yml", inputs)
        workflow_contract.verify_validation(verification)
        for original, replacement, message in (
            ("runs-on: ubuntu-24.04", "runs-on: macos-15", "must run on ubuntu-24.04"),
            ("runs-on: ubuntu-24.04", "runs-on: ubuntu-latest", "must run on ubuntu-24.04"),
            ("  workflow_dispatch:\n", "  pull_request:\n", "reviewed pushes"),
            ("  workflow_dispatch:\n", "  workflow_dispatch:\n  schedule:\n    - cron: '0 0 * * *'\n",
             "reviewed pushes"),
            ("permissions:\n  contents: read\n\n", "permissions:\n  contents: write\n\n", "exactly contents: read"),
            ("      packages: read", "      packages: write", "may only read"),
            ("      packages: read", "      id-token: write", "may only read"),
            ("${{ secrets.APPLE_LINUX_AGE_IDENTITY }}", "${{ secrets.APPLE_SIGNING_KEY }}", "may only receive"),
            ("${{ secrets.APPLE_LINUX_AGE_IDENTITY }}", "${{ toJSON(secrets) }}", "secrets context"),
        ):
            mutated = inputs.replace(original, replacement, 1)
            self.assertNotEqual(mutated, inputs, original)
            with self.subTest(original=original, replacement=replacement), \
                    self.assertRaisesRegex(RuntimeError, message):
                workflow_contract.verify_apple_linux_workflow("apple-linux-inputs.yml", mutated)
        flows = workflow_contract.validation_job(verification, "ios-ui-flows")
        for original, replacement in (
            ("runs-on: ubuntu-24.04", "runs-on: macos-15"),
            ("    needs: ios-app-build\n", "    needs: ios-kmp\n"),
            ("${{ secrets.APPLE_LINUX_AGE_IDENTITY }}", "${{ secrets.APPLE_SIGNING_KEY }}"),
            ("${{ secrets.APPLE_LINUX_AGE_IDENTITY }}", "${{ toJSON(secrets) }}"),
            ("ref: d2a54a0b2b9c3f6f09b22bc6617dc8d45e6e9a79 # v1.2.5", "ref: main"),
            ("repository: ios-linux/darwinkit", "repository: someone-else/darwinkit"),
            ("repository: ios-linux/darwinkit", "repository: ios-linux/darwinkit-fork"),
            ("ref: 08b217d7d09cf1504d99a7dc920212b2a0a669c5 # v5.9.0", "ref: v5.9.0"),
            ("uses: ./ui-client", "uses: ./other-client"),
            ("actions/setup-python@6d4fd22b20465ccc0f7354476588e8df7c9ca0e0 # v6.3.0", "actions/setup-python@v5"),
            ("persist-credentials: false", "persist-credentials: true"),
            ("          sudo rm -rf \"$X86SIM_APPLESIM\" /mnt/apple-linux \"$RUNNER_TEMP/agent/token\"", "          true"),
            ("path: ${{ runner.temp }}/ui-evidence", "path: /mnt/apple-linux"),
            ("path: ${{ runner.temp }}/ui-evidence", "path: ${{ runner.temp }}/agent/token"),
        ):
            mutated = verification.replace(flows, flows.replace(original, replacement, 1), 1)
            self.assertNotEqual(mutated, verification, original)
            with self.subTest(job="ios-ui-flows", original=original), self.assertRaises(RuntimeError):
                workflow_contract.verify_common("production-verification.yml", mutated)
                workflow_contract.verify_validation(mutated)
        app_build = workflow_contract.validation_job(verification, "ios-app-build")
        leaking = verification.replace(app_build, app_build.replace("${{ runner.temp }}/apple-linux-export/simulator-app.tar",
                                                                    "${{ runner.temp }}/xcuitest-input", 1), 1)
        self.assertNotEqual(leaking, verification)
        with self.assertRaisesRegex(RuntimeError, "never XCTest products"):
            workflow_contract.verify_validation(leaking)

    def test_apple_linux_setup_action_keeps_pinned_sources_and_ciphertext_only_caches(self) -> None:
        action = workflow_contract.APPLE_LINUX_SETUP_ACTION.read_text()
        workflow_contract.verify_apple_linux_setup_action(action)
        for original, replacement, message in (
            ("ref: d2a54a0b2b9c3f6f09b22bc6617dc8d45e6e9a79 # v1.2.5", "ref: main", "full commit SHA"),
            ("repository: ios-linux/darwinkit", "repository: elsewhere/darwinkit", "outside ios-linux/darwinkit"),
            ("repository: ios-linux/darwinkit", "repository: ios-linux/x86sim", "outside ios-linux/darwinkit"),
            ("persist-credentials: false", "persist-credentials: true", "persist"),
            ("${{ inputs.age-identity }}", "${{ secrets.APPLE_LINUX_AGE_IDENTITY }}", "secret as an input"),
            ("using: composite", "using: node20", "composite"),
        ):
            mutated = action.replace(original, replacement, 1)
            self.assertNotEqual(mutated, action, original)
            with self.subTest(original=original), self.assertRaisesRegex(RuntimeError, message):
                workflow_contract.verify_apple_linux_setup_action(mutated)

    def test_archived_split_ios_linux_repositories_cannot_return(self) -> None:
        workflow_contract.verify_no_archived_ios_linux({"ok.yml": "repository: ios-linux/darwinkit\n"})
        for archived in ("ios-on-linux", "x86sim", "xtool", "ios-linux-qualification"):
            for text in (f"repository: ios-linux/{archived}\n",
                         f"https://github.com/ios-linux/{archived}/releases/download/v1/tool.AppImage\n"):
                with self.subTest(text=text), self.assertRaisesRegex(RuntimeError, "archived ios-linux repository"):
                    workflow_contract.verify_no_archived_ios_linux({"scripts/apple-linux/install.sh": text})

    def test_darwinkit_pin_consistency_rejects_stale_workflow_action_or_script_drift(self) -> None:
        policy = json.loads((workflow_contract.ROOT / "config/release-policy.json").read_text(encoding="utf-8"))
        files = workflow_contract.load_files()
        action = workflow_contract.APPLE_LINUX_SETUP_ACTION.read_text(encoding="utf-8")
        install = (workflow_contract.ROOT / "scripts/apple-linux/install-darwinkit.sh").read_text(encoding="utf-8")
        commit = policy["toolchains"]["apple_linux"]["darwinkit_commit"]
        version = policy["toolchains"]["apple_linux"]["x86sim_version"]
        stale_commit = "0" * 40
        stale_version = "0.0.0"

        workflow_contract.verify_darwinkit_pins(files=files, setup_action=action, install_script=install, policy=policy)

        drifted_files = dict(files)
        drifted_files["production-verification.yml"] = files["production-verification.yml"].replace(commit, stale_commit, 1)
        with self.assertRaisesRegex(RuntimeError, "differs from policy"):
            workflow_contract.verify_darwinkit_pins(files=drifted_files, setup_action=action, install_script=install, policy=policy)

        drifted_action_ref = action.replace(f"ref: {commit}", f"ref: {stale_commit}", 1)
        with self.assertRaisesRegex(RuntimeError, "checkout ref differs from policy"):
            workflow_contract.verify_darwinkit_pins(files=files, setup_action=drifted_action_ref, install_script=install, policy=policy)

        drifted_actool = action.replace(f"parlor-linux-actool-v1-{commit}", f"parlor-linux-actool-v1-{stale_commit}", 1)
        with self.assertRaisesRegex(RuntimeError, "actool cache key commit differs from policy"):
            workflow_contract.verify_darwinkit_pins(files=files, setup_action=drifted_actool, install_script=install, policy=policy)

        drifted_action_version = action.replace(f"darwinkit_version={version}", f"darwinkit_version={stale_version}", 1)
        with self.assertRaisesRegex(RuntimeError, "darwinkit_version differs from policy"):
            workflow_contract.verify_darwinkit_pins(files=files, setup_action=drifted_action_version, install_script=install, policy=policy)

        drifted_script = install.replace(f"version={version}", f"version={stale_version}", 1)
        with self.assertRaisesRegex(RuntimeError, "install-darwinkit.sh: version differs from policy"):
            workflow_contract.verify_darwinkit_pins(files=files, setup_action=action, install_script=drifted_script, policy=policy)

    def test_windows_only_selection_cannot_skip_full_or_run_other_jobs(self) -> None:
        workflow = (workflow_contract.ROOT / ".github/workflows/production-verification.yml").read_text(encoding="utf-8")
        workflow_contract.verify_verification_scopes(workflow)
        for original, replacement in (
            ("default: full", "default: windows-only"),
            ("[full, windows-only, linux-process-probe, android-cleanup-only]",
             "[full, linux-process-probe, android-cleanup-only]"),
            ("[full, windows-only, linux-process-probe, android-cleanup-only]",
             "[full, native-preflight, windows-only, linux-process-probe, android-cleanup-only]"),
            ("if: " + workflow_contract.WINDOWS_VERIFICATION_SCOPE, "if: " + workflow_contract.FULL_VERIFICATION_SCOPE),
            ("    if: " + workflow_contract.FULL_VERIFICATION_SCOPE + "\n",
             "    if: " + workflow_contract.WINDOWS_VERIFICATION_SCOPE + "\n"),
        ):
            changed = workflow.replace(original, replacement, 1)
            self.assertNotEqual(changed, workflow)
            with self.subTest(original=original), self.assertRaisesRegex(RuntimeError, "verification scope"):
                workflow_contract.verify_verification_scopes(changed)

    def test_windows_checkout_long_paths_and_exact_source_are_required_before_checkout(self) -> None:
        workflow = (workflow_contract.ROOT / ".github/workflows/production-verification.yml").read_text(encoding="utf-8")
        windows = workflow_contract.validation_job(workflow, "desktop-windows-x64")
        workflow_contract.verify_windows_checkout(windows)
        for original, replacement in (
            ('GIT_CONFIG_COUNT: "1"', 'GIT_CONFIG_COUNT: "0"'),
            ('GIT_CONFIG_KEY_0: core.longpaths', 'GIT_CONFIG_KEY_0: core.autocrlf'),
            ('GIT_CONFIG_VALUE_0: "true"', 'GIT_CONFIG_VALUE_0: "false"'),
            ('git config --bool --get core.longpaths', 'git config --global core.longpaths true'),
            ('$LASTEXITCODE -ne 0 -or $longPaths', '$false -or $longPaths'),
            ('$env:PARLOR_WINDOWS_SCOPE -cne "windows-only"', '$env:PARLOR_WINDOWS_SCOPE -ne "windows-only"'),
            ('${{ inputs.frozen_source_sha }}', '${{ github.sha }}'),
            ("'^[0-9a-f]{40}$'", "'.*'"),
            ('$source -cne $env:GITHUB_WORKFLOW_SHA', '$false'),
            ('$source -cne $env:GITHUB_SHA', '$false'),
            ('$LASTEXITCODE -ne 0 -or $head -cne $env:GITHUB_SHA', '$false'),
            ('$LASTEXITCODE -ne 0 -or $status', '$false'),
            ('fetch-depth: 1', 'fetch-depth: 1\n          sparse-checkout: scripts'),
        ):
            changed = windows.replace(original, replacement, 1)
            self.assertNotEqual(changed, windows)
            with self.subTest(original=original), self.assertRaisesRegex(RuntimeError, "Windows checkout"):
                workflow_contract.verify_windows_checkout(changed)
        gate = "\n      - name: Validate Windows checkout prerequisites\n" + workflow_contract.validation_step(
            windows, "Validate Windows checkout prerequisites")
        checkout = "\n      - name: Check out source\n" + workflow_contract.validation_step(windows, "Check out source")
        moved = windows.replace(gate, "", 1).replace(checkout, checkout + gate, 1)
        self.assertNotEqual(moved, windows)
        with self.assertRaisesRegex(RuntimeError, "before checkout"):
            workflow_contract.verify_windows_checkout(moved)

    def test_windows_distribution_ownership_cannot_be_skipped_or_mocked(self) -> None:
        workflow = (workflow_contract.ROOT / ".github/workflows/production-verification.yml").read_text(encoding="utf-8")
        windows = workflow_contract.validation_job(workflow, "desktop-windows-x64")
        name = "Verify Windows distribution process ownership"
        block = workflow_contract.validation_step(windows, name)
        workflow_contract.verify_windows_distribution_ownership(windows)
        for original, replacement in (
            ("        timeout-minutes: 2", "        timeout-minutes: 20"),
            ("        shell: python", "        if: false\n        shell: python"),
            ("        shell: python", "        continue-on-error: true\n        shell: python"),
            ("test_distribution_process_ownership", "test_github_distribution"),
            ("verbosity=2", "verbosity=2, exit=False"),
            ("          sys.path.insert(0, os.getcwd())\n", ""),
        ):
            changed = windows.replace(block, block.replace(original, replacement, 1), 1)
            self.assertNotEqual(changed, windows)
            with self.subTest(original=original), self.assertRaisesRegex(RuntimeError, "ownership"):
                workflow_contract.verify_windows_distribution_ownership(changed)
        removed = windows.replace("\n      - name: " + name + "\n" + block, "", 1)
        with self.assertRaisesRegex(RuntimeError, "ownership"):
            workflow_contract.verify_windows_distribution_ownership(removed)

    def test_windows_distribution_ownership_runs_from_external_actions_script(self) -> None:
        # Actions' Python shell puts its script in RUNNER_TEMP, not the checkout.
        # Execute the exact workflow payload without PYTHONPATH to catch import
        # failures before any of the real subprocess-ownership tests can run.
        workflow = (workflow_contract.ROOT / ".github/workflows/production-verification.yml").read_text(encoding="utf-8")
        windows = workflow_contract.validation_job(workflow, "desktop-windows-x64")
        step = workflow_contract.validation_step(windows, "Verify Windows distribution process ownership")
        payload = textwrap.dedent(step.split("        run: |\n", 1)[1])
        environment = dict(os.environ)
        environment.pop("PYTHONPATH", None)
        with TemporaryDirectory() as temporary:
            script = Path(temporary) / "actions-python-shell.py"
            script.write_text(payload, encoding="utf-8")
            result = subprocess.run(
                [sys.executable, str(script)], cwd=workflow_contract.ROOT,
                env=environment, capture_output=True, text=True, timeout=110,
            )
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertIn("test_timeout_retires_term_resistant_descendant_inheriting_output", result.stderr)
        self.assertIn("OK", result.stderr)

    def test_linux_probe_cannot_run_full_work_or_other_hosts(self) -> None:
        workflow = (workflow_contract.ROOT / ".github/workflows/production-verification.yml").read_text()
        workflow_contract.verify_verification_scopes(workflow)
        for original, replacement in (
            ("default: full", "default: linux-process-probe"),
            (workflow_contract.LINUX_VERIFICATION_SCOPE, workflow_contract.FULL_VERIFICATION_SCOPE),
            ("'linux-process-probe' && 10 ||", "'linux-process-probe' && 90 ||"),
            ("      - name: Install pinned Android SDK packages\n        if: " + workflow_contract.ANDROID_RUNTIME_SCOPE,
             "      - name: Install pinned Android SDK packages\n        if: always()"),
            ("      - name: Observe Linux process access without a build\n", "      - name: Unreviewed build\n        run: ./gradlew allTests\n      - name: Observe Linux process access without a build\n"),
        ):
            changed = workflow.replace(original, replacement, 1)
            self.assertNotEqual(changed, workflow)
            with self.subTest(original=original), self.assertRaisesRegex(RuntimeError, "verification scope"):
                workflow_contract.verify_verification_scopes(changed)

    def test_linux_probe_requires_bound_inputs_and_exact_compact_uploads(self) -> None:
        workflow = (workflow_contract.ROOT / ".github/workflows/production-verification.yml").read_text()
        for name, original, replacement in (
            ("Validate Linux process-probe source and controls", "${{ toJSON(inputs) }}", "{}"),
            ("Observe Linux process access without a build", "steps.verification_ownership.outcome", "steps.linux_process_probe.outcome"),
            ("Observe Linux process access without a build", "linux_process_probe.py run", "native_process_probe.py run"),
            ("Upload bounded Linux process-probe evidence", "if-no-files-found: error", "if-no-files-found: warn"),
            ("Upload bounded Linux process-probe evidence", "-linux-probe.json", "-*.json"),
            ("Finalize Linux process-probe resources and uploaded custody", "steps.linux_process_probe_artifact.outputs.artifact-digest", "steps.verification_artifact.outputs.artifact-digest"),
            ("Upload Linux process-probe cleanup receipt", "-cleanup.json", "-ownership.json"),
        ):
            block = workflow_contract.validation_step(workflow, name)
            changed = workflow.replace(block, block.replace(original, replacement, 1), 1)
            self.assertNotEqual(changed, workflow)
            with self.subTest(name=name, original=original), self.assertRaisesRegex(RuntimeError, "verification scope"):
                workflow_contract.verify_verification_scopes(changed)

    def test_linux_probe_emulator_package_prerequisite_is_bounded_and_after_admission(self) -> None:
        workflow = (workflow_contract.ROOT / ".github/workflows/production-verification.yml").read_text()
        name = "Install Linux process-probe emulator package"
        block = workflow_contract.validation_step(workflow, name)
        workflow_contract.verify_verification_scopes(workflow)
        for original, replacement in (
            ("if: " + workflow_contract.LINUX_PREREQUISITE_SCOPE, "if: always()"),
            ("timeout-minutes: 4", "timeout-minutes: 10"),
            ("--kill-after=10s 180s", "--kill-after=10s 600s"),
            ('--sdk_root="${ANDROID_HOME}"', '--sdk_root="/tmp/another-sdk"'),
            ('"emulator"', '"emulator" "system-images;android-35;google_apis;x86_64"'),
            ('"emulator"', '"platforms;android-37.0"'),
            ('"emulator"', '"emulator"\n          "${ANDROID_HOME}/emulator/emulator" -version'),
            ('"${ANDROID_HOME}/cmdline-tools/latest/bin/sdkmanager"', 'sudo "${ANDROID_HOME}/cmdline-tools/latest/bin/sdkmanager"'),
        ):
            changed = workflow.replace(block, block.replace(original, replacement, 1), 1)
            self.assertNotEqual(changed, workflow)
            with self.subTest(original=original), self.assertRaisesRegex(RuntimeError, "verification scope"):
                workflow_contract.verify_verification_scopes(changed)
        step = "\n      - name: " + name + "\n" + block
        without = workflow.replace(step, "", 1)
        for anchor in ("Validate Linux process-probe source and controls", "Install pinned Android SDK packages"):
            changed = without.replace("\n      - name: " + anchor + "\n", step + "\n      - name: " + anchor + "\n", 1)
            self.assertNotEqual(changed, workflow)
            with self.subTest(anchor=anchor), self.assertRaisesRegex(RuntimeError, "verification scope"):
                workflow_contract.verify_verification_scopes(changed)

    def test_linux_full_cleanup_reader_is_explicit_and_cannot_leak_to_other_jobs(self) -> None:
        workflow = (workflow_contract.ROOT / ".github/workflows/production-verification.yml").read_text()
        linux = workflow_contract.validation_job(workflow, "desktop-android")
        block = workflow_contract.validation_step(linux, "Clean only attested verification outputs")
        flag = ', "--android-reader=sudo-proc-exe-v2"'
        workflow_contract.verify_verification_scopes(workflow)
        for original, replacement in (
            (flag, ""), (flag, flag + flag),
            ("sudo-proc-exe-v2", "unprivileged"),
            ("sudo-proc-exe-v2", "sudo-proc-exe-v1"),
            (flag, flag + ', "--unreviewed"'),
            ("if: " + workflow_contract.ANDROID_RUNTIME_FINALIZER, "if: always()"),
            (workflow_contract.ANDROID_RUNTIME_FINALIZER, workflow_contract.LINUX_PROBE_SCOPE),
            ("steps.verification_ownership.outcome", "steps.verification_artifact.outcome"),
            ("steps.verification_artifact.outcome", "steps.linux_process_probe_artifact.outcome"),
            ("steps.verification_artifact.outputs.artifact-id", "steps.linux_process_probe_artifact.outputs.artifact-id"),
            ("steps.verification_artifact.outputs.artifact-digest", "steps.linux_process_probe_artifact.outputs.artifact-digest"),
            ('"scripts/ci/verification_hygiene.py"', '"scripts/ci/unreviewed.py"'),
            ("import runpy, sys", "import os, runpy, sys\n          os.seteuid(0)"),
        ):
            changed = workflow.replace(block, block.replace(original, replacement, 1), 1)
            self.assertNotEqual(changed, workflow)
            with self.subTest(original=original, replacement=replacement), self.assertRaisesRegex(RuntimeError, "verification scope"):
                workflow_contract.verify_verification_scopes(changed)
        for name in ("desktop-linux-arm64", "desktop-windows-x64", "ios-app-build", "ios-shard-1", "ios-shard-2", "ios-release-simulator"):
            before, after = workflow.split("\n  " + name + ":\n", 1)
            changed = before + "\n  " + name + ":\n" + after.replace(
                '["verification_hygiene.py", "cleanup"]', '["verification_hygiene.py", "cleanup"' + flag + ']', 1)
            self.assertNotEqual(changed, workflow)
            with self.subTest(job=name), self.assertRaisesRegex(RuntimeError, "verification scope"):
                workflow_contract.verify_verification_scopes(changed)

    def test_android_cleanup_scope_runs_only_managed_runtime_and_standard_custody(self) -> None:
        workflow = (workflow_contract.ROOT / ".github/workflows/production-verification.yml").read_text()
        linux = workflow_contract.validation_job(workflow, "desktop-android")
        workflow_contract.verify_verification_scopes(workflow)
        for original, replacement in (
            ("default: full", "default: android-cleanup-only"),
            (", android-cleanup-only", ""),
            (workflow_contract.LINUX_VERIFICATION_SCOPE,
             workflow_contract.LINUX_VERIFICATION_SCOPE.replace(" || inputs.verification_scope == 'android-cleanup-only'", "")),
            ("'android-cleanup-only' && 45 || 90", "'android-cleanup-only' && 10 || 90"),
            ("run: scripts/android/run_release_managed_device_smoke.sh", "run: ./gradlew productionCheck allTests"),
        ):
            changed = workflow.replace(original, replacement, 1)
            self.assertNotEqual(changed, workflow)
            with self.subTest(original=original), self.assertRaisesRegex(RuntimeError, "verification scope"):
                workflow_contract.verify_verification_scopes(changed)
        for name, condition in (
            ("Run common, desktop, Android, static-analysis, and release gates", workflow_contract.ANDROID_RUNTIME_SCOPE),
            ("Stop Gradle after common-android", workflow_contract.ANDROID_RUNTIME_FINALIZER),
            ("Inspect unsigned Android release artifact and merged manifest", workflow_contract.ANDROID_RUNTIME_SCOPE),
            ("Install pinned Android SDK packages", workflow_contract.FULL_VERIFICATION_SCOPE),
            ("Record exact source and require a clean checkout", workflow_contract.FULL_VERIFICATION_SCOPE),
            ("Run release Android managed-device smoke tests", workflow_contract.FULL_VERIFICATION_SCOPE),
            ("Stop Gradle after managed-device", workflow_contract.FULL_VERIFICATION_FINALIZER),
            ("Upload verification reports, mappings, and unsigned AAB", workflow_contract.FULL_VERIFICATION_FINALIZER),
            ("Clean only attested verification outputs", workflow_contract.FULL_VERIFICATION_FINALIZER),
            ("Upload verification cleanup receipt", workflow_contract.FULL_VERIFICATION_FINALIZER),
            ("Observe Linux process access without a build", workflow_contract.ANDROID_CLEANUP_SCOPE),
        ):
            block = workflow_contract.validation_step(linux, name)
            changed = workflow.replace(block, re.sub(r"(?m)^        if: .*$", "        if: " + condition, block), 1)
            self.assertNotEqual(changed, workflow)
            with self.subTest(step=name), self.assertRaisesRegex(RuntimeError, "verification scope"):
                workflow_contract.verify_verification_scopes(changed)

    def test_android_cleanup_admission_is_bound_and_before_sdk_and_ownership(self) -> None:
        workflow = (workflow_contract.ROOT / ".github/workflows/production-verification.yml").read_text()
        name = "Validate Android cleanup source and controls"
        block = workflow_contract.validation_step(workflow, name)
        for original, replacement in (
            ("if: " + workflow_contract.ANDROID_CLEANUP_SCOPE, "if: always()"),
            ("${{ toJSON(inputs) }}", "{}"),
            ("PARLOR_LINUX_PROBE_INPUTS:", "UNBOUND_INPUTS:"),
            ("validate-android-cleanup", "validate"),
            ("validate-android-cleanup", "controls-android-cleanup"),
            ("/usr/bin/python3 -B", "python3 -B"),
            ("        env:\n", "        env:\n          GH_TOKEN: ${{ github.token }}\n"),
            ("validate-android-cleanup", "validate-android-cleanup; ./gradlew allTests"),
        ):
            changed = workflow.replace(block, block.replace(original, replacement, 1), 1)
            self.assertNotEqual(changed, workflow)
            with self.subTest(original=original, replacement=replacement), self.assertRaisesRegex(RuntimeError, "verification scope"):
                workflow_contract.verify_verification_scopes(changed)
        step = "\n      - name: " + name + "\n" + block
        without = workflow.replace(step, "", 1)
        with self.assertRaisesRegex(RuntimeError, "verification scope"):
            workflow_contract.verify_verification_scopes(without)
        for anchor in ("Claim fresh verification output ownership", "Install pinned Android SDK packages"):
            changed = without.replace("\n      - name: " + anchor + "\n", step + "\n      - name: " + anchor + "\n", 1)
            self.assertNotEqual(changed, workflow)
            with self.subTest(anchor=anchor), self.assertRaisesRegex(RuntimeError, "verification scope"):
                workflow_contract.verify_verification_scopes(changed)

    def test_scoped_full_finalizers_reject_every_nonexact_predicate(self) -> None:
        workflow = (workflow_contract.ROOT / ".github/workflows/production-verification.yml").read_text(encoding="utf-8")
        original = "if: always()"
        for job_id, cycles in (("ios-kmp", ("apple-aggregate",)), ("ios-app-build", ("apple-app-build",)),
                               ("ios-shard-1", ("apple-ui",)), ("ios-shard-2", ("apple-ui",)),
                               ("ios-shard-3", ("apple-ui",)),
                               ("ios-release-simulator", ("apple-wrapper",)),
                               ("ios-release-device", ("apple-aggregate", "apple-static-analysis"))):
            job = workflow_contract.validation_job(workflow, job_id)
            for cycle in cycles:
                name = f"Stop Gradle after {cycle} and retire owned Apple resources"
                block = workflow_contract.validation_step(job, name)
                for replacement in ("if: success()", "if: always() && false", "if: failure()",
                                    "if: " + workflow_contract.FULL_VERIFICATION_FINALIZER):
                    changed = job.replace(block, block.replace(original, replacement), 1)
                    broken = workflow.replace(job, changed, 1)
                    self.assertNotEqual(broken, workflow)
                    with self.subTest(job=job_id, name=name, replacement=replacement), self.assertRaises(RuntimeError):
                        workflow_contract.verify_validation(broken)

    def test_retired_macos_diagnostics_cannot_return(self) -> None:
        workflow = (workflow_contract.ROOT / ".github/workflows/production-verification.yml").read_text()
        workflow_contract.verify_verification_scopes(workflow)
        ios = workflow_contract.validation_job(workflow, "ios-shard-1")
        for original, replacement in (
            ("\nenv:\n", "\nenv:\n  PARLOR_PROTECTION_SELECTION: paired\n"),
            (ios, ios.replace("\n    env:\n", "\n    env:\n      PARLOR_PROTECTION_SELECTION: protection-host-only\n", 1)),
            ("android-cleanup-only]\n", "android-cleanup-only, ios-protection-probe]\n"),
            ("android-cleanup-only]\n", "android-cleanup-only, darwin-host-capability]\n"),
            ("\n  desktop-windows-x64:\n", "\n  desktop-macos-x64:\n    runs-on: macos-15-intel\n  desktop-windows-x64:\n"),
            ("android-cleanup-only]\n", "android-cleanup-only, native-preflight]\n"),
            ("android-cleanup-only]\n", "android-cleanup-only, native-process-probe]\n"),
            ("      frozen_source_sha:\n", "      native_selection:\n        type: string\n      frozen_source_sha:\n"),
            ("      frozen_source_sha:\n", "      profile_release_native:\n        type: boolean\n      frozen_source_sha:\n"),
            (ios, ios.replace("\n    steps:\n", "\n    steps:\n      - run: /usr/bin/python3 -B scripts/ci/native_continuation.py run\n", 1)),
        ):
            changed = workflow.replace(original, replacement, 1)
            self.assertNotEqual(changed, workflow, original[:60])
            with self.subTest(replacement=replacement[:80]), self.assertRaisesRegex(RuntimeError, "verification scope"):
                workflow_contract.verify_verification_scopes(changed)

    def test_split_apple_jobs_preserve_full_lanes_without_retired_macos_diagnostics(self) -> None:
        workflow = (workflow_contract.ROOT / ".github/workflows/production-verification.yml").read_text()
        self.assertEqual(re.findall(r"(?m)^  ([a-z][a-z0-9-]+):$", workflow.split("\njobs:\n", 1)[1]), [
            "desktop-android", "android-debug-apks", "desktop-android-debug", "android-release",
            "desktop-linux-arm64", "desktop-windows-x64",
            "ios-kmp", "ios-app-build", "ios-shard-1", "ios-shard-2", "ios-shard-3", "ios-runtime", "ios-ui-flows",
            "ios-release-simulator", "ios-release-device", "ios-release", "seed-gradle-deps"])
        workflow_contract.verify_validation(workflow)
        for original, replacement in (
            ("\n  ios-release-simulator:\n", "\n  unreviewed-release:\n"),
            ("\n  ios-release-simulator:\n", "\n  Unreviewed_Job:\n    runs-on: ubuntu-24.04\n  ios-release-simulator:\n"),
            ("name: iOS simulator runtime and Swift host", "name: iOS tests, release frameworks, and Swift wrapper"),
            ("name: iOS release frameworks and Swift wrapper", "name: Optional release linkage"),
            ("\n  ios-release-simulator:\n    if: " + workflow_contract.FULL_VERIFICATION_SCOPE,
             "\n  ios-release-simulator:\n    if: github.event_name == 'workflow_dispatch' && inputs.verification_scope == 'windows-only'"),
            ("\n  ios-release-simulator:\n", "\n  ios-release-simulator:\n    needs: ios-shard-1\n"),
            ("\n  ios-shard-1:\n", "\n  ios-shard-1:\n    strategy:\n      matrix:\n        arch: [arm64, x64]\n"),
            ("    needs: [ios-kmp, ios-app-build, ios-shard-1, ios-shard-2, ios-shard-3]\n",
             "    needs: [ios-kmp, ios-app-build, ios-shard-1, ios-shard-2, ios-shard-3, ios-ui-flows]\n"),
        ):
            changed = workflow.replace(original, replacement, 1)
            self.assertNotEqual(changed, workflow)
            with self.subTest(original=original), self.assertRaises(RuntimeError):
                workflow_contract.verify_validation(changed)

    def test_apple_release_has_exact_bounded_budget_for_serial_six_game_linkage(self) -> None:
        workflow = (workflow_contract.ROOT / ".github/workflows/production-verification.yml").read_text()
        workflow_contract.verify_validation(workflow)
        for job_id, budget in (("ios-kmp", "150"), ("ios-app-build", "90"), ("ios-shard-1", "120"),
                               ("ios-shard-2", "120"), ("ios-shard-3", "120"), ("ios-release-simulator", "180"),
                               ("ios-release-device", "180")):
            job = workflow_contract.validation_job(workflow, job_id)
            header = job.split("\n    steps:\n", 1)[0]
            self.assertEqual(re.findall(r"(?m)^    timeout-minutes: (.*)$", header), [budget])
            for minutes in ("0", "60", "181", "360", "${{ inputs.unreviewed_timeout }}"):
                changed = workflow.replace(job, job.replace("timeout-minutes: " + budget, "timeout-minutes: " + minutes, 1), 1)
                self.assertNotEqual(changed, workflow)
                with self.subTest(job=job_id, minutes=minutes), self.assertRaisesRegex(RuntimeError, "ubuntu-24.04 only"):
                    workflow_contract.verify_validation(changed)

    def test_split_apple_aggregates_cannot_drop_static_analysis_or_duplicate_runtime(self) -> None:
        workflow = (workflow_contract.ROOT / ".github/workflows/production-verification.yml").read_text()
        for job_id, step, original in (
            ("ios-kmp", "Run all KMP iOS simulator runtime tests in x86sim",
             "bash scripts/apple-linux/gradle-apple.sh ios_simulator_arm64 --continue linkDebugTestIosSimulatorArm64 2>&1 | tee \"$log\""),
            ("ios-release-device", "Run Apple static analysis for IosArm64 and shared Apple source sets",
             "  detektIosArm64Test detektMetadataIosMain detektMetadataAppleMain detektMetadataNativeMain 2>&1 | tee \"$log\""),
        ):
            job = workflow_contract.validation_job(workflow, job_id)
            block = workflow_contract.validation_step(job, step)
            self.assertEqual(block.count(original), 1)
            for replacement in (
                original.replace("detektIosX64Test", "").replace("detektMetadataNativeMain", "").replace(
                    "--continue linkDebugTestIosSimulatorArm64", "--continue linkDebugTestIosSimulatorArm64 -x detekt"),
                "# " + original, original + " || true", "true",
                original + "\n          ./gradlew allTests --dependency-verification=strict",
                original + "\n          ./gradlew productionAppleStaticAnalysis --dependency-verification=strict",
            ):
                changed = workflow.replace(job, job.replace(block, block.replace(original, replacement, 1), 1), 1)
                self.assertNotEqual(changed, workflow)
                with self.subTest(job=job_id, replacement=replacement), self.assertRaises(RuntimeError):
                    workflow_contract.verify_validation(changed)

    def test_device_release_builds_require_the_linux_actool(self) -> None:
        # Run 48961813048: the device Release app failed with 'Executable "actool" is not found'.
        verification = (workflow_contract.ROOT / ".github/workflows/production-verification.yml").read_text(encoding="utf-8")
        device = workflow_contract.validation_job(verification, "ios-release-device")
        self.assertEqual(device.count("          actool: 'true'\n"), 1)
        with self.assertRaises(RuntimeError):
            workflow_contract.verify_validation(verification.replace(device, device.replace("          actool: 'true'\n", "", 1), 1))
        candidate = (workflow_contract.ROOT / ".github/workflows/testing-candidate.yml").read_text(encoding="utf-8")
        workflow_contract.verify_candidate(candidate)
        changed = candidate.replace("          actool: 'true'\n          gradle-cache-scope: candidate-ios_arm64\n",
                                    "          gradle-cache-scope: candidate-ios_arm64\n", 1)
        self.assertNotEqual(changed, candidate)
        with self.assertRaisesRegex(RuntimeError, "actool"):
            workflow_contract.verify_candidate(changed)

    def test_release_device_requires_analysis_and_its_own_custody(self) -> None:
        workflow = (workflow_contract.ROOT / ".github/workflows/production-verification.yml").read_text(encoding="utf-8")
        device = workflow_contract.validation_job(workflow, "ios-release-device")
        name = "Run Apple static analysis for IosArm64 and shared Apple source sets"
        analysis = workflow_contract.validation_step(device, name)
        for change, changed in (
            ("missing step", workflow.replace("      - name: " + name + "\n" + analysis, "", 1)),
            ("optional analysis", workflow.replace(analysis, analysis.replace("        shell: bash", "        continue-on-error: true\n        shell: bash"), 1)),
            ("wrong outcome", workflow.replace("steps.apple_static_analysis_run.outcome", "steps.apple_aggregate_run.outcome", 1)),
            ("missing reports", workflow.replace(device, device.replace("            **/build/reports/detekt/\n", "", 1), 1)),
            ("unasserted tasks", workflow.replace(analysis, analysis.replace("assert-gradle-tasks-ran.sh", "true", 1), 1)),
        ):
            self.assertNotEqual(changed, workflow)
            with self.subTest(change=change), self.assertRaises(RuntimeError):
                workflow_contract.verify_validation(changed)

    def test_retired_macos_readiness_harness_cannot_return_to_the_kmp_runtime(self) -> None:
        workflow = (workflow_contract.ROOT / ".github/workflows/production-verification.yml").read_text()
        job = workflow_contract.validation_job(workflow, "ios-kmp")
        original = workflow_contract.validation_step(job, "Run all KMP iOS simulator runtime tests in x86sim")
        workflow_contract.verify_validation(workflow)
        anchor = "          log=build/ci-evidence/gradle-kmp-test-link.log\n"
        self.assertEqual(original.count(anchor), 1)
        for injected in (
            "/usr/bin/python3 -B -m unittest discover -s scripts/verification/ios-readiness -p 'test_*.py' -v",
            "/usr/bin/python3 -B -m unittest discover -s remediation-runs/2026-09-08-continuation/protection-application-01 -p 'test_*.py'",
            'native_control_tmp="$(mktemp -d "$RUNNER_TEMP/parlor-native-controls.XXXXXX")"',
            "xcrun simctl list devices",
        ):
            changed = workflow.replace(original, original.replace(anchor, "          " + injected + "\n" + anchor, 1), 1)
            with self.subTest(injected=injected), self.assertRaisesRegex(RuntimeError, "retired macOS readiness harness"):
                workflow_contract.verify_validation(changed)
        dropped = workflow.replace(original, original.replace("gradle-apple.sh ios_simulator_arm64", "gradle-apple.sh unreviewed", 1), 1)
        with self.assertRaises(RuntimeError):
            workflow_contract.verify_validation(dropped)

    def test_each_apple_job_requires_its_own_exact_source_and_toolchain_guard_body(self) -> None:
        workflow = (workflow_contract.ROOT / ".github/workflows/production-verification.yml").read_text()
        for job_id in workflow_contract.LINUX_APPLE_LANES:
            job = workflow_contract.validation_job(workflow, job_id)
            block = workflow_contract.validation_step(job, "Record Linux Apple toolchain and exact source")
            for original, replacement in (
                ('= "Linux x86_64"', '= "Linux aarch64"'), ("test \"$ImageOS\" = ubuntu24", "true"),
                (".toolchains.apple_linux.executor", ".toolchains.apple_linux.unreviewed_executor"),
                ("= x86sim-translated-linux-x86_64", "= native-arm64"),
                (".toolchains.apple_linux.xcode_inputs_build", ".toolchains.apple_linux.unreviewed_build"),
                (".toolchains.apple.minimum_ios_sdk_major", ".toolchains.apple.unreviewed_floor"),
                ("git rev-parse HEAD", "echo cached-source"),
                ('test -z "$(git status --porcelain)"', '# test -z "$(git status --porcelain)"'),
                ("set -euo pipefail", "set +e"),
            ):
                changed = workflow.replace(job, job.replace(block, block.replace(original, replacement, 1), 1), 1)
                self.assertNotEqual(changed, workflow)
                with self.subTest(job=job_id, original=original), self.assertRaisesRegex(RuntimeError, "host/SDK/source"):
                    workflow_contract.verify_validation(changed)
            plist = workflow_contract.validation_step(job, "Validate iOS plist and privacy manifest")
            for original in ("iosApp/iosApp/Info.plist", "iosApp/iosApp/PrivacyInfo.xcprivacy"):
                changed = workflow.replace(job, job.replace(plist, plist.replace(original, "/dev/null", 1), 1), 1)
                with self.subTest(job=job_id, plist=original), self.assertRaisesRegex(RuntimeError, "plist guards"):
                    workflow_contract.verify_validation(changed)

    def test_each_apple_job_requires_its_own_checkout_jdk_and_common_cleanup_commands(self) -> None:
        workflow = (workflow_contract.ROOT / ".github/workflows/production-verification.yml").read_text()
        for job_id in workflow_contract.LINUX_APPLE_LANES:
            job = workflow_contract.validation_job(workflow, job_id)
            for name, original, replacement in (
                ("Check out source", "persist-credentials: false", "persist-credentials: true"),
                ("Check out source", "persist-credentials: false", "persist-credentials: false\n          ref: main"),
                ("Set up JDK 21", 'java-version: "21"', 'java-version: "17"'),
                ("Set up JDK 21", "problem-matcher: true", "problem-matcher: false"),
                ("Claim fresh verification output ownership", '"verification_hygiene.py", "prepare"', '"verification_hygiene.py", "cleanup"'),
                ("Claim fresh verification output ownership", "runpy.run_path(", "# runpy.run_path("),
                ("Clean only attested verification outputs", '"verification_hygiene.py", "cleanup"', '"verification_hygiene.py", "stop", "apple-ui"'),
                ("Clean only attested verification outputs", '"scripts/ci/verification_hygiene.py"', '"scripts/ci/unreviewed.py"'),
                ("Clean only attested verification outputs", "import runpy, sys", "import runpy, sys\n          print('no cleanup')"),
                ("Prepare the Linux Apple toolchain", "token: ${{ github.token }}", "token: ${{ github.token }}\n          debug: 'true'"),
                ("Remove decrypted Apple inputs", "if: always()", "if: success()"),
            ):
                block = workflow_contract.validation_step(job, name)
                changed = workflow.replace(job, job.replace(block, block.replace(original, replacement, 1), 1), 1)
                self.assertNotEqual(changed, workflow)
                with self.subTest(job=job_id, name=name, original=original), self.assertRaises(RuntimeError):
                    workflow_contract.verify_verification_scopes(changed)

    def test_each_apple_cleanup_binds_only_its_assigned_cycles(self) -> None:
        workflow = (workflow_contract.ROOT / ".github/workflows/production-verification.yml").read_text()
        for job_id, cycle, other in (
            ("ios-kmp", "apple-aggregate", "apple-ui"),
            ("ios-app-build", "apple-app-build", "apple-ui"),
            ("ios-shard-1", "apple-ui", "apple-wrapper"),
            ("ios-shard-2", "apple-ui", "apple-wrapper"),
            ("ios-shard-3", "apple-ui", "apple-wrapper"),
            ("ios-release-simulator", "apple-wrapper", "apple-ui"),
            ("ios-release-device", "apple-aggregate", "apple-wrapper"),
            ("ios-release-device", "apple-static-analysis", "apple-wrapper"),
        ):
            job = workflow_contract.validation_job(workflow, job_id)
            block = workflow_contract.validation_step(job, "Clean only attested verification outputs")
            for original, replacement in (
                ('"' + cycle + '":', '"' + other + '":'),
                ('"apple-aggregate":{', '"apple-aggregate":{},"apple-aggregate":{'),
                ('"prepare":"${{ steps.apple_aggregate_prepare.outcome }}"', '"prepare":"success"'),
                ('"prepare":"${{ steps.apple_aggregate_prepare.outcome }}"',
                 '"prepare":"skipped","prepare":"${{ steps.apple_aggregate_prepare.outcome }}"'),
                ("steps.apple_aggregate_finish.outcome", "steps.apple_aggregate_run.outcome"),
                ("steps.verification_artifact.outputs.artifact-id", "steps.native_artifact.outputs.artifact-id"),
                ("steps.verification_artifact.outputs.artifact-digest", "steps.native_artifact.outputs.artifact-digest"),
                ("steps.verification_ownership.outcome", "steps.apple_aggregate_prepare.outcome"),
            ):
                original = original.replace("apple-aggregate", cycle).replace("apple_aggregate", cycle.replace("-", "_"))
                replacement = replacement.replace("apple-aggregate", cycle).replace("apple_aggregate", cycle.replace("-", "_"))
                changed = workflow.replace(job, job.replace(block, block.replace(original, replacement, 1), 1), 1)
                self.assertNotEqual(changed, workflow)
                with self.subTest(job=job_id, original=original), self.assertRaises(RuntimeError):
                    workflow_contract.verify_verification_scopes(changed)

    def test_split_apple_evidence_names_reports_and_cleanup_paths_are_job_bound(self) -> None:
        workflow = (workflow_contract.ROOT / ".github/workflows/production-verification.yml").read_text()
        for job_id, lane in workflow_contract.LINUX_APPLE_LANES.items():
            job = workflow_contract.validation_job(workflow, job_id)
            for name, original, replacement in (
                ("Upload Apple verification evidence", "name: " + lane[1], "name: ios-verification"),
                ("Upload Apple verification evidence", "id: verification_artifact", "id: cached_artifact"),
                ("Upload Apple verification evidence", "build/ci-evidence/", "build/cached-evidence/"),
                ("Upload Apple verification evidence", "-apple-*-ownership.json", "-apple-ui-ownership.json"),
                ("Upload Apple verification evidence", "!docs/archives/**", "/mnt/apple-linux/"),
                ("Upload verification cleanup receipt", "${{ github.job }}", "ios"),
                ("Upload verification cleanup receipt", "-cleanup.json", "-ownership.json"),
            ):
                block = workflow_contract.validation_step(job, name)
                changed = workflow.replace(job, job.replace(block, block.replace(original, replacement, 1), 1), 1)
                self.assertNotEqual(changed, workflow)
                with self.subTest(job=job_id, name=name, original=original), self.assertRaises(RuntimeError):
                    workflow_contract.verify_verification_scopes(changed)

    def test_repository_workflows_satisfy_release_contract(self) -> None:
        self.assertEqual(workflow_contract.main(), 0)

    def test_swift_host_requires_owned_simulator_its_own_preparation_and_immediate_finalization(self) -> None:
        workflow = (workflow_contract.ROOT / ".github/workflows/production-verification.yml").read_text(encoding="utf-8")
        swift_script_path = "scripts/apple-linux/run-swift-host-x86sim.sh"
        swift_script = (workflow_contract.ROOT / swift_script_path).read_text(encoding="utf-8")
        with self.assertRaisesRegex(RuntimeError, "complete reviewed Linux commands"):
            workflow_contract.verify_linux_apple_script(
                swift_script_path,
                swift_script.replace("create-simulator apple-ui", "list devices available --json", 1),
            )
        swift = workflow_contract.validation_job(workflow, "ios-shard-1")
        for original, replacement in (
            ("prepare apple-ui", "prepare apple-wrapper"),
            ("finish apple-ui", "finish apple-wrapper"),
            ("id: apple_ui_prepare", "id: another_prepare"),
            ("steps.apple_ui_prepare.outcome", "steps.apple_wrapper_prepare.outcome"),
            ("steps.apple_ui_run.outcome", "steps.apple_wrapper_run.outcome"),
        ):
            changed = workflow.replace(swift, swift.replace(original, replacement, 1), 1)
            self.assertNotEqual(changed, workflow)
            with self.subTest(original=original), self.assertRaises(RuntimeError):
                workflow_contract.verify_validation(changed)
        finish = workflow_contract.validation_step(swift, "Stop Gradle after apple-ui and retire owned Apple resources")
        for condition in ("if: success()", "if: failure()", "# if removed"):
            broken = workflow.replace(swift, swift.replace(finish, finish.replace("if: always()", condition), 1), 1)
            self.assertNotEqual(broken, workflow)
            with self.subTest(condition=condition), self.assertRaisesRegex(RuntimeError, "guarded native lifecycle"):
                workflow_contract.verify_validation(broken)
        finish_marker = "      - name: Stop Gradle after apple-ui and retire owned Apple resources\n"
        delayed = workflow.replace(swift, swift.replace(finish_marker, "      - name: Another build\n        run: ./gradlew build\n\n" + finish_marker, 1), 1)
        with self.assertRaisesRegex(RuntimeError, "reviewed order"):
            workflow_contract.verify_validation(delayed)
        prepare_name = "Claim apple-ui native resource ownership"
        prepare = f"      - name: {prepare_name}\n" + workflow_contract.validation_step(swift, prepare_name)
        misplaced = workflow.replace(swift, swift.replace(prepare, "", 1).replace(finish_marker, prepare + "\n" + finish_marker, 1), 1)
        self.assertNotEqual(misplaced, workflow)
        with self.assertRaisesRegex(RuntimeError, "reviewed order"):
            workflow_contract.verify_validation(misplaced)

    def test_android_and_ios_release_packages_must_verify_notice_bytes(self) -> None:
        workflow = (workflow_contract.ROOT / ".github/workflows/production-verification.yml").read_text(
            encoding="utf-8"
        )
        command = 'scripts/verification/third_party_notices.py --package "$aab" --json'
        self.assertEqual(1, workflow.count(command))
        with self.assertRaisesRegex(RuntimeError, "packaged-notice verification"):
            workflow_contract.verify_validation(workflow.replace(command, "removed-package-check", 1))
        # The unsigned iOS Release package is checked by the reviewed Linux Release wrapper script.
        path = "scripts/apple-linux/build-ios-release-simulator.sh"
        script = (workflow_contract.ROOT / path).read_text()
        command = 'scripts/verification/third_party_notices.py --package "$app" --json'
        self.assertEqual(1, script.count(command))
        with self.assertRaisesRegex(RuntimeError, "complete reviewed Linux commands"):
            workflow_contract.verify_linux_apple_script(path, script.replace(command, "removed-package-check", 1))

    def test_unsigned_android_inventory_is_required_and_tool_cleanup_is_scoped(self) -> None:
        workflow = (workflow_contract.ROOT / ".github/workflows/production-verification.yml").read_text(
            encoding="utf-8"
        )
        for command in ('scripts/verification/android_release_artifacts.py --package "$aab"',
                        'trap \'rm -rf "$tools"\' EXIT'):
            with self.subTest(command=command), self.assertRaisesRegex(RuntimeError, "complete unsigned Android"):
                workflow_contract.verify_validation(workflow.replace(command, "removed-package-check", 1))

    def test_complete_ios_inventory_requires_successful_build_and_cleanup(self) -> None:
        workflow = (workflow_contract.ROOT / ".github/workflows/production-verification.yml").read_text(
            encoding="utf-8"
        )
        for command in ('/usr/bin/python3 -B scripts/verification/ios_release_artifacts.py',
                        "&& steps.apple_wrapper_finish.outcome == 'success'",
                        '--source "$GITHUB_WORKSPACE" --json >build/ci-evidence/ios-release-artifact-inventory.json'):
            with self.subTest(command=command), self.assertRaisesRegex(RuntimeError, "Complete unsigned iOS Release inspection"):
                workflow_contract.verify_validation(workflow.replace(command, "removed-package-check", 1))

    def test_mobile_release_kit_android_signing_fallbacks_remain_bounded(self) -> None:
        gradle = (workflow_contract.ROOT / "composeApp/build.gradle.kts").read_text(
            encoding="utf-8"
        )
        inputs = (
            ("PARLOR_ANDROID_KEYSTORE_PATH", "MOBILE_RELEASE_ANDROID_KEYSTORE_PATH", "storeFile"),
            (
                "PARLOR_ANDROID_KEYSTORE_PASSWORD",
                "MOBILE_RELEASE_ANDROID_KEYSTORE_PASSWORD",
                "storePassword",
            ),
            ("PARLOR_ANDROID_KEY_ALIAS", "MOBILE_RELEASE_ANDROID_KEY_ALIAS", "keyAlias"),
            (
                "PARLOR_ANDROID_KEY_PASSWORD",
                "MOBILE_RELEASE_ANDROID_KEY_PASSWORD",
                "keyPassword",
            ),
        )
        for legacy_name, shared_name, property_name in inputs:
            legacy = f'providers.environmentVariable("{legacy_name}")'
            shared = f'providers.environmentVariable("{shared_name}")'
            property_input = f'providers.gradleProperty("parlor.android.signing.{property_name}")'
            with self.subTest(input=shared_name):
                self.assertIn(legacy, gradle)
                self.assertIn(shared, gradle)
                self.assertIn(property_input, gradle)
                self.assertLess(gradle.index(legacy), gradle.index(shared))
                self.assertLess(gradle.index(shared), gradle.index(property_input))
        self.assertIn('providers.environmentVariable("MOBILE_RELEASE_REQUIRE_SIGNING")', gradle)
        self.assertIn("check(!releaseSigningRequired || releaseSigningConfigured)", gradle)

    def test_mobile_release_kit_ios_signing_mapping_is_release_target_only(self) -> None:
        project = (workflow_contract.ROOT / "iosApp/iosApp.xcodeproj/project.pbxproj").read_text(
            encoding="utf-8"
        )
        configuration = (workflow_contract.ROOT / "iosApp/Configuration/Config.xcconfig").read_text(
            encoding="utf-8"
        )
        for default in (
            "MOBILE_RELEASE_IOS_CODE_SIGN_STYLE = Automatic",
            "MOBILE_RELEASE_IOS_CODE_SIGN_IDENTITY =",
            "MOBILE_RELEASE_IOS_PROVISIONING_PROFILE_SPECIFIER =",
            "MOBILE_RELEASE_IOS_DEVELOPMENT_TEAM = $(TEAM_ID)",
        ):
            self.assertIn(default, configuration)

        pattern = re.compile(
            r"/\* (?P<name>Debug|Release) \*/ = \{\n"
            r"\s+isa = XCBuildConfiguration;\n"
            r".*?\s+buildSettings = \{\n"
            r"(?P<settings>.*?)\n\s+\};\n"
            r"\s+name = (?P=name);\n"
            r"\s+\};",
            re.DOTALL,
        )
        app_configuration_matches = [
            (match.group("name"), match.group("settings"))
            for match in pattern.finditer(project)
            if re.search(
                r'^\s*PRODUCT_NAME = "\$\(APP_NAME\)";\s*$',
                match.group("settings"),
                re.MULTILINE,
            )
        ]
        self.assertEqual(len(app_configuration_matches), 2)
        app_configurations = dict(app_configuration_matches)
        self.assertEqual(set(app_configurations), {"Debug", "Release"})
        debug = app_configurations["Debug"]
        release = app_configurations["Release"]
        self.assertIn("CODE_SIGN_STYLE = Automatic;", debug)
        self.assertIn('DEVELOPMENT_TEAM = "$(TEAM_ID)";', debug)
        self.assertNotIn("MOBILE_RELEASE_IOS_", debug)
        for mapping in (
            'CODE_SIGN_IDENTITY = "$(MOBILE_RELEASE_IOS_CODE_SIGN_IDENTITY)";',
            'CODE_SIGN_STYLE = "$(MOBILE_RELEASE_IOS_CODE_SIGN_STYLE)";',
            'DEVELOPMENT_TEAM = "$(MOBILE_RELEASE_IOS_DEVELOPMENT_TEAM)";',
            'PROVISIONING_PROFILE_SPECIFIER = "$(MOBILE_RELEASE_IOS_PROVISIONING_PROFILE_SPECIFIER)";',
        ):
            self.assertIn(mapping, release)
            self.assertEqual(project.count(mapping), 1)

    def test_candidate_bundletool_download_must_be_bounded(self) -> None:
        workflow = (workflow_contract.ROOT / ".github/workflows/testing-candidate.yml").read_text(
            encoding="utf-8"
        )
        with self.assertRaisesRegex(RuntimeError, "bundletool download"):
            workflow_contract.verify_candidate(workflow.replace("--max-filesize 209715200", "", 1))

    def test_candidate_dependency_report_must_use_release_runtime(self) -> None:
        workflow = (workflow_contract.ROOT / ".github/workflows/testing-candidate.yml").read_text(
            encoding="utf-8"
        )
        with self.assertRaisesRegex(RuntimeError, "release runtime"):
            workflow_contract.verify_candidate(
                workflow.replace("--configuration releaseRuntimeClasspath", "", 1)
            )

    def test_candidate_dependency_and_validation_evidence_must_be_retained(self) -> None:
        workflow = (workflow_contract.ROOT / ".github/workflows/testing-candidate.yml").read_text(
            encoding="utf-8"
        )
        with self.assertRaisesRegex(RuntimeError, "retain Android dependency/validation"):
            workflow_contract.verify_candidate(
                workflow.replace("Retain Android dependency and deep-validation evidence", "Evidence removed", 1)
            )

    def test_validation_requires_release_managed_device_runtime_gate(self) -> None:
        workflow = (workflow_contract.ROOT / ".github/workflows/production-verification.yml").read_text(
            encoding="utf-8"
        )
        with self.assertRaisesRegex(RuntimeError, "managed-device smoke gate"):
            workflow_contract.verify_validation(
                workflow.replace("scripts/android/run_release_managed_device_smoke.sh", "smoke-removed", 1)
            )

    def test_candidate_preflight_requires_reviewed_managed_device_image(self) -> None:
        workflow = (workflow_contract.ROOT / ".github/workflows/testing-candidate.yml").read_text(
            encoding="utf-8"
        )
        with self.assertRaisesRegex(RuntimeError, "managed-device smoke gate"):
            workflow_contract.verify_candidate(
                workflow.replace("system-images;android-35;google_apis;x86_64", "unreviewed-image", 1)
            )

    def test_managed_device_runner_cannot_use_production_signing_material(self) -> None:
        script_path = (
            workflow_contract.ROOT / "scripts/android/run_release_managed_device_smoke.sh"
        )
        original = script_path.read_text(encoding="utf-8")
        with patch.object(
            Path,
            "read_text",
            return_value=original + "\nPARLOR_ANDROID_KEYSTORE_PATH=forbidden\n",
        ):
            with self.assertRaisesRegex(RuntimeError, "production signing material"):
                workflow_contract.verify_android_runtime_script()

    def test_managed_device_runner_requires_both_release_and_navigation_lanes(self) -> None:
        script_path = workflow_contract.ROOT / "scripts/android/run_release_managed_device_smoke.sh"
        original = script_path.read_text(encoding="utf-8")
        for token in (
            "productionAndroidRuntimeCheck",
            "-Pparlor.androidRuntimeTestVariant=release",
            "productionAndroidNavigationRuntimeCheck",
            "-Pparlor.androidRuntimeTestVariant=debug",
            '"${navigation_command[@]}"',
            "android-navigation-device-supervision.json",
        ):
            with self.subTest(token=token), patch.object(
                Path, "read_text", return_value=original.replace(token, "removed")
            ):
                with self.assertRaisesRegex(RuntimeError, "managed-device runner is missing"):
                    workflow_contract.verify_android_runtime_script()

    def test_candidate_build_number_claim_cannot_be_removed(self) -> None:
        workflow = (workflow_contract.ROOT / ".github/workflows/testing-candidate.yml").read_text(
            encoding="utf-8"
        )
        with self.assertRaisesRegex(RuntimeError, "build-once recovery"):
            workflow_contract.verify_candidate(
                workflow.replace("assert-candidate-claim-exclusive", "claim-check-removed", 1)
            )

    def test_candidate_claim_transaction_cannot_be_scoped_per_sha(self) -> None:
        workflow = (workflow_contract.ROOT / ".github/workflows/testing-candidate.yml").read_text(
            encoding="utf-8"
        )
        broken = workflow.replace(
            "group: parlor-store-candidate-claim",
            "group: parlor-store-candidate-${{ inputs.candidate_sha }}",
            1,
        )
        with self.assertRaisesRegex(RuntimeError, "claim check/create transaction"):
            workflow_contract.verify_candidate(broken)

    def test_candidate_claim_requires_a_secretless_protected_environment(self) -> None:
        workflow = (workflow_contract.ROOT / ".github/workflows/testing-candidate.yml").read_text(
            encoding="utf-8"
        )
        with self.assertRaisesRegex(RuntimeError, "testing-candidate environment"):
            workflow_contract.verify_candidate(
                workflow.replace("    environment: testing-candidate\n", "", 1)
            )
        poisoned = workflow.replace(
            "    environment: testing-candidate\n",
            "    environment: testing-candidate\n    env:\n      BAD: ${{ secrets.STORE_KEY }}\n",
            1,
        )
        with self.assertRaisesRegex(RuntimeError, "must not receive or reference Store secrets"):
            workflow_contract.verify_candidate(poisoned)

    def test_release_policy_includes_the_candidate_control_environment(self) -> None:
        policy = json.loads(
            (workflow_contract.ROOT / "config/release-policy.json").read_text(encoding="utf-8")
        )
        self.assertEqual(
            policy["github"]["environments"]["candidate_control"],
            "testing-candidate",
        )

    def test_external_partial_rerun_evidence_cannot_be_removed(self) -> None:
        workflow = (
            workflow_contract.ROOT / ".github/workflows/testing-external-promotion.yml"
        ).read_text(encoding="utf-8")
        with self.assertRaisesRegex(RuntimeError, "partial rerun"):
            workflow_contract.verify_external_receipt_attestations(
                workflow.replace("create-external-evidence", "evidence-removed", 1)
            )

    def test_mutable_action_reference_is_rejected(self) -> None:
        with self.assertRaises(RuntimeError):
            workflow_contract.verify_action_pins("bad.yml", "steps:\n  - uses: actions/checkout@v4\n")

    def test_installed_app_workflow_rejects_changes_to_custody_or_runner(self) -> None:
        name = "installed-app-suite.yml"
        text = (workflow_contract.WORKFLOWS / name).read_text()
        workflow_contract.verify_installed_app_suite(text)
        for original, replacement in (
            ("workflow_dispatch:", "push:"),
            ("social-features, ", ""),
            ("ubuntu-24.04", "self-hosted"),
            ("actions: read", "actions: write"),
            ("transport: local", "transport: cloudflare-quick"),
        ):
            with self.subTest(replacement=replacement), self.assertRaises(RuntimeError):
                workflow_contract.verify_installed_app_suite(text.replace(original, replacement, 1))

    def test_installed_app_extra_action_pins_are_scoped_to_the_lab(self) -> None:
        uses = "- uses: actions/setup-python@6d4fd22b20465ccc0f7354476588e8df7c9ca0e0 # v6.3.0"
        workflow_contract.verify_action_pins("installed-app-suite.yml", uses)
        with self.assertRaisesRegex(RuntimeError, "outside the reviewed allowlist"):
            workflow_contract.verify_action_pins("production-promotion.yml", uses)

    def test_gradle_oci_seed_job_is_restricted_to_trusted_main_with_no_secrets(self) -> None:
        workflow = (workflow_contract.ROOT / ".github/workflows/production-verification.yml").read_text()
        seed = workflow_contract.validation_job(workflow, "seed-gradle-deps")
        for original, replacement in (
            ("if: github.event_name == 'push' && github.ref == 'refs/heads/main'", "if: always()"),
            ("runs-on: ubuntu-24.04", "runs-on: macos-15"),
            ("GH_TOKEN: ${{ github.token }}", "GH_TOKEN: ${{ secrets.APPLE_LINUX_AGE_IDENTITY }}"),
            ("~/.gradle/wrapper/dists", "~/.gradle/caches/build-cache-1"),
        ):
            mutated = workflow.replace(seed, seed.replace(original, replacement, 1), 1)
            self.assertNotEqual(mutated, workflow, original)
            with self.subTest(original=original), self.assertRaises(RuntimeError):
                workflow_contract.verify_validation(mutated)

    def test_installed_visual_review_rejects_viewport_and_evidence_contract_changes(self) -> None:
        text = (workflow_contract.WORKFLOWS / "installed-app-suite.yml").read_text()
        workflow_contract.verify_installed_app_suite(text)
        for original, replacement in (
            (", visual-review]", "]"),
            ("LAB_VIEWPORT: ${{ matrix.viewport }}", "LAB_VIEWPORT: small"),
            ("if: always() && inputs.suite == 'visual-review'", "if: success() && inputs.suite == 'visual-review'"),
            ("installed-visual-${{ matrix.target }}-${{ matrix.viewport }}-", "installed-visual-${{ matrix.target }}-"),
            ("path: ${{ runner.temp }}/parlor-visual/", "path: ${{ runner.temp }}/"),
            ("if: always()\n        timeout-minutes: 4", "if: success()\n        timeout-minutes: 4"),
        ):
            with self.subTest(original=original), self.assertRaises(RuntimeError):
                self.assertIn(original, text)
                workflow_contract.verify_installed_app_suite(text.replace(original, replacement, 1))

    def test_unreviewed_workflow_file_is_rejected(self) -> None:
        with TemporaryDirectory() as directory:
            workflows = Path(directory)
            for name in workflow_contract.EXPECTED:
                (workflows / name).write_text("name: reviewed\n", encoding="utf-8")
            (workflows / "unreviewed.yml").write_text("name: bypass\n", encoding="utf-8")
            with patch.object(workflow_contract, "WORKFLOWS", workflows):
                with self.assertRaisesRegex(RuntimeError, "Unreviewed workflow"):
                    workflow_contract.load_files()

    def test_production_build_command_is_rejected(self) -> None:
        with self.assertRaises(RuntimeError):
            workflow_contract.verify_promotions(
                "bad.yml",
                "candidate_run_id candidate_run_attempt fetch-artifact verify-source xcodebuild",
            )

    def test_production_push_trigger_is_rejected(self) -> None:
        with self.assertRaises(RuntimeError):
            workflow_contract.verify_store_workflow(
                "bad.yml",
                "workflow_dispatch:\npush:\npermissions:\n contents: read\ntimeout-minutes: 1\nenvironment: production\n",
            )

    def test_missing_shared_store_lock_is_rejected(self) -> None:
        workflows = {
            name: "group: parlor-google-play-production-identity\n"
            "group: parlor-app-store-connect-production-identity"
            for name in workflow_contract.STORE_WORKFLOWS
        }
        workflows["testing-candidate.yml"] = "group: parlor-google-play-production-identity"
        with self.assertRaises(RuntimeError):
            workflow_contract.verify_store_serialization(workflows)

    def test_store_workflow_without_identity_ownership_gate_is_rejected(self) -> None:
        workflow = (
            workflow_contract.ROOT / ".github/workflows/testing-candidate.yml"
        ).read_text(encoding="utf-8")
        with self.assertRaisesRegex(RuntimeError, "identity ownership"):
            workflow_contract.verify_store_workflow(
                "testing-candidate.yml",
                workflow.replace("assert-store-identity-approved", "identity-check-removed", 1),
            )

    def test_every_store_workflow_job_is_repository_disabled(self) -> None:
        for name in sorted(workflow_contract.STORE_WORKFLOWS):
            with self.subTest(workflow=name):
                workflow = (workflow_contract.WORKFLOWS / name).read_text(encoding="utf-8")
                broken = workflow.replace(
                    workflow_contract.DISABLED_STORE_JOB_CONDITION,
                    "if: ${{ true }}",
                    1,
                )
                with self.assertRaisesRegex(RuntimeError, "must remain repository-disabled"):
                    workflow_contract.verify_store_jobs_disabled(name, broken)

    def test_new_store_workflow_job_cannot_omit_the_release_stop(self) -> None:
        workflow = (
            workflow_contract.ROOT / ".github/workflows/testing-candidate.yml"
        ).read_text(encoding="utf-8")
        broken = workflow + "\n  bypass:\n    runs-on: ubuntu-24.04\n"
        with self.assertRaisesRegex(RuntimeError, "Store job 'bypass'"):
            workflow_contract.verify_store_jobs_disabled("testing-candidate.yml", broken)

    def test_release_tool_download_failure_cannot_false_pass(self) -> None:
        script = (
            workflow_contract.ROOT / "scripts/release/validate_release_system.sh"
        ).read_text(encoding="utf-8")
        broken = script.replace("return 2", "return", 1)
        with self.assertRaisesRegex(RuntimeError, "lose the failing command status"):
            workflow_contract.verify_tool_downloader(broken)

    def test_release_system_enforces_review_inventory_freshness(self) -> None:
        script = (
            workflow_contract.ROOT / "scripts/release/validate_release_system.sh"
        ).read_text(encoding="utf-8")
        workflow_contract.verify_review_inventory_gate(script)
        broken = script.replace(
            "python3 scripts/generate_review_inventory.py --check",
            "",
            1,
        )
        with self.assertRaisesRegex(RuntimeError, "review-inventory freshness"):
            workflow_contract.verify_review_inventory_gate(broken)

    def test_review_inventory_gate_has_full_git_history(self) -> None:
        workflow = (
            workflow_contract.ROOT / ".github/workflows/production-verification.yml"
        ).read_text(encoding="utf-8")
        broken = workflow.replace(
            "fetch-depth: ${{ matrix.lane != 'common-and-package' && 1 || 0 }}",
            "fetch-depth: 1",
            1,
        )
        self.assertNotEqual(broken, workflow)
        before_other_job, other_jobs = broken.split("\n  desktop-linux-arm64:", 1)
        broken = before_other_job + "\n  desktop-linux-arm64:" + other_jobs.replace(
            "fetch-depth: 1",
            "fetch-depth: 0",
            1,
        )
        with self.assertRaisesRegex(RuntimeError, "full Git history"):
            workflow_contract.verify_validation(broken)

    def test_apple_signing_and_upload_scripts_require_identity_approval(self) -> None:
        for name in ("build_ios_candidate.sh", "upload_ios_candidate.sh"):
            with self.subTest(script=name):
                script = (
                    workflow_contract.ROOT / "scripts/release" / name
                ).read_text(encoding="utf-8")
                self.assertIn("assert-store-identity-approved --platform ios", script)

    def test_promotion_without_candidate_attestation_is_rejected(self) -> None:
        with self.assertRaises(RuntimeError):
            workflow_contract.verify_promotions(
                "bad.yml",
                "candidate_run_id candidate_run_attempt fetch-artifact verify-source",
            )

    def test_production_without_external_receipt_attestation_is_rejected(self) -> None:
        with self.assertRaises(RuntimeError):
            workflow_contract.verify_production(
                "platform: android ios both\nrefs/heads/release\nproduction-android\nproduction-ios\n"
                "external-receipt\nexternal_run_id\n",
            )

    def test_production_without_its_own_receipt_attestations_is_rejected(self) -> None:
        workflow = (workflow_contract.ROOT / ".github/workflows/production-promotion.yml").read_text(
            encoding="utf-8"
        )
        workflow = workflow.replace(
            "subject-path: build/release-promotion/production-ios-receipt.json",
            "subject-path: build/release-promotion/not-the-ios-production-receipt.json",
        )
        with self.assertRaises(RuntimeError):
            workflow_contract.verify_production(workflow)

    def test_ios_signing_key_is_created_exclusively_inside_a_private_directory(self) -> None:
        tool = (workflow_contract.ROOT / "scripts/release/ios_candidate_linux.py").read_text(encoding="utf-8")
        self.assertIn("os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600", tool)
        # The Linux signer embeds the profile in the copied app; nothing is installed into a shared
        # per-user profile directory, so there is no preexisting profile to refuse or delete.
        self.assertNotIn("Provisioning Profiles", tool)

    def test_ios_signing_cleanup_is_fail_closed(self) -> None:
        script = (workflow_contract.ROOT / "scripts/release/build_ios_candidate.sh").read_text(encoding="utf-8")
        self.assertIn("cleanup_status=0", script)
        self.assertIn('exit "$cleanup_status"', script)
        self.assertIn("trap 'cleanup $?' EXIT", script)
        self.assertNotIn("|| true", script)

    def test_ios_signing_subprocesses_do_not_inherit_source_signing_secrets(self) -> None:
        tool = (workflow_contract.ROOT / "scripts/release/ios_candidate_linux.py").read_text(encoding="utf-8")
        sign = tool.index('run(["xtool", "sign"')
        self.assertLess(tool.index('key.startswith(("PARLOR_APPLE_", "APP_STORE_CONNECT_", "API_KEY"))'), sign)
        for token in (
            'os.environ.pop("PARLOR_APPLE_CERTIFICATE_PASSWORD")',
            'os.environ.pop("PARLOR_APPLE_CERTIFICATE_P12_PATH")',
            'os.environ.pop("PARLOR_APPLE_PROFILE_PATH")',
        ):
            self.assertIn(token, tool)
        script = (workflow_contract.ROOT / "scripts/release/build_ios_candidate.sh").read_text(encoding="utf-8")
        self.assertNotIn("xcodebuild", script)
        for token in (
            "unset PARLOR_APPLE_CERTIFICATE_PASSWORD",
            "unset PARLOR_APPLE_CERTIFICATE_P12_PATH",
            "unset PARLOR_APPLE_PROFILE_PATH",
        ):
            self.assertIn(token, script)

    def test_ios_artifact_validator_enforces_pinned_store_toolchain(self) -> None:
        script = (workflow_contract.ROOT / "scripts/release/validate_ios_artifact.sh").read_text(encoding="utf-8")
        self.assertIn('exec python3 "$repo_root/scripts/release/ios_candidate_linux.py" validate', script)
        tool = (workflow_contract.ROOT / "scripts/release/ios_candidate_linux.py").read_text(encoding="utf-8")
        for token in (
            '"DTXcodeBuild": expected["xcode_build"]',
            "DTSDKName",
            '"MinimumOSVersion": expected["deployment_target"]',
            "LC_BUILD_VERSION",
            'platform != "IOS"',
            "macho_minimum_os_versions",
        ):
            self.assertIn(token, tool)

    def test_all_release_temporary_directories_use_signal_safe_cleanup(self) -> None:
        for name in (
            "build_ios_candidate.sh",
            "upload_ios_candidate.sh",
            "validate_android_artifact.sh",
            "validate_release_system.sh",
        ):
            with self.subTest(script=name):
                script = (workflow_contract.ROOT / "scripts/release" / name).read_text(encoding="utf-8")
                self.assertIn("trap 'cleanup $?' EXIT", script)
                self.assertIn("trap 'exit 130' INT", script)
                self.assertIn("trap 'exit 143' TERM", script)
        # validate_ios_artifact.sh execs the Python validator, whose TemporaryDirectory work trees unwind
        # through SIGTERM/SIGINT handlers that raise SystemExit.
        tool = (workflow_contract.ROOT / "scripts/release/ios_candidate_linux.py").read_text(encoding="utf-8")
        self.assertIn("signal.signal(signal.SIGTERM, terminate)", tool)
        self.assertIn("signal.signal(signal.SIGINT, terminate)", tool)

    def test_ios_upload_uses_the_build_upload_api_and_removes_raw_response(self) -> None:
        script = (workflow_contract.ROOT / "scripts/release/upload_ios_candidate.sh").read_text(encoding="utf-8")
        self.assertIn('store_api.py" apple-upload-build', script)
        self.assertIn('rm -f "$raw_response"', script)
        self.assertNotIn("altool", script)
        self.assertNotIn("export HOME=", script)


if __name__ == "__main__":
    unittest.main()
