#!/usr/bin/env bash
# Run Gradle tasks for one Apple Kotlin/Native target on ubuntu-24.04 (kotlin-linux-apple overlay).
# Usage: gradle-apple.sh TARGET GRADLE_ARGS...
# Env: see kotlin-apple-env.sh.
set -euo pipefail
umask 077
target=$1
shift
# shellcheck source=scripts/apple-linux/kotlin-apple-env.sh
source "$(dirname "$0")/kotlin-apple-env.sh" "$target"
.option-a/gradle-bridge -Pkotlin.disableSwiftPMImport=true -I .option-a/compat.init.gradle \
  --dependency-verification=strict --stacktrace --console=plain "$@"
