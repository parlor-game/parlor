#!/usr/bin/env bash
# Check task outcomes in a Gradle --console=plain log.
# A Kotlin/Native target the host cannot build is silently SKIPPED by KGP; that must never count
# as a green Linux Apple lane.
# Usage: assert-gradle-tasks-ran.sh LOG NAME...
#   NAME   must appear in at least one project and must never be SKIPPED (NO-SOURCE is allowed,
#          because Parlor keeps Apple sources in shared iosMain/iosTest sets).
#   !NAME  additionally must really execute (not NO-SOURCE) in at least one project.
set -euo pipefail
log=$1
shift
status=0
for spec in "$@"; do
  name=${spec#!}
  line="^> Task :([A-Za-z0-9_-]+:)*${name}"
  if grep -Eq "${line} SKIPPED\$" "$log"; then
    echo "::error::Gradle task ${name} was SKIPPED on Linux"
    grep -E "${line} SKIPPED\$" "$log" || true
    status=1
  fi
  if ! grep -Eq "${line}( .*)?\$" "$log"; then
    echo "::error::Gradle task ${name} is not in the task graph"
    status=1
  elif [[ $spec == '!'* ]] && ! grep -Eq "${line}( UP-TO-DATE| FROM-CACHE)?\$" "$log"; then
    echo "::error::Gradle task ${name} did not execute in any project"
    status=1
  fi
done
exit "$status"
