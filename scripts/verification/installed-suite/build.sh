#!/usr/bin/env bash
set -euo pipefail
suite_dir="$(dirname "$0")"
package="$RUNNER_TEMP/parlor-package"
[[ "$(git rev-parse HEAD)" == "$GITHUB_SHA" ]]
git diff --quiet HEAD

if [[ "$TARGET" == android ]]; then
  "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" "platforms;android-37.0" "build-tools;36.0.0"
  ./gradlew :composeApp:assembleDebug --dependency-verification=strict --no-configuration-cache
  app=composeApp/build/outputs/apk/debug/composeApp-debug.apk
  "$ANDROID_HOME/build-tools/36.0.0/apksigner" verify "$app"
  [[ "$("$ANDROID_HOME/cmdline-tools/latest/bin/apkanalyzer" manifest application-id "$app")" == me.parlor.android.debug ]]
else
  # The arm64 Simulator Debug app, built by xtool + kotlin-linux-apple on ubuntu-24.04 and run in x86sim.
  [[ "$(uname -sm)" == "Linux x86_64" ]]
  export EXPORT_DIR="$RUNNER_TEMP/apple-linux-export"
  bash scripts/apple-linux/build-ios-simulator-app.sh
  (cd "$EXPORT_DIR" && sha256sum -c app.sha256)
  built="$RUNNER_TEMP/parlor-built"
  mkdir -m 700 "$built"
  tar -xf "$EXPORT_DIR/simulator-app.tar" -C "$built"
  app="$built/Parlor.app"
  [[ -d "$app" && ! -L "$app" ]]
  [[ "$(find "$built" -mindepth 1 -maxdepth 1 | wc -l)" == 1 ]]
fi

git diff --quiet HEAD
python3 "$suite_dir/packages.py" "$TARGET" "$package" "$app"
