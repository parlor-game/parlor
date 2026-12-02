import copy
import json
import os
import re
import shutil
import signal
import subprocess
import sys
import tempfile
import threading
import time
import unittest
from collections import Counter, defaultdict
from pathlib import Path

from scripts.ci import apple_debug_swift_lab as lab

ROOT = Path(__file__).resolve().parents[3]
SIMULATOR = "11111111-1111-1111-1111-111111111111"
OTHER = "22222222-2222-2222-2222-222222222222"
DEVICE = dict(deviceId=SIMULATOR, architecture="arm64", platform="iOS Simulator")


def enumeration(ids):
    targets = defaultdict(lambda: defaultdict(list))
    for target, suite, method in (item.split("/") for item in ids):
        targets[target][suite].append({"name": method + "()"})
    return {"values": [{"name": "iosApp", "children": [
        {"name": target, "children": [
            {"name": suite, "children": methods} for suite, methods in suites.items()
        ]} for target, suites in targets.items()
    ]}]}


def test_receipts(ids, device=SIMULATOR):
    hardware = dict(DEVICE, deviceId=device)
    summary = dict(result="Passed", totalTestCount=len(ids), passedTests=len(ids), failedTests=0,
                   skippedTests=0, expectedFailures=0, devicesAndConfigurations=[{"device": hardware}])
    groups = defaultdict(list)
    for target, suite, method in (item.split("/") for item in ids):
        groups[target].append(dict(nodeType="Test Case", nodeIdentifier=f"{suite}/{method}()", result="Passed"))
    return summary, {"devices": [hardware], "testNodes": [{"nodeType": "Test Plan", "children": [
        {"nodeType": "UI test bundle", "name": target, "children": nodes} for target, nodes in groups.items()
    ]}]}


class CacheTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name).resolve()
        self.snapshot = self.root / "snapshot"
        self.payload = self.snapshot / "payload"
        for relative in (lab.SYSTEM_CACHE, lab.USER_CACHE):
            cache = self.payload / relative.name / "some-cache/bin"
            cache.mkdir(parents=True)
            (cache / "libsome-cache.a").write_bytes(b"compiled code")
        for path in (*lab.KEY_INPUTS[:-1], "module/build.gradle.kts"):
            source = self.root / path
            source.parent.mkdir(parents=True, exist_ok=True)
            source.write_text('[versions]\nkotlin = "2.4.10"\n', encoding="utf-8")
        subprocess.run(["git", "init", "-q", str(self.root)], check=True)
        subprocess.run(["git", "add", "gradle", "gradle.properties", "module"], cwd=self.root, check=True)
        self.identity = lab.provenance(self.root, "macOS", "ARM64", "17C529")

    def test_provenance_covers_every_tracked_gradle_script_and_rejects_toolchain_drift(self):
        key = lab.cache_key(self.identity)
        self.assertTrue(key.startswith("parlor-debug-klib-v1-macOS-ARM64-2.4.10-17C529-iosSimulatorArm64-"))
        for path in self.identity["inputs"]:
            with self.subTest(path=path):
                source = self.root / path
                before = source.read_text()
                source.write_text(before + "# changed\n")
                self.assertNotEqual(key, lab.cache_key(lab.provenance(self.root, "macOS", "ARM64", "17C529")))
                source.write_text(before)
        with self.assertRaises(RuntimeError):
            lab.provenance(self.root, "macOS", "X64", "17C529")
        with self.assertRaises(RuntimeError):
            lab.provenance(self.root, "macOS", "ARM64", "17E192")

    def test_validate_exact_sealed_inventory_and_reject_corruption(self):
        manifest = lab.seal_cache(self.snapshot, self.identity)
        lab.validate_cache(self.snapshot, self.identity, manifest)
        for path in ("extra", "some-cache/bin/foreign.a"):
            with self.subTest(path=path):
                foreign = self.payload / lab.USER_CACHE.name / path
                foreign.write_bytes(b"extra")
                with self.assertRaisesRegex(RuntimeError, "integrity"):
                    lab.validate_cache(self.snapshot, self.identity, manifest)
                foreign.unlink()
        cached = self.payload / lab.USER_CACHE.name / "some-cache/bin/libsome-cache.a"
        cached.write_bytes(b"changed bytes")
        with self.assertRaisesRegex(RuntimeError, "integrity"):
            lab.validate_cache(self.snapshot, self.identity, manifest)

    def test_reject_link_and_wrong_manifest(self):
        manifest = lab.seal_cache(self.snapshot, self.identity)
        with self.assertRaisesRegex(RuntimeError, "provenance"):
            lab.validate_cache(self.snapshot, dict(self.identity, xcode_build="other"), manifest)
        cache_link = self.payload / lab.USER_CACHE.name / "link"
        cache_link.symlink_to(self.root / "gradle")
        with self.assertRaisesRegex(RuntimeError, "Unsafe cache entry"):
            lab.validate_cache(self.snapshot, self.identity, manifest)
        cache_link.unlink()
        (self.snapshot / "manifest.json").write_text(json.dumps(dict(manifest, key="forged")))
        with self.assertRaisesRegex(RuntimeError, "provenance"):
            lab.validate_cache(self.snapshot, self.identity, manifest)

    def test_only_main_push_is_persistent_write_eligible(self):
        self.assertTrue(lab.cache_write_allowed("push", "refs/heads/main"))
        for event, ref in (("pull_request", "refs/pull/342/merge"),
                           ("workflow_dispatch", "refs/heads/perf/lab"),
                           ("workflow_dispatch", "refs/heads/main"), ("push", "refs/heads/perf/lab")):
            self.assertFalse(lab.cache_write_allowed(event, ref))


class ShardTests(unittest.TestCase):
    def setUp(self):
        self.measured = lab.baseline_durations()
        self.ids = sorted(self.measured)

    def test_49_timed_methods_match_the_current_swift_tests(self):
        observed = []
        for source in (ROOT / "iosApp/iosAppUITests").glob("*.swift"):
            suite = None
            for line in source.read_text().splitlines():
                declaration = re.search(r"class (\w+): XCTestCase", line)
                method = re.match(r"    func (test\w+)\(", line)
                if declaration:
                    suite = declaration[1]
                if method:
                    observed.append(f"iosAppUITests/{suite}/{method[1]}")
        self.assertEqual(len(self.measured), 49)
        self.assertLessEqual(set(self.measured), set(observed))

    def test_balance_is_deterministic_and_preserves_new_cases(self):
        plan = lab.balance(self.ids, self.measured)
        self.assertEqual([(len(s["ids"]), s["estimated_ms"]) for s in plan], [(27, 473671), (22, 473670)])
        ids = self.ids + ["iosAppUITests/ExampleTests/testNew", "SomeNewTarget/NewTests/testالعربية"]
        manifest = lab.enumeration_ids(enumeration(ids), self.measured)
        with_new_cases = lab.balance(manifest, self.measured)
        self.assertEqual(Counter(manifest), Counter(i for shard in with_new_cases for i in shard["ids"]))
        self.assertEqual(with_new_cases, lab.balance(manifest[::-1], self.measured))

    def test_enumeration_refuses_missing_duplicate_or_nested_methods(self):
        for ids in (self.ids[1:], self.ids + self.ids[:1]):
            with self.assertRaises(RuntimeError):
                lab.enumeration_ids(enumeration(ids), self.measured)
        data = enumeration(self.ids)
        data["values"][0]["children"][0]["children"][0]["children"][0]["children"] = [{"name": "testNested"}]
        with self.assertRaisesRegex(RuntimeError, "nested"):
            lab.enumeration_ids(data, self.measured)

    def test_receipts_reject_wrong_device_bad_status_duplicate_foreign_or_repeated_id(self):
        summary, tree = test_receipts(self.ids)
        self.assertEqual(lab.verified_tests(summary, tree, SIMULATOR, self.ids), Counter(self.ids))
        bundle = tree["testNodes"][0]["children"][0]
        for changes in [
            {"result": "Skipped"}, {"nodeIdentifier": "ForeignTests/testSomeOther()"},
            {"nodeIdentifier": bundle["children"][1]["nodeIdentifier"]},
            {"children": [{"nodeType": "Repetition"}]},
        ]:
            mutated = copy.deepcopy(tree)
            mutated["testNodes"][0]["children"][0]["children"][0].update(changes)
            with self.subTest(changes=changes), self.assertRaises(RuntimeError):
                lab.verified_tests(summary, mutated, SIMULATOR, self.ids)
        with self.assertRaisesRegex(RuntimeError, "simulator"):
            lab.verified_tests(summary, tree, OTHER, self.ids)
        for fields in ({"skippedTests": 1}, {"passedTests": len(self.ids) - 1}, {"expectedFailures": False}):
            with self.assertRaisesRegex(RuntimeError, "summary"):
                lab.verified_tests(dict(summary, **fields), tree, SIMULATOR, self.ids)


class FakeSimulator:
    runtime = "com.apple.CoreSimulator.SimRuntime.iOS-26-2"
    kind = "com.apple.CoreSimulator.SimDeviceType.iPhone-17"

    def __init__(self):
        self.initial = self.device("AAAAAAAA-AAAA-AAAA-AAAA-AAAAAAAAAAAA", "iPhone 17")
        self.current = [self.initial]
        self.created = 0
        self.interrupt_second = False

    def device(self, udid, name):
        return dict(udid=udid, name=name, isAvailable=True, deviceTypeIdentifier=self.kind, state="Shutdown")

    def inventory(self):
        return {"devices": {self.runtime: list(self.current)}}

    def run(self, operation, *args):
        if operation == "create":
            udid = (SIMULATOR, OTHER)[self.created]
            self.current.append(self.device(udid, args[0]))
            self.created += 1
            if self.interrupt_second and self.created == 2:
                raise subprocess.TimeoutExpired("create", 90)
            return 0, udid
        if operation == "delete":
            self.current = [item for item in self.current if item["udid"] != args[0]]
            return 0, ""
        raise AssertionError(operation)


class FakeXcode:
    def __init__(self, ids):
        self.ids = ids
        self.batches = []

    def check(self):
        pass

    def run(self, jobs, *, cwd, env, timeout):
        self.batches.append([command for command, _ in jobs])
        for command, path in jobs:
            path.touch()
            if command[-1] == "build-for-testing":
                products = Path(command[command.index("-derivedDataPath") + 1]) / "Build/Products"
                products.mkdir(parents=True)
                (products / "iosApp_iphonesimulator26.2-arm64.xctestrun").write_bytes(b"test settings")
            if "-enumerate-tests" in command:
                Path(command[-1]).write_text(json.dumps(enumeration(self.ids)))
            if "-resultBundlePath" in command:
                chosen = [arg.split(":", 1)[1] for arg in command if arg.startswith("-only-testing:")]
                device = command[command.index("-destination") + 1].split("id=")[-1]
                bundle = Path(command[command.index("-resultBundlePath") + 1])
                bundle.mkdir()
                for name, value in zip(("summary", "tests"), test_receipts(chosen, device)):
                    (bundle / name).write_text(json.dumps(value))
            if "xcresulttool" in command:
                path.write_bytes((Path(command[-1]) / command[-3]).read_bytes())
        return [0.1] * len(jobs)


class SimulatorAndProcessTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.path = Path(self.temp.name)
        self.backend = FakeSimulator()
        self.task = {"GITHUB_RUN_ID": "342"}
        self.stages = lab.RUN_STAGES["swift-shard-bench"]

    def test_recovers_both_devices_after_second_create_is_interrupted(self):
        self.backend.interrupt_second = True
        run = lab.Lab(self.path, self.path, self.task, lab.Commands(), self.backend)
        self.assertEqual(run.simulator(self.stages[0]), SIMULATOR)
        with self.assertRaises(subprocess.TimeoutExpired):
            run.simulator(self.stages[1])
        lab.cleanup(self.path, self.stages, self.task, self.backend)
        self.assertEqual(self.backend.current, [self.backend.initial])
        receipt = lab.read_json(self.path / "simulator-cleanup.json")["simulators"]
        self.assertTrue(receipt[self.stages[1]]["recovered_from_intent"])
        lab.cleanup(self.path, self.stages, self.task, self.backend)
        self.assertTrue(lab.read_json(self.path / "simulator-cleanup-recheck.json")
                        ["simulators"][self.stages[0]]["already_absent"])

    def test_swift_launches_one_build_and_two_concurrent_test_commands(self):
        ids = sorted(lab.baseline_durations())
        commands = FakeXcode(ids)
        run = lab.Lab(self.path, self.path, self.task, commands, self.backend)
        try:
            run.swift()
        finally:
            lab.cleanup(self.path, self.stages, self.task, self.backend)
        self.assertEqual(self.backend.current, [self.backend.initial])
        self.assertEqual(lab.read_json(self.path / "swift-result.json")["passed"], ids)
        self.assertEqual(sum(cmd[-1] == "build-for-testing" for batch in commands.batches for cmd in batch), 1)
        batches = [batch for batch in commands.batches if "-resultBundlePath" in batch[0]]
        self.assertEqual(len(batches), 1)
        self.assertEqual(len(batches[0]), 2)
        for command in batches[0]:
            self.assertEqual(command[command.index("-parallel-testing-enabled") + 1], "NO")

    def test_debug_comparison_resets_build_outputs_and_replays_only_generated_caches(self):
        run = lab.Lab(self.path / "work", self.path, self.task, lab.Commands(), self.backend)
        run.root.mkdir(parents=True)
        states = []

        def fake_command(label, *command, **kwargs):
            if label.endswith("-reset"):
                if (run.root / "build").exists():
                    shutil.rmtree(run.root / "build")
                return 0.1
            if label == "provision":
                (run.konan / lab.USER_CACHE).mkdir(parents=True)
                return 0.1
            if label.endswith("-boot"):
                return 0.1
            self.assertFalse((run.root / "build").exists())
            (run.root / "build/reports/profile").mkdir(parents=True)
            states.append((label, (run.konan / lab.USER_CACHE).is_dir()))
            for relative in (lab.SYSTEM_CACHE, lab.USER_CACHE):
                cache = run.konan / relative / "example-cache/bin"
                cache.mkdir(parents=True, exist_ok=True)
                (cache / "libexample-cache.a").write_bytes(b"archive")
            link = lab.KMP_LINK if label.startswith("kmp-") else lab.FRAMEWORK_TASK
            (self.path / f"{label}.log").write_text(f"> Task {link}\n-Xauto-cache-from={run.gradle}\n")
            return 0.1

        identity = dict(runner_os="macOS", runner_arch="ARM64", kotlin_version=lab.KOTLIN,
                        xcode_build=lab.XCODE, target=lab.TARGET)
        run.command = fake_command
        run.cache_bench(identity, self.path / "dependencies")
        self.assertEqual(states, [("kmp-cold", False), ("kmp-warm", True),
                                  ("framework-cold", False), ("framework-warm", True)])
        self.assertEqual(self.backend.current, [self.backend.initial])
        for lane in ("kmp", "framework"):
            self.assertEqual(lab.read_json(self.path / f"{lane}-comparison.json")["cache_key"], lab.cache_key(identity))

    def test_parallel_command_failure_and_cancellation_reap_sibling(self):
        for cancel in (False, True):
            with self.subTest(cancel=cancel):
                commands = lab.Commands()
                pid_path = self.path / f"pid-{cancel}"
                child = f"import os, time; open({str(pid_path)!r}, 'w').write(str(os.getpid())); time.sleep(60)"
                peer = (f"from pathlib import Path; import time; p=Path({str(pid_path)!r});\n"
                        "while not p.exists() or not p.stat().st_size: time.sleep(.01)\n"
                        f"raise SystemExit({0 if cancel else 7})")
                if cancel:
                    def cancel_on_spawn():
                        until = time.monotonic() + 5
                        while not pid_path.exists() and time.monotonic() < until:
                            time.sleep(0.02)
                        commands.cancel(signal.SIGTERM, None)
                    thread = threading.Thread(target=cancel_on_spawn)
                    thread.start()
                with self.assertRaisesRegex(RuntimeError, "cancelled" if cancel else "exited 7"):
                    commands.run([([sys.executable, "-c", code], self.path / f"{cancel}-{index}.log")
                                  for index, code in enumerate((child, peer))],
                                 cwd=self.path, env=os.environ, timeout=10)
                if cancel:
                    thread.join()
                with self.assertRaises(ProcessLookupError):
                    os.kill(int(pid_path.read_text()), 0)


if __name__ == "__main__":
    unittest.main()
