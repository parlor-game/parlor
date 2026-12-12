#!/usr/bin/env bash
# Package the Xcode inputs that ios-linux/darwinkit (xtool, kotlin-linux-apple, x86sim) needs on Linux.
# Ran once on the retired GitHub-hosted xcode-27 image to create the current store; kept as the
# exact record of its contents. CI no longer runs it (zero macOS runners). Output: DEST/{xcode-sdk-input.tar.zst,
# XcodeSystemResources.pkg, sdk.sha256, package.sha256, manifest.json}.
# Adapted from ios-linux/darwinkit qualification/scripts/qualification/stage-xcode-linux-input.sh (MIT).
set -euo pipefail

out=$1
app=/Applications/Xcode_27.2.app
export DEVELOPER_DIR="$app/Contents/Developer"
version=$(xcodebuild -version)
grep -Fx 'Xcode 27.2' <<< "$version"
grep -Fx 'Build version 27B52' <<< "$version"
[[ "$(uname -m)" == arm64 ]]
command -v zstd >/dev/null || brew install zstd
mkdir -m 700 "$out"

pkg="$app/Contents/Resources/Packages/XcodeSystemResources.pkg"
pkgutil --check-signature "$pkg" | grep -F 'Status: signed Apple Software'
install -m 600 "$pkg" "$out/XcodeSystemResources.pkg"

cd "$app"
paths=(Contents/Info.plist Contents/version.plist)
for platform in iPhoneOS iPhoneSimulator MacOSX; do
  root="Contents/Developer/Platforms/$platform.platform"
  [[ -d "$root/Developer/SDKs" ]] || continue
  paths+=("$root/Info.plist" "$root/Developer/SDKs")
  if [[ -d "$root/Library/Application Support" ]]; then
    paths+=("$root/Library/Application Support")
  fi
  for subtree in Library/Frameworks Library/PrivateFrameworks usr/lib; do
    if [[ -d "$root/Developer/$subtree" ]]; then
      paths+=("$root/Developer/$subtree")
    fi
  done
done
# XCTest runner template for the Swift host test lane.
agents=Contents/Developer/Platforms/iPhoneSimulator.platform/Developer/Library/Xcode/Agents
test -d "$agents/XCTRunner.app"
paths+=("$agents/XCTRunner.app")
if [[ -f "$agents/xctest" ]]; then
  paths+=("$agents/xctest")
fi
toolchain=Contents/Developer/Toolchains/XcodeDefault.xctoolchain
paths+=("$toolchain/usr/lib/swift")
for subtree in lib/swift_static lib/clang include lib/swift-5.5/iphoneos lib/swift-5.5/iphonesimulator \
  lib/swift-6.2/iphoneos lib/swift-6.2/iphonesimulator; do
  if [[ -d "$toolchain/usr/$subtree" ]]; then
    paths+=("$toolchain/usr/$subtree")
  fi
done
if [[ -f "$toolchain/Info.plist" ]]; then
  paths+=("$toolchain/Info.plist")
fi
if [[ -f "$toolchain/usr/bin/swift-plugin-server" ]]; then
  paths+=("$toolchain/usr/bin/swift-plugin-server")
fi

export COPYFILE_DISABLE=1
tar --exclude '*/prebuilt-modules' --exclude '*.dSYM' -cf - "${paths[@]}" |
  zstd -T0 -3 -q -o "$out/xcode-sdk-input.tar.zst"
cd "$out"
shasum -a 256 XcodeSystemResources.pkg > package.sha256
shasum -a 256 xcode-sdk-input.tar.zst > sdk.sha256
size=$(stat -f %z xcode-sdk-input.tar.zst)
test "$size" -le 3000000000
cat > manifest.json <<EOF
{
  "schema": 1,
  "xcode_version": "27.2",
  "xcode_build": "27B52",
  "host_arch": "$(uname -m)",
  "runner_image": "${ImageOS:-unknown}/${ImageVersion:-unknown}",
  "xctrunner_included": true,
  "package_sha256": "$(awk '{print $1}' package.sha256)",
  "sdk_sha256": "$(awk '{print $1}' sdk.sha256)",
  "sdk_bytes": $size,
  "source_commit": "${GITHUB_SHA:-unknown}",
  "staged_by_run": "${GITHUB_RUN_ID:-unknown}",
  "staged_at_utc": "$(date -u +%Y-%m-%dT%H:%M:%SZ)"
}
EOF
cat manifest.json
