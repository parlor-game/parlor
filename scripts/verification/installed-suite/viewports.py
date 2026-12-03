"""Provision and retire the owned devices used by visual-review."""

import json
import os
from pathlib import Path
import re
from subprocess import SubprocessError
import sys
import time

from packages import command

VIEWPORTS = ("small", "large")
ANDROID = {"small": (750, 1334, 320), "large": (1080, 2400, 420)}
# Ranked by portrait layout size on the Xcode 26.3 runtimes. The runtime
# inventory can list older phones that are no longer supported by that runtime.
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
UUID = r"[0-9a-fA-F]{8}-(?:[0-9a-fA-F]{4}-){3}[0-9a-fA-F]{12}"
NATIVE_ERRORS = (OSError, SubprocessError)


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
        if (f"Override size: {size}" not in android_wm(device, "size").splitlines()
                or f"Override density: {density}" not in android_wm(device, "density").splitlines()):
            raise RuntimeError("Android viewport overrides did not pass native readback")
        write_json(output / "viewport.json", {
            "platform": "android", "viewport": viewport, "pixels": [width, height],
            "density_dpi": density, "dp": [round(value * 160 / density, 2) for value in (width, height)],
        })
        applied = True
    finally:
        if not applied:
            android_reset(device, output)


def select_iphone(device_types, runtimes, viewport):
    iphones = {item["name"]: item["identifier"] for item in device_types
               if item["identifier"].startswith("com.apple.CoreSimulator.SimDeviceType.iPhone-")}
    eligible = [item for item in runtimes if item.get("isAvailable") is True
                and item["version"] in ("26.3", "26.2") and ".iOS-" in item["identifier"]]
    for runtime in sorted(eligible, key=lambda item: item["version"], reverse=True):
        supported = {item["identifier"] for item in runtime.get("supportedDeviceTypes", [])}
        for name, width, height, scale in IOS[viewport]:
            if iphones.get(name) in supported:
                return {
                    "platform": "ios", "viewport": viewport, "model": name,
                    "device_type": iphones[name], "runtime": runtime["identifier"],
                    "points": [width, height], "pixels": [width * scale, height * scale],
                }
    raise RuntimeError(f"No supported {viewport} iPhone on the qualified iOS runtimes")


def simctl(*args, timeout=60):
    return command("/usr/bin/xcrun", "simctl", *args, timeout=timeout)


def simulator_devices():
    return json.loads(simctl("list", "devices", "-j"))["devices"]


def ios_create(viewport, work, output):
    types = json.loads(simctl("list", "devicetypes", "-j"))["devicetypes"]
    runtimes = json.loads(simctl("list", "runtimes", "-j"))["runtimes"]
    profile = select_iphone(types, runtimes, viewport)
    # Register the unique name before issuing create so always() can find
    # the simulator even if simctl times out before returning its UUID.
    name = f"Parlor visual {viewport} {os.environ['GITHUB_RUN_ID']}-{os.environ['GITHUB_RUN_ATTEMPT']}"
    ownership = {"name": name, "runtime": profile["runtime"]}
    write_json(work / "parlor-visual-simulator.json", ownership)
    device = simctl("create", name, profile["device_type"], profile["runtime"], timeout=90)
    if not re.fullmatch(UUID, device):
        raise RuntimeError("Simulator creation did not return a UUID")
    (work / "parlor-devices").write_text(device + "\n")
    owned = [item for item in simulator_devices().get(profile["runtime"], [])
             if item["udid"] == device and item["name"] == name
             and item["deviceTypeIdentifier"] == profile["device_type"] and item["isAvailable"]]
    if len(owned) != 1:
        raise RuntimeError("Simulator creation did not pass native readback")
    write_json(output / "viewport.json", {**profile, "udid": device})


def ios_cleanup(work, output):
    ownership_path = work / "parlor-visual-simulator.json"
    receipt = {"platform": "ios", "deleted": False, "devices": []}
    try:
        if ownership_path.is_file():
            owner = json.loads(ownership_path.read_text())
            device_file = work / "parlor-devices"
            known = device_file.read_text().strip() if device_file.is_file() else None

            def owned():
                return {item["udid"]: item["state"]
                        for item in simulator_devices().get(owner["runtime"], [])
                        if item["name"] == owner["name"] or (known and item["udid"] == known)}

            try:
                candidates = owned()
            except NATIVE_ERRORS:
                if known is None:
                    raise
                candidates = {known: "Unknown"}
            for device, state in candidates.items():
                if not re.fullmatch(UUID, device):
                    raise RuntimeError("Simulator inventory did not return a UUID")
                record = {"udid": device, "shutdown": "already-shutdown", "delete": "failed"}
                receipt["devices"].append(record)
                if state != "Shutdown":
                    try:
                        simctl("shutdown", device, timeout=30)
                        record["shutdown"] = "passed"
                    except NATIVE_ERRORS:
                        record["shutdown"] = "failed"
                # Deletion is still attempted after a shutdown error.
                for attempt in range(2):
                    try:
                        simctl("delete", device, timeout=30)
                        record["delete"] = "passed"
                        break
                    except NATIVE_ERRORS:
                        if attempt == 0:
                            time.sleep(1)
            receipt["deleted"] = not owned()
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
