import json
import plistlib
import tempfile
import unittest
from pathlib import Path
from unittest.mock import Mock, patch

from scripts.ci import ios_release_tuning_lab as lab


class IosReleaseTuningLabTest(unittest.TestCase):
    def test_each_profile_has_only_its_requested_jvm_and_native_flags(self):
        expected = {
            "baseline": (False, False, False),
            "g1gc-3584m": (True, False, False),
            "skip-init-elim": (False, False, True),
            "small-binary-and-skip-init-elim": (False, True, True),
            "g1gc-and-small-binary-and-skip-init-elim": (True, True, True),
        }
        self.assertEqual(set(lab.PROFILES), set(expected))
        for profile, (g1, small_binary, skip_init) in expected.items():
            with self.subTest(profile=profile), tempfile.TemporaryDirectory() as temp:
                with patch.dict(lab.os.environ, {"ORG_GRADLE_PROJECT_test": "unexpected",
                                                 "GRADLE_OPTS": "-Xmx512m"}):
                    env = lab.gradle_environment(Path(temp), profile)
                properties = dict(line.split("=", 1) for line in
                                  (Path(env["GRADLE_USER_HOME"]) / "gradle.properties").read_text().splitlines())
                jvm = lab.G1_JVM if g1 else lab.BASELINE_JVM
                self.assertEqual(properties["org.gradle.jvmargs"].split(), [*jvm, "-Dfile.encoding=UTF-8"])
                self.assertEqual(properties[lab.SMALL_BINARY], str(small_binary).lower())
                self.assertEqual(properties[lab.SKIP_INIT], str(skip_init).lower())
                self.assertEqual(properties["org.gradle.caching"], "false")
                self.assertEqual(properties["org.gradle.configuration-cache"], "false")
                self.assertNotIn("ORG_GRADLE_PROJECT_test", env)
                self.assertNotIn("GRADLE_OPTS", env)
                self.assertFalse(Path(properties["konan.data.dir"]).exists())

    def test_requires_a_real_optimized_link_and_effective_profile(self):
        profile = "g1gc-and-small-binary-and-skip-init-elim"
        log = "\n".join((f"> Task {lab.TASK}", "  -opt", "  -Xprofile-phases",
                         *lab.NATIVE_FLAGS.values(), "Linker: 40 msec", "Compiler: 100 msec", ""))
        daemon = "DefaultDaemonContext[pid=100,daemonOpts=" + ",".join(lab.G1_JVM) + "]"
        evidence = lab.link_evidence(log, daemon, profile)
        self.assertEqual(evidence["optimization_argument"], "-opt")
        self.assertEqual(evidence["top_native_phases"], [("Compiler", 100), ("Linker", 40)])
        for token in ("-opt", "-Xprofile-phases", *lab.NATIVE_FLAGS.values()):
            with self.subTest(token=token), self.assertRaises(RuntimeError):
                lab.link_evidence(log.replace(token, ""), daemon, profile)
        with self.assertRaises(RuntimeError):
            lab.link_evidence(log, daemon.replace("-Xmx3584m", "-Xmx6g"), profile)
        with self.assertRaises(RuntimeError):
            lab.link_evidence(log, daemon, "baseline")

    def test_rss_counts_wrapper_and_descendants_and_excludes_other_builds(self):
        ps = (
            " 100 99 4 java org.gradle.wrapper.GradleWrapperMain linkRelease\n"
            " 101 100 2048 java org.gradle.launcher.daemon.bootstrap.GradleDaemon\n"
            " 102 101 200 bash intermediary\n"
            " 103 102 650 java org.jetbrains.kotlin.cli.bc.K2Native\n"
            " 104 99 5000 java org.gradle.launcher.daemon.bootstrap.GradleDaemon\n"
            " 105 101 20 /usr/bin/ld\n"
        )
        self.assertEqual(lab.process_rss(ps, 100),
                         {"gradle_rss_kib": 2052, "konan_rss_kib": 650, "gradle_konan_rss_kib": 2702})

    def test_xctest_receipt_requires_exact_methods_and_owned_simulator(self):
        udid = "EEE0A0EC-63FB-4713-A4E5-3426D3DFDC39"
        device = {"deviceId": udid, "architecture": "arm64", "platform": "iOS Simulator"}
        summary = {"result": "Passed", "totalTestCount": 2, "passedTests": 2, "failedTests": 0,
                   "skippedTests": 0, "expectedFailures": 0, "devicesAndConfigurations": [{"device": device}]}
        cases = [{"nodeType": "Test Case", "nodeIdentifier": test + "()", "result": "Passed"}
                 for test in lab.TESTS]
        tests = {"devices": [device], "testNodes": [{"children": cases}]}
        self.assertEqual(set(lab.xctest_evidence(summary, tests, udid)), {test + "()" for test in lab.TESTS})
        for bad_summary, bad_tests, expected_udid in (
            ({**summary, "skippedTests": 1}, tests, udid),
            (summary, tests, "another simulator"),
            (summary, {**tests, "testNodes": [cases[0], cases[0]]}, udid),
            (summary, {**tests, "testNodes": [cases[0], {**cases[1], "result": "Skipped"}]}, udid),
        ):
            with self.subTest(summary=bad_summary, tests=bad_tests), self.assertRaises(RuntimeError):
                lab.xctest_evidence(bad_summary, bad_tests, expected_udid)

    def test_failure_still_retires_owned_simulator_and_records_receipt(self):
        udid = "EEE0A0EC-63FB-4713-A4E5-3426D3DFDC39"
        plan = {"runtime": "iOS test runtime", "device_type": "iPhone test device"}
        identity = {"GITHUB_SHA": "1" * 40, "GITHUB_RUN_ID": "1", "GITHUB_RUN_ATTEMPT": "1"}
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            report = {"release_smoke": {"result": "FAIL"}}
            backend = Mock()
            with (patch.object(lab, "task_identity", return_value=identity),
                  patch.object(lab.simulator, "SimctlBackend", return_value=backend),
                  patch.object(lab.simulator, "create", return_value=udid),
                  patch.object(lab.simulator, "read_record", return_value=plan),
                  patch.object(lab.simulator, "cleanup", return_value={"result": "PASS", "udid": udid}) as cleanup,
                  patch.object(lab, "release_smoke", side_effect=RuntimeError("XCTest failed"))):
                with self.assertRaisesRegex(RuntimeError, "XCTest failed"):
                    lab.qualify(root, root, root, {}, report)
            claim = json.loads((root / "simulator-claim.json").read_text())
            receipt = json.loads((root / "simulator-cleanup.json").read_text())
            cleanup.assert_called_once_with(root / "owned", claim, backend)
            self.assertEqual(receipt["result"], "PASS")
            self.assertEqual(receipt["udid"], udid)
            self.assertEqual(receipt["claim"], claim)
            self.assertEqual(report["release_smoke"]["result"], "FAIL")

    def test_release_wrapper_runs_the_measured_binary_without_rebuilding_for_xctest(self):
        udid = "EEE0A0EC-63FB-4713-A4E5-3426D3DFDC39"
        measured = {"bytes": 100, "sha256": "measured"}
        for matches in (True, False):
            with self.subTest(matches=matches), tempfile.TemporaryDirectory() as temp:
                root = Path(temp)
                app = root / "derived/Build/Products/Release-iphonesimulator/Parlor.app"
                app.mkdir(parents=True)
                (app / "Info.plist").write_bytes(plistlib.dumps({
                    "CFBundleIdentifier": "me.parlor.ios", "CFBundleExecutable": "Parlor",
                }))
                report = {"framework": measured, "release_smoke": {"result": "FAIL"}}
                commands = []

                def run_xcode(command, _root, log, _timeout, _env):
                    commands.append(command)
                    if command[-1] == "build-for-testing":
                        log.write_text(f"> Task {lab.TASK} UP-TO-DATE\n")
                    else:
                        (root / "release-smoke.xcresult").mkdir()
                    return 0

                def read_binary(binary):
                    if "Frameworks" in binary.parts and not matches:
                        return {"bytes": 100, "sha256": "different"}
                    return measured

                with (patch.object(lab, "logged", side_effect=run_xcode),
                      patch.object(lab, "binary_evidence", side_effect=read_binary),
                      patch.object(lab, "capture", side_effect=("@rpath/ComposeApp.framework/ComposeApp ", "{}", "{}")),
                      patch.object(lab, "xctest_evidence", return_value={"test": {"result": "PASS"}})):
                    if matches:
                        lab.release_smoke(root, root, root, {}, report, udid)
                    else:
                        with self.assertRaisesRegex(RuntimeError, "differs from the measured Release link"):
                            lab.release_smoke(root, root, root, {}, report, udid)
                expected = ["build-for-testing", "test-without-building"] if matches else ["build-for-testing"]
                self.assertEqual([command[-1] for command in commands], expected)
                for command in commands:
                    self.assertEqual(command[command.index("-configuration") + 1], "Release")
                    self.assertEqual(command[command.index("-destination") + 1], f"platform=iOS Simulator,id={udid}")
                    self.assertEqual(command[command.index("-parallel-testing-enabled") + 1], "NO")

    def test_comparison_reports_signed_deltas_and_rejects_unmatched_simulators(self):
        baseline = {"profile": "baseline", "release_smoke": {"simulator_runtime": "iOS 26.3"},
                    "gradle_wall_seconds": 100, "framework": {"bytes": 600},
                    "native_phase_ms": {"Compiler": 60_000, "Linker": 100, "RemovedPhase": 400}}
        candidate = {**baseline, "profile": "g1gc-3584m", "gradle_wall_seconds": 85.5,
                     "framework": {"bytes": 450}, "native_phase_ms": {"Compiler": 52_000, "Linker": 120}}
        result = lab.compare(baseline, candidate)
        self.assertEqual(result["candidate_minus_baseline"], {"gradle_wall_seconds": -14.5, "framework_bytes": -150})
        self.assertEqual(result["native_phase_delta_ms"], {"Compiler": -8000, "Linker": 20})
        candidate["release_smoke"] = {"simulator_runtime": "iOS 26.2"}
        with self.assertRaisesRegex(RuntimeError, "different simulator"):
            lab.compare(baseline, candidate)


if __name__ == "__main__":
    unittest.main()
