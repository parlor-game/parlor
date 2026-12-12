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
mapfile -t executables < <(find "$bin_root" -path '*/build/bin/iosSimulatorArm64/debugTest/test.kexe' -type f | sort)
if (( ${#executables[@]} == 0 )); then
  echo '::error::No iosSimulatorArm64 test executables were found'
  exit 1
fi
status=0
total=0
for kexe in "${executables[@]}"; do
  module=${kexe#"$bin_root"/}
  module=${module%%/build/bin/*}
  log="$evidence/${module//\//_}.log"
  chmod +x "$kexe"
  echo "::group::$module"
  rc=0
  timeout 1800 x86sim --phone "$device" spawn --timeout 1700 "$kexe" 2>&1 | tee "$log" || rc=${PIPESTATUS[0]}
  echo "::endgroup::"
  passed=$(grep -Eo '^\[  PASSED  \] [0-9]+ tests?' "$log" | grep -Eo '[0-9]+' | tail -n1 || true)
  if (( rc != 0 )) || [[ -z $passed ]] || grep -q '^\[  FAILED  \]' "$log" ||
     grep -Fq 'x86sim spawn: still running after' "$log"; then
    echo "::error::$module iosSimulatorArm64 tests failed (exit $rc)"
    status=1
  else
    total=$((total + passed))
    printf '%s passed=%s\n' "$module" "$passed" | tee -a "$evidence/summary.txt"
  fi
done
printf 'executables=%d total_passed=%d status=%d\n' "${#executables[@]}" "$total" "$status" | tee -a "$evidence/summary.txt"
exit "$status"
