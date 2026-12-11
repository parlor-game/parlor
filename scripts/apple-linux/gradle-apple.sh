#!/usr/bin/env bash
# Run Gradle tasks for one Apple Kotlin/Native target on ubuntu-24.04 (kotlin-linux-apple overlay).
# Usage: gradle-apple.sh TARGET GRADLE_ARGS...
# Env: see kotlin-apple-env.sh.
set -euo pipefail
umask 077
target=$1
shift
here=$(cd "$(dirname "$0")" && pwd)
# shellcheck source=scripts/apple-linux/kotlin-apple-env.sh
source "$here/kotlin-apple-env.sh" "$target"
# The overlay compiles Kotlin/Native inside the Gradle daemon; on a 4-vCPU/16 GB runner the
# repository default (3.5 GB heap, one worker per core) runs out of heap while test binaries link.
.option-a/gradle-bridge -Pkotlin.disableSwiftPMImport=true -I .option-a/compat.init.gradle \
  -I "$here/swift-test-link.init.gradle" \
  "-Dorg.gradle.jvmargs=-Xmx10g -Dfile.encoding=UTF-8 -XX:+UseG1GC" --max-workers=2 \
  --dependency-verification=strict --stacktrace --console=plain "$@"
