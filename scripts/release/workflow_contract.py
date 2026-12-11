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
    "apple-linux-ios.yml",
    "apple-linux-inputs.yml",
}
# Exact reviewed hosted labs. Changed privileges, runners, triggers or uploads fail closed.
ANDROID_RUNTIME_BENCHMARK_SHA256 = "cbdf379a8192d6b8ee8dbb3305fbf5ab61238c378fe1e07cd052271a3429784a"
INSTALLED_APP_SUITE_SHA256 = "9c45ea35dbdff5506a54f0cc24d34b72c1c2071785a4c443e95c905eff794c57"
STORE_WORKFLOWS = {"testing-candidate.yml", "testing-external-promotion.yml", "production-promotion.yml"}
PROMOTION_WORKFLOWS = {"testing-external-promotion.yml", "production-promotion.yml"}
# Apple on Linux (ubuntu-24.04, xtool + kotlin-linux-apple + x86sim). Structural rather than byte-exact
# while the lanes replace the macOS jobs: runner, trigger, privilege, secret, dependency and upload drift
# all fail closed.
APPLE_LINUX_WORKFLOWS = {"apple-linux-ios.yml", "apple-linux-inputs.yml"}
APPLE_LINUX_SETUP_ACTION = ROOT / ".github" / "actions" / "linux-apple-setup" / "action.yml"
APPLE_LINUX_RUNNER = "ubuntu-24.04"
APPLE_LINUX_SECRET = "APPLE_LINUX_AGE_IDENTITY"
APPLE_LINUX_EXTRA_ACTIONS = {
    "actions/download-artifact@d3f86a106a0bac45b974a628896c90dbdf5c8093",
    "actions/setup-python@a26af69be951a213d495a4c3e4e4022e16d87065",
}
APPLE_LINUX_LOCAL_ACTIONS = {"./.github/actions/linux-apple-setup", "./ui-client"}
# Sources checked out at exact commits; only the owner's ios-linux and ui-test-actions organizations.
APPLE_LINUX_CHECKOUT_OWNERS = ("ios-linux/", "ui-test-actions/")
FREE_APPLE_RELEASE_RUNNER = "${{ inputs.apple_release_runner == 'intel' && 'macos-15-intel' || 'macos-15' }}"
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
ANDROID_MANAGED_LANE = "matrix.lane == 'managed-release' || matrix.lane == 'managed-navigation' || inputs.verification_scope == 'android-cleanup-only'"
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
IOS_VERIFICATION_SCOPE = ("github.event_name != 'workflow_dispatch' || "
                          "(inputs.verification_scope != 'windows-only' && inputs.verification_scope != 'linux-process-probe'"
                          " && inputs.verification_scope != 'android-cleanup-only'"
                          " && inputs.verification_scope != 'ios-protection-probe'"
                          " && inputs.verification_scope != 'darwin-host-capability')")
NATIVE_VERIFICATION_SCOPE = ("github.event_name == 'workflow_dispatch' && "
                             "(inputs.verification_scope == 'native-preflight' || inputs.verification_scope == 'native-evidence')")
PROCESS_PROBE_SCOPE = "github.event_name == 'workflow_dispatch' && inputs.verification_scope == 'native-process-probe'"
PROTECTION_PROBE_SCOPE = "github.event_name == 'workflow_dispatch' && inputs.verification_scope == 'ios-protection-probe'"
VERIFICATION_JOBS = {
    "desktop-android": "Android verification (${{ matrix.lane }})",
    "android-release": "Common, desktop, and Android release",
    "desktop-linux-arm64": "Desktop strict verification (Linux arm64)",
    "desktop-macos-x64": "Desktop and Kotlin Native strict verification (macOS x64)",
    "desktop-windows-x64": "Desktop, Kotlin Native, and Android resources strict verification (Windows x64)",
    "ios-kmp": "KMP iOS simulator runtime (arm64)",
    "ios": "iOS Swift host acceptance (arm64)",
    "ios-runtime": "iOS simulator runtime and Swift host",
    "ios-release-simulator": "iOS Release simulator and Swift wrapper",
    "ios-release-device": "iOS Release device arm64",
    "ios-release-x64": "iOS Release simulator x64",
    "ios-release": "iOS release frameworks and Swift wrapper",
    "ios-protection-probe": "iOS strict protection diagnostic",
    "darwin-host-capability": "Darwin native host capability (${{ matrix.architecture }})",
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
            "actions/download-artifact@d3f86a106a0bac45b974a628896c90dbdf5c8093",
            "actions/setup-python@a26af69be951a213d495a4c3e4e4022e16d87065",
        })
        apple_linux_action = name in APPLE_LINUX_WORKFLOWS and reference in APPLE_LINUX_EXTRA_ACTIONS
        if (action not in ALLOWED_ACTIONS and not android_receipt_download and not installed_lab_action
                and not apple_linux_action):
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
        if not repository.group(1).startswith(APPLE_LINUX_CHECKOUT_OWNERS):
            fail(f"{name}: checkout of {repository.group(1)!r} is outside ios-linux/* and ui-test-actions/*")
        ref = re.search(r"^\s+ref:\s*([0-9a-f]{40})(?:\s+#.*)?$", step, re.MULTILINE)
        if ref is None:
            fail(f"{name}: checkout of {repository.group(1)} is not pinned to a full commit SHA")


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
    for token in required:
        if token not in text:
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
          packages=("platforms;android-36" "build-tools;36.0.0" "emulator")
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
            "platforms;android-36" \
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
    if job == "desktop-android":
        custody.append(prefix + "-hosted-disk.json")
    custody.append(prefix + "-stop-*.json")
    if job == "desktop-macos-x64":
        custody.append(prefix + "-network.json")
    if job == "desktop-android":
        paths = ["build/ci-evidence/", "**/build/reports/detekt/"] + reports + custody + [
            "**/build/reports/androidTests/managedDevice/",
            "**/build/outputs/androidTest-results/managedDevice/",
            "**/build/reports/lint-results-*",
            "composeApp/build/reports/lint-repository-inputs-*.json",
            "composeApp/build/outputs/mapping/release/",
            "composeApp/build/outputs/bundle/release/*.aab",
        ]
    elif job in {"desktop-linux-arm64", "desktop-macos-x64", "desktop-windows-x64"}:
        paths = reports + custody
    elif job in {"ios-kmp", "ios"}:
        paths = ["build/ci-evidence/"] + reports + custody + [
            prefix + "-apple-*-ownership.json", prefix + "-apple-ui-simulator-*.json"]
    elif job == "ios-release-simulator":
        paths = ["build/ci-evidence/",
                 "build/xcode-derived-data/Build/Products/Release-iphonesimulator/Parlor.app.dSYM/",
                 "**/build/reports/detekt/"] + custody + [prefix + "-apple-*-ownership.json"]
    elif job in {"ios-release-device", "ios-release-x64"}:
        paths = ["build/ci-evidence/", "**/build/reports/detekt/"] + custody + [prefix + "-apple-*-ownership.json"]
    else:
        fail("Unknown current verification artifact job")
    # These trees remain immutable Git evidence, not outputs of this invocation.
    return paths + ["!remediation-runs/**", "!docs/archives/**"]


def verify_current_verification_artifacts(text: str) -> None:
    uploads = {
        "desktop-android": ("Upload verification reports, mappings, and unsigned AAB", ANDROID_EVIDENCE_NAME),
        "desktop-linux-arm64": ("Upload Desktop verification descriptors", "desktop-verification-${{ github.job }}"),
        "desktop-macos-x64": ("Upload Desktop verification descriptors", "desktop-verification-${{ github.job }}"),
        "desktop-windows-x64": ("Upload Desktop verification descriptors", "desktop-verification-${{ github.job }}"),
        "ios-kmp": ("Upload Apple runtime verification evidence", "ios-runtime-verification"),
        "ios": ("Upload Apple Swift verification evidence", "ios-swift-verification"),
        "ios-release-simulator": ("Upload Apple release verification evidence", "ios-release-verification"),
        "ios-release-device": ("Upload IosArm64 release verification evidence", "ios-release-device-verification"),
        "ios-release-x64": ("Upload IosX64 release verification evidence", "ios-release-x64-verification"),
    }
    for job, (name, artifact_name) in uploads.items():
        block = validation_step(validation_job(text, job), name)
        condition = (ANDROID_RUNTIME_FINALIZER if job == "desktop-android" else
                     FULL_VERIFICATION_FINALIZER if job.startswith("ios") else "always()")
        if (re.findall(r"(?m)^        ([^\s:#][^\s:]*):(?: (.*))?$", block) != [
                ("id", "verification_artifact"), ("if", condition),
                ("uses", "actions/upload-artifact@cf430e030ddbb5b0abf93d22962f4752f3646cd9 # v7.0.2"), ("with", "")] or
                re.findall(r"(?m)^          ([^\s:#][^\s:]*):(?: (.*))?$", block) != [
                    ("name", artifact_name), ("if-no-files-found", "warn"), ("retention-days", "14"), ("path", "|")] or
                re.findall(r"(?m)^            (\S.*)$", block) != current_verification_artifact_paths(job)):
            fail("current verification artifact must retain exact current reports/custody and only historical exclusions")


def verify_owned_ios_app_launch(text: str) -> None:
    prepare_name = "Claim apple-ui native resource ownership"
    launch_name = "Launch Swift host and Compose root on iOS Simulator"
    finish_name = "Stop Gradle after apple-ui and retire owned Apple resources"
    prepare = validation_step(text, prepare_name)
    launch = validation_step(text, launch_name)
    finish = validation_step(text, finish_name)
    helper = "/usr/bin/python3 -B -m scripts.ci.apple_verification_hygiene"
    for block, required in (
        (prepare, ("        id: apple_ui_prepare\n", f"        run: {helper} prepare apple-ui\n")),
        (launch, (
            "        id: apple_ui_run\n",
            '          simulator_udid="$(' + helper + ' create-simulator apple-ui)"\n',
            "          test ! -e build/ci-evidence/ios-ui-tests.xcresult\n",
            "-parallel-testing-enabled NO",
            "-maximum-concurrent-test-simulator-destinations 1",
            "-derivedDataPath build/xcode-derived-data",
        )),
        (finish, (
            "        id: apple_ui_finish\n",
            "          PARLOR_APPLE_PREPARE_OUTCOME: ${{ steps.apple_ui_prepare.outcome }}\n",
            "          PARLOR_APPLE_RUN_OUTCOME: ${{ steps.apple_ui_run.outcome }}\n",
            f"        run: {helper} finish apple-ui\n",
        )),
    ):
        for token in required:
            if token not in block:
                fail(f"validation workflow owned iOS app-launch lifecycle lacks {token!r}")
    if re.findall(r"(?m)^        if: (.*)$", finish) != [FULL_VERIFICATION_FINALIZER]:
        fail("validation workflow owned iOS app-launch finalizer must always run in full verification")
    if text.index(f"- name: {prepare_name}\n") >= text.index(f"- name: {launch_name}\n"):
        fail("validation workflow must claim iOS app-launch ownership before launch")
    next_step = text.split(f"\n      - name: {launch_name}\n", 1)[1].split("\n      - ", 1)[1]
    if not next_step.startswith(f"name: {finish_name}\n"):
        fail("validation workflow must finalize owned iOS resources immediately after app-launch")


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
          PARLOR_WINDOWS_NATIVE_SELECTION: ${{ inputs.native_selection }}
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
            if ($env:PARLOR_WINDOWS_NATIVE_SELECTION -cnotin @("", "paired")) { throw "Windows-only dispatch cannot select native evidence" }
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


HOSTED_CAPACITY_SCRIPT_SHA256 = 'c5a074d0719d058d9df02fe3731b1642123949ef8377ad24540c77857b4b6abf'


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


def verify_macos_network_evidence(job: str) -> None:
    name = "Collect failure-only macOS network evidence"
    expected = """        if: failure() && steps.macos_x64_verification.outcome == 'failure'
        timeout-minutes: 1
        env:
          PARLOR_FAILED_STEP_OUTCOME: ${{ steps.macos_x64_verification.outcome }}
        run: python3 -B scripts/ci/macos_network_evidence.py"""
    if validation_step(job, name).strip("\n") != expected:
        fail("macOS DNS evidence must be bounded and strictly after the failed original step, without retries")
    original = "Resolve and test the macOS x64 host-selected graphs"
    expected_original = """        id: macos_x64_verification
        shell: bash
        run: ./gradlew productionDesktopCheck :composeApp:downloadKotlinNativeDistribution --dependency-verification=strict --no-daemon --stacktrace --console=plain"""
    if validation_step(job, original).strip("\n") != expected_original:
        fail("macOS DNS observation must retain the original strict single Gradle execution")
    order = (original, name, "Stop Gradle after macos-x64", "Upload Desktop verification descriptors",
             "Clean only attested verification outputs")
    expected_steps = ["Check out source", "Set up JDK 21", "Restore reviewed Gradle dependencies",
                      "Claim fresh verification output ownership", "Require the macOS x64 host", *order,
                      "Upload verification cleanup receipt", "Save dependencies from trusted main only"]
    if re.findall(r"(?m)^      - name: (.*)$", job) != expected_steps:
        fail("macOS DNS evidence must retain exact original gates/order, with no extra steps or retries")
    upload = validation_step(job, order[-2])
    receipt = "${{ runner.temp }}/parlor-verification-${{ github.run_id }}-${{ github.run_attempt }}-${{ github.job }}-network.json"
    if upload.count(receipt) != 1:
        fail("macOS DNS evidence must remain in the existing source/run/job-bound artifact")


def verify_android_resume_process(job: str) -> None:
    """Keep the complete acceptance against APKs built by the isolated restart lane."""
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
    if validation_step(job, name).strip("\n") != expected.strip("\n"):
        fail("Android process acceptance requires the exact full-only owned runtime and retained receipts")
    build = "Build Android Debug app and instrumentation APKs for restart"
    expected_build = r"""        if: """ + ANDROID_RESTART_LANE + r"""
        shell: bash
        run: |
          set -euo pipefail
          ./gradlew :composeApp:assembleDebug :composeApp:assembleDebugAndroidTest \
            -Pparlor.androidRuntimeTestVariant=debug --dependency-verification=strict \
            --no-daemon --max-workers=2 --console=plain
          ./gradlew --stop"""
    if validation_step(job, build).strip("\n") != expected_build:
        fail("Android process acceptance requires a fresh strict app and instrumentation pair")
    order = (build, name,
             "Upload verification reports, mappings, and unsigned AAB", "Clean only attested verification outputs")
    positions = [job.index("- name: " + step + "\n") for step in order]
    if positions != sorted(positions):
        fail("Android process acceptance must use its isolated APK pair before evidence upload")
    upload = validation_step(job, order[-2])
    if upload.count("            build/ci-evidence/\n") != 1:
        fail("Android process acceptance logs and both runtime/cleanup receipts must remain uploaded")


def verify_linux_process_probe(job: str) -> None:
    """Closed probe/managed-cleanup paths; full qualification keeps its complete gates."""
    verify_hosted_linux_capacity(job)
    verify_android_resume_process(job)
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
    expected = ["Check out source", "Set up JDK 21", "Reclaim unused standard Linux runner toolchains", "Restore reviewed Gradle dependencies", probe[0], admission, prerequisite, "Claim fresh verification output ownership",
                full[0], full[1], full[2], final[0], full[3], final[1],
                "Build Android Debug app and instrumentation APKs for restart",
                "Verify Android saved-session removal across process restart", full[4], *final[2:],
                "Bind Android lane reports and cleanup to source", "Upload Android lane certificate", *probe[1:]]
    if (re.findall(r"(?m)^      - name: (.*)$", job) != expected + ["Save dependencies from trusted main only"] or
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
                      "          PARLOR_ANDROID_SUITE: ${{ matrix.lane == 'managed-release' && 'release-only' || matrix.lane == 'managed-navigation' && 'navigation-only' || 'all' }}\n"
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


def verify_split_apple_scopes(text: str) -> None:
    """Isolated ARM64 runtime/Swift and Release jobs retain all owned cycles."""
    ownership = "Claim fresh verification output ownership"
    source = "Record Xcode toolchain and exact source"
    manifests = "Validate iOS plist and privacy manifest"
    wrapper_run = "Build unsigned Swift Release wrapper"
    swift_run = "Launch Swift host and Compose root on iOS Simulator"
    shared_end = ["Clean only attested verification outputs", "Upload verification cleanup receipt"]
    native_steps = ["Start focused native job clock", "Check out source", "Validate verification scope", "Set up JDK 21",
                    "Run focused native continuation", "Upload focused native evidence",
                    "Verify focused native cleanup and uploaded custody", "Upload native continuation cleanup receipt",
                    "Observe hosted native processes without an app build", "Upload bounded process-probe evidence",
                    "Verify process-probe cleanup and uploaded custody", "Upload process-probe cleanup receipt"]
    prefix = "${{ runner.temp }}/parlor-verification-${{ github.run_id }}-${{ github.run_attempt }}-${{ github.job }}"
    for job_id, cycles, upload in (
        ("ios-kmp", [("apple-aggregate", "Run all KMP iOS simulator runtime tests")],
         "Upload Apple runtime verification evidence"),
        ("ios", [("apple-ui", swift_run)], "Upload Apple Swift verification evidence"),
        ("ios-release-simulator", [("apple-wrapper", wrapper_run)],
         "Upload Apple release verification evidence"),
        ("ios-release-device", [("apple-aggregate", "Link optimized IosArm64 Release framework"),
                                ("apple-static-analysis", "Run complete Apple static analysis")],
         "Upload IosArm64 release verification evidence"),
        ("ios-release-x64", [("apple-aggregate", "Link optimized IosX64 Release framework")],
         "Upload IosX64 release verification evidence"),
    ):
        job = validation_job(text, job_id)
        header = job.split("\n    steps:\n", 1)[0]
        is_release = job_id.startswith("ios-release-")
        if (re.findall(r"(?m)^    runs-on: (.*)$", header) != [FREE_APPLE_RELEASE_RUNNER if is_release else "macos-15"] or
                re.search(r"(?m)^    (needs|strategy):", header) or
                re.findall(r"(?m)^      DEVELOPER_DIR: (.*)$", header) != ["/Applications/Xcode_26.3.app/Contents/Developer"]):
            fail("verification scope Apple jobs require independent pinned macOS runners, not a dependency or matrix")
        if job_id != "ios" and (
                re.findall(r"(?m)^    if: (.*)$", header) != [FULL_VERIFICATION_SCOPE] or
                re.findall(r"(?m)^    timeout-minutes: (.*)$", header) != ["180" if is_release else "120"] or "permissions:" in header):
            fail("verification scope Apple release job must be full-only, bounded and inherit read-only contents permission")
        verify_verification_jdk(job)
        checkout = validation_step(job, "Check out source")
        depth = ("${{ github.event_name == 'workflow_dispatch' && inputs.verification_scope != 'full' && '0' || '1' }}"
                 if job_id == "ios" else "1")
        if (re.findall(r"(?m)^        ([a-z-]+):(?: (.*))?$", checkout) != [
                ("uses", "actions/checkout@3d3c42e5aac5ba805825da76410c181273ba90b1 # v7.0.1"), ("with", "")] or
                re.findall(r"(?m)^          ([a-z-]+): (.*)$", checkout) != [
                    ("fetch-depth", depth), ("persist-credentials", "false")]):
            fail("verification scope Apple jobs require independent credential-free triggering-source checkouts")
        cycle_steps = [step for cycle, run in cycles for step in (
            f"Claim {cycle} native resource ownership", run, f"Stop Gradle after {cycle} and retire owned Apple resources")]
        if job_id == "ios":
            full_steps = [ownership, source, manifests, cycle_steps[0],
                          "Verify effective Debug and Release application identities", *cycle_steps[1:]]
        elif job_id == "ios-release-simulator":
            full_steps = [ownership, cycle_steps[0], source, manifests, *cycle_steps[1:],
                          "Inspect complete unsigned iOS Release package"]
        else:
            full_steps = [ownership, cycle_steps[0], source, *cycle_steps[1:3], manifests, *cycle_steps[3:]]
        full_steps += [upload] + shared_end
        full_steps += ["Publish qualified Apple lane identity" if is_release else
                       "Publish qualified Apple runtime lane identity"]
        expected_steps = (native_steps if job_id == "ios" else ["Check out source", "Set up JDK 21"]) + full_steps
        expected_steps.insert(expected_steps.index("Set up JDK 21") + 1, "Restore reviewed Gradle dependencies")
        expected_steps += ["Save dependencies from trusted main only"]
        if re.findall(r"(?m)^      - name: (.*)$", job) != expected_steps:
            fail("verification scope split Apple jobs require all full gates and immediate finalizers in reviewed order")
        for name in full_steps:
            required = FULL_VERIFICATION_SCOPE
            if name.startswith("Stop Gradle after ") or name in [upload] + shared_end:
                required = FULL_VERIFICATION_FINALIZER
            elif name in {"Publish qualified Apple lane identity", "Publish qualified Apple runtime lane identity"}:
                required = "success() && (" + FULL_VERIFICATION_SCOPE + ")"
            elif name == "Inspect complete unsigned iOS Release package":
                required = ("success() && steps.apple_wrapper_run.outcome == 'success' && "
                            "steps.apple_wrapper_finish.outcome == 'success' && (" + FULL_VERIFICATION_SCOPE + ")")
            if re.findall(r"(?m)^        if: (.*)$", validation_step(job, name)) != [required]:
                fail("verification scope must retain full Apple gates/finalizers and skip them only in focused modes")
        for current, current_run in cycles:
            stem = current.replace("-", "_")
            for suffix, name in (("prepare", f"Claim {current} native resource ownership"), ("run", current_run),
                                 ("finish", f"Stop Gradle after {current} and retire owned Apple resources")):
                block = validation_step(job, name)
                if re.findall(r"(?m)^        id: (.*)$", block) != [stem + "_" + suffix]:
                    fail("verification scope Apple cycles require exact producer identities")
                if suffix != "run":
                    fields = [("if", FULL_VERIFICATION_SCOPE), ("id", stem + "_prepare")] if suffix == "prepare" else [
                        ("id", stem + "_finish"), ("if", FULL_VERIFICATION_FINALIZER), ("env", "")]
                    fields += [("shell", "bash"),
                               ("run", f"/usr/bin/python3 -B -m scripts.ci.apple_verification_hygiene {suffix} {current}")]
                    if re.findall(r"(?m)^        ([\w-]+):(?: (.*))?$", block) != fields:
                        fail("verification scope Apple cycles require the guarded native lifecycle helper")
                if suffix == "finish" and re.findall(r"(?m)^          ([A-Z][A-Z0-9_]+): (.*)$", block) != [
                        ("PARLOR_APPLE_PREPARE_OUTCOME", "${{ steps." + stem + "_prepare.outcome }}"),
                        ("PARLOR_APPLE_RUN_OUTCOME", "${{ steps." + stem + "_run.outcome }}")]:
                    fail("verification scope Apple cycles require exact prepare/run outcomes")
        cleanup = validation_step(job, shared_end[0])
        for name, command in ((ownership, "prepare"), (shared_end[0], "cleanup")):
            block = validation_step(job, name)
            script = ('          import runpy, sys\n'
                      '          sys.argv = ["verification_hygiene.py", "' + command + '"]\n'
                      '          runpy.run_path("scripts/ci/verification_hygiene.py", run_name="__main__")')
            expected_fields = [("if", FULL_VERIFICATION_SCOPE), ("id", "verification_ownership")] if command == "prepare" else [
                ("if", FULL_VERIFICATION_FINALIZER), ("env", "")]
            expected_fields += [("shell", "python"), ("run", "|")]
            if (re.findall(r"(?m)^        ([a-z-]+):(?: (.*))?$", block) != expected_fields or
                    block.split("        run: |\n", 1)[-1].rstrip() != script):
                fail("verification scope Apple output ownership and cleanup must invoke only the guarded common helper")
        if cleanup.count("PARLOR_APPLE_CYCLE_OUTCOMES: >-\n") != 1:
            fail("verification scope Apple cleanup requires exact assigned-cycle outcome bindings")
        outcomes_text = cleanup.split("PARLOR_APPLE_CYCLE_OUTCOMES: >-\n", 1)[1].split(
            "\n          PARLOR_VERIFICATION_UPLOAD_OUTCOME:", 1)[0]
        def unique_pairs(pairs: list[tuple[str, object]]) -> dict:
            result = dict(pairs)
            if len(result) != len(pairs):
                raise ValueError("duplicate cycle/outcome key")
            return result
        try:
            outcomes = json.loads(outcomes_text, object_pairs_hook=unique_pairs)
        except ValueError:
            fail("verification scope Apple cleanup cycle bindings must be valid JSON")
        expected_outcomes = {
            current: {phase: "${{ steps." + current.replace("-", "_") + "_" + phase + ".outcome }}"
                      for phase in ("prepare", "run", "finish")}
            for current, _ in cycles
        }
        if outcomes != expected_outcomes or re.findall(r"(?m)^          ([A-Z][A-Z0-9_]+): (.*)$", cleanup) != [
                ("PARLOR_VERIFICATION_PREPARE_OUTCOME", "${{ steps.verification_ownership.outcome }}"),
                ("PARLOR_APPLE_CYCLE_OUTCOMES", ">-"),
                ("PARLOR_VERIFICATION_UPLOAD_OUTCOME", "${{ steps.verification_artifact.outcome }}"),
                ("PARLOR_VERIFICATION_ARTIFACT_ID", "${{ steps.verification_artifact.outputs.artifact-id }}"),
                ("PARLOR_VERIFICATION_ARTIFACT_DIGEST", "${{ steps.verification_artifact.outputs.artifact-digest }}")]:
            fail("verification scope Apple cleanup requires only its assigned cycles and uploaded custody")
        receipt = validation_step(job, shared_end[1])
        if (re.findall(r"(?m)^        ([\w-]+):(?: (.*))?$", receipt) != [
                ("if", FULL_VERIFICATION_FINALIZER),
                ("uses", "actions/upload-artifact@cf430e030ddbb5b0abf93d22962f4752f3646cd9 # v7.0.2"), ("with", "")] or
                re.findall(r"(?m)^          ([\w-]+): (.*)$", receipt) != [
                ("name", "verification-cleanup-${{ github.job }}"), ("if-no-files-found", "warn"),
                ("retention-days", "14"), ("path", prefix + "-cleanup.json")]):
            fail("verification scope Apple cleanup receipts must be distinct and source/run/job bound")


def verify_protection_probe(job: str) -> None:
    """The seventh job is an opt-in, token-free standalone diagnostic, never full."""
    header = job.split("\n    steps:\n", 1)[0]
    if (re.findall(r"(?m)^    ([a-z-]+):(?: (.*))?$", header) != [
            ("if", PROTECTION_PROBE_SCOPE), ("name", VERIFICATION_JOBS["ios-protection-probe"]),
            ("runs-on", "macos-15"), ("timeout-minutes", "20"), ("env", "")] or
            re.findall(r"(?m)^      ([A-Z][A-Z0-9_]+): (.*)$", header) != [
                ("DEVELOPER_DIR", "/Applications/Xcode_26.3.app/Contents/Developer"),
                ("PARLOR_DISPATCH_SCOPE", "${{ inputs.verification_scope }}"),
                ("PARLOR_PROTECTION_SELECTION", "${{ inputs.native_selection }}"),
                ("PARLOR_FROZEN_SOURCE_SHA", "${{ inputs.frozen_source_sha }}"),
                ("PARLOR_APPROVED_PROBE_CONTROL_SHA256", "${{ inputs.approved_probe_control_sha256 }}")]):
        fail("verification scope protection probe requires exact opt-in, toolchain, source/control and bounded job inputs")
    names = ["Check out source", "Run independently approved strict protection diagnostic",
             "Upload strict protection diagnostic evidence", "Finalize strict protection diagnostic resources and custody",
             "Upload strict protection diagnostic cleanup", "Assert diagnostic collection and cleanup outcomes"]
    if re.findall(r"(?m)^      - name: (.*)$", job) != names[:1] + ["Set up JDK 21"] + names[1:]:
        fail("verification scope protection probe requires exact collection/upload/cleanup/assertion order")
    checkout = validation_step(job, names[0])
    if (re.findall(r"(?m)^        ([a-z-]+):(?: (.*))?$", checkout) != [
            ("uses", "actions/checkout@3d3c42e5aac5ba805825da76410c181273ba90b1 # v7.0.1"), ("with", "")] or
            re.findall(r"(?m)^          ([a-z-]+): (.*)$", checkout) != [
                ("fetch-depth", "0"), ("persist-credentials", "false")]):
        fail("verification scope protection probe requires complete history and a credential-free checkout")
    verify_verification_jdk(job)
    runner = "/usr/bin/python3 -B remediation-runs/2026-09-08-continuation/protection-diagnostic-01/run_probe.py "
    host_runner = "/usr/bin/python3 -B remediation-runs/2026-09-08-continuation/protection-host-image-01/run_host_probe.py "
    for name, command, step_id, environment in (
        (names[1], "run", "protection_probe", []),
        (names[3], "cleanup", "protection_probe_cleanup", [
            ("PARLOR_PROTECTION_UPLOAD_OUTCOME", "${{ steps.protection_probe_artifact.outcome }}"),
            ("PARLOR_PROTECTION_ARTIFACT_ID", "${{ steps.protection_probe_artifact.outputs.artifact-id }}"),
            ("PARLOR_PROTECTION_ARTIFACT_DIGEST", "${{ steps.protection_probe_artifact.outputs.artifact-digest }}")]),
        (names[5], "assert-result", None, [
            ("PARLOR_PROTECTION_RUN_OUTCOME", "${{ steps.protection_probe.outcome }}"),
            ("PARLOR_PROTECTION_CLEANUP_OUTCOME", "${{ steps.protection_probe_cleanup.outcome }}"),
            ("PARLOR_PROTECTION_UPLOAD_OUTCOME", "${{ steps.protection_probe_artifact.outcome }}"),
            ("PARLOR_PROTECTION_ARTIFACT_ID", "${{ steps.protection_probe_artifact.outputs.artifact-id }}"),
            ("PARLOR_PROTECTION_ARTIFACT_DIGEST", "${{ steps.protection_probe_artifact.outputs.artifact-digest }}"),
            ("PARLOR_PROTECTION_CLEANUP_UPLOAD_OUTCOME", "${{ steps.protection_probe_cleanup_artifact.outcome }}"),
            ("PARLOR_PROTECTION_CLEANUP_ARTIFACT_ID", "${{ steps.protection_probe_cleanup_artifact.outputs.artifact-id }}"),
            ("PARLOR_PROTECTION_CLEANUP_ARTIFACT_DIGEST", "${{ steps.protection_probe_cleanup_artifact.outputs.artifact-digest }}")]),
    ):
        block = validation_step(job, name)
        expected_fields = [("id", step_id)] if step_id is not None else []
        if command != "run":
            expected_fields += [("if", "always()")]
        expected_fields += [("shell", "bash")]
        if environment:
            expected_fields += [("env", "")]
        expected_fields += [("run", "|")]
        script = ('          set -euo pipefail\n'
                  '          case "$PARLOR_PROTECTION_SELECTION" in\n'
                  '            paired)\n'
                  '              ' + runner + command + '\n'
                  '              ;;\n'
                  '            protection-host-only)\n'
                  '              ' + host_runner + command + '\n'
                  '              ;;\n'
                  '            *)\n'
                  "              printf '%s\\n' 'Unsupported protection diagnostic selection' >&2\n"
                  '              exit 64\n'
                  '              ;;\n'
                  '          esac')
        if (re.findall(r"(?m)^        ([a-z-]+):(?: (.*))?$", block) != expected_fields or
                re.findall(r"(?m)^          ([A-Z][A-Z0-9_]+): (.*)$", block) != environment or
                block.split("        run: |\n", 1)[-1].rstrip() != script):
            fail("verification scope protection probe requires identical closed routes, token-free commands, bindings and actual outcomes")
    prefix = "${{ runner.temp }}/parlor-protection-probe-${{ github.run_id }}-${{ github.run_attempt }}/"
    for name, step_id, artifact, path in (
        (names[2], "protection_probe_artifact", "ios-protection-probe", "evidence"),
        (names[4], "protection_probe_cleanup_artifact", "ios-protection-probe-cleanup", "cleanup"),
    ):
        block = validation_step(job, name)
        if (re.findall(r"(?m)^        ([a-z-]+):(?: (.*))?$", block) != [
                ("id", step_id), ("if", "always()"),
                ("uses", "actions/upload-artifact@cf430e030ddbb5b0abf93d22962f4752f3646cd9 # v7.0.2"), ("with", "")] or
                re.findall(r"(?m)^          ([a-z-]+): (.*)$", block) != [
                    ("name", artifact + "-${{ github.run_id }}-${{ github.run_attempt }}"),
                    ("if-no-files-found", "error"), ("retention-days", "14"), ("path", prefix + path)]):
            fail("verification scope protection probe requires exact evidence/cleanup artifact custody")
    if any(token in job for token in ("github.token", "secrets.", "verification_hygiene.py", "./gradlew")):
        fail("verification scope protection probe forbids tokens, app builds and unrelated cleanup helpers")


def verify_apple_release_fanout(text: str) -> None:
    """Preserve the required check; all architectures/custody must join successfully."""
    simulator = validation_job(text, "ios-release-simulator")
    output_fields = ("source_sha", "source_tree", "evidence_id", "evidence_sha256", "cleanup_sha256")
    expected_outputs = [(field, "${{ steps.apple_lane.outputs." + field + " }}") for field in output_fields]
    for job_id in ("ios-release-simulator", "ios-release-device", "ios-release-x64"):
        job = validation_job(text, job_id)
        header = job.split("\n    steps:\n", 1)[0]
        if (header.count("    outputs:\n") != 1 or
                re.findall(r"(?m)^      ([a-z_0-9]+): (.*)$", header) != expected_outputs or
                re.search(r"(?m)^    (needs|strategy|permissions|continue-on-error):", header)):
            fail("verification scope Release lanes require independent standard runners and exact custody outputs")
        publish = validation_step(job, "Publish qualified Apple lane identity")
        if re.findall(r"(?m)^        ([\w-]+):(?: (.*))?$", publish) != [
                ("if", "success() && (" + FULL_VERIFICATION_SCOPE + ")"), ("id", "apple_lane"),
                ("shell", "bash"), ("run", "/usr/bin/python3 -B -m scripts.ci.apple_release_gate lane")]:
            fail("verification scope Release lane identity must follow successful evidence/cleanup")
        manifests = validation_step(job, "Validate iOS plist and privacy manifest")
        if manifests.strip() != (
                "if: " + FULL_VERIFICATION_SCOPE + "\n"
                "        shell: bash\n        run: |\n          set -euo pipefail\n"
                "          plutil -lint iosApp/iosApp/Info.plist\n"
                "          plutil -lint iosApp/iosApp/PrivacyInfo.xcprivacy"):
            fail("verification scope Release lanes must validate the iOS plist and privacy manifest")
    for job_id, target in (("ios-release-device", "IosArm64"), ("ios-release-x64", "IosX64")):
        job = validation_job(text, job_id)
        run_step = validation_step(job, "Link optimized " + target + " Release framework")
        command = "./gradlew :composeApp:linkReleaseFramework" + target + " --dependency-verification=strict --no-daemon --stacktrace --console=plain"
        architecture = "arm64" if target == "IosArm64" else "x86_64"
        binary_target = target[0].lower() + target[1:]
        # -verify_arch consumes the remaining arguments as architecture names.
        # The input binary must precede it; an incorrect order fails only after
        # the expensive optimized link and is not an architecture verification.
        expected_script = [
            "set -euo pipefail",
            command,
            'binary="composeApp/build/bin/' + binary_target + '/releaseFramework/ComposeApp.framework/ComposeApp"',
            'test -s "$binary"',
            'xcrun lipo "$binary" -verify_arch ' + architecture,
            'file "$binary" | tee build/ci-evidence/release-framework-binary.txt',
            'shasum -a 256 "$binary" | tee build/ci-evidence/release-framework-binary.sha256',
        ]
        if (re.findall(r"(?m)^        ([\w-]+): (.*)$", run_step) != [
                ("if", FULL_VERIFICATION_SCOPE), ("id", "apple_aggregate_run"), ("shell", "bash"), ("run", "|")] or
                re.findall(r"(?m)^          (.*)$", run_step) != expected_script):
            fail("verification scope Release architecture must execute its real optimized link and exact binary inspection strictly")
    gate = validation_job(text, "ios-release")
    header = gate.split("\n    steps:\n", 1)[0]
    if re.findall(r"(?m)^    ([a-z-]+):(?: (.*))?$", header) != [
            ("if", "always() && (" + FULL_VERIFICATION_SCOPE + ")"),
            ("name", "iOS release frameworks and Swift wrapper"),
            ("needs", "[ios-release-simulator, ios-release-device, ios-release-x64]"),
            ("runs-on", "ubuntu-24.04"), ("timeout-minutes", "5")]:
        fail("verification scope required Release check must fail closed across all three free-hosted lanes")
    if re.findall(r"(?m)^      - name: (.*)$", gate) != [
            "Check out source", "Require all Apple Release architectures and wrapper", "Upload aggregate Apple Release qualification"]:
        fail("verification scope Release join must check all lane results and publish custody")
    if validation_step(gate, "Check out source") != validation_step(simulator, "Check out source"):
        fail("verification scope Release join requires the triggering source")
    join = validation_step(gate, "Require all Apple Release architectures and wrapper")
    if (re.findall(r"(?m)^        ([a-z-]+):(?: (.*))?$", join) != [
            ("shell", "bash"), ("env", ""), ("run", "python3 -B -m scripts.ci.apple_release_gate aggregate")] or
            re.findall(r"(?m)^          ([A-Z_]+): (.*)$", join) != [("PARLOR_APPLE_RELEASE_NEEDS", "${{ toJSON(needs) }}")]):
        fail("verification scope Release join must validate real needs, never substituted success")
    if "if:" in validation_step(gate, "Upload aggregate Apple Release qualification"):
        fail("verification scope Release join evidence must upload only after successful qualification")


def verify_apple_runtime_isolation(text: str) -> None:
    """The old required check cannot pass with either ARM64 runtime omitted."""
    fields = ("source_sha", "source_tree", "evidence_id", "evidence_sha256", "cleanup_sha256", "architecture")
    for name in ("ios-kmp", "ios"):
        job = validation_job(text, name)
        outputs = job.split("    outputs:\n", 1)[-1].split("    env:\n", 1)[0]
        expected = "".join("      " + field + ": ${{ steps.runtime_lane.outputs." + field + " }}\n" for field in fields)
        if outputs != expected:
            fail("verification scope runtime lanes need exact current source/artifact/ARM64 outputs")
        step = validation_step(job, "Publish qualified Apple runtime lane identity")
        if step.strip() != ("if: success() && (" + FULL_VERIFICATION_SCOPE + ")\n"
                            "        id: runtime_lane\n        shell: bash\n"
                            "        run: /usr/bin/python3 -B -m scripts.ci.apple_runtime_gate lane"):
            fail("verification scope runtime outputs require the guarded same-source native cleanup helper")
    gate = validation_job(text, "ios-runtime")
    header, steps = gate.split("    steps:\n", 1)
    if re.findall(r"(?m)^    ([a-z-]+): (.*)$", header) != [
            ("if", FULL_VERIFICATION_FINALIZER), ("name", "iOS simulator runtime and Swift host"),
            ("needs", "[ios-kmp, ios]"), ("runs-on", "ubuntu-24.04"), ("timeout-minutes", "5")]:
        fail("verification scope runtime join requires both mandatory ARM64 lanes on a free runner")
    if re.findall(r"(?m)^      - name: (.*)$", steps) != [
            "Check out source", "Require ARM64 KMP runtime and the complete Swift suite",
            "Upload aggregate Apple runtime qualification"]:
        fail("verification scope runtime join cannot add or omit producers or qualification")
    expected_checkout = '''uses: actions/checkout@3d3c42e5aac5ba805825da76410c181273ba90b1 # v7.0.1
        with:
          fetch-depth: 1
          persist-credentials: false'''
    if validation_step(gate, "Check out source").strip() != expected_checkout:
        fail("verification scope runtime join needs the credential-free exact triggering checkout")
    expected_join = '''shell: bash
        env:
          PARLOR_APPLE_RUNTIME_NEEDS: ${{ toJSON(needs) }}
        run: python3 -B -m scripts.ci.apple_runtime_gate aggregate'''
    if validation_step(gate, "Require ARM64 KMP runtime and the complete Swift suite").strip() != expected_join:
        fail("verification scope runtime join must validate both actual mandatory producer results")
    expected_upload = '''uses: actions/upload-artifact@cf430e030ddbb5b0abf93d22962f4752f3646cd9 # v7.0.2
        with:
          name: ios-runtime-gate-verification
          if-no-files-found: error
          retention-days: 14
          path: ${{ runner.temp }}/parlor-apple-runtime-${{ github.run_id }}-${{ github.run_attempt }}.json'''
    if validation_step(gate, "Upload aggregate Apple runtime qualification").strip() != expected_upload:
        fail("verification scope runtime join must retain its exact successful source/run-bound receipt")
    launch = validation_step(validation_job(text, "ios"), "Launch Swift host and Compose root on iOS Simulator")
    expected_launch = r'''if: ''' + FULL_VERIFICATION_SCOPE + r'''
        id: apple_ui_run
        shell: bash
        run: |
          set -euo pipefail
          # Never run settings/destructive fixtures in an existing simulator profile.
          simulator_udid="$(/usr/bin/python3 -B -m scripts.ci.apple_verification_hygiene create-simulator apple-ui)"
          test ! -e build/ci-evidence/ios-ui-tests.xcresult
          xcodebuild \
            -project iosApp/iosApp.xcodeproj \
            -scheme iosApp \
            -configuration Debug \
            -sdk iphonesimulator \
            -destination "platform=iOS Simulator,id=$simulator_udid" \
            -parallel-testing-enabled NO \
            -maximum-concurrent-test-simulator-destinations 1 \
            -destination-timeout 120 \
            -derivedDataPath build/xcode-derived-data \
            -resultBundlePath build/ci-evidence/ios-ui-tests.xcresult \
            test | tee build/ci-evidence/xcode-ui-test.log'''
    if launch.strip() != expected_launch:
        fail("verification scope runtime isolation must retain the exact complete original Swift command")


def verify_free_ci_dependency_cache(text: str) -> None:
    """GitHub-owned dependency cache; only protected main pushes can write."""
    lanes = ("desktop-android", "desktop-linux-arm64", "desktop-macos-x64", "desktop-windows-x64",
             "ios-kmp", "ios", "ios-release-simulator", "ios-release-device", "ios-release-x64")
    prefix = ("parlor-deps-v2-${{ runner.os }}-${{ runner.arch }}-jdk21-gradle8.13-kotlin2.4.10-xcode26.3-"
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
    if text.count('uses: actions/cache/restore@') != len(lanes) or text.count('uses: actions/cache/save@') != len(lanes):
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
    selections = re.findall(r"(?m)^      apple_release_runner:\n((?:        .*\n)+)", text.split("\nconcurrency:", 1)[0])
    if (len(selections) != 1 or
            re.findall(r"(?m)^        (type|default|options): (.*)$", selections[0]) != [
                ("type", "choice"), ("default", "arm64"), ("options", "[arm64, intel]")]):
        fail("verification scope Apple benchmarking permits only two standard free runner families")


DARWIN_CAPABILITY_JOB = """    if: github.event_name == 'workflow_dispatch' && inputs.verification_scope == 'darwin-host-capability'
    name: Darwin native host capability (${{ matrix.architecture }})
    runs-on: ${{ matrix.runner }}
    timeout-minutes: 5
    strategy:
      fail-fast: false
      matrix:
        include:
          - runner: macos-15
            architecture: arm64
          - runner: macos-15-intel
            architecture: x86_64
    env:
      PARLOR_DISPATCH_SCOPE: ${{ inputs.verification_scope }}
      PARLOR_FROZEN_SOURCE_SHA: ${{ inputs.frozen_source_sha }}
      PARLOR_EXPECTED_ARCHITECTURE: ${{ matrix.architecture }}
    steps:
      - name: Check out exact capability source
        uses: actions/checkout@3d3c42e5aac5ba805825da76410c181273ba90b1 # v7.0.1
        with:
          fetch-depth: 1
          persist-credentials: false
      - name: Verify real Darwin identity tracking and audit-token signal
        timeout-minutes: 2
        run: /usr/bin/python3 -B -m scripts.ci.darwin_host_capability
      - name: Preserve native capability receipt
        if: always()
        uses: actions/upload-artifact@cf430e030ddbb5b0abf93d22962f4752f3646cd9 # v7.0.2
        with:
          name: darwin-host-capability-${{ github.run_id }}-${{ github.run_attempt }}-${{ matrix.architecture }}
          if-no-files-found: error
          retention-days: 14
          path: ${{ runner.temp }}/parlor-darwin-capability-${{ github.run_id }}-${{ github.run_attempt }}-${{ matrix.architecture }}.json
"""


def verify_darwin_host_capability(text: str) -> None:
    if validation_job(text, "darwin-host-capability").strip() != DARWIN_CAPABILITY_JOB.strip():
        fail("verification scope Darwin capability requires its exact free hosted matrix, explicit source/run context and bounded native receipt control")


def verify_android_split(text: str) -> None:
    """Require the selected producer matrix and its original, fail-closed check."""
    producer = validation_job(text, "desktop-android")
    strategy = """      fail-fast: false
      matrix:
        lane: ${{ fromJSON((github.event_name != 'workflow_dispatch' || inputs.verification_scope == 'full') && '["common-and-package","managed-release","managed-navigation","process-restart"]' || '["diagnostic"]') }}"""
    if producer.split("\n    steps:", 1)[0].partition("\n    strategy:\n")[2].strip("\n") != strategy:
        fail("verification scope Android must produce exactly four lanes for full qualification")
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
    cleanup = validation_step(producer, "Upload verification cleanup receipt")
    if (re.findall(r"(?m)^        id: (.*)$", cleanup) != ["verification_cleanup"] or
            re.findall(r"(?m)^          name: (.*)$", cleanup) != ["${{ matrix.lane == 'diagnostic' && 'verification-cleanup-desktop-android' || format('verification-cleanup-desktop-android-{0}-{1}', matrix.lane, github.run_attempt) }}"]):
        fail("verification scope Android cleanup receipts must be isolated by lane and attempt")
    join = r"""    if: always() && (github.event_name != 'workflow_dispatch' || inputs.verification_scope == 'full')
    name: Common, desktop, and Android release
    needs: [desktop-android]
    runs-on: ubuntu-24.04
    timeout-minutes: 5
    permissions:
      actions: read
      contents: read

    steps:
      - name: Require successful Android verification producers
        env:
          PARLOR_ANDROID_PRODUCER_RESULT: ${{ needs.desktop-android.result }}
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
          PARLOR_ANDROID_PRODUCER_RESULT: ${{ needs.desktop-android.result }}
        run: python3 -B -m scripts.ci.android_release_gate aggregate

      - name: Upload Android aggregate receipt
        uses: actions/upload-artifact@cf430e030ddbb5b0abf93d22962f4752f3646cd9 # v7.0.2
        with:
          name: android-release-aggregate-${{ github.run_id }}-${{ github.run_attempt }}
          if-no-files-found: error
          retention-days: 14
          path: ${{ runner.temp }}/parlor-android-release.json"""
    if (validation_job(text, "android-release").rstrip() != join or
            text.count("uses: actions/download-artifact@") != 1):
        fail("verification scope must retain exactly one Android required check with four source-bound receipts")


def verify_verification_scopes(text: str) -> None:
    """Only closed reviewed diagnostic/follow-up scopes bypass six mandatory full jobs."""
    jobs_text = text.split("\njobs:\n", 1)[-1]
    jobs = re.findall(r"(?m)^  ([A-Za-z_][A-Za-z0-9_-]*):$", jobs_text)
    expected = list(VERIFICATION_JOBS)
    if jobs != expected:
        fail("verification scope contract requires all full lanes, the required Release join, and one focused protection probe")
    verify_apple_runtime_isolation(text)
    verify_android_split(text)
    for name, display in VERIFICATION_JOBS.items():
        if re.findall(r"(?m)^    name: (.*)$", validation_job(text, name)) != [display]:
            fail("verification scope requires the exact reviewed job/check identities")
    if text.count("--android-reader") != 1 or text.count("sudo-proc-exe-v2") != 1:
        fail("verification scope permits the explicit Android reader only in Linux runtime cleanup")
    for name in ("desktop-android", "desktop-linux-arm64", "desktop-macos-x64", "desktop-windows-x64"):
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
        elif name == "desktop-macos-x64":
            verify_macos_network_evidence(block)
    ios = validation_job(text, "ios")
    if re.findall(r"(?m)^    if: (.*)$", ios) != [IOS_VERIFICATION_SCOPE]:
        fail("verification scope may skip iOS only for separately guarded Windows, Linux or protection follow-ups")
    if re.findall(r"(?m)^    timeout-minutes: (.*)$", ios) != [
            "${{ inputs.verification_scope == 'native-process-probe' && 10 || inputs.verification_scope == 'native-evidence' && inputs.native_selection == 'settings-sheet-only' && 40 || inputs.verification_scope == 'native-evidence' && inputs.native_selection == 'os-recovery-only' && 120 || inputs.verification_scope == 'native-evidence' && inputs.native_selection == 'protection-application-only' && 90 || inputs.verification_scope == 'native-evidence' && 240 || 120 }}"]:
        fail("verification scope must keep full/preflight120, probe10, settings-sheet evidence40, OS-recovery evidence120, protection-application evidence90 and other native-evidence240 minute bounds")
    clock_name = "Start focused native job clock"
    clock = validation_step(ios, clock_name)
    clock_script = '''        run: |
          /usr/bin/python3 -B - <<'PY' >> "$GITHUB_ENV"
          import json
          import os
          import time
          value = time.clock_gettime_ns(time.CLOCK_MONOTONIC_RAW)
          if type(value) is not int or value <= 0:
              raise RuntimeError("invalid-native-job-kernel-clock")
          clock = dict(clock="CLOCK_MONOTONIC_RAW", start_ns=value,
                       run_id=int(os.environ["GITHUB_RUN_ID"]), run_attempt=int(os.environ["GITHUB_RUN_ATTEMPT"]),
                       job=os.environ["GITHUB_JOB"], head_sha=os.environ["GITHUB_SHA"])
          print("PARLOR_NATIVE_JOB_CLOCK=" + json.dumps(clock, separators=(",", ":")))
          PY
'''
    expected_clock = ("        if: github.event_name == 'workflow_dispatch' && inputs.verification_scope == 'native-evidence'\n"
                      "        shell: bash\n" + clock_script)
    if (clock.strip("\n") != expected_clock.strip("\n") or
            re.findall(r"(?m)^      - name: (.*)$", ios)[0] != clock_name or
            ios.count("PARLOR_NATIVE_JOB_CLOCK=") != 1):
        fail("focused native job clock must be fresh, source/run-bound, RAW kernel time before checkout and evidence-only")
    for token in ("        default: full\n", "        options: [full, native-preflight, native-evidence, native-process-probe, windows-only, linux-process-probe, android-cleanup-only, ios-protection-probe, darwin-host-capability]\n"):
        if token not in text.split("\nconcurrency:", 1)[0]:
            fail("verification scope must default to full with only the reviewed native, Windows and Linux modes")
    selections = re.findall(r"(?m)^      native_selection:\n((?:        .*\n)+)", text.split("\nconcurrency:", 1)[0])
    if (len(selections) != 1 or
            re.findall(r"(?m)^        (type|default|options): (.*)$", selections[0]) !=
            [("type", "choice"), ("default", "paired"), ("options", "[paired, l08-only, settings-sheet-only, os-recovery-only, protection-application-only, protection-host-only]")]):
        fail("verification scope must retain closed paired-default, l08-only, settings-sheet-only, os-recovery-only, protection-application-only or protection-host-only selection")
    for name in ("Validate verification scope", "Run focused native continuation",
                 "Verify focused native cleanup and uploaded custody"):
        if re.findall(r"(?m)^          PARLOR_NATIVE_SELECTION: (.*)$", validation_step(ios, name)) != [
                "${{ inputs.native_selection }}"]:
            fail("verification scope must bind identical explicit native selection into validation/run/cleanup")
    if text.count("PARLOR_NATIVE_SELECTION:") != 3:
        fail("verification scope must not override native selection outside its three reviewed boundaries")
    if text.count("PARLOR_PROTECTION_SELECTION:") != 1:
        fail("verification scope must bind protection selection only once at the separate diagnostic job boundary")
    diagnostic = validation_step(ios, "Run focused native continuation")
    if (re.findall(r"(?m)^          PARLOR_APPROVED_PROBE_CONTROL_SHA256: (.*)$", diagnostic) != [
            "${{ inputs.approved_probe_control_sha256 }}"] or ios.count("PARLOR_APPROVED_PROBE_CONTROL_SHA256:") != 3 or
            text.count("PARLOR_APPROVED_PROBE_CONTROL_SHA256:") != 4):
        fail("verification scope requires the explicit diagnostic control hash only at its four reviewed boundaries")
    validator = validation_step(ios, "Validate verification scope")
    if (re.findall(r"(?m)^        if: (.*)$", validator) or
            "run: /usr/bin/python3 -B scripts/ci/native_continuation.py validate-scope\n" not in validator or
            any(ios.index("- name: Validate verification scope\n") > ios.index("- name: " + name + "\n")
                for name in ("Run focused native continuation", "Observe hosted native processes without an app build"))):
        fail("verification scope must reject unknown values before any native execution")
    verify_split_apple_scopes(text)
    verify_apple_release_fanout(text)
    verify_free_ci_dependency_cache(text)
    verify_current_verification_artifacts(text)
    verify_protection_probe(validation_job(text, "ios-protection-probe"))
    verify_darwin_host_capability(text)
    focused_steps = ("Run focused native continuation", "Upload focused native evidence",
                     "Verify focused native cleanup and uploaded custody", "Upload native continuation cleanup receipt")
    for name in focused_steps:
        required = NATIVE_VERIFICATION_SCOPE if name == focused_steps[0] else "always() && (" + NATIVE_VERIFICATION_SCOPE + ")"
        if re.findall(r"(?m)^        if: (.*)$", validation_step(ios, name)) != [required]:
            fail("verification scope must restrict native execution and always preserve focused evidence/cleanup")
    probe_steps = ("Observe hosted native processes without an app build", "Upload bounded process-probe evidence",
                   "Verify process-probe cleanup and uploaded custody", "Upload process-probe cleanup receipt")
    for name in probe_steps:
        required = PROCESS_PROBE_SCOPE if name == probe_steps[0] else "always() && (" + PROCESS_PROBE_SCOPE + ")"
        if re.findall(r"(?m)^        if: (.*)$", validation_step(ios, name)) != [required]:
            fail("verification scope must isolate the non-app process probe and preserve its evidence/cleanup")
    probe = validation_step(ios, probe_steps[0])
    cleanup = validation_step(ios, probe_steps[2])
    public_binding = [
        ("PARLOR_DISPATCH_SCOPE", "${{ inputs.verification_scope }}"),
        ("PARLOR_FROZEN_SOURCE_SHA", "${{ inputs.frozen_source_sha }}"),
        ("PARLOR_APPROVED_PROBE_CONTROL_SHA256", "${{ inputs.approved_probe_control_sha256 }}"),
    ]
    for block, command, environment in (
        (probe, "run", public_binding),
        (cleanup, "cleanup", public_binding + [
            ("PARLOR_PROBE_UPLOAD_OUTCOME", "${{ steps.process_probe_artifact.outcome }}"),
            ("PARLOR_PROBE_ARTIFACT_ID", "${{ steps.process_probe_artifact.outputs.artifact-id }}"),
            ("PARLOR_PROBE_ARTIFACT_DIGEST", "${{ steps.process_probe_artifact.outputs.artifact-digest }}"),
        ]),
    ):
        if (re.findall(r"(?m)^        run: (.*)$", block) != [
                "/usr/bin/python3 -B scripts/ci/native_process_probe.py " + command] or
                re.findall(r"(?m)^          ([A-Z][A-Z0-9_]+): (.*)$", block) != environment or
                "github.token" in block):
            fail("verification scope process probe requires exact reviewed source/control and token-free custody inputs")
    artifact = validation_step(ios, probe_steps[1])
    cleanup_artifact = validation_step(ios, probe_steps[3])
    if (re.findall(r"(?m)^        id: (.*)$", probe) != ["process_probe"] or
            re.findall(r"(?m)^        id: (.*)$", artifact) != ["process_probe_artifact"]):
        fail("verification scope process probe requires exact producer/upload step identities")
    for block, name, path in (
        (artifact, "native-process-probe-${{ github.run_id }}-${{ github.run_attempt }}",
         "${{ runner.temp }}/parlor-process-probe-${{ github.run_id }}-${{ github.run_attempt }}/bundle/"),
        (cleanup_artifact, "native-process-probe-cleanup-${{ github.run_id }}-${{ github.run_attempt }}",
         "${{ runner.temp }}/parlor-process-probe-${{ github.run_id }}-${{ github.run_attempt }}-cleanup.json"),
    ):
        if ("uses: actions/upload-artifact@" not in block or
                re.findall(r"(?m)^          (name|path|if-no-files-found|retention-days): (.*)$", block) !=
                [("name", name), ("if-no-files-found", "error"), ("retention-days", "14"), ("path", path)]):
            fail("verification scope process probe requires exact evidence and cleanup artifact custody")
    if (sorted(ios.index("- name: " + name + "\n") for name in probe_steps) !=
            [ios.index("- name: " + name + "\n") for name in probe_steps]):
        fail("verification scope process probe requires reviewed source/control, no token, and upload-before-cleanup custody")


def verify_validation(text: str) -> None:
    if "secrets." in text:
        fail("main/PR validation workflow must not reference secrets")
    if "main" not in text or "testing" not in text or "release" not in text:
        fail("validation workflow must qualify all protected branches")
    if "productionReleaseAutomationCheck" not in text:
        fail("validation workflow does not enforce release-system tests")
    verify_android_runtime_smoke("production-verification.yml", text)
    verify_android_sdk_provisioning(text)
    desktop_android_marker = "\n  desktop-android:"
    next_job_marker = "\n  android-release:"
    if desktop_android_marker not in text or next_job_marker not in text:
        fail("validation workflow is missing the desktop-android job boundary")
    desktop_android_job = text.split(desktop_android_marker, 1)[1].split(next_job_marker, 1)[0]
    if "fetch-depth: 0" not in desktop_android_job:
        fail("validation workflow review-inventory gate requires full Git history")
    runtime = validation_job(text, "ios-kmp")
    swift = validation_job(text, "ios")
    release = validation_job(text, "ios-release-simulator")
    device_release = validation_job(text, "ios-release-device")
    x64_release = validation_job(text, "ios-release-x64")
    native_controls = validation_step(runtime, "Run all KMP iOS simulator runtime tests")
    temporary_scope = '''          (
          test -d "$RUNNER_TEMP" && test ! -L "$RUNNER_TEMP"
          test "$(cd -- "$RUNNER_TEMP" && pwd -P)" = "$RUNNER_TEMP"
          native_control_tmp="$(mktemp -d "$RUNNER_TEMP/parlor-native-controls.XXXXXX")"
          retire_native_control_tmp() {
            native_control_status=$?
            trap - EXIT
            if ! rmdir -- "$native_control_tmp"; then
              echo "Native control temporary directory is not empty; preserve it and fail." >&2
              native_control_status=1
            fi
            exit "$native_control_status"
          }
          trap 'retire_native_control_tmp' EXIT
          export TMPDIR="$native_control_tmp"
'''
    if (native_controls.count(temporary_scope) != 1 or
            native_controls.count('          )\n') != 1 or
            native_controls.count('          retire_native_control_tmp\n          )\n') != 1 or
            native_controls.count('export TMPDIR=') != 1):
        fail("macOS diagnostic controls require scoped canonical private temporary ownership and fail-closed retirement")
    for directory, report in (
        ("scripts/verification/ios-readiness", "ios-readiness-control-tests.log"),
        ("remediation-runs/2026-09-08-continuation/protection-application-01", "ios-protection-application-control-tests.log"),
    ):
        command = ("/usr/bin/python3 -B -m unittest discover -s " + directory +
                   " -p 'test_*.py' -v 2>&1 | tee build/ci-evidence/" + report)
        if (native_controls.count(command) != 1 or
                re.findall(r"(?m)^          (.*" + re.escape(directory) + r".*)$", native_controls) != [command] or
                native_controls.index(command) > native_controls.index("./gradlew ") or
                native_controls.index(command) > native_controls.index('          )\n') or
                native_controls.index(command) < native_controls.index('export TMPDIR=') or
                "          set -euo pipefail\n" not in native_controls):
            fail("validation workflow must run complete macOS diagnostic controls fail-closed before the Apple runtime aggregate")
    strict_gradle_args = " --dependency-verification=strict --no-daemon --stacktrace --console=plain"
    runtime_command = "./gradlew productionIosSimulatorRuntimeTests" + strict_gradle_args
    analysis_command = "./gradlew productionAppleStaticAnalysis" + strict_gradle_args
    analysis_step = validation_step(device_release, "Run complete Apple static analysis")
    if (re.findall(r"(?m)^          (\./gradlew .*)$", native_controls) != [runtime_command] or
            re.findall(r"(?m)^          (\./gradlew .*)$", runtime) != [runtime_command] or
            analysis_step.strip() != (
                "if: " + FULL_VERIFICATION_SCOPE + "\n"
                "        id: apple_static_analysis_run\n        shell: bash\n        run: |\n"
                "          set -euo pipefail\n          " + analysis_command) or
            text.count("productionAppleStaticAnalysis") != 1):
        fail("validation workflow must enforce each complete split Apple aggregate without replacing or duplicating its gates")
    for job in (runtime, swift, release, device_release, x64_release):
        if "./gradlew allTests" in job:
            fail("Apple validation duplicates the Linux common/desktop/Android test aggregate")
    app_launch_marker = "- name: Launch Swift host and Compose root on iOS Simulator"
    swift_release_marker = "- name: Build unsigned Swift Release wrapper"
    if app_launch_marker not in swift or swift_release_marker not in release:
        fail("validation workflow does not run the iOS app-launch UI test")
    wrapper = validation_step(release, "Build unsigned Swift Release wrapper")
    if not re.search(r"(?m)^            -showBuildTimingSummary \\$", wrapper):
        fail("validation workflow lacks the Swift Release build timing summary")
    profile_input = """      profile_release_native:
        description: Capture detailed Kotlin/Native phases for the simulator Release wrapper
        type: boolean
        default: false"""
    profile_scope = ("          PARLOR_PROFILE_RELEASE_NATIVE: ${{ github.event_name == 'workflow_dispatch' "
                     "&& inputs.verification_scope == 'full' && inputs.profile_release_native == true }}")
    native_timing = ('            export GRADLE_OPTS="$GRADLE_OPTS '
                     '-Dorg.gradle.project.kotlin.internal.compiler.arguments.log.level=warning '
                     '-Dorg.gradle.project.parlor.profileIosReleaseLink=true"')
    gc_timing = ('            export JAVA_TOOL_OPTIONS="${JAVA_TOOL_OPTIONS:+$JAVA_TOOL_OPTIONS }'
                 '-Xlog:gc:file=$PWD/build/ci-evidence/ios-release-gc-%p.log'
                 ':uptime,level,tags:filecount=1,filesize=1m"')
    profile_block = ('          if [[ "$PARLOR_PROFILE_RELEASE_NATIVE" == true ]]; then\n' + native_timing +
                     "\n" + gc_timing + "\n          fi\n          xcodebuild")
    if (profile_input + "\n" not in text.split("\nconcurrency:", 1)[0] or profile_scope not in wrapper.splitlines() or
            profile_block not in wrapper or text.count("parlor.profileIosReleaseLink=true") != 1 or
            text.count("PARLOR_PROFILE_RELEASE_NATIVE") != 2 or text.count("ios-release-gc-%p.log") != 1):
        fail("validation workflow must limit native Release compiler timing to explicit full dispatch")
    app_launch_step = validation_step(swift, "Launch Swift host and Compose root on iOS Simulator")
    required_app_launch_contract = (
        "-project iosApp/iosApp.xcodeproj",
        "-scheme iosApp",
        "-configuration Debug",
        "-sdk iphonesimulator",
        'platform=iOS Simulator,id=$simulator_udid',
        "-resultBundlePath build/ci-evidence/ios-ui-tests.xcresult",
        "test | tee build/ci-evidence/xcode-ui-test.log",
    )
    for token in required_app_launch_contract:
        if token not in app_launch_step:
            fail(f"validation workflow iOS app-launch test lacks {token!r}")
    verify_owned_ios_app_launch(swift)
    for step, command in (
        ("Inspect unsigned Android release artifact and merged manifest",
         'python3 -B scripts/verification/third_party_notices.py --package "$aab" --json >build/ci-evidence/android-release-notices.json'),
        ("Build unsigned Swift Release wrapper",
         '/usr/bin/python3 -B scripts/verification/third_party_notices.py --package "$app" --json >build/ci-evidence/ios-release-notices.json'),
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
    ios_inspection = validation_step(release, "Inspect complete unsigned iOS Release package")
    for token in (
        "if: success() && steps.apple_wrapper_run.outcome == 'success' && steps.apple_wrapper_finish.outcome == 'success'",
        '/usr/bin/python3 -B scripts/verification/ios_release_artifacts.py',
        '--app build/xcode-derived-data/Build/Products/Release-iphonesimulator/Parlor.app',
        '--source "$GITHUB_WORKSPACE" --json >build/ci-evidence/ios-release-artifact-inventory.json',
    ):
        if token not in ios_inspection:
            fail("validation workflow lacks current-source complete iOS artifact inspection")
    if not (release.index('id: apple_wrapper_finish') < release.index('name: Inspect complete unsigned iOS Release package')
            < release.index('name: Upload Apple release verification evidence')):
        fail("complete iOS artifact inspection must follow successful immediate finalization and precede evidence upload")
    if '$1 ~ /PRODUCT_BUNDLE_IDENTIFIER$/' in text:
        fail("validation workflow can confuse the Mac Catalyst derivation flag with the Bundle ID")
    if text.count('key == "PRODUCT_BUNDLE_IDENTIFIER"') != 2:
        fail("validation workflow does not parse the exact Xcode Bundle-ID build setting")
    verify_verification_scopes(text)
    source_script = '''          set -euo pipefail
          mkdir -p build/ci-evidence
          test -x "$DEVELOPER_DIR/usr/bin/xcodebuild"
          xcodebuild -version | tee build/ci-evidence/xcode-version.txt
          test "$(sed -n '1p' build/ci-evidence/xcode-version.txt)" = "Xcode 26.3"
          test "$(sed -n '2p' build/ci-evidence/xcode-version.txt)" = "Build version 17C529"
          test "$(jq -r .toolchains.apple.developer_dir config/release-policy.json)" = "$DEVELOPER_DIR"
          test "$(jq -r .toolchains.apple.xcode_build config/release-policy.json)" = "17C529"
          xcrun --sdk iphoneos --show-sdk-version | tee build/ci-evidence/iphoneos-sdk.txt
          xcrun --sdk iphonesimulator --show-sdk-version | tee build/ci-evidence/iphonesimulator-sdk.txt
          test "$(cut -d. -f1 build/ci-evidence/iphoneos-sdk.txt)" -ge "$(jq -r .toolchains.apple.minimum_ios_sdk_major config/release-policy.json)"
          git rev-parse HEAD | tee build/ci-evidence/commit.txt
          test -z "$(git status --porcelain)"'''
    for job in (runtime, swift, release, device_release, x64_release):
        expected_source = (source_script if job not in (runtime, swift) else source_script.replace(
            "          mkdir -p build/ci-evidence\n",
            "          mkdir -p build/ci-evidence\n"
            "          uname -m | tee build/ci-evidence/architecture.txt\n"
            '          test "$(cat build/ci-evidence/architecture.txt)" = arm64\n'))
        source = validation_step(job, "Record Xcode toolchain and exact source")
        if (re.findall(r"(?m)^        ([a-z-]+):(?: (.*))?$", source) != [
                ("if", FULL_VERIFICATION_SCOPE), ("shell", "bash"), ("run", "|")] or
                source.split("        run: |\n", 1)[-1].rstrip() != expected_source):
            fail("validation workflow requires exact independent Apple source/toolchain guards")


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
        "/Applications/Xcode_26.3.app/Contents/Developer",
        'test "$(xcodebuild -version | sed -n \'1p\')" = "Xcode 26.3"',
        'test "$(xcodebuild -version | sed -n \'2p\')" = "Build version 17C529"',
        ".toolchains.apple.minimum_ios_sdk_major",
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
        "xcode_version": "26.3",
        "xcode_build": "17C529",
        "developer_dir": "/Applications/Xcode_26.3.app/Contents/Developer",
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
    validator = (ROOT / "scripts" / "release" / "validate_ios_artifact.sh").read_text(encoding="utf-8")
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
        "could not restore the original user keychain search list",
        "could not restore the original default keychain",
        "could not delete the ephemeral signing keychain",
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
            fail(f"iOS signing source secret remains visible to Xcode: {token!r}")
    validator_contract = (
        '"toolchains"]["apple"]["xcode_build"',
        '"toolchains"]["apple"]["minimum_ios_sdk_major"',
        '"toolchains"]["apple"]["deployment_target"',
        "DTXcodeBuild",
        "DTSDKName",
        "MinimumOSVersion",
        '"xcrun", "vtool", "-show-build"',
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
        "validate_ios_artifact.sh",
        "validate_release_system.sh",
    ):
        script = (ROOT / "scripts" / "release" / name).read_text(encoding="utf-8")
        for token in ("trap 'cleanup $?' EXIT", "trap 'exit 130' INT", "trap 'exit 143' TERM"):
            if token not in script:
                fail(f"{name} does not preserve exit/signal status during cleanup: {token!r}")
    upload = (ROOT / "scripts" / "release" / "upload_ios_candidate.sh").read_text(encoding="utf-8")
    if 'export API_PRIVATE_KEYS_DIR="$temporary_dir/private_keys"' not in upload or "export HOME=" in upload:
        fail("Apple upload does not use the supported scoped API-key directory")
    if 'rm -f "$raw_log"' not in upload:
        fail("Apple upload can retain its raw response after completion")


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
    if variants != [("android", "ubuntu-24.04", "github-sign-android"), ("macos-arm64", "macos-15", "github-sign-macos"),
                    ("macos-x64", "macos-15-intel", "github-sign-macos"), ("windows-x64", "windows-2025", "github-sign-windows"),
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
    if any(word in publication for word in ("gradlew", "setup-java", "notarytool", "signtool", "desktop_package", "sign_distribution")):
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
        "build": {"contents": "read", "actions": "read", "id-token": "write", "attestations": "write"},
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
    if matrix != [("android", "ubuntu-24.04"), ("macos-arm64", "macos-15"), ("macos-x64", "macos-15-intel"),
                  ("windows-x64", "windows-2025"), ("linux-x64", "ubuntu-24.04")]:
        fail("Public testing needs every native platform on its reviewed host")
    for token in ("needs: preflight", "if: needs.preflight.outputs.mode == 'build'", "fail-fast: false",
                  "distribution: temurin", "java-version: '21'", "check-latest: false",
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
    if any(word in publication for word in ("gradlew", "setup-java", "notarytool", "signtool", "desktop_package", "sign_distribution")):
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
    verify_apple_linux_setup_action(APPLE_LINUX_SETUP_ACTION.read_text(encoding="utf-8"))
    print("release workflow contract: PASS")
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except RuntimeError as error:
        print(f"release workflow contract: FAIL: {error}", file=sys.stderr)
        raise SystemExit(2)
