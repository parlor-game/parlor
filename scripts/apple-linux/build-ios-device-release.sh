#!/usr/bin/env bash
# Build the unsigned Parlor iOS device (arm64) Release app on ubuntu-24.04 with xtool and
# kotlin-linux-apple, replacing the retired `xcodebuild archive -destination generic/platform=iOS`.
# Run it after the IosArm64 compile/Detekt cycle and the optimized framework link so xtool's
# Gradle bridge reuses that link; every Gradle JVM it starts is --no-daemon.
#
# Usage: build-ios-device-release.sh EVIDENCE_DIR
# Output: xtool/Parlor.app (+ xtool/Parlor.app.dSYM), unsigned, with the Xcode/SDK identity it was
# compiled against stamped into Info.plist; evidence in EVIDENCE_DIR. No signing input is read.
set -euo pipefail
evidence=${1:?evidence dir}
here=$(cd "$(dirname "$0")" && pwd)
mkdir -p "$evidence"

restore_overlay() {
  local rc=$?
  python3 -B "$here/overlay-restore.py" || rc=1
  exit "$rc"
}
trap restore_overlay EXIT
# shellcheck source=scripts/apple-linux/kotlin-apple-env.sh
source "$here/kotlin-apple-env.sh" ios_arm64
python3 -B "$here/release-spec.py" "$DARWINKIT/qualification/integrations/option-a/parlor/xtool.yml" xtool.yml
cp xtool.yml "$evidence/xtool-release-device.yml"
rm -rf xtool/Parlor.app xtool/Parlor.app.dSYM
xtool dev build --configuration release --triple arm64-apple-ios \
  --receipt .option-a/receipt-release-device.json 2>&1 | tee "$evidence/xtool-release-device-build.log"
cp .option-a/receipt-release-device.json "$evidence/xtool-release-device-receipt.json"

app=xtool/Parlor.app
test -x "$app/Parlor"
test -d xtool/Parlor.app.dSYM
python3 -B "$here/plist-lint.py" "$app/Info.plist"
# xtool records no DT* toolchain keys; stamp the exact Xcode 27.2 SDK identity it compiled against.
python3 -B scripts/release/ios_candidate_linux.py stamp-sdk-metadata --app "$app" \
  --sdk "$BUILD_ROOT/Xcode.app/Contents/Developer/Platforms/iPhoneOS.platform/Developer/SDKs/iPhoneOS.sdk" \
  --xcode "$BUILD_ROOT/Xcode.app" --inputs-manifest "$APPLE_INPUTS_DIR/manifest.json" \
  --evidence "$evidence/ios-device-sdk-metadata.json"
python3 -B scripts/apple-linux/plist-lint.py "$app/Info.plist"
file "$app/Parlor" | tee "$evidence/xtool-device-binary.txt"
/usr/lib/llvm-20/bin/llvm-lipo "$app/Parlor" -verify_arch arm64
sha256sum "$app/Parlor" | tee "$evidence/xtool-device-binary.sha256"
