#!/usr/bin/env bash
# Independently validate the signed App Store candidate on ubuntu-24.04. The Python validator
# re-parses every Mach-O (architectures, LC_BUILD_VERSION platform/minos), code signature
# (page hashes, special slots, CMS signer over the CodeDirectory), resource seal, embedded
# entitlements, provisioning profile and Info.plist against config/release-policy.json
# ["toolchains"]["apple"]["xcode_build"], ["minimum_ios_sdk_major"] and ["deployment_target"].
set -euo pipefail

usage() {
  echo "usage: $0 <xcarchive> <ipa> <bundle-id> <marketing-version> <build-number> <team-id> <certificate-sha256> <output.json>" >&2
  exit 64
}

[[ $# -eq 8 ]] || usage

repo_root=$(cd "$(dirname "$0")/../.." && pwd -P)
exec python3 "$repo_root/scripts/release/ios_candidate_linux.py" validate \
  --archive "$1" \
  --ipa "$2" \
  --bundle-id "$3" \
  --marketing-version "$4" \
  --build-number "$5" \
  --team-id "$6" \
  --certificate-sha256 "$7" \
  --output "$8"
