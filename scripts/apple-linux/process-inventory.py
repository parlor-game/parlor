#!/usr/bin/env python3
"""Inventory this user's processes on a Linux Apple lane (design input for Linux worker hygiene).

Usage: process-inventory.py LABEL OUT.json

Records, per process owned by the current effective UID: pid, ppid, start ticks, comm,
the executable path (only when it is under RUNNER_TEMP, the workspace or /mnt, otherwise
its basename), and whether the process carries this job's exact RUNNER_TRACKING_ID. The
environment itself is never recorded or printed.
"""
import json
import os
import sys
from pathlib import Path

MAX_PROCESSES = 4096
MAX_ENVIRON = 1024 * 1024


def read(path, limit=65536):
    with open(path, "rb") as handle:
        return handle.read(limit)


def stat_fields(pid):
    raw = read(f"/proc/{pid}/stat").decode("utf-8", "replace")
    comm = raw[raw.index("(") + 1:raw.rindex(")")]
    rest = raw[raw.rindex(")") + 2:].split()
    return comm, int(rest[1]), int(rest[19])  # comm, ppid, starttime (field 22)


def effective_uid(pid):
    for line in read(f"/proc/{pid}/status").decode().splitlines():
        if line.startswith("Uid:"):
            return int(line.split()[2])
    raise ValueError("no Uid line")


def public_path(path, roots):
    return path if any(path == root or path.startswith(root + "/") for root in roots) else Path(path).name


def main(label, output):
    tracking = os.environ.get("RUNNER_TRACKING_ID", "")
    roots = [value for value in (os.environ.get("RUNNER_TEMP"), os.environ.get("GITHUB_WORKSPACE"), "/mnt") if value]
    uid, me = os.geteuid(), os.getpid()
    pids = sorted(int(name) for name in os.listdir("/proc") if name.isdigit())
    if len(pids) > MAX_PROCESSES:
        raise SystemExit("process inventory ceiling exceeded")
    records = []
    for pid in pids:
        if pid == me:
            continue
        try:
            if effective_uid(pid) != uid:
                continue
            comm, ppid, started = stat_fields(pid)
            try:
                executable = public_path(os.readlink(f"/proc/{pid}/exe"), roots)
            except OSError as error:
                executable = f"<unreadable:{error.errno}>"
            try:
                environ = read(f"/proc/{pid}/environ", MAX_ENVIRON).split(b"\0")
                marker = next((entry[len(b"RUNNER_TRACKING_ID="):].decode("utf-8", "replace")
                               for entry in environ if entry.startswith(b"RUNNER_TRACKING_ID=")), None)
                tracked = "none" if marker is None else "same" if marker == tracking else "other"
            except OSError as error:
                tracked = f"<unreadable:{error.errno}>"
            records.append({"pid": pid, "ppid": ppid, "start_ticks": started, "comm": comm,
                            "exe": executable, "tracking": tracked})
        except (OSError, ValueError):
            continue  # Exited during the scan.
    result = {"label": label, "uid": uid, "count": len(records), "processes": records}
    Path(output).parent.mkdir(parents=True, exist_ok=True)
    Path(output).write_text(json.dumps(result, indent=2) + "\n")
    for record in records:
        print(f"[{label}] {record['pid']:>7} {record['ppid']:>7} {record['tracking']:<6} "
              f"{record['comm']:<16} {record['exe']}")
    return 0


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__.split("\n\n")[1])
    sys.exit(main(sys.argv[1], sys.argv[2]))
