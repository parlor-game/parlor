#!/usr/bin/env bash
# Install the pinned public ios-linux/darwinkit AppImage (x86sim engine + xtool in one image) into DEST
# and put `xtool` and/or `x86sim` commands on PATH. The image must match both the pinned SHA-256 and
# the release's SHA256SUMS. Mirrors ios-linux/darwinkit actions/setup-toolchain@v1.0.0 without a
# third-party Action: both commands run the AppImage's AppRun, which leaves LD_LIBRARY_PATH alone, so
# host git/curl need no wrappers.
# Usage: install-darwinkit.sh DEST [xtool] [x86sim]
set -euo pipefail
dest=$1
shift
here=$(cd "$(dirname "$0")" && pwd)
version=1.0.0
release=https://github.com/ios-linux/darwinkit/releases/download/v$version
name=darwinkit-$version-x86_64.AppImage
sha=6fc6c09bea136e83e173c6b023022d83d59daad218a48d52130853ddb22e6131
dir=$dest/darwinkit

want_xtool=0 want_x86sim=0
for tool in "$@"; do
  case "$tool" in
    xtool) want_xtool=1 ;;
    x86sim) want_x86sim=1 ;;
    *) echo "unknown tool $tool" >&2; exit 2 ;;
  esac
done
((want_xtool || want_x86sim)) || { echo "usage: install-darwinkit.sh DEST [xtool] [x86sim]" >&2; exit 2; }

command -v unsquashfs >/dev/null || sudo apt-get install -y --no-install-recommends squashfs-tools
mkdir -p "$dest/bin"
# xtool alone needs only AppRun and its own tree; x86sim needs the whole image (which also serves xtool),
# so an xtool-only unpack from an earlier step is replaced when x86sim is asked for.
if [[ ! -e $dest/.darwinkit-full ]] && { ((want_x86sim)) || [[ ! -x $dir/AppRun ]]; }; then
  image=$(mktemp "$dest/.appimage.XXXXXX")
  sums=$(mktemp "$dest/.sha256sums.XXXXXX")
  for pair in "$name:$image" "SHA256SUMS:$sums"; do
    curl --fail --silent --show-error --location --proto '=https' --proto-redir '=https' \
      --retry 3 --max-time 600 -o "${pair#*:}" "$release/${pair%%:*}"
  done
  printf '%s  %s\n' "$sha" "$image" | sha256sum -c - >/dev/null
  grep -Fx "$sha  $name" "$sums" >/dev/null || { echo "release SHA256SUMS does not list the pinned $name" >&2; exit 1; }
  rm -rf "$dir"
  offset=$(python3 "$here/appimage-offset.py" "$image")
  if ((want_x86sim)); then
    unsquashfs -offset "$offset" -d "$dir" "$image" >/dev/null
    touch "$dest/.darwinkit-full"
  else
    unsquashfs -offset "$offset" -d "$dir" "$image" AppRun usr/share/x86sim/xtool usr/share/x86sim/VERSION >/dev/null
  fi
  rm -f "$image" "$sums"
fi
test "$(cat "$dir/usr/share/x86sim/VERSION")" = "$version"
command_shim() {
  printf '#!/bin/sh\nexec %q %s "$@"\n' "$dir/AppRun" "$1" > "$dest/bin/$1"
  chmod 755 "$dest/bin/$1"
}
if ((want_xtool)); then
  test -x "$dir/usr/share/x86sim/xtool/usr/bin/xtool"
  command_shim xtool
  "$dest/bin/xtool" --version
fi
if ((want_x86sim)); then
  command_shim x86sim
  "$dir/AppRun" version
fi
if [[ -n ${GITHUB_PATH:-} ]]; then
  printf '%s\n' "$dest/bin" >> "$GITHUB_PATH"
fi
if [[ -n ${GITHUB_ENV:-} ]]; then
  # DARWINKIT_REF is the receipt pin kotlin-apple-env.sh folds into XTOOL_INPUT_DIGEST; this file stays its only source.
  printf 'DARWINKIT_REF=%s#sha256=%s\nDARWINKIT_APPIMAGE_DIR=%s\n' "$release/$name" "$sha" "$dir" >> "$GITHUB_ENV"
  # darwinkit's option-a check_bundle.py still reads the two per-AppImage pins of the split releases
  # (https://github.com/ios-linux/darwinkit/issues/4); both tools come from this one image.
  printf 'XTOOL_REF=%s#sha256=%s\nSIM_REF=%s#sha256=%s\n' "$release/$name" "$sha" "$release/$name" "$sha" >> "$GITHUB_ENV"
  ((want_xtool)) && printf 'XTOOL_BIN=%s\n' "$dest/bin/xtool" >> "$GITHUB_ENV"
  if ((want_x86sim)); then
    # collect-x86sim-crashes.sh skips reports byte-identical to fixtures shipped in this tree.
    printf 'X86SIM_BIN=%s\nX86SIM_APPIMAGE_DIR=%s\n' "$dest/bin/x86sim" "$dir" >> "$GITHUB_ENV"
  fi
fi
