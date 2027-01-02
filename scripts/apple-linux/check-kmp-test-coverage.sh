#!/usr/bin/env bash
# Fail unless every Gradle module with common or iOS test sources produced an iosSimulatorArm64
# debug test executable. This keeps a module from silently dropping out of the Linux lane.
# Usage: check-kmp-test-coverage.sh REPO_ROOT
set -euo pipefail
root=$1
cd "$root"
count_lines() {
  local text=$1
  if [[ -z $text ]]; then
    printf '0'
  else
    wc -l <<<"$text" | tr -d ' '
  fi
}

expected=$(find . \
  \( -path ./.deps -o -path ./.git -o -path ./.gradle -o -path ./scripts \
     -o -path ./remediation-runs -o -path ./docs/archives -o -path '*/build' \) -prune \
  -o -type d \( -path '*/src/commonTest' -o -path '*/src/iosTest' -o -path '*/src/iosSimulatorArm64Test' \) -print |
  sed -E 's#^\./##; s#/src/[^/]+$##' | sort -u)
actual=$(find . \
  \( -path ./.deps -o -path ./.git -o -path ./.gradle -o -path ./scripts \
     -o -path ./remediation-runs -o -path ./docs/archives \) -prune \
  -o -path '*/build/bin/iosSimulatorArm64/debugTest/test.kexe' -type f -print |
  sed -E 's#^\./##; s#/build/bin/.*$##' | sort -u)
missing=$(comm -23 \
  <(if [[ -n $expected ]]; then printf '%s\n' "$expected"; fi) \
  <(if [[ -n $actual ]]; then printf '%s\n' "$actual"; fi))
printf 'modules with tests: %s\ntest executables: %s\n' "$(count_lines "$expected")" "$(count_lines "$actual")"
if [[ -n $missing ]]; then
  echo "::error::No iosSimulatorArm64 test executable for: $(tr '\n' ' ' <<<"$missing")"
  exit 1
fi
