"""Release fan-out must be free, complete, source-bound and fail closed."""
from __future__ import annotations

from copy import deepcopy
import hashlib
import json
import re
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

from scripts.ci import apple_release_gate as gate
from scripts.release import workflow_contract as contract


class AppleReleaseGateTest(unittest.TestCase):
    def setUp(self):
        self.head, self.tree = "a" * 40, "b" * 40
        self.needs = {lane: dict(result="success", outputs=dict(
            source_sha=self.head, source_tree=self.tree, evidence_id=str(123 + index),
            evidence_sha256="c" * 64, cleanup_sha256="d" * 64)) for index, lane in enumerate(gate.LANES)}

    def test_all_three_successful_current_lanes_qualify(self):
        value = gate.aggregate(self.needs, self.head, self.tree)
        self.assertEqual((value["result"], value["lanes"], value["source_sha"]), ("PASS", self.needs, self.head))

    def test_failed_cancelled_skipped_or_missing_lane_never_qualifies(self):
        for lane in gate.LANES:
            for result in ("failure", "cancelled", "skipped", "", None):
                needs = deepcopy(self.needs)
                needs[lane]["result"] = result
                with self.subTest(lane=lane, result=result), self.assertRaises(RuntimeError):
                    gate.aggregate(needs, self.head, self.tree)
            needs = deepcopy(self.needs)
            del needs[lane]
            with self.subTest(lane=lane), self.assertRaises(RuntimeError):
                gate.aggregate(needs, self.head, self.tree)

    def test_stale_source_missing_or_malformed_custody_never_qualifies(self):
        for lane in gate.LANES:
            for field in gate.FIELDS:
                for replacement in (None, "", "x\nsource_sha=forged", "0", "e" * 64):
                    needs = deepcopy(self.needs)
                    needs[lane]["outputs"][field] = replacement
                    if field.endswith("sha256") and replacement == "e" * 64:
                        continue  # A different syntactically valid digest is allowed.
                    with self.subTest(lane=lane, field=field, replacement=replacement), self.assertRaises(RuntimeError):
                        gate.aggregate(needs, self.head, self.tree)
                needs = deepcopy(self.needs)
                del needs[lane]["outputs"][field]
                with self.assertRaises(RuntimeError):
                    gate.aggregate(needs, self.head, self.tree)

    def test_unknown_lanes_outputs_and_duplicate_artifacts_are_rejected(self):
        for mutation in (lambda n: n.update(unreviewed=n[gate.LANES[0]]),
                         lambda n: n[gate.LANES[0]]["outputs"].update(unreviewed="yes"),
                         lambda n: n[gate.LANES[1]]["outputs"].update(evidence_id="123")):
            needs = deepcopy(self.needs)
            mutation(needs)
            with self.assertRaises(RuntimeError):
                gate.aggregate(needs, self.head, self.tree)

    def test_lane_identity_requires_current_source_and_successful_native_cycles(self):
        with TemporaryDirectory() as temporary:
            root = Path(temporary).resolve()
            prefix = root / "claim"
            source = dict(root=str(root), head=self.head, tree=self.tree, outputs=[])
            task = dict(GITHUB_JOB="ios-release-device", GITHUB_RUN_ID="123", GITHUB_RUN_ATTEMPT="1")
            claim = {**source, "task": task}
            cleanup = dict(task=task, result="PASS", errors=[], retained=[], preparation_outcome="success",
                           gradle_stop=dict(exit_code=0), upload=dict(outcome="success", artifact_id="456", artifact_digest="c" * 64),
                           apple_cleanup={})
            receipts = {}
            for cycle in ("apple-aggregate", "apple-static-analysis"):
                receipt = dict(schema=1, cycle=cycle, task=task, result="PASS",
                               source={k: source[k] for k in ("root", "head", "tree")},
                               prepare_outcome="success", run_outcome="success", errors=[])
                path = Path(str(prefix) + "-stop-" + cycle + ".json")
                path.write_text(json.dumps(receipt))
                receipts[cycle] = (receipt, path)
                cleanup["apple_cleanup"][cycle] = dict(result="PASS", sha256=hashlib.sha256(path.read_bytes()).hexdigest())
            claim_path = Path(str(prefix) + "-ownership.json")
            cleanup_path = Path(str(prefix) + "-cleanup.json")
            claim_path.write_text(json.dumps(claim))
            cleanup_path.write_text(json.dumps(cleanup))
            with patch.object(gate.hygiene, "source_identity", return_value=source), patch.object(gate.hygiene, "git", return_value=""):
                self.assertEqual(gate.lane_identity(root, prefix, task)["source_sha"], self.head)
                for cycle, (receipt, path) in receipts.items():
                    for result in ("failure", "cancelled", "skipped"):
                        path.write_text(json.dumps({**receipt, "run_outcome": result}))
                        changed_cleanup = deepcopy(cleanup)
                        changed_cleanup["apple_cleanup"][cycle]["sha256"] = hashlib.sha256(path.read_bytes()).hexdigest()
                        cleanup_path.write_text(json.dumps(changed_cleanup))
                        with self.subTest(cycle=cycle, result=result), self.assertRaises(RuntimeError):
                            gate.lane_identity(root, prefix, task)
                    path.write_text(json.dumps(receipt))
                analysis_cycle = "apple-static-analysis"
                analysis_receipt, analysis_path = receipts[analysis_cycle]
                for change in ({"cycle": "apple-aggregate"}, {"schema": 2},
                               {"task": {**task, "GITHUB_JOB": "ios-release-simulator"}}):
                    analysis_path.write_text(json.dumps({**analysis_receipt, **change}))
                    changed_cleanup = deepcopy(cleanup)
                    changed_cleanup["apple_cleanup"][analysis_cycle]["sha256"] = hashlib.sha256(analysis_path.read_bytes()).hexdigest()
                    cleanup_path.write_text(json.dumps(changed_cleanup))
                    with self.subTest(change=change), self.assertRaisesRegex(RuntimeError, "unsuccessful native cycle"):
                        gate.lane_identity(root, prefix, task)
                analysis_path.unlink()
                cleanup_path.write_text(json.dumps(cleanup))
                with self.assertRaisesRegex(RuntimeError, "Missing, redirected or excessive"):
                    gate.lane_identity(root, prefix, task)
                analysis_path.write_text(json.dumps(analysis_receipt))
                changed_cleanup = deepcopy(cleanup)
                del changed_cleanup["apple_cleanup"][analysis_cycle]
                cleanup_path.write_text(json.dumps(changed_cleanup))
                with self.assertRaisesRegex(RuntimeError, "omitted an assigned cycle"):
                    gate.lane_identity(root, prefix, task)
                cleanup_path.write_text(json.dumps(cleanup))
                claim_path.write_text(json.dumps({**claim, "head": "f" * 40}))
                with self.assertRaises(RuntimeError):
                    gate.lane_identity(root, prefix, task)
                claim_path.write_text(json.dumps(claim))
                for field, value in (("result", "FAIL"), ("retained", ["build"]), ("apple_cleanup", {})):
                    cleanup_path.write_text(json.dumps({**cleanup, field: value}))
                    with self.subTest(field=field), self.assertRaises(RuntimeError):
                        gate.lane_identity(root, prefix, task)

    def test_bounded_receipt_reader_rejects_links_large_files_and_non_objects(self):
        with TemporaryDirectory() as temporary:
            root = Path(temporary)
            target = root / "value.json"
            for text in ("[]", " " * (1024 * 1024 + 1)):
                target.write_text(text)
                with self.assertRaises(RuntimeError):
                    gate.read_json(target)
            target.write_text("{}")
            link = root / "link.json"
            link.symlink_to(target)
            with self.assertRaises(RuntimeError):
                gate.read_json(link)


class FreeHostedCIContractTest(unittest.TestCase):
    def setUp(self):
        self.workflow = (contract.ROOT / ".github/workflows/production-verification.yml").read_text()

    def test_current_workflow_is_complete_and_free_only(self):
        contract.verify_validation(self.workflow)
        for job_id in (*contract.LINUX_APPLE_LANES, "ios-ui-flows"):
            self.assertIn("\n    runs-on: " + contract.APPLE_LINUX_RUNNER + "\n", contract.validation_job(self.workflow, job_id))
        self.assertNotIn("runs-on: macos", self.workflow)
        self.assertNotIn("OVERRIDE_KOTLIN_BUILD_IDE_SUPPORTED=YES", self.workflow)
        self.assertNotIn("smallBinary", self.workflow)

    def test_required_gate_cannot_drop_architectures_or_accept_optional_results(self):
        for old, new in (("needs: [ios-release-simulator, ios-release-device, ios-release-x64]", "needs: [ios-release-simulator]"),
                         ("run: python3 -B -m scripts.ci.apple_release_gate aggregate", "run: true"),
                         ("PARLOR_APPLE_RELEASE_NEEDS: ${{ toJSON(needs) }}", "PARLOR_APPLE_RELEASE_NEEDS: '{}'")):
            changed = self.workflow.replace(old, new)
            self.assertNotEqual(changed, self.workflow)
            with self.assertRaises(RuntimeError):
                contract.verify_validation(changed)

    def test_release_binary_checks_require_valid_lipo_order_correct_target_and_custody(self):
        for job_id, target, architecture in (("ios-release-device", "iosArm64", "arm64"),
                                             ("ios-release-x64", "iosX64", "x86_64")):
            job = contract.validation_job(self.workflow, job_id)
            run = contract.validation_step(job, "Link optimized " + target[0].upper() + target[1:] + " Release framework")
            lipo = '/usr/lib/llvm-20/bin/llvm-lipo "$binary" -verify_arch ' + architecture
            self.assertIn(lipo, run)
            for old, new in (
                (lipo, '/usr/lib/llvm-20/bin/llvm-lipo -verify_arch ' + architecture + ' "$binary"'),
                (lipo, '/usr/lib/llvm-20/bin/llvm-lipo "$binary" -verify_arch ' + ("x86_64" if architecture == "arm64" else "arm64")),
                (lipo, lipo + " || true"),
                (lipo, "true"),
                ('test -s "$binary"', 'test -e "$binary"'),
                ('build/bin/' + target, 'build/bin/' + ("iosX64" if target == "iosArm64" else "iosArm64")),
                ('file "$binary" | tee build/ci-evidence/release-framework-binary.txt', "true"),
                ('sha256sum "$binary" | tee build/ci-evidence/release-framework-binary.sha256', "true"),
                ('GRADLE_APPLE_PROFILE="link" ', ""),
                ("./gradlew --stop", "true"),
            ):
                changed = self.workflow.replace(run, run.replace(old, new, 1), 1)
                self.assertNotEqual(changed, self.workflow)
                with self.subTest(job=job_id, mutation=new), self.assertRaisesRegex(RuntimeError, "complete reviewed Linux commands"):
                    contract.verify_validation(changed)

    def test_release_wrapper_runs_the_reviewed_split_build(self):
        changed = self.workflow.replace("bash scripts/apple-linux/build-ios-release-simulator.sh build/ci-evidence", "true", 1)
        self.assertNotEqual(changed, self.workflow)
        with self.assertRaisesRegex(RuntimeError, "complete reviewed Linux commands"):
            contract.verify_validation(changed)
        script = (contract.ROOT / "scripts/apple-linux/build-ios-release-simulator.sh").read_text()
        compile_at = script.index("detektIosSimulatorArm64Main")
        self.assertLess(compile_at, script.index("./gradlew --stop"))
        self.assertLess(script.index("./gradlew --stop"), script.index("--configuration release"))

    def test_release_runners_cannot_use_paid_or_arbitrary_labels(self):
        for job_id in contract.LINUX_APPLE_LANES:
            job = contract.validation_job(self.workflow, job_id)
            for label in ("macos-15", "macos-15-xlarge", "self-hosted", "ubuntu-24.04-arm", "${{ inputs.apple_release_runner }}"):
                changed = self.workflow.replace(job, job.replace("runs-on: " + contract.APPLE_LINUX_RUNNER, "runs-on: " + label, 1), 1)
                self.assertNotEqual(changed, self.workflow)
                with self.subTest(job=job_id, label=label), self.assertRaises(RuntimeError):
                    contract.verify_validation(changed)

    def test_cache_fallback_requires_the_same_platform_toolchain_and_dependency_pins(self):
        prefix, = set(re.findall(r"(?m)^            (parlor-deps-v2-.*)$", self.workflow))
        for token in ("runner.arch", "kotlin2.4.10", "gradle/verification-metadata.xml", "gradle/libs.versions.toml"):
            self.assertIn(token, prefix)
            changed = self.workflow.replace("            " + prefix, "            " + prefix.replace(token, ""), 1)
            with self.subTest(token=token), self.assertRaisesRegex(RuntimeError, "dependency-only cache"):
                contract.verify_validation(changed)

    def test_caches_cannot_write_on_prs_or_restore_reports_builds_or_secrets(self):
        for old, new in (("if: success() && github.event_name == 'push' && github.ref == 'refs/heads/main'", "if: always()"),
                         ("~/.gradle/caches/modules-2", "~/.gradle/caches"), ("~/.gradle/wrapper/dists", "~/.konan"),
                         ("~/.gradle/wrapper/dists", "composeApp/build"), ("actions/cache/restore", "gradle/actions/setup-gradle")):
            changed = self.workflow.replace(old, new, 1)
            with self.subTest(old=old, new=new), self.assertRaises(RuntimeError):
                contract.verify_validation(changed)


if __name__ == "__main__":
    unittest.main()
