#!/usr/bin/env bash
set -euo pipefail
work="$RUNNER_TEMP"
proof="$work/parlor-proof"
devices="$work/parlor-devices"
viewport="${LAB_VIEWPORT:-}"
viewport_tools="$(dirname "$0")/viewports.py"
bundle=me.parlor.ios.debug
apk_id=me.parlor.android.debug

# iOS is the arm64 Simulator app in an owned x86sim phone on ubuntu-24.04 (translated, no macOS host).
ios_model="iPhone 17 Pro"

bounded_x86sim() {
  local deadline="$1"
  shift
  python3 - "$proof" "$deadline" "$@" <<'X86SIM'
import json
from pathlib import Path
import subprocess
import sys
import time

proof, seconds, *args = sys.argv[1:]
started = time.monotonic()
try:
    result = subprocess.run(["x86sim", *args], timeout=int(seconds), check=False)
    status = result.returncode if result.returncode >= 0 else 128 - result.returncode
except subprocess.TimeoutExpired:
    status = 124
operation = next((arg for arg in args if not arg.startswith("-") and arg not in ("--phone",)), "x86sim")
with (Path(proof) / "ios-provisioning.jsonl").open("a") as stream:
    stream.write(json.dumps({"operation": operation, "status": status,
                             "elapsed_seconds": round(time.monotonic() - started, 3)}) + "\n")
print(f"x86sim {operation} exited with {status}", file=sys.stderr)
raise SystemExit(status)
X86SIM
}

boot_ios() {
  [[ "$(uname -sm)" == "Linux x86_64" ]]
  : "${IOS_RUNTIME_BUILD:?}"
  local device
  if [[ -n "$viewport" ]]; then
    python3 -B "$viewport_tools" ios-create "$viewport"
    device=$(cat "$devices")
  else
    # x86sim cuts a phone's folder slug to 24 characters; an owned name must fit it exactly.
    [[ "$GITHUB_RUN_ID" =~ ^[a-z0-9]+$ && "$GITHUB_RUN_ATTEMPT" =~ ^[a-z0-9]+$ ]]
    device="parlor-i-$GITHUB_RUN_ID-$GITHUB_RUN_ATTEMPT"
    if (( ${#device} > 24 )); then
      local hash
      hash=$(printf '%s-%s' "$GITHUB_RUN_ID" "$GITHUB_RUN_ATTEMPT" | sha256sum | cut -c1-15)
      device="parlor-i-$hash"
    fi
    [[ ${#device} -le 24 && "$device" =~ ^[a-z0-9]+(-[a-z0-9]+)*$ ]]
    # Record ownership before create so cleanup also retires a half-created phone.
    printf '%s\n' "$device" > "$devices"
    bounded_x86sim 180 device create --model "$ios_model" --ios "$IOS_RUNTIME_BUILD" "$device"
  fi
  if [[ "$DISTRIBUTED" == true ]]; then
    local ios_ip="192.168.137.$((19 + LAB_SEAT))"
    sudo -n ip link del uilan0 2>/dev/null || true
    sudo -n ip link add uilan0 type veth peer name uilan1
    sudo -n sysctl -q -w net.ipv6.conf.uilan0.disable_ipv6=1 net.ipv6.conf.uilan1.disable_ipv6=1 2>/dev/null || true
    sudo -n sysctl -q -w net.ipv4.conf.uilan0.rp_filter=0 2>/dev/null || true
    sudo -n ip addr add "$ios_ip/24" dev uilan0
    sudo -n ip link set uilan0 up multicast on
    sudo -n ip link set uilan1 up promisc on
    # Disable veth checksum/segmentation offload so AF_PACKET on uilan1 captures valid L4 checksums.
    sudo -n ethtool -K uilan0 tx off rx off tso off gso off gro off 2>/dev/null || true
    sudo -n ethtool -K uilan1 tx off rx off tso off gso off gro off 2>/dev/null || true
    # Route mDNS (224.0.0.251) through uilan0 with source $ios_ip so x86sim wire mDNS bridges _p2pkit2._tcp.
    sudo -n ip route replace 224.0.0.251/32 dev uilan0 src "$ios_ip"
    X86SIM_MDNS_WIRE="_p2pkit2._tcp" X86SIM_MDNS_ADVERTISE_IP="$ios_ip" \
      LP_NUM_THREADS=1 bash "$GITHUB_WORKSPACE/scripts/apple-linux/boot-x86sim.sh" "$device" "$proof"
  else
    LP_NUM_THREADS=1 bash "$GITHUB_WORKSPACE/scripts/apple-linux/boot-x86sim.sh" "$device" "$proof"
  fi
}

boot_android_local() {
  local sdk="$ANDROID_HOME/cmdline-tools/latest/bin"
  local image='system-images;android-35;google_apis;x86_64'
  if ! dpkg -s libpulse0 libxcb-cursor0 >/dev/null 2>&1; then
    sudo rm -f /etc/apt/sources.list.d/microsoft-prod.list /etc/apt/sources.list.d/microsoft-prod.sources
    sudo apt-get -o Acquire::Retries=3 -qq update
    sudo apt-get -qq install -y libpulse0 libxcb-cursor0
  fi
  export ANDROID_USER_HOME="$HOME/.android"
  export ANDROID_AVD_HOME="$work/parlor-avds"
  mkdir -p "$ANDROID_USER_HOME" "$ANDROID_AVD_HOME"
  test -c /dev/kvm
  sudo chmod a+rw /dev/kvm
  "$sdk/sdkmanager" emulator platform-tools "$image"
  echo no | "$sdk/avdmanager" create avd --force --name parlor --device pixel_4 --package "$image" --path "$ANDROID_AVD_HOME/parlor.avd"
  python3 - "$ANDROID_AVD_HOME/parlor.avd/config.ini" <<'CFG'
from pathlib import Path
import sys
path = Path(sys.argv[1])
overrides = {
    "hw.lcd.width": "1080",
    "hw.lcd.height": "2400",
    "hw.lcd.density": "420",
    "hw.ramSize": "3072",
    "vm.heapSize": "512",
    "disk.dataPartition.size": "4096M",
    "hw.gpu.enabled": "yes",
    "hw.gpu.mode": "lavapipe",
    "hw.keyboard": "yes",
    "hw.audioInput": "no",
    "hw.audioOutput": "no",
    "hw.camera.back": "none",
    "hw.camera.front": "none",
}
lines = [l for l in path.read_text().splitlines() if l.split("=", 1)[0].strip() not in overrides]
lines.extend(f"{k}={v}" for k, v in overrides.items())
path.write_text("\n".join(lines) + "\n")
CFG
  printf '%s\n' emulator-5554 > "$devices"
  nohup "$ANDROID_HOME/emulator/emulator" -avd parlor -port 5554 \
    -gpu lavapipe -memory 3072 -cores 2 -no-snapshot -no-snapshot-save -wipe-data \
    -no-window -no-audio -no-boot-anim -no-metrics -feature -WiFiPacketStream -delay-adb </dev/null \
    > "$work/parlor-emulator.log" 2>&1 &
  local pid=$!
  printf '%s\n' "$pid" > "$work/parlor-emulator.pid"
  local deadline=$((SECONDS + 300))
  until [[ "$(timeout 5 adb -s emulator-5554 shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == 1 ]]; do
    (( SECONDS < deadline )) && kill -0 "$pid" || return 1
    sleep 2
  done
  local bootanim=""
  deadline=$((SECONDS + 90))
  until bootanim="$(timeout 5 adb -s emulator-5554 shell getprop init.svc.bootanim 2>/dev/null | tr -d '\r')" &&
        [[ -z "$bootanim" || "$bootanim" == stopped ]] &&
        timeout 10 adb -s emulator-5554 shell pm path android >/dev/null 2>&1; do
    (( SECONDS < deadline )) && kill -0 "$pid" || return 1
    sleep 2
  done
  sleep 3
  deadline=$((SECONDS + 45))
  until timeout 10 adb -s emulator-5554 shell svc wifi enable &&
        timeout 10 adb -s emulator-5554 shell svc data disable; do
    (( SECONDS < deadline )) || return 1
    sleep 2
  done
}

boot_android() {
  adb start-server
  if adb -s emulator-5554 get-state >/dev/null 2>&1; then
    echo 'Expected an unused emulator port' >&2
    exit 1
  fi
  if [[ "$DISTRIBUTED" == true ]]; then
    if [[ -x "${ANDROID_HOME:-}/cmdline-tools/latest/bin/sdkmanager" ]]; then
      "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" emulator
    fi
    python3 - "$LAN_UI_DIR/verification/mobile-lan/preflight-android.sh" "$work/parlor-android-preflight.sh" "$LAB_SEAT" <<'PY'
from pathlib import Path
import sys
source, destination, seat = sys.argv[1:]
script = Path(source).read_text()
lease = "192.168.137.10,192.168.137.10"
old_check = r"192\.168\.137\.(1[0-9]|20)"
assert script.count(lease) == 1 and script.count(old_check) == 2
address = f"192.168.137.{9 + int(seat)}"
patched = script.replace(lease, f"{address},{address}").replace(old_check, address.replace(".", r"\."))
patched = patched.replace("-gpu swiftshader_indirect", "-gpu lavapipe")
Path(destination).write_text(patched)
PY
    printf '%s\n' emulator-5554 > "$devices"
    LAN_KEEP=1 bash "$work/parlor-android-preflight.sh"
  else
    boot_android_local
  fi
  for setting in window_animation_scale transition_animation_scale animator_duration_scale; do
    adb -s emulator-5554 shell settings put global "$setting" 0
  done
  adb -s emulator-5554 shell input keyevent KEYCODE_WAKEUP
  adb -s emulator-5554 shell wm dismiss-keyguard
  adb -s emulator-5554 shell svc power stayon true
  if [[ -n "$viewport" ]]; then
    python3 -B "$viewport_tools" android-configure "$viewport"
  fi
}

install() {
  local device
  device=$(cat "$devices")
  python3 "$(dirname "$0")/packages.py" install "$TARGET" "$device"
  if [[ "$TARGET" == android ]]; then
    adb -s "$device" shell am start -W -n "$apk_id/com.parlor.app.MainActivity" | tr -d '\r' | grep -Fx 'Status: ok'
  else
    touch "$proof/.launch-marker"
    bounded_x86sim 150 --phone "$device" launch "$bundle" || {
      bounded_x86sim 30 --phone "$device" terminate "$bundle" || true
      sleep 2
      bounded_x86sim 150 --phone "$device" launch --terminate-running-process "$bundle"
    }
  fi
}

cleanup() {
  local device reset_status=0
  if [[ "$TARGET" == android ]]; then
    if [[ -n "$viewport" && -s "$devices" ]]; then
      python3 -B "$viewport_tools" android-reset "$viewport" || reset_status=$?
    fi
    if [[ -s "$devices" ]]; then timeout 20 adb -s emulator-5554 emu kill || true; fi
    if [[ -s "$work/parlor-emulator.pid" ]]; then
      local emu_pid
      emu_pid=$(cat "$work/parlor-emulator.pid")
      if ! kill -0 "$emu_pid" 2>/dev/null && [[ -s "$work/parlor-emulator.log" ]]; then
        echo "Android emulator (pid $emu_pid) exited unexpectedly; last 60 lines:" >&2
        tail -n 60 "$work/parlor-emulator.log" >&2 || true
      fi
      kill "$emu_pid" 2>/dev/null || true
    fi
    if [[ -s "$work/parlor-emulator.log" && -d "$proof/public" ]]; then
      tail -n 300 "$work/parlor-emulator.log" > "$proof/public/android-emulator-tail.log" || true
    fi
    local dhcp="$work/mobile-lan-preflight/dnsmasq.pid"
    if [[ -s "$dhcp" ]]; then sudo -n kill "$(cat "$dhcp")" 2>/dev/null || true; fi
    if [[ "$DISTRIBUTED" == true && -s "$devices" ]]; then sudo -n ip link del uilan0 2>/dev/null || true; fi
    return "$reset_status"
  elif [[ -n "$viewport" ]]; then
    python3 -B "$viewport_tools" ios-cleanup "$viewport"
  elif [[ -s "$devices" ]]; then
    device=$(cat "$devices")
    # darwinkit's `delete --stop` also removes the phone's overlay work folder and exits 0.
    bounded_x86sim 120 device delete "$device" --stop
    if [[ "$DISTRIBUTED" == true ]]; then
      sudo -n ip route del 224.0.0.251/32 dev uilan0 2>/dev/null || true
      sudo -n ip link del uilan0 2>/dev/null || true
    fi
  fi
}

case "${1:?}" in
  boot)
    mkdir -p "$proof"
    if [[ "$TARGET" == android ]]; then boot_android; else boot_ios; fi
    ;;
  install) install ;;
  cleanup) cleanup ;;
  *) exit 2 ;;
esac
