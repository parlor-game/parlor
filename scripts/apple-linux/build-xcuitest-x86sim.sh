#!/usr/bin/env bash
# Build iosApp's XCUITest bundle (iosAppUITests-Runner.app + .xctestrun) on ubuntu-24.04 with x86sim's
# Swift Build `xcodebuild` stand-in. Products stay on the runner: the runner bundle embeds Apple's
# XCTRunner and XCTest frameworks, so it is never uploaded.
# Usage: build-xcuitest-x86sim.sh FRAMEWORK_TAR XTOOL_APP OUT EVIDENCE
#   FRAMEWORK_TAR tar holding the Gradle-linked debug ComposeApp.framework (Headers + Modules)
#   XTOOL_APP     the xtool-built Parlor.app from the same commit; it replaces the Swift Build app
#                 (Swift Build skips the Kotlin embed phase, so its app has no ComposeApp.framework)
#   OUT           empty directory; receives Products/ and Platforms (symlink to the SDK platforms)
#   EVIDENCE      directory for logs and checksums
# Env: APPLE_INPUTS_DIR, BUILD_ROOT (from linux-apple-setup), Q (pinned qualification checkout)
# Adapted from ios-linux/ios-linux-qualification scripts/qualification/x86sim-xcuitest-build.sh (MIT).
set -euo pipefail
framework_tar=$1
xtool_app=$2
out=$3
evidence=$4
: "${APPLE_INPUTS_DIR:?}" "${BUILD_ROOT:?}" "${Q:?}"
[[ $(uname -sm) == 'Linux x86_64' ]]
mkdir -p "$evidence" "$BUILD_ROOT/Xcode.app"
mkdir -m 700 "$out"
export TMPDIR="$BUILD_ROOT/tmp"
mkdir -p "$TMPDIR"

xcode="$BUILD_ROOT/Xcode.app"
tar --warning=no-unknown-keyword --zstd -xf "$APPLE_INPUTS_DIR/xcode-sdk-input.tar.zst" -C "$xcode"
platforms="$xcode/Contents/Developer/Platforms"
agents="$platforms/iPhoneSimulator.platform/Developer/Library/Xcode/Agents"
test -d "$agents/XCTRunner.app"

xtool sdk install --slim "$xcode" 2>&1 | tail -n 20 | tee "$evidence/sdk-install.log"
bundle="${XDG_CONFIG_HOME:-$HOME/.config}/swiftpm/swift-sdks/darwin.artifactbundle"
test -d "$bundle"
template="$bundle/Developer/Platforms/iPhoneSimulator.platform/Developer/Library/Xcode/Agents/XCTRunner.app"
if [[ -d "$template" ]]; then
  echo 'xctrunner=retained-by-sdk-setup' > "$evidence/xctrunner-provenance.txt"
else
  mkdir -p "$(dirname "$template")"
  cp -a "$agents/XCTRunner.app" "$template"
  echo 'xctrunner=copied-from-authorized-xcode-sdk' > "$evidence/xctrunner-provenance.txt"
fi
if [[ -f "$agents/xctest" ]]; then
  install -Dm755 "$agents/xctest" "$(dirname "$template")/xctest"
fi
sim_root=$(jq -er '.targetTriples["arm64-apple-ios-simulator"].sdkRootPath' "$bundle/swift-sdk.json")
for framework in XCTest XCTestCore XCUIAutomation; do
  find "$bundle/$sim_root" "$bundle/Developer" -maxdepth 8 -type d -name "$framework.framework" -print -quit
done | tee "$evidence/xctest-frameworks.txt"

# Swift Build runs script phases in a bubblewrap user namespace.
bash "$Q/scripts/setup/x86sim-userns.sh"
command -v bwrap >/dev/null || sudo apt-get install -y --no-install-recommends bubblewrap
bwrap --unshare-user --ro-bind / / -- /usr/bin/true

x86sim dev setup swiftbuild 2>&1 | tail -n 40 | tee "$evidence/swiftbuild-setup.log"
dev_bin="$HOME/.local/share/x86sim-dev/bin"
ls -1 "$dev_bin" > "$evidence/dev-bin.txt" 2>&1 || true
# iosApp's "Copy Localized App Metadata" phase calls /usr/bin/plutil and /usr/libexec/PlistBuddy by
# absolute path; on this disposable runner point the missing ones at x86sim's plist tools
# (`x86sim tool NAME`), which only its CocoaPods shim dir and dev bin dir carry. plutil goes through
# plutil-shim.py, which converts .strings files x86sim's plutil cannot read (ios-linux/ios-on-linux#15).
: "${X86SIM_BIN:?}"
shim=$(realpath -e "$(dirname "$0")/plutil-shim.py")
if [[ ! -e /usr/bin/plutil ]]; then
  printf '#!/bin/sh\nX86SIM_BIN=%q exec /usr/bin/python3 -I %q "$@"\n' "$X86SIM_BIN" "$shim" |
    sudo tee /usr/bin/plutil > /dev/null
  sudo chmod 755 /usr/bin/plutil
  echo '/usr/bin/plutil -> plutil-shim.py (x86sim tool plutil)' >> "$evidence/absolute-tool-shims.txt"
fi
if [[ ! -e /usr/libexec/PlistBuddy ]]; then
  printf '#!/bin/sh\nexec %q tool PlistBuddy "$@"\n' "$X86SIM_BIN" | sudo tee /usr/libexec/PlistBuddy > /dev/null
  sudo chmod 755 /usr/libexec/PlistBuddy
  echo '/usr/libexec/PlistBuddy -> x86sim tool PlistBuddy' >> "$evidence/absolute-tool-shims.txt"
fi

# The Xcode project's FRAMEWORK_SEARCH_PATHS: composeApp/build/xcode-frameworks/$(CONFIGURATION)/$(SDK_NAME),
# where SDK_NAME carries the SDK version (iphonesimulator27.2), as embedAndSignAppleFrameworkForXcode writes it.
OVERRIDE_KOTLIN_BUILD_IDE_SUPPORTED=YES x86sim tool xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp \
  -configuration Debug -sdk iphonesimulator -destination 'generic/platform=iOS Simulator' -showBuildSettings \
  > "$evidence/build-settings.txt" 2>&1
# x86sim's -showBuildSettings omits SDK_NAME (ios-linux/ios-on-linux#14): derive it from SDKROOT.
sdk_name=$(awk -F' = ' '{key=$1; gsub(/^[[:space:]]+|[[:space:]]+$/, "", key); if (key == "SDK_NAME") {print $2; exit}}' \
  "$evidence/build-settings.txt")
if [[ -z $sdk_name ]]; then
  sdkroot=$(awk -F' = ' '{key=$1; gsub(/^[[:space:]]+|[[:space:]]+$/, "", key); if (key == "SDKROOT") {print $2; exit}}' \
    "$evidence/build-settings.txt")
  sdk_name=$(basename "$sdkroot" .sdk | tr '[:upper:]' '[:lower:]')
fi
[[ $sdk_name =~ ^iphonesimulator[0-9]+(\.[0-9]+)*$ ]]
echo "sdk_name=$sdk_name" | tee "$evidence/sdk-name.txt"
frameworks="composeApp/build/xcode-frameworks/Debug/$sdk_name"
rm -rf "$frameworks"
mkdir -p "$frameworks"
tar -xf "$framework_tar" -C "$frameworks"
test -d "$frameworks/ComposeApp.framework/Headers"
test -d "$frameworks/ComposeApp.framework/Modules"

derived="$BUILD_ROOT/xcuitest-derived"
export X86SIM_XCODEBUILD_NOTES="$evidence/xcodebuild-notes.txt"
build_exit=0
OVERRIDE_KOTLIN_BUILD_IDE_SUPPORTED=YES /usr/bin/time -p timeout 1800 x86sim tool xcodebuild -verbose \
  -project iosApp/iosApp.xcodeproj -scheme iosApp -configuration Debug -sdk iphonesimulator \
  -destination 'generic/platform=iOS Simulator' -derivedDataPath "$derived" ARCHS=arm64 \
  OVERRIDE_KOTLIN_BUILD_IDE_SUPPORTED=YES build-for-testing \
  > "$evidence/build-for-testing.log" 2>&1 || build_exit=$?
tail -n 150 "$evidence/build-for-testing.log"
printf 'build_exit=%s\n' "$build_exit" | tee "$evidence/build-exit.txt"
test "$build_exit" -eq 0

products="$derived/Build/Products"
plan=$(find "$products" -maxdepth 1 -name '*.xctestrun' -type f -print -quit)
test -s "$plan"
runner=$(find "$products" -type d -name iosAppUITests-Runner.app -print -quit)
test -d "$runner/PlugIns/iosAppUITests.xctest"
app="$products/Debug-iphonesimulator/Parlor.app"
test -d "$app"
find "$products" -maxdepth 3 | sort > "$evidence/products-tree.txt"
cp "$plan" "$evidence/$(basename "$plan")"
# Run against the xtool app (same commit, same bundle id) that the runtime and UI-flow jobs prove.
plist_value() {
  python3 -I -c 'import plistlib,sys; print(plistlib.load(open(sys.argv[1],"rb"))[sys.argv[2]])' "$1/Info.plist" "$2"
}
test "$(plist_value "$app" CFBundleIdentifier)" = me.parlor.ios.debug
test "$(plist_value "$xtool_app" CFBundleIdentifier)" = me.parlor.ios.debug
rm -rf "$app"
cp -a "$xtool_app" "$app"
sha256sum "$runner/PlugIns/iosAppUITests.xctest/iosAppUITests" "$app/$(plist_value "$app" CFBundleExecutable)" \
  > "$evidence/products.sha256"
mv "$products" "$out/Products"
ln -s "$platforms" "$out/Platforms"
