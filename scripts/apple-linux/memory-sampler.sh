#!/usr/bin/env bash
# Stream host memory and the largest processes into the job log every INTERVAL seconds,
# so evidence survives a runner that is lost under memory pressure (ios-linux/ios-on-linux#13).
# Records only counters and command names (never arguments or environments).
set -u
interval="${1:-10}"
while sleep "$interval"; do
  mem=$(awk '/^(MemAvailable|AnonPages|Shmem|Cached|SwapTotal|SwapFree):/ {v[$1] = int($2 / 1024)}
    END {printf "avail=%dM anon=%dM shmem=%dM cached=%dM swap=%dM",
      v["MemAvailable:"], v["AnonPages:"], v["Shmem:"], v["Cached:"], v["SwapTotal:"] - v["SwapFree:"]}' /proc/meminfo)
  top=$(ps -eo comm=,rss= --sort=-rss | head -n 4 | awk '{printf "%s%s:%dM", (NR > 1 ? "," : ""), $1, $2 / 1024}')
  printf '[mem] %s load=%s top=%s\n' "$mem" "$(cut -d' ' -f1-3 /proc/loadavg)" "$top"
done
