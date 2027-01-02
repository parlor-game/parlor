#!/usr/bin/env bash
# Pre-seed and hydrate Parlor's verified Gradle dependency/wrapper caches via GHCR OCI artifacts
# (`ghcr.io/parlor-game/parlor-gradle-deps:<scope>-<deps_hash>`). Restored files are still
# verified by Gradle's `--dependency-verification=strict` against `gradle/verification-metadata.xml`.
#
# Usage:
#   gradle_oci_cache.sh restore SCOPE
#   gradle_oci_cache.sh publish SCOPE
# Env:
#   GH_TOKEN          GITHUB_TOKEN with `packages: read` (restore) or `packages: write` (publish)
#   GRADLE_USER_HOME  Defaults to "$HOME/.gradle"
#   ORAS_BIN          Optional path to pre-installed oras binary
set -euo pipefail
umask 077

action=${1:-}
scope=${2:-}
if [[ "$action" != "restore" && "$action" != "publish" ]] || [[ ! "$scope" =~ ^[a-z0-9][a-z0-9_-]{0,47}$ ]]; then
  echo "usage: gradle_oci_cache.sh <restore|publish> <scope>" >&2
  exit 2
fi

repo=${PARLOR_GRADLE_OCI_REPO:-ghcr.io/parlor-game/parlor-gradle-deps}
[[ "$repo" =~ ^ghcr\.io/parlor-game/[a-z0-9._-]+$ ]] || { echo "unsupported OCI repo $repo" >&2; exit 2; }
gradle_home=${GRADLE_USER_HOME:-$HOME/.gradle}

deps_hash() {
  sha256sum \
    gradle/libs.versions.toml \
    gradle/verification-metadata.xml \
    gradle/wrapper/gradle-wrapper.properties \
    | sha256sum | cut -c1-16
}

ensure_oras() {
  if [[ -n ${ORAS_BIN:-} && -x ${ORAS_BIN:-} ]]; then
    printf '%s\n' "$ORAS_BIN"
    return
  fi
  if command -v oras >/dev/null 2>&1; then
    command -v oras
    return
  fi
  local version=1.4.0 platform sha dest work
  case "$(uname -s)/$(uname -m)" in
    Linux/x86_64)
      platform=linux_amd64
      sha=d8e1dce2fd8ce996f1d901845b688eb0cf505a6082897606f053825bb47935d1
      ;;
    Linux/aarch64)
      platform=linux_arm64
      sha=0791fc200831563e498638d30e8ee8aac20ad1da2610760120fe3f770e12a8a4
      ;;
    *)
      echo "No pinned ORAS binary for $(uname -s)/$(uname -m)" >&2
      return 1
      ;;
  esac
  dest="${RUNNER_TEMP:-/tmp}/parlor-gradle-oci-tools"
  mkdir -p "$dest/bin"
  if [[ ! -x "$dest/bin/oras" ]]; then
    work=$(mktemp -d "$dest/.dl.XXXXXX")
    (
      trap 'rm -rf -- "$work"' EXIT
      curl --fail --silent --show-error --location --proto '=https' --proto-redir '=https' \
        --retry 3 --max-time 120 -o "$work/oras.tar.gz" \
        "https://github.com/oras-project/oras/releases/download/v${version}/oras_${version}_${platform}.tar.gz"
      printf '%s  %s\n' "$sha" "$work/oras.tar.gz" | sha256sum -c - >/dev/null
      tar -xzf "$work/oras.tar.gz" -C "$work" oras
      install -m 755 "$work/oras" "$dest/bin/oras"
    )
  fi
  printf '%s\n' "$dest/bin/oras"
}

validate_archive_members() {
  local archive=$1
  python3 - "$archive" <<'PY'
import subprocess
import sys
import tarfile

archive = sys.argv[1]
proc = subprocess.Popen(
    ["zstd", "-d", "-c", archive],
    stdout=subprocess.PIPE,
    stderr=subprocess.PIPE,
)
try:
    assert proc.stdout is not None
    with tarfile.open(fileobj=proc.stdout, mode="r|") as tf:
        for member in tf:
            if not (member.isfile() or member.isdir()):
                raise SystemExit(f"forbidden archive entry type {member.type!r}: {member.name}")
            raw = member.name
            if "\x00" in raw or "\\" in raw:
                raise SystemExit(f"unsafe archive path: {raw!r}")
            name = raw
            while name.startswith("./"):
                name = name[2:]
            if not name or name.startswith("/") or ".." in name.split("/"):
                raise SystemExit(f"unsafe archive path: {raw}")
            stripped = name.rstrip("/")
            if not (
                stripped in ("caches", "caches/modules-2", "wrapper", "wrapper/dists")
                or name.startswith("caches/modules-2/")
                or name.startswith("wrapper/dists/")
            ):
                raise SystemExit(f"unexpected cache member outside modules-2/wrapper/dists: {name}")
    # Drain GNU tar trailing block padding and zstd frame checksum so zstd exits
    # cleanly instead of receiving SIGPIPE when stdout closes.
    while proc.stdout.read(65536):
        pass
finally:
    if proc.stdout is not None:
        proc.stdout.close()
    stderr_bytes = proc.stderr.read() if proc.stderr is not None else b""
    if proc.stderr is not None:
        proc.stderr.close()
    if proc.poll() is None:
        try:
            proc.wait(timeout=5)
        except subprocess.TimeoutExpired:
            proc.kill()
            proc.wait()
if proc.returncode != 0:
    detail = stderr_bytes.decode("utf-8", errors="replace").strip()
    raise SystemExit(f"zstd decompression failed (exit {proc.returncode}): {detail}")
PY
}

tag="${scope}-$(deps_hash)"
ref="${repo}:${tag}"
work=$(mktemp -d "${RUNNER_TEMP:-/tmp}/parlor-gradle-oci.XXXXXX")
trap 'rm -rf -- "$work"' EXIT

if [[ -z ${GH_TOKEN:-} ]]; then
  echo "gradle-oci-cache: GH_TOKEN absent; skipping ${action} for ${ref}"
  exit 0
fi

oras_cmd=$(ensure_oras)
registry="$work/registry.json"
if ! printf '%s' "$GH_TOKEN" | "$oras_cmd" login --registry-config "$registry" \
    --username "${GITHUB_ACTOR:-parlor}" --password-stdin ghcr.io >/dev/null 2>&1; then
  if [[ "$action" == "restore" ]]; then
    echo "gradle-oci-cache: registry login unavailable; continuing with repository mirrors"
    exit 0
  fi
  echo "gradle-oci-cache: registry login failed for publish" >&2
  exit 1
fi

if [[ "$action" == "restore" ]]; then
  mkdir -p "$work/pull" "$gradle_home"
  if ! "$oras_cmd" pull --registry-config "$registry" --output "$work/pull" "$ref" >/dev/null 2>&1; then
    echo "gradle-oci-cache: cold miss for ${ref} (continuing with repository mirrors)"
    exit 0
  fi
  archive="$work/pull/gradle-deps.tar.zst"
  test -f "$archive"
  validate_archive_members "$archive"
  tar -I 'zstd -T0' -xf "$archive" -C "$gradle_home"
  echo "gradle-oci-cache: hydrated ${ref} into ${gradle_home}"
  exit 0
fi

# Publish: strictly restricted to trusted main branch pushes.
if [[ "${GITHUB_EVENT_NAME:-}" != "push" || "${GITHUB_REF:-}" != "refs/heads/main" ]]; then
  echo "gradle-oci-cache: publish refused outside refs/heads/main push" >&2
  exit 1
fi

if [[ "${PARLOR_GRADLE_OCI_FORCE:-0}" != "1" ]] \
    && "$oras_cmd" manifest fetch --registry-config "$registry" "$ref" >/dev/null 2>&1; then
  echo "gradle-oci-cache: ${ref} already published; skipping"
  exit 0
fi

paths=()
[[ -d "$gradle_home/caches/modules-2" ]] && paths+=("caches/modules-2")
[[ -d "$gradle_home/wrapper/dists" ]] && paths+=("wrapper/dists")
if (( ${#paths[@]} == 0 )); then
  echo "gradle-oci-cache: no Gradle cache directories to publish under ${gradle_home}"
  exit 0
fi

archive="$work/gradle-deps.tar.zst"
tar -I 'zstd -T0 -3' -cf "$archive" -C "$gradle_home" \
  --exclude='*.lock' --exclude='*.lck' --exclude='gc.properties' \
  "${paths[@]}"
validate_archive_members "$archive"
(
  cd "$work"
  "$oras_cmd" push --registry-config "$registry" "$ref" \
    gradle-deps.tar.zst:application/vnd.parlor.gradle-cache.v1+tar+zstd >/dev/null
)
echo "gradle-oci-cache: published ${ref} ($(du -h "$archive" | cut -f1))"
