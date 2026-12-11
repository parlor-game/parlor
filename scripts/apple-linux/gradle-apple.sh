#!/usr/bin/env bash
# Run Gradle tasks for one Apple Kotlin/Native target on ubuntu-24.04 (kotlin-linux-apple overlay).
# Usage: gradle-apple.sh TARGET GRADLE_ARGS...
# Env: see kotlin-apple-env.sh, plus GRADLE_APPLE_PROFILE:
#   compile (default) compile/Detekt/test-link work in one Gradle daemon. On the 4-vCPU/16 GB runner
#                     the repository default (3.5 GB heap, one worker per core) runs out of heap while
#                     test binaries link, so this profile uses a 10 GB heap and two workers.
#   link              optimized Release framework links only. Run `./gradlew --stop` first so the
#                     compile daemon's retained heap (6.8 GB measured) returns to Linux; then link in a
#                     single-use 2 GB Gradle JVM with one worker and a separate 5 GB Kotlin/Native
#                     compiler JVM (no compiler daemon), as the pinned overlay's xtool.yml links.
set -euo pipefail
umask 077
target=$1
shift
here=$(cd "$(dirname "$0")" && pwd)
case ${GRADLE_APPLE_PROFILE:-compile} in
  compile)
    profile=("-Dorg.gradle.jvmargs=-Xmx10g -Dfile.encoding=UTF-8 -XX:+UseG1GC" --max-workers=2) ;;
  link)
    profile=(--no-daemon --max-workers=1 "-Dorg.gradle.jvmargs=-Xmx2g -Dfile.encoding=UTF-8 -XX:+UseG1GC"
      -Pkotlin.native.disableCompilerDaemon=true "-Pkotlin.native.jvmArgs=-Xmx5g") ;;
  *)
    echo "unknown GRADLE_APPLE_PROFILE ${GRADLE_APPLE_PROFILE}" >&2
    exit 2 ;;
esac
# The overlay also-trusts its two runner-built Kotlin jars in gradle/verification-metadata.xml;
# always end on the committed bytes (overlay-restore.py fails closed on any other difference).
restore_overlay() {
  local rc=$?
  python3 -B "$here/overlay-restore.py" || rc=1
  exit "$rc"
}
trap restore_overlay EXIT
# shellcheck source=scripts/apple-linux/kotlin-apple-env.sh
source "$here/kotlin-apple-env.sh" "$target"
.option-a/gradle-bridge -Pkotlin.disableSwiftPMImport=true -I .option-a/compat.init.gradle \
  -I "$here/swift-test-link.init.gradle" "${profile[@]}" \
  --dependency-verification=strict --stacktrace --console=plain "$@"
