#!/usr/bin/env bash
# Fail unless every Gradle module with common or iOS test sources produced an iosSimulatorArm64
# debug test executable. This keeps a module from silently dropping out of the Linux lane.
# Usage: check-kmp-test-coverage.sh REPO_ROOT
set -euo pipefail
root=$1
cd "$root"
expected=$(find . -path ./.deps -prune -o -path ./scripts -prune -o -type d \
  \( -path '*/src/commonTest' -o -path '*/src/iosTest' -o -path '*/src/iosSimulatorArm64Test' \) -print |
  sed -E 's#^\./##; s#/src/[^/]+$##' | sort -u)
actual=$(find . -path ./.deps -prune -o -path '*/build/bin/iosSimulatorArm64/debugTest/test.kexe' -type f -print |
  sed -E 's#^\./##; s#/build/bin/.*$##' | sort -u)
missing=$(comm -23 <(printf '%s\n' "$expected") <(printf '%s\n' "$actual"))
printf 'modules with tests: %s\ntest executables: %s\n' "$(wc -l <<<"$expected")" "$(wc -l <<<"$actual")"
if [[ -n $missing ]]; then
  echo "::error::No iosSimulatorArm64 test executable for: $(tr '\n' ' ' <<<"$missing")"
  exit 1
fi
