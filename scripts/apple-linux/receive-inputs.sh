#!/usr/bin/env bash
# Pull, authenticate and decrypt the private Apple inputs on a Linux runner.
# Usage: receive-inputs.sh REF DEST
#   REF  ghcr.io/parlor-game/parlor-apple-inputs@sha256:<digest> (or :tag)
#   DEST empty directory; receives XcodeSystemResources.pkg, xcode-sdk-input.tar.zst, manifest.json
# Env: GH_TOKEN (packages: read), APPLE_LINUX_AGE_IDENTITY, optional APPLE_LINUX_CIPHERTEXT_DIR
#      (directory that already holds a verified inputs.zip.age, e.g. restored from cache).
set -euo pipefail
umask 077

ref=$1
dest=$2
[[ "$ref" =~ ^ghcr\.io/parlor-game/parlor-apple-inputs(@sha256:[0-9a-f]{64}|:[A-Za-z0-9_.-]+)$ ]]
: "${APPLE_LINUX_AGE_IDENTITY:?decryption identity secret is not available to this job}"
mkdir -p "$dest"
work=$(mktemp -d "$dest/.receive.XXXXXX")
trap 'rm -rf -- "$work"' EXIT
printf '%s\n' "$APPLE_LINUX_AGE_IDENTITY" > "$work/identity.txt"
unset APPLE_LINUX_AGE_IDENTITY

cipher_dir=${APPLE_LINUX_CIPHERTEXT_DIR:-$work/cipher}
mkdir -p "$cipher_dir"
if [[ ! -f "$cipher_dir/inputs.zip.age" ]]; then
  : "${GH_TOKEN:?GH_TOKEN with packages: read is required to pull}"
  pulled=0
  for attempt in 1 2 3; do
    if printf '%s' "$GH_TOKEN" | timeout 180 oras login --registry-config "$work/registry.json" \
      --username "${GITHUB_ACTOR:-parlor}" --password-stdin ghcr.io >/dev/null &&
      timeout 180 oras pull --registry-config "$work/registry.json" --output "$cipher_dir" "$ref" >/dev/null; then
      pulled=1
      break
    fi
    if (( attempt < 3 )); then
      sleep $((attempt * 5))
    fi
  done
  (( pulled == 1 )) || { echo "failed to pull $ref after 3 attempts" >&2; exit 1; }
fi
age --decrypt --identity "$work/identity.txt" --output "$work/inputs.zip" "$cipher_dir/inputs.zip.age"
rm -f "$work/identity.txt"
sha256_check() {
  if command -v sha256sum >/dev/null 2>&1; then
    sha256sum -c - >/dev/null
  else
    shasum -a 256 -c - >/dev/null
  fi
}
(
  cd "$dest"
  unzip -q -o "$work/inputs.zip" XcodeSystemResources.pkg xcode-sdk-input.tar.zst \
    manifest.json sdk.sha256 package.sha256
  grep -Ex '[0-9a-f]{64}  (\./)?xcode-sdk-input\.tar\.zst' sdk.sha256 | sha256_check &
  s1=$!
  grep -Ex '[0-9a-f]{64}  (\./)?XcodeSystemResources\.pkg' package.sha256 | sha256_check &
  s2=$!
  wait "$s1"
  wait "$s2"
  test "$(jq -r .sdk_sha256 manifest.json)" = "$(cut -d' ' -f1 sdk.sha256)"
  test "$(jq -r .package_sha256 manifest.json)" = "$(cut -d' ' -f1 package.sha256)"
  test "$(jq -r .xcode_build manifest.json)" = 27B52
)
echo "apple inputs received: $(jq -c '{xcode_version,xcode_build,sdk_sha256,package_sha256,sdk_bytes}' "$dest/manifest.json")"
