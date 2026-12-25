"""Synthetic ownership controls only; never launches a native worker or simulator."""
from __future__ import annotations

import hashlib
import json
import os
import re
import sys
import unittest
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest.mock import Mock, patch

ROOT = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(ROOT))
from scripts.ci import apple_verification_hygiene as apple
from scripts.ci import linux_worker_identity as native
from scripts.ci import verification_hygiene as hygiene

UID = getattr(os, "getuid", lambda: 501)()
TRACKING = "github_01234567-89ab-cdef-0123-456789abcdef"
APPLICATION = apple.LINUX_X86SIM_ROOT / "1.1.13"
WORKER = str(APPLICATION / apple.LINUX_WORKER_PATHS[1])
TASK = {"GITHUB_RUN_ID": "123", "GITHUB_RUN_ATTEMPT": "1", "GITHUB_JOB": "ios-shard-1"}


def identity(pid=100, started=(2, 0), command=WORKER, generation=1):
    return native.ProcessIdentity(pid, UID, started, command, (pid, generation))


_LINUX_HOST = (patch.object(apple, "LINUX", True), patch.object(hygiene, "APPLE_LINUX_HOST", True))


def setUpModule():
    # Apple ownership runs only on ubuntu-24.04; pin that host regardless of the test machine.
    for target in _LINUX_HOST:
        target.start()


def tearDownModule():
    for target in _LINUX_HOST:
        target.stop()


class Clock:
    def __init__(self):
        self.now = 0.0

    def __call__(self):
        return self.now

    def sleep(self, seconds):
        self.now += seconds


class Workers:
    def __init__(self, values=(), marker=TRACKING, retire_on=15):
        self.values = {value.pid: value for value in values}
        self.marker, self.retire_on = marker, retire_on
        self.signals = []

    def lifetimes(self):
        return [value.lifetime for value in self.values.values()]

    def snapshot(self, application, baseline):
        return list(self.values.values())

    def read(self, pid):
        return self.values.get(pid)

    def tracking_id(self, value):
        return self.marker

    def signal(self, value, signum):
        if self.read(value.pid) != value:
            raise RuntimeError("Synthetic identity changed before signal")
        self.signals.append((value, signum))
        if signum == self.retire_on:
            self.values.pop(value.pid, None)
        return True


class WorkerOwnershipTest(unittest.TestCase):
    def setUp(self):
        self.claim = {"application": str(APPLICATION), "workers": [WORKER], "baseline": [],
                      "not_before_us": 1000000, "uid": UID,
                      "tracking_sha256": apple.digest(TRACKING)}
        self.clock = Clock()

    def stop(self, backend):
        return apple.stop_workers(self.claim, backend, TRACKING, self.clock, self.clock.sleep)

    def test_exact_owned_worker_receives_token_bound_term_and_is_observed_absent(self):
        backend = Workers([identity()])
        receipt = self.stop(backend)
        self.assertEqual(receipt["result"], "PASS", receipt)
        self.assertEqual(backend.signals, [(identity(), 15)])
        self.assertFalse(backend.values)
        self.assertEqual(len(receipt["events"]), 1)

    def test_preexisting_lifetime_never_receives_signal_even_with_matching_marker(self):
        value = identity()
        self.claim["baseline"] = [value.lifetime]
        backend = Workers([value])
        self.assertEqual(self.stop(backend)["result"], "PASS")
        self.assertEqual(backend.signals, [])
        self.assertIn(value.pid, backend.values)

    def test_baseline_scan_race_does_not_claim_process_predating_cycle(self):
        backend = Workers([identity(started=(0, 999999))])
        self.assertEqual(self.stop(backend)["result"], "PASS")
        self.assertEqual(backend.signals, [])

    def test_different_marker_is_excluded_without_substring_matching(self):
        for marker in ("prefix" + TRACKING, TRACKING + "suffix", "other-job"):
            with self.subTest(marker=marker):
                backend = Workers([identity()], marker=marker)
                receipt = self.stop(backend)
                self.assertEqual(receipt["result"], "PASS")
                self.assertEqual(receipt["excluded_lifetimes"], 1)
                self.assertEqual(backend.signals, [])

    def test_missing_marker_is_explicit_failure_not_ownership(self):
        backend = Workers([identity()], marker=None)
        receipt = self.stop(backend)
        self.assertEqual(receipt["result"], "FAIL")
        self.assertIn("no readable", receipt["errors"][0]["error"])
        self.assertEqual(backend.signals, [])

    def test_unknown_executable_inside_the_pinned_application_fails_without_signal(self):
        backend = Workers([identity(command=str(APPLICATION / "darling/bin/unknown-worker"))])
        receipt = self.stop(backend)
        self.assertEqual(receipt["result"], "FAIL")
        self.assertIn("Unrecognized", receipt["errors"][0]["error"])
        self.assertEqual(backend.signals, [])

    def test_pinned_x86sim_workers_are_admitted_only_at_their_exact_paths(self):
        self.claim["workers"] = [str(APPLICATION / path) for path in apple.LINUX_WORKER_PATHS]
        for relative in apple.LINUX_WORKER_PATHS:
            with self.subTest(relative=relative):
                value = identity(command=str(APPLICATION / relative))
                backend = Workers([value])
                receipt = self.stop(backend)
                self.assertEqual(receipt["result"], "PASS", receipt)
                self.assertEqual(backend.signals, [(value, 15)])
                self.assertEqual(receipt["events"][0]["executable"], relative)
        for path in ("darling/bin/darlingserver-copy", "darling/sbin/darling", "linux/mtlvk/target/debug/mtlvk"):
            with self.subTest(path=path):
                backend = Workers([identity(command=str(APPLICATION / path))])
                self.assertEqual(self.stop(backend)["result"], "FAIL")
                self.assertEqual(backend.signals, [])

    def test_exact_worker_path_cannot_authorize_another_uid(self):
        value = identity()._replace(uid=UID + 1)
        backend = Workers([value])
        backend.tracking_id = Mock(side_effect=AssertionError("Foreign worker must not be inspected"))
        self.assertEqual(self.stop(backend)["result"], "FAIL")
        self.assertEqual(backend.signals, [])
        backend.tracking_id.assert_not_called()

    def test_marker_change_after_term_revokes_the_grant(self):
        backend = Workers([identity()], retire_on=None)
        original = backend.signal

        def revoke(worker, signum):
            original(worker, signum)
            backend.marker = "another-job"
            return True

        backend.signal = revoke
        self.assertEqual(self.stop(backend)["result"], "FAIL")
        self.assertEqual(backend.signals, [(identity(), 15)])

    def test_unknown_worker_receipt_retains_only_bounded_sdk_relative_executable(self):
        relative = "darling/libexec/unreviewed-worker"
        backend = Workers([identity(command=str(APPLICATION / relative))])
        receipt = self.stop(backend)
        self.assertEqual(receipt["result"], "FAIL")
        self.assertEqual(receipt["errors"][0]["executable"], relative)
        self.assertNotIn(TRACKING, json.dumps(receipt))
        self.assertNotIn(str(APPLICATION), json.dumps(receipt))
        self.assertEqual(backend.signals, [])

    def test_worker_receipt_omits_foreign_ambiguous_control_and_oversized_paths(self):
        commands = ("/private/DO_NOT_RETAIN/darlingserver", str(APPLICATION) + "/darling/../private",
                    str(APPLICATION) + "/darling//worker", str(APPLICATION) + "/darling/worker\nPRIVATE",
                    str(APPLICATION) + "/darling/" + "x" * 513)
        for command in commands:
            with self.subTest(command=command):
                backend = Workers([identity(command=command)])
                receipt = self.stop(backend)
                self.assertEqual(receipt["result"], "FAIL")
                self.assertNotIn("executable", receipt["errors"][0])
                self.assertNotIn("DO_NOT_RETAIN", json.dumps(receipt))
                self.assertNotIn("PRIVATE", json.dumps(receipt))
                self.assertEqual(backend.signals, [])

    def test_denied_identity_api_fails_without_numeric_pid_fallback(self):
        backend = Workers([identity()])
        backend.snapshot = Mock(side_effect=RuntimeError("Native API denied"))
        self.assertEqual(self.stop(backend)["result"], "FAIL")
        self.assertEqual(backend.signals, [])

    def test_generation_or_executable_change_revokes_admitted_grant(self):
        for changed in (identity(generation=2), identity(command="/unrelated/executable")):
            with self.subTest(changed=changed):
                backend = Workers([identity()], retire_on=None)
                original = backend.signal

                def change(value, signum):
                    original(value, signum)
                    backend.values[value.pid] = changed
                    return True

                backend.signal = change
                receipt = self.stop(backend)
                self.assertEqual(receipt["result"], "FAIL")
                self.assertEqual(backend.signals, [(identity(), 15)])

    def test_pid_reuse_before_first_signal_does_not_inherit_tracking_proof(self):
        backend = Workers([identity()])

        def recycled(value):
            backend.values[value.pid] = identity(started=(3, 0), generation=2)
            return TRACKING

        backend.tracking_id = recycled
        receipt = self.stop(backend)
        self.assertEqual(receipt["result"], "FAIL")
        self.assertEqual(backend.signals, [])

    def test_matching_worker_can_require_kill_and_survivor_is_failure(self):
        for retire_on, expected in ((9, "PASS"), (None, "FAIL")):
            with self.subTest(retire_on=retire_on):
                backend = Workers([identity()], retire_on=retire_on)
                receipt = self.stop(backend)
                self.assertEqual(receipt["result"], expected, receipt)
                self.assertEqual([signum for _, signum in backend.signals], [15, 9])
                self.assertLessEqual(self.clock.now, 25)

    def test_flood_ceiling_fails_before_signaling(self):
        backend = Workers([identity(pid=100 + index) for index in range(apple.MAX_WORKERS + 1)])
        self.assertEqual(self.stop(backend)["result"], "FAIL")
        self.assertEqual(backend.signals, [])

    def test_changed_runner_marker_cannot_authorize_cleanup(self):
        backend = Workers([identity()])
        with self.assertRaisesRegex(RuntimeError, "tracking identity changed"):
            apple.stop_workers(self.claim, backend, TRACKING + "changed", self.clock, self.clock.sleep)
        self.assertEqual(backend.signals, [])


class AppleCycleAndOutputGateTest(unittest.TestCase):
    """Swift-host lane: its x86sim device is deleted before task-owned workers are stopped."""
    JOB = "ios-shard-1"

    def setUp(self):
        temp = TemporaryDirectory(prefix="parlor-apple-ci-cycle-control-")
        self.addCleanup(temp.cleanup)
        self.base = Path(temp.name).resolve()
        self.root = self.base / "checkout"
        self.root.mkdir()
        self.prefix = self.base / "ci"
        self.claim_path = self.base / "ci-ownership.json"
        self.task = {**TASK, "GITHUB_JOB": self.JOB}
        self.cycles = hygiene.apple_cycles(self.task)
        self.primary, self.secondary = self.cycles[0], self.cycles[-1]
        self.source = {"root": str(self.root), "head": "a" * 40, "tree": "b" * 40}
        self.identity = {**self.source, "outputs": ["build"]}
        self.upload = {"outcome": "success", "artifact_id": "123", "artifact_digest": "c" * 64}
        self.config = {"application": str(APPLICATION), "executor": "x86sim-translated-linux-x86_64",
                       "workers": [WORKER], "tracking_sha256": apple.digest(TRACKING), "uid": UID}
        for target, replacement in ((hygiene, {"source_identity": Mock(return_value=self.identity),
                                              "git": Mock(return_value=""),
                                              "stop_gradle": Mock(return_value={"exit_code": 0})}),
                                    (apple, {"configuration": Mock(return_value=self.config)})):
            current = patch.multiple(target, **replacement)
            current.start()
            self.addCleanup(current.stop)
        current = patch.dict(os.environ, {"RUNNER_TRACKING_ID": TRACKING})
        current.start()
        self.addCleanup(current.stop)
        hygiene.prepare(self.root, self.claim_path, self.task)
        (self.root / "build").mkdir()
        (self.root / "build/test.xml").write_text("preserve required evidence")

    def prepare_cycle(self, cycle):
        prefix = apple.cycle_prefix(self.prefix, cycle)
        apple.prepare(self.root, prefix, self.task, cycle, Workers(), self.config)
        return prefix

    def owns(self, cycle):
        return apple.owns_simulator(self.task, cycle)

    def test_cancelled_build_finalizes_gradle_device_then_workers_in_order(self):
        prefix = self.prepare_cycle(self.secondary)
        order = []
        hygiene.stop_gradle.side_effect = lambda root: order.append("gradle") or {"exit_code": 0}
        with patch.object(apple, "stop_workers", side_effect=lambda *args: order.append("workers") or {"result": "PASS"}), \
                patch.object(apple.x86sim_device, "cleanup", side_effect=lambda *args: order.append("device") or {"result": "PASS"}):
            receipt = apple.finish(self.root, prefix, self.task, self.secondary, "success", "cancelled",
                                   backend_factory=Workers, simulator_factory=Mock)
        self.assertEqual(receipt["result"], "PASS", receipt)
        self.assertEqual(receipt["run_outcome"], "cancelled")
        self.assertEqual(order, ["gradle", "device", "workers"] if self.owns(self.secondary) else ["gradle", "workers"])
        self.assertEqual(receipt["order"], ["simulator", "workers"])
        self.assertNotIn("workers_before_simulator", receipt)
        if not self.owns(self.secondary):
            self.assertEqual(receipt["simulator"], {"result": "NOT_APPLICABLE"})

    def test_failed_device_deletion_and_surviving_workers_fail_closed(self):
        # A failed device deletion leaves markerless guests, so the worker check fails closed too.
        prefix = self.prepare_cycle(self.secondary)
        with patch.object(apple.x86sim_device, "cleanup", side_effect=RuntimeError("delete failed")) as cleanup, \
                patch.object(apple, "stop_workers", return_value={"result": "FAIL"}):
            receipt = apple.finish(self.root, prefix, self.task, self.secondary, "success", "failure",
                                   backend_factory=Workers, simulator_factory=Mock)
        self.assertEqual(receipt["result"], "FAIL")
        owned = self.owns(self.secondary)
        self.assertEqual({error.get("component") for error in receipt["errors"]},
                         {"simulator", "workers"} if owned else {"workers"})
        self.assertEqual(cleanup.called, owned)

    def test_simulator_journal_in_a_non_owning_cycle_fails(self):
        cycle = next((cycle for cycle in self.cycles if not self.owns(cycle)), None)
        if cycle is None:
            self.skipTest("every cycle of this job owns its device")
        prefix = self.prepare_cycle(cycle)
        apple.x86sim_device.paths(prefix)[0].write_text("{}")
        with patch.object(apple, "stop_workers", return_value={"result": "PASS"}), \
                patch.object(apple.x86sim_device, "cleanup") as cleanup:
            receipt = apple.finish(self.root, prefix, self.task, cycle, "success", "success",
                                   backend_factory=Workers, simulator_factory=Mock)
        self.assertEqual(receipt["result"], "FAIL")
        cleanup.assert_not_called()

    def test_failed_prepare_cannot_adopt_old_same_task_claim_and_skipped_is_not_pass(self):
        prefix = self.prepare_cycle(self.primary)
        for preparation, run in (("failure", "skipped"), ("cancelled", "skipped"), ("skipped", "skipped")):
            receipt = apple.finish(self.root, prefix, self.task, self.primary, preparation, run,
                                   backend_factory=Mock(side_effect=AssertionError("must not instantiate native backend")))
            self.assertEqual(receipt["result"], "FAIL")
        fresh = apple.cycle_prefix(Path(str(self.prefix) + "-unprepared"), self.secondary)
        receipt = apple.finish(self.root, fresh, self.task, self.secondary, "skipped", "skipped")
        self.assertEqual(receipt["result"], "NOT_RUN")
        self.assertEqual(receipt["gradle_stop"]["exit_code"], 0)

    def receipts(self):
        outcomes = {}
        for cycle in self.cycles:
            prefix = self.prepare_cycle(cycle)
            claim_hash = hashlib.sha256(apple.claim_path(prefix).read_bytes()).hexdigest()
            receipt = {"schema": 1, "task": self.task, "cycle": cycle, "source": self.source,
                       "prepare_outcome": "success", "run_outcome": "success", "result": "PASS",
                       "errors": [], "gradle_stop": {"exit_code": 0}, "claim_sha256": claim_hash,
                       "order": ["simulator", "workers"], "workers": {"result": "PASS"},
                       "simulator": {"result": "PASS" if self.owns(cycle) else "NOT_APPLICABLE"}}
            hygiene.write_new(Path(str(self.prefix) + "-stop-" + cycle + ".json"), receipt)
            outcomes[cycle] = {"prepare": "success", "run": "success", "finish": "success"}
        return outcomes

    def cleanup_outputs(self, outcomes):
        return hygiene.cleanup(self.root, self.claim_path, self.task, self.upload, "success", outcomes)

    def test_complete_source_bound_native_receipts_allow_output_cleanup_after_upload(self):
        outcomes = self.receipts()
        receipt = self.cleanup_outputs(outcomes)
        self.assertEqual(receipt["result"], "PASS", receipt)
        self.assertFalse((self.root / "build").exists())
        self.assertEqual(set(receipt["apple_cleanup"]), set(self.cycles))

    def test_absent_failed_stale_or_unexecuted_native_cleanup_retains_output_evidence(self):
        outcomes = self.receipts()
        self.assertEqual(self.cleanup_outputs(None)["result"], "FAIL")
        for outcome in ("failure", "cancelled", "skipped", ""):
            changed = {**outcomes, self.secondary: {**outcomes[self.secondary], "finish": outcome}}
            self.assertEqual(self.cleanup_outputs(changed)["result"], "FAIL")
        path = Path(str(self.prefix) + "-stop-" + self.secondary + ".json")
        original = json.loads(path.read_text())
        wrong_device = "NOT_APPLICABLE" if self.owns(self.secondary) else "PASS"
        for change in ({"workers": {"result": "FAIL"}}, {"source": {**self.source, "head": "d" * 40}},
                       {"claim_sha256": "e" * 64}, {"simulator": {"result": "NOT_CREATED"}},
                       {"simulator": {"result": wrong_device}}, {"gradle_stop": {"exit_code": 1}},
                       {"result": "NOT_RUN"}, {"order": ["workers", "simulator"]},
                       {"workers_before_simulator": {"result": "PASS"}},
                       {"task": {**self.task, "GITHUB_JOB": "ios-release-simulator" if self.JOB == "ios-shard-1" else "ios-shard-1"}}):
            path.write_text(json.dumps({**original, **change}))
            receipt = self.cleanup_outputs(outcomes)
            self.assertEqual(receipt["result"], "FAIL", change)
            self.assertEqual(receipt["removed"], [])
            self.assertEqual((self.root / "build/test.xml").read_text(), "preserve required evidence")
        path.write_text(json.dumps({key: value for key, value in original.items() if key != "order"}))
        self.assertEqual(self.cleanup_outputs(outcomes)["result"], "FAIL")

    def test_receipts_are_only_admitted_on_a_linux_host(self):
        outcomes = self.receipts()
        with patch.object(hygiene, "APPLE_LINUX_HOST", False):
            receipt = self.cleanup_outputs(outcomes)
        self.assertEqual(receipt["result"], "FAIL")
        self.assertEqual(receipt["removed"], [])
        self.assertEqual((self.root / "build/test.xml").read_text(), "preserve required evidence")

    def test_wrong_jobs_cycles_and_simulator_commands_never_admit_native_resources(self):
        cases = (("ios-shard-1", "apple-wrapper"), ("ios-shard-1", "apple-aggregate"), ("ios-shard-2", "apple-app-build"),
                 ("ios-app-build", "apple-ui"), ("ios-app-build", "apple-aggregate"), ("ios-kmp", "apple-ui"),
                 ("ios-release-simulator", "apple-ui"), ("ios-release-simulator", "apple-static-analysis"),
                 ("ios-release-device", "apple-wrapper"), (self.JOB, "unknown-cycle"), ("ios", "apple-ui"),
                 ("ios-other", "apple-aggregate"), ("ios-protection-probe", "apple-aggregate"), ("desktop-macos-x64", "apple-aggregate"))
        for job, cycle in cases:
            task = {**TASK, "GITHUB_JOB": job}
            backend = Mock()
            with self.subTest(job=job, cycle=cycle):
                with self.assertRaises(RuntimeError):
                    apple.prepare(self.root, self.prefix, task, cycle, backend, self.config)
                backend.lifetimes.assert_not_called()
                with patch.object(apple.x86sim_device, "read_record") as read, self.assertRaises(RuntimeError):
                    apple.validate_claim(self.root, self.prefix, task, cycle, self.config)
                read.assert_not_called()
                with patch.object(apple, "stop_workers") as workers, patch.object(apple.x86sim_device, "cleanup") as simulator:
                    receipt = apple.finish(self.root, self.prefix, task, cycle, "skipped", "skipped", backend_factory=backend)
                self.assertEqual(receipt["result"], "FAIL")
                self.assertEqual(receipt["gradle_stop"]["exit_code"], 0)
                workers.assert_not_called()
                simulator.assert_not_called()
                backend.assert_not_called()
                if job.startswith("ios") and job not in hygiene.APPLE_JOB_CYCLES:
                    with self.assertRaisesRegex(RuntimeError, "Unknown Apple verification job"):
                        hygiene.prepare(self.root, self.base / "unknown-claim.json", task)
                    result = hygiene.cleanup(self.root, self.claim_path, task, self.upload, "success")
                    self.assertEqual(result["result"], "FAIL")
                    self.assertIn("Unknown Apple verification job", result["errors"][0]["error"])
                    self.assertEqual(result["removed"], [])
        for job, cycle in (("ios-kmp", "apple-ui"), ("ios-shard-1", "apple-aggregate"), ("ios-shard-2", "apple-wrapper"),
                           ("ios-app-build", "apple-app-build"), ("ios-app-build", "apple-ui"),
                           ("ios-release-simulator", "apple-aggregate"), ("ios-release-simulator", "apple-wrapper"),
                           ("ios-release-simulator", "apple-ui"), ("ios-release-device", "apple-aggregate")):
            with self.subTest(create_job=job, cycle=cycle), \
                    patch.object(hygiene, "context", return_value=(self.root, self.prefix, {**TASK, "GITHUB_JOB": job})), \
                    patch.object(sys, "argv", ["apple_verification_hygiene.py", "create-simulator", cycle]), \
                    patch.object(apple, "validate_claim") as validate, \
                    patch.object(apple.x86sim_device, "create") as create, self.assertRaises(RuntimeError):
                apple.main()
            validate.assert_not_called()
            create.assert_not_called()
        for job, cycle in (("ios-shard-1", "apple-ui"), ("ios-shard-2", "apple-ui"), ("ios-shard-3", "apple-ui"), ("ios-kmp", "apple-aggregate")):
            task = {**TASK, "GITHUB_JOB": job}
            with self.subTest(owned_job=job), \
                    patch.object(hygiene, "context", return_value=(self.root, self.prefix, task)), \
                    patch.object(sys, "argv", ["apple_verification_hygiene.py", "create-simulator", cycle]), \
                    patch.object(apple, "validate_claim", return_value={"task": task, "ios_runtime_build": "24B8117"}) as validate, \
                    patch.object(apple.x86sim_device, "create", return_value="parlor-ci-x") as create, \
                    patch.object(apple.x86sim_device, "X86simBackend"), patch("builtins.print"):
                self.assertEqual(apple.main(), 0)
            validate.assert_called_once()
            self.assertEqual(create.call_args.args[3], "24B8117")

    def test_exact_job_cycle_outcomes_foreign_receipts_and_upload_gate(self):
        outcomes = self.receipts()
        foreign = next(cycle for cycle in apple.CYCLES if cycle not in self.cycles)
        for changed in ({cycle: value for cycle, value in outcomes.items() if cycle != self.primary}, {**outcomes, foreign: outcomes[self.secondary]},
                        {**outcomes, "unknown-cycle": outcomes[self.secondary]}):
            self.assertEqual(self.cleanup_outputs(changed)["result"], "FAIL")
        foreign_paths = [Path(str(self.prefix) + "-stop-" + foreign + ".json"),
                         *(Path(str(self.prefix) + "-" + foreign + ending) for ending in (
                             "-ownership.json", "-simulator-plan.json", "-simulator-create.json", "-simulator-adopted.json"))]
        for path in foreign_paths:
            path.write_text("unassigned cycle evidence")
            receipt = self.cleanup_outputs(outcomes)
            self.assertEqual(receipt["result"], "FAIL")
            self.assertEqual(receipt["removed"], [])
            self.assertEqual(path.read_text(), "unassigned cycle evidence")
            path.unlink()
        other_task = {**self.task, "GITHUB_RUN_ID": "124"}
        with self.assertRaisesRegex(RuntimeError, "ownership changed"):
            apple.validate_claim(self.root, apple.cycle_prefix(self.prefix, self.primary), other_task, self.primary, self.config)
        result = hygiene.cleanup(self.root, self.claim_path, self.task, {**self.upload, "outcome": "failure"}, "success", outcomes)
        self.assertEqual(result["result"], "FAIL")
        self.assertEqual(result["removed"], [])
        self.assertEqual((self.root / "build/test.xml").read_text(), "preserve required evidence")


class AppleReleaseDeviceCycleAndOutputGateTest(AppleCycleAndOutputGateTest):
    """Exercise cleanup after both the optimized link and static analysis."""
    JOB = "ios-release-device"


class AppleReleaseSimulatorCycleAndOutputGateTest(AppleCycleAndOutputGateTest):
    JOB = "ios-release-simulator"


class AppleAppBuildCycleAndOutputGateTest(AppleCycleAndOutputGateTest):
    """Simulator app build lane: builds Compose framework and SwiftUI app without a simulator."""
    JOB = "ios-app-build"


class AppleShard2CycleAndOutputGateTest(AppleCycleAndOutputGateTest):
    """Second Swift-host shard lane: owns its x86sim device."""
    JOB = "ios-shard-2"


class AppleShard3CycleAndOutputGateTest(AppleCycleAndOutputGateTest):
    """Third Swift-host shard lane: owns its x86sim device."""
    JOB = "ios-shard-3"


class KmpAppleCycleAndOutputGateTest(AppleCycleAndOutputGateTest):
    """KMP runtime lane: links on Ubuntu, then runs every test executable in its own x86sim device."""
    JOB = "ios-kmp"


class LinuxX86simConfigurationTest(unittest.TestCase):
    def test_exact_pinned_x86sim_layout_runtime_and_tracking(self):
        with TemporaryDirectory() as directory:
            base = Path(directory).resolve()
            policy = json.loads((Path(__file__).resolve().parents[3] / "config/release-policy.json").read_text())
            linux = policy["toolchains"]["apple_linux"]
            (base / "repo/config").mkdir(parents=True)
            (base / "repo/config/release-policy.json").write_text(json.dumps(policy))
            app = base / "app" / linux["x86sim_version"]
            for relative in apple.LINUX_WORKER_PATHS:
                (app / relative).parent.mkdir(parents=True, exist_ok=True)
                (app / relative).write_text("#!/bin/sh\n")
                (app / relative).chmod(0o755)
            with patch.object(apple, "LINUX_X86SIM_ROOT", base / "app"), \
                    patch.dict(os.environ, {"RUNNER_TRACKING_ID": TRACKING}):
                config = apple.linux_configuration(base / "repo")
                self.assertEqual(config["application"], str(app))
                self.assertEqual(config["ios_runtime_build"], linux["ios_runtime_build"])
                self.assertEqual(config["executor"], "x86sim-translated-linux-x86_64")
                self.assertEqual(len(config["workers"]), len(apple.LINUX_WORKER_PATHS))
                (app / apple.LINUX_WORKER_PATHS[-1]).unlink()
                (app / apple.LINUX_WORKER_PATHS[-1]).symlink_to("/bin/sh")
                with self.assertRaisesRegex(RuntimeError, "redirected"):
                    apple.linux_configuration(base / "repo")
                (app / apple.LINUX_WORKER_PATHS[-1]).unlink()
                with self.assertRaises(FileNotFoundError):
                    apple.linux_configuration(base / "repo")
            with patch.object(apple, "LINUX_X86SIM_ROOT", base / "app"), patch.dict(os.environ, {"RUNNER_TRACKING_ID": "x"}):
                with self.assertRaises((RuntimeError, FileNotFoundError)):
                    apple.linux_configuration(base / "repo")


class LinuxToolchainConfigurationTest(unittest.TestCase):
    """Ubuntu release/static-analysis cycles claim exact LLVM 20 executables, never x86sim."""

    def test_non_simulator_cycles_claim_the_exact_llvm_toolchain(self):
        with TemporaryDirectory() as directory:
            base = Path(directory).resolve()
            policy = json.loads((Path(__file__).resolve().parents[3] / "config/release-policy.json").read_text())
            (base / "repo/config").mkdir(parents=True)
            (base / "repo/config/release-policy.json").write_text(json.dumps(policy))
            llvm = base / "llvm-20"
            (llvm / "bin").mkdir(parents=True)
            for name in ("clang-20", "lld"):
                (llvm / "bin" / name).write_text("#!/bin/sh\n")
                (llvm / "bin" / name).chmod(0o755)
            (llvm / "bin/clang").symlink_to("clang-20")
            with patch.object(apple, "LINUX", True), patch.object(apple, "LINUX_TOOLCHAIN_ROOT", llvm), \
                    patch.object(apple, "linux_configuration", side_effect=AssertionError("no x86sim claim")), \
                    patch.dict(os.environ, {"RUNNER_TRACKING_ID": TRACKING}):
                for job, cycle in (("ios-app-build", "apple-app-build"), ("ios-release-simulator", "apple-wrapper"),
                                   ("ios-release-device", "apple-aggregate"), ("ios-release-device", "apple-static-analysis")):
                    config = apple.configuration(base / "repo", {**TASK, "GITHUB_JOB": job}, cycle)
                    self.assertEqual(config["application"], str(llvm))
                    self.assertEqual(config["workers"], sorted([str(llvm / "bin/clang-20"), str(llvm / "bin/lld")]))
                    self.assertEqual(config["executor"], "x86sim-translated-linux-x86_64")
                (llvm / "bin/lld").unlink()
                (llvm / "bin/lld").symlink_to("/bin/sh")
                with self.assertRaisesRegex(RuntimeError, "redirected"):
                    apple.configuration(base / "repo", {**TASK, "GITHUB_JOB": "ios-release-device"}, "apple-aggregate")
            with patch.object(apple, "LINUX", True), \
                    patch.object(apple, "linux_configuration", return_value={"x86sim": True}) as owned:
                for job, cycle in (("ios-shard-1", "apple-ui"), ("ios-shard-2", "apple-ui"), ("ios-shard-3", "apple-ui"), ("ios-kmp", "apple-aggregate")):
                    self.assertEqual(apple.configuration(base / "repo", {**TASK, "GITHUB_JOB": job}, cycle), {"x86sim": True})
                self.assertEqual(owned.call_count, 4)


    def test_ownership_is_refused_off_the_reviewed_linux_hosts(self):
        with patch.object(apple, "LINUX", False), \
                patch.object(apple, "linux_configuration", side_effect=AssertionError("no claim")), \
                patch.object(apple, "linux_toolchain_configuration", side_effect=AssertionError("no claim")):
            for job, cycle in (("ios-shard-1", "apple-ui"), ("ios-app-build", "apple-app-build"), ("ios-release-device", "apple-aggregate")):
                with self.assertRaisesRegex(RuntimeError, "ubuntu-24.04"):
                    apple.configuration(ROOT, {**TASK, "GITHUB_JOB": job}, cycle)


class AppleWorkflowOwnershipTest(unittest.TestCase):
    def test_each_apple_cycle_has_preparation_always_finalizer_and_output_gate(self):
        workflow = (ROOT / ".github/workflows/production-verification.yml").read_text()
        jobs = {block.split(":\n", 1)[0]: block for block in
                re.split(r"(?m)^  (?=[a-z][a-z0-9-]*:\n)", workflow.split("jobs:\n", 1)[1])[1:]}
        self.assertEqual(hygiene.APPLE_JOB_CYCLES, {"ios-kmp": ("apple-aggregate",),
                                                   "ios-app-build": ("apple-app-build",),
                                                   "ios-shard-1": ("apple-ui",),
                                                   "ios-shard-2": ("apple-ui",),
                                                   "ios-shard-3": ("apple-ui",),
                                                   "ios-release-simulator": ("apple-wrapper",),
                                                   "ios-release-device": ("apple-aggregate", "apple-static-analysis")})
        for job, cycles in hygiene.APPLE_JOB_CYCLES.items():
            body = jobs[job]
            for cycle in apple.CYCLES:
                self.assertEqual(body.count("scripts.ci.apple_verification_hygiene prepare " + cycle), int(cycle in cycles))
                self.assertEqual(body.count("scripts.ci.apple_verification_hygiene finish " + cycle), int(cycle in cycles))
                if cycle in cycles:
                    stem = cycle.replace("-", "_")
                    self.assertIn(f"id: {stem}_finish\n        if: always()", body)
                    for role in ("prepare", "run", "finish"):
                        self.assertIn(f"steps.{stem}_{role}.outcome", body)
            self.assertIn("PARLOR_APPLE_CYCLE_OUTCOMES:", body)
            for dangerous in ("RUNNER_TRACKING_ID:", "shutdown all", "delete unavailable", "killall", "pkill"):
                self.assertNotIn(dangerous, body)
        swift_script = (ROOT / "scripts/apple-linux/run-swift-host-x86sim.sh").read_text()
        self.assertIn("create-simulator apple-ui", swift_script)
        for shard_job, spec in (("ios-shard-1", "1/3"), ("ios-shard-2", "2/3"), ("ios-shard-3", "3/3")):
            self.assertIn("-apple-*-simulator-*.json", jobs[shard_job])
            self.assertIn(f'--app-export "$RUNNER_TEMP/apple-linux-export" --shard {spec}', jobs[shard_job])
        self.assertIn("create-simulator apple-aggregate", jobs["ios-kmp"])
        for body in jobs.values():
            self.assertNotIn("xcrun ", body)
            self.assertNotIn("runs-on: macos", body)
        self.assertNotIn("create-simulator", jobs["ios-app-build"])
        self.assertNotIn("create-simulator", jobs["ios-release-simulator"])


if __name__ == "__main__":
    unittest.main()
