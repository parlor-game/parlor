"""Guard the lab against counting a plan, cached output or another target as a link."""
from copy import deepcopy
from pathlib import Path
from threading import Event
import unittest
from unittest.mock import patch

from scripts.ci.native_link_lab import (
    MATCHED_FIELDS, TASK, compare_reports, execution_evidence, gradle_java_rss, measure_gradle,
    memory_sample, swap_usage, vm_stat,
)


class NativeLinkLabTest(unittest.TestCase):
    def test_plan_records_the_single_selected_release_task(self):
        report = execution_evidence(f"{TASK} SKIPPED\nBUILD SUCCESSFUL\n", "plan")
        self.assertEqual(report["mode"], "plan")
        self.assertEqual(report["native_phase_ms"], {})

    def test_link_records_native_phases_and_task_cache_outcomes(self):
        log = (
            "> Task :other:compile UP-TO-DATE\n"
            f"> Task {TASK}\n"
            "Arguments = [\n\t-opt\n]\n"
            "RemoveRedundantCallsToStaticInitializersPhase: 1501692 msec\n"
            "Linker: 4088 msec\nCompiler: 2855198 msec\n"
        )
        report = execution_evidence(log, "link")
        self.assertEqual(report["native_phase_ms"]["Linker"], 4088)
        self.assertEqual(report["native_phase_ms"]["Compiler"], 2855198)
        self.assertEqual(report["gradle_task_outcomes"]["UP-TO-DATE"], 1)

    def test_skipped_cached_missing_or_extra_release_links_are_rejected(self):
        for log in (
            "",
            f"{TASK} SKIPPED\n",
            f"> Task {TASK} FROM-CACHE\n",
            f"> Task {TASK}\n",
            f"> Task {TASK}\nCompiler: 50 msec\nLinker: 5 msec\n",
            f"> Task :composeApp:linkReleaseFrameworkIosArm64\n> Task {TASK}\nCompiler: 50 msec\nLinker: 5 msec\n",
        ):
            with self.subTest(log=log), self.assertRaises(RuntimeError):
                execution_evidence(log, "link")

    def test_macos_memory_probes_report_pages_bytes_and_gradle_java_tree(self):
        self.assertEqual(vm_stat(
            "Mach Virtual Memory Statistics: (page size of 16384 bytes)\n"
            "Pages free:                        2110.\nSwapouts:                          7231.\n"
        ), {"page_size_bytes": 16384, "pages": {"Pages free": 2110, "Swapouts": 7231}})
        self.assertEqual(swap_usage("total = 2.00G  used = 512.50M   free = 1535.50M  (encrypted)"), {
            "total_bytes": 2 * 1024 ** 3, "used_bytes": 537_395_200, "free_bytes": 1_610_088_448,
        })
        self.assertEqual(gradle_java_rss(
            " 1 0 1024 launchd\n"
            " 2 1 500 java\n"
            " 3 1 100 bash\n"
            " 4 3 1000 java   \n"
            " 5 4 2000 java\n"
            " 6 5 800 ld\n",
            gradle_pid=3,
        ), {"rss_bytes": 3000 * 1024, "largest_process_rss_bytes": 2000 * 1024, "process_count": 2})

    def test_memory_probe_failures_are_recorded_without_losing_other_samples(self):
        with patch("scripts.ci.native_link_lab.subprocess.check_output",
                   side_effect=[FileNotFoundError("vm_stat"), "unrecognized swap format", "7516192768"]):
            sample = memory_sample("before", 0)
        self.assertEqual(sample["physical_memory_bytes"], 7516192768)
        self.assertEqual(set(sample["errors"]), {"vm_stat", "swap"})
        self.assertNotIn("swap", sample)

    def test_failed_gradle_exit_stops_periodic_sampling_and_keeps_final_sample(self):
        sampled_twice = Event()
        stages = []
        sampled_pids = []

        def sample(stage, _start, gradle_pid=None):
            stages.append(stage)
            if stage == "before":
                return {"stage": stage, "physical_memory_bytes": 7516192768,
                        "swap": {"used_bytes": 10}, "vm_stat": {"pages": {"Swapouts": 30}}}
            if stage == "after":
                return {"stage": stage, "swap": {"used_bytes": 40}, "vm_stat": {"pages": {"Swapouts": 34}}}
            sampled_pids.append(gradle_pid)
            if len(sampled_pids) == 2:
                sampled_twice.set()
            return {"stage": stage, "swap": {"used_bytes": 50},
                    "gradle_java": {"rss_bytes": 2000, "largest_process_rss_bytes": 1800}}

        def wait_for_gradle():
            self.assertTrue(sampled_twice.wait(timeout=2))
            return 1

        with (
            patch("scripts.ci.native_link_lab.subprocess.Popen") as popen,
            patch("scripts.ci.native_link_lab.memory_sample", side_effect=sample),
            patch("scripts.ci.native_link_lab.MEMORY_INTERVAL_SECONDS", 0.01),
        ):
            build = popen.return_value.__enter__.return_value
            build.pid = 123
            build.wait.side_effect = wait_for_gradle
            code, _, memory = measure_gradle(Path.cwd(), ["./gradlew"], None)
        self.assertEqual(code, 1)
        self.assertEqual(stages[0], "before")
        self.assertEqual(stages[-1], "after")
        self.assertGreaterEqual(len(sampled_pids), 2)
        self.assertEqual(set(sampled_pids), {123})
        self.assertEqual(memory["summary"], {
            "physical_memory_bytes": 7516192768,
            "peak_gradle_java_rss_bytes": 2000,
            "peak_single_java_rss_bytes": 1800,
            "peak_swap_used_bytes": 50,
            "swap_used_change_bytes": 30,
            "swapouts_during_build_pages": 4,
            "pageouts_during_build_pages": None,
            "swapins_during_build_pages": None,
        })

    def test_comparison_requires_matching_conditions_and_reports_signed_deltas(self):
        baseline = dict.fromkeys(MATCHED_FIELDS, "same")
        baseline.update(
            schema=1, result="PASS", role="baseline", run_id="1", run_attempt="1",
            source_sha="a" * 40, mode="link", gradle_wall_seconds=80,
            native_phase_ms={"Compiler": 65_000}, dependency_cache_step_window_seconds=10,
        )
        candidate = deepcopy(baseline)
        candidate.update(
            role="candidate", source_sha="b" * 40, gradle_wall_seconds=60,
            native_phase_ms={"Compiler": 45_000},
        )
        report = compare_reports(baseline, candidate)
        self.assertEqual(report["gradle_delta_seconds"], -20)
        self.assertEqual(report["native_phase_delta_ms"], {"Compiler": -20_000})
        self.assertNotIn("memory", report)
        baseline["memory"] = {"summary": {"peak_swap_used_bytes": 900, "peak_gradle_java_rss_bytes": None}}
        self.assertEqual(compare_reports(baseline, candidate)["memory"]["delta"], {})
        candidate["memory"] = {"summary": {"peak_swap_used_bytes": 200, "peak_gradle_java_rss_bytes": 4000}}
        self.assertEqual(compare_reports(baseline, candidate)["memory"], {
            "baseline": baseline["memory"]["summary"],
            "candidate": candidate["memory"]["summary"],
            "delta": {"peak_swap_used_bytes": -700},
        })
        for field in ("run_attempt", "mode", "jdk", "dependency_cache_match", "logical_cpus"):
            with self.subTest(field=field), self.assertRaises(RuntimeError):
                compare_reports(baseline, {**candidate, field: "other"})

    def test_toolchain_comparison_requires_distinct_stable_kotlin_and_cold_gradle_homes(self):
        baseline = dict.fromkeys(MATCHED_FIELDS, "same")
        baseline.update(
            schema=1, result="PASS", role="baseline", run_id="1", run_attempt="1",
            source_sha="a" * 40, mode="plan", gradle_wall_seconds=80, native_phase_ms={},
            dependency_cache_step_window_seconds=0, dependency_cache_match="",
            dependency_cache_exact_hit=False, gradle_home_empty=True,
            konan_before={"entries": [], "kib": 0},
            kotlin_version="2.4.10", gradle_distribution="gradle-8.13-bin.zip",
            gradle_distribution_sha256="a" * 64,
        )
        candidate = {
            **baseline, "source_sha": "b" * 40, "role": "candidate",
            "kotlin_version": "2.5.0", "gradle_distribution": "gradle-8.14-bin.zip",
            "gradle_distribution_sha256": "b" * 64,
        }
        comparison = compare_reports(baseline, candidate, "toolchain")
        self.assertEqual(comparison["toolchains"]["candidate"]["kotlin_version"], "2.5.0")
        self.assertEqual(comparison["toolchains"]["candidate"]["gradle_distribution_sha256"], "b" * 64)
        with self.assertRaises(RuntimeError):
            compare_reports(baseline, candidate)
        for field, value in (
            ("kotlin_version", "2.5.0-RC2"), ("kotlin_version", "2.4.10"),
            ("gradle_home_empty", False), ("gradle_distribution_sha256", None),
            ("dependency_cache_exact_hit", True), ("dependency_cache_match", "a-cache"),
            ("konan_before", "warm"), ("xcode", "other"),
        ):
            with self.subTest(field=field, value=value), self.assertRaises(RuntimeError):
                compare_reports(baseline, {**candidate, field: value}, "toolchain")
