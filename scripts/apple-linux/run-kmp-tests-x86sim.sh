#!/usr/bin/env bash
# Run every Kotlin/Native iosSimulatorArm64 test executable inside a booted x86sim device.
# Usage: run-kmp-tests-x86sim.sh DEVICE BIN_ROOT EVIDENCE_DIR
#   BIN_ROOT contains <module path>/build/bin/iosSimulatorArm64/debugTest/test.kexe trees.
# Fails unless every executable exits 0, prints a gtest PASSED summary, and reports no FAILED case.
set -euo pipefail
device=$1
bin_root=$2
evidence=$3
mkdir -p "$evidence"
mapfile -t executables < <(
  find "$bin_root" -path '*/build/bin/iosSimulatorArm64/debugTest/test.kexe' -type f | sort | awk '
    # Schedule the longest-running modules first so concurrent workers finish evenly.
    /game-modes\/word-impostor\//     { print "01 " $0; next }
    /game-modes\/ghamza\//            { print "02 " $0; next }
    /\/composeApp\//                  { print "03 " $0; next }
    /game-modes\/egyptian-dominoes\// { print "04 " $0; next }
    /game-modes\/last-light\//        { print "05 " $0; next }
    { print "50 " $0 }
  ' | sort | cut -d' ' -f2-
)
if (( ${#executables[@]} == 0 )); then
  echo '::error::No iosSimulatorArm64 test executables were found'
  exit 1
fi

# Default to 1 concurrent translated kexe per runner: PARLOR_X86SIM_KMP_JOBS=2 caused hosted-runner
# lost communication on ubuntu-24.04 (run 50210237636 attempt 1). Callers may still override.
max_jobs=${PARLOR_X86SIM_KMP_JOBS:-1}
(( max_jobs >= 1 )) || max_jobs=1

declare -A pid_module=()
declare -A pid_log=()
declare -A pid_rc=()

run_one() {
  local kexe=$1 log=$2 rc_file=$3
  local rc=0
  chmod +x "$kexe"
  # Workaround for https://github.com/ios-linux/darwinkit/issues/71: darwinkit v1.1.9 stages
  # `x86sim spawn` binaries inside temp `.app` bundles, causing Jetsam to SIGKILL long-running
  # headless KMP test.kexe binaries (exit 137) after ~180s.
  timeout 1800 env X86SIM_SPAWN_NO_BUNDLE=1 x86sim --phone "$device" spawn --timeout 1700 "$kexe" >"$log" 2>&1 || rc=$?
  printf '%s\n' "$rc" >"$rc_file"
}

status=0
total=0

collect_pid() {
  local pid=$1
  local module=${pid_module[$pid]}
  local log=${pid_log[$pid]}
  local rc_file=${pid_rc[$pid]}
  unset 'pid_module[$pid]' 'pid_log[$pid]' 'pid_rc[$pid]'
  local rc=1
  if [[ -f "$rc_file" ]]; then
    rc=$(cat "$rc_file")
    rm -f "$rc_file"
  fi
  echo "::group::$module"
  cat "$log"
  echo "::endgroup::"
  local passed
  passed=$(grep -Eo '^\[  PASSED  \] [0-9]+ tests?' "$log" | grep -Eo '[0-9]+' | tail -n1 || true)
  if (( rc != 0 )) || [[ -z $passed ]] || grep -q '^\[  FAILED  \]' "$log" ||
     grep -Fq 'x86sim spawn: still running after' "$log"; then
    echo "::error::$module iosSimulatorArm64 tests failed (exit $rc)"
    status=1
  else
    total=$((total + passed))
    printf '%s passed=%s\n' "$module" "$passed" | tee -a "$evidence/summary.txt"
  fi
}

reap_one() {
  local done_pid=
  wait -n -p done_pid "${!pid_module[@]}" || true
  if [[ -n $done_pid && -n ${pid_module[$done_pid]:-} ]]; then
    collect_pid "$done_pid"
    return
  fi
  # Fallback if wait -n returned without populating done_pid.
  local p
  for p in "${!pid_module[@]}"; do
    if ! kill -0 "$p" 2>/dev/null; then
      wait "$p" || true
      collect_pid "$p"
      return
    fi
  done
  for p in "${!pid_module[@]}"; do
    wait "$p" || true
    collect_pid "$p"
    return
  done
}

for kexe in "${executables[@]}"; do
  module=${kexe#"$bin_root"/}
  module=${module%%/build/bin/*}
  log="$evidence/${module//\//_}.log"
  rc_file="$evidence/.${module//\//_}.rc"
  run_one "$kexe" "$log" "$rc_file" &
  pid=$!
  pid_module[$pid]=$module
  pid_log[$pid]=$log
  pid_rc[$pid]=$rc_file
  while (( ${#pid_module[@]} >= max_jobs )); do
    reap_one
  done
done
while (( ${#pid_module[@]} > 0 )); do
  reap_one
done

printf 'executables=%d total_passed=%d status=%d\n' "${#executables[@]}" "$total" "$status" | tee -a "$evidence/summary.txt"
exit "$status"
