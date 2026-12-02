#!/usr/bin/env bash
set -euo pipefail
suite_dir="$(dirname "$0")"
package="$RUNNER_TEMP/parlor-package"
[[ "$(git rev-parse HEAD)" == "$GITHUB_SHA" ]]
git diff --quiet HEAD

if [[ "$TARGET" == android ]]; then
  "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" "platforms;android-36" "build-tools;36.0.0"
  ./gradlew :composeApp:assembleDebug --dependency-verification=strict --no-configuration-cache
  app=composeApp/build/outputs/apk/debug/composeApp-debug.apk
  "$ANDROID_HOME/build-tools/36.0.0/apksigner" verify "$app"
  [[ "$("$ANDROID_HOME/cmdline-tools/latest/bin/apkanalyzer" manifest application-id "$app")" == me.parlor.android.debug ]]
else
  [[ "$(uname -m)" == arm64 ]]
  xcodebuild -version | tee "$RUNNER_TEMP/xcode-version.txt"
  grep -Fxq 'Xcode 26.3' "$RUNNER_TEMP/xcode-version.txt"
  grep -Fxq 'Build version 17C529' "$RUNNER_TEMP/xcode-version.txt"
  entitlements="$RUNNER_TEMP/parlor-lab.entitlements"
  python3 - "$entitlements" <<'PY'
import plistlib
import sys
identity = "UITEST0001.me.parlor.ios.debug"
with open(sys.argv[1], "wb") as output:
    plistlib.dump({"application-identifier": identity, "keychain-access-groups": [identity]}, output)
PY
  xcodebuild -quiet -project iosApp/iosApp.xcodeproj -scheme iosApp -configuration Debug \
    -sdk iphonesimulator -destination 'generic/platform=iOS Simulator' \
    -derivedDataPath "$RUNNER_TEMP/parlor-xcode" ARCHS=arm64 ONLY_ACTIVE_ARCH=YES \
    CODE_SIGNING_ALLOWED=YES CODE_SIGN_IDENTITY=- CODE_SIGN_STYLE=Manual CODE_SIGN_ENTITLEMENTS="$entitlements" build
  app="$RUNNER_TEMP/parlor-xcode/Build/Products/Debug-iphonesimulator/Parlor.app"
  [[ "$(/usr/libexec/PlistBuddy -c 'Print CFBundleIdentifier' "$app/Info.plist")" == me.parlor.ios.debug ]]
  executable=$(/usr/libexec/PlistBuddy -c 'Print CFBundleExecutable' "$app/Info.plist")
  [[ "$(lipo -archs "$app/$executable")" == arm64 ]]
  codesign --verify --strict "$app"
  codesign -d --entitlements :- "$app" > "$RUNNER_TEMP/signed-entitlements.plist"
  [[ "$(/usr/libexec/PlistBuddy -c 'Print application-identifier' "$RUNNER_TEMP/signed-entitlements.plist")" == UITEST0001.me.parlor.ios.debug ]]
  [[ "$(/usr/libexec/PlistBuddy -c 'Print keychain-access-groups:0' "$RUNNER_TEMP/signed-entitlements.plist")" == UITEST0001.me.parlor.ios.debug ]]
fi

git diff --quiet HEAD
python3 "$suite_dir/packages.py" "$TARGET" "$package" "$app"
