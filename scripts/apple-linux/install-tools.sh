#!/usr/bin/env bash
# Install the pinned age and ORAS command-line tools into a private directory.
# Usage: install-tools.sh DEST   (adds DEST/bin to GITHUB_PATH when run in Actions)
set -euo pipefail
umask 077

dest=$1
age_version=1.4.0
oras_version=1.4.0
case "$(uname -s)/$(uname -m)" in
  Darwin/arm64)
    age_platform=darwin-arm64
    age_sha=4df1e454ac5385da12332df159e74c1c834cd59aac80dc084d0dcac3a9ce4876
    oras_platform=darwin_arm64
    oras_sha=0a7f499bb28793a97bd0939de8654607e753ff6082fd72697a700868b9cdab53
    ;;
  Linux/x86_64)
    age_platform=linux-amd64
    age_sha=63d2f666efd5456eff86c956449ecb322f2b6eb6c5a5af4714ebb318650867cd
    oras_platform=linux_amd64
    oras_sha=d8e1dce2fd8ce996f1d901845b688eb0cf505a6082897606f053825bb47935d1
    ;;
  *)
    echo "No pinned age/ORAS build for $(uname -s)/$(uname -m)" >&2
    exit 1
    ;;
esac

sha256_check() {
  if command -v sha256sum >/dev/null 2>&1; then
    sha256sum -c - >/dev/null
  else
    shasum -a 256 -c - >/dev/null
  fi
}

fetch() {
  curl --fail --silent --show-error --location --proto '=https' --proto-redir '=https' \
    --retry 3 --max-time 120 -o "$2" "$1"
  printf '%s  %s\n' "$3" "$2" | sha256_check
}

mkdir -p "$dest/bin"
work=$(mktemp -d "$dest/.download.XXXXXX")
trap 'rm -rf -- "$work"' EXIT
fetch "https://github.com/FiloSottile/age/releases/download/v$age_version/age-v$age_version-$age_platform.tar.gz" \
  "$work/age.tar.gz" "$age_sha" &
age_pid=$!
fetch "https://github.com/oras-project/oras/releases/download/v$oras_version/oras_${oras_version}_$oras_platform.tar.gz" \
  "$work/oras.tar.gz" "$oras_sha" &
oras_pid=$!
wait "$age_pid"
wait "$oras_pid"
tar -xzf "$work/age.tar.gz" -C "$work" age/age age/age-keygen &
t1=$!
tar -xzf "$work/oras.tar.gz" -C "$work" oras &
t2=$!
wait "$t1"
wait "$t2"
install -m 755 "$work/age/age" "$work/age/age-keygen" "$work/oras" "$dest/bin/"
if [[ -n ${GITHUB_PATH:-} ]]; then
  printf '%s\n' "$dest/bin" >> "$GITHUB_PATH"
fi
