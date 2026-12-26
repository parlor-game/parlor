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
# Env: APPLE_INPUTS_DIR, BUILD_ROOT, DARWINKIT (pinned ios-linux/darwinkit checkout; from linux-apple-setup)
# Adapted from ios-linux/darwinkit qualification/scripts/qualification/x86sim-xcuitest-build.sh (MIT).
set -euo pipefail
framework_tar=$1
xtool_app=$2
out=$3
evidence=$4
: "${APPLE_INPUTS_DIR:?}" "${BUILD_ROOT:?}" "${DARWINKIT:?}"
[[ $(uname -sm) == 'Linux x86_64' ]]
mkdir -p "$evidence" "$BUILD_ROOT/Xcode.app"
mkdir -m 700 "$out"
export TMPDIR="$BUILD_ROOT/tmp"
mkdir -p "$TMPDIR"

xcode="$BUILD_ROOT/Xcode.app"
# Reuse the decrypted Xcode SDK tree and slim Darwin artifactbundle if kotlin-apple-env.sh
# already staged them in this same job, avoiding a duplicate multi-GB extraction and SDK install.
if [[ ! -e "$BUILD_ROOT/.kotlin-apple-sdk-ready" ]]; then
  tar --warning=no-unknown-keyword -I 'zstd -T0' -xf "$APPLE_INPUTS_DIR/xcode-sdk-input.tar.zst" -C "$xcode"
fi
platforms="$xcode/Contents/Developer/Platforms"
agents="$platforms/iPhoneSimulator.platform/Developer/Library/Xcode/Agents"
test -d "$agents/XCTRunner.app"

default_bundle="${XDG_CONFIG_HOME:-$HOME/.config}/swiftpm/swift-sdks/darwin.artifactbundle"
staged_bundle="$BUILD_ROOT/config/swiftpm/swift-sdks/darwin.artifactbundle"
if [[ -d "$staged_bundle" && ! -d "$default_bundle" ]]; then
  mkdir -p "$(dirname "$default_bundle")" "$HOME/.cache/xtool"
  ln -s "$staged_bundle" "$default_bundle"
  shopt -s nullglob
  for vp in "$BUILD_ROOT/cache/xtool/"*.xtoolsdk.version.plist; do
    cp -n "$vp" "$HOME/.cache/xtool/" || true
  done
  shopt -u nullglob
  echo "reused slim Darwin SDK bundle from $staged_bundle" | tee "$evidence/sdk-install.log"
elif [[ ! -d "$default_bundle" ]]; then
  xtool sdk install --slim "$xcode" 2>&1 | tail -n 20 | tee "$evidence/sdk-install.log"
else
  echo "reused existing Darwin SDK bundle at $default_bundle" | tee "$evidence/sdk-install.log"
fi
bundle="$default_bundle"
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
bash "$DARWINKIT/qualification/scripts/setup/x86sim-userns.sh"
command -v bwrap >/dev/null || sudo apt-get install -y --no-install-recommends bubblewrap
bwrap --unshare-user --ro-bind / / -- /usr/bin/true

x86sim dev setup swiftbuild 2>&1 | tail -n 40 | tee "$evidence/swiftbuild-setup.log"
dev_bin="$HOME/.local/share/x86sim-dev/bin"
ls -1 "$dev_bin" > "$evidence/dev-bin.txt" 2>&1 || true
# iosApp's "Copy Localized App Metadata" phase calls /usr/bin/plutil and /usr/libexec/PlistBuddy by
# absolute path, and Swift Build's settings resolution reads the SDK bundle's plists through them too
# (without them -showBuildSettings reports a placeholder Xcode 27.0 SDK). On this disposable runner link
# both paths straight to darwinkit x86sim's native plist tools in its dev bin dir.
for tool in /usr/bin/plutil /usr/libexec/PlistBuddy; do
  native="$dev_bin/$(basename "$tool")"
  test -x "$native"
  if [[ ! -e "$tool" ]]; then
    sudo ln -s "$native" "$tool"
    printf '%s -> %s\n' "$tool" "$native" >> "$evidence/absolute-tool-shims.txt"
  fi
done

# The Xcode project's FRAMEWORK_SEARCH_PATHS: composeApp/build/xcode-frameworks/$(CONFIGURATION)/$(SDK_NAME),
# where SDK_NAME carries the SDK version (iphonesimulator27.2), as embedAndSignAppleFrameworkForXcode writes it.
OVERRIDE_KOTLIN_BUILD_IDE_SUPPORTED=YES timeout 180 x86sim tool xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp \
  -configuration Debug -sdk iphonesimulator -destination 'generic/platform=iOS Simulator' -showBuildSettings \
  > "$evidence/build-settings.txt" 2>&1
sdk_name=$(awk -F' = ' '{key=$1; gsub(/^[[:space:]]+|[[:space:]]+$/, "", key); if (key == "SDK_NAME") {print $2; exit}}' \
  "$evidence/build-settings.txt")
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
