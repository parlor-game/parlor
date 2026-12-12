#!/usr/bin/env bash
# Upload the exact signed IPA once through the App Store Connect Build Uploads API
# (scripts/release/store_api.py apple-upload-build); no macOS-only transport is involved.
set -euo pipefail

usage() {
  echo "usage: $0 <ipa> <private-key.p8> <api-key-id> <issuer-id> <app-id> <marketing-version> <build-number> <receipt.json> <raw-response>" >&2
  exit 64
}

[[ $# -eq 9 ]] || usage

repo_root=$(cd "$(dirname "$0")/../.." && pwd -P)
python3 "$repo_root/scripts/release/release_tool.py" \
  assert-store-identity-approved --platform ios

ipa=$1
private_key=$2
key_id=$3
issuer_id=$4
app_id=$5
marketing_version=$6
build_number=$7
receipt=$8
raw_response=$9

[[ -f "$ipa" && ! -L "$ipa" ]] || { echo "invalid IPA" >&2; exit 2; }
[[ -f "$private_key" && ! -L "$private_key" ]] || { echo "invalid App Store Connect key" >&2; exit 2; }
[[ "$key_id" =~ ^[A-Z0-9]{10}$ ]] || { echo "invalid App Store Connect key ID" >&2; exit 2; }
[[ "$issuer_id" =~ ^[0-9A-Fa-f]{8}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{12}$ ]] || { echo "invalid App Store Connect issuer ID" >&2; exit 2; }
[[ "$build_number" =~ ^[1-9][0-9]*$ ]] || { echo "invalid iOS build number" >&2; exit 2; }

raw_response_created=false
cleanup() {
  local original_status=${1:-$?}
  local cleanup_status=0
  trap - EXIT INT TERM
  if [[ "$raw_response_created" == true && -e "$raw_response" ]] && ! rm -f "$raw_response"; then
    echo "could not remove the protected Apple upload response" >&2
    cleanup_status=2
  fi
  if [[ $original_status -ne 0 ]]; then
    exit "$original_status"
  fi
  exit "$cleanup_status"
}
trap 'cleanup $?' EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

mkdir -p "$(dirname "$receipt")" "$(dirname "$raw_response")"
[[ ! -e "$receipt" && ! -L "$receipt" ]] || { echo "refusing to overwrite an Apple upload receipt" >&2; exit 2; }
[[ ! -e "$raw_response" && ! -L "$raw_response" ]] || { echo "refusing to overwrite an Apple upload response" >&2; exit 2; }
raw_response_created=true
python3 "$repo_root/scripts/release/store_api.py" apple-upload-build \
  --ipa "$ipa" \
  --app-id "$app_id" \
  --marketing-version "$marketing_version" \
  --build-number "$build_number" \
  --issuer-id "$issuer_id" \
  --key-id "$key_id" \
  --private-key "$private_key" \
  --raw-response "$raw_response" \
  --output "$receipt" \
  --execute || { echo "App Store Connect upload failed; its raw response was not published" >&2; exit 2; }
chmod 600 "$receipt"
