#!/usr/bin/env bash
# Sign the unsigned xtool device Release app as the App Store candidate on ubuntu-24.04.
# The app is built first, with no signing input present (scripts/apple-linux/build-ios-device-release.sh);
# this script then signs a copy through scripts/release/ios_candidate_linux.py (xtool's embedded
# rcodesign), writes an xcarchive-shaped directory and exports exactly one deterministic IPA.
set -euo pipefail

usage() {
  echo "usage: $0 <unsigned.app> <app.dSYM> <archive.xcarchive> <export-directory> <evidence-directory>" >&2
  exit 64
}

[[ $# -eq 5 ]] || usage

repo_root=$(cd "$(dirname "$0")/../.." && pwd -P)
python3 "$repo_root/scripts/release/release_tool.py" \
  assert-store-identity-approved --platform ios

unsigned_app=$1
dsym=$2
archive_path=$3
export_path=$4
evidence_path=$5

: "${PARLOR_APPLE_CERTIFICATE_P12_PATH:?missing certificate path}"
: "${PARLOR_APPLE_CERTIFICATE_PASSWORD:?missing certificate password}"
: "${PARLOR_APPLE_PROFILE_PATH:?missing provisioning profile path}"
: "${PARLOR_APPLE_TEAM_ID:?missing Team ID}"
: "${PARLOR_APPLE_BUNDLE_ID:?missing Bundle ID}"
: "${PARLOR_APPLE_DISTRIBUTION_CERT_SHA256:?missing distribution certificate fingerprint}"

[[ -f "$PARLOR_APPLE_CERTIFICATE_P12_PATH" && ! -L "$PARLOR_APPLE_CERTIFICATE_P12_PATH" ]] || { echo "invalid certificate file" >&2; exit 2; }
[[ -f "$PARLOR_APPLE_PROFILE_PATH" && ! -L "$PARLOR_APPLE_PROFILE_PATH" ]] || { echo "invalid provisioning profile file" >&2; exit 2; }
[[ "$PARLOR_APPLE_TEAM_ID" =~ ^[A-Z0-9]{10}$ ]] || { echo "invalid Apple Team ID" >&2; exit 2; }
[[ "$PARLOR_APPLE_BUNDLE_ID" == "me.parlor.ios" ]] || { echo "non-Store iOS Bundle ID rejected" >&2; exit 2; }
[[ -d "$unsigned_app" && ! -L "$unsigned_app" ]] || { echo "unsigned app is missing" >&2; exit 2; }
[[ -d "$dsym" && ! -L "$dsym" ]] || { echo "app dSYM is missing" >&2; exit 2; }
[[ ! -e "$unsigned_app/_CodeSignature" ]] || { echo "the candidate app must arrive unsigned" >&2; exit 2; }

for candidate_output in "$archive_path" "$export_path"; do
  [[ -n "$candidate_output" && "$candidate_output" != / && "$candidate_output" != "$HOME" ]] || {
    echo "unsafe iOS build output path" >&2
    exit 2
  }
  [[ ! -e "$candidate_output" ]] || {
    echo "iOS build output already exists; use a fresh candidate workspace" >&2
    exit 2
  }
done

cleanup() {
  local original_status=${1:-$?}
  local cleanup_status=0
  trap - EXIT INT TERM
  if [[ $original_status -ne 0 ]]; then
    if ! rm -rf "$archive_path" "$export_path"; then
      echo "could not remove a partial signed iOS output" >&2
      cleanup_status=2
    fi
    exit "$original_status"
  fi
  exit "$cleanup_status"
}
trap 'cleanup $?' EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

mkdir -p "$evidence_path"
# ios_candidate_linux.py removes the PKCS#12 password and signing paths from its own environment
# before xtool runs, and passes xtool only an ephemeral 0600 key/certificate pair that it deletes.
python3 "$repo_root/scripts/release/ios_candidate_linux.py" sign \
  --app "$unsigned_app" \
  --dsym "$dsym" \
  --archive "$archive_path" \
  --export "$export_path" \
  --evidence "$evidence_path" 2>&1 | tee "$evidence_path/ios-sign.log"
unset PARLOR_APPLE_CERTIFICATE_PASSWORD
unset PARLOR_APPLE_CERTIFICATE_P12_PATH
unset PARLOR_APPLE_PROFILE_PATH

ipa_files=()
while IFS= read -r -d '' path; do ipa_files+=("$path"); done < <(find "$export_path" -maxdepth 1 -type f -name '*.ipa' -print0)
[[ ${#ipa_files[@]} -eq 1 ]] || { echo "signing did not produce exactly one IPA" >&2; exit 2; }
[[ "$(cat "$evidence_path/ipa-path.txt")" == "${ipa_files[0]}" ]] || { echo "IPA path evidence differs" >&2; exit 2; }
