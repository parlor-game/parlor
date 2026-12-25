"""Source and installed-byte receipts for debug packages."""

import hashlib
import json
import os
import plistlib
import re
from pathlib import Path
import shutil
import subprocess
import sys
import tarfile

APP_IDS = {"android": "me.parlor.android.debug", "ios": "me.parlor.ios.debug"}
# v5.7.4 on both platforms: Android DaemonInstrumentation (#153), x86sim focus/keyboard (#158, #159), and physical iOS fixes (#145, #146).
UITA_SHA = {"android": "90ee90a4519805aa5075b50d58a0639474278b28",
            "ios": "90ee90a4519805aa5075b50d58a0639474278b28"}
RELEASE_TOOLS = Path(__file__).resolve().parents[2] / "release"
ARCHIVES = {"android": "app.apk", "ios": "app.tar"}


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


def x86sim(device, *args, timeout=120):
    return command("x86sim", "--phone", device, *args, timeout=timeout)


def verify_simulator_bundle(app, app_id):
    """Linux replacement for `codesign --verify --strict` on the x86sim Simulator app.

    Checks the bundle identity, a thin arm64 iOS Simulator main executable, and every page and
    special-slot hash (Info.plist, requirements, CodeResources, entitlements) of its CodeDirectory.
    The xtool Debug build is ad-hoc signed, as Xcode's `CODE_SIGN_IDENTITY=-` build was.
    """
    if str(RELEASE_TOOLS) not in sys.path:
        sys.path.insert(0, str(RELEASE_TOOLS))
    import ios_candidate_linux as code

    info_path = app / "Info.plist"
    info = plistlib.loads(info_path.read_bytes())
    if info.get("CFBundleIdentifier") != app_id:
        raise ValueError("Simulator bundle identifier mismatch")
    executable = app / info["CFBundleExecutable"]
    if executable.is_symlink() or not executable.is_file():
        raise ValueError("Simulator executable is missing or redirected")
    slices = code.macho_slices(executable.read_bytes())
    if [cpu for cpu, _ in slices] != [code.CPU_TYPE_ARM64]:
        raise ValueError("Expected a thin arm64 Simulator executable")
    data = slices[0][1]
    if {name for name, _ in code.build_platforms(data)} != {"IOSSIMULATOR"}:
        raise ValueError("Executable is not built for the iOS Simulator")
    offset, entries = code.superblob(data)
    resources = app / "_CodeSignature" / "CodeResources"
    special = {1: info_path.read_bytes(), 2: entries.get(code.CSSLOT_REQUIREMENTS),
               3: resources.read_bytes() if resources.is_file() else None,
               5: entries.get(code.CSSLOT_ENTITLEMENTS), 7: entries.get(code.CSSLOT_DER_ENTITLEMENTS)}
    for directory in code.code_directories(entries):
        if code.verify_code_directory(data, offset, directory, special, allow_adhoc=True) != app_id:
            raise ValueError("Simulator CodeDirectory identifier mismatch")


def write_bundle_tar(bundle, archive):
    with tarfile.open(archive, "x", format=tarfile.PAX_FORMAT) as output:
        output.add(bundle, arcname=bundle.name, recursive=True)


def extract_bundle_tar(archive, destination):
    destination.mkdir(parents=True, exist_ok=False)
    with tarfile.open(archive) as source:
        source.extractall(destination, filter="data")
    return destination / "Parlor.app"


def revision():
    source = {"sha": command("git", "rev-parse", "HEAD"), "tree": command("git", "rev-parse", "HEAD^{tree}")}
    if os.environ.get("GITHUB_SHA", source["sha"]) != source["sha"]:
        raise ValueError("Checkout does not match the workflow revision")
    return source


def verify_package(directory, platform, source):
    receipt = json.loads((directory / "source.json").read_text())
    file = directory / ARCHIVES[platform]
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
        archive = directory / ARCHIVES[platform]
        verify_simulator_bundle(source_package, APP_IDS[platform])
        installed = bundle_manifest(source_package)
        write_bundle_tar(source_package, archive)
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
        installed = x86sim(device, "get_app_container", app_id, "app", timeout=120)
        observed_bundle = Path(installed)
        verify_simulator_bundle(observed_bundle, app_id)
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
        app = extract_bundle_tar(package / ARCHIVES[platform], work / "parlor-extracted")
        if bundle_manifest(app) != receipt["installed"]:
            raise ValueError("Extracted Simulator bundle digest mismatch")
        verify_simulator_bundle(app, app_id)
        x86sim(device, "install", str(app), timeout=300)
        observed = check_installed(platform, device, receipt, reference_bundle=app)
    (work / "parlor-proof" / "installed.json").write_text(
        json.dumps({**receipt, "observed": observed, "app_id": app_id, "controller_sha": UITA_SHA[platform]}, indent=2) + "\n"
    )


if __name__ == "__main__":
    if sys.argv[1] == "install":
        install(*sys.argv[2:], Path(os.environ["RUNNER_TEMP"]))
    else:
        platform, output_path, source_path = sys.argv[1:]
        record_package(platform, Path(output_path), Path(source_path))
