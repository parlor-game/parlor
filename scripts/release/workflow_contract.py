#!/usr/bin/env python3
"""Static security contract for Parlor's GitHub Actions release workflows."""

from __future__ import annotations

import hashlib
import json
import re
import sys
from pathlib import Path


ROOT = Path(__file__).resolve().parents[2]
WORKFLOWS = ROOT / ".github" / "workflows"
EXPECTED = {
    "production-verification.yml",
    "github-distribution.yml",
    "github-test-release.yml",
    "testing-candidate.yml",
    "testing-external-promotion.yml",
    "production-promotion.yml",
    "installed-app-suite.yml",
    "android-runtime-benchmark.yml",
    "apple-linux-inputs.yml",
    "ui-screens-preview.yml",
    "install-physical-ios.yml",
}
# Exact reviewed hosted labs. Changed privileges, runners, triggers or uploads fail closed.
ANDROID_RUNTIME_BENCHMARK_SHA256 = "69bd782207f2d7a0704fb46f592b12b1deb30270558200c838bd8b5d3d1aca96"
INSTALLED_APP_SUITE_SHA256 = "d62d087c3c28bacdd5d8b0e88085cd36c79b04b93c96609b00c56c82c6a47703"
STORE_WORKFLOWS = {"testing-candidate.yml", "testing-external-promotion.yml", "production-promotion.yml"}
PROMOTION_WORKFLOWS = {"testing-external-promotion.yml", "production-promotion.yml"}
# Apple on Linux (ubuntu-24.04, xtool + kotlin-linux-apple + x86sim). The operational input-staging
# workflow is checked structurally: runner, trigger, privilege, secret, dependency and upload drift fail
# closed. The verification lanes themselves are checked exactly by verify_linux_apple_jobs.
APPLE_LINUX_WORKFLOWS = {"apple-linux-inputs.yml"}
APPLE_LINUX_SETUP_ACTION = ROOT / ".github" / "actions" / "linux-apple-setup" / "action.yml"
APPLE_LINUX_RUNNER = "ubuntu-24.04"
APPLE_LINUX_SECRET = "APPLE_LINUX_AGE_IDENTITY"
APPLE_LINUX_EXTRA_ACTIONS = {
    "actions/download-artifact@9000827ccba6bdab643e8b6fd33ac0654aef8333",
    "actions/setup-python@6d4fd22b20465ccc0f7354476588e8df7c9ca0e0",
}
APPLE_LINUX_LOCAL_ACTIONS = {"./.github/actions/linux-apple-setup", "./ui-client"}
# Sources checked out at exact commits: only the unified ios-linux/darwinkit and ui-test-actions.
APPLE_LINUX_CHECKOUT_REPOSITORIES = ("ios-linux/darwinkit", "ui-test-actions/ui-test-actions")
# The split repositories darwinkit replaced; nothing may pin, check out, download or link them again.
ARCHIVED_IOS_LINUX = re.compile(r"ios-linux/(?:ios-on-linux|x86sim|xtool|ios-linux-qualification)\b")
FULL_SHA = re.compile(r"^[0-9a-f]{40}$")
ALLOWED_ACTIONS = {
    "actions/checkout",
    "actions/setup-java",
    "actions/upload-artifact",
    "actions/attest-build-provenance",
    "actions/cache/restore",
    "actions/cache/save",
}
DISABLED_STORE_JOB_CONDITION = "if: ${{ always() && false }}"
FULL_VERIFICATION_SCOPE = "github.event_name != 'workflow_dispatch' || inputs.verification_scope == 'full'"
FULL_VERIFICATION_FINALIZER = "always() && (" + FULL_VERIFICATION_SCOPE + ")"
WINDOWS_VERIFICATION_SCOPE = FULL_VERIFICATION_SCOPE + " || inputs.verification_scope == 'windows-only'"
LINUX_VERIFICATION_SCOPE = (FULL_VERIFICATION_SCOPE + " || inputs.verification_scope == 'linux-process-probe'"
                            " || inputs.verification_scope == 'android-cleanup-only'")
ANDROID_COMMON_LANE = "matrix.lane == 'common-and-package'"
ANDROID_MANAGED_LANE = "matrix.lane == 'managed-release' || inputs.verification_scope == 'android-cleanup-only'"
ANDROID_RESTART_LANE = "matrix.lane == 'process-restart'"
ANDROID_MANAGED_FINALIZER = "always() && (" + ANDROID_MANAGED_LANE + ")"
ANDROID_EVIDENCE_NAME = ("${{ matrix.lane == 'diagnostic' && 'desktop-android-verification' || "
                         "format('desktop-android-verification-{0}-{1}', matrix.lane, github.run_attempt) }}")
LINUX_PROBE_SCOPE = "github.event_name == 'workflow_dispatch' && inputs.verification_scope == 'linux-process-probe'"
ANDROID_CLEANUP_SCOPE = "github.event_name == 'workflow_dispatch' && inputs.verification_scope == 'android-cleanup-only'"
ANDROID_RUNTIME_SCOPE = FULL_VERIFICATION_SCOPE + " || inputs.verification_scope == 'android-cleanup-only'"
ANDROID_RUNTIME_FINALIZER = "always() && (" + ANDROID_RUNTIME_SCOPE + ")"
LINUX_PREREQUISITE_SCOPE = ("github.event_name == 'workflow_dispatch' && "
                            "(inputs.verification_scope == 'linux-process-probe' || inputs.verification_scope == 'android-cleanup-only')")
VERIFICATION_JOBS = {
    "desktop-android": "Android verification (${{ matrix.lane }})",
    "android-debug-apks": "Build Android Debug and instrumentation APKs",
    "desktop-android-debug": "Android debug verification (${{ matrix.lane }})",
    "android-release": "Common, desktop, and Android release",
    "desktop-linux-arm64": "Desktop strict verification (Linux arm64)",
    "desktop-windows-x64": "Desktop, Kotlin Native, and Android resources strict verification (Windows x64)",
    "ios-kmp": "KMP iOS simulator runtime (x86sim)",
    "ios-app-build": "Build iOS Debug simulator app",
    "ios-shard-1": "iOS Swift host acceptance (x86sim, shard 1/3)",
    "ios-shard-2": "iOS Swift host acceptance (x86sim, shard 2/3)",
    "ios-shard-3": "iOS Swift host acceptance (x86sim, shard 3/3)",
    "ios-runtime": "iOS simulator runtime and Swift host",
    "ios-ui-flows": "iOS UI flows in x86sim (ui-test-actions)",
    "ios-release-simulator": "iOS Release simulator and Swift wrapper",
    "ios-release-device": "iOS Release device arm64",
    "ios-release": "iOS release frameworks and Swift wrapper",
    "seed-gradle-deps": "Seed GHCR Gradle dependency cache",
}


def fail(message: str) -> None:
    raise RuntimeError(message)


def load_files() -> dict[str, str]:
    actual = {path.name for path in WORKFLOWS.glob("*.yml")} | {path.name for path in WORKFLOWS.glob("*.yaml")}
    missing = EXPECTED - actual
    if missing:
        fail(f"Missing required release workflows: {', '.join(sorted(missing))}")
    unexpected = actual - EXPECTED
    if unexpected:
        fail(f"Unreviewed workflow files are forbidden: {', '.join(sorted(unexpected))}")
    return {name: (WORKFLOWS / name).read_text(encoding="utf-8") for name in EXPECTED}


def verify_action_pins(name: str, text: str) -> None:
    for line_number, line in enumerate(text.splitlines(), 1):
        match = re.search(r"\buses:\s*([^\s#]+)", line)
        if not match:
            continue
        reference = match.group(1).strip("'\"")
        if reference.startswith("./"):
            continue
        if "@" not in reference:
            fail(f"{name}:{line_number}: Action has no immutable reference")
        action, revision = reference.rsplit("@", 1)
        if not action or not FULL_SHA.fullmatch(revision):
            fail(f"{name}:{line_number}: third-party Action is not pinned to a full commit SHA")
        android_receipt_download = (name == "production-verification.yml" and
                                    reference == "actions/download-artifact@9000827ccba6bdab643e8b6fd33ac0654aef8333")
        installed_lab_action = (name == "installed-app-suite.yml" and reference in {
            "actions/download-artifact@9000827ccba6bdab643e8b6fd33ac0654aef8333",
            "actions/setup-python@6d4fd22b20465ccc0f7354476588e8df7c9ca0e0",
        })
        apple_linux_action = (name in APPLE_LINUX_WORKFLOWS | {"production-verification.yml"} and
                              reference in APPLE_LINUX_EXTRA_ACTIONS)
        physical_ios_action = (name == "install-physical-ios.yml" and reference in {
            "actions/setup-python@6d4fd22b20465ccc0f7354476588e8df7c9ca0e0",
            "tailscale/github-action@064b10558093f38325e838ddea35486bdc6b1d5c",
        })
        if (action not in ALLOWED_ACTIONS and not android_receipt_download and not installed_lab_action
                and not apple_linux_action and not physical_ios_action):
            fail(f"{name}:{line_number}: Action {action!r} is outside the reviewed allowlist")


def verify_common(name: str, text: str) -> None:
    verify_action_pins(name, text)
    forbidden = ("pull_request_target:", "continue-on-error: true", "persist-credentials: true")
    for token in forbidden:
        if token in text:
            fail(f"{name}: forbidden workflow construct: {token}")
    if re.search(r"echo[^\n]*\$\{\{\s*secrets\.", text, re.IGNORECASE):
        fail(f"{name}: possible direct secret echo")
    if "timeout-minutes:" not in text:
        fail(f"{name}: every workflow must bound job duration")
    if "permissions:" not in text or "contents: read" not in text:
        fail(f"{name}: missing least-privilege baseline permissions")


def verify_installed_app_suite(text: str) -> None:
    verify_common("installed-app-suite.yml", text)
    if hashlib.sha256(text.encode("utf-8")).hexdigest() != INSTALLED_APP_SUITE_SHA256:
        fail("Installed app suite must retain its reviewed manual, read-only hosted workflow")


def verify_ui_screens_preview(text: str) -> None:
    verify_common("ui-screens-preview.yml", text)
    permission_values = re.findall(
        r"^\s+(?:contents|packages|actions|id-token|attestations|checks|deployments|"
        r"issues|pull-requests|statuses|security-events|pages):\s*(\S+)",
        text,
        re.MULTILINE,
    )
    if not permission_values or any(value != "read" for value in permission_values):
        fail("ui-screens-preview.yml may only hold read permissions")
    if "secrets." in text:
        fail("ui-screens-preview.yml must not consume repository secrets")
    if "persist-credentials: false" not in text:
        fail("ui-screens-preview.yml must disable persisted checkout credentials")
    if "--dependency-verification=strict" not in text:
        fail("ui-screens-preview.yml must keep strict Gradle dependency verification")


def _yaml_blocks(text: str, indent: int) -> list[str]:
    """Split text into the list items that start at exactly `indent` spaces (e.g. steps)."""
    marker = re.compile(rf"^ {{{indent}}}- ", re.MULTILINE)
    starts = [match.start() for match in marker.finditer(text)]
    return [text[start:end] for start, end in zip(starts, starts[1:] + [len(text)])]


def verify_apple_linux_checkouts(name: str, text: str, indent: int) -> None:
    for step in _yaml_blocks(text, indent):
        if "actions/checkout@" not in step:
            continue
        if not re.search(r"^\s+persist-credentials: false$", step, re.MULTILINE):
            fail(f"{name}: every checkout must disable persisted credentials")
        repository = re.search(r"^\s+repository:\s*(\S+)\s*$", step, re.MULTILINE)
        if repository is None:
            continue
        if repository.group(1) not in APPLE_LINUX_CHECKOUT_REPOSITORIES:
            fail(f"{name}: checkout of {repository.group(1)!r} is outside ios-linux/darwinkit and ui-test-actions")
        ref = re.search(r"^\s+ref:\s*([0-9a-f]{40})(?:\s+#.*)?$", step, re.MULTILINE)
        if ref is None:
            fail(f"{name}: checkout of {repository.group(1)} is not pinned to a full commit SHA")


def verify_no_archived_ios_linux(texts: dict[str, str]) -> None:
    """darwinkit is the only ios-linux toolchain source; the archived split repositories stay out."""
    for name, text in texts.items():
        if ARCHIVED_IOS_LINUX.search(text):
            fail(f"{name}: references an archived ios-linux repository; use ios-linux/darwinkit")


def verify_darwinkit_pins(
    files: dict[str, str] | None = None,
    setup_action: str | None = None,
    install_script: str | None = None,
    policy: dict | None = None,
) -> None:
    """Every workflow checkout, setup action cache/version, and install script must match release-policy.json."""
    if policy is None:
        policy = json.loads((ROOT / "config" / "release-policy.json").read_text(encoding="utf-8"))
    if files is None:
        files = load_files()
    if setup_action is None:
        setup_action = APPLE_LINUX_SETUP_ACTION.read_text(encoding="utf-8")
    if install_script is None:
        install_script = (ROOT / "scripts" / "apple-linux" / "install-darwinkit.sh").read_text(encoding="utf-8")

    apple_linux = policy.get("toolchains", {}).get("apple_linux", {})
    commit = str(apple_linux.get("darwinkit_commit", ""))
    version = str(apple_linux.get("x86sim_version", ""))
    release = str(apple_linux.get("darwinkit_release", ""))
    if not FULL_SHA.fullmatch(commit):
        fail("release-policy.json toolchains.apple_linux.darwinkit_commit must be a full 40-char SHA")
    if not re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+", version):
        fail("release-policy.json toolchains.apple_linux.x86sim_version must be a semver release")
    if release != f"v{version}":
        fail("release-policy.json toolchains.apple_linux.darwinkit_release must match v<x86sim_version>")

    checkout_pattern = re.compile(
        r"repository:\s*ios-linux/darwinkit\s*\n\s*ref:\s*([0-9a-f]{40})(?:\s+#.*)?$"
        r"|repository:\s*ios-linux/darwinkit\s*\n\s*ref:\s*(\S+)",
        re.MULTILINE,
    )
    workflow_refs = 0
    for name, text in files.items():
        for match in checkout_pattern.finditer(text):
            ref = match.group(1) or match.group(2)
            workflow_refs += 1
            if ref != commit:
                fail(f"{name}: ios-linux/darwinkit checkout ref {ref!r} differs from policy {commit!r}")
    if workflow_refs == 0:
        fail("Expected at least one workflow checkout of ios-linux/darwinkit")

    action_refs = [m.group(1) or m.group(2) for m in checkout_pattern.finditer(setup_action)]
    if not action_refs or any(ref != commit for ref in action_refs):
        fail(f"linux-apple-setup/action.yml: ios-linux/darwinkit checkout ref differs from policy {commit!r}")

    actool_key = re.search(
        r"^\s+key:\s*parlor-linux-actool-v1-([0-9a-f]{40})-\$\{\{\s*runner\.os\s*\}\}-\$\{\{\s*runner\.arch\s*\}\}$",
        setup_action,
        re.MULTILINE,
    )
    if actool_key is None or actool_key.group(1) != commit:
        fail(f"linux-apple-setup/action.yml: actool cache key commit differs from policy {commit!r}")

    action_version = re.search(r"^\s+darwinkit_version=(\S+)\s*$", setup_action, re.MULTILINE)
    if action_version is None or action_version.group(1) != version:
        fail(f"linux-apple-setup/action.yml: darwinkit_version differs from policy {version!r}")

    script_version = re.search(r"^version=(\S+)\s*$", install_script, re.MULTILINE)
    if script_version is None or script_version.group(1) != version:
        fail(f"scripts/apple-linux/install-darwinkit.sh: version differs from policy {version!r}")


def verify_apple_linux_workflow(name: str, text: str) -> None:
    triggers = re.search(r"^on:\n((?:  .*\n|\n)+)", text, re.MULTILINE)
    if triggers is None or set(re.findall(r"^  ([a-z_]+):", triggers.group(1), re.MULTILINE)) != {
            "push", "workflow_dispatch"}:
        fail(f"{name}: Apple on Linux lanes run only on reviewed pushes and manual dispatch")
    if not re.search(r"^permissions:\n  contents: read\n\n", text, re.MULTILINE):
        fail(f"{name}: workflow permissions must be exactly contents: read")
    permission_values = re.findall(r"^\s+(?:contents|packages|actions|id-token|attestations|checks|deployments|"
                                   r"issues|pull-requests|statuses|security-events|pages):\s*(\S+)", text,
                                   re.MULTILINE)
    if any(value != "read" for value in permission_values):
        fail(f"{name}: Apple on Linux jobs may only read")
    runners = re.findall(r"^\s+runs-on:\s*(.+?)\s*$", text, re.MULTILINE)
    if not runners or any(runner != APPLE_LINUX_RUNNER for runner in runners):
        fail(f"{name}: Apple on Linux jobs must run on {APPLE_LINUX_RUNNER}")
    if re.search(r"macos-|xcode-\d", text.split("\njobs:\n", 1)[-1].replace("xcode-27.2-27b52", "")):
        fail(f"{name}: Apple on Linux jobs must not reference macOS or Xcode runner images")
    secrets = set(re.findall(r"\$\{\{[^}]*\bsecrets\.([A-Za-z0-9_]+)", text))
    if re.search(r"\$\{\{[^}]*\bsecrets\s*[\[)]|toJSON\(\s*secrets", text):
        fail(f"{name}: Apple on Linux lanes may not expand the secrets context")
    if secrets - {APPLE_LINUX_SECRET}:
        fail(f"{name}: Apple on Linux lanes may only receive {APPLE_LINUX_SECRET}")
    for reference in re.findall(r"\buses:\s*(\./[^\s#]+)", text):
        if reference not in APPLE_LINUX_LOCAL_ACTIONS:
            fail(f"{name}: local action {reference!r} is not reviewed")
    if "uses: ./ui-client" in text and not re.search(
            r"repository: ui-test-actions/ui-test-actions\n\s+ref: [0-9a-f]{40}(?: #.*)?\n\s+path: ui-client\n", text):
        fail(f"{name}: ./ui-client must be a pinned ui-test-actions checkout")
    verify_apple_linux_checkouts(name, text, 6)
    for step in _yaml_blocks(text, 6):
        if "actions/upload-artifact@" in step and re.search(r"/mnt/apple-linux|/mnt/apple-inputs|agent/token|\bage\b",
                                                             step.split("with:", 1)[-1]):
            fail(f"{name}: decrypted Apple inputs, identities and session tokens must never be uploaded")
    for job in re.split(r"^  (?=[a-z0-9-]+:\n)", text.split("\njobs:\n", 1)[-1], flags=re.MULTILINE):
        if "uses: ./.github/actions/linux-apple-setup" in job and not any(
                re.search(r"^\s+if: always\(\)$", step, re.MULTILINE)
                and re.search(r"^\s+(?:run: )?sudo rm -rf [^\n]*/mnt/apple-linux(?:\s|$)", step, re.MULTILINE)
                for step in _yaml_blocks(job, 6)):
            fail(f"{name}: every Apple on Linux job must always remove the decrypted Apple inputs")


def verify_apple_linux_setup_action(text: str) -> None:
    name = "linux-apple-setup/action.yml"
    verify_action_pins(name, text)
    if "runs:\n  using: composite\n" not in text:
        fail(f"{name}: the setup must stay a composite action")
    if re.search(r"\$\{\{[^}]*\bsecrets\b", text) or "persist-credentials: true" in text:
        fail(f"{name}: the setup receives its secret as an input and never persists credentials")
    verify_apple_linux_checkouts(name, text, 4)
    for step in _yaml_blocks(text, 4):
        if "actions/cache/save@" in step and "/mnt/apple-linux" in step:
            fail(f"{name}: decrypted Apple inputs must never be cached")


def verify_android_runtime_smoke(name: str, text: str) -> None:
    required = (
        "scripts/android/run_release_managed_device_smoke.sh",
        "**/build/reports/androidTests/managedDevice/",
        "**/build/outputs/androidTest-results/managedDevice/",
    )
    # Production SDK admission is checked inside the exact lane-specific step.
    if name == "testing-candidate.yml preflight":
        required += (
            "system-images;android-35;google_apis;x86_64",
            "test -c /dev/kvm",
            "sudo chmod 0666 /dev/kvm",
            ".toolchains.android_managed_device.system_image_revision",
        )
    targets = [text]
    if name == "production-verification.yml":
        targets = [validation_job(text, "desktop-android"), validation_job(text, "desktop-android-debug")]
    for target in targets:
        for token in required:
            if token not in target:
                fail(f"{name}: release managed-device smoke gate is missing {token!r}")


def validation_step(text: str, name: str) -> str:
    """Read one named step in the checked-in, statically reviewed workflow shape."""
    marker = f"\n      - name: {name}\n"
    if text.count(marker) != 1:
        fail(f"validation workflow requires exactly one step {name!r}")
    return text.split(marker, 1)[1].split("\n      - ", 1)[0]


def verify_android_sdk_provisioning(text: str, job_name: str = "desktop-android") -> None:
    """Check lane-specific packages and exact revisions before any Android build."""
    if job_name not in {"desktop-android", "preflight"}:
        fail("Android SDK provisioning has an unreviewed job")
    job = validation_job(text, job_name)
    block = validation_step(job, "Install pinned Android SDK packages")
    if job_name == "desktop-android":
        expected = "        if: " + ANDROID_RUNTIME_SCOPE + "\n" + r'''        timeout-minutes: 11
        shell: bash
        env:
          PARLOR_ANDROID_LANE: ${{ matrix.lane }}
          PARLOR_ANDROID_SCOPE: ${{ inputs.verification_scope }}
        run: |
          set -euo pipefail
          packages=("platforms;android-37.0" "build-tools;36.0.0" "emulator")
          case "$PARLOR_ANDROID_LANE" in
            common-and-package) image_apis=() ;;
            managed-release) image_apis=(35) ;;
            managed-navigation|process-restart) image_apis=(34) ;;
            diagnostic)
              test "$PARLOR_ANDROID_SCOPE" = "android-cleanup-only"
              image_apis=(35 34)
              ;;
            *) echo "Unreviewed Android SDK lane" >&2; exit 2 ;;
          esac

          if (( ${#image_apis[@]} )); then
            test -c /dev/kvm
            sudo chmod 0666 /dev/kvm
            test -r /dev/kvm
            test -w /dev/kvm
            packages+=("platform-tools")
          fi

          image_revisions=()
          for api in "${image_apis[@]}"; do
            case "$api" in
              35) image_policy=".toolchains.android_managed_device" ;;
              34) image_policy=".toolchains.android_navigation_device" ;;
            esac
            image_package=$(jq -er "$image_policy.system_image_package" config/release-policy.json)
            test "$image_package" = "system-images;android-${api};google_apis;x86_64"
            packages+=("$image_package")
            image_revisions+=("$(jq -er "$image_policy.system_image_revision" config/release-policy.json)")
          done

          /usr/bin/timeout --signal=TERM --kill-after=10s 600s \
            "${ANDROID_HOME}/cmdline-tools/latest/bin/sdkmanager" --sdk_root="${ANDROID_HOME}" "${packages[@]}"
          for index in "${!image_apis[@]}"; do
            api=${image_apis[$index]}
            image_properties="${ANDROID_HOME}/system-images/android-${api}/google_apis/x86_64/source.properties"
            test -s "$image_properties"
            image_revision=$(sed -n 's/^Pkg.Revision=//p' "$image_properties" | tr -d '\r')
            test "$image_revision" = "${image_revisions[$index]}"
          done
'''
    else:
        expected = r'''        timeout-minutes: 11
        shell: bash
        run: |
          set -euo pipefail
          test -c /dev/kvm
          sudo chmod 0666 /dev/kvm
          test -r /dev/kvm
          test -w /dev/kvm
          managed_device_image=$(jq -r '.toolchains.android_managed_device.system_image_package' config/release-policy.json)
          test "$managed_device_image" = "system-images;android-35;google_apis;x86_64"
          navigation_device_image=$(jq -r '.toolchains.android_navigation_device.system_image_package' config/release-policy.json)
          test "$navigation_device_image" = "system-images;android-34;google_apis;x86_64"
          # Install both required lanes before spending time on compilation.
          # Do not let AGP fetch an unreviewed/missing image halfway through tests.
          /usr/bin/timeout --signal=TERM --kill-after=10s 600s \
            "${ANDROID_HOME}/cmdline-tools/latest/bin/sdkmanager" --sdk_root="${ANDROID_HOME}" \
            "platforms;android-37.0" \
            "build-tools;36.0.0" \
            "platform-tools" \
            "emulator" \
            "$managed_device_image" \
            "$navigation_device_image"
          image_properties="${ANDROID_HOME}/system-images/android-35/google_apis/x86_64/source.properties"
          test -s "$image_properties"
          image_revision=$(sed -n 's/^Pkg.Revision=//p' "$image_properties" | tr -d '\r')
          test "$image_revision" = "$(jq -r '.toolchains.android_managed_device.system_image_revision' config/release-policy.json)"
          image_properties="${ANDROID_HOME}/system-images/android-34/google_apis/x86_64/source.properties"
          test -s "$image_properties"
          image_revision=$(sed -n 's/^Pkg.Revision=//p' "$image_properties" | tr -d '\r')
          test "$image_revision" = "$(jq -r '.toolchains.android_navigation_device.system_image_revision' config/release-policy.json)"
'''
    if block != expected:
        fail("Android SDK provisioning must retain lane-specific bounded installation and exact image revision guards")


def validation_job(text: str, name: str) -> str:
    """Keep checks inside one job even when lifecycle step names are shared."""
    marker = f"\n  {name}:\n"
    if text.count(marker) != 1:
        fail(f"validation workflow requires exactly one job {name!r}")
    return re.split(r"(?m)^  [A-Za-z_][A-Za-z0-9_-]*:\n", text.split(marker, 1)[1], maxsplit=1)[0]


def current_verification_artifact_paths(job: str) -> list[str]:
    """Keep all current/dynamically added module reports and external custody."""
    prefix = "${{ runner.temp }}/parlor-verification-${{ github.run_id }}-${{ github.run_attempt }}-${{ github.job }}"
    reports = ["**/build/reports/tests/", "**/build/test-results/**/*.xml"]
    custody = [prefix + "-ownership.json"]
    if job in {"desktop-android", "desktop-android-debug"}:
        custody.append(prefix + "-hosted-disk.json")
    custody.append(prefix + "-stop-*.json")
    if job in {"desktop-android", "desktop-android-debug"}:
        paths = ["build/ci-evidence/", "**/build/reports/detekt/"] + reports + custody + [
            "**/build/reports/androidTests/managedDevice/",
            "**/build/outputs/androidTest-results/managedDevice/",
            "**/build/reports/lint-results-*",
            "composeApp/build/reports/lint-repository-inputs-*.json",
            "composeApp/build/outputs/mapping/release/",
            "composeApp/build/outputs/bundle/release/*.aab",
        ]
    elif job in {"desktop-linux-arm64", "desktop-windows-x64"}:
        paths = reports + custody
    elif job in LINUX_APPLE_LANES:
        runtime = LINUX_APPLE_LANES[job][4] == "apple_runtime_gate"
        paths = ["build/ci-evidence/"]
        if runtime:
            paths += reports
        elif job == "ios-release-simulator":
            paths += ["xtool/Parlor.app.dSYM/", "**/build/reports/detekt/"]
        else:
            paths += ["**/build/reports/detekt/"]
        paths += [prefix + "-ownership.json", prefix + "-stop-*.json", prefix + "-apple-*-ownership.json"]
        if runtime:
            paths.append(prefix + "-apple-*-simulator-*.json")
    else:
        fail("Unknown current verification artifact job")
    # These trees remain immutable Git evidence, not outputs of this invocation.
    return paths + ["!remediation-runs/**", "!docs/archives/**"]


def verify_current_verification_artifacts(text: str) -> None:
    uploads = {
        "desktop-android": ("Upload verification reports, mappings, and unsigned AAB", ANDROID_EVIDENCE_NAME),
        "desktop-android-debug": (
            "Upload verification reports, mappings, and unsigned AAB",
            "${{ format('desktop-android-verification-{0}-{1}', matrix.lane, github.run_attempt) }}",
        ),
        "desktop-linux-arm64": ("Upload Desktop verification descriptors", "desktop-verification-${{ github.job }}"),
        "desktop-windows-x64": ("Upload Desktop verification descriptors", "desktop-verification-${{ github.job }}"),
        **{job: ("Upload Apple verification evidence", lane[1]) for job, lane in LINUX_APPLE_LANES.items()},
    }
    for job, (name, artifact_name) in uploads.items():
        block = validation_step(validation_job(text, job), name)
        condition = ANDROID_RUNTIME_FINALIZER if job == "desktop-android" else "always()"
        if (re.findall(r"(?m)^        ([^\s:#][^\s:]*):(?: (.*))?$", block) != [
                ("id", "verification_artifact"), ("if", condition),
                ("uses", "actions/upload-artifact@cf430e030ddbb5b0abf93d22962f4752f3646cd9 # v7.0.2"), ("with", "")] or
                re.findall(r"(?m)^          ([^\s:#][^\s:]*):(?: (.*))?$", block) != [
                    ("name", artifact_name), ("if-no-files-found", "warn"), ("retention-days", "14"), ("path", "|")] or
                re.findall(r"(?m)^            (\S.*)$", block) != current_verification_artifact_paths(job)):
            fail("current verification artifact must retain exact current reports/custody and only historical exclusions")


def verify_windows_distribution_ownership(text: str) -> None:
    name = "Verify Windows distribution process ownership"
    step = validation_step(text, name)
    expected = '        timeout-minutes: 2\n        shell: python\n        run: |\n          import os, sys, unittest\n          sys.path.insert(0, os.getcwd())\n          unittest.main(module="scripts.release.tests.test_distribution_process_ownership", argv=["ownership-tests"], verbosity=2)\n'
    if step.strip("\n") != expected.strip("\n"):
        fail("Windows distribution process ownership must run its exact mandatory native tests")
    if not (text.index("- name: Require the Windows x64 host\n") < text.index(f"- name: {name}\n") <
            text.index("- name: Resolve and test the Windows x64 host-selected graphs\n")):
        fail("Windows distribution process ownership must execute on the verified host before build tools")


def verify_windows_checkout(text: str) -> None:
    """Preserve complete evidence and fail closed before a scoped Windows checkout."""
    header = text.split("\n    steps:\n", 1)[0]
    if (re.findall(r"(?m)^      (GIT_CONFIG_[A-Z0-9_]+): (.*)$", header) != [
            ("GIT_CONFIG_COUNT", '"1"'), ("GIT_CONFIG_KEY_0", "core.longpaths"),
            ("GIT_CONFIG_VALUE_0", '"true"')] or text.count("GIT_CONFIG_") != 3):
        fail("Windows checkout requires only job-local long-path configuration")
    name = "Validate Windows checkout prerequisites"
    gate = validation_step(text, name)
    expected_gate = '''        shell: pwsh
        env:
          PARLOR_WINDOWS_SCOPE: ${{ inputs.verification_scope }}
          PARLOR_WINDOWS_ONLY: ${{ github.event_name == 'workflow_dispatch' && inputs.verification_scope == 'windows-only' }}
          PARLOR_WINDOWS_FROZEN_SOURCE_SHA: ${{ inputs.frozen_source_sha }}
        run: |
          $longPaths = git config --bool --get core.longpaths
          if ($LASTEXITCODE -ne 0 -or $longPaths -cne "true") { throw "Expected job-local Git long paths" }
          Write-Output "core.longpaths=$longPaths (job-local)"
          if ($env:PARLOR_WINDOWS_ONLY -eq "true") {
            if ($env:PARLOR_WINDOWS_SCOPE -cne "windows-only") { throw "Windows-only dispatch requires its exact explicit scope" }
            $source = $env:PARLOR_WINDOWS_FROZEN_SOURCE_SHA
            if ($source -cnotmatch '^[0-9a-f]{40}$' -or $source -cne $env:GITHUB_SHA -or $source -cne $env:GITHUB_WORKFLOW_SHA) {
              throw "Windows-only dispatch requires the reviewed frozen source"
            }
          }
'''
    if (gate.strip("\n") != expected_gate.strip("\n") or
            re.findall(r"(?m)^      - name: (.*)$", text)[:2] != [name, "Check out source"]):
        fail("Windows checkout requires exact long-path and frozen-source validation before checkout")
    checkout = validation_step(text, "Check out source")
    if re.findall(r"(?m)^          ([a-z-]+): (.*)$", checkout) != [
            ("fetch-depth", "1"), ("persist-credentials", "false")]:
        fail("Windows checkout must retain its complete, non-sparse, credential-free source checkout")
    source = validation_step(text, "Require the Windows x64 host")
    expected_source = '''        shell: pwsh
        run: |
          if (-not $IsWindows) { throw "Expected a Windows runner" }
          if ([System.Runtime.InteropServices.RuntimeInformation]::OSArchitecture -ne [System.Runtime.InteropServices.Architecture]::X64) {
            throw "Expected an x64 runner"
          }
          $head = git rev-parse HEAD
          if ($LASTEXITCODE -ne 0 -or $head -cne $env:GITHUB_SHA) { throw "Checkout differs from the triggering source" }
          Write-Output $head
          $status = git status --porcelain
          if ($LASTEXITCODE -ne 0 -or $status) { throw "Checkout is not clean" }
'''
    if source.strip("\n") != expected_source.strip("\n"):
        fail("Windows checkout requires checked Git success, exact triggering HEAD, clean source and x64 host")


HOSTED_CAPACITY_SCRIPT_SHA256 = '0462dec194f3633bdf982016ed237600fdc96bd7f5ccb63fd468cb92a179416c'


def verify_hosted_linux_capacity(job: str) -> None:
    name = "Reclaim unused standard Linux runner toolchains"
    expected = ("        if: " + FULL_VERIFICATION_SCOPE + "\n"
                "        run: python3 -B scripts/ci/hosted_linux_capacity.py")
    if validation_step(job, name).strip("\n") != expected:
        fail("Linux capacity verification scope must retain the exact full-only fixed-root program")
    if not (job.index("- name: Set up JDK 21\n") < job.index("- name: " + name + "\n") <
            job.index("- name: Restore reviewed Gradle dependencies\n")):
        fail("Unused toolchains must be reclaimed before dependency restore, never during a build")
    source = ROOT / 'scripts/ci/hosted_linux_capacity.py'
    if source.is_symlink() or not source.is_file() or hashlib.sha256(source.read_bytes()).hexdigest() != HOSTED_CAPACITY_SCRIPT_SHA256:
        fail("Hosted capacity cleanup differs from reviewed fixed-root source")
    upload = validation_step(job, "Upload verification reports, mappings, and unsigned AAB")
    receipt = "${{ runner.temp }}/parlor-verification-${{ github.run_id }}-${{ github.run_attempt }}-${{ github.job }}-hosted-disk.json"
    if upload.count(receipt) != 1:
        fail("Real capacity measurements must be retained in the existing verification upload")


def verify_android_resume_process(debug_job: str, apk_job: str) -> None:
    """Keep the complete acceptance against same-run verified APKs built once."""
    name = "Verify Android saved-session removal across process restart"
    expected = '''        if: ''' + ANDROID_RESTART_LANE + '''
        shell: bash
        run: |
          set -euo pipefail
          python3 -B scripts/android/supervise_managed_device.py \\
            --receipt build/ci-evidence/android-process-device-supervision.json \\
            --isolated-avd -- \\
            python3 -B -m scripts.android.run_resume_process_acceptance \\
              --output build/ci-evidence/android-process-acceptance
'''
    if validation_step(debug_job, name).strip("\n") != expected.strip("\n"):
        fail("Android process acceptance requires the exact full-only owned runtime and retained receipts")
    build = validation_step(apk_job, "Build Android Debug app and instrumentation APKs once")
    for token in (
        "./gradlew :composeApp:assembleDebug :composeApp:assembleDebugAndroidTest \\",
        "-Pparlor.androidRuntimeTestVariant=debug --dependency-verification=strict \\",
        "--no-daemon --max-workers=2 --console=plain",
        "./gradlew --stop",
        "sha256sum debug/*.apk androidTest-debug/*.apk > apks.sha256",
    ):
        if token not in build:
            fail("Android process acceptance requires a fresh strict app and instrumentation pair")
    order = ("Download verified same-run Android Debug APKs", "Stage verified Android Debug APKs", name,
             "Upload verification reports, mappings, and unsigned AAB", "Clean only attested verification outputs")
    positions = [debug_job.index("- name: " + step + "\n") for step in order]
    if positions != sorted(positions):
        fail("Android process acceptance must use its isolated APK pair before evidence upload")
    upload = validation_step(debug_job, order[-2])
    if upload.count("            build/ci-evidence/\n") != 1:
        fail("Android process acceptance logs and both runtime/cleanup receipts must remain uploaded")


def verify_linux_process_probe(job: str) -> None:
    """Closed probe/managed-cleanup paths; full qualification keeps its complete gates."""
    verify_hosted_linux_capacity(job)
    full = ("Install pinned Android SDK packages", "Record exact source and require a clean checkout",
            "Run common, desktop, Android, static-analysis, and release gates",
            "Run release Android managed-device smoke tests", "Inspect unsigned Android release artifact and merged manifest")
    final = ("Stop Gradle after common-android", "Stop Gradle after managed-device",
             "Upload verification reports, mappings, and unsigned AAB", "Clean only attested verification outputs",
             "Upload verification cleanup receipt")
    probe = ("Validate Linux process-probe source and controls", "Observe Linux process access without a build",
             "Upload bounded Linux process-probe evidence", "Finalize Linux process-probe resources and uploaded custody",
             "Upload Linux process-probe cleanup receipt")
    admission = "Validate Android cleanup source and controls"
    prerequisite = "Install Linux process-probe emulator package"
    expected = ["Check out source", "Set up JDK 21", "Reclaim unused standard Linux runner toolchains",
                "Restore reviewed Gradle dependencies", "Restore managed-device UTP dependencies",
                "Hydrate Gradle dependencies from GHCR OCI cache", probe[0], admission, prerequisite,
                "Claim fresh verification output ownership",
                full[0], full[1], full[2], final[0], full[3], final[1],
                full[4], *final[2:],
                "Bind Android lane reports and cleanup to source", "Upload Android lane certificate", *probe[1:]]
    if (re.findall(r"(?m)^      - name: (.*)$", job) != expected + [
            "Save dependencies from trusted main only",
            "Save managed-device UTP dependencies from trusted main only"] or
            re.findall(r"(?m)^    runs-on: (.*)$", job) != ["ubuntu-24.04"] or
            re.findall(r"(?m)^    timeout-minutes: (.*)$", job) != [
                "${{ inputs.verification_scope == 'linux-process-probe' && 10 || inputs.verification_scope == 'android-cleanup-only' && 45 || 90 }}"]):
        fail("verification scope Linux requires closed Ubuntu24.04 probe10, managed-cleanup45 and full90 minute paths")
    for names, required in (
        ((full[2], full[4]), ANDROID_COMMON_LANE), ((final[0],), "always() && " + ANDROID_COMMON_LANE),
        ((full[0], full[1]), ANDROID_RUNTIME_SCOPE), ((full[3],), ANDROID_MANAGED_LANE),
        ((final[1],), ANDROID_MANAGED_FINALIZER), (final[2:], ANDROID_RUNTIME_FINALIZER),
        (probe[:2], LINUX_PROBE_SCOPE), (probe[2:], "always() && (" + LINUX_PROBE_SCOPE + ")"),
        ((admission,), ANDROID_CLEANUP_SCOPE), ((prerequisite,), LINUX_PREREQUISITE_SCOPE),
    ):
        for name in names:
            if re.findall(r"(?m)^        if: (.*)$", validation_step(job, name)) != [required]:
                fail("verification scope Linux must isolate the probe/managed cleanup and preserve full gates/finalizers")
    expected_smoke = ("        if: " + ANDROID_MANAGED_LANE + "\n        shell: bash\n"
                      "        env:\n"
                      "          PARLOR_ANDROID_SUITE: ${{ matrix.lane == 'managed-release' && 'release-only' || 'all' }}\n"
                      '        run: scripts/android/run_release_managed_device_smoke.sh "$PARLOR_ANDROID_SUITE"')
    if validation_step(job, full[3]).strip("\n") != expected_smoke:
        fail("verification scope managed cleanup must run only the existing Android runtime script")
    expected_cleanup = '''        if: ''' + ANDROID_RUNTIME_FINALIZER + '''
        env:
          PARLOR_VERIFICATION_PREPARE_OUTCOME: ${{ steps.verification_ownership.outcome }}
          PARLOR_VERIFICATION_UPLOAD_OUTCOME: ${{ steps.verification_artifact.outcome }}
          PARLOR_VERIFICATION_ARTIFACT_ID: ${{ steps.verification_artifact.outputs.artifact-id }}
          PARLOR_VERIFICATION_ARTIFACT_DIGEST: ${{ steps.verification_artifact.outputs.artifact-digest }}
        shell: python
        run: |
          import runpy, sys
          sys.argv = ["verification_hygiene.py", "cleanup", "--android-reader=sudo-proc-exe-v2"]
          runpy.run_path("scripts/ci/verification_hygiene.py", run_name="__main__")
'''
    if validation_step(job, final[3]).strip("\n") != expected_cleanup.strip("\n"):
        fail("verification scope Linux runtime cleanup requires the explicit read-only reader and unchanged custody guards")
    expected_prerequisite = '''        if: ''' + LINUX_PREREQUISITE_SCOPE + '''
        timeout-minutes: 4
        shell: bash
        run: |
          set -euo pipefail
          /usr/bin/timeout --signal=TERM --kill-after=10s 180s \\
            "${ANDROID_HOME}/cmdline-tools/latest/bin/sdkmanager" --sdk_root="${ANDROID_HOME}" "emulator"
'''
    if validation_step(job, prerequisite).strip("\n") != expected_prerequisite.strip("\n"):
        fail("verification scope Linux probe requires only the bounded emulator-package prerequisite in the admitted SDK")
    inputs = [("PARLOR_LINUX_PROBE_INPUTS", "${{ toJSON(inputs) }}")]
    prepare = [("PARLOR_VERIFICATION_PREPARE_OUTCOME", "${{ steps.verification_ownership.outcome }}")]
    upload = [("PARLOR_VERIFICATION_UPLOAD_OUTCOME", "${{ steps.linux_process_probe_artifact.outcome }}"),
              ("PARLOR_VERIFICATION_ARTIFACT_ID", "${{ steps.linux_process_probe_artifact.outputs.artifact-id }}"),
              ("PARLOR_VERIFICATION_ARTIFACT_DIGEST", "${{ steps.linux_process_probe_artifact.outputs.artifact-digest }}")]
    for name, mode, environment in ((probe[0], "validate", inputs), (admission, "validate-android-cleanup", inputs),
                                    (probe[1], "run", inputs + prepare),
                                    (probe[3], "cleanup", inputs + prepare + upload)):
        block = validation_step(job, name)
        if (re.findall(r"(?m)^        run: (.*)$", block) != ["/usr/bin/python3 -B scripts/ci/linux_process_probe.py " + mode] or
                re.findall(r"(?m)^          ([A-Z][A-Z0-9_]+): (.*)$", block) != environment or "github.token" in block):
            fail("verification scope Linux probe requires exact source/control/prepare/upload inputs without tokens")
    if (job.count("PARLOR_LINUX_PROBE_INPUTS:") != 4 or
            re.findall(r"(?m)^        id: (.*)$", validation_step(job, probe[1])) != ["linux_process_probe"] or
            re.findall(r"(?m)^        id: (.*)$", validation_step(job, probe[2])) != ["linux_process_probe_artifact"]):
        fail("verification scope Linux probe requires exact producer identities and no input overrides")
    prefix = "${{ runner.temp }}/parlor-verification-${{ github.run_id }}-${{ github.run_attempt }}-${{ github.job }}"
    for name, artifact, paths in ((probe[2], "linux-process-probe", [prefix + suffix for suffix in (
            "-linux-probe.json", "-ownership.json", "-stop-linux-probe.json")]),
            (probe[4], "linux-process-probe-cleanup", [prefix + "-cleanup.json"])):
        block = validation_step(job, name)
        fields = re.findall(r"(?m)^          (name|if-no-files-found|retention-days|path): (.*)$", block)
        expected_fields = [("name", artifact + "-${{ github.run_id }}-${{ github.run_attempt }}"),
                           ("if-no-files-found", "error"), ("retention-days", "14"),
                           ("path", "|" if len(paths) > 1 else paths[0])]
        if ("uses: actions/upload-artifact@" not in block or fields != expected_fields or
                len(paths) > 1 and [line.strip() for line in block.split("          path: |\n", 1)[-1].splitlines()
                                   if line.strip()] != paths):
            fail("verification scope Linux probe requires only exact compact evidence and cleanup paths")


def verify_verification_jdk(job: str) -> None:
    java = validation_step(job, "Set up JDK 21")
    if (re.findall(r"(?m)^        ([a-z-]+):(?: (.*))?$", java) != [
            ("uses", "actions/setup-java@d1374f8ac74474200d16ef8ecee22c7ae7a51880 # v6.3.0"), ("with", "")] or
            re.findall(r"(?m)^          ([a-z-]+): (.*)$", java) != [
                ("distribution", "temurin"), ("java-version", '"21"'), ("check-latest", "false"),
                ("problem-matcher", "true")]):
        fail("verification scope Apple jobs require pinned JDK 21 for builds and mandatory Gradle stops")


LINUX_APPLE_SETUP_SECRET = "          age-identity: ${{ secrets.APPLE_LINUX_AGE_IDENTITY }}"
LINUX_APPLE_LANES = {
    # job: (cycles [(cycle, run step)], upload step artifact, setup options, scope, gate)
    "ios-kmp": ([("apple-aggregate", "Run all KMP iOS simulator runtime tests in x86sim")],
                "ios-runtime-verification", ("compilers", "link-swap", "simulator", "defer-runtime-fetch"),
                "tests-ios_simulator_arm64", "apple_runtime_gate"),
    "ios-app-build": ([("apple-app-build", "Build and export the inspected iOS Debug simulator app")],
                      "ios-app-build-verification", ("compilers", "link-swap", "actool"),
                      "app-ios_simulator_arm64", "apple_runtime_gate"),
    "ios-shard-1": ([("apple-ui", "Build and run Swift host XCUITest shard 1/3 in x86sim")],
                    "ios-swift-verification-shard-1", ("xcuitest-build", "simulator", "defer-runtime-fetch"),
                    None, "apple_runtime_gate"),
    "ios-shard-2": ([("apple-ui", "Build and run Swift host XCUITest shard 2/3 in x86sim")],
                    "ios-swift-verification-shard-2", ("xcuitest-build", "simulator", "defer-runtime-fetch"),
                    None, "apple_runtime_gate"),
    "ios-shard-3": ([("apple-ui", "Build and run Swift host XCUITest shard 3/3 in x86sim")],
                    "ios-swift-verification-shard-3", ("xcuitest-build", "simulator", "defer-runtime-fetch"),
                    None, "apple_runtime_gate"),
    "ios-release-simulator": ([("apple-wrapper", "Build unsigned Swift Release wrapper")],
                              "ios-release-verification", ("compilers", "link-swap", "actool"),
                              "release-ios_simulator_arm64", "apple_release_gate"),
    "ios-release-device": ([("apple-static-analysis", "Run Apple static analysis for IosArm64 and shared Apple source sets"),
                            ("apple-aggregate", "Link optimized IosArm64 Release framework")],
                           "ios-release-device-verification", ("compilers", "link-swap", "actool"),
                           "release-ios_arm64", "apple_release_gate"),
}
LINUX_APPLE_COMPILER_LANES = tuple(job for job, lane in LINUX_APPLE_LANES.items() if lane[3] is not None)
LINUX_APPLE_SHARD_LANES = ("ios-shard-1", "ios-shard-2", "ios-shard-3")
LINUX_APPLE_SOURCE_SCRIPT = '''          set -euo pipefail
          mkdir -p build/ci-evidence
          uname -sm | tee build/ci-evidence/host.txt
          test "$(cat build/ci-evidence/host.txt)" = "Linux x86_64"
          test "$ImageOS" = ubuntu24
          jq -r .toolchains.apple_linux.executor config/release-policy.json | tee build/ci-evidence/executor.txt
          test "$(cat build/ci-evidence/executor.txt)" = x86sim-translated-linux-x86_64
          jq -er .xcode_build "$APPLE_INPUTS_DIR/manifest.json" | tee build/ci-evidence/xcode-inputs-build.txt
          test "$(cat build/ci-evidence/xcode-inputs-build.txt)" = "$(jq -r .toolchains.apple_linux.xcode_inputs_build config/release-policy.json)"
          jq -er .xcode_version "$APPLE_INPUTS_DIR/manifest.json" | tee build/ci-evidence/iphoneos-sdk.txt
          test "$(cut -d. -f1 build/ci-evidence/iphoneos-sdk.txt)" -ge "$(jq -r .toolchains.apple.minimum_ios_sdk_major config/release-policy.json)"
          git rev-parse HEAD | tee build/ci-evidence/commit.txt
          test -z "$(git status --porcelain)"'''
LINUX_APPLE_PLIST_SCRIPT = '''          set -euo pipefail
          python3 -B scripts/apple-linux/plist-lint.py iosApp/iosApp/Info.plist
          python3 -B scripts/apple-linux/plist-lint.py iosApp/iosApp/PrivacyInfo.xcprivacy'''
LINUX_APPLE_LANE_RUNS = {
    ("ios-kmp", "apple-aggregate"): (
        "bash scripts/apple-linux/gradle-apple.sh ios_simulator_arm64 --continue linkDebugTestIosSimulatorArm64 2>&1 | tee \"$log\"",
        "bash scripts/apple-linux/assert-gradle-tasks-ran.sh \"$log\" '!linkDebugTestIosSimulatorArm64'",
        'bash scripts/apple-linux/check-kmp-test-coverage.sh "$GITHUB_WORKSPACE" | tee build/ci-evidence/kmp-test-coverage.txt',
        "./gradlew --stop",
        "bash scripts/apple-linux/await-x86sim-runtime.sh",
        'device="$(/usr/bin/python3 -B -m scripts.ci.apple_verification_hygiene create-simulator apple-aggregate)"',
        'bash scripts/apple-linux/boot-x86sim.sh "$device" build/ci-evidence',
        'bash scripts/apple-linux/run-kmp-tests-x86sim.sh "$device" "$GITHUB_WORKSPACE" build/ci-evidence/kmp-tests',
    ),
    ("ios-app-build", "apple-app-build"): (
        'EXPORT_DIR="$export_dir" bash scripts/apple-linux/build-ios-simulator-app.sh 2>&1 | tee "$evidence/xtool-debug-build.log"',
        'bash scripts/apple-linux/export-compose-framework.sh "$export_dir/compose-framework.tar"',
        '(cd "$export_dir" && sha256sum compose-framework.tar > compose-framework.sha256)',
        '(cd "$export_dir" && sha256sum -c app.sha256 && sha256sum -c compose-framework.sha256)',
        "./gradlew --stop",
    ),
    ("ios-shard-1", "apple-ui"): (
        'bash scripts/apple-linux/run-swift-host-x86sim.sh build/ci-evidence/swift-host \\',
        '  --app-export "$RUNNER_TEMP/apple-linux-export" --shard 1/3',
    ),
    ("ios-shard-2", "apple-ui"): (
        'bash scripts/apple-linux/run-swift-host-x86sim.sh build/ci-evidence/swift-host \\',
        '  --app-export "$RUNNER_TEMP/apple-linux-export" --shard 2/3',
    ),
    ("ios-shard-3", "apple-ui"): (
        'bash scripts/apple-linux/run-swift-host-x86sim.sh build/ci-evidence/swift-host \\',
        '  --app-export "$RUNNER_TEMP/apple-linux-export" --shard 3/3',
    ),
    ("ios-release-simulator", "apple-wrapper"): (
        "bash scripts/apple-linux/build-ios-release-simulator.sh build/ci-evidence",
    ),
    ("ios-release-device", "apple-static-analysis"): (
        "bash scripts/apple-linux/gradle-apple.sh ios_arm64 :composeApp:compileKotlinIosArm64 detektIosArm64Main \\",
        "  detektIosArm64Test detektMetadataIosMain detektMetadataAppleMain detektMetadataNativeMain 2>&1 | tee \"$log\"",
        "bash scripts/apple-linux/assert-gradle-tasks-ran.sh \"$log\" '!compileKotlinIosArm64' detektIosArm64Main \\",
        "  detektIosArm64Test '!detektMetadataIosMain' detektMetadataAppleMain detektMetadataNativeMain",
    ),
    ("ios-release-device", "apple-aggregate"): (
        "./gradlew --stop",
        "GRADLE_APPLE_PROFILE=\"link\" bash scripts/apple-linux/gradle-apple.sh ios_arm64 :composeApp:linkReleaseFrameworkIosArm64 2>&1 | tee \"$log\"",
        "bash scripts/apple-linux/assert-gradle-tasks-ran.sh \"$log\" '!linkReleaseFrameworkIosArm64'",
        'binary="composeApp/build/bin/iosArm64/releaseFramework/ComposeApp.framework/ComposeApp"',
        'test -s "$binary"',
        '/usr/lib/llvm-20/bin/llvm-lipo "$binary" -verify_arch arm64',
        'file "$binary" | tee build/ci-evidence/release-framework-binary.txt',
        'sha256sum "$binary" | tee build/ci-evidence/release-framework-binary.sha256',
        "bash scripts/apple-linux/build-ios-device-release.sh build/ci-evidence",
        "python3 -B scripts/release/ios_candidate_linux.py rehearse --app xtool/Parlor.app --dsym xtool/Parlor.app.dSYM \\",
        "  --evidence build/ci-evidence",
    ),
}


LINUX_APPLE_SCRIPT_LINES = {
    # Required lines, in order, of the reviewed scripts the Apple lanes delegate to.
    "scripts/apple-linux/build-ios-device-release.sh": (
        'source "$here/kotlin-apple-env.sh" ios_arm64',
        'python3 -B "$here/release-spec.py" "$DARWINKIT/qualification/integrations/option-a/parlor/xtool.yml" xtool.yml',
        "xtool dev build --configuration release --triple arm64-apple-ios \\",
        'test -x "$app/Parlor"',
        "test -d xtool/Parlor.app.dSYM",
        'python3 -B scripts/release/ios_candidate_linux.py stamp-sdk-metadata --app "$app" \\',
        '/usr/lib/llvm-20/bin/llvm-lipo "$app/Parlor" -verify_arch arm64',
    ),
    "scripts/apple-linux/run-swift-host-x86sim.sh": (
        'bash "$here/build-xcuitest-x86sim.sh" "$framework_tar" "$app" "$input" "$evidence/xcuitest-build"',
        '[[ $(setting "$evidence/xcode-debug-settings.txt") == me.parlor.ios.debug ]]',
        '[[ $(setting "$evidence/xcode-release-settings.txt") == me.parlor.ios ]]',
        'bash "$here/await-x86sim-runtime.sh"',
        '  device="$(/usr/bin/python3 -B -m scripts.ci.apple_verification_hygiene create-simulator apple-ui)"',
        'bash "$here/boot-x86sim.sh" "$device" "$evidence"',
        '  mapfile -t shard_tests < <(python3 -B "$here/xcuitest-shards.py" plan --root "$PWD" --shard "$shard_spec")',
        'timeout 5400 x86sim test "$device" --xctestrun "$plan" --platform "$input/Platforms" \\',
        '  "${shard_args[@]}" \\',
        '  --timeout 5100 --out "$input/results" --junit "$evidence/xcuitest.xml" 2>&1 | tee "$evidence/xcuitest.log" || rc=$?',
        '  --since "$evidence/.launch-marker" --bundle-id "$bundle_id" --out "$evidence" --fail-on-app-crash',
        'test "$rc" -eq 0',
        'python3 -B "$DARWINKIT/qualification/scripts/qualification/require-junit-execution.py" "$evidence/xcuitest.xml"',
        '  python3 -B "$here/xcuitest-shards.py" verify-shard --root "$PWD" --shard "$shard_spec" \\',
    ),
    "scripts/apple-linux/build-ios-release-simulator.sh": (
        'bash "$here/gradle-apple.sh" ios_simulator_arm64 :composeApp:compileKotlinIosSimulatorArm64 \\',
        '  detektIosSimulatorArm64Main detektIosSimulatorArm64Test 2>&1 | tee "$log"',
        './gradlew --stop',
        'trap restore_overlay EXIT',
        'python3 -B "$here/release-spec.py" "$DARWINKIT/qualification/integrations/option-a/parlor/xtool.yml" xtool.yml',
        'xtool dev build --configuration release --triple arm64-apple-ios-simulator \\',
        'test -x "$app/Parlor"',
        'python3 -B "$here/plist-lint.py" "$app/Info.plist"',
        'python3 -B scripts/release/ios_candidate_linux.py stamp-sdk-metadata --app "$app" --platform iphonesimulator \\',
        'sha256sum "$app/Parlor" | tee "$evidence/xtool-binary.sha256"',
        'python3 -B scripts/verification/third_party_notices.py --package "$app" --json > "$evidence/ios-release-notices.json"',
    ),
}
LINUX_APPLE_SCRIPT_FORBIDDEN = re.compile(r"only-testing|skip-testing|--filter\b|--only\b|--skip\b|continue-on-error|"
                                          r"\|\| true\s*$|set \+e")


def verify_linux_apple_script(path: str, text: str) -> None:
    """The Swift host and Release wrapper scripts keep every reviewed step, in order, and never filter tests."""
    lines = text.splitlines()
    required = LINUX_APPLE_SCRIPT_LINES[path]
    allowed_shard_line = '    shard_args+=(--only-testing "$test_id")'
    if (lines[:1] != ["#!/usr/bin/env bash"] or "set -euo pipefail" not in lines or
            any(line not in lines for line in required) or
            [lines.index(line) for line in required] != sorted(lines.index(line) for line in required) or
            any(LINUX_APPLE_SCRIPT_FORBIDDEN.search(line) for line in lines
                if not line.startswith("cp \"$input/results/results.json\"")
                and not (path == "scripts/apple-linux/run-swift-host-x86sim.sh" and line == allowed_shard_line))):
        fail("Apple lane scripts must run their complete reviewed Linux commands in order without test filters")


def verify_linux_apple_jobs(text: str) -> None:
    """ubuntu-24.04 Apple lanes (xtool + kotlin-linux-apple + x86sim) keep every owned cycle and custody."""
    prefix = "${{ runner.temp }}/parlor-verification-${{ github.run_id }}-${{ github.run_attempt }}-${{ github.job }}"
    helper = "/usr/bin/python3 -B -m scripts.ci.apple_verification_hygiene"
    for job_id, (cycles, artifact, options, scope, gate) in LINUX_APPLE_LANES.items():
        job = validation_job(text, job_id)
        header = job.split("\n    steps:\n", 1)[0]
        runtime = gate == "apple_runtime_gate"
        is_shard = job_id in LINUX_APPLE_SHARD_LANES
        lane_step = "runtime_lane" if runtime else "apple_lane"
        fields = ["source_sha", "source_tree", "evidence_id", "evidence_sha256", "cleanup_sha256"]
        fields += ["architecture"] if runtime else []
        timeout_expected = ("150" if job_id == "ios-kmp" else
                            "90" if job_id == "ios-app-build" else
                            "120" if is_shard else "180")
        expected_header = [("if", FULL_VERIFICATION_SCOPE), ("name", VERIFICATION_JOBS[job_id])]
        if is_shard:
            expected_header.append(("needs", "ios-app-build"))
        expected_header += [("runs-on", APPLE_LINUX_RUNNER), ("timeout-minutes", timeout_expected),
                            ("permissions", ""), ("outputs", ""), ("env", "")]
        if (re.findall(r"(?m)^    ([a-z-]+):(?: (.*))?$", header) != expected_header or
                re.findall(r"(?m)^      (contents|packages): (.*)$", header) != [("contents", "read"), ("packages", "read")] or
                re.findall(r"(?m)^      ([a-z_0-9]+): \$\{\{ steps\.(\w+)\.outputs\.(\w+) \}\}$", header) !=
                [(field, lane_step, field) for field in fields] or
                re.findall(r"(?m)^      ([A-Z_]+): (.*)$", header) !=
                [("PYTHONDONTWRITEBYTECODE", "'1'")] + ([("LP_NUM_THREADS", "'1'")] if runtime else []) or
                re.search(r"macos-|DEVELOPER_DIR|xcrun|Xcode_|continue-on-error", job)):
            fail("Apple verification lanes run on " + APPLE_LINUX_RUNNER + " only, read-only, with exact lane outputs")
        cycle_steps = [step for cycle, run in cycles for step in (
            f"Claim {cycle} native resource ownership", run, f"Stop Gradle after {cycle} and retire owned Apple resources")]
        expected_steps = ["Check out source"]
        if is_shard:
            expected_steps.append("Check out the pinned darwinkit x86sim CI scripts")
        expected_steps += ["Set up JDK 21", "Prepare the Linux Apple toolchain", "Claim fresh verification output ownership",
                           "Record Linux Apple toolchain and exact source", "Validate iOS plist and privacy manifest"]
        if is_shard:
            expected_steps.append("Download the inspected simulator app")
        expected_steps += [*cycle_steps]
        if job_id == "ios-app-build":
            expected_steps.append("Upload the inspected simulator app for UI flows and XCUITest shards")
        if job_id == "ios-release-simulator":
            expected_steps.append("Inspect complete unsigned iOS Release package")
        expected_steps += ["Remove decrypted Apple inputs", "Upload Apple verification evidence",
                           "Clean only attested verification outputs", "Upload verification cleanup receipt",
                           "Publish qualified Apple runtime lane identity" if runtime else "Publish qualified Apple lane identity"]
        if scope is not None:
            expected_steps.append("Save Apple dependencies from trusted main only")
        if re.findall(r"(?m)^      - name: (.*)$", job) != expected_steps:
            fail("Apple verification lanes require all gates and immediate finalizers in reviewed order")
        verify_verification_jdk(job)
        checkout = validation_step(job, "Check out source")
        if (re.findall(r"(?m)^        ([a-z-]+):(?: (.*))?$", checkout) != [
                ("uses", "actions/checkout@3d3c42e5aac5ba805825da76410c181273ba90b1 # v7.0.1"), ("with", "")] or
                re.findall(r"(?m)^          ([a-z-]+): (.*)$", checkout) != [
                    ("fetch-depth", "1"), ("persist-credentials", "false")]):
            fail("Apple verification lanes require credential-free triggering-source checkouts")
        setup = validation_step(job, "Prepare the Linux Apple toolchain")
        expected_setup = [(option, "'true'") for option in options]
        if scope is not None:
            expected_setup.append(("gradle-cache-scope", scope))
        expected_setup += [("age-identity", "${{ secrets.APPLE_LINUX_AGE_IDENTITY }}"),
                           ("token", "${{ github.token }}")]
        if (re.findall(r"(?m)^        ([a-z-]+):(?: (.*))?$", setup) != [
                ("id", "setup"), ("uses", "./.github/actions/linux-apple-setup"), ("with", "")] or
                re.findall(r"(?m)^          ([a-z-]+): (.*)$", setup) != expected_setup):
            fail("Apple verification lanes receive only the age identity through the reviewed setup action")
        for name, script in (("Record Linux Apple toolchain and exact source", LINUX_APPLE_SOURCE_SCRIPT),
                             ("Validate iOS plist and privacy manifest", LINUX_APPLE_PLIST_SCRIPT)):
            block = validation_step(job, name)
            if (re.findall(r"(?m)^        ([a-z-]+):(?: (.*))?$", block) != [("shell", "bash"), ("run", "|")] or
                    block.split("        run: |\n", 1)[-1].rstrip() != script):
                fail("Apple verification lanes require exact Linux host/SDK/source and plist guards")
        for current, current_run in cycles:
            stem = current.replace("-", "_")
            for suffix, name in (("prepare", f"Claim {current} native resource ownership"), ("run", current_run),
                                 ("finish", f"Stop Gradle after {current} and retire owned Apple resources")):
                block = validation_step(job, name)
                if suffix == "prepare":
                    expected = [("id", stem + "_prepare"), ("shell", "bash"), ("run", f"{helper} prepare {current}")]
                elif suffix == "finish":
                    expected = [("id", stem + "_finish"), ("if", "always()"), ("env", ""), ("shell", "bash"),
                                ("run", f"{helper} finish {current}")]
                else:
                    expected = [("id", stem + "_run"), ("shell", "bash"), ("run", "|")]
                if re.findall(r"(?m)^        ([\w-]+):(?: (.*))?$", block) != expected:
                    fail("Apple verification cycles require the guarded native lifecycle helper and exact identities")
                if suffix == "finish" and re.findall(r"(?m)^          ([A-Z][A-Z0-9_]+): (.*)$", block) != [
                        ("PARLOR_APPLE_PREPARE_OUTCOME", "${{ steps." + stem + "_prepare.outcome }}"),
                        ("PARLOR_APPLE_RUN_OUTCOME", "${{ steps." + stem + "_run.outcome }}")]:
                    fail("Apple verification cycles require exact prepare/run outcomes")
                if suffix == "run":
                    lines = re.findall(r"(?m)^          (.*)$", block)
                    required = LINUX_APPLE_LANE_RUNS[(job_id, current)]
                    if lines[:1] != ["set -euo pipefail"] or any(line not in lines for line in required) or (
                            [lines.index(line) for line in required] != sorted(lines.index(line) for line in required)):
                        fail("Apple verification cycles must run their complete reviewed Linux commands in order")
        removal = validation_step(job, "Remove decrypted Apple inputs")
        if (re.findall(r"(?m)^        ([a-z-]+):(?: (.*))?$", removal)[:2] != [("if", "always()"), ("shell", "bash")] or
                not re.search(r'(?m)^        run: sudo rm -rf /mnt/apple-linux "\$\{X86SIM_APPLESIM:-/mnt/x86sim/data/applesim\}"', removal) or
                job.index("- name: Remove decrypted Apple inputs\n") > job.index("- name: Upload Apple verification evidence\n")):
            fail("Apple verification lanes must always delete decrypted Apple inputs before any upload")
        upload = validation_step(job, "Upload Apple verification evidence")
        paths = current_verification_artifact_paths(job_id)
        if (re.findall(r"(?m)^        ([^\s:#][^\s:]*):(?: (.*))?$", upload) != [
                ("id", "verification_artifact"), ("if", "always()"),
                ("uses", "actions/upload-artifact@cf430e030ddbb5b0abf93d22962f4752f3646cd9 # v7.0.2"), ("with", "")] or
                re.findall(r"(?m)^          ([^\s:#][^\s:]*):(?: (.*))?$", upload) != [
                    ("name", artifact), ("if-no-files-found", "warn"), ("retention-days", "14"), ("path", "|")] or
                re.findall(r"(?m)^            (\S.*)$", upload) != paths):
            fail("Apple verification evidence must retain exact reports/custody and never Apple inputs")
        for name, command in (("Claim fresh verification output ownership", "prepare"),
                              ("Clean only attested verification outputs", "cleanup")):
            block = validation_step(job, name)
            script = ('          import runpy, sys\n'
                      '          sys.argv = ["verification_hygiene.py", "' + command + '"]\n'
                      '          runpy.run_path("scripts/ci/verification_hygiene.py", run_name="__main__")')
            expected_fields = ([("id", "verification_ownership")] if command == "prepare" else
                               [("if", "always()"), ("env", "")]) + [("shell", "python"), ("run", "|")]
            if (re.findall(r"(?m)^        ([a-z-]+):(?: (.*))?$", block) != expected_fields or
                    block.split("        run: |\n", 1)[-1].rstrip() != script):
                fail("Apple output ownership and cleanup must invoke only the guarded common helper")
        cleanup = validation_step(job, "Clean only attested verification outputs")
        outcomes_text = cleanup.split("PARLOR_APPLE_CYCLE_OUTCOMES: >-\n", 1)[-1].split(
            "\n          PARLOR_VERIFICATION_UPLOAD_OUTCOME:", 1)[0]
        def unique(pairs: list) -> dict:
            if len({key for key, _ in pairs}) != len(pairs):
                raise ValueError("duplicate key")
            return dict(pairs)
        try:
            outcomes = json.loads(outcomes_text, object_pairs_hook=unique)
        except ValueError:
            fail("Apple cleanup cycle bindings must be valid JSON without duplicate keys")
        expected_outcomes = {current: {phase: "${{ steps." + current.replace("-", "_") + "_" + phase + ".outcome }}"
                                       for phase in ("prepare", "run", "finish")} for current, _ in cycles}
        if (cleanup.count("PARLOR_APPLE_CYCLE_OUTCOMES: >-\n") != 1 or outcomes != expected_outcomes or
                len(re.findall(r'"(apple-[a-z-]+)":', outcomes_text)) != len(cycles) or
                re.findall(r"(?m)^          ([A-Z][A-Z0-9_]+): (.*)$", cleanup) != [
                    ("PARLOR_VERIFICATION_PREPARE_OUTCOME", "${{ steps.verification_ownership.outcome }}"),
                    ("PARLOR_APPLE_CYCLE_OUTCOMES", ">-"),
                    ("PARLOR_VERIFICATION_UPLOAD_OUTCOME", "${{ steps.verification_artifact.outcome }}"),
                    ("PARLOR_VERIFICATION_ARTIFACT_ID", "${{ steps.verification_artifact.outputs.artifact-id }}"),
                    ("PARLOR_VERIFICATION_ARTIFACT_DIGEST", "${{ steps.verification_artifact.outputs.artifact-digest }}")]):
            fail("Apple cleanup requires only its assigned cycles and uploaded custody")
        receipt = validation_step(job, "Upload verification cleanup receipt")
        if (re.findall(r"(?m)^        ([\w-]+):(?: (.*))?$", receipt) != [
                ("if", "always()"), ("uses", "actions/upload-artifact@cf430e030ddbb5b0abf93d22962f4752f3646cd9 # v7.0.2"),
                ("with", "")] or re.findall(r"(?m)^          ([\w-]+): (.*)$", receipt) != [
                ("name", "verification-cleanup-${{ github.job }}"), ("if-no-files-found", "warn"),
                ("retention-days", "14"), ("path", prefix + "-cleanup.json")]):
            fail("Apple cleanup receipts must be distinct and source/run/job bound")
        publish = validation_step(job, "Publish qualified Apple runtime lane identity" if runtime else
                                  "Publish qualified Apple lane identity")
        if re.findall(r"(?m)^        ([\w-]+):(?: (.*))?$", publish) != [
                ("if", "success()"), ("id", lane_step), ("shell", "bash"),
                ("run", f"/usr/bin/python3 -B -m scripts.ci.{gate} lane")]:
            fail("Apple lane identity must follow successful evidence/cleanup")
        if scope is not None:
            save = validation_step(job, "Save Apple dependencies from trusted main only")
            if save.strip("\n") != (
                    "        if: success() && github.event_name == 'push' && github.ref == 'refs/heads/main' && "
                    "steps.setup.outputs.gradle-cache-hit != 'true'\n"
                    "        uses: actions/cache/save@55cc8345863c7cc4c66a329aec7e433d2d1c52a9 # v6.1.0\n"
                    "        with:\n          path: |\n            ~/.gradle/caches/modules-2\n"
                    "            ~/.gradle/wrapper/dists\n          key: ${{ steps.setup.outputs.gradle-cache-key }}"):
                fail("Apple dependency caches may only be written by protected main pushes")
    app_build = validation_job(text, "ios-app-build")
    app = validation_step(app_build, "Upload the inspected simulator app for UI flows and XCUITest shards")
    if (re.findall(r"(?m)^            (\S.*)$", app) != [
            "${{ runner.temp }}/apple-linux-export/simulator-app.tar",
            "${{ runner.temp }}/apple-linux-export/app.sha256",
            "${{ runner.temp }}/apple-linux-export/build-receipt.json",
            "${{ runner.temp }}/apple-linux-export/compose-framework.tar",
            "${{ runner.temp }}/apple-linux-export/compose-framework.sha256"] or
            re.search(r"xcuitest|XCTRunner|Products|/mnt/", app)):
        fail("Only the inspected xtool simulator app and ComposeApp.framework may leave ios-app-build; never XCTest products")
    release = validation_job(text, "ios-release-simulator")
    inspection = validation_step(release, "Inspect complete unsigned iOS Release package")
    if (re.findall(r"(?m)^        if: (.*)$", inspection) != [
            "success() && steps.apple_wrapper_run.outcome == 'success' && steps.apple_wrapper_finish.outcome == 'success'"] or
            "/usr/bin/python3 -B scripts/verification/ios_release_artifacts.py \\\n            --app xtool/Parlor.app \\\n"
            '            --source "$GITHUB_WORKSPACE" --json >build/ci-evidence/ios-release-artifact-inventory.json'
            not in inspection):
        fail("Complete unsigned iOS Release inspection must follow successful immediate finalization")
    for job_id, gate_name, needs, join, artifact, gate_script in (
            ("ios-runtime", "iOS simulator runtime and Swift host", "[ios-kmp, ios-app-build, ios-shard-1, ios-shard-2, ios-shard-3]",
             "Require the x86sim KMP runtime and the complete Swift suite", "Upload aggregate Apple runtime qualification",
             "apple_runtime_gate"),
            ("ios-release", "iOS release frameworks and Swift wrapper",
             "[ios-release-simulator, ios-release-device]",
             "Require all Apple Release architectures and wrapper", "Upload aggregate Apple Release qualification",
             "apple_release_gate")):
        body = validation_job(text, job_id)
        header = body.split("\n    steps:\n", 1)[0]
        if re.findall(r"(?m)^    ([a-z-]+):(?: (.*))?$", header) != [
                ("if", FULL_VERIFICATION_FINALIZER), ("name", gate_name), ("needs", needs),
                ("runs-on", "ubuntu-24.04"), ("timeout-minutes", "5")]:
            fail("required Apple checks must keep their names and fail closed across every producer lane")
        expected_join_steps = (["Check out source", "Download Swift XCUITest shard reports", join, artifact]
                               if gate_script == "apple_runtime_gate" else ["Check out source", join, artifact])
        if re.findall(r"(?m)^      - name: (.*)$", body) != expected_join_steps:
            fail("required Apple joins cannot add or omit producers or qualification")
        if gate_script == "apple_runtime_gate":
            expected_join = (
                "shell: bash\n        env:\n"
                "          PARLOR_APPLE_RUNTIME_NEEDS: ${{ toJSON(needs) }}\n"
                "          PARLOR_APPLE_RUNTIME_SHARD_DIR: ${{ runner.temp }}/parlor-apple-shards\n"
                "        run: python3 -B -m scripts.ci.apple_runtime_gate aggregate"
            )
            dl = validation_step(body, "Download Swift XCUITest shard reports")
            if ("uses: actions/download-artifact@9000827ccba6bdab643e8b6fd33ac0654aef8333" not in dl or
                    "pattern: ios-swift-verification-shard-*" not in dl or
                    "digest-mismatch: error" not in dl):
                fail("required Apple runtime join must download verified Swift XCUITest shard reports")
        else:
            expected_join = (
                "shell: bash\n        env:\n"
                "          PARLOR_APPLE_RELEASE_NEEDS: ${{ toJSON(needs) }}\n"
                "        run: python3 -B -m scripts.ci.apple_release_gate aggregate"
            )
        if validation_step(body, join).strip() != expected_join:
            fail("required Apple joins must validate real needs, never substituted success")
        if "if:" in validation_step(body, artifact):
            fail("required Apple join evidence uploads only after successful qualification")
    flows = validation_job(text, "ios-ui-flows")
    header = flows.split("\n    steps:\n", 1)[0]
    if (re.findall(r"(?m)^    (if|needs|runs-on): (.*)$", header) != [
            ("if", FULL_VERIFICATION_SCOPE), ("needs", "ios-app-build"), ("runs-on", "ubuntu-24.04")] or
            "uses: ./ui-client" not in flows or
            not re.search(r"repository: ui-test-actions/ui-test-actions\n\s+ref: [0-9a-f]{40}(?: #.*)?\n\s+path: ui-client\n", flows) or
            not re.search(r'(?m)^          sudo rm -rf "\$X86SIM_APPLESIM" /mnt/apple-linux "\$RUNNER_TEMP/agent/token"$', flows)):
        fail("UI flows must stay a pinned ui-test-actions lane that always removes Apple material and its token")
    apple_jobs = [validation_job(text, job_id) for job_id in (*LINUX_APPLE_LANES, "ios-ui-flows")]
    verify_apple_linux_checkouts("production-verification.yml", "".join(apple_jobs), 6)
    for job in apple_jobs:
        for step in _yaml_blocks(job, 6):
            if "actions/upload-artifact@" in step and re.search(
                    r"/mnt/apple-linux|/mnt/x86sim|xcuitest-input|agent/token|\bage\b", step.split("with:", 1)[-1]):
                fail("decrypted Apple inputs, XCTest products, identities and session tokens must never be uploaded")
    references = re.findall(r"\$\{\{[^}]*\bsecrets\.[^}]*\}\}", text)
    if (references != ["${{ secrets.APPLE_LINUX_AGE_IDENTITY }}"] * (len(LINUX_APPLE_LANES) + 1) or
            text.count(LINUX_APPLE_SETUP_SECRET + "\n") != len(LINUX_APPLE_LANES) + 1 or
            re.search(r"toJSON\(\s*secrets|secrets\s*\[", text)):
        fail("verification may pass only the age identity, and only to the Linux Apple setup action")


def verify_free_ci_dependency_cache(text: str) -> None:
    """GitHub-owned dependency cache; only protected main pushes can write."""
    # Apple lanes restore their own target-scoped caches through the Linux setup action
    # (verify_linux_apple_jobs checks their protected-main-only save).
    lanes = ("desktop-android", "desktop-linux-arm64", "desktop-windows-x64")
    prefix = ("parlor-deps-v2-${{ runner.os }}-${{ runner.arch }}-jdk21-gradle9.7.1-kotlin2.4.20-xcode26.3-"
              "${{ hashFiles('gradle/libs.versions.toml', 'gradle/verification-metadata.xml', 'gradle/wrapper/gradle-wrapper.properties') }}-")
    key = prefix + "${{ hashFiles('**/*.gradle.kts') }}"
    expected = ('        if: ' + FULL_VERIFICATION_SCOPE + '\n'
                '        id: dependency_cache\n'
                '        uses: actions/cache/restore@55cc8345863c7cc4c66a329aec7e433d2d1c52a9 # v6.1.0\n'
                '        with:\n'
                '          path: |\n'
                '            ~/.gradle/caches/modules-2\n'
                '            ~/.gradle/wrapper/dists\n'
                '          key: ' + key + '\n'
                '          restore-keys: |\n'
                '            ' + prefix)
    save = ("        if: success() && github.event_name == 'push' && github.ref == 'refs/heads/main' && steps.dependency_cache.outputs.cache-hit != 'true'\n"
            '        uses: actions/cache/save@55cc8345863c7cc4c66a329aec7e433d2d1c52a9 # v6.1.0\n'
            '        with:\n'
            '          path: |\n'
            '            ~/.gradle/caches/modules-2\n'
            '            ~/.gradle/wrapper/dists\n'
            '          key: ${{ steps.dependency_cache.outputs.cache-primary-key }}')
    if (text.count('uses: actions/cache/restore@') != len(lanes) + 5 or
            text.count('uses: actions/cache/save@') != len(lanes) + len(LINUX_APPLE_COMPILER_LANES) + 1):
        fail("verification scope requires only reviewed dependency caches in ordinary build lanes")
    for lane in lanes:
        body = validation_job(text, lane)
        cache = validation_step(body, "Restore reviewed Gradle dependencies")
        lane_save = save.replace("success() &&", "success() && " + ANDROID_COMMON_LANE + " &&", 1) if lane == "desktop-android" else save
        if cache.strip("\n") != expected or validation_step(body, "Save dependencies from trusted main only").strip("\n") != lane_save:
            fail("verification scope dependency-only cache must be read-only except protected main pushes")
        if not (body.index('- name: Set up JDK 21\n') < body.index('- name: Restore reviewed Gradle dependencies\n') <
                body.index('- name: Claim fresh verification output ownership\n') < body.index('- name: Save dependencies from trusted main only\n')):
            fail("verification scope dependency cache must not restore owned build outputs")
        if lane in {"desktop-android", "desktop-linux-arm64"}:
            hydrate = validation_step(body, "Hydrate Gradle dependencies from GHCR OCI cache")
            if ("gradle_oci_cache.sh restore " not in hydrate or "publish" in hydrate
                    or "GH_TOKEN: ${{ github.token }}" not in hydrate):
                fail("verification scope OCI dependency hydration must stay read-only")
            if not (body.index('- name: Restore reviewed Gradle dependencies\n')
                    < body.index('- name: Hydrate Gradle dependencies from GHCR OCI cache\n')
                    < body.index('- name: Claim fresh verification output ownership\n')):
                fail("verification scope OCI dependency hydration must precede output ownership")
    for read_only_lane in ("android-debug-apks", "desktop-android-debug"):
        body = validation_job(text, read_only_lane)
        if "uses: actions/cache/save@" in body:
            fail("verification scope auxiliary Android lanes must remain cache read-only")
        cache = validation_step(body, "Restore reviewed Gradle dependencies")
        if ("~/.gradle/caches/modules-2" not in cache or "~/.gradle/wrapper/dists" not in cache or
                prefix not in cache):
            fail("verification scope auxiliary Android dependency cache must use pinned dependency-only paths")
        hydrate = validation_step(body, "Hydrate Gradle dependencies from GHCR OCI cache")
        if ("gradle_oci_cache.sh restore " not in hydrate or "publish" in hydrate
                or "GH_TOKEN: ${{ github.token }}" not in hydrate):
            fail("verification scope OCI dependency hydration must stay read-only")
    android_body = validation_job(text, "desktop-android")
    utp_restore = validation_step(android_body, "Restore managed-device UTP dependencies")
    utp_save = validation_step(android_body, "Save managed-device UTP dependencies from trusted main only")
    utp_prefix = ("parlor-utp-deps-v1-${{ runner.os }}-${{ runner.arch }}-jdk21-gradle9.7.1-kotlin2.4.20-xcode26.3-"
                  "${{ hashFiles('gradle/libs.versions.toml', 'gradle/verification-metadata.xml', 'gradle/wrapper/gradle-wrapper.properties') }}-")
    expected_utp_restore = (
        "        if: (" + FULL_VERIFICATION_SCOPE + ") && matrix.lane == 'managed-release'\n"
        "        id: utp_dependency_cache\n"
        "        uses: actions/cache/restore@55cc8345863c7cc4c66a329aec7e433d2d1c52a9 # v6.1.0\n"
        "        with:\n"
        "          path: |\n"
        "            ~/.gradle/caches/modules-2\n"
        "            ~/.gradle/wrapper/dists\n"
        "          key: " + utp_prefix + "${{ hashFiles('**/*.gradle.kts') }}\n"
        "          restore-keys: |\n"
        "            " + utp_prefix
    )
    expected_utp_save = (
        "        if: success() && matrix.lane == 'managed-release' && github.event_name == 'push' && github.ref == 'refs/heads/main' && steps.utp_dependency_cache.outputs.cache-hit != 'true'\n"
        "        uses: actions/cache/save@55cc8345863c7cc4c66a329aec7e433d2d1c52a9 # v6.1.0\n"
        "        with:\n"
        "          path: |\n"
        "            ~/.gradle/caches/modules-2\n"
        "            ~/.gradle/wrapper/dists\n"
        "          key: ${{ steps.utp_dependency_cache.outputs.cache-primary-key }}"
    )
    if utp_restore.strip("\n") != expected_utp_restore or utp_save.strip("\n") != expected_utp_save:
        fail("verification scope UTP dependency-only cache must be read-only except protected main pushes")
    debug_utp_restore = validation_step(validation_job(text, "desktop-android-debug"), "Restore managed-device UTP dependencies")
    if ("matrix.lane == 'managed-navigation'" not in debug_utp_restore or
            "~/.gradle/caches/modules-2" not in debug_utp_restore or utp_prefix not in debug_utp_restore):
        fail("verification scope managed-navigation UTP cache must use pinned dependency-only paths")
    seed = validation_job(text, "seed-gradle-deps")
    seed_header = seed.split("\n    steps:\n", 1)[0]
    if (re.findall(r"(?m)^    (if|runs-on|timeout-minutes): (.*)$", seed_header) != [
            ("if", "github.event_name == 'push' && github.ref == 'refs/heads/main'"),
            ("runs-on", "ubuntu-24.04"),
            ("timeout-minutes", "15")] or
            re.findall(r"(?m)^      (contents|packages): (.*)$", seed_header) != [("contents", "read"), ("packages", "write")] or
            "secrets." in seed or
            re.findall(r"(?m)^      - name: (.*)$", seed) != [
                "Check out source",
                "Restore verified Gradle dependencies for OCI seed",
                "Publish verified Gradle dependencies to GHCR OCI cache"]):
        fail("GHCR OCI dependency seeding must be restricted to trusted main pushes with no secrets")
    seed_restore = validation_step(seed, "Restore verified Gradle dependencies for OCI seed")
    if ("            ~/.gradle/caches/modules-2\n            ~/.gradle/wrapper/dists\n" not in seed_restore or
            "gradle_oci_cache.sh publish \"$PARLOR_CACHE_SCOPE\"" not in validation_step(
                seed, "Publish verified Gradle dependencies to GHCR OCI cache")):
        fail("GHCR OCI dependency seeding must publish only verified Gradle dependency caches")


def verify_android_split(text: str) -> None:
    """Require the selected producer matrix, shared Debug APK build, and fail-closed check."""
    producer = validation_job(text, "desktop-android")
    strategy = """      fail-fast: false
      matrix:
        lane: ${{ fromJSON((github.event_name != 'workflow_dispatch' || inputs.verification_scope == 'full') && '["common-and-package","managed-release"]' || '["diagnostic"]') }}"""
    if producer.split("\n    steps:", 1)[0].partition("\n    strategy:\n")[2].strip("\n") != strategy:
        fail("verification scope Android must produce common-and-package and managed-release lanes for full qualification")
    debug_producer = validation_job(text, "desktop-android-debug")
    debug_strategy = """      fail-fast: false
      matrix:
        lane: ["managed-navigation", "process-restart"]"""
    if debug_producer.split("\n    steps:", 1)[0].partition("\n    strategy:\n")[2].strip("\n") != debug_strategy:
        fail("verification scope Android debug lanes must run managed-navigation and process-restart")
    if "needs: [android-debug-apks]" not in debug_producer.split("\n    steps:", 1)[0]:
        fail("Android debug lanes must consume the same-run verified Debug APK build")
    download_apks = validation_step(debug_producer, "Download verified same-run Android Debug APKs")
    if "digest-mismatch: error" not in download_apks:
        fail("verification scope Android debug APK download must enforce digest verification")
    verify_android_resume_process(debug_producer, validation_job(text, "android-debug-apks"))
    expected = {
        "Bind Android lane reports and cleanup to source": """        if: github.event_name != 'workflow_dispatch' || inputs.verification_scope == 'full'
        env:
          PARLOR_ANDROID_LANE: ${{ matrix.lane }}
          PARLOR_ANDROID_CLEANUP_OUTCOME: ${{ steps.verification_cleanup.outcome }}
          PARLOR_ANDROID_CLEANUP_ID: ${{ steps.verification_cleanup.outputs.artifact-id }}
          PARLOR_ANDROID_CLEANUP_DIGEST: ${{ steps.verification_cleanup.outputs.artifact-digest }}
        run: python3 -B -m scripts.ci.android_release_gate lane""",
        "Upload Android lane certificate": """        if: github.event_name != 'workflow_dispatch' || inputs.verification_scope == 'full'
        uses: actions/upload-artifact@cf430e030ddbb5b0abf93d22962f4752f3646cd9 # v7.0.2
        with:
          name: android-lane-certificate-${{ github.run_id }}-${{ github.run_attempt }}-${{ matrix.lane }}
          if-no-files-found: error
          retention-days: 14
          path: ${{ runner.temp }}/lane.json""",
    }
    for name, block in expected.items():
        if validation_step(producer, name).rstrip() != block:
            fail("verification scope Android lane certificates require exact source and retained cleanup")
        debug_block = block.replace("        if: github.event_name != 'workflow_dispatch' || inputs.verification_scope == 'full'\n", "")
        if validation_step(debug_producer, name).rstrip() != debug_block:
            fail("verification scope Android debug lane certificates require exact source and retained cleanup")
    cleanup = validation_step(producer, "Upload verification cleanup receipt")
    if (re.findall(r"(?m)^        id: (.*)$", cleanup) != ["verification_cleanup"] or
            re.findall(r"(?m)^          name: (.*)$", cleanup) != ["${{ matrix.lane == 'diagnostic' && 'verification-cleanup-desktop-android' || format('verification-cleanup-desktop-android-{0}-{1}', matrix.lane, github.run_attempt) }}"]):
        fail("verification scope Android cleanup receipts must be isolated by lane and attempt")
    debug_cleanup = validation_step(debug_producer, "Upload verification cleanup receipt")
    if (re.findall(r"(?m)^        id: (.*)$", debug_cleanup) != ["verification_cleanup"] or
            re.findall(r"(?m)^          name: (.*)$", debug_cleanup) != ["${{ format('verification-cleanup-desktop-android-{0}-{1}', matrix.lane, github.run_attempt) }}"]):
        fail("verification scope Android debug cleanup receipts must be isolated by lane and attempt")
    join = r"""    if: always() && (github.event_name != 'workflow_dispatch' || inputs.verification_scope == 'full')
    name: Common, desktop, and Android release
    needs: [desktop-android, android-debug-apks, desktop-android-debug]
    runs-on: ubuntu-24.04
    timeout-minutes: 5
    permissions:
      actions: read
      contents: read

    steps:
      - name: Require successful Android verification producers
        env:
          PARLOR_ANDROID_PRODUCER_RESULT: ${{ (needs.desktop-android.result == 'success' && needs.android-debug-apks.result == 'success' && needs.desktop-android-debug.result == 'success') && 'success' || 'failure' }}
        run: test "$PARLOR_ANDROID_PRODUCER_RESULT" = success

      - name: Check out source
        uses: actions/checkout@3d3c42e5aac5ba805825da76410c181273ba90b1 # v7.0.1
        with:
          persist-credentials: false

      - name: Read the latest individual Android job results
        env:
          GH_TOKEN: ${{ github.token }}
        shell: bash
        run: |
          set -euo pipefail
          gh api "repos/$GITHUB_REPOSITORY/actions/runs/$GITHUB_RUN_ID/jobs?filter=latest&per_page=100" \
            >"$RUNNER_TEMP/parlor-android-jobs.json"

      - name: Download same-run Android lane certificates
        uses: actions/download-artifact@9000827ccba6bdab643e8b6fd33ac0654aef8333 # v8.0.2
        with:
          pattern: android-lane-certificate-${{ github.run_id }}-*
          path: ${{ runner.temp }}/parlor-android-lanes
          merge-multiple: false
          digest-mismatch: error

      - name: Require all four exact-source Android certificates
        env:
          PARLOR_ANDROID_PRODUCER_RESULT: ${{ (needs.desktop-android.result == 'success' && needs.android-debug-apks.result == 'success' && needs.desktop-android-debug.result == 'success') && 'success' || 'failure' }}
        run: python3 -B -m scripts.ci.android_release_gate aggregate

      - name: Upload Android aggregate receipt
        uses: actions/upload-artifact@cf430e030ddbb5b0abf93d22962f4752f3646cd9 # v7.0.2
        with:
          name: android-release-aggregate-${{ github.run_id }}-${{ github.run_attempt }}
          if-no-files-found: error
          retention-days: 14
          path: ${{ runner.temp }}/parlor-android-release.json"""
    if (validation_job(text, "android-release").rstrip() != join or
            text.count("uses: actions/download-artifact@") != 7 or
            validation_job(text, "ios-ui-flows").count("uses: actions/download-artifact@") != 1):
        fail("verification scope must retain exactly one Android required check with four source-bound receipts")


def verify_verification_scopes(text: str) -> None:
    """Only closed reviewed diagnostic/follow-up scopes bypass five mandatory full jobs."""
    jobs_text = text.split("\njobs:\n", 1)[-1]
    jobs = re.findall(r"(?m)^  ([A-Za-z_][A-Za-z0-9_-]*):$", jobs_text)
    expected = list(VERIFICATION_JOBS)
    if jobs != expected:
        fail("verification scope contract requires all full lanes and the required Release join")
    verify_android_split(text)
    for name, display in VERIFICATION_JOBS.items():
        if re.findall(r"(?m)^    name: (.*)$", validation_job(text, name)) != [display]:
            fail("verification scope requires the exact reviewed job/check identities")
    if text.count("--android-reader") != 2 or text.count("sudo-proc-exe-v2") != 2:
        fail("verification scope permits the explicit Android reader only in Linux runtime cleanup")
    for name in ("desktop-android", "desktop-linux-arm64", "desktop-windows-x64"):
        block = validation_job(text, name)
        required = (WINDOWS_VERIFICATION_SCOPE if name == "desktop-windows-x64" else
                    LINUX_VERIFICATION_SCOPE if name == "desktop-android" else FULL_VERIFICATION_SCOPE)
        if re.findall(r"(?m)^    if: (.*)$", block) != [required]:
            fail("verification scope must retain full jobs and isolate the Windows-only follow-up")
        if name == "desktop-windows-x64":
            verify_windows_checkout(block)
            verify_windows_distribution_ownership(block)
        elif name == "desktop-android":
            verify_linux_process_probe(block)
    head = text.split("\nconcurrency:", 1)[0]
    for token in ("        default: full\n",
                  "        options: [full, windows-only, linux-process-probe, android-cleanup-only]\n"):
        if token not in head:
            fail("verification scope must default to full with only the reviewed Windows and Linux modes")
    if (re.findall(r"(?m)^      ([a-z_0-9]+):$", head) != [
            "verification_scope", "frozen_source_sha", "approved_probe_control_sha256"] or
            re.search(r"native_selection|native-preflight|native-evidence|native-process-probe|apple_release_runner|"
                      r"profile_release_native|preflight_|approved_l08|approved_normal|PARLOR_NATIVE|native_continuation|"
                      r"native_process_probe|PARLOR_PROTECTION_SELECTION|protection-host-only", text)):
        fail("verification scope must not reintroduce the retired macOS native-continuation diagnostics")
    verify_linux_apple_jobs(text)
    for path in LINUX_APPLE_SCRIPT_LINES:
        verify_linux_apple_script(path, (ROOT / path).read_text(encoding="utf-8"))
    verify_free_ci_dependency_cache(text)
    verify_current_verification_artifacts(text)


def verify_validation(text: str) -> None:
    # Only the Apple-input age identity may enter verification, exclusively through the reviewed
    # Linux setup action (verify_linux_apple_jobs counts every reference).
    if re.search(r"\$\{\{[^}]*\bsecrets\b", re.sub(r"\$\{\{ secrets\.APPLE_LINUX_AGE_IDENTITY \}\}", "", text)):
        fail("main/PR validation workflow must not reference secrets beyond the Apple-input age identity")
    if "main" not in text or "testing" not in text or "release" not in text:
        fail("validation workflow must qualify all protected branches")
    if "productionReleaseAutomationCheck" not in text:
        fail("validation workflow does not enforce release-system tests")
    verify_android_runtime_smoke("production-verification.yml", text)
    verify_android_sdk_provisioning(text)
    desktop_android_job = validation_job(text, "desktop-android")
    if ("fetch-depth: 0" not in desktop_android_job and
            "fetch-depth: ${{ matrix.lane != 'common-and-package' && 1 || 0 }}" not in desktop_android_job):
        fail("validation workflow review-inventory gate requires full Git history")
    runtime = validation_job(text, "ios-kmp")
    native_controls = validation_step(runtime, "Run all KMP iOS simulator runtime tests in x86sim")
    # The Xcode/XCUITest readiness harness (ios-readiness, ios-input-boundaries, protection
    # probes) ran only on macOS hosts and is retired with them; it must not silently return.
    if re.search(r"ios-readiness|ios-input-boundaries|protection-application|native[-_]control|xcodebuild|xcrun",
                 runtime) or "gradle-apple.sh ios_simulator_arm64" not in native_controls:
        fail("ios-kmp must run only the Linux x86sim KMP runtime, never the retired macOS readiness harness")
    for job_id in LINUX_APPLE_LANES:
        if "./gradlew allTests" in validation_job(text, job_id) or "productionAppleStaticAnalysis" in validation_job(text, job_id):
            fail("Apple validation must not duplicate the Linux aggregate or a per-target-disabled Apple aggregate")
    for step, command in (
        ("Inspect unsigned Android release artifact and merged manifest",
         'python3 -B scripts/verification/third_party_notices.py --package "$aab" --json >build/ci-evidence/android-release-notices.json'),
    ):
        if f"          {command}\n" not in validation_step(text, step):
            fail(f"validation workflow lacks packaged-notice verification in {step!r}")
    android_inspection = validation_step(text, "Inspect unsigned Android release artifact and merged manifest")
    for token in (
        'scripts/verification/android_release_artifacts.py --package "$aab"',
        '--bundletool "$tools/bundletool.jar" --dexdump "$ANDROID_HOME/build-tools/36.0.0/dexdump"',
        '>build/ci-evidence/android-release-artifact-inventory.json',
        'trap \'rm -rf "$tools"\' EXIT',
    ):
        if token not in android_inspection:
            fail("validation workflow lacks complete unsigned Android artifact inspection/cleanup")
    verify_verification_scopes(text)


def verify_store_workflow(name: str, text: str) -> None:
    if "workflow_dispatch:" not in text:
        fail(f"{name}: Store mutation must require workflow_dispatch")
    if re.search(r"(?m)^\s{0,4}(push|pull_request):", text):
        fail(f"{name}: Store workflow must never run automatically from push/PR")
    if "cancel-in-progress: false" not in text:
        fail(f"{name}: Store mutation concurrency must not cancel in progress")
    if "environment:" not in text:
        fail(f"{name}: Store jobs must use protected environments")
    if "validation_only" not in text and "publish" not in text and "execute" not in text:
        fail(f"{name}: Store workflow lacks explicit mutation mode")
    if "assert-store-identity-approved" not in text:
        fail(f"{name}: Store workflow does not fail closed on unverified Store identity ownership")
    preflight = text.split("\n  android:", 1)[0]
    if "secrets." in preflight:
        fail(f"{name}: preflight code can access Store credentials before protected-environment approval")
    verify_store_jobs_disabled(name, text)


def verify_store_jobs_disabled(name: str, text: str) -> None:
    """Require an unconditional repository-owned stop on every Store job."""
    lines = text.splitlines()
    try:
        jobs_start = lines.index("jobs:")
    except ValueError:
        fail(f"{name}: Store workflow has no jobs section")

    jobs: dict[str, list[str]] = {}
    current_job: str | None = None
    for line in lines[jobs_start + 1 :]:
        if line and not line[0].isspace():
            if line.startswith("#"):
                continue
            break
        match = re.fullmatch(r"  ([A-Za-z_][A-Za-z0-9_-]*):\s*(?:#.*)?", line)
        if match:
            current_job = match.group(1)
            jobs[current_job] = []
        elif current_job is not None:
            jobs[current_job].append(line)

    if not jobs:
        fail(f"{name}: Store workflow has no reviewable jobs")
    for job, block in jobs.items():
        conditions = [
            line.strip()
            for line in block
            if re.match(r"^ {4}if:", line)
        ]
        if conditions != [DISABLED_STORE_JOB_CONDITION]:
            fail(
                f"{name}: Store job {job!r} must remain repository-disabled with "
                f"{DISABLED_STORE_JOB_CONDITION!r}"
            )


def verify_store_serialization(files: dict[str, str]) -> None:
    android_group = "group: parlor-google-play-production-identity"
    ios_group = "group: parlor-app-store-connect-production-identity"
    for name in STORE_WORKFLOWS:
        text = files[name]
        if text.count(android_group) != 1 or text.count(ios_group) != 1:
            fail(f"{name}: Store jobs do not share the reviewed cross-workflow platform locks")


def verify_promotions(name: str, text: str) -> None:
    forbidden_build_tokens = (
        "./gradlew",
        "gradle ",
        "xcodebuild",
        "bundleRelease",
        "assembleRelease",
        "build_ios_candidate",
        "jarsigner",
        "codesign",
    )
    for token in forbidden_build_tokens:
        if token in text:
            fail(f"{name}: promotion workflow contains build/sign command {token!r}")
    if "fetch-artifact" not in text or "verify-source" not in text:
        fail(f"{name}: promotion does not load provenance and verify source")
    if "candidate_run_id" not in text or "candidate_run_attempt" not in text:
        fail(f"{name}: candidate selection is not exact")
    required_attestation_policy = (
        "gh attestation verify build/release-promotion/candidate-manifest.json",
        "--signer-workflow",
        "--source-digest",
        "--deny-self-hosted-runners",
    )
    for token in required_attestation_policy:
        if token not in text:
            fail(f"{name}: candidate provenance verification lacks {token!r}")
    required_candidate_run_binding = (
        "workflow-run-record",
        "--expected-workflow .github/workflows/testing-candidate.yml",
        "--expected-branch testing",
        "candidate-workflow-run.json",
    )
    for token in required_candidate_run_binding:
        if token not in text:
            fail(f"{name}: candidate evidence is not bound to its exact workflow attempt: {token!r}")


def verify_production(text: str) -> None:
    if "platform:" not in text or not all(value in text for value in ("android", "ios", "both")):
        fail("production workflow lacks explicit android/ios/both selection")
    if "refs/heads/release" not in text:
        fail("production workflow does not enforce the release branch")
    if "production-android" not in text or "production-ios" not in text:
        fail("production platforms do not have independent protected environments")
    if "external-receipt" not in text or "external_run_id" not in text:
        fail("production workflow does not require external-testing evidence")
    required_external_run_binding = (
        "workflow-run-record",
        "--expected-workflow .github/workflows/testing-external-promotion.yml",
        "--expected-branch testing",
        "external_source_sha",
    )
    for token in required_external_run_binding:
        if token not in text:
            fail(f"production workflow does not bind external evidence to its workflow run: {token!r}")
    marker = "gh attestation verify build/release-promotion/external-evidence.json"
    if marker not in text:
        fail("production workflow does not verify canonical external-testing evidence")
    evidence_block = text[text.index(marker) : text.index(marker) + 500]
    if '--source-digest "$external_source_sha"' not in evidence_block:
        fail("production workflow verifies external evidence against the wrong workflow source")
    for token in (
        "validate-external-evidence",
        "external_evidence_b64",
        "--require-platform android",
        "--require-platform ios",
    ):
        if token not in text:
            fail(f"production workflow does not consume canonical external evidence: {token!r}")
    for receipt in ("production-android-receipt.json", "production-ios-receipt.json"):
        marker = f"subject-path: build/release-promotion/{receipt}"
        if marker not in text:
            fail(f"production workflow does not attest {receipt}")


def verify_candidate(text: str) -> None:
    if "group: parlor-store-candidate-claim" not in text:
        fail("candidate workflow does not serialize the claim check/create transaction")
    if "group: parlor-store-candidate-${{ inputs.candidate_sha }}" in text:
        fail("candidate claim lock is incorrectly scoped per SHA and permits build-number races")
    if "refs/heads/testing" not in text:
        fail("candidate workflow does not enforce the testing branch")
    preflight = text[text.index("  preflight:") : text.index("  android:")]
    if "environment: testing-candidate" not in preflight:
        fail("candidate claim is not protected by the testing-candidate environment")
    if "secrets." in preflight:
        fail("candidate control/preflight job must not receive or reference Store secrets")
    verify_android_runtime_smoke("testing-candidate.yml preflight", preflight)
    verify_android_sdk_provisioning(text, "preflight")
    ios = text[text.index("\n  ios:"):]
    if ("bash scripts/apple-linux/build-ios-device-release.sh" in ios and
            "          actool: 'true'\n          gradle-cache-scope: candidate-ios_arm64\n" not in ios):
        fail("candidate iOS build compiles asset catalogs and requires the reviewed Linux actool")
    if "candidate_sha" not in text or "^[0-9a-f]{40}$" not in text:
        fail("candidate workflow does not require an exact full commit SHA")
    if "testing-android" not in text or "testing-ios" not in text:
        fail("candidate platforms do not have independent protected environments")
    if "attest-build-provenance@4d101475d8b20a2381f78447822ac1eab6504dd8" not in text:
        fail("candidate workflow does not create pinned GitHub artifact attestations")
    if "retention-days: 90" not in text:
        fail("candidate evidence retention is shorter than the release policy")
    if "--max-filesize 209715200" not in text:
        fail("candidate bundletool download is not bounded")
    if "--configuration releaseRuntimeClasspath" not in text:
        fail("candidate dependency evidence is not scoped to the Android release runtime")
    if "Retain Android dependency and deep-validation evidence" not in text:
        fail("candidate workflow does not retain Android dependency/validation evidence")
    required_apple_toolchain = (
        "uses: ./.github/actions/linux-apple-setup",
        'test "$(jq -er .xcode_build "$APPLE_INPUTS_DIR/manifest.json")" = '
        '"$(jq -r .toolchains.apple.xcode_build config/release-policy.json)"',
        ".toolchains.apple.minimum_ios_sdk_major",
        "bash scripts/apple-linux/build-ios-device-release.sh build/release-candidate/ios",
        "sudo rm -rf /mnt/apple-linux",
    )
    for token in required_apple_toolchain:
        if token not in text:
            fail(f"candidate workflow does not pin the reviewed Apple toolchain: {token!r}")
    required_recovery = (
        "assert-candidate-claim-exclusive",
        "create-candidate-claim",
        "parlor-candidate-claim-build-",
        "google-check-unique",
        "Reject a reused App Store build number before compiling or signing",
        "fetch-binary-artifact",
        "assert-artifact-prefix-absent",
        "gh attestation verify",
        "android-descriptor-attempt-",
        "ios-descriptor-attempt-",
        "ios-upload-transport-attempt-",
        "android-mutation-intent-attempt-",
        "ios-mutation-intent-attempt-",
        "validate-mutation-intent",
        "--recover-only",
        "Refuse an indeterminate Apple upload instead of sending the IPA twice",
        "validate-apple-upload-transport",
        "--source-digest \"$CANDIDATE_SHA\"",
        "--deny-self-hosted-runners",
    )
    for token in required_recovery:
        if token not in text:
            fail(f"candidate workflow lacks build-once recovery control {token!r}")
    android_checkpoint = text.index("Checkpoint immutable Android artifact descriptor")
    android_intent = text.index("Checkpoint Android Store mutation intent")
    android_store = text.index("Upload once to Google Play internal testing")
    ios_checkpoint = text.index("Checkpoint immutable iOS artifact descriptor")
    ios_intent = text.index("Checkpoint Apple Store mutation intent")
    ios_store = text.index("Upload the exact IPA once")
    ios_transport = text.index("Checkpoint accepted Apple upload transport")
    ios_readback = text.index("Read back internal TestFlight state")
    claim = text.index("Reserve this version/build before either signed binary is created")
    android_unique = text.index("Reject a reused Google Play version before compiling or signing")
    android_build = text.index("Build and sign the only Android Store candidate")
    ios_unique = text.index("Reject a reused App Store build number before compiling or signing")
    ios_build = text.index("Create the only signed iOS archive and exported IPA")
    if not (
        claim < android_build
        and claim < ios_build
        and android_unique < android_build
        and ios_unique < ios_build
        and
        android_checkpoint < android_intent < android_store
        and ios_checkpoint < ios_intent < ios_store < ios_transport < ios_readback
    ):
        fail("candidate durable checkpoints are not ordered before their Store mutations/readback")


def verify_external_receipt_attestations(text: str) -> None:
    for receipt in ("external-android-receipt.json", "external-ios-receipt.json"):
        marker = f"subject-path: build/release-promotion/{receipt}"
        if marker not in text:
            fail(f"external-testing workflow does not attest {receipt}")
    if "Require actual external TestFlight availability" not in text or "available_to_external_testers" not in text:
        fail("external-testing workflow can succeed before the Apple build is externally available")
    for token in (
        "Seal one successful external-testing evidence record",
        "create-external-evidence",
        "parlor-external-evidence-",
        "subject-path: build/release-promotion/external-evidence.json",
    ):
        if token not in text:
            fail(f"external-testing workflow cannot safely aggregate partial rerun receipts: {token!r}")


def verify_policy() -> None:
    policy = json.loads((ROOT / "config" / "release-policy.json").read_text(encoding="utf-8"))
    android = policy["applications"]["android"]
    ios = policy["applications"]["ios"]
    android_identity_pattern = re.compile(r"^[a-z][a-z0-9_]*(?:\.[a-z][a-z0-9_]*)+$")
    apple_identity_pattern = re.compile(r"^[A-Za-z0-9-]+(?:\.[A-Za-z0-9-]+)+$")
    if not android_identity_pattern.fullmatch(str(android["store_application_id"])):
        fail("release policy has an invalid Android Store identity")
    if not apple_identity_pattern.fullmatch(str(ios["store_bundle_id"])):
        fail("release policy has an invalid iOS Store identity")
    managed_device = policy.get("toolchains", {}).get("android_managed_device")
    expected_managed_device = {
        "device": "Pixel 2",
        "api_level": 35,
        "system_image_source": "google",
        "system_image_package": "system-images;android-35;google_apis;x86_64",
        "system_image_revision": "9",
        "abi": "x86_64",
    }
    if managed_device != expected_managed_device:
        fail("release policy does not pin the reviewed Android managed device")
    expected_navigation_device = dict(expected_managed_device, api_level=34,
                                      system_image_package="system-images;android-34;google_apis;x86_64",
                                      system_image_revision="14")
    if policy.get("toolchains", {}).get("android_navigation_device") != expected_navigation_device:
        fail("release policy does not pin the reviewed Android navigation managed device")
    if android["debug_application_id"] == android["store_application_id"]:
        fail("Android Debug identity is not isolated")
    if ios["debug_bundle_id"] == ios["store_bundle_id"]:
        fail("iOS Debug identity is not isolated")
    for platform, application in (("android", android), ("ios", ios)):
        approval = application.get("store_identity_ownership")
        expected_fields = {"status", "reason", "verified_at", "verification_reference"}
        if not isinstance(approval, dict) or set(approval) != expected_fields:
            fail(f"{platform} Store identity ownership approval is malformed")
        if approval["status"] not in {"blocked", "verified"}:
            fail(f"{platform} Store identity ownership status is invalid")
        if approval["status"] == "blocked":
            if not isinstance(approval["reason"], str) or not approval["reason"]:
                fail(f"{platform} blocked Store identity lacks a reason")
            if approval["verified_at"] is not None or approval["verification_reference"] is not None:
                fail(f"{platform} blocked Store identity contains false verification evidence")
        else:
            if approval["reason"] is not None:
                fail(f"{platform} verified Store identity retains a blocking reason")
            if not isinstance(approval["verified_at"], str) or not approval["verified_at"]:
                fail(f"{platform} verified Store identity lacks a timestamp")
            reference = approval["verification_reference"]
            if not isinstance(reference, str) or not reference or len(reference) > 512:
                fail(f"{platform} verified Store identity lacks bounded evidence")
    # Both public Stores currently assign this reverse-DNS identifier to an
    # unrelated application. It may never be approved by changing only a flag.
    if android["store_application_id"] == "com.parlor.app" and android["store_identity_ownership"]["status"] != "blocked":
        fail("known-colliding Android Store identity was marked verified")
    if ios["store_bundle_id"] == "com.parlor.app" and ios["store_identity_ownership"]["status"] != "blocked":
        fail("known-colliding iOS Store identity was marked verified")
    manifest_schema = json.loads((ROOT / "config/candidate-manifest.schema.json").read_text(encoding="utf-8"))
    manifest_applications = manifest_schema["properties"]["applications"]["properties"]
    google_receipt = manifest_schema["$defs"]["googleReceipt"]["allOf"][1]["properties"]
    apple_receipt = manifest_schema["$defs"]["appleReceipt"]["allOf"][1]["properties"]
    if manifest_applications["android_application_id"].get("const") != android["store_application_id"]:
        fail("candidate manifest schema Android identity drifted from release policy")
    if manifest_applications["ios_bundle_id"].get("const") != ios["store_bundle_id"]:
        fail("candidate manifest schema iOS identity drifted from release policy")
    if google_receipt["package_name"].get("const") != android["store_application_id"]:
        fail("candidate manifest Google receipt identity drifted from release policy")
    if apple_receipt["bundle_id"].get("const") != ios["store_bundle_id"]:
        fail("candidate manifest Apple receipt identity drifted from release policy")
    expected_environments = {
        "candidate_control": "testing-candidate",
        "candidate_android": "testing-android",
        "candidate_ios": "testing-ios",
        "external_android": "external-testing-android",
        "external_ios": "external-testing-ios",
        "production_android": "production-android",
        "production_ios": "production-ios",
    }
    if policy.get("github", {}).get("environments") != expected_environments:
        fail("protected release environments differ from the reviewed authorization model")
    apple_toolchain = policy.get("toolchains", {}).get("apple", {})
    if apple_toolchain != {
        "xcode_version": "27.2",
        "xcode_build": "27B52",
        "minimum_ios_sdk_major": 26,
        "deployment_target": "16.0",
    }:
        fail("Apple Store toolchain policy differs from the reviewed Xcode/SDK/deployment contract")
    bundletool = policy["tools"]["bundletool"]
    if not bundletool["url"].startswith("https://github.com/google/bundletool/releases/download/"):
        fail("bundletool URL is not the official release location")
    if not re.fullmatch(r"[0-9a-f]{64}", bundletool["sha256"]):
        fail("bundletool is not pinned by SHA-256")
    expected_platforms = {"linux-amd64", "linux-arm64", "darwin-amd64", "darwin-arm64"}
    for tool in ("actionlint", "shellcheck"):
        artifacts = policy["tools"][tool].get("artifacts", {})
        if set(artifacts) != expected_platforms:
            fail(f"{tool} does not pin every supported CI host architecture")
        for platform, release in artifacts.items():
            owner_path = "rhysd/actionlint" if tool == "actionlint" else "koalaman/shellcheck"
            expected_prefix = f"https://github.com/{owner_path}/releases/download/"
            if not str(release.get("url", "")).startswith(expected_prefix):
                fail(f"{tool} {platform} URL is not an official HTTPS GitHub release")
            if not re.fullmatch(r"[0-9a-f]{64}", str(release.get("sha256", ""))):
                fail(f"{tool} {platform} is not pinned by SHA-256")
    expected_limits = {
        "control_artifact_bytes": 1_048_576,
        "android_artifact_bytes": 536_870_912,
        "ios_artifact_bytes": 2_147_483_648,
        "github_binary_archive_bytes": 2_147_483_648,
        "archive_entry_count": 100_000,
    }
    if policy.get("limits") != expected_limits:
        fail("release artifact safety limits differ from the reviewed policy")


def verify_tool_downloader(script: str) -> None:
    if re.search(r"\|\|\s+return(?:\s|$)", script):
        fail("release-tool download/extraction can lose the failing command status")
    if script.count("return 2") != 3:
        fail("release-tool download/extraction can lose the failing command status")
    for token in (
        "could not download pinned $tool release",
        "pinned $tool release digest mismatch",
        "could not safely extract pinned $tool release",
    ):
        if token not in script:
            fail(f"release-tool downloader is not fail-closed: {token!r}")


def verify_review_inventory_gate(script: str) -> None:
    command = "python3 scripts/generate_review_inventory.py --check"
    if script.count(command) != 1:
        fail("release-system validation does not enforce review-inventory freshness exactly once")


def verify_signing_scripts() -> None:
    build = (ROOT / "scripts" / "release" / "build_ios_candidate.sh").read_text(encoding="utf-8")
    validator_entry = (ROOT / "scripts" / "release" / "validate_ios_artifact.sh").read_text(encoding="utf-8")
    candidate_tool = (ROOT / "scripts" / "release" / "ios_candidate_linux.py").read_text(encoding="utf-8")
    validator = validator_entry + candidate_tool
    store_client = (ROOT / "scripts" / "release" / "store_api.py").read_text(encoding="utf-8")
    release_tool = (ROOT / "scripts" / "release" / "release_tool.py").read_text(encoding="utf-8")
    release_system_validator = (
        ROOT / "scripts" / "release" / "validate_release_system.sh"
    ).read_text(encoding="utf-8")
    verify_tool_downloader(release_system_validator)
    verify_review_inventory_gate(release_system_validator)
    for name, script in (
        ("build_ios_candidate.sh", build),
        (
            "upload_ios_candidate.sh",
            (ROOT / "scripts" / "release" / "upload_ios_candidate.sh").read_text(encoding="utf-8"),
        ),
    ):
        if "assert-store-identity-approved --platform ios" not in script:
            fail(f"{name} can use Apple signing/Store credentials before identity ownership approval")
    cleanup_contract = (
        "cleanup_status=0",
        "could not remove a partial signed iOS output",
        "the candidate app must arrive unsigned",
        "scripts/release/ios_candidate_linux.py\" sign",
        "trap 'cleanup $?' EXIT",
        "trap 'exit 130' INT",
        "trap 'exit 143' TERM",
        'exit "$cleanup_status"',
    )
    for token in cleanup_contract:
        if token not in build:
            fail(f"iOS signing cleanup is not fail-closed: {token!r}")
    for token in (
        "unset PARLOR_APPLE_CERTIFICATE_PASSWORD",
        "unset PARLOR_APPLE_CERTIFICATE_P12_PATH",
        "unset PARLOR_APPLE_PROFILE_PATH",
    ):
        if token not in build:
            fail(f"iOS signing source secret remains visible after signing: {token!r}")
    for token in (
        'password = os.environ.pop("PARLOR_APPLE_CERTIFICATE_PASSWORD")',
        'p12 = Path(os.environ.pop("PARLOR_APPLE_CERTIFICATE_P12_PATH"))',
        'profile = Path(os.environ.pop("PARLOR_APPLE_PROFILE_PATH"))',
        'if not key.startswith(("PARLOR_APPLE_", "APP_STORE_CONNECT_", "API_KEY"))}',
        "os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600",
        "password_file.unlink()",
        "key_path.unlink()",
        '"assert-store-identity-approved",',
        "rehearsal != (team_id == REHEARSAL_TEAM_ID)",
    ):
        if token not in candidate_tool:
            fail(f"iOS signing source secret remains visible to xtool: {token!r}")
    if not validator_entry.rstrip().split("\n")[-9].startswith(
            'exec python3 "$repo_root/scripts/release/ios_candidate_linux.py" validate'):
        fail("iOS artifact validation must exec the independent Linux validator")
    validator_contract = (
        '["toolchains"]["apple"]["xcode_build"]',
        '["minimum_ios_sdk_major"]',
        '["deployment_target"]',
        "DTXcodeBuild",
        "DTSDKName",
        "MinimumOSVersion",
        'expected["xcode_build"]',
        'expected["minimum_ios_sdk_major"]',
        'expected["deployment_target"]',
        "LC_BUILD_VERSION",
        "signed code page hash mismatch",
        "cms_signer_certificate(entries[CSSLOT_SIGNATURESLOT], directories[0], work)",
        "contains an unsealed file",
        'platform != "IOS"',
        "macho_minimum_os_versions",
    )
    for token in validator_contract:
        if token not in validator:
            fail(f"iOS artifact validation lacks the release-toolchain contract: {token!r}")
    for token in (
        "require_internal_candidate_readback",
        "store_sha256_readback",
        "store_bundle_sha256",
        "Google Play reported a SHA-256 that differs from the uploaded candidate",
    ):
        if token not in store_client and token not in release_tool:
            fail(f"Google Play partial-success recovery lacks exact digest evidence: {token!r}")
    if 'urllib.parse.urlencode({"filter[builds]": build_id, "limit": "200"})' not in store_client:
        fail("App Store Connect beta-group readback does not use the supported build filter")
    if '/builds/{quote(build_id)}/betaGroups' in store_client:
        fail("App Store Connect client uses a nonexistent build beta-groups endpoint")
    if '/betaGroups/{quote(group_id)}/relationships/app' not in store_client:
        fail("App Store Connect beta-group validation lacks authoritative app linkage readback")
    for token in (
        "validate_store_eligible_apple_build",
        "APP_STORE_ELIGIBLE",
        "usesNonExemptEncryption",
        'attributes.get("expired") is not False',
    ):
        if token not in store_client:
            fail(f"App Store Connect build eligibility readback is incomplete: {token!r}")
    for name in (
        "upload_ios_candidate.sh",
        "validate_android_artifact.sh",
        "validate_release_system.sh",
    ):
        script = (ROOT / "scripts" / "release" / name).read_text(encoding="utf-8")
        for token in ("trap 'cleanup $?' EXIT", "trap 'exit 130' INT", "trap 'exit 143' TERM"):
            if token not in script:
                fail(f"{name} does not preserve exit/signal status during cleanup: {token!r}")
    upload = (ROOT / "scripts" / "release" / "upload_ios_candidate.sh").read_text(encoding="utf-8")
    if "store_api.py\" apple-upload-build" not in upload or "altool" in upload or "export HOME=" in upload:
        fail("Apple upload must use the App Store Connect Build Uploads API, not a macOS-only transport")
    if 'rm -f "$raw_response"' not in upload:
        fail("Apple upload can retain its raw response after completion")
    for token in (
        '"/buildUploads",',
        '"/buildUploadFiles",',
        'f"/buildUploadFiles/{quote(file_id)}",',
        '"uploaded": True,',
        "validated_upload_operations(reserved.get(\"attributes\", {}), size)",
        "Creating an upload is not idempotent: never retried",
        '"authorization", "host", "content-length"',
        'client.assert_build_absent(app_id, identity["build_number"])',
        "if value == \"FAILED\":",
    ):
        if token not in store_client:
            fail(f"App Store Connect build upload is not fail-closed: {token!r}")


def verify_android_runtime_script() -> None:
    script = (ROOT / "scripts" / "android" / "run_release_managed_device_smoke.sh").read_text(
        encoding="utf-8"
    )
    required = (
        "productionAndroidRuntimeCheck",
        "-Pparlor.androidRuntimeTestVariant=release",
        "productionAndroidNavigationRuntimeCheck",
        "-Pparlor.androidRuntimeTestVariant=debug",
        '"${navigation_command[@]}"',
        "android-navigation-device-supervision.json",
        "--dependency-verification=strict",
        "--no-daemon",
        "--max-workers=2",
        "android.injected.signing.store.file",
        "android.injected.signing.store.password",
        "android.injected.signing.key.alias",
        "android.injected.signing.key.password",
        "trap 'cleanup $?' EXIT",
        "trap 'exit 130' INT",
        "trap 'exit 143' TERM",
        '"$repo_root/gradlew" --stop',
    )
    for token in required:
        if token not in script:
            fail(f"Android managed-device runner is missing {token!r}")
    if script.count("    --isolated-avd \\\n") != 2:
        fail("Both Linux managed-device invocations must isolate and retire their own completed AVD data")
    for production_secret in (
        "PARLOR_ANDROID_KEYSTORE_PATH",
        "PARLOR_ANDROID_KEYSTORE_PASSWORD",
        "PARLOR_ANDROID_KEY_ALIAS",
        "PARLOR_ANDROID_KEY_PASSWORD",
    ):
        if production_secret in script:
            fail("Android managed-device runner must not consume production signing material")


def verify_github_distribution(text: str) -> None:
    """Separate protected GitHub channel; never a back door into Store delivery."""
    jobs = re.findall(r"(?m)^  ([a-z][a-z-]*):\n    name:", text)
    if jobs != ["preflight", "build", "seal", "publish"]:
        fail("GitHub distribution requires exactly its four reviewed jobs")
    for token in (
        "branches: [feat/last-light]", "tags: ['github-v*-b*']",
        "default: rehearsal", "options: [rehearsal, candidate, publish]",
        "  group: github-distribution\n  cancel-in-progress: false",
    ):
        if text.count(token) != 1:
            fail(f"GitHub distribution trigger/serialization policy differs: {token}")
    if text.count("contents: write") != 1 or "secrets: inherit" in text or "actions: write" in text:
        fail("GitHub distribution permissions are excessive")
    if "overwrite: true" in text or "continue-on-error" in text or "workflow_run:" in text or "pull_request:" in text:
        fail("GitHub distribution cannot overwrite custody or trust pull-request/run triggers")
    for name in jobs:
        job = validation_job(text, name)
        if "timeout-minutes:" not in job or "persist-credentials: false" not in job or "fetch-depth: 0" not in job:
            fail("GitHub distribution jobs need bounded clean-source checkouts")
        if name != "publish" and "contents: write" in job:
            fail("GitHub distribution allows publication authority only in the publish job")
    preflight = validation_job(text, "preflight")
    if "scripts/release/workflow_contract.py" not in preflight or "scripts.release.tests.test_github_distribution" not in preflight:
        fail("GitHub distribution must test release tools before any native build")
    build = validation_job(text, "build")
    required = (
        "    needs: preflight\n", "    if: needs.preflight.outputs.mode != 'publish'\n",
        "      fail-fast: false\n", "      PYTHONPATH: ${{ github.workspace }}\n",
        "    environment: ${{ needs.preflight.outputs.mode == 'candidate' && matrix.environment || 'github-rehearsal' }}\n",
        "GH_DIST_APPROVED_SHA: ${{ vars.GH_DIST_APPROVED_SHA }}", "GH_DIST_ACCEPTANCE_SHA: ${{ vars.GH_DIST_ACCEPTANCE_SHA }}",
        "GH_DIST_ACCEPTANCE_REFERENCE: ${{ vars.GH_DIST_ACCEPTANCE_REFERENCE }}",
        "distribution: temurin", "java-version: '21'", "check-latest: false",
        "gradle_oci_cache.sh restore linux-x64",
        "assert_new(os.environ['GH_DIST_PLATFORM'])", "build(os.environ['GH_DIST_PLATFORM'])",
        "freeze(os.environ['GH_DIST_PLATFORM'], False)", "subject-path: build/github-distribution/frozen/*",
        "          path: build/github-distribution/frozen/*\n", "overwrite: false", "if-no-files-found: error",
        "if: always() && needs.preflight.outputs.mode == 'candidate'",
        "cleanup_candidate(os.environ['GH_DIST_PLATFORM'])",
    )
    for token in required:
        if token not in build:
            fail(f"GitHub distribution build/sign/freeze policy lacks {token!r}")
    variants = re.findall(r"(?m)^          - platform: (.+)\n            runner: (.+)\n            environment: (.+)$", build)
    # macOS apps are assembled, signed and notarized on ubuntu-24.04 (scripts/release/macos_desktop_linux.py).
    if variants != [("android", "ubuntu-24.04", "github-sign-android"), ("macos-arm64", "ubuntu-24.04", "github-sign-macos"),
                    ("macos-x64", "ubuntu-24.04", "github-sign-macos"), ("windows-x64", "windows-2025", "github-sign-windows"),
                    ("linux-x64", "ubuntu-24.04", "github-sign-linux")]:
        fail("GitHub distribution native matrix or signing scope differs")
    signing = (
        ("Sign Android candidate without Store upload", "matrix.platform == 'android'", "ANDROID"),
        ("Sign notarize and validate macOS candidate", "startsWith(matrix.platform, 'macos-')", "MACOS"),
        ("Sign timestamp and validate Windows candidate", "matrix.platform == 'windows-x64'", "WINDOWS"),
    )
    signing_blocks = []
    for name, condition, family in signing:
        block = validation_step(build, name)
        if re.findall(r"(?m)^        if: (.*)$", block) != ["needs.preflight.outputs.mode == 'candidate' && " + condition]:
            fail("GitHub distribution must scope signing credentials to the protected candidate and platform")
        if f"secrets.GH_DIST_{family}_" not in block or "from scripts.release.sign_distribution import sign" not in block:
            fail("GitHub distribution signing step is incomplete")
        signing_blocks.append(block)
    remainder = text
    for block in signing_blocks:
        remainder = remainder.replace(block, "")
    if "secrets." in remainder:
        fail("GitHub distribution secrets cannot reach build, rehearsal, seal, or publication")
    sequence = ["Refuse rebuilding an already frozen platform", "Build test and inspect unsigned release packages",
                *[item[0] for item in signing], "Validate Linux candidate provenance", "Freeze exact inspected platform bytes",
                "Attest platform artifact and descriptor", "Upload immutable platform candidate", "Retire scoped signing and unsigned outputs"]
    positions = [build.index(f"- name: {name}\n") for name in sequence]
    if positions != sorted(positions):
        fail("GitHub distribution signing/freeze/custody order differs")
    seal = validation_job(text, "seal")
    for token in ("needs: [preflight, build]", "if: needs.preflight.outputs.mode != 'publish'",
                  "python3 -m scripts.release.github_distribution seal", "subject-path: build/github-distribution/bundle/*",
                  "path: build/github-distribution/bundle/*", "overwrite: false", "if-no-files-found: error"):
        if token not in seal:
            fail("GitHub distribution must seal and attest all successfully built platforms")
    publication = validation_job(text, "publish")
    for token in ("needs: preflight", "if: needs.preflight.outputs.mode == 'publish'", "environment: github-publish",
                  "contents: write", "attestations: read", "GH_DIST_APPROVED_SHA: ${{ vars.GH_DIST_APPROVED_SHA }}",
                  "GH_DIST_ACCEPTANCE_SHA: ${{ vars.GH_DIST_ACCEPTANCE_SHA }}", "GH_DIST_ANDROID_CERT_SHA256:",
                  "GH_DIST_MACOS_CERT_SHA256:", "GH_DIST_MACOS_TEAM_ID:", "GH_DIST_WINDOWS_CERT_SHA256:",
                  'python3 -m scripts.release.github_distribution publish --candidate "$GH_DIST_CANDIDATE_RUN"'):
        if token not in publication:
            fail("GitHub distribution publication must consume an approved frozen signed candidate")
    if any(word in publication for word in ("gradlew", "setup-java", "notarytool", "rcodesign", "signtool", "desktop_package", "sign_distribution")):
        fail("GitHub distribution publication cannot rebuild or re-sign")


def verify_public_testing(text: str) -> None:
    """The owner's opt-in testing channel must never become a signed-release fallback."""
    verify_common("github-test-release.yml", text)
    required = (
        "name: GitHub public testing", "on:\n  workflow_dispatch:", "default: build", "options: [build, publish]",
        "acknowledge_test_limits:", "default: false", "group: github-distribution", "cancel-in-progress: false",
        "permissions:\n  contents: read\n", "GH_TEST_INPUT_MODE: ${{ inputs.mode }}",
        "GH_TEST_INPUT_RUN: ${{ inputs.test_run }}", "GH_TEST_PUBLISH_ACK: ${{ inputs.acknowledge_test_limits }}",
    )
    for token in required:
        if token not in text:
            fail(f"Public testing workflow lacks {token!r}")
    if (re.search(r"(?m)^  (pull_request|pull_request_target|workflow_run|schedule):", text)
            or re.search(r"\bsecrets\b", text) or "write-all" in text or "overwrite: true" in text):
        fail("Public testing must be explicit, credential-free and immutable")
    pushes = re.findall(r"(?m)^  push:\n(?:    .*\n)*", text)
    if pushes != ["  push:\n    branches: [feat/last-light]\n    paths: [.github/workflows/github-test-release.yml]\n"]:
        fail("Only the narrow read-only feature-branch registration push is allowed")
    jobs = set(re.findall(r"(?m)^  ([a-z][a-z-]+):\n", text.split("\njobs:\n", 1)[1]))
    if jobs != {"register", "preflight", "build", "seal", "publish"}:
        fail("Unexpected public testing jobs")
    registration = """    name: Register testing workflow without builds or publication
    if: github.event_name == 'push'
    runs-on: ubuntu-24.04
    timeout-minutes: 2
    permissions: {}
    steps:
      - name: Register without repository access
        run: echo 'Registration only; use an explicit workflow dispatch.'"""
    if validation_job(text, "register").strip() != registration.strip():
        fail("Workflow registration must not check out code, build, publish or grant repository permissions")
    expected_permissions = {
        "preflight": {"contents": "read", "actions": "read"},
        "build": {"contents": "read", "actions": "read", "packages": "read", "id-token": "write", "attestations": "write"},
        "seal": {"contents": "read", "actions": "read", "id-token": "write", "attestations": "write"},
        "publish": {"contents": "write", "actions": "read", "attestations": "read"},
    }
    for name, expected in expected_permissions.items():
        job = validation_job(text, name)
        permissions = re.findall(r"(?m)^    permissions:\n((?:      [a-z-]+: [^\n]+\n)+)", job)
        actual = re.findall(r"(?m)^      ([a-z-]+): (.*)$", permissions[0]) if len(permissions) == 1 else []
        if len(actual) != len(expected) or dict(actual) != expected:
            fail("Public testing may grant release writes only to its dedicated publisher")
        if "timeout-minutes:" not in job or "fetch-depth: 0" not in job or "persist-credentials: false" not in job:
            fail("Public testing requires bounded exact-source, credential-free checkouts")
    preflight = validation_job(text, "preflight")
    for token in ("if: github.event_name == 'workflow_dispatch'",
                  "scripts.release.tests.test_github_test_release", "scripts.release.tests.test_android_test_package",
                  "scripts.release.tests.test_test_release_workflow", "python3 scripts/release/workflow_contract.py",
                  "python3 -m scripts.release.github_test_release preflight"):
        if token not in preflight:
            fail("Public testing must validate its source/operation and adversarial contracts before builds")
    build = validation_job(text, "build")
    matrix = re.findall(r"- platform: ([a-z0-9-]+)\n            runner: ([a-z0-9.-]+)", build)
    if matrix != [("android", "ubuntu-24.04"), ("macos-arm64", "ubuntu-24.04"), ("macos-x64", "ubuntu-24.04"),
                  ("windows-x64", "windows-2025"), ("linux-x64", "ubuntu-24.04")]:
        fail("Public testing needs every native platform on its reviewed host")
    for token in ("needs: preflight", "if: needs.preflight.outputs.mode == 'build'", "fail-fast: false",
                  "distribution: temurin", "java-version: '21'", "check-latest: false",
                  "gradle_oci_cache.sh restore linux-x64",
                  "      PYTHONPATH: ${{ github.workspace }}\n",
                  "assert_new(os.environ['GH_TEST_PLATFORM'])", "build(os.environ['GH_TEST_PLATFORM'])",
                  "subject-path: build/github-test-release/frozen/*", "path: build/github-test-release/frozen/*",
                  "if-no-files-found: error", "overwrite: false", "test -c /dev/kvm",
                  "system-images;android-35;google_apis;x86_64", "core.longpaths"):
        if token not in build:
            fail(f"Public testing build policy lacks {token!r}")
    ordered = ("Refuse rebuilding frozen test artifacts", "Build inspect and freeze test installers",
               "Attest test artifact and descriptor", "Upload frozen test artifact")
    positions = [build.find("- name: " + name) for name in ordered]
    if min(positions) < 0 or positions != sorted(positions):
        fail("Public testing must build once, inspect, freeze, attest, then upload")
    seal = validation_job(text, "seal")
    for token in ("name: Seal public test bundle", "needs: [preflight, build]", "if: needs.preflight.outputs.mode == 'build'",
                  "python3 -m scripts.release.github_test_release seal", "subject-path: build/github-test-release/bundle/*",
                  "path: build/github-test-release/bundle/*", "if-no-files-found: error", "overwrite: false"):
        if token not in seal:
            fail("Public testing must seal and attest every platform before publication")
    publication = validation_job(text, "publish")
    for token in ("needs: preflight", "if: needs.preflight.outputs.mode == 'publish'",
                  'python3 -m scripts.release.github_test_release publish --run "$GH_TEST_INPUT_RUN"'):
        if token not in publication:
            fail("Public testing publication must consume the explicitly selected frozen bundle")
    if any(word in publication for word in ("gradlew", "setup-java", "notarytool", "rcodesign", "signtool", "desktop_package", "sign_distribution")):
        fail("Public testing publication cannot rebuild, re-sign or call a production signer")


def main() -> int:
    files = load_files()
    verify_policy()
    verify_signing_scripts()
    verify_android_runtime_script()
    for name, text in files.items():
        verify_common(name, text)
    verify_validation(files["production-verification.yml"])
    verify_installed_app_suite(files["installed-app-suite.yml"])
    verify_ui_screens_preview(files["ui-screens-preview.yml"])
    if hashlib.sha256(files["android-runtime-benchmark.yml"].encode("utf-8")).hexdigest() != ANDROID_RUNTIME_BENCHMARK_SHA256:
        fail("Android runtime benchmark must retain the reviewed read-only benchmark workflow")
    for name in STORE_WORKFLOWS:
        verify_store_workflow(name, files[name])
    verify_store_serialization(files)
    for name in PROMOTION_WORKFLOWS:
        verify_promotions(name, files[name])
    verify_candidate(files["testing-candidate.yml"])
    verify_external_receipt_attestations(files["testing-external-promotion.yml"])
    verify_production(files["production-promotion.yml"])
    verify_github_distribution(files["github-distribution.yml"])
    verify_public_testing(files["github-test-release.yml"])
    for name in APPLE_LINUX_WORKFLOWS:
        verify_apple_linux_workflow(name, files[name])
    setup_action = APPLE_LINUX_SETUP_ACTION.read_text(encoding="utf-8")
    verify_apple_linux_setup_action(setup_action)
    verify_darwinkit_pins(files=files, setup_action=setup_action)
    verify_no_archived_ios_linux({**files, "linux-apple-setup/action.yml": setup_action,
                                  **{f"scripts/apple-linux/{path.name}": path.read_text(encoding="utf-8")
                                     for path in sorted((ROOT / "scripts/apple-linux").iterdir()) if path.is_file()}})
    print("release workflow contract: PASS")
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except RuntimeError as error:
        print(f"release workflow contract: FAIL: {error}", file=sys.stderr)
        raise SystemExit(2)
