#!/usr/bin/env bash
# Build the Parlor iOS Simulator (arm64) Debug .app on an ubuntu-24.04 runner with xtool and the
# kotlin-linux-apple Kotlin/Native overlay. Inputs come from the private encrypted Apple input store.
#
# Env:
#   Q                  pinned checkout of ios-linux/ios-linux-qualification (overlay + option-a sources)
#   APPLE_INPUTS_DIR   directory produced by receive-inputs.sh (xcode-sdk-input.tar.zst, manifest.json)
#   BUILD_ROOT         empty, job-private work directory on a large volume
#   EXPORT_DIR         receives simulator-app.tar, app.sha256 and build-receipt.json
#   XTOOL_REF/SIM_REF  identities of the pinned public xtool and x86sim releases (recorded in receipts)
set -euo pipefail
umask 077
[[ ${GITHUB_ACTIONS:-} == true && $(uname -sm) == 'Linux x86_64' ]]
: "${Q:?}" "${APPLE_INPUTS_DIR:?}" "${BUILD_ROOT:?}" "${EXPORT_DIR:?}" "${XTOOL_REF:?}" "${SIM_REF:?}"

export KOTLIN_LINUX_APPLE="$Q/integrations/kotlin-linux-apple"
option_a="$Q/integrations/option-a"
export APP=parlor PHASE=app KOTLIN_VERSION=2.4.10 IOS_MIN=16.0
export SOURCE_REPOSITORY=${GITHUB_REPOSITORY:-parlor-game/parlor}
grep -Fx 'KOTLIN_VERSION=2.4.10' "$option_a/parlor/pin.env" >/dev/null
grep -Eq '^kotlin = "2\.4\.10"$' gradle/libs.versions.toml
grep -Eq 'gradle-8\.13-bin\.zip' gradle/wrapper/gradle-wrapper.properties

root=$BUILD_ROOT
export TMPDIR="$root/tmp" XDG_CONFIG_HOME="$root/config" XDG_CACHE_HOME="$root/cache"
export KONAN_DATA_DIR="$root/konan" XTOOL_WORK="$root/work"
export LLVM_HOME=/usr/lib/llvm-20 APPLE_TOOLCHAIN="$root/toolchain"
mkdir -p "$TMPDIR" "$XDG_CONFIG_HOME" "$root/Xcode.app"

tar --warning=no-unknown-keyword --zstd -xf "$APPLE_INPUTS_DIR/xcode-sdk-input.tar.zst" -C "$root/Xcode.app"
SDK_XCODE_BUILD=$(jq -er '.xcode_build' "$APPLE_INPUTS_DIR/manifest.json")
export SDK_XCODE_BUILD

usr="$root/Xcode.app/Contents/Developer/Toolchains/XcodeDefault.xctoolchain/usr"
xtool sdk install --slim "$root/Xcode.app"
bundle="$XDG_CONFIG_HOME/swiftpm/swift-sdks/darwin.artifactbundle"
export LD64_LLD="$bundle/toolset/bin/orig/ld64.lld"
test -x "$LD64_LLD"
bash "$KOTLIN_LINUX_APPLE/scripts/toolchain.sh" "$APPLE_TOOLCHAIN" "$LLVM_HOME" "$usr"
sdk=$(jq -er --arg triple arm64-apple-ios-simulator '.targetTriples[$triple].sdkRootPath' "$bundle/swift-sdk.json")
SDKROOT=$(realpath -e "$bundle/$sdk")
[[ $SDKROOT == "$root/"* ]]
export SDKROOT
XTOOL_INPUT_DIGEST=$( { jq -r .sdk_sha256 "$APPLE_INPUTS_DIR/manifest.json"; printf '%s\n' "$XTOOL_REF" "$SIM_REF"; \
  sha256sum "$LLVM_HOME/bin/clang"; } | sha256sum | cut -d' ' -f1)
export XTOOL_INPUT_DIGEST

# Equivalent of option-a/run for the current checkout (not a re-fetched pinned commit).
export XTOOL_KONAN_TARGET=ios_simulator_arm64
export XTOOL_NATIVE_TOOL="$KOTLIN_LINUX_APPLE/scripts/native-tool"
export PATH="$PATH:$LLVM_HOME/bin"
mkdir -p "$XTOOL_WORK"
"$KOTLIN_LINUX_APPLE/scripts/build-fast.sh"
"$KOTLIN_LINUX_APPLE/scripts/prepare.sh"
mkdir -p .option-a
install -m 755 "$option_a/gradle-bridge" .option-a/gradle-bridge
cp "$option_a/parlor/compat.init.gradle" .option-a/compat.init.gradle
cp "$option_a/parlor/xtool.yml" xtool.yml
python3 "$option_a/overlay-verification.py"
unset XTOOL_ACTOOL XTOOL_IBTOOL
xtool dev build --configuration debug --triple arm64-apple-ios-simulator --receipt .option-a/receipt.json

export PACKAGE_SDK_TREE="$root/Xcode.app"
python3 "$option_a/check_bundle.py"
ls -la "$EXPORT_DIR"
