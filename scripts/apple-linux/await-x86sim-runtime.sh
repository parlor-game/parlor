#!/usr/bin/env bash
# Wait for a deferred background `x86sim runtime fetch 24B8117` started by linux-apple-setup
# (when `defer-runtime-fetch: 'true'`). Fails closed if the fetch failed or RuntimeRoot is absent.
set -euo pipefail

pid_file=${X86SIM_RUNTIME_FETCH_PID_FILE:-}
rc_file=${X86SIM_RUNTIME_FETCH_RC_FILE:-}
log_file=${X86SIM_RUNTIME_FETCH_LOG:-}
runtime_root="${X86SIM_DATA:-/mnt/x86sim/data}/runtimes/ios-27.2-24B8117-arm64/RuntimeRoot"

if [[ -z $pid_file ]]; then
  test -d "$runtime_root"
  exit 0
fi

if [[ ! -f $pid_file ]]; then
  echo "::error::Deferred x86sim runtime fetch PID file missing: $pid_file" >&2
  exit 1
fi

pid=$(cat "$pid_file")
started=$(date +%s)
max_wait=1200
while [[ ! -f $rc_file ]] && kill -0 "$pid" 2>/dev/null; do
  if (( $(date +%s) - started >= max_wait )); then
    echo "::error::Deferred x86sim runtime fetch 24B8117 timed out after ${max_wait}s" >&2
    if [[ -f $log_file ]]; then
      tail -n 100 "$log_file" >&2 || true
    fi
    kill "$pid" 2>/dev/null || true
    exit 1
  fi
  sleep 2
done
waited=$(( $(date +%s) - started ))

if [[ ! -f $rc_file ]]; then
  echo "::error::Deferred x86sim runtime fetch exited without writing rc file ($rc_file)" >&2
  if [[ -f $log_file ]]; then
    tail -n 100 "$log_file" >&2 || true
  fi
  exit 1
fi

rc=$(cat "$rc_file")
if [[ $rc != 0 ]]; then
  echo "::error::Deferred x86sim runtime fetch 24B8117 failed (exit $rc)" >&2
  if [[ -f $log_file ]]; then
    cat "$log_file" >&2 || true
  fi
  exit "$rc"
fi

if [[ ! -d $runtime_root ]]; then
  echo "::error::Deferred x86sim runtime fetch succeeded but RuntimeRoot is missing: $runtime_root" >&2
  if [[ -f $log_file ]]; then
    tail -n 100 "$log_file" >&2 || true
  fi
  exit 1
fi

echo "x86sim runtime 24B8117 ready (waited ${waited}s after build overlap)"
