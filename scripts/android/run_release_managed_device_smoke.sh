#!/usr/bin/env bash
set -euo pipefail

repo_root=$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)
temporary_dir=

cleanup() {
  local status=$1
  local cleanup_status=0
  trap - EXIT
  set +e
  "$repo_root/gradlew" --stop >/dev/null 2>&1
  cleanup_status=$?
  if [[ -n "$temporary_dir" ]]; then
    rm -rf "$temporary_dir"
    if [[ $? -ne 0 && $cleanup_status -eq 0 ]]; then
      cleanup_status=1
    fi
  fi
  if [[ $status -eq 0 && $cleanup_status -ne 0 ]]; then
    status=$cleanup_status
  fi
  exit "$status"
}
trap 'cleanup $?' EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

suite=${1:-all}
if (( $# > 1 )) || [[ "$suite" != all && "$suite" != release-only && "$suite" != navigation-only ]]; then
  printf 'Usage: %s [all|release-only|navigation-only]\n' "$0" >&2
  exit 2
fi

cd "$repo_root"
# Both managed-device suites passed with Lavapipe on the hosted Linux runner.
host_kernel=$(uname -s)
managed_device_gpu=swiftshader
if [[ "$host_kernel" == Linux ]]; then
  managed_device_gpu=lavapipe
fi

cold_probe() {
  local variant=$1 receipt=$2
  # Run only after the managed supervisor has proved its children are gone.
  if [[ "${GITHUB_ACTIONS:-}" == true ]] &&
    jq -e '.cleanup.result == "PASS" and .runtime_exit_code == 1' \
      "build/ci-evidence/$receipt" >/dev/null; then
    python3 -B scripts/android/supervise_managed_device.py \
      --receipt "build/ci-evidence/android-$variant-cold-supervision.json" \
      --isolated-avd -- python3 -B -m scripts.android.release_cold_probe --variant "$variant" || true
  fi
}

run_release() {
  temporary_dir=$(mktemp -d "${TMPDIR:-/tmp}/parlor-android-runtime.XXXXXX")
  chmod 700 "$temporary_dir"

  keystore="$temporary_dir/managed-device.p12"
  keystore_password=parlor-managed-device-only
  key_alias=parlor-managed-device

  keytool -genkeypair \
    -alias "$key_alias" \
    -keyalg RSA \
    -keysize 2048 \
    -validity 2 \
    -dname "CN=Parlor Managed Device,OU=CI,O=Parlor,L=Cairo,C=EG" \
    -keystore "$keystore" \
    -storetype PKCS12 \
    -storepass "$keystore_password" \
    -keypass "$keystore_password" \
    -noprompt

  # AGP retains only uppercase ERROR lines in snapshot-start exceptions. INFO
  # exposes both emulator streams, including loader/PANIC diagnostics it omits.
  gradle_command=(./gradlew productionAndroidRuntimeCheck \
    -Pparlor.androidRuntimeTestVariant=release \
    "-Pandroid.testoptions.manageddevices.emulator.gpu=$managed_device_gpu" \
    --dependency-verification=strict \
    --no-daemon \
    --max-workers=2 \
    --info \
    --stacktrace \
    --console=plain \
    "-Pandroid.injected.signing.store.file=$keystore" \
    "-Pandroid.injected.signing.store.password=$keystore_password" \
    "-Pandroid.injected.signing.key.alias=$key_alias" \
    "-Pandroid.injected.signing.key.password=$keystore_password")

  if [[ "$host_kernel" == Linux ]]; then
    # AGP's emulator exit request is not an exit guarantee. Retire only this
    # build's kernel-owned descendants, including helpers detached with setsid.
    # A fresh ANDROID_AVD_HOME is retired only after that proof and a passing
    # runtime. API35's completed writable images must not overlap API34's peak.
    release_status=0
    python3 -B scripts/android/supervise_managed_device.py \
      --receipt build/ci-evidence/android-managed-device-supervision.json \
      --isolated-avd \
      -- "${gradle_command[@]}" || release_status=$?
    if ((release_status != 0)); then
      cold_probe release android-managed-device-supervision.json
      exit "$release_status"
    fi
  else
    # Preserve the existing non-Linux invocation; it makes no subreaper claim.
    "${gradle_command[@]}"
  fi
}

if [[ "$suite" != navigation-only ]]; then
  run_release
fi
if [[ "$suite" == release-only ]]; then
  exit 0
fi

# R8 may remove/internalize APIs that are called only by white-box tests.
# Exercise all navigator assertions on API 34 in a separate Debug runtime,
# without changing the optimized Release app or dropping its smoke tests.
navigation_command=(./gradlew productionAndroidNavigationRuntimeCheck \
  -Pparlor.androidRuntimeTestVariant=debug \
  "-Pandroid.testoptions.manageddevices.emulator.gpu=$managed_device_gpu" \
  --dependency-verification=strict \
  --no-daemon \
  --max-workers=2 \
  --info \
  --stacktrace \
  --console=plain)

if [[ "$host_kernel" == Linux ]]; then
  # APK compilation can retain a large JVM heap when AGP starts the emulator.
  # Build the exact debug pair first and let that single-use JVM exit, unless
  # a same-run verified producer already populated the Debug APKs and local
  # Gradle build cache for this exact checkout.
  if [[ "${PARLOR_PREBUILT_DEBUG_APKS:-false}" != true ]]; then
    ./gradlew :composeApp:assembleDebug :composeApp:assembleDebugAndroidTest \
      -Pparlor.androidRuntimeTestVariant=debug --dependency-verification=strict \
      --no-daemon --max-workers=2 --console=plain
  fi
  navigation_command+=('-Dorg.gradle.jvmargs=-Xmx4g -Dfile.encoding=UTF-8 -XX:+UseParallelGC')
  oom_before=$(awk '$1 == "oom_kill" {print $2}' /proc/vmstat || true)
  navigation_status=0
  python3 -B scripts/android/supervise_managed_device.py \
    --receipt build/ci-evidence/android-navigation-device-supervision.json \
    --gradle-setup-task :composeApp:pixel2Api34Setup \
    --isolated-avd \
    -- "${navigation_command[@]}" || navigation_status=$?
  oom_after=$(awk '$1 == "oom_kill" {print $2}' /proc/vmstat || true)
  printf 'API 34 host oom_kill counter: before=%s after=%s\n' "${oom_before:-unavailable}" "${oom_after:-unavailable}"
  if ((navigation_status != 0)); then
    cold_probe debug android-navigation-device-supervision.json
  fi
  exit "$navigation_status"
else
  "${navigation_command[@]}"
fi
