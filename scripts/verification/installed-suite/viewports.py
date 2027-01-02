"""Provision and retire the owned devices used by visual-review."""

import hashlib
import json
import os
from pathlib import Path
import re
from subprocess import CalledProcessError, SubprocessError
import sys
import time

from packages import command

VIEWPORTS = ("small", "large")
ANDROID = {"small": (750, 1334, 320), "large": (1080, 2400, 420)}
# Ranked by portrait layout size. x86sim (ubuntu-24.04) creates a phone of the first model its
# pinned iOS runtime accepts; a model the runtime no longer supports is refused and skipped.
IOS = {
    "small": (
        ("iPhone SE (3rd generation)", 375, 667, 2),
        ("iPhone SE (2nd generation)", 375, 667, 2),
        ("iPhone 13 mini", 375, 812, 3),
        ("iPhone 12 mini", 375, 812, 3),
        ("iPhone 17e", 390, 844, 3),
        ("iPhone 16e", 390, 844, 3),
        ("iPhone 16", 390, 844, 3),
        ("iPhone 15", 390, 844, 3),
        ("iPhone 14", 390, 844, 3),
        ("iPhone 13", 390, 844, 3),
        ("iPhone 12", 390, 844, 3),
    ),
    "large": (
        ("iPhone 17 Pro Max", 440, 956, 3),
        ("iPhone 16 Pro Max", 440, 956, 3),
        ("iPhone 16 Plus", 430, 932, 3),
        ("iPhone 15 Pro Max", 430, 932, 3),
        ("iPhone 15 Plus", 430, 932, 3),
        ("iPhone 14 Pro Max", 430, 932, 3),
    ),
}
NATIVE_ERRORS = (OSError, SubprocessError)
MAX_X86SIM_SLUG = 24


def ios_device_name(viewport, run_id, run_attempt):
    if not (re.fullmatch(r"[a-z0-9]+", run_id) and re.fullmatch(r"[a-z0-9]+", run_attempt)):
        raise RuntimeError("The owned x86sim phone name does not fit the x86sim folder slug")
    candidate = f"pv-{viewport}-{run_id}-{run_attempt}"
    if len(candidate) <= MAX_X86SIM_SLUG:
        return candidate
    prefix = f"pv-{viewport}-"
    digest = hashlib.sha256(f"{viewport}-{run_id}-{run_attempt}".encode("ascii")).hexdigest()
    return prefix + digest[:MAX_X86SIM_SLUG - len(prefix)]


def write_json(path, value):
    temporary = path.with_suffix(".tmp")
    temporary.write_text(json.dumps(value, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    temporary.replace(path)


def android_wm(device, *args):
    return command("adb", "-s", device, "shell", "wm", *args, timeout=15)


def android_reset(device, output):
    checks = {}
    for setting in ("size", "density"):
        try:
            android_wm(device, setting, "reset")
            readback = android_wm(device, setting)
            checks[setting] = (readback.startswith(f"Physical {setting}:")
                               and f"Override {setting}:" not in readback)
        except NATIVE_ERRORS:
            checks[setting] = False
    restored = all(checks.values())
    write_json(output / "cleanup.json", {"platform": "android", "restored": restored, **checks})
    if not restored:
        raise RuntimeError("Android viewport reset did not pass native readback")


def android_configure(device, viewport, output):
    width, height, density = ANDROID[viewport]
    size = f"{width}x{height}"
    applied = False
    try:
        android_wm(device, "size", size)
        android_wm(device, "density", str(density))
        def readback_ok(kind, expected):
            raw = android_wm(device, kind)
            lines = [line.strip() for line in raw.splitlines()]
            ok = (f"Override {kind}: {expected}" in lines
                  or (f"Physical {kind}: {expected}" in lines
                      and not any(line.startswith(f"Override {kind}:") for line in lines)))
            return ok, raw

        size_ok, size_raw = readback_ok("size", size)
        if not size_ok:
            raise RuntimeError(
                f"Android viewport overrides did not pass native readback "
                f"(wanted={size}@{density}, size={size_raw!r})"
            )
        density_ok, density_raw = readback_ok("density", density)
        if not density_ok:
            raise RuntimeError(
                f"Android viewport overrides did not pass native readback "
                f"(wanted={size}@{density}, size={size_raw!r}, density={density_raw!r})"
            )
        write_json(output / "viewport.json", {
            "platform": "android", "viewport": viewport, "pixels": [width, height],
            "density_dpi": density, "dp": [round(value * 160 / density, 2) for value in (width, height)],
        })
        applied = True
    finally:
        if not applied:
            android_reset(device, output)


def x86sim(*args, timeout=60):
    return command("x86sim", *args, timeout=timeout)


def device_exists(name):
    try:
        x86sim("device", "path", name, timeout=30)
    except CalledProcessError:
        return False
    return True


def ios_create(viewport, work, output):
    runtime = os.environ["IOS_RUNTIME_BUILD"]
    # x86sim cuts a phone's folder slug to 24 characters; an owned name must fit it exactly.
    name = ios_device_name(viewport, os.environ["GITHUB_RUN_ID"], os.environ["GITHUB_RUN_ATTEMPT"])
    if len(name) > MAX_X86SIM_SLUG or not re.fullmatch(r"[a-z0-9]+(?:-[a-z0-9]+)*", name):
        raise RuntimeError("The owned x86sim phone name does not fit the x86sim folder slug")
    # Claim the name before create so always() retires even a half-created phone.
    write_json(work / "parlor-visual-simulator.json", {"name": name, "runtime": runtime})
    (work / "parlor-devices").write_text(name + "\n")
    for model, width, height, scale in IOS[viewport]:
        try:
            x86sim("device", "create", "--model", model, "--ios", runtime, name, timeout=180)
        except CalledProcessError:
            if device_exists(name):
                raise RuntimeError("A refused x86sim model left a partial phone") from None
            continue
        if not device_exists(name):
            raise RuntimeError("x86sim phone creation did not pass native readback")
        write_json(output / "viewport.json", {
            "platform": "ios", "viewport": viewport, "model": model, "runtime": runtime, "device": name,
            "points": [width, height], "pixels": [width * scale, height * scale],
        })
        return
    raise RuntimeError(f"No supported {viewport} iPhone on the pinned x86sim iOS runtime")


def ios_cleanup(work, output):
    ownership_path = work / "parlor-visual-simulator.json"
    receipt = {"platform": "ios", "deleted": False, "devices": []}
    try:
        if ownership_path.is_file():
            name = json.loads(ownership_path.read_text())["name"]
            record = {"device": name, "delete": "failed"}
            receipt["devices"].append(record)
            for attempt in range(2):
                try:
                    x86sim("device", "delete", name, "--stop", timeout=120)
                    record["delete"] = "passed"
                    break
                except NATIVE_ERRORS:
                    if attempt == 0:
                        time.sleep(1)
            receipt["deleted"] = not device_exists(name)
            if record["delete"] != "passed" and receipt["deleted"]:
                # darwinkit's delete --stop exits 0 once the phone and its overlay work folder are gone.
                raise RuntimeError("x86sim device delete --stop failed for the owned visual-review simulator")
        else:
            receipt["deleted"] = True
        if not receipt["deleted"]:
            raise RuntimeError("The owned visual-review simulator is still present")
    finally:
        write_json(output / "cleanup.json", receipt)


def main():
    operation, viewport = sys.argv[1:]
    if viewport not in VIEWPORTS:
        raise ValueError("Unknown viewport")
    work = Path(os.environ["RUNNER_TEMP"])
    output = work / "parlor-visual"
    output.mkdir(exist_ok=True)
    if operation == "android-configure":
        android_configure((work / "parlor-devices").read_text().strip(), viewport, output)
    elif operation == "android-reset":
        android_reset((work / "parlor-devices").read_text().strip(), output)
    elif operation == "ios-create":
        ios_create(viewport, work, output)
    elif operation == "ios-cleanup":
        ios_cleanup(work, output)
    else:
        raise ValueError("Unknown viewport operation")


if __name__ == "__main__":
    main()
