#!/usr/bin/env bash
# Build the unsigned Parlor iOS Simulator (arm64) Release wrapper on ubuntu-24.04 with xtool and
# kotlin-linux-apple, replacing `xcodebuild -configuration Release ARCHS=arm64 ONLY_ACTIVE_ARCH=YES
# CODE_SIGNING_ALLOWED=NO`. Compile and Apple Detekt run first in a daemon JVM that is then
# stopped; xtool's optimized framework link runs in its own --no-daemon JVM with a modest heap.
#
# Usage: build-ios-release-simulator.sh EVIDENCE_DIR
# Output: xtool/Parlor.app (+ xtool/Parlor.app.dSYM) in the checkout; evidence in EVIDENCE_DIR.
set -euo pipefail
evidence=${1:?evidence dir}
here=$(cd "$(dirname "$0")" && pwd)
mkdir -p "$evidence"
log="$evidence/gradle-release-simulator-compile.log"
bash "$here/gradle-apple.sh" ios_simulator_arm64 :composeApp:compileKotlinIosSimulatorArm64 \
  detektIosSimulatorArm64Main detektIosSimulatorArm64Test 2>&1 | tee "$log"
bash "$here/assert-gradle-tasks-ran.sh" "$log" '!compileKotlinIosSimulatorArm64' detektIosSimulatorArm64Main \
  detektIosSimulatorArm64Test
# Return the compile daemon's heap to Linux before the optimized link JVM starts.
./gradlew --stop

restore_overlay() {
  local rc=$?
  python3 -B "$here/overlay-restore.py" || rc=1
  exit "$rc"
}
trap restore_overlay EXIT
# shellcheck source=scripts/apple-linux/kotlin-apple-env.sh
source "$here/kotlin-apple-env.sh" ios_simulator_arm64
python3 -B "$here/release-spec.py" "$DARWINKIT/qualification/integrations/option-a/parlor/xtool.yml" xtool.yml
cp xtool.yml "$evidence/xtool-release-simulator.yml"
rm -rf xtool/Parlor.app xtool/Parlor.app.dSYM
xtool dev build --configuration release --triple arm64-apple-ios-simulator \
  --receipt .option-a/receipt-release.json 2>&1 | tee "$evidence/xtool-release-build.log"
cp .option-a/receipt-release.json "$evidence/xtool-release-receipt.json"
grep -E '^(MemTotal|MemAvailable|SwapTotal|SwapFree):' /proc/meminfo | tee "$evidence/meminfo-after-link.txt"

app=xtool/Parlor.app
test -x "$app/Parlor"
python3 -B "$here/plist-lint.py" "$app/Info.plist"
# xtool records no DT* toolchain keys; stamp the exact simulator SDK and Xcode 27.2 identity it compiled against.
python3 -B scripts/release/ios_candidate_linux.py stamp-sdk-metadata --app "$app" --platform iphonesimulator \
  --sdk "$(jq -er .destination.sdkRootPath .option-a/receipt-release.json)" \
  --xcode "$BUILD_ROOT/Xcode.app" --inputs-manifest "$APPLE_INPUTS_DIR/manifest.json" \
  --evidence "$evidence/ios-simulator-sdk-metadata.json"
python3 -B "$here/plist-lint.py" "$app/Info.plist"
python3 -B - "$app/Info.plist" <<'PY'
import plistlib, re, sys
info = plistlib.loads(open(sys.argv[1], "rb").read())
text = open("config/parlor-version.xcconfig", encoding="utf-8").read()
version = re.search(r"(?m)^PARLOR_VERSION_NAME = (\S+)$", text).group(1)
build = re.search(r"(?m)^PARLOR_BUILD_NUMBER = (\S+)$", text).group(1)
expected = {"CFBundleIdentifier": "me.parlor.ios", "CFBundleShortVersionString": version, "CFBundleVersion": build}
wrong = {key: info.get(key) for key, value in expected.items() if info.get(key) != value}
if wrong:
    raise SystemExit(f"Release identity/version mismatch: {wrong}")
PY
file "$app/Parlor" | tee "$evidence/xtool-binary.txt"
sha256sum "$app/Parlor" | tee "$evidence/xtool-binary.sha256"
python3 -B scripts/verification/third_party_notices.py --package "$app" --json > "$evidence/ios-release-notices.json"
