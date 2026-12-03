"""Source and installed-byte receipts for debug packages."""

import hashlib
import json
import os
import re
from pathlib import Path
import shutil
import subprocess
import sys

APP_IDS = {"android": "me.parlor.android.debug", "ios": "me.parlor.ios.debug"}
UITA_SHA = "7c4cbb734494ebc7a11e1c4a0af9861dc84cd14d"


def command(*argv, timeout=120, **kwargs):
    return subprocess.check_output(argv, text=True, timeout=timeout, **kwargs).strip()


def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def bundle_entries(bundle):
    entries = {}
    for path in sorted(bundle.rglob("*")):
        name = path.relative_to(bundle).as_posix()
        if path.is_symlink():
            entries[name] = ("link", str(path.readlink()))
        elif path.is_file():
            entries[name] = ("file", digest(path))
    if not entries:
        raise ValueError("Empty application bundle")
    return entries


def bundle_manifest(bundle):
    entries = [[name, *value] for name, value in sorted(bundle_entries(bundle).items())]
    return hashlib.sha256(json.dumps(entries, separators=(",", ":")).encode()).hexdigest()


def bundle_diff_summary(expected_bundle, observed_bundle, *, limit=20):
    expected = bundle_entries(expected_bundle)
    observed = bundle_entries(observed_bundle)
    added = sorted(observed.keys() - expected.keys())
    missing = sorted(expected.keys() - observed.keys())
    changed = sorted(name for name in expected.keys() & observed.keys() if expected[name] != observed[name])
    parts = []
    for label, names in (("added", added), ("missing", missing), ("changed", changed)):
        if names:
            sample = ", ".join(names[:limit])
            suffix = f" (+{len(names) - limit} more)" if len(names) > limit else ""
            parts.append(f"{label}={len(names)} [{sample}{suffix}]")
    return "; ".join(parts) or "identical entries"


def revision():
    source = {"sha": command("git", "rev-parse", "HEAD"), "tree": command("git", "rev-parse", "HEAD^{tree}")}
    if os.environ.get("GITHUB_SHA", source["sha"]) != source["sha"]:
        raise ValueError("Checkout does not match the workflow revision")
    return source


def verify_package(directory, platform, source):
    receipt = json.loads((directory / "source.json").read_text())
    file = directory / ("app.apk" if platform == "android" else "app.zip")
    if receipt["source"] != source or receipt["platform"] != platform or receipt["archive"] != digest(file):
        raise ValueError("Package source or archive digest mismatch")
    return receipt


def record_package(platform, directory, source_package):
    directory.mkdir(parents=True, exist_ok=False)
    if platform == "android":
        archive = directory / "app.apk"
        shutil.copyfile(source_package, archive)
        installed = digest(archive)
    else:
        archive = directory / "app.zip"
        installed = bundle_manifest(source_package)
        command("ditto", "-c", "-k", "--keepParent", str(source_package), str(archive))
    (directory / "source.json").write_text(json.dumps(
        {"source": revision(), "platform": platform, "archive": digest(archive), "installed": installed},
        indent=2,
    ) + "\n")


def check_installed(platform, device, receipt, *, reference_bundle=None):
    app_id = APP_IDS[platform]
    if platform == "android":
        adb = ("adb", "-s", device, "shell")
        location = command(*adb, "pm", "path", app_id)
        if not re.fullmatch(r"package:/[^\n]+/base\.apk", location):
            raise ValueError("Expected one installed base APK")
        observed = command(*adb, "sha256sum", location.removeprefix("package:"), timeout=30).split()[0]
    else:
        installed = command("xcrun", "simctl", "get_app_container", device, app_id, "app", timeout=120)
        command("codesign", "--verify", "--strict", installed, timeout=60)
        observed_bundle = Path(installed)
        observed = bundle_manifest(observed_bundle)
        if observed != receipt["installed"]:
            detail = ""
            if reference_bundle is None and os.environ.get("RUNNER_TEMP"):
                candidate = Path(os.environ["RUNNER_TEMP"]) / "parlor-extracted" / "Parlor.app"
                if candidate.is_dir():
                    reference_bundle = candidate
            if reference_bundle is not None and reference_bundle.is_dir():
                detail = f" ({bundle_diff_summary(reference_bundle, observed_bundle)})"
            raise ValueError(f"Installed application digest mismatch{detail}")
    if observed != receipt["installed"]:
        raise ValueError("Installed application digest mismatch")
    return observed


def install(platform, device, work):
    package = work / "parlor-package"
    receipt = verify_package(package, platform, revision())
    app_id = APP_IDS[platform]
    if platform == "android":
        adb = ("adb", "-s", device)
        if command(*adb, "shell", "getprop", "ro.kernel.qemu") != "1":
            raise ValueError("Expected an owned Android emulator")
        command(*adb, "install", str(package / "app.apk"), stdin=subprocess.DEVNULL)
        observed = check_installed(platform, device, receipt)
    else:
        extracted = work / "parlor-extracted"
        command("ditto", "-x", "-k", str(package / "app.zip"), str(extracted))
        app = extracted / "Parlor.app"
        if bundle_manifest(app) != receipt["installed"]:
            raise ValueError("Extracted Simulator bundle digest mismatch")
        command("codesign", "--verify", "--strict", str(app))
        command("xcrun", "simctl", "install", device, str(app), timeout=180)
        observed = check_installed(platform, device, receipt, reference_bundle=app)
    (work / "parlor-proof" / "installed.json").write_text(
        json.dumps({**receipt, "observed": observed, "app_id": app_id, "controller_sha": UITA_SHA}, indent=2) + "\n"
    )


if __name__ == "__main__":
    if sys.argv[1] == "install":
        install(*sys.argv[2:], Path(os.environ["RUNNER_TEMP"]))
    else:
        platform, output_path, source_path = sys.argv[1:]
        record_package(platform, Path(output_path), Path(source_path))
