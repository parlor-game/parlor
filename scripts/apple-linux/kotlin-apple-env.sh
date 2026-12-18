# shellcheck shell=bash
# Source from bash (`source kotlin-apple-env.sh TARGET`) inside a GitHub Actions ubuntu-24.04 job.
# Prepares the decrypted Xcode 27.2 SDK, xtool's Darwin SDK bundle, the Linux toolchain view and the
# pinned kotlin-linux-apple Kotlin/Native 2.4.20 overlay for exactly one Apple Kotlin/Native target,
# then exports the environment that `.option-a/gradle-bridge` and xtool need.
#
# TARGET: ios_simulator_arm64 | ios_arm64
# Env: DARWINKIT (pinned ios-linux/darwinkit checkout), APPLE_INPUTS_DIR, BUILD_ROOT, DARWINKIT_REF
# Optional: PARLOR_KOTLIN_MAVEN_CACHE (directory holding verified Maven JARs/POMs for build-fast/prepare)
[[ ${GITHUB_ACTIONS:-} == true && $(uname -sm) == 'Linux x86_64' ]]
: "${DARWINKIT:?}" "${APPLE_INPUTS_DIR:?}" "${BUILD_ROOT:?}" "${DARWINKIT_REF:?}"

XTOOL_KONAN_TARGET=$1
case "$XTOOL_KONAN_TARGET" in
  ios_simulator_arm64) apple_sdk_triple=arm64-apple-ios-simulator ;;
  ios_arm64) apple_sdk_triple=arm64-apple-ios ;;
  *) echo "unsupported Kotlin/Native Apple target $XTOOL_KONAN_TARGET" >&2; return 2 ;;
esac
export XTOOL_KONAN_TARGET

export KOTLIN_LINUX_APPLE="$DARWINKIT/integrations/kotlin-linux-apple"
OPTION_A="$DARWINKIT/qualification/integrations/option-a"
export APP=parlor KOTLIN_VERSION=2.4.20 IOS_MIN=16.0
export SOURCE_REPOSITORY=${GITHUB_REPOSITORY:-parlor-game/parlor}
grep -Eq '^kotlin = "2\.4\.20"$' gradle/libs.versions.toml
grep -Eq 'gradle-9\.7\.1-bin\.zip' gradle/wrapper/gradle-wrapper.properties

export TMPDIR="$BUILD_ROOT/tmp" XDG_CONFIG_HOME="$BUILD_ROOT/config" XDG_CACHE_HOME="$BUILD_ROOT/cache"
export KONAN_DATA_DIR="$BUILD_ROOT/konan" XTOOL_WORK="$BUILD_ROOT/work"
export LLVM_HOME=/usr/lib/llvm-20 APPLE_TOOLCHAIN="$BUILD_ROOT/toolchain"
mkdir -p "$TMPDIR" "$XDG_CONFIG_HOME" "$BUILD_ROOT/Xcode.app" "$XTOOL_WORK"

# A lane may source this file once per Gradle invocation (compile, then a separate link JVM);
# the SDK extraction and toolchain preparation run once per job and target.
sdk_stamp="$BUILD_ROOT/.kotlin-apple-sdk-ready"
target_stamp="$BUILD_ROOT/.kotlin-apple-$XTOOL_KONAN_TARGET-ready"

# Stage the runner-local copy of kotlin-linux-apple before SDK extraction so build-fast.sh
# (which only uses XTOOL_WORK, KOTLIN_VERSION, and Maven JARs) can overlap with SDK extraction
# and parallel pigz unpacking of the Kotlin/Native archives.
overlay_runner=""
build_fast_pid=""
if [[ ! -e $target_stamp ]]; then
  overlay_runner="$BUILD_ROOT/kotlin-linux-apple"
  rm -rf "$overlay_runner"
  cp -a "$KOTLIN_LINUX_APPLE" "$overlay_runner"
  cat > "$overlay_runner/scripts/fetch-maven.sh" <<'FETCH_SH'
#!/usr/bin/env bash
set -euo pipefail
rel=$1
dest=$2
filename=${rel##*/}
if [[ -n ${PARLOR_KOTLIN_MAVEN_CACHE:-} && -f "$PARLOR_KOTLIN_MAVEN_CACHE/$filename" ]]; then
  cp -f "$PARLOR_KOTLIN_MAVEN_CACHE/$filename" "$dest"
  exit 0
fi
# Both callers check the downloaded bytes against the release SHA-256 pins before use.
for repo in https://maven-central.storage-download.googleapis.com/maven2 https://repo.maven.apache.org/maven2; do
  if curl -fsSL --retry 5 --retry-all-errors --retry-delay 5 --retry-max-time 60 --connect-timeout 10 --max-time 180 "$repo/$rel" -o "$dest"; then
    exit 0
  fi
done
exit 1
FETCH_SH
  chmod 755 "$overlay_runner/scripts/fetch-maven.sh"

  # Replace serial `tar xf "$archive"` in the runner-local copy of prepare.sh with parallel
  # pigz extraction while keeping every SHA-256 check verbatim.
  python3 - "$overlay_runner/scripts/prepare.sh" <<'PY'
from pathlib import Path
import sys

p = Path(sys.argv[1])
text = p.read_text(encoding="utf-8")
old = '''while read -r digest url; do
  name=${url##*/}
  if [[ -n ${KOTLIN_RELEASE_ARCHIVES:-} ]]; then
    archive="$KOTLIN_RELEASE_ARCHIVES/$name"
  else
    archive="$name"
    curl -fsSL --retry 5 --retry-all-errors --retry-delay 5 "$url" -o "$archive"
  fi
  printf '%s  %s\\n' "$digest" "$archive" | sha256sum -c -
  tar xf "$archive"
done < "$releases"'''
new = '''unpack_pids=()
while read -r digest url; do
  name=${url##*/}
  (
    set -euo pipefail
    if [[ -n ${KOTLIN_RELEASE_ARCHIVES:-} ]]; then
      archive="$KOTLIN_RELEASE_ARCHIVES/$name"
    else
      archive="$name"
      curl -fsSL --retry 5 --retry-all-errors --retry-delay 5 "$url" -o "$archive"
    fi
    printf '%s  %s\\n' "$digest" "$archive" | sha256sum -c -
    if command -v pigz >/dev/null 2>&1; then
      tar -I pigz -xf "$archive"
    else
      tar -xf "$archive"
    fi
  ) &
  unpack_pids+=("$!")
done < "$releases"
for unpack_pid in "${unpack_pids[@]}"; do
  wait "$unpack_pid"
done'''
assert old in text, "prepare.sh archive unpack loop changed upstream"
p.write_text(text.replace(old, new, 1), encoding="utf-8")
PY

  "$overlay_runner/scripts/build-fast.sh" &
  build_fast_pid=$!
fi

if [[ ! -e $sdk_stamp ]]; then
  tar --warning=no-unknown-keyword -I 'zstd -T0' -xf "$APPLE_INPUTS_DIR/xcode-sdk-input.tar.zst" -C "$BUILD_ROOT/Xcode.app"
  xtool sdk install --slim "$BUILD_ROOT/Xcode.app"
  touch "$sdk_stamp"
fi
SDK_XCODE_BUILD=$(jq -er '.xcode_build' "$APPLE_INPUTS_DIR/manifest.json")
export SDK_XCODE_BUILD
# darwinkit's kotlin-linux-apple sdk.py accepts any well-formed SDK version unless this pins it.
EXPECTED_SDK_VERSION=$(jq -er '.toolchains.apple_linux.xcode_inputs_version' config/release-policy.json)
export EXPECTED_SDK_VERSION

apple_bundle="$XDG_CONFIG_HOME/swiftpm/swift-sdks/darwin.artifactbundle"
export LD64_LLD="$apple_bundle/toolset/bin/orig/ld64.lld"
test -x "$LD64_LLD"
if [[ ! -e $target_stamp ]]; then
  bash "$KOTLIN_LINUX_APPLE/scripts/toolchain.sh" "$APPLE_TOOLCHAIN" "$LLVM_HOME" \
    "$BUILD_ROOT/Xcode.app/Contents/Developer/Toolchains/XcodeDefault.xctoolchain/usr"
fi
apple_sdk=$(jq -er --arg triple "$apple_sdk_triple" '.targetTriples[$triple].sdkRootPath' "$apple_bundle/swift-sdk.json")
SDKROOT=$(realpath -e "$apple_bundle/$apple_sdk")
[[ $SDKROOT == "$BUILD_ROOT/"* ]]
export SDKROOT
XTOOL_INPUT_DIGEST=$( { jq -r .sdk_sha256 "$APPLE_INPUTS_DIR/manifest.json"; printf '%s\n' "$DARWINKIT_REF"; \
  sha256sum "$LLVM_HOME/bin/clang"; } | sha256sum | cut -d' ' -f1)
export XTOOL_INPUT_DIGEST

export XTOOL_NATIVE_TOOL="$KOTLIN_LINUX_APPLE/scripts/native-tool"
export PATH="$PATH:$LLVM_HOME/bin"
if [[ ! -e $target_stamp ]]; then
  wait "$build_fast_pid"
  "$overlay_runner/scripts/prepare.sh"
  rm -rf "$overlay_runner"
  touch "$target_stamp"
fi
mkdir -p .option-a
install -m 755 "$OPTION_A/gradle-bridge" .option-a/gradle-bridge
cp "$OPTION_A/parlor/compat.init.gradle" .option-a/compat.init.gradle
cp "$OPTION_A/parlor/xtool.yml" xtool.yml
python3 "$OPTION_A/overlay-verification.py"
unset XTOOL_ACTOOL XTOOL_IBTOOL apple_bundle apple_sdk apple_sdk_triple sdk_stamp target_stamp overlay_runner build_fast_pid
