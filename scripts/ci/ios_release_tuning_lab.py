"""Run matched simulator ARM64 Release link experiments on a hosted runner."""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import platform
import plistlib
import re
import signal
import subprocess
import tempfile
import time
import uuid
from pathlib import Path

from scripts.ci import native_link_lab, owned_ci_simulator as simulator
from scripts.ci.verification_hygiene import timestamp, write_new

BASELINE_JVM = ("-Xmx6g", "-XX:+UseParallelGC")
# HotSpot rejects a maximum below the default minimum of 40.
G1_JVM = ("-Xmx3584m", "-XX:+UseG1GC", "-XX:MinHeapFreeRatio=20", "-XX:MaxHeapFreeRatio=20")
SKIP_INIT = "parlor.iosReleaseSkipRedundantInitElim"
SMALL_BINARY = "parlor.iosReleaseSmallBinary"
PROFILES = {
    "baseline": (BASELINE_JVM, ()),
    "g1gc-3584m": (G1_JVM, ()),
    "skip-init-elim": (BASELINE_JVM, (SKIP_INIT,)),
    "small-binary-and-skip-init-elim": (BASELINE_JVM, (SMALL_BINARY, SKIP_INIT)),
    "g1gc-and-small-binary-and-skip-init-elim": (G1_JVM, (SMALL_BINARY, SKIP_INIT)),
}
NATIVE_FLAGS = {
    SKIP_INIT: "-Xdisable-phases=RemoveRedundantCallsToStaticInitializersPhase",
    SMALL_BINARY: "-Xbinary=smallBinary=true",
}
TASK = native_link_lab.TASK
FRAMEWORK = native_link_lab.FRAMEWORK
XCODE = "Xcode 26.3\nBuild version 17C529"
SAMPLE_SECONDS = 15
TESTS = (
    "IOSAppLaunchUITests/testColdLaunchRendersComposeHomeWithoutUnexpectedAlert",
    "IOSAppLaunchUITests/testOriginalGamesExposeLocalAndNearbySetupInEnglish",
)


def capture(*command: str, cwd: Path | None = None, timeout: int = 60) -> str:
    return subprocess.check_output(command, cwd=cwd, text=True, timeout=timeout).strip()


def save(path: Path, value: dict) -> None:
    pending = path.with_suffix(".tmp")
    pending.write_text(json.dumps(value, indent=2) + "\n", encoding="utf-8")
    pending.replace(path)


def process_rss(ps: str, pid: int) -> dict:
    """Sample only the build's descendants; compiler code may run in Gradle's JVM."""
    children: dict[int, list[int]] = {}
    processes = {}
    for line in ps.splitlines():
        process, parent, rss, *command = line.split(maxsplit=3)
        process = int(process)
        children.setdefault(int(parent), []).append(process)
        processes[process] = (int(rss), command[0] if command else "")

    totals = {"gradle_rss_kib": 0, "konan_rss_kib": 0, "gradle_konan_rss_kib": 0}
    pending = [pid]
    while pending:
        process = pending.pop()
        pending.extend(children.get(process, []))
        rss, command = processes.get(process, (0, ""))
        if re.search(r"\b(?:konanc|KonanDriver|K2Native)\b", command):
            totals["konan_rss_kib"] += rss
        elif "GradleDaemon" in command or "GradleWrapperMain" in command:
            totals["gradle_rss_kib"] += rss
    totals["gradle_konan_rss_kib"] = totals["gradle_rss_kib"] + totals["konan_rss_kib"]
    return totals


def memory_sample(stage: str, elapsed: float, pid: int | None = None) -> dict:
    return {
        "stage": stage,
        "elapsed_seconds": round(elapsed, 3),
        "vm_stat": capture("vm_stat", timeout=3),
        "vm_swapusage": capture("sysctl", "-n", "vm.swapusage", timeout=3),
        "hw_memsize_bytes": int(capture("sysctl", "-n", "hw.memsize", timeout=3)),
        **(process_rss(capture("ps", "-axww", "-o", "pid=,ppid=,rss=,command=", timeout=3), pid)
           if pid is not None else {}),
    }


def logged(command: list[str], root: Path, log: Path, timeout: int, env: dict,
           samples: list[dict] | None = None) -> int:
    start = time.monotonic()
    with log.open("xb") as stream:
        with subprocess.Popen(command, cwd=root, env=env, stdout=stream, stderr=subprocess.STDOUT,
                              start_new_session=True) as process:
            try:
                if samples is None:
                    return process.wait(timeout=timeout)
                while process.poll() is None:
                    elapsed = time.monotonic() - start
                    if elapsed >= timeout:
                        raise subprocess.TimeoutExpired(command, timeout)
                    samples.append(memory_sample("during", elapsed, process.pid))
                    remaining = min(SAMPLE_SECONDS * (len(samples) - 1), timeout) - (time.monotonic() - start)
                    try:
                        return process.wait(timeout=max(0, remaining))
                    except subprocess.TimeoutExpired:
                        pass
                return process.returncode
            finally:
                if process.poll() is None:
                    try:
                        os.killpg(process.pid, signal.SIGKILL)
                    except ProcessLookupError:
                        pass
                    process.wait()


def gradle_environment(scratch: Path, profile: str) -> dict:
    jvm, enabled = PROFILES[profile]
    gradle_home = scratch / "gradle"
    gradle_home.mkdir()
    properties = {
        "org.gradle.jvmargs": " ".join((*jvm, "-Dfile.encoding=UTF-8")),
        "org.gradle.workers.max": "2",
        "org.gradle.caching": "false",
        "org.gradle.configuration-cache": "false",
        "kotlin.compiler.execution.strategy": "in-process",
        "kotlin.internal.compiler.arguments.log.level": "warning",
        "konan.data.dir": str(scratch / "konan"),
        "parlor.profileIosReleaseLink": "true",
        **{key: str(key in enabled).lower() for key in NATIVE_FLAGS},
    }
    (gradle_home / "gradle.properties").write_text(
        "".join(f"{key}={value}\n" for key, value in properties.items()), encoding="utf-8")
    # Use the same controlled settings for the measured link and Xcode's embed phase.
    env = {key: value for key, value in os.environ.items()
           if not key.startswith("ORG_GRADLE_PROJECT_") and key not in {
               "GRADLE_OPTS", "JAVA_OPTS", "JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS", "KONAN_DATA_DIR",
               "OVERRIDE_KOTLIN_BUILD_IDE_SUPPORTED",
           }}
    return {**env, "GRADLE_USER_HOME": str(gradle_home)}


def link_evidence(log: str, daemon_log: str, profile: str) -> dict:
    evidence = native_link_lab.execution_evidence(log, "link")
    native = log.split(f"> Task {TASK}\n", 1)[1]
    jvm, enabled = PROFILES[profile]
    actual = set(re.findall(r"(?m)^[ \t]*(-X(?:binary|disable-phases)=[^\n]+?)[ \t]*$", native))
    measured = {arg for arg in actual if arg.startswith("-Xbinary=smallBinary=") or
                "RemoveRedundantCallsToStaticInitializersPhase" in arg}
    if measured != {NATIVE_FLAGS[key] for key in enabled}:
        raise RuntimeError(f"Unexpected compiler tuning flags: {sorted(measured)}")
    if not re.search(r"(?m)^\s*-Xprofile-phases[ \t]*$", native):
        raise RuntimeError("Missing -Xprofile-phases compiler argument")
    # The daemon's own startup line proves these options reached the measured JVM.
    context = re.search(r"DefaultDaemonContext\[.*?daemonOpts=([^\]\n]+)\]", daemon_log)
    if context is None:
        raise RuntimeError("Missing Gradle daemon JVM evidence")
    effective = [arg for arg in context[1].split(",")
                 if arg.startswith(("-Xmx", "-XX:+Use", "-XX:MinHeapFreeRatio=", "-XX:MaxHeapFreeRatio="))]
    if sorted(effective) != sorted(jvm):
        raise RuntimeError(f"Unexpected measured Gradle JVM tuning: {effective}")
    phases = evidence["native_phase_ms"]
    return {**evidence, "optimization_argument": "-opt", "compiler_tuning_flags": sorted(measured),
            "effective_jvm_tuning_flags": effective,
            "top_native_phases": sorted(phases.items(), key=lambda phase: (-phase[1], phase[0]))[:15]}


def binary_evidence(binary: Path) -> dict:
    archs = capture("xcrun", "lipo", "-archs", str(binary)).split()
    build = capture("xcrun", "vtool", "-show-build", str(binary))
    if archs != ["arm64"] or re.findall(r"(?m)^\s*platform\s+(\S+)\s*$", build) != ["IOSSIMULATOR"]:
        raise RuntimeError(f"{binary.name} is not an arm64 iOS Simulator Mach-O")
    with binary.open("rb") as stream:
        digest = hashlib.file_digest(stream, "sha256").hexdigest()
    return {"architectures": archs, "platform": "IOSSIMULATOR", "bytes": binary.stat().st_size, "sha256": digest}


def xctest_evidence(summary: dict, tests: dict, udid: str) -> dict:
    counts = {"totalTestCount": len(TESTS), "passedTests": len(TESTS),
              "failedTests": 0, "skippedTests": 0, "expectedFailures": 0}
    if summary.get("result") != "Passed" or any(
        type(summary.get(key)) is not int or summary[key] != count for key, count in counts.items()
    ):
        raise RuntimeError("XCTest did not report two passing, unskipped tests")
    configs = summary.get("devicesAndConfigurations", [])
    devices = tests.get("devices", [])
    if len(configs) != 1 or len(devices) != 1 or any(
        str(device.get("deviceId", "")).upper() != udid or device.get("architecture") != "arm64" or
        device.get("platform") != "iOS Simulator" for device in (configs[0].get("device", {}), devices[0])
    ):
        raise RuntimeError("XCTest evidence is not exclusive to the owned ARM64 simulator")
    pending = list(tests.get("testNodes", []))
    cases = []
    while pending:
        node = pending.pop()
        pending.extend(node.get("children", []))
        if node.get("nodeType") == "Test Case":
            cases.append(node)
    expected = sorted(test + "()" for test in TESTS)
    if (sorted(case.get("nodeIdentifier", "") for case in cases) != expected or
            any(case.get("result") != "Passed" for case in cases)):
        raise RuntimeError("XCTest evidence does not contain the exact passing smoke methods")
    return {case["nodeIdentifier"]: {"result": "PASS", "duration_seconds": case.get("durationInSeconds")}
            for case in cases}


def release_smoke(root: Path, out: Path, scratch: Path, env: dict,
                  report: dict, udid: str) -> None:
    smoke = report["release_smoke"]
    derived = scratch / "derived"
    base = ["xcodebuild", "-project", "iosApp/iosApp.xcodeproj", "-scheme", "iosApp",
            "-configuration", "Release", "-sdk", "iphonesimulator",
            "-destination", f"platform=iOS Simulator,id={udid}", "-destination-timeout", "120",
            "-derivedDataPath", str(derived), "-parallel-testing-enabled", "NO",
            "-maximum-concurrent-test-simulator-destinations", "1"]
    build_command = [*base, "ARCHS=arm64", "ONLY_ACTIVE_ARCH=YES", "CODE_SIGNING_ALLOWED=NO",
                     "CODE_SIGNING_REQUIRED=NO", "build-for-testing"]
    wrapper_log = out / "xcode-release-build.log"
    smoke["build_exit_code"] = logged(build_command, root, wrapper_log, 12 * 60, env)
    if smoke["build_exit_code"]:
        raise RuntimeError("Release build-for-testing failed")
    links = native_link_lab.LINK.findall(wrapper_log.read_text(errors="replace"))
    if links != [(TASK, "UP-TO-DATE")]:
        raise RuntimeError(f"Release wrapper did not reuse exactly the measured link: {links}")
    app = derived / "Build/Products/Release-iphonesimulator/Parlor.app"
    with (app / "Info.plist").open("rb") as stream:
        plist = plistlib.load(stream)
    if plist.get("CFBundleIdentifier") != "me.parlor.ios" or plist.get("CFBundleExecutable") != "Parlor":
        raise RuntimeError("Unexpected Release wrapper bundle identity")
    embedded = binary_evidence(app / "Frameworks/ComposeApp.framework/ComposeApp")
    if embedded != report["framework"] or binary_evidence(root / FRAMEWORK) != embedded:
        raise RuntimeError("Embedded framework differs from the measured Release link")
    dependencies = capture("xcrun", "otool", "-L", str(app / "Parlor"))
    if "@rpath/ComposeApp.framework/ComposeApp " not in dependencies:
        raise RuntimeError("Release wrapper is not linked against the embedded ComposeApp framework")
    smoke.update(bundle_id=plist["CFBundleIdentifier"], app_binary=binary_evidence(app / "Parlor"),
                 embedded_framework=embedded, gradle_link_outcome="UP-TO-DATE")
    bundle = out / "release-smoke.xcresult"
    test_command = [*base, "-resultBundlePath", str(bundle),
                    *[f"-only-testing:iosAppUITests/{test}" for test in TESTS], "test-without-building"]
    smoke["test_exit_code"] = logged(test_command, root, out / "xcode-release-test.log", 10 * 60, env)
    receipts = {}
    for view in ("summary", "tests"):
        if bundle.is_dir():
            receipts[view] = json.loads(capture("xcrun", "xcresulttool", "get", "test-results",
                                                view, "--path", str(bundle)))
            save(out / f"xcresult-{view}.json", receipts[view])
    if smoke["test_exit_code"] or set(receipts) != {"summary", "tests"}:
        raise RuntimeError("Release runtime smoke failed or its XCTest evidence is missing")
    smoke["tests"] = xctest_evidence(receipts["summary"], receipts["tests"], udid)
    if binary_evidence(app / "Frameworks/ComposeApp.framework/ComposeApp") != embedded:
        raise RuntimeError("Embedded framework changed during test-without-building")


def task_identity() -> dict:
    return {name: os.environ[name] for name in ("GITHUB_SHA", "GITHUB_RUN_ID", "GITHUB_RUN_ATTEMPT")}


def clean_simulator(out: Path, claim: dict, backend) -> dict:
    try:
        receipt = simulator.cleanup(out / "owned", claim, backend)
    except (OSError, RuntimeError, ValueError, subprocess.SubprocessError) as error:
        save(out / "simulator-cleanup.json", {"result": "FAIL", "claim": claim, "error": str(error)})
        raise
    receipt.update(claim=claim, finished_at=timestamp())
    save(out / "simulator-cleanup.json", receipt)
    return receipt


def qualify(root: Path, out: Path, scratch: Path, env: dict, report: dict) -> None:
    claim = {"task": task_identity(), "cycle": out.name, "nonce": uuid.uuid4().hex}
    write_new(out / "simulator-claim.json", claim)
    backend = simulator.SimctlBackend()
    smoke = report["release_smoke"]
    try:
        udid = simulator.create(out / "owned", claim, backend)
        plan = simulator.read_record(simulator.paths(out / "owned")[0])
        smoke.update(simulator_udid=udid, simulator_runtime=plan["runtime"], simulator_device_type=plan["device_type"])
        release_smoke(root, out, scratch, env, report, udid)
    finally:
        smoke["cleanup_receipt"] = clean_simulator(out, claim, backend)
    cleanup = smoke["cleanup_receipt"]
    if cleanup["result"] != "PASS" or cleanup["udid"] != udid:
        raise RuntimeError("Missing successful cleanup receipt for the tested simulator")
    smoke["result"] = "PASS"


def measure(root: Path, out: Path, scratch: Path, profile: str, smoke: bool, report: dict) -> None:
    env = gradle_environment(scratch, profile)
    command = ["./gradlew", TASK, "--dependency-verification=strict", "--no-daemon", "--max-workers=2",
               "--no-build-cache", "--no-configuration-cache", "--console=plain"]
    gradle_log = out / "gradle.log"
    samples = [memory_sample("before", 0)]
    report.update(command=command, sample_interval_seconds=SAMPLE_SECONDS, memory_samples=samples)
    started = time.monotonic()
    try:
        report["gradle_exit_code"] = logged(command, root, gradle_log, 100 * 60, env, samples)
    finally:
        report["gradle_wall_seconds"] = round(time.monotonic() - started, 3)
        during = samples[1:]
        report["peak_rss_kib"] = {key: max(sample[key] for sample in during)
                                  for key in during[0] if key.endswith("_rss_kib")} if during else {}
    if report["gradle_exit_code"]:
        raise RuntimeError(f"Gradle exited with {report['gradle_exit_code']}")
    samples.append(memory_sample("after", report["gradle_wall_seconds"]))
    if report["peak_rss_kib"].get("gradle_rss_kib", 0) <= 0:
        raise RuntimeError("Gradle RSS telemetry did not observe the build JVM")
    daemon_logs = list(Path(env["GRADLE_USER_HOME"]).glob("daemon/*/daemon-*.out.log"))
    if len(daemon_logs) != 1:
        raise RuntimeError("Expected exactly one measured Gradle daemon log")
    daemon_log = daemon_logs[0].read_text(errors="replace")
    report.update(link_evidence(gradle_log.read_text(errors="replace"), daemon_log, profile))
    report["framework"] = binary_evidence(root / FRAMEWORK)
    if smoke:
        report["release_smoke"]["result"] = "FAIL"
        qualify(root, out, scratch, env, report)


def compare(baseline: dict, candidate: dict) -> dict:
    for key in ("simulator_runtime", "simulator_device_type"):
        if baseline["release_smoke"].get(key) != candidate["release_smoke"].get(key):
            raise RuntimeError("A/B smoke used different simulator configurations")
    fields = ("gradle_wall_seconds", "framework_bytes")
    before, after = (
        {**row, "framework_bytes": row["framework"]["bytes"]} for row in (baseline, candidate)
    )
    return {
        "baseline_profile": before["profile"],
        "candidate_profile": after["profile"],
        "candidate_minus_baseline": {key: round(after[key] - before[key], 3) for key in fields},
        "native_phase_delta_ms": {key: ms - before["native_phase_ms"][key]
                                  for key, ms in after["native_phase_ms"].items() if key in before["native_phase_ms"]},
    }


def run(source: Path, out: Path, profile: str, smoke: bool) -> None:
    out.mkdir(parents=True)
    report = {"schema": 1, "profile": profile, "run_release_smoke": smoke, "result": "FAIL",
              "release_runtime_qualification": "NOT_RUN", "legs": [], "started_at": timestamp()}
    try:
        task = task_identity()
        sha = capture("git", "rev-parse", "HEAD", cwd=source)
        if sha != task["GITHUB_SHA"] or capture("git", "status", "--porcelain", cwd=source):
            raise RuntimeError("Expected the clean dispatch SHA")
        xcode = capture("xcodebuild", "-version")
        cpus = int(capture("sysctl", "-n", "hw.logicalcpu"))
        memory = int(capture("sysctl", "-n", "hw.memsize"))
        java = capture("java", "--version").splitlines()[0]
        report.update(source_sha=sha, source_tree=capture("git", "rev-parse", "HEAD^{tree}", cwd=source),
                      run_id=task["GITHUB_RUN_ID"], run_attempt=task["GITHUB_RUN_ATTEMPT"],
                      runner_image_version=os.getenv("ImageVersion"), xcode=xcode, java=java,
                      macos=platform.mac_ver()[0], architecture=platform.machine(), logical_cpus=cpus,
                      hw_memsize_bytes=memory, dependency_state="fresh Gradle and Konan homes per leg")
        if (platform.system() != "Darwin" or platform.machine() != "arm64" or cpus != 3 or
                not 7_000_000_000 <= memory <= 7 * 1024**3 or xcode != XCODE or
                not re.match(r"^(?:openjdk|java) 21(?:[.\s]|$)", java)):
            raise RuntimeError("Expected the 3-core, 7 GB ARM64 runner, Xcode 26.3 (17C529), and JDK 21")
        profiles = ("baseline",) if profile == "baseline" else ("baseline", profile)
        for selected in profiles:
            leg = {"profile": selected, "result": "FAIL",
                   "release_smoke": {"result": "NOT_RUN" if smoke else "SKIPPED"}}
            report["legs"].append(leg)
            leg_out = out / selected
            leg_out.mkdir()
            try:
                with tempfile.TemporaryDirectory(prefix="parlor-release-", dir=out.parent) as path:
                    scratch = Path(path)
                    root = scratch / "source"
                    capture("git", "worktree", "add", "--detach", str(root), sha, cwd=source)
                    try:
                        measure(root, leg_out, scratch, selected, smoke, leg)
                    finally:
                        capture("git", "worktree", "remove", "--force", str(root), cwd=source)
                leg["result"] = "PASS"
            except (OSError, RuntimeError, ValueError, subprocess.SubprocessError) as error:
                leg["error"] = str(error)
                print(f"{selected}: {error}", flush=True)
            finally:
                save(out / "report.json", report)
        if smoke:
            report["release_runtime_qualification"] = "FAIL"
        if all("framework" in leg for leg in report["legs"]) and len(report["legs"]) == 2:
            report["comparison"] = compare(*report["legs"])
        if any(leg["result"] != "PASS" for leg in report["legs"]):
            raise RuntimeError("A Release experiment leg failed; inspect the evidence")
        if smoke:
            report["release_runtime_qualification"] = "PASS"
        report["result"] = "PASS"
    except BaseException as error:
        report["error"] = str(error)
        raise
    finally:
        report["finished_at"] = timestamp()
        save(out / "report.json", report)


def recover(out: Path) -> None:
    failed = []
    for profile in PROFILES:
        leg = out / profile
        claim_path = leg / "simulator-claim.json"
        if not claim_path.exists():
            continue
        claim = simulator.read_record(claim_path)
        if (claim["task"] != task_identity() or claim["cycle"] != profile or
                not re.fullmatch(r"[0-9a-f]{32}", claim["nonce"])):
            raise RuntimeError("Simulator claim belongs to another experiment")
        receipt = leg / "simulator-cleanup.json"
        if receipt.exists():
            cleanup = simulator.read_record(receipt)
            if cleanup.get("claim") == claim and cleanup.get("result") in {"PASS", "NOT_CREATED"}:
                continue
        try:
            clean_simulator(leg, claim, simulator.SimctlBackend())
        except (OSError, RuntimeError, ValueError, subprocess.SubprocessError) as error:
            failed.append(f"{profile}: {error}")
    if failed:
        raise RuntimeError("Simulator cleanup recovery failed: " + "; ".join(failed))


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    experiment = commands.add_parser("run")
    experiment.add_argument("--profile", choices=PROFILES, required=True)
    experiment.add_argument("--run-release-smoke", choices=("true", "false"), required=True)
    commands.add_parser("cleanup")
    args = parser.parse_args()
    if os.environ.get("GITHUB_EVENT_NAME") != "workflow_dispatch" or not os.environ.get(
        "GITHUB_REF", ""
    ).startswith("refs/heads/perf/"):
        parser.error("Only manual perf/* branch dispatches may run this lab")
    task = task_identity()
    for key in ("GITHUB_RUN_ID", "GITHUB_RUN_ATTEMPT"):
        if not re.fullmatch(r"[1-9][0-9]*", task[key]):
            parser.error(f"Invalid {key}")
    out = Path(os.environ["RUNNER_TEMP"]).resolve(strict=True) / (
        f"parlor-ios-release-tuning-{task['GITHUB_RUN_ID']}-{task['GITHUB_RUN_ATTEMPT']}")
    if args.command == "cleanup":
        recover(out)
    else:
        def interrupt(signum, _frame):
            raise SystemExit(f"Experiment interrupted by signal {signum}")

        signal.signal(signal.SIGTERM, interrupt)
        run(Path.cwd(), out, args.profile, args.run_release_smoke == "true")


if __name__ == "__main__":
    main()
