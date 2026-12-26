#!/usr/bin/env bash
# Swift host acceptance on ubuntu-24.04: consume the inspected Debug simulator app (or build it
# when run standalone), build iosAppUITests with x86sim's Swift Build `xcodebuild`, verify Debug
# and Release identities, await the overlapped x86sim runtime fetch, and run the XCUITest suite
# (or one deterministic shard verified against iosApp/iosAppUITests/*.swift) in the cycle-owned
# x86sim device.
#
# Usage: run-swift-host-x86sim.sh EVIDENCE_DIR [--app-export DIR] [--shard K/N] [--device NAME]
# Env: RUNNER_TEMP, DARWINKIT, APPLE_INPUTS_DIR, BUILD_ROOT (linux-apple-setup); the pinned darwinkit
# x86sim CI scripts checked out at .deps/darwinkit-skills.
set -euo pipefail

evidence=${1:?evidence dir}
shift
app_export=""
shard_spec=""
device=""
while (( $# > 0 )); do
  case "$1" in
    --app-export) app_export=$2; shift 2 ;;
    --shard) shard_spec=$2; shift 2 ;;
    --device) device=$2; shift 2 ;;
    *) echo "unknown argument: $1" >&2; exit 2 ;;
  esac
done

: "${RUNNER_TEMP:?}" "${DARWINKIT:?}"
here=$(cd "$(dirname "$0")" && pwd)
bundle_id=me.parlor.ios.debug
mkdir -p "$evidence"

if [[ -n $app_export ]]; then
  export_dir=$app_export
  cp "$export_dir/build-receipt.json" "$evidence/xtool-debug-build-receipt.json"
  (cd "$export_dir" && sha256sum -c app.sha256 && sha256sum -c compose-framework.sha256)
  framework_tar="$export_dir/compose-framework.tar"
else
  export_dir="$RUNNER_TEMP/apple-linux-export"
  EXPORT_DIR="$export_dir" bash "$here/build-ios-simulator-app.sh" 2>&1 | tee "$evidence/xtool-debug-build.log"
  cp "$export_dir/build-receipt.json" "$evidence/xtool-debug-build-receipt.json"
  framework_tar="$RUNNER_TEMP/compose-framework.tar"
  bash "$here/export-compose-framework.sh" "$framework_tar"
  # Return the app build's Gradle heap to Linux before Swift Build and the simulator start.
  ./gradlew --stop
  (cd "$export_dir" && sha256sum -c app.sha256)
fi

unpacked="$RUNNER_TEMP/simulator-app"
mkdir -m 700 "$unpacked"
tar -xf "$export_dir/simulator-app.tar" -C "$unpacked"
app=$(find "$unpacked" -maxdepth 1 -name '*.app' -type d | head -n1)
test -n "$app"

input="$RUNNER_TEMP/xcuitest-input"
# x86sim thins XCTest support with llvm-lipo.
export PATH="/usr/lib/llvm-18/bin:$PATH"
bash "$here/build-xcuitest-x86sim.sh" "$framework_tar" "$app" "$input" "$evidence/xcuitest-build"

settings_pids=()
for configuration in Debug Release; do
  settings="$evidence/xcode-${configuration,,}-settings.txt"
  OVERRIDE_KOTLIN_BUILD_IDE_SUPPORTED=YES timeout 180 x86sim tool xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp \
    -configuration "$configuration" -sdk iphonesimulator -destination 'generic/platform=iOS Simulator' \
    -showBuildSettings > "$settings" 2>&1 &
  settings_pids+=("$!")
done
for pid in "${settings_pids[@]}"; do
  wait "$pid"
done
setting() {
  awk -F' = ' '{key=$1; gsub(/^[[:space:]]+|[[:space:]]+$/, "", key); if (key == "PRODUCT_BUNDLE_IDENTIFIER") {print $2; exit}}' "$1"
}
[[ $(setting "$evidence/xcode-debug-settings.txt") == me.parlor.ios.debug ]]
[[ $(setting "$evidence/xcode-release-settings.txt") == me.parlor.ios ]]

# Wait for the overlapped x86sim runtime fetch before creating and booting the cycle-owned device.
bash "$here/await-x86sim-runtime.sh"
if [[ -z $device ]]; then
  device="$(/usr/bin/python3 -B -m scripts.ci.apple_verification_hygiene create-simulator apple-ui)"
fi

bash "$here/boot-x86sim.sh" "$device" "$evidence"
plan=$(find "$input/Products" -maxdepth 1 -name '*.xctestrun' -print -quit)
test -n "$plan"

shard_args=()
if [[ -n $shard_spec ]]; then
  mapfile -t shard_tests < <(python3 -B "$here/xcuitest-shards.py" plan --root "$PWD" --shard "$shard_spec")
  test "${#shard_tests[@]}" -gt 0
  for test_id in "${shard_tests[@]}"; do
    shard_args+=(--only-testing "$test_id")
  done
  printf '%s\n' "${shard_tests[@]}" > "$evidence/shard-plan.txt"
fi

touch "$evidence/.launch-marker"
rc=0
timeout 5400 x86sim test "$device" --xctestrun "$plan" --platform "$input/Platforms" \
  "${shard_args[@]}" \
  --timeout 5100 --out "$input/results" --junit "$evidence/xcuitest.xml" 2>&1 | tee "$evidence/xcuitest.log" || rc=$?
printf 'xcuitest_exit=%s\n' "$rc" | tee "$evidence/xcuitest-exit.txt"
cp "$input/results/results.json" "$evidence/results.json" 2>/dev/null || true
bash .deps/darwinkit-skills/skills/ios-build-and-run-on-linux/scripts/collect-x86sim-crashes.sh \
  --since "$evidence/.launch-marker" --bundle-id "$bundle_id" --out "$evidence" --fail-on-app-crash
test "$rc" -eq 0
python3 -B "$DARWINKIT/qualification/scripts/qualification/require-junit-execution.py" "$evidence/xcuitest.xml"
if [[ -n $shard_spec ]]; then
  python3 -B "$here/xcuitest-shards.py" verify-shard --root "$PWD" --shard "$shard_spec" \
    --junit "$evidence/xcuitest.xml" --out "$evidence/xcuitest-shard.json"
fi
