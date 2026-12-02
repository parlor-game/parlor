"""Compare Debug KLIB cache replay and run the Swift host suite on two simulators."""

from __future__ import annotations

import argparse
import hashlib
import itertools
import json
import os
import platform
import re
import shutil
import signal
import stat
import subprocess
import time
import tomllib
import uuid
from collections import Counter
from pathlib import Path

from scripts.ci import owned_ci_simulator
from scripts.ci.native_link_lab import output
from scripts.ci.verification_hygiene import write_new

TARGET = "iosSimulatorArm64"
KOTLIN = "2.4.10"
XCODE = "17C529"
CACHE_ROOT = Path(f"kotlin-native-prebuilt-macos-aarch64-{KOTLIN}/klib/cache")
SYSTEM_CACHE = CACHE_ROOT / "ios_simulator_arm64-gSTATIC-system"
USER_CACHE = CACHE_ROOT / "ios_simulator_arm64-gSTATIC-user-pl"
KEY_INPUTS = (
    "gradle/libs.versions.toml", "gradle/verification-metadata.xml",
    "gradle/wrapper/gradle-wrapper.properties", "gradle.properties",
    "build-logic/convention/src/",
)
DEPENDENCY_PATHS = ("caches/modules-2", "wrapper/dists")
EVIDENCE_LIMIT = 16 * 1024 * 1024
TEST_PATH = re.compile(r"[^\W\d][\w.]*/[^\W\d][\w.]*/test\w*")
FRAMEWORK_TASK = ":composeApp:linkDebugFrameworkIosSimulatorArm64"
KMP_TASK = "productionIosSimulatorRuntimeTests"
KMP_LINK = ":composeApp:linkDebugTestIosSimulatorArm64"
GRADLE = ("./gradlew", "--dependency-verification=strict", "--no-daemon",
          "--no-build-cache", "--no-configuration-cache", "--console=plain")
DURATIONS = Path(__file__).with_name("apple_swift_test_durations.json")
RUN_STAGES = {
    "debug-cache-bench": ("kmp-cold", "kmp-warm"),
    "swift-shard-bench": ("shard-1", "shard-2"),
}


def require(condition, message: str) -> None:
    if not condition:
        raise RuntimeError(message)


def sha256(path: Path) -> str:
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def provenance(root: Path, runner_os: str, runner_arch: str, xcode_build: str) -> dict:
    with (root / KEY_INPUTS[0]).open("rb") as stream:
        kotlin = tomllib.load(stream)["versions"]["kotlin"]
    require((runner_os, runner_arch, kotlin, xcode_build) == ("macOS", "ARM64", KOTLIN, XCODE),
            "Reverify Debug cache layout for a new host, Kotlin version or Xcode build")
    tracked = subprocess.check_output(["git", "ls-files", "-z"], cwd=root).decode().split("\0")
    inputs = {path for path in tracked if path.endswith(".gradle.kts") or path.startswith(KEY_INPUTS[-1])}
    require(bool(inputs) and set(KEY_INPUTS[:-1]) <= set(tracked), "Incomplete Gradle provenance inputs")
    inputs.update(KEY_INPUTS[:-1])
    for name in inputs:
        path = root / name
        require(path.is_file() and path.resolve() == path, f"Invalid provenance file {name}")
    return dict(runner_os=runner_os, runner_arch=runner_arch, kotlin_version=kotlin,
                xcode_build=xcode_build, target=TARGET,
                inputs={name: sha256(root / name) for name in sorted(inputs)})


def cache_key(identity: dict) -> str:
    digest = hashlib.sha256(json.dumps(identity, sort_keys=True, separators=(",", ":")).encode()).hexdigest()
    return "parlor-debug-klib-v1-" + "-".join(identity[name] for name in (
        "runner_os", "runner_arch", "kotlin_version", "xcode_build", "target")) + "-" + digest


def cache_write_allowed(event: str, ref: str) -> bool:
    """Guard any future persistent upload. The dispatch lab has no upload path for cache bytes."""
    return event == "push" and ref == "refs/heads/main"


def cache_inventory(payload: Path, roots: tuple[Path, Path]) -> dict:
    files = {}
    entries = 0
    size = 0
    for root in roots:
        directory = payload / root
        require(directory.is_dir() and directory.resolve() == directory, f"Invalid cache root {directory}")
        count = len(files)
        for path in sorted(directory.rglob("*")):
            info = path.lstat()
            entries += 1
            size += info.st_size
            require(entries <= 100_000 and size <= 8 * 1024**3, "Debug cache exceeds inventory bounds")
            relative = path.relative_to(directory.parent).as_posix()
            if stat.S_ISDIR(info.st_mode):
                files[relative] = {"directory": True}
            else:
                require(stat.S_ISREG(info.st_mode) and info.st_nlink == 1, f"Unsafe cache entry {relative}")
                files[relative] = {"size": info.st_size, "sha256": sha256(path)}
        require(any(path.endswith(".a") and entry.get("size", 0) > 0
                    for path, entry in list(files.items())[count:]), f"No compiled archives in {directory.name}")
    return files


def read_json(path: Path) -> dict:
    require(path.is_file() and not path.is_symlink() and path.stat().st_size <= EVIDENCE_LIMIT,
            f"Missing, redirected or oversized evidence {path}")
    value = json.loads(path.read_text(encoding="utf-8"))
    require(isinstance(value, dict), f"Expected a JSON object in {path}")
    return value


def snapshot_entries(snapshot: Path) -> dict:
    payload = snapshot / "payload"
    roots = (Path(SYSTEM_CACHE.name), Path(USER_CACHE.name))
    require({entry.name for entry in payload.iterdir()} == {root.name for root in roots},
            "Unexpected Debug cache roots")
    return cache_inventory(payload, roots)


def seal_cache(snapshot: Path, identity: dict) -> dict:
    manifest = {"key": cache_key(identity), "provenance": identity, "entries": snapshot_entries(snapshot)}
    write_new(snapshot / "manifest.json", manifest)
    return manifest


def validate_cache(snapshot: Path, identity: dict, expected: dict) -> None:
    manifest = read_json(snapshot / "manifest.json")
    require(manifest == expected and manifest["key"] == cache_key(identity) and
            manifest["provenance"] == identity, "Debug cache provenance or manifest mismatch")
    require(manifest["entries"] == snapshot_entries(snapshot), "Debug cache entries failed integrity check")


def baseline_durations() -> dict[str, int]:
    return read_json(DURATIONS)["milliseconds"]


def test_id(target: str, suite: str, method: str) -> str:
    value = f"{target}/{suite}/{method.removesuffix('()')}"
    require(bool(TEST_PATH.fullmatch(value)), f"Unexpected XCTest identifier {value}")
    return value


def enumeration_ids(document: dict, baseline: dict) -> list[str]:
    require(not document.get("errors") and len(document["values"]) == 1, "Expected one XCTest plan")
    identifiers = []
    for target in document["values"][0]["children"]:
        for suite in target["children"]:
            for method in suite["children"]:
                require(not method.get("children"), "Unexpected nested XCTest method")
                identifiers.append(test_id(target["name"].removesuffix(".xctest"), suite["name"], method["name"]))
    require(len(set(identifiers)) == len(identifiers), "Duplicate enumerated XCTest ID")
    missing = sorted(baseline.keys() - set(identifiers))
    require(len(identifiers) >= 2 and not missing, f"Missing baseline XCTest IDs: {missing}")
    return sorted(identifiers)


def balance(ids: list[str], measured: dict[str, int]) -> list[dict]:
    # Exhaustively partition the eleven long journeys, then assign all remaining cases
    # to the currently lighter shard. New cases receive a one-second estimate.
    long = sorted(test for test in ids if measured.get(test, 0) >= 5_000)
    short = sorted(set(ids) - set(long), key=lambda test: (-measured.get(test, 1_000), test))
    require(len(long) <= 16, "Revisit the shard planner with a larger timed suite")
    best = None
    for sides in itertools.product((0, 1), repeat=len(long)):
        if sides and sides[0]:
            continue  # Swapping both shard labels produces the same partition.
        groups = [[], []]
        totals = [0, 0]
        for test, index in zip(long, sides):
            groups[index].append(test)
            totals[index] += measured[test]
        for test in short:
            index = min(range(2), key=lambda side: (totals[side], len(groups[side]), side))
            groups[index].append(test)
            totals[index] += measured.get(test, 1_000)
        score = (max(totals), abs(len(groups[0]) - len(groups[1])))
        if best is None or score < best[0]:
            best = score, groups, totals
    _, groups, totals = best
    return [dict(ids=sorted(group), estimated_ms=total) for group, total in zip(groups, totals)]


def verified_tests(summary: dict, tree: dict, device: str, expected: list[str]) -> Counter:
    count = len(expected)
    fields = dict(result="Passed", totalTestCount=count, passedTests=count, failedTests=0,
                  skippedTests=0, expectedFailures=0)
    require(all(type(summary.get(key)) is type(value) and summary[key] == value
                for key, value in fields.items()) and not summary.get("testFailures"),
            "XCTest summary does not match the exact passing shard count")
    configurations, devices = summary["devicesAndConfigurations"], tree["devices"]
    require(len(configurations) == len(devices) == 1 and all(
        row["deviceId"] == device and row["architecture"] == "arm64" and row["platform"] == "iOS Simulator"
        for row in (configurations[0]["device"], devices[0])), "XCTest result came from a different simulator")

    pending = [(node, None) for node in tree["testNodes"]]
    seen = Counter()
    visited = 0
    while pending:
        node, target = pending.pop()
        kind = node["nodeType"]
        visited += 1
        require(visited <= 10_000, "Oversized XCTest test tree")
        if kind in ("UI test bundle", "Unit test bundle"):
            target = node["name"].removesuffix(".xctest")
        if kind == "Test Case":
            require(node["result"] == "Passed" and target is not None, "XCTest case failed or has no bundle")
            parts = node["nodeIdentifier"].split("/")
            require(len(parts) == 2, f"Unexpected XCTest case identifier {node['nodeIdentifier']}")
            seen[test_id(target, *parts)] += 1
        require(kind not in ("Repetition", "Test Case Run", "Arguments"), "Unexpected repeated XCTest execution")
        pending.extend((child, target) for child in node.get("children", []))
    require(seen == Counter(expected), f"XCTest ID mismatch: expected {Counter(expected)}, observed {seen}")
    return seen


class Commands:
    def __init__(self):
        self.cancelled = False

    def cancel(self, *_):
        self.cancelled = True

    def check(self):
        require(not self.cancelled, "Benchmark cancelled")

    def run(self, jobs: list[tuple[list[str], Path]], *, cwd: Path, env: dict, timeout: int) -> list[float]:
        self.check()
        started, processes, durations = time.monotonic(), [], {}
        try:
            for command, log in jobs:
                print(f"Starting {log.stem}", flush=True)
                with log.open("xb") as stream:
                    processes.append(subprocess.Popen(command, cwd=cwd, env=env, stdout=stream,
                                                      stderr=subprocess.STDOUT, start_new_session=True))
            while len(durations) < len(processes):
                self.check()
                elapsed = time.monotonic() - started
                require(elapsed < timeout, f"Benchmark command exceeded {timeout}s")
                for index, process in enumerate(processes):
                    result = process.poll()
                    if result is not None and index not in durations:
                        require(result == 0, f"Command exited {result}. See {jobs[index][1]}")
                        durations[index] = round(elapsed, 3)
                        print(f"Finished {jobs[index][1].stem} in {durations[index]:.3f}s", flush=True)
                if len(durations) < len(processes):
                    time.sleep(0.2)
            return [durations[index] for index in range(len(processes))]
        finally:
            active = [process for index, process in enumerate(processes) if index not in durations]
            for sig in (signal.SIGTERM, signal.SIGKILL):
                for process in active:
                    try:
                        os.killpg(process.pid, sig)
                    except ProcessLookupError:
                        pass
                if active and sig == signal.SIGTERM:
                    time.sleep(1)
            for process in active:
                process.wait(timeout=10)


def simulator_claim(report: Path, stage: str, task: dict) -> Path:
    prefix = report / stage
    claim = {"task": task, "cycle": stage, "nonce": uuid.uuid4().hex}
    write_new(prefix.with_suffix(".json"), claim)
    return prefix


def cleanup(report: Path, stages: tuple[str, ...], task: dict, backend) -> None:
    results = {}
    for stage in stages:
        prefix = report / stage
        claim_file = prefix.with_suffix(".json")
        try:
            if claim_file.exists() or claim_file.is_symlink():
                claim = owned_ci_simulator.read_record(claim_file)
                require(claim["task"] == task and claim["cycle"] == stage and
                        bool(re.fullmatch(r"[0-9a-f]{32}", claim["nonce"])), "Foreign simulator claim")
            else:
                claim = {"task": task, "cycle": stage, "nonce": ""}
            results[stage] = owned_ci_simulator.cleanup(prefix, claim, backend)
        except Exception as error:
            results[stage] = {"result": "FAIL", "error": str(error)}
    receipt = report / "simulator-cleanup.json"
    if receipt.exists():
        receipt = report / "simulator-cleanup-recheck.json"
    write_new(receipt, {"task": task, "simulators": results})
    require(all(row["result"] in ("PASS", "NOT_CREATED") for row in results.values()),
            f"Simulator cleanup failed. See {receipt}")


class Lab:
    def __init__(self, work: Path, report: Path, task: dict, commands: Commands, backend):
        self.work, self.report, self.task, self.commands, self.backend = work, report, task, commands, backend
        self.root = work / "source"
        self.gradle, self.konan = work / "gradle", work / "konan"
        self.env = {**os.environ, "GRADLE_USER_HOME": str(self.gradle), "KONAN_DATA_DIR": str(self.konan)}
        self.env["GRADLE_OPTS"] = ("-Dorg.gradle.caching=false -Dorg.gradle.configuration-cache=false "
                                   "-Dorg.gradle.project.kotlin.compiler.execution.strategy=in-process")
        self.env.pop("OVERRIDE_KOTLIN_BUILD_IDE_SUPPORTED", None)

    def command(self, label: str, *args: str, timeout: int = 2400) -> float:
        return self.commands.run([(list(args), self.report / f"{label}.log")],
                                 cwd=self.root, env=self.env, timeout=timeout)[0]

    def simulator(self, stage: str) -> str:
        self.commands.check()
        prefix = simulator_claim(self.report, stage, self.task)
        claim = owned_ci_simulator.read_record(prefix.with_suffix(".json"))
        return owned_ci_simulator.create(prefix, claim, self.backend)

    def boot(self, stage: str, device: str) -> float:
        return self.command(f"{stage}-boot", "xcrun", "simctl", "bootstatus", device, "-b", timeout=300)

    def swift(self) -> None:
        derived = self.work / "build-for-testing"
        build = self.command("build-for-testing", "xcodebuild", "-project", "iosApp/iosApp.xcodeproj",
                             "-scheme", "iosApp", "-configuration", "Debug", "-sdk", "iphonesimulator",
                             "-destination", "generic/platform=iOS Simulator", "-derivedDataPath", str(derived),
                             "ARCHS=arm64", "build-for-testing")
        runs = sorted((derived / "Build/Products").glob("*.xctestrun"))
        require(len(runs) == 1, "Expected one ARM64 Debug .xctestrun from build-for-testing")
        stages = RUN_STAGES["swift-shard-bench"]
        devices = [self.simulator(stage) for stage in stages]
        require(len(set(devices)) == 2, "Swift shards require distinct owned devices")
        plans = [owned_ci_simulator.read_record(owned_ci_simulator.paths(self.report / stage)[0])
                 for stage in stages]
        require(all(plans[0][key] == plans[1][key] for key in ("runtime", "device_type")),
                "Swift shards require a matching simulator runtime and device type")
        boot = self.commands.run([
            (["xcrun", "simctl", "bootstatus", device, "-b"], self.report / f"{stage}-boot.log")
            for stage, device in zip(stages, devices)
        ], cwd=self.root, env=self.env, timeout=300)
        base = ["xcodebuild", "test-without-building", "-xctestrun", str(runs[0]),
                "-parallel-testing-enabled", "NO", "-maximum-concurrent-test-simulator-destinations", "1",
                "-destination-timeout", "120"]
        enumeration_path = self.report / "enumeration.json"
        enumerate_seconds = self.command("enumerate", *base, "-destination", f"platform=iOS Simulator,id={devices[0]}",
                                         "-enumerate-tests", "-test-enumeration-style", "hierarchical",
                                         "-test-enumeration-format", "json",
                                         "-test-enumeration-output-path", str(enumeration_path), timeout=300)
        measured = baseline_durations()
        ids = enumeration_ids(read_json(enumeration_path), measured)
        shards = balance(ids, measured)
        write_new(self.report / "shard-plan.json", {"ids": ids, "shards": shards, "devices": devices})
        bundles = [self.report / f"{stage}.xcresult" for stage in stages]
        jobs = []
        for stage, device, shard, bundle in zip(stages, devices, shards, bundles):
            jobs.append((base + ["-destination", f"platform=iOS Simulator,id={device}",
                                 "-derivedDataPath", str(self.work / stage), "-resultBundlePath", str(bundle)]
                         + [f"-only-testing:{test}" for test in shard["ids"]], self.report / f"{stage}.log"))
        started = time.monotonic()
        elapsed = self.commands.run(jobs, cwd=self.root, env=self.env, timeout=1800)
        wall = round(time.monotonic() - started, 3)
        merged = Counter()
        for stage, device, shard, bundle in zip(stages, devices, shards, bundles):
            for view in ("summary", "tests"):
                self.command(f"{stage}-{view}", "xcrun", "xcresulttool", "get", "test-results",
                             view, "--path", str(bundle), timeout=120)
            merged.update(verified_tests(read_json(self.report / f"{stage}-summary.log"),
                                         read_json(self.report / f"{stage}-tests.log"), device, shard["ids"]))
        require(merged == Counter(ids), "Merged XCTest receipts did not cover the enumeration exactly once")
        write_new(self.report / "swift-result.json", {
            "xctestrun_sha256": sha256(runs[0]), "build_seconds": build, "boot_seconds": boot,
            "enumerate_seconds": enumerate_seconds,
            "test_wall_seconds": wall, "shard_seconds": elapsed, "passed": sorted(merged),
        })

    def seed_dependencies(self, source: Path) -> None:
        self.gradle.mkdir(exist_ok=False)
        for obj in DEPENDENCY_PATHS:
            if (source / obj).is_dir():
                shutil.copytree(source / obj, self.gradle / obj, ignore=shutil.ignore_patterns("*.lock", "gc.properties"))

    def reset_build(self, label: str) -> None:
        # This is exclusively the new disposable clone created by main().
        self.command(f"{label}-reset", "git", "clean", "-ffdx", timeout=120)
        shutil.rmtree(self.gradle)
        shutil.rmtree(self.konan)

    def cache_bench(self, identity: dict, dependencies: Path) -> None:
        self.seed_dependencies(dependencies)
        provision = self.command("provision", *GRADLE, ":composeApp:compileTestKotlinIosSimulatorArm64")
        native_seed = self.work / "native-seed"
        user_cache = self.konan / USER_CACHE
        if user_cache.exists():
            require(not any(user_cache.iterdir()), "Provisioning must not build external Debug caches")
            user_cache.rmdir()  # Some compiler invocations create the flavor directory eagerly.
        shutil.copytree(self.konan, native_seed, symlinks=True)
        dependency_seed = self.work / "dependency-seed"
        self.gradle.rename(dependency_seed)
        self.gradle.mkdir()
        self.reset_build("provision")
        init = self.work / "owned-device.init.gradle"
        init.write_text("""gradle.projectsEvaluated {
    allprojects {
        tasks.matching { it.name == 'iosSimulatorArm64Test' }.configureEach { simulatorTest ->
            simulatorTest.device.set(System.getenv('PARLOR_LAB_SIMULATOR'))
            simulatorTest.standalone.set(false)
        }
    }
}
""", encoding="utf-8")

        for lane, task, link in (("kmp", KMP_TASK, KMP_LINK), ("framework", FRAMEWORK_TASK, FRAMEWORK_TASK)):
            snapshot = self.work / f"{lane}-cache"
            payload = snapshot / "payload"
            payload.mkdir(parents=True)
            measurements = {}
            for state in ("cold", "warm"):
                label = f"{lane}-{state}"
                self.seed_dependencies(dependency_seed)
                shutil.copytree(native_seed, self.konan, symlinks=True)
                restore_seconds = 0
                if state == "warm":
                    started = time.monotonic()
                    validate_cache(snapshot, identity, manifest)
                    for relative in (SYSTEM_CACHE, USER_CACHE):
                        destination = self.konan / relative
                        if destination.exists():
                            shutil.rmtree(destination)
                        shutil.copytree(payload / relative.name, destination)
                    require(cache_inventory(self.konan, (SYSTEM_CACHE, USER_CACHE)) == manifest["entries"],
                            "Replayed Debug cache failed integrity check")
                    restore_seconds = round(time.monotonic() - started, 3)
                require((self.konan / USER_CACHE).exists() == (state == "warm"),
                        "Unexpected external Debug cache state before benchmark")
                args = list(GRADLE) + ["--profile", "-Pkotlin.internal.compiler.arguments.log.level=warning", task]
                boot = None
                if lane == "kmp":
                    device = self.simulator(label)
                    boot = self.boot(label, device)
                    self.env["PARLOR_LAB_SIMULATOR"] = device
                    args += ["--init-script", str(init)]
                seconds = self.command(label, *args)
                if lane == "kmp":
                    # Retire the KMP profile before measuring the next phase.
                    claim_file = self.report / f"{label}.json"
                    claim = owned_ci_simulator.read_record(claim_file)
                    owned_ci_simulator.cleanup(self.report / label, claim, self.backend)
                log = (self.report / f"{label}.log").read_text(encoding="utf-8", errors="replace")
                require(f"> Task {link}\n" in log and f"-Xauto-cache-from={self.gradle}" in log,
                        f"{link} did not execute with the expected Kotlin Debug cache options")
                shutil.copytree(self.root / "build/reports/profile", self.report / f"{label}-profile")
                if state == "cold":
                    for relative in (SYSTEM_CACHE, USER_CACHE):
                        shutil.copytree(self.konan / relative, payload / relative.name, symlinks=True)
                    manifest = seal_cache(snapshot, identity)
                    write_new(self.report / f"{lane}-cache-manifest.json", manifest)
                else:
                    after = cache_inventory(self.konan, (SYSTEM_CACHE, USER_CACHE))
                    require(after == manifest["entries"], "Warm link changed or extended the restored cache")
                measurements[state] = {"gradle_seconds": seconds, "cache_restore_seconds": restore_seconds,
                                       "simulator_boot_seconds": boot}
                self.reset_build(label)
            write_new(self.report / f"{lane}-comparison.json", {
                "provision_seconds": provision, "cache_key": manifest["key"], "measurements": measurements,
            })


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=RUN_STAGES)
    parser.add_argument("action", choices=("run", "cleanup"))
    parser.add_argument("--report", type=Path, required=True)
    args = parser.parse_args()
    root = Path.cwd()
    report = args.report.resolve()
    task = {key: os.environ[key] for key in ("GITHUB_RUN_ID", "GITHUB_RUN_ATTEMPT", "GITHUB_JOB", "GITHUB_SHA")}
    backend = owned_ci_simulator.SimctlBackend()
    stages = RUN_STAGES[args.mode]
    if args.action == "cleanup":
        if report.exists():
            cleanup(report, stages, task, backend)
        return
    require(os.environ["GITHUB_EVENT_NAME"] == "workflow_dispatch" and
            os.environ["GITHUB_REF"].startswith("refs/heads/perf/"), "Lab requires a perf branch dispatch")
    require(platform.system() == "Darwin" and platform.machine() == "arm64" and
            output(root, "xcodebuild", "-version") == f"Xcode 26.3\nBuild version {XCODE}",
            "Lab requires the pinned Xcode toolchain on Apple Silicon")
    identity = provenance(root, os.environ["RUNNER_OS"], os.environ["RUNNER_ARCH"], XCODE)
    require(output(root, "git", "rev-parse", "HEAD") == task["GITHUB_SHA"] and
            not output(root, "git", "status", "--porcelain"), "Lab requires the exact clean trigger revision")
    report.mkdir(parents=False, exist_ok=False)
    work = report.with_name(report.name + "-work")
    work.mkdir(exist_ok=False)
    write_new(report / "run.json", {
        "task": task, "mode": args.mode, "source_tree": output(root, "git", "rev-parse", "HEAD^{tree}"),
        "provenance": identity, "runner_image": os.environ.get("ImageVersion"),
        "gradle_dependency_cache_hit": os.environ.get("PARLOR_LAB_DEPENDENCY_HIT") == "true",
        "persistent_cache_write_allowed": cache_write_allowed(os.environ["GITHUB_EVENT_NAME"], os.environ["GITHUB_REF"]),
    })
    commands = Commands()
    signal.signal(signal.SIGINT, commands.cancel)
    signal.signal(signal.SIGTERM, commands.cancel)
    lab = Lab(work, report, task, commands, backend)
    dependencies = Path.home() / ".gradle"
    try:
        commands.run([(["git", "clone", "--no-local", "--depth", "1", root.as_uri(), str(lab.root)],
                       report / "checkout.log")], cwd=work, env=lab.env, timeout=180)
        require(output(lab.root, "git", "rev-parse", "HEAD") == task["GITHUB_SHA"], "Disposable clone drifted")
        if args.mode == "swift-shard-bench":
            lab.seed_dependencies(dependencies)
            lab.swift()
        else:
            lab.cache_bench(identity, dependencies)
    finally:
        cleanup(report, stages, task, backend)
    commands.check()


if __name__ == "__main__":
    main()
