#!/usr/bin/env bash
set -euo pipefail
work="$RUNNER_TEMP"
proof="$work/parlor-proof"
devices="$work/parlor-devices"
viewport="${LAB_VIEWPORT:-}"
viewport_tools="$(dirname "$0")/viewports.py"
bundle=me.parlor.ios.debug
apk_id=me.parlor.android.debug

bounded_simctl() {
  local deadline="$1"
  shift
  python3 - "${PARLOR_NATIVE_IOS_PROOF:-$proof}" "$deadline" "$@" <<'SIMCTL'
import json
from pathlib import Path
import subprocess
import sys
import time

proof, seconds, operation, *args = sys.argv[1:]
started = time.monotonic()
try:
    result = subprocess.run(["/usr/bin/xcrun", "simctl", operation, *args],
                            timeout=int(seconds), check=False)
    status = result.returncode if result.returncode >= 0 else 128 - result.returncode
except subprocess.TimeoutExpired:
    status = 124
with (Path(proof) / "ios-provisioning.jsonl").open("a") as stream:
    stream.write(json.dumps({"operation": operation, "status": status,
                             "elapsed_seconds": round(time.monotonic() - started, 3)}) + "\n")
print(f"CoreSimulator {operation} exited with {status}", file=sys.stderr)
raise SystemExit(status)
SIMCTL
}

list_distributed_ios_devices() {
  local inventory
  if inventory=$(bounded_simctl 60 list devices available -j); then
    printf '%s\n' "$inventory"
    return 0
  else
    [[ "$?" == 124 && "${RUNNER_ENVIRONMENT:-}" == github-hosted && "${LAB_SEAT:-}" =~ ^[1-6]$ ]] || return 1
  fi
  # Inventory runs before this job claims a guest. Inside the disposable
  # hosted VM, restart only the runner user's own CoreSimulator service.
  python3 - "$PARLOR_NATIVE_IOS_PROOF" <<'RECOVER'
import json
import os
from pathlib import Path
import subprocess
import sys

record = {"result": "service-not-found"}
for domain in ("gui", "user"):
    label = f"{domain}/{os.getuid()}/com.apple.CoreSimulator.CoreSimulatorService"
    try:
        response = subprocess.run(["/bin/launchctl", "print", label], stdout=subprocess.DEVNULL,
                                  stderr=subprocess.DEVNULL, timeout=8, check=False)
        if response.returncode != 0:
            continue
        response = subprocess.run(["/bin/launchctl", "kickstart", "-k", label], stdout=subprocess.DEVNULL,
                                  stderr=subprocess.DEVNULL, timeout=15, check=False)
        record = {"domain": domain, "result": "started" if response.returncode == 0 else "launchd-rejected",
                  "exit_code": response.returncode}
        break
    except subprocess.TimeoutExpired:
        record = {"domain": domain, "result": "launchd-timeout"}
        break
(Path(sys.argv[1]) / "coresimulator-inventory-recovery.json").write_text(json.dumps(record) + "\n")
RECOVER
  if inventory=$(bounded_simctl 90 list devices available -j); then
    printf '%s\n' "$inventory"
    return 0
  fi
  sleep 5
  bounded_simctl 120 list devices available -j
}

await_owned_springboard() {
  local device="$1" deadline=$((SECONDS + 240))
  local receipt="${2:-$proof/simulator-$device-services.txt}"
  while (( SECONDS < deadline )); do
    if bounded_simctl 15 spawn "$device" launchctl list com.apple.SpringBoard > "$receipt" 2>/dev/null &&
       grep -Eq '^[[:space:]]*"PID"[[:space:]]*=[[:space:]]*[1-9][0-9]*;' "$receipt"; then
      printf 'Boot confirmed by a live SpringBoard on the owned simulator.\n'
      return 0
    fi
    sleep 3
  done
  printf 'The owned simulator did not expose a live SpringBoard within 240 seconds.\n' >&2
  return 1
}

install_ios_controller() {
  local asset=AXe-macOS-v2.1.1-universal.tar.gz
  mkdir -p "$work/parlor-axe"
  curl -fsSL --connect-timeout 15 --max-time 75 --retry 3 --retry-max-time 120 \
    "https://github.com/cameroncooke/AXe/releases/download/v2.1.1/$asset" -o "$work/$asset"
  printf '%s  %s\n' 8788838b1b32059d143cf06541b72fcaead85c16274457cdbff086510a5b17fa "$work/$asset" | shasum -a 256 -c -
  tar -xzf "$work/$asset" -C "$work/parlor-axe"
  find "$work/parlor-axe" -name axe -type f -print > "$work/parlor-axe-path"
  [[ -x "$(cat "$work/parlor-axe-path")" ]]
}

boot_ios() {
  [[ "$(uname -m)" == arm64 ]]
  xcodebuild -version > "$proof/xcode.txt"
  grep -Fxq 'Xcode 26.3' "$proof/xcode.txt"
  grep -Fxq 'Build version 17C529' "$proof/xcode.txt"
  export PARLOR_NATIVE_IOS_PROOF="$proof"
  # Exercise the archived inventory recovery before claiming a new device.
  list_distributed_ios_devices > /dev/null
  local device
  if [[ -n "$viewport" ]]; then
    python3 -B "$viewport_tools" ios-create "$viewport"
    device=$(cat "$devices")
  else
    device=$(create_standard_ios)
    printf '%s\n' "$device" > "$devices"
  fi
  bounded_simctl 240 bootstatus "$device" -b
  await_owned_springboard "$device"
  if [[ "$DISTRIBUTED" == true ]]; then
    sudo -n scutil --set LocalHostName "parlor-$GITHUB_RUN_ID-$LAB_HOST-$LAB_SEAT"
    sudo -n ifconfig feth80 create
    sudo -n ifconfig feth81 create
    sudo -n ifconfig feth80 peer feth81
    sudo -n ifconfig feth80 inet "192.168.137.$((19 + LAB_SEAT))" netmask 255.255.255.0 up
    sudo -n ifconfig feth81 up
  fi
  install_ios_controller
}

create_standard_ios() {
  local runtime
  runtime=$(bounded_simctl 60 list runtimes -j | python3 -c '
import json, sys
available = [r for r in json.load(sys.stdin)["runtimes"]
             if r["isAvailable"] and r["version"] in ("26.3", "26.2") and ".iOS-" in r["identifier"]]
print(max(available, key=lambda r: r["version"])["identifier"])
')
  bounded_simctl 90 create 'Parlor installed verification' com.apple.CoreSimulator.SimDeviceType.iPhone-16 "$runtime"
}

boot_android_local() {
  local sdk="$ANDROID_HOME/cmdline-tools/latest/bin"
  local image='system-images;android-35;google_apis;x86_64'
  export ANDROID_AVD_HOME="$work/parlor-avds"
  mkdir -p "$ANDROID_AVD_HOME"
  test -c /dev/kvm
  sudo chmod a+rw /dev/kvm
  "$sdk/sdkmanager" emulator platform-tools "$image"
  echo no | "$sdk/avdmanager" create avd --name parlor --package "$image" --device pixel_4
  printf '%s\n' emulator-5554 > "$devices"
  "$ANDROID_HOME/emulator/emulator" -avd parlor -port 5554 -no-window -no-audio -no-snapshot \
    -no-boot-anim -memory 2048 -cores 2 -gpu swiftshader_indirect > "$work/parlor-emulator.log" 2>&1 &
  local pid=$!
  printf '%s\n' "$pid" > "$work/parlor-emulator.pid"
  local deadline=$((SECONDS + 300))
  until [[ "$(timeout 5 adb -s emulator-5554 shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == 1 ]]; do
    (( SECONDS < deadline )) && kill -0 "$pid" || return 1
    sleep 2
  done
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
    python3 - "$LAN_UI_DIR/verification/mobile-lan/preflight-android.sh" "$work/parlor-android-preflight.sh" "$LAB_SEAT" <<'PY'
from pathlib import Path
import sys
source, destination, seat = sys.argv[1:]
script = Path(source).read_text()
lease = "192.168.137.10,192.168.137.10"
old_check = r"192\.168\.137\.(1[0-9]|20)"
assert script.count(lease) == 1 and script.count(old_check) == 2
address = f"192.168.137.{9 + int(seat)}"
Path(destination).write_text(script.replace(lease, f"{address},{address}").replace(old_check, address.replace(".", r"\.")))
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
    open -a Simulator --args -CurrentDeviceUDID "$device"
    sleep 3
    bounded_simctl 150 launch "$device" "$bundle" || {
      bounded_simctl 30 terminate "$device" "$bundle" || true
      sleep 2
      bounded_simctl 150 launch --terminate-running-process "$device" "$bundle"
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
      kill "$(cat "$work/parlor-emulator.pid")" 2>/dev/null || true
    fi
    local dhcp="$work/mobile-lan-preflight/dnsmasq.pid"
    if [[ -s "$dhcp" ]]; then sudo -n kill "$(cat "$dhcp")" 2>/dev/null || true; fi
    if [[ "$DISTRIBUTED" == true && -s "$devices" ]]; then sudo -n ip link del uilan0 2>/dev/null || true; fi
    return "$reset_status"
  elif [[ -n "$viewport" ]]; then
    python3 -B "$viewport_tools" ios-cleanup "$viewport"
  elif [[ -s "$devices" ]]; then
    device=$(cat "$devices")
    bounded_simctl 45 shutdown "$device" || true
    if [[ "$DISTRIBUTED" == true ]]; then
      sudo -n ifconfig feth80 destroy || true
      sudo -n ifconfig feth81 destroy || true
    fi
    bounded_simctl 45 delete "$device"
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
