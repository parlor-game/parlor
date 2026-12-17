#!/usr/bin/env bash
# Swift host acceptance on ubuntu-24.04: build the Debug app with xtool + kotlin-linux-apple, build
# iosAppUITests with x86sim's Swift Build `xcodebuild`, check the effective Debug/Release identities
# and run the complete XCUITest suite in the cycle-owned x86sim device. Replaces
# `xcodebuild -scheme iosApp -configuration Debug -sdk iphonesimulator test` on macOS.
# Usage: run-swift-host-x86sim.sh DEVICE EVIDENCE_DIR
# Env: RUNNER_TEMP, DARWINKIT, APPLE_INPUTS_DIR, BUILD_ROOT (linux-apple-setup); the pinned darwinkit
# x86sim CI scripts checked out at .deps/darwinkit-skills.
# Exports the inspected simulator app (no XCTest material) to $RUNNER_TEMP/apple-linux-export.
set -euo pipefail
device=${1:?device}
evidence=${2:?evidence dir}
: "${RUNNER_TEMP:?}" "${DARWINKIT:?}"
here=$(cd "$(dirname "$0")" && pwd)
bundle_id=me.parlor.ios.debug
mkdir -p "$evidence"

export_dir="$RUNNER_TEMP/apple-linux-export"
EXPORT_DIR="$export_dir" bash "$here/build-ios-simulator-app.sh" 2>&1 | tee "$evidence/xtool-debug-build.log"
cp "$export_dir/build-receipt.json" "$evidence/xtool-debug-build-receipt.json"
framework_tar="$RUNNER_TEMP/compose-framework.tar"
bash "$here/export-compose-framework.sh" "$framework_tar"
# Return the app build's Gradle heap to Linux before Swift Build and the simulator start.
./gradlew --stop

unpacked="$RUNNER_TEMP/simulator-app"
mkdir -m 700 "$unpacked"
(cd "$export_dir" && sha256sum -c app.sha256)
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
  OVERRIDE_KOTLIN_BUILD_IDE_SUPPORTED=YES x86sim tool xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp \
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

bash "$here/boot-x86sim.sh" "$device" "$evidence"
plan=$(find "$input/Products" -maxdepth 1 -name '*.xctestrun' -print -quit)
test -n "$plan"
touch "$evidence/.launch-marker"
rc=0
timeout 5400 x86sim test "$device" --xctestrun "$plan" --platform "$input/Platforms" \
  --timeout 5100 --out "$input/results" --junit "$evidence/xcuitest.xml" 2>&1 | tee "$evidence/xcuitest.log" || rc=$?
printf 'xcuitest_exit=%s\n' "$rc" | tee "$evidence/xcuitest-exit.txt"
cp "$input/results/results.json" "$evidence/results.json" 2>/dev/null || true
bash .deps/darwinkit-skills/skills/ios-build-and-run-on-linux/scripts/collect-x86sim-crashes.sh \
  --since "$evidence/.launch-marker" --bundle-id "$bundle_id" --out "$evidence" --fail-on-app-crash
test "$rc" -eq 0
python3 -B "$DARWINKIT/qualification/scripts/qualification/require-junit-execution.py" "$evidence/xcuitest.xml"
