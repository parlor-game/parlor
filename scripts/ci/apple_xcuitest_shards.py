"""Deterministic, fail-closed sharding and JUnit union verification for iosAppUITests.

Discovers every XCTest method directly from `iosApp/iosAppUITests/*.swift` in the clean checkout
so adding a test never silently drops coverage. Balances shards with Longest Processing Time (LPT)
bin-packing using `scripts/ci/apple_swift_test_durations.json` (defaulting unknown tests to 60s).
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

TARGET = "iosAppUITests"
DEFAULT_DURATION_MS = 60_000
CLASS_RE = re.compile(r"^\s*(?:final\s+)?class\s+([A-Za-z_][A-Za-z0-9_]*)\s*:")
FUNC_RE = re.compile(r"^\s*func\s+(test[A-Za-z0-9_]+)\s*\(")


def discover_tests(root: Path) -> list[str]:
    """Discover every test method in iosApp/iosAppUITests/*.swift deterministically."""
    ui_tests_dir = root / "iosApp" / "iosAppUITests"
    if not ui_tests_dir.is_dir():
        raise RuntimeError(f"Missing iosAppUITests directory: {ui_tests_dir}")
    tests: list[str] = []
    seen: set[str] = set()
    for swift_file in sorted(ui_tests_dir.glob("*.swift")):
        current_class: str | None = None
        for line in swift_file.read_text(encoding="utf-8").splitlines():
            class_match = CLASS_RE.match(line)
            if class_match:
                current_class = class_match.group(1)
                continue
            func_match = FUNC_RE.match(line)
            if func_match and current_class:
                test_id = f"{TARGET}/{current_class}/{func_match.group(1)}"
                if test_id in seen:
                    raise RuntimeError(f"Duplicate XCUITest identifier discovered: {test_id}")
                seen.add(test_id)
                tests.append(test_id)
    if not tests:
        raise RuntimeError("No XCUITest methods discovered under iosApp/iosAppUITests")
    return sorted(tests)


def load_durations(root: Path) -> dict[str, int]:
    path = root / "scripts" / "ci" / "apple_swift_test_durations.json"
    if not path.is_file():
        return {}
    data = json.loads(path.read_text(encoding="utf-8"))
    raw = data.get("milliseconds", {})
    return {str(k): int(v) for k, v in raw.items() if isinstance(v, (int, float)) and v >= 0}


def parse_shard_spec(spec: str) -> tuple[int, int]:
    match = re.fullmatch(r"([1-9][0-9]*)/([1-9][0-9]*)", spec)
    if not match:
        raise RuntimeError(f"Invalid shard spec {spec!r}; expected K/N (e.g. 1/2)")
    index, total = int(match.group(1)), int(match.group(2))
    if index > total or total > 16:
        raise RuntimeError(f"Shard spec out of bounds: {spec!r}")
    return index, total


def partition_tests(tests: list[str], durations: dict[str, int], total_shards: int) -> list[list[str]]:
    """Deterministic LPT greedy bin-packing with lexical tie-breaking."""
    if total_shards < 1 or total_shards > len(tests):
        raise RuntimeError(f"Cannot split {len(tests)} tests across {total_shards} shards")
    ordered = sorted(tests, key=lambda t: (-durations.get(t, DEFAULT_DURATION_MS), t))
    buckets: list[list[str]] = [[] for _ in range(total_shards)]
    loads = [0] * total_shards
    for test_id in ordered:
        slot = min(range(total_shards), key=lambda idx: (loads[idx], len(buckets[idx]), idx))
        buckets[slot].append(test_id)
        loads[slot] += durations.get(test_id, DEFAULT_DURATION_MS)
    for bucket in buckets:
        bucket.sort()
        if not bucket:
            raise RuntimeError("Shard plan produced an empty shard")
    return buckets


def parse_junit_cases(junit_path: Path) -> list[str]:
    """Parse a JUnit XML report and fail closed on any failure, error, skip, or malformed entry."""
    if junit_path.is_symlink() or not junit_path.is_file() or junit_path.stat().st_size > 16 * 1024 * 1024:
        raise RuntimeError(f"Missing, redirected, or oversized JUnit XML: {junit_path}")
    try:
        root = ET.parse(junit_path).getroot()
    except (OSError, ET.ParseError) as error:
        raise RuntimeError(f"Malformed JUnit XML {junit_path}: {error}") from error
    if root.tag not in ("testsuite", "testsuites"):
        raise RuntimeError(f"Unexpected JUnit XML root tag {root.tag!r} in {junit_path}")
    cases: list[str] = []
    seen: set[str] = set()
    for testcase in root.findall(".//testcase"):
        classname = (testcase.get("classname") or "").strip()
        name = (testcase.get("name") or "").strip()
        if name.endswith("()"):
            name = name[:-2]
        if testcase.find("failure") is not None or testcase.find("error") is not None:
            raise RuntimeError(f"JUnit XML {junit_path} contains failed/errored test: {classname}/{name}")
        if testcase.find("skipped") is not None:
            raise RuntimeError(f"JUnit XML {junit_path} contains skipped test: {classname}/{name}")
        if not classname or not name:
            raise RuntimeError(f"JUnit XML {junit_path} contains unnamed testcase")
        if "." in classname:
            target, cls = classname.split(".", 1)
        else:
            target, cls = TARGET, classname
        if target != TARGET:
            raise RuntimeError(f"Unexpected JUnit test target {target!r} in {junit_path}")
        case_id = f"{target}/{cls}/{name}"
        if case_id in seen:
            raise RuntimeError(f"Duplicate executed test in JUnit XML {junit_path}: {case_id}")
        seen.add(case_id)
        cases.append(case_id)
    if not cases:
        raise RuntimeError(f"JUnit XML {junit_path} recorded zero executed tests")
    return sorted(cases)


def verify_shard(root: Path, shard_spec: str, junit_path: Path) -> dict:
    index, total = parse_shard_spec(shard_spec)
    all_tests = discover_tests(root)
    buckets = partition_tests(all_tests, load_durations(root), total)
    expected = buckets[index - 1]
    actual = parse_junit_cases(junit_path)
    if actual != expected:
        missing = sorted(set(expected) - set(actual))
        extra = sorted(set(actual) - set(expected))
        raise RuntimeError(
            f"Shard {shard_spec} JUnit mismatch: missing={missing[:5]} ({len(missing)}), "
            f"unexpected={extra[:5]} ({len(extra)})"
        )
    return {
        "schema": 1,
        "shard": shard_spec,
        "executed_count": len(actual),
        "total_suite_count": len(all_tests),
        "junit_sha256": hashlib.sha256(junit_path.read_bytes()).hexdigest(),
        "tests": actual,
    }


def verify_union(root: Path, total_shards: int, junit_paths: list[Path]) -> dict:
    if len(junit_paths) != total_shards:
        raise RuntimeError(f"Expected {total_shards} shard JUnit XML reports, received {len(junit_paths)}")
    all_tests = discover_tests(root)
    buckets = partition_tests(all_tests, load_durations(root), total_shards)
    union: set[str] = set()
    shard_receipts: list[dict] = []
    for idx, junit_path in enumerate(junit_paths, 1):
        actual = parse_junit_cases(junit_path)
        expected = buckets[idx - 1]
        if actual != expected:
            missing = sorted(set(expected) - set(actual))
            extra = sorted(set(actual) - set(expected))
            raise RuntimeError(
                f"Shard {idx}/{total_shards} JUnit coverage mismatch: missing={missing[:5]} ({len(missing)}), "
                f"unexpected={extra[:5]} ({len(extra)})"
            )
        overlap = union.intersection(actual)
        if overlap:
            raise RuntimeError(f"Shards are not disjoint: overlap={sorted(overlap)[:5]}")
        union.update(actual)
        shard_receipts.append({
            "shard": f"{idx}/{total_shards}",
            "executed_count": len(actual),
            "junit_sha256": hashlib.sha256(junit_path.read_bytes()).hexdigest(),
        })
    if sorted(union) != all_tests:
        missing = sorted(set(all_tests) - union)
        extra = sorted(union - set(all_tests))
        raise RuntimeError(
            f"Sharded JUnit union differs from source suite: missing={missing[:5]} ({len(missing)}), "
            f"unexpected={extra[:5]} ({len(extra)})"
        )
    return {
        "schema": 1,
        "shards": total_shards,
        "total_executed": len(union),
        "disjoint": True,
        "complete": True,
        "per_shard": shard_receipts,
    }


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="command", required=True)

    plan_p = sub.add_parser("plan")
    plan_p.add_argument("--root", type=Path, default=Path("."))
    plan_p.add_argument("--shard", required=True)

    vs_p = sub.add_parser("verify-shard")
    vs_p.add_argument("--root", type=Path, default=Path("."))
    vs_p.add_argument("--shard", required=True)
    vs_p.add_argument("--junit", type=Path, required=True)
    vs_p.add_argument("--out", type=Path)

    vu_p = sub.add_parser("verify-union")
    vu_p.add_argument("--root", type=Path, default=Path("."))
    vu_p.add_argument("--shards", type=int, required=True)
    vu_p.add_argument("--junit", type=Path, action="append", required=True)

    args = parser.parse_args(argv)
    if args.command == "plan":
        index, total = parse_shard_spec(args.shard)
        tests = discover_tests(args.root)
        buckets = partition_tests(tests, load_durations(args.root), total)
        for test_id in buckets[index - 1]:
            print(test_id)
    elif args.command == "verify-shard":
        receipt = verify_shard(args.root, args.shard, args.junit)
        payload = json.dumps(receipt, indent=2) + "\n"
        if args.out is not None:
            args.out.parent.mkdir(parents=True, exist_ok=True)
            args.out.write_text(payload, encoding="utf-8")
        print(f"Verified shard {args.shard}: {receipt['executed_count']}/{receipt['total_suite_count']} tests passed.")
    elif args.command == "verify-union":
        receipt = verify_union(args.root, args.shards, args.junit)
        print(json.dumps(receipt))
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except RuntimeError as error:
        print(f"xcuitest-shards: FAIL: {error}", file=sys.stderr)
        raise SystemExit(2)
