#!/usr/bin/env bash
# Boot an x86sim device to its home screen without exhausting a 16 GB runner.
#
# Workaround for ios-linux/ios-on-linux#13: a cold `x86sim start` runs
# min(CPUs, 4) concurrent `ipsw dyld extract` workers of ~4.5 GB RSS each.
# Rust's available_parallelism() honours sched_getaffinity, so the boot starts
# on two CPUs (two workers). Once home is reached the extraction is long done,
# and every process of this user gets all CPUs back. Remove when the bounded
# extraction pool ships upstream.
#
# Usage: x86sim-boot-bounded.sh DEVICE BOOT_LOG
set -euo pipefail
device="$1"
log="$2"
all="0-$(($(nproc) - 1))"
timeout 300 taskset -c 0,1 x86sim start "$device" --wait 120 2>&1 | tee "$log"
timeout 960 x86sim --phone "$device" wait home 900
widened=0
for pid in $(pgrep -u "$(id -u)"); do
  if taskset -a -p -c "$all" "$pid" > /dev/null 2>&1; then widened=$((widened + 1)); fi
done
echo "x86sim-boot-bounded: restored CPUs $all for $widened processes"
