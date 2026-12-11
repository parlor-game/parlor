#!/usr/bin/env bash
# Boot an already created x86sim phone to its home screen with bounded waits.
# Usage: boot-x86sim.sh DEVICE EVIDENCE_DIR
# The device is created and later deleted by scripts.ci.apple_verification_hygiene (owned device).
set -euo pipefail
device=$1
out=$2
mkdir -p "$out"
x86sim fidelity "$device" 1x
timeout 300 x86sim start "$device" --wait 120 2>&1 | tee "$out/sim-boot.log"
timeout 960 x86sim --phone "$device" wait home 900
grep -E '^(MemTotal|MemAvailable|AnonPages|SwapTotal|SwapFree):' /proc/meminfo | tee "$out/meminfo-after-boot.txt"
