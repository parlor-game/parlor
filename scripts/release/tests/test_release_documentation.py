from __future__ import annotations

import re
import unittest
from pathlib import Path


class ReleaseDocumentationTest(unittest.TestCase):
    def test_protected_branches_require_every_current_full_verification_job(self) -> None:
        root = Path(__file__).resolve().parents[3]
        workflow = (root / ".github/workflows/production-verification.yml").read_text(encoding="utf-8")
        jobs = workflow.split("\njobs:\n", 1)[1]
        job_ids = re.findall(r"(?m)^  ([A-Za-z_][A-Za-z0-9_-]*):$", jobs)
        job_names = re.findall(r"(?m)^    name: (.+)$", jobs)
        self.assertTrue(job_ids, "Verification workflow must declare jobs")
        self.assertEqual(len(job_ids), len(job_names), "Every job needs an explicit check name")
        self.assertEqual(len(job_names), len(set(job_names)), "Required check names must be unique")
        full_job_ids = (
            "android-release",
            "desktop-linux-arm64",
            "desktop-windows-x64",
            "ios-runtime",
            "ios-release",
        )
        self.assertCountEqual(job_ids, (*full_job_ids, "desktop-android", "android-debug-apks", "desktop-android-debug",
                                        "ios-kmp", "ios-app-build", "ios-shard-1", "ios-shard-2", "ios-shard-3",
                                        "ios-release-simulator", "ios-release-device",
                                        "ios-ui-flows", "seed-gradle-deps"))
        names_by_id = dict(zip(job_ids, job_names))

        documentation = (root / "docs/RELEASE_AUTOMATION.md").read_text(encoding="utf-8")
        section = re.search(r"(?ms)^### Protected branches\n(.*?)(?=^#{1,3} |\Z)", documentation)
        self.assertIsNotNone(section, "Protected branch instructions must remain documented")
        assert section is not None
        instructions = section.group(1)
        self.assertIn("require all five mandatory **Production verification** check groups", instructions)
        required_names = re.findall(r"(?m)^  - `([^`]+)`", instructions)
        self.assertCountEqual(required_names, [names_by_id[job_id] for job_id in full_job_ids])
        self.assertIn("four isolated Android lanes", instructions)
        android = jobs.split("  android-release:\n", 1)[1].split("  desktop-linux-arm64:\n", 1)[0]
        self.assertIn("needs: [desktop-android, android-debug-apks, desktop-android-debug]", android)
        self.assertIn("scripts.ci.android_release_gate aggregate", android)
        self.assertIn("two isolated Release lanes", instructions)
        aggregate = jobs.split("  ios-release:\n", 1)[1]
        self.assertIn("needs: [ios-release-simulator, ios-release-device]", aggregate)
        self.assertIn("both x86sim runtime lanes", instructions)
        self.assertIn("`x86sim-translated-linux-x86_64`, never native", instructions)
        self.assertIn("ARM64", instructions)
        runtime = jobs.split("  ios-runtime:\n", 1)[1].split("  ios-release-simulator:\n", 1)[0]
        self.assertIn("needs: [ios-kmp, ios-app-build, ios-shard-1, ios-shard-2, ios-shard-3]", runtime)
        self.assertIn("scripts.ci.apple_runtime_gate aggregate", runtime)
        self.assertIn("removed with the macOS runners on 2026-12-11", instructions)
        self.assertNotIn("desktop-macos-x64", job_ids)

        gates = (root / "docs/RELEASE_GATES.md").read_text(encoding="utf-8")
        gate_policy = re.search(r"(?ms)^## CI policy\n(.*?)(?=^## |\Z)", gates)
        self.assertIsNotNone(gate_policy, "Release gates must document the complete CI graph")
        assert gate_policy is not None
        policy = " ".join(gate_policy.group(1).split())
        self.assertIn(f"configures {len(job_ids)} job definitions", policy)
        self.assertNotIn("ios-protection-probe", policy)
        self.assertNotIn("darwin-host-capability", policy)
        removed = re.search(r"(?ms)^## Coverage removed with the macOS runners \(2026-12-11\)\n(.*?)(?=^## |\Z)", gates)
        self.assertIsNotNone(removed, "Release gates must document the coverage lost with the macOS runners")
        assert removed is not None
        for job in ("desktop-macos-x64", "ios-protection-probe", "darwin-host-capability", "apple-debug-and-swift-lab",
                    "ios-input-investigation", "ios-release-tuning-lab", "native-link-lab"):
            self.assertIn(f"`{job}`", removed.group(1))


if __name__ == "__main__":
    unittest.main()
