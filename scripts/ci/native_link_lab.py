"""Measure one real, clean Apple Release link or preflight its task graph.

Memory peaks are sampled. Java RSS includes the Gradle JVMs in the build's
process tree and may count shared pages more than once. The VM page and swap
counters are runner-wide.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import platform
import re
import shutil
import subprocess
import sys
import threading
import time
import tomllib
from datetime import datetime, timezone
from decimal import Decimal
from pathlib import Path

TASK = ":composeApp:linkReleaseFrameworkIosSimulatorArm64"
FRAMEWORK = Path("composeApp/build/bin/iosSimulatorArm64/releaseFramework/ComposeApp.framework/ComposeApp")
LINK = re.compile(r"(?m)^(?:> Task )?(:\S+:link(?:Debug|Release)Framework\w+)(?: (.*))?$")
PHASE = re.compile(r"(?m)^([A-Za-z][A-Za-z0-9]+): ([0-9]+) msec$")
MEMORY_INTERVAL_SECONDS = 15


def output(root: Path, *command: str) -> str:
    return subprocess.check_output(command, cwd=root, text=True).strip()


def vm_stat(text: str) -> dict:
    page_size = re.search(r"page size of ([0-9]+) bytes", text)
    pages = dict(re.findall(r"(?m)^([^:\n]+):[ \t]+([0-9]+)\.?$", text))
    if page_size is None or not pages:
        raise ValueError("Unrecognized vm_stat output")
    return {"page_size_bytes": int(page_size[1]), "pages": {key: int(value) for key, value in pages.items()}}


def swap_usage(text: str) -> dict:
    fields = re.findall(r"\b(total|used|free)\s*=\s*([0-9]+(?:\.[0-9]+)?)\s*([BKMGT])\b", text)
    values = {f"{key}_bytes": int(Decimal(value) * 1024 ** "BKMGT".index(unit))
              for key, value, unit in fields}
    if set(values) != {"total_bytes", "used_bytes", "free_bytes"}:
        raise ValueError("Unrecognized sysctl vm.swapusage output")
    return values


def gradle_java_rss(text: str, gradle_pid: int) -> dict:
    children: dict[int, list[int]] = {}
    java_rss = {}
    for row in text.splitlines():
        if not row.strip():
            continue
        pid, parent, rss, name = row.split(maxsplit=3)
        pid = int(pid)
        children.setdefault(int(parent), []).append(pid)
        if name.strip() == "java":
            java_rss[pid] = int(rss) * 1024

    tree = [gradle_pid]
    for pid in tree:
        tree.extend(children.get(pid, ()))
    usage = [java_rss[pid] for pid in tree if pid in java_rss]
    return {"rss_bytes": sum(usage), "largest_process_rss_bytes": max(usage, default=0),
            "process_count": len(usage)}


def memory_sample(stage: str, start: int, gradle_pid: int | None = None) -> dict:
    sample = {"stage": stage, "elapsed_seconds": (time.monotonic_ns() - start) / 1e9}
    probes = {
        "vm_stat": (("vm_stat",), vm_stat),
        "swap": (("sysctl", "-n", "vm.swapusage"), swap_usage),
    }
    if gradle_pid is not None:
        probes["gradle_java"] = (("ps", "-ax", "-o", "pid=,ppid=,rss=,ucomm="),
                                 lambda text: gradle_java_rss(text, gradle_pid))
    if stage == "before":
        probes["physical_memory_bytes"] = (("sysctl", "-n", "hw.memsize"), int)

    for key, (command, parse) in probes.items():
        try:
            result = subprocess.check_output(command, text=True, stderr=subprocess.DEVNULL, timeout=3,
                                             env={**os.environ, "LC_ALL": "C"})
            sample[key] = parse(result)
        except (OSError, ValueError, subprocess.SubprocessError) as error:
            sample.setdefault("errors", {})[key] = str(error)
    return sample


def summarize_memory(samples: list[dict]) -> dict:
    before, after = samples[0], samples[-1]
    summary = {"physical_memory_bytes": before.get("physical_memory_bytes")}
    for group, field, name in (
        ("gradle_java", "rss_bytes", "peak_gradle_java_rss_bytes"),
        ("gradle_java", "largest_process_rss_bytes", "peak_single_java_rss_bytes"),
        ("swap", "used_bytes", "peak_swap_used_bytes"),
    ):
        summary[name] = max((sample[group][field] for sample in samples if group in sample), default=None)

    before_swap, after_swap = (sample.get("swap", {}).get("used_bytes") for sample in (before, after))
    summary["swap_used_change_bytes"] = (after_swap - before_swap
                                         if before_swap is not None and after_swap is not None else None)
    for counter in ("Pageouts", "Swapins", "Swapouts"):
        values = [sample.get("vm_stat", {}).get("pages", {}).get(counter) for sample in (before, after)]
        summary[f"{counter.lower()}_during_build_pages"] = (
            values[1] - values[0] if None not in values else None
        )
    return summary


def measure_gradle(root: Path, command: list[str], log) -> tuple[int, float, dict]:
    sample_start = time.monotonic_ns()
    samples = [memory_sample("before", sample_start)]
    stop = threading.Event()

    def sample_during(gradle_pid: int) -> None:
        while not stop.is_set():
            started = time.monotonic()
            samples.append(memory_sample("during", sample_start, gradle_pid))
            stop.wait(max(0, MEMORY_INTERVAL_SECONDS - (time.monotonic() - started)))

    start = time.monotonic_ns()
    with subprocess.Popen(command, cwd=root, stdout=log, stderr=subprocess.STDOUT) as build:
        sampler = threading.Thread(target=sample_during, args=(build.pid,))
        sampler.start()
        try:
            exit_code = build.wait()
            seconds = (time.monotonic_ns() - start) / 1e9
        finally:
            stop.set()
            sampler.join()
            samples.append(memory_sample("after", sample_start))
    return exit_code, seconds, {
        "interval_seconds": MEMORY_INTERVAL_SECONDS,
        "samples": samples,
        "summary": summarize_memory(samples),
    }


def execution_evidence(log: str, mode: str) -> dict:
    links = LINK.findall(log)
    expected_status = "SKIPPED" if mode == "plan" else ""
    if links != [(TASK, expected_status)]:
        raise RuntimeError(f"Expected exactly one {mode} link task, observed {links}")
    phase_start = log.index(f"> Task {TASK}\n") if mode == "link" else len(log)
    native = log[phase_start:]
    phases = {name: int(ms) for name, ms in PHASE.findall(native)}
    if mode == "link":
        if not re.search(r"(?m)^\s*-opt[ \t]*$", native):
            raise RuntimeError("The selected Kotlin/Native link did not run with optimization")
        if phases.get("Compiler", 0) <= 0 or "Linker" not in phases:
            raise RuntimeError("Missing real Kotlin/Native compiler or linker profile")
    return {"link_task": TASK, "mode": mode, "native_phase_ms": phases,
            "gradle_task_outcomes": {
                status: len(re.findall(rf"(?m)^> Task [^\n]+ {status}$", log))
                for status in ("UP-TO-DATE", "FROM-CACHE", "NO-SOURCE", "SKIPPED")
            }}


MATCHED_FIELDS = (
    "mode", "link_task", "xcode", "macos", "architecture", "runner_image_version",
    "logical_cpus", "jdk", "kotlin_version", "gradle_distribution", "dependency_cache_match",
    "dependency_cache_exact_hit", "konan_before", "gradle_task_output_cache", "gradle_configuration_cache",
)
TOOLCHAIN_FIELDS = ("kotlin_version", "gradle_distribution", "gradle_distribution_sha256")


def check_cold_toolchain(report: dict) -> None:
    if not re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+", report.get("kotlin_version") or ""):
        raise RuntimeError("Toolchain comparison requires stable Kotlin versions")
    if not re.fullmatch(r"[0-9a-f]{64}", report.get("gradle_distribution_sha256") or ""):
        raise RuntimeError("Toolchain comparison requires a checksummed Gradle wrapper")
    if (report.get("gradle_home_empty") is not True or report.get("dependency_cache_exact_hit") is not False or
            report.get("dependency_cache_match") or report.get("dependency_cache_step_window_seconds") != 0):
        raise RuntimeError("Toolchain comparison requires cold Gradle homes")
    if report.get("konan_before") != {"entries": [], "kib": 0}:
        raise RuntimeError("Toolchain comparison requires cold Kotlin/Native state")


def compare_reports(baseline: dict, candidate: dict, comparison: str = "source") -> dict:
    if (baseline.get("role") != "baseline" or candidate.get("role") != "candidate" or
            any(r.get("result") != "PASS" or r.get("schema") != 1 for r in (baseline, candidate)) or
            not baseline.get("run_id") or not baseline.get("run_attempt") or
            any(baseline.get(key) != candidate.get(key) for key in ("run_id", "run_attempt"))):
        raise RuntimeError("Expected the two successful roles from the same lab attempt")
    matched_fields = MATCHED_FIELDS
    if comparison == "toolchain":
        check_cold_toolchain(baseline)
        check_cold_toolchain(candidate)
        if baseline["kotlin_version"] == candidate["kotlin_version"]:
            raise RuntimeError("Toolchain comparison requires distinct Kotlin versions")
        matched_fields = tuple(field for field in MATCHED_FIELDS if field not in TOOLCHAIN_FIELDS)
    elif comparison != "source":
        raise ValueError(f"Unknown comparison: {comparison}")
    mismatches = [
        field for field in matched_fields
        if field not in baseline or field not in candidate or baseline[field] != candidate[field]
    ]
    if mismatches:
        raise RuntimeError(f"Unmatched runner, toolchain or cache conditions: {', '.join(mismatches)}")
    before, after = (r["gradle_wall_seconds"] for r in (baseline, candidate))
    phase_deltas = {
        name: candidate["native_phase_ms"][name] - duration
        for name, duration in baseline["native_phase_ms"].items()
        if name in candidate["native_phase_ms"]
    }
    report = {"schema": 1, "mode": baseline["mode"], "comparison": comparison, "run_id": baseline["run_id"],
            "baseline_sha": baseline["source_sha"], "candidate_sha": candidate["source_sha"],
            "toolchains": {
                r["role"]: {field: r.get(field) for field in TOOLCHAIN_FIELDS}
                for r in (baseline, candidate)
            },
            "baseline_gradle_seconds": before, "candidate_gradle_seconds": after,
            "gradle_delta_seconds": after - before, "native_phase_delta_ms": phase_deltas,
            "dependency_cache_window_seconds": {
                r["role"]: r["dependency_cache_step_window_seconds"] for r in (baseline, candidate)
            }}
    if any("memory" in role for role in (baseline, candidate)):
        before_memory, after_memory = (role.get("memory", {}).get("summary", {})
                                       for role in (baseline, candidate))
        report["memory"] = {
            "baseline": before_memory,
            "candidate": after_memory,
            "delta": {
                name: after_memory[name] - value
                for name, value in before_memory.items()
                if value is not None and after_memory.get(name) is not None
            },
        }
    return report


def konan_state(root: Path, data: Path) -> dict:
    if not data.is_dir():
        return {"entries": [], "kib": 0}
    return {"entries": sorted(path.name for path in data.iterdir()),
            "kib": int(output(root, "du", "-sk", str(data)).split()[0])}


def run(args: argparse.Namespace) -> None:
    root, out = args.source.resolve(strict=True), args.report.resolve()
    if not re.fullmatch(r"[0-9a-f]{40}", args.expected_sha):
        raise RuntimeError("Expected a full source SHA")
    head = output(root, "git", "rev-parse", "HEAD")
    tree = output(root, "git", "rev-parse", "HEAD^{tree}")
    if head != args.expected_sha or output(root, "git", "status", "--porcelain"):
        raise RuntimeError("Checked-out source is dirty or does not match the requested SHA")
    if platform.system() != "Darwin" or platform.machine() != "arm64":
        raise RuntimeError("The lab requires the standard ARM64 macOS runner")
    xcode = output(root, "xcodebuild", "-version")
    if xcode != "Xcode 26.3\nBuild version 17C529":
        raise RuntimeError(f"Unexpected Xcode build: {xcode}")
    if (root / FRAMEWORK).parent.exists():
        raise RuntimeError("Framework output must be cold")
    native_data = args.native_data.resolve()
    if native_data.exists():
        raise RuntimeError("Each comparison role requires a clean Native data path")
    out.mkdir(parents=True, exist_ok=False)
    command = ["./gradlew", TASK, "--dependency-verification=strict", "--no-daemon",
               "--no-build-cache", "--no-configuration-cache", "--console=plain",
               "-Pparlor.profileIosReleaseLink=true",
               "-Pkotlin.internal.compiler.arguments.log.level=warning", f"-Pkonan.data.dir={native_data}"]
    command += ["--dry-run"] if args.mode == "plan" else ["--profile"]
    konan_before = konan_state(root, native_data)
    gradle_home = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle"))
    gradle_home_empty = not gradle_home.exists() or not any(gradle_home.iterdir())
    started_at = datetime.now(timezone.utc).isoformat()
    with (out / "gradle.log").open("wb") as log:
        exit_code, seconds, memory = measure_gradle(root, command, log)
    with (root / "gradle/libs.versions.toml").open("rb") as catalog:
        kotlin_version = tomllib.load(catalog)["versions"]["kotlin"]
    wrapper = dict(
        line.split("=", 1)
        for line in (root / "gradle/wrapper/gradle-wrapper.properties").read_text().splitlines()
        if line.startswith(("distributionUrl=", "distributionSha256Sum="))
    )
    report = {"schema": 1, "run_id": os.environ.get("GITHUB_RUN_ID"),
              "run_attempt": os.environ.get("GITHUB_RUN_ATTEMPT"), "source_sha": head,
              "source_tree": tree, "role": args.role, "mode": args.mode,
              "started_at": started_at, "finished_at": datetime.now(timezone.utc).isoformat(),
              "gradle_wall_seconds": seconds, "exit_code": exit_code, "memory": memory,
              "xcode": xcode, "macos": platform.mac_ver()[0], "architecture": platform.machine(),
              "runner_image_version": os.environ.get("ImageVersion"),
              "logical_cpus": output(root, "sysctl", "-n", "hw.logicalcpu"),
              "jdk": output(root, "java", "--version").splitlines()[0],
              "kotlin_version": kotlin_version, "gradle_distribution": wrapper["distributionUrl"].replace(r"\:", ":"),
              "gradle_distribution_sha256": wrapper.get("distributionSha256Sum"),
              "gradle_home_empty": gradle_home_empty,
              "dependency_cache_step_window_seconds": int(os.environ["PARLOR_LAB_CACHE_SECONDS"]),
              "dependency_cache_match": os.environ.get("PARLOR_LAB_CACHE_MATCH"),
              "dependency_cache_exact_hit": os.environ.get("PARLOR_LAB_CACHE_HIT") == "true",
              "konan_before": konan_before, "konan_after": konan_state(root, native_data),
              "gradle_task_output_cache": False, "gradle_configuration_cache": False,
              "command": command}
    try:
        if exit_code:
            raise RuntimeError(f"Gradle exited with {exit_code}. Inspect gradle.log.")
        report.update(execution_evidence((out / "gradle.log").read_text(errors="replace"), args.mode))
        if args.mode == "link":
            binary = root / FRAMEWORK
            subprocess.run(["xcrun", "lipo", "-verify_arch", "arm64", str(binary)], check=True)
            with binary.open("rb") as stream:
                digest = hashlib.file_digest(stream, "sha256").hexdigest()
            report["framework"] = {"bytes": binary.stat().st_size, "sha256": digest}
            for profile in (root / "build/reports/profile").glob("profile-*.html"):
                shutil.copy2(profile, out)
        report["result"] = "PASS"
    except (OSError, ValueError, RuntimeError, subprocess.SubprocessError) as error:
        report["result"] = "FAIL"
        report["error"] = str(error)
        raise
    finally:
        (out / "report.json").write_text(json.dumps(report, indent=2, sort_keys=True) + "\n")
    print(f"{args.role} {args.mode}: {seconds:.1f}s, source {head}")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    if len(sys.argv) > 1 and sys.argv[1] == "compare":
        parser.add_argument("baseline", type=Path)
        parser.add_argument("candidate", type=Path)
        parser.add_argument("--comparison", choices=("source", "toolchain"), default="source")
        args = parser.parse_args(sys.argv[2:])
        report = compare_reports(json.loads(args.baseline.read_text()), json.loads(args.candidate.read_text()),
                                 args.comparison)
        print(json.dumps(report, indent=2, sort_keys=True))
        return
    parser.add_argument("--source", type=Path, required=True)
    parser.add_argument("--report", type=Path, required=True)
    parser.add_argument("--native-data", type=Path, required=True)
    parser.add_argument("--expected-sha", required=True)
    parser.add_argument("--role", choices=("baseline", "candidate"), required=True)
    parser.add_argument("--mode", choices=("plan", "link"), required=True)
    run(parser.parse_args())


if __name__ == "__main__":
    main()
