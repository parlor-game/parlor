#!/usr/bin/env bash
# Build the Parlor iOS Simulator (arm64) Debug .app on ubuntu-24.04 with xtool and kotlin-linux-apple.
# Env: see kotlin-apple-env.sh, plus EXPORT_DIR (must not exist; receives simulator-app.tar,
# app.sha256 and build-receipt.json).
set -euo pipefail
umask 077
: "${EXPORT_DIR:?}"
# shellcheck source=scripts/apple-linux/kotlin-apple-env.sh
source "$(dirname "$0")/kotlin-apple-env.sh" ios_simulator_arm64
export PHASE=app
xtool dev build --configuration debug --triple arm64-apple-ios-simulator --receipt .option-a/receipt.json
export PACKAGE_SDK_TREE="$BUILD_ROOT/Xcode.app"
python3 "$OPTION_A/check_bundle.py"
ls -la "$EXPORT_DIR"
