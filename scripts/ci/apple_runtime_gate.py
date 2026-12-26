"""Join isolated KMP and sharded Swift iOS runtime lanes without waiving any test.

Only current-source successful runs, native retirement, retained artifact custody,
and exact disjoint/complete JUnit union coverage across all Swift XCUITest shards
can satisfy the required iOS runtime check. Apple Release linkage and static
analysis are qualified independently.

All runtime lanes execute arm64 iOS Simulator code translated by x86sim on the
pinned GitHub-hosted Ubuntu x86_64 runner. Every lane reports that executor, from
config/release-policy.json, as its architecture; nothing labels it native ARM64.
"""
from __future__ import annotations

import hashlib
import json
import os
import platform
import re
import sys
from pathlib import Path

from scripts.ci import apple_xcuitest_shards as shards
from scripts.ci import verification_hygiene as hygiene

LANES = ("ios-kmp", "ios-app-build", "ios-shard-1", "ios-shard-2", "ios-shard-3")
SWIFT_SHARD_LANES = ("ios-shard-1", "ios-shard-2", "ios-shard-3")
FIELDS = ("source_sha", "source_tree", "evidence_id", "evidence_sha256", "cleanup_sha256", "architecture")


def read_json(path: Path) -> dict:
    if path.is_symlink() or not path.is_file() or path.stat().st_size > 1024 * 1024:
        raise RuntimeError("Missing, redirected or excessive Apple receipt")
    value = json.loads(path.read_text(encoding="utf-8"))
    if not isinstance(value, dict):
        raise RuntimeError("Apple receipt must be an object")
    return value


def executor(root: Path) -> str:
    value = read_json(root / "config/release-policy.json")["toolchains"]["apple_linux"]["executor"]
    if not isinstance(value, str) or not re.fullmatch(r"x86sim-translated-linux-x86_64", value):
        raise RuntimeError("Unexpected iOS runtime executor policy")
    return value


def lane_identity(root: Path, prefix: Path, task: dict) -> dict:
    if task.get("GITHUB_JOB") not in LANES:
        raise RuntimeError("Unknown Apple runtime lane")
    if platform.system() != "Linux" or platform.machine() != "x86_64":
        raise RuntimeError("iOS runtime lanes run only on the pinned x86sim Ubuntu x86_64 executor")
    architecture = executor(root)
    source = hygiene.source_identity(root)
    claim = read_json(Path(str(prefix) + "-ownership.json"))
    cleanup_path = Path(str(prefix) + "-cleanup.json")
    cleanup = read_json(cleanup_path)
    if (claim.get("task") != task or
            any(claim.get(key) != source[key] for key in ("root", "head", "tree", "outputs")) or
            cleanup.get("task") != task or cleanup.get("result") != "PASS" or
            cleanup.get("errors") != [] or cleanup.get("retained") != [] or
            cleanup.get("preparation_outcome") != "success" or
            cleanup.get("gradle_stop", {}).get("exit_code") != 0 or
            hygiene.git(root, "status", "--porcelain").strip()):
        raise RuntimeError("Apple lane source or final cleanup is not qualified")
    cycles = hygiene.apple_cycles(task)
    if set(cleanup.get("apple_cleanup", {})) != set(cycles):
        raise RuntimeError("Apple lane cleanup omitted an assigned cycle")
    for cycle in cycles:
        receipt_path = Path(str(prefix) + "-stop-" + cycle + ".json")
        receipt = read_json(receipt_path)
        if (receipt.get("schema") != 1 or receipt.get("cycle") != cycle or
                receipt.get("task") != task or receipt.get("result") != "PASS" or
                receipt.get("source") != {key: source[key] for key in ("root", "head", "tree")} or
                receipt.get("prepare_outcome") != "success" or receipt.get("run_outcome") != "success" or
                receipt.get("errors") != [] or
                cleanup["apple_cleanup"][cycle] != {
                    "result": "PASS",
                    "sha256": hashlib.sha256(receipt_path.read_bytes()).hexdigest(),
                }):
            raise RuntimeError("Apple lane has an unsuccessful native cycle")
    upload = cleanup.get("upload", {})
    if not hygiene.uploaded_evidence_is_retained(upload):
        raise RuntimeError("Apple lane evidence was not retained")
    return dict(source_sha=source["head"], source_tree=source["tree"], evidence_id=upload["artifact_id"],
                evidence_sha256=upload["artifact_digest"],
                cleanup_sha256=hashlib.sha256(cleanup_path.read_bytes()).hexdigest(), architecture=architecture)


def find_shard_junits(shard_root: Path) -> list[Path]:
    """Locate the exact JUnit XML file downloaded from each Swift XCUITest shard artifact."""
    if shard_root.is_symlink() or not shard_root.is_dir():
        raise RuntimeError("Missing Swift XCUITest shard evidence directory")
    paths: list[Path] = []
    for index in range(1, len(SWIFT_SHARD_LANES) + 1):
        artifact_dir = shard_root / f"ios-swift-verification-shard-{index}"
        if artifact_dir.is_symlink() or not artifact_dir.is_dir():
            raise RuntimeError(f"Missing Swift XCUITest shard {index} artifact directory")
        matches = [
            p for p in sorted(artifact_dir.rglob("xcuitest.xml"))
            if not p.is_symlink() and p.is_file()
        ]
        if len(matches) != 1:
            raise RuntimeError(f"Expected exactly one xcuitest.xml for shard {index}, found {len(matches)}")
        paths.append(matches[0])
    return paths


def aggregate(
    needs: dict,
    head: str,
    tree: str,
    expected_executor: str,
    *,
    root: Path | None = None,
    shard_junits: list[Path] | None = None,
) -> dict:
    if not isinstance(needs, dict) or set(needs) != set(LANES):
        raise RuntimeError("Apple runtime requires the KMP lane, app build, and all three Swift XCUITest shards")
    for lane in LANES:
        value = needs[lane]
        if not isinstance(value, dict) or value.get("result") != "success":
            raise RuntimeError("Apple runtime lane failed, skipped or cancelled: " + lane)
        outputs = value.get("outputs")
        if not isinstance(outputs, dict) or set(outputs) != set(FIELDS):
            raise RuntimeError("Incomplete Apple lane custody: " + lane)
        if outputs["source_sha"] != head or outputs["source_tree"] != tree:
            raise RuntimeError("Apple lane source differs from triggering checkout: " + lane)
        if outputs["architecture"] != expected_executor:
            raise RuntimeError("Apple lane executor differs from the policy executor: " + lane)
        for field in ("evidence_sha256", "cleanup_sha256"):
            if not isinstance(outputs[field], str) or not re.fullmatch(r"[0-9a-f]{64}", outputs[field]):
                raise RuntimeError("Invalid Apple lane digest: " + lane)
        if not isinstance(outputs["evidence_id"], str) or not re.fullmatch(r"[1-9][0-9]*", outputs["evidence_id"]):
            raise RuntimeError("Invalid Apple lane artifact ID: " + lane)
    if len({needs[lane]["outputs"]["evidence_id"] for lane in LANES}) != len(LANES):
        raise RuntimeError("Apple lanes cannot reuse another lane's artifact")
    result = {"schema": 1, "result": "PASS", "source_sha": head, "source_tree": tree,
              "executor": expected_executor, "lanes": needs}
    if shard_junits is not None:
        if root is None:
            raise RuntimeError("Checkout root is required to verify sharded XCUITest coverage")
        result["swift_shards"] = shards.verify_union(root, len(SWIFT_SHARD_LANES), shard_junits)
    return result


def main() -> int:
    if sys.argv[1:] == ["lane"]:
        root, prefix, task = hygiene.context()
        identity = lane_identity(root, prefix, task)
        with Path(os.environ["GITHUB_OUTPUT"]).open("a", encoding="utf-8") as output:
            for key, value in identity.items():
                output.write(key + "=" + value + "\n")
        print(json.dumps(identity))
    elif sys.argv[1:] == ["aggregate"]:
        if os.environ.get("GITHUB_JOB") != "ios-runtime":
            raise RuntimeError("Aggregate runs only in the original required gate")
        root = Path(os.environ["GITHUB_WORKSPACE"]).resolve(strict=True)
        source = hygiene.source_identity(root)
        if hygiene.git(root, "status", "--porcelain").strip():
            raise RuntimeError("Aggregate source is not clean")
        raw = os.environ["PARLOR_APPLE_RUNTIME_NEEDS"]
        if len(raw) > 65536:
            raise RuntimeError("Excessive aggregate input")
        shard_dir = Path(os.environ["PARLOR_APPLE_RUNTIME_SHARD_DIR"])
        shard_junits = find_shard_junits(shard_dir)
        value = aggregate(
            json.loads(raw),
            source["head"],
            source["tree"],
            executor(root),
            root=root,
            shard_junits=shard_junits,
        )
        value.update(run_id=os.environ["GITHUB_RUN_ID"], run_attempt=os.environ["GITHUB_RUN_ATTEMPT"])
        for key in ("run_id", "run_attempt"):
            if not re.fullmatch(r"[1-9][0-9]*", value[key]):
                raise RuntimeError("Invalid aggregate run binding")
        destination = Path(os.environ["RUNNER_TEMP"]) / (
            "parlor-apple-runtime-" + value["run_id"] + "-" + value["run_attempt"] + ".json")
        hygiene.write_new(destination, value)
        print(json.dumps(value))
    else:
        raise RuntimeError("Expected lane or aggregate")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
