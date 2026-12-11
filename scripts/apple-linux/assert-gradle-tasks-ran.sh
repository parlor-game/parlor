#!/usr/bin/env bash
# Fail when a requested Gradle task was skipped or never executed in a --console=plain log.
# A Kotlin/Native target that the host cannot build is silently SKIPPED by KGP; that must
# never count as a green Linux Apple lane.
# Usage: assert-gradle-tasks-ran.sh LOG TASK_NAME...
set -euo pipefail
log=$1
shift
status=0
for name in "$@"; do
  if grep -Eq "^> Task :([A-Za-z0-9_-]+:)*${name} SKIPPED\$" "$log"; then
    echo "::error::Gradle task ${name} was SKIPPED on Linux"
    grep -E "^> Task :([A-Za-z0-9_-]+:)*${name} SKIPPED\$" "$log" || true
    status=1
  fi
  if ! grep -Eq "^> Task :([A-Za-z0-9_-]+:)*${name}( UP-TO-DATE| FROM-CACHE)?\$" "$log"; then
    echo "::error::Gradle task ${name} did not execute in any project"
    status=1
  fi
done
exit "$status"
