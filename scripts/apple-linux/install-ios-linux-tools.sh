#!/usr/bin/env bash
# Install the pinned public ios-linux xtool and/or x86sim AppImages (SHA-256 verified) into DEST.
# Mirrors ios-linux/ios-on-linux actions/setup-toolchain@bf589e0 without a third-party Action.
# Usage: install-ios-linux-tools.sh DEST [xtool] [x86sim]
set -euo pipefail
dest=$1
shift
here=$(cd "$(dirname "$0")" && pwd)
release=https://github.com/ios-linux/ios-on-linux/releases/download
xtool_url=$release/xtool-280c93a8c/xtool-x86_64.AppImage
xtool_sha=1284b002e34b00788b5929f49d836d69dc8c92c39ff02deb9bc387f78a15c7c2
x86sim_url=$release/v0.11.0-wave-l.3/x86sim-0.11.0-279-g1938d6aa-x86_64.AppImage
x86sim_sha=f367ba354f276716f21f2559b3674176104b773133eda95317026f0c9803e46b

command -v unsquashfs >/dev/null || sudo apt-get install -y --no-install-recommends squashfs-tools
mkdir -p "$dest/bin"
unpack() {
  local url=$1 sha=$2 out=$3 image
  image=$(mktemp "$dest/.appimage.XXXXXX")
  curl --fail --silent --show-error --location --proto '=https' --proto-redir '=https' \
    --retry 3 --max-time 600 -o "$image" "$url"
  printf '%s  %s\n' "$sha" "$image" | sha256sum -c - >/dev/null
  unsquashfs -offset "$(python3 "$here/appimage-offset.py" "$image")" -d "$out" "$image" >/dev/null
  rm -f "$image"
}
host_wrapper() {
  # Child host tools must not inherit an AppImage's bundled library path.
  local name=$1 target=$2
  cat > "$dest/bin/$name" <<WRAP
#!/usr/bin/env bash
if [[ -v IOS_ON_LINUX_HOST_LD_LIBRARY_PATH ]]; then export LD_LIBRARY_PATH="\$IOS_ON_LINUX_HOST_LD_LIBRARY_PATH"; fi
exec $target "\$@"
WRAP
  chmod 755 "$dest/bin/$name"
}
for tool in "$@"; do
  case "$tool" in
    xtool)
      unpack "$xtool_url" "$xtool_sha" "$dest/xtool"
      cat > "$dest/bin/xtool" <<WRAP
#!/usr/bin/env bash
export IOS_ON_LINUX_HOST_LD_LIBRARY_PATH="\${LD_LIBRARY_PATH:-}"
export LD_LIBRARY_PATH="$dest/xtool/usr/lib\${LD_LIBRARY_PATH:+:\$LD_LIBRARY_PATH}"
exec "$dest/xtool/usr/bin/xtool" "\$@"
WRAP
      chmod 755 "$dest/bin/xtool"
      host_wrapper git /usr/bin/git
      host_wrapper curl /usr/bin/curl
      "$dest/bin/xtool" --version
      ;;
    x86sim)
      unpack "$x86sim_url" "$x86sim_sha" "$dest/x86sim"
      host_wrapper x86sim "\"$dest/x86sim/AppRun\" x86sim"
      "$dest/x86sim/AppRun" version
      if [[ -n ${GITHUB_ENV:-} ]]; then
        # collect-x86sim-crashes.sh skips reports byte-identical to fixtures shipped in this tree.
        printf 'X86SIM_BIN=%s\nX86SIM_APPIMAGE_DIR=%s\n' "$dest/bin/x86sim" "$dest/x86sim" >> "$GITHUB_ENV"
      fi
      ;;
    *) echo "unknown tool $tool" >&2; exit 2 ;;
  esac
done
if [[ -n ${GITHUB_PATH:-} ]]; then
  printf '%s\n' "$dest/bin" >> "$GITHUB_PATH"
fi
if [[ -n ${GITHUB_ENV:-} ]]; then
  # Receipt pins consumed by kotlin-apple-env.sh; this file stays their only source.
  printf 'XTOOL_REF=%s#sha256=%s\nSIM_REF=%s#sha256=%s\n' \
    "$xtool_url" "$xtool_sha" "$x86sim_url" "$x86sim_sha" >> "$GITHUB_ENV"
fi
