#!/usr/bin/env python3
"""Build/probe native installers with the wrapper and JDK 21; never publish."""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import platform as host
import plistlib
import shutil
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path

from scripts.release.github_distribution import OUT, ROOT, PLATFORMS, canonical, digest, filename, read_log_tail, require, run, run_logged, version
from scripts.release.distribution_image import (
    inventory_digest, materialize_linux_runtime_notices, prepare_skiko, require_same_image, verify_no_embedded_native,
)
from scripts.release import macos_desktop_linux as macos
# Reuse the existing standalone artifact inspector without duplicating its privacy/manifest allowlists.
sys.path.insert(0, str(ROOT / "scripts/verification"))
from scripts.verification.android_release_artifacts import inspect_manifest

WORK = OUT / "work"
WINDOWS_UPGRADE_UUID = "fd36ca1f-9707-486a-8104-22b16cb475a6"
LINUX_RESOURCES = ROOT / "config/github-distribution/linux"
BUILD_LOG_LIMIT = 256 * 1024 * 1024
BUILD_LOG_TAIL_BYTES = 18_000
BUILD_TIMEOUT_SECONDS = 5400


def check_host(platform: str) -> None:
    expected = {"android": ("Linux", "x86_64"), "linux-x64": ("Linux", "x86_64"),
                "windows-x64": ("Windows", "amd64"),
                # No macOS host: the macOS app is assembled, signed and verified on ubuntu-24.04.
                "macos-arm64": ("Linux", "x86_64"), "macos-x64": ("Linux", "x86_64")}
    system, arch = expected[platform]
    require(host.system() == system and host.machine().lower() == arch.lower(), "Wrong packaging host/architecture")


def java_tool(name: str) -> str:
    home = Path(os.environ["JAVA_HOME"])
    tool = home / "bin" / (name + (".exe" if host.system() == "Windows" else ""))
    require(tool.is_file(), "JDK tool is missing")
    return str(tool)


def gradle(tasks: list[str]) -> None:
    OUT.mkdir(parents=True, exist_ok=True)
    # --no-daemon may still launch Gradle's single-use daemon, which detaches
    # from the wrapper's POSIX session. Isolate ONLY its registry; artifact and
    # wrapper caches remain shared. Cleanup never searches/stops global daemons.
    registry = Path(tempfile.mkdtemp(prefix="owned-gradle-daemons-", dir=OUT)).resolve()
    registry_option = "-Dorg.gradle.daemon.registry.base=" + str(registry)
    wrapper = str(ROOT / ("gradlew.bat" if host.system() == "Windows" else "gradlew"))
    # This step never receives signing credentials. Build/daemon logs are not
    # included in frozen/public bundles; retain them on failure for diagnosis.
    command = [wrapper, *tasks, "--dependency-verification=strict", "--no-daemon",
               "--console=plain", "--stacktrace", "-Pkotlin.compiler.execution.strategy=in-process", registry_option]
    log = OUT / "build.log"
    try:
        try:
            code = run_logged(command, log, timeout=BUILD_TIMEOUT_SECONDS, output_limit=BUILD_LOG_LIMIT)
        except RuntimeError:
            if log.is_file():
                print(read_log_tail(log, BUILD_LOG_TAIL_BYTES))
            raise
        if code:
            print(read_log_tail(log, BUILD_LOG_TAIL_BYTES))
        require(code == 0, "Wrapper build failed; see build/github-distribution/build.log")
    finally:
        # BaseDirOption is verified against the pinned Gradle 8.13 implementation.
        # A daemon can exit on client loss first; an empty owned registry is fine.
        # Do not remove registry/logs or infer successful cleanup when stop fails.
        stop = [wrapper, "--stop", registry_option, "--console=plain"]
        try:
            stopped = run_logged(stop, registry / "stop.log", timeout=90, output_limit=1024 * 1024)
        except (RuntimeError, OSError):
            raise RuntimeError("Invocation-owned Gradle cleanup failed; private registry and logs retained") from None
        require(stopped == 0, "Invocation-owned Gradle cleanup failed; private registry and logs retained")


def image_path(platform: str) -> Path:
    if platform.startswith("macos-"):
        return macos.image_path(platform)
    return ROOT / "composeApp/build/compose/binaries/main/app/Parlor"


def launcher(image: Path, platform: str) -> Path:
    require(not platform.startswith("macos-"), "The macOS launcher cannot run on the Linux packaging host")
    return image / ("Parlor.exe" if platform.startswith("windows-") else "bin/Parlor")


def probe(image: Path, platform: str) -> None:
    # The opt-in entry returns before Koin/storage/network initialization. Still isolate its home and native extraction.
    with tempfile.TemporaryDirectory(prefix="parlor-runtime-probe-") as temporary:
        env = {key: value for key, value in os.environ.items()
               if not key.startswith("GH_DIST_") and key not in {"GH_TOKEN", "GITHUB_TOKEN", "JDK_JAVA_OPTIONS"}}
        env["JAVA_TOOL_OPTIONS"] = f'-Duser.home="{temporary}" -Djava.io.tmpdir="{temporary}"'
        receipt = Path(temporary) / "probe-ok.txt"
        env["PARLOR_DISTRIBUTION_PROBE_OUTPUT"] = str(receipt)
        text = run([str(launcher(image, platform)), "--verify-distribution"], timeout=60, env=env)
        if receipt.is_file() and not receipt.is_symlink():
            text = text + "\n" + receipt.read_text(encoding="utf-8")
        require("PARLOR_DISTRIBUTION_SMOKE_OK" in text, "Packaged crypto/native runtime probe did not complete")


def prepare_image(image: Path, platform: str) -> None:
    if platform.startswith("macos-"):
        localize_mac(image)
    native = prepare_skiko(image, platform)
    notices = materialize_linux_runtime_notices(image, platform)
    metadata = prepare_installer_metadata(image, platform)
    if platform.startswith("macos-"):
        macos.sign_adhoc(image, platform)
        macos.verify_app(image, platform)
    verify_no_embedded_native(image)
    (OUT / "prepared-image.json").write_bytes(canonical({
        "platform": platform, "native": native, "runtime_notices": notices, "installer_metadata": metadata,
        "image_sha256": inventory_digest(image),
    }))


def prepare_installer_metadata(image: Path, platform: str) -> list[dict]:
    """Bind jpackage's installed-only metadata BEFORE comparing/hashing images.

    Windows PackageFile writes the UTF-8 application name without a newline.
    Debian's copyright resource is overridden with the same reviewed bytes in
    the source image. Neither file is excluded from installed-image equality.
    """
    if platform == "windows-x64":
        relative, content = "app/.package", b"Parlor"
    elif platform == "linux-x64":
        source = LINUX_RESOURCES / "copyright"
        require(source.is_file() and not source.is_symlink() and 0 < source.stat().st_size <= 64 * 1024,
                "Missing or invalid reviewed Debian copyright metadata")
        relative, content = "share/doc/copyright", source.read_bytes()
    else:
        return []
    require(image.is_dir() and not image.is_symlink(), "Invalid installer metadata image")
    path = image / relative
    for part in (path.parent, *path.parent.parents):
        if part == image:
            break
        require(not part.is_symlink(), "Redirected installer metadata directory")
    path.parent.mkdir(parents=True, exist_ok=True)
    require(not path.is_symlink(), "Redirected installer metadata")
    if path.exists():
        require(path.is_file() and path.stat().st_size == len(content) and path.read_bytes() == content,
                "Pre-existing installer metadata differs from reviewed bytes")
    else:
        with path.open("xb") as output:
            output.write(content)
    return [{"path": relative, "sha256": digest(path)}]


def inspect_notices(archives: list[Path], apk: bool = False) -> None:
    manifest = json.loads((ROOT / "config/third-party-notices.json").read_text(encoding="utf-8"))
    prefix = ("assets/" if apk else "") + "composeResources/com.parlor.app.resources/files/legal/"
    found = {}
    for path in archives:
        with zipfile.ZipFile(path) as archive:
            require(len(archive.infolist()) <= 100000, "Excessive packaged ZIP entries")
            for entry in archive.infolist():
                if entry.filename.startswith(prefix) and not entry.is_dir():
                    name = entry.filename[len(prefix):]
                    require(name not in found and entry.file_size <= 1024 * 1024, "Duplicate or oversized packaged notice")
                    found[name] = (entry.file_size, hashlib.sha256(archive.read(entry)).hexdigest())
    expected = {item["name"]: (item["bytes"], item["sha256"]) for item in manifest["files"]}
    require(found == expected, "Packaged notices differ from the reviewed source")


def android_tool(name: str) -> str:
    sdk = Path(os.environ.get("ANDROID_HOME") or os.environ["ANDROID_SDK_ROOT"])
    if name == "apkanalyzer":
        tool = sdk / "cmdline-tools/latest/bin/apkanalyzer"
    else:
        tool = sdk / "build-tools/36.0.0" / name
    require(tool.is_file(), "Pinned Android SDK tool is missing")
    return str(tool)


def inspect_apk(path: Path) -> None:
    manifest = run([android_tool("apkanalyzer"), "manifest", "print", str(path)])
    inspect_manifest(manifest.encode(), version()["name"], version()["build"])
    inspect_notices([path], apk=True)


def localize_mac(image: Path) -> None:
    for language in ("en", "ar"):
        # Reuse the reviewed bilingual native LAN rationale; do not copy iOS bundle-name substitutions.
        source = (ROOT / f"iosApp/iosApp/{language}.lproj/InfoPlist.strings").read_text(encoding="utf-8")
        lines = [line for line in source.splitlines() if line.startswith('"NSLocalNetworkUsageDescription"')]
        require(len(lines) == 1, "Missing native Local Network translation")
        target = image / "Contents/Resources" / f"{language}.lproj"
        target.mkdir(exist_ok=True)
        (target / "InfoPlist.strings").write_text(lines[0] + "\n", encoding="utf-8")
    inspect_mac_metadata(image)


def inspect_mac_metadata(image: Path) -> None:
    with (image / "Contents/Info.plist").open("rb") as stream:
        info = plistlib.load(stream)
    require(info.get("CFBundleIdentifier") == "me.parlor.desktop" and info.get("CFBundleShortVersionString") == version()["name"],
            "macOS app identity or version differs")
    require(info.get("CFBundleVersion") == str(version()["build"]), "macOS build number differs from the version source")
    require(info.get("LSMinimumSystemVersion") == "11.0", "macOS minimum version must cover the JDK/Skiko runtime")
    require(info.get("NSBonjourServices") == ["_p2pkit2._tcp"] and bool(info.get("NSLocalNetworkUsageDescription")), "macOS LAN declarations differ")


def package(platform: str) -> Path:
    image = image_path(platform)
    final = WORK / filename(platform, version())
    require(image.is_dir() and not image.is_symlink(), "Missing app image")
    require(not (OUT / "frozen").exists(), "Cannot repackage frozen bytes")
    if platform.startswith("macos-"):
        # A deterministic zip of Parlor.app (a DMG needs hdiutil, which only exists on macOS).
        # Stage beside the final name so a re-package after signing replaces it atomically.
        staged = final.with_name(final.name + ".partial")
        staged.unlink(missing_ok=True)
        try:
            macos.write_zip(image, staged)
            with zipfile.ZipFile(staged) as archive:
                require(archive.testzip() is None, "macOS archive failed its CRC verification")
            os.replace(staged, final)
        finally:
            staged.unlink(missing_ok=True)
    else:
        output = WORK / "installer"
        output.mkdir(exist_ok=True)
        for old in output.glob("*.*"):
            require(old.suffix in {".msi", ".deb"} and not old.is_symlink(), "Unexpected installer output")
            old.unlink()
        command = [java_tool("jpackage"), "--type", PLATFORMS[platform], "--dest", str(output), "--name", "Parlor",
                   "--app-image", str(image), "--app-version", version()["name"], "--vendor", "Parlor"]
        if platform.startswith("windows-"):
            command += ["--win-per-user-install", "--win-menu", "--win-shortcut", "--win-upgrade-uuid", WINDOWS_UPGRADE_UUID]
        else:
            command += ["--linux-package-name", "parlor", "--linux-app-category", "Game", "--linux-app-release", str(version()["build"]),
                        "--resource-dir", str(LINUX_RESOURCES)]
        run(command, timeout=600)
        files = list(output.glob(f"*.{PLATFORMS[platform]}"))
        require(len(files) == 1, "Expected one native installer")
        shutil.copyfile(files[0], final)
    return final


def windows_installer_properties(path: Path) -> dict[str, str]:
    """Read MSI identity without installing/executing it. All native handles are scoped."""
    import ctypes
    from ctypes import wintypes

    require(host.system() == "Windows", "MSI inspection requires Windows")
    msi = ctypes.WinDLL("msi")
    handle, result = wintypes.UINT, wintypes.UINT
    signatures = {
        "MsiOpenDatabaseW": [wintypes.LPCWSTR, wintypes.LPCWSTR, ctypes.POINTER(handle)],
        "MsiDatabaseOpenViewW": [handle, wintypes.LPCWSTR, ctypes.POINTER(handle)],
        "MsiViewExecute": [handle, handle], "MsiViewFetch": [handle, ctypes.POINTER(handle)],
        "MsiRecordGetStringW": [handle, wintypes.UINT, wintypes.LPWSTR, ctypes.POINTER(wintypes.DWORD)],
        "MsiCloseHandle": [handle],
    }
    for name, arguments in signatures.items():
        function = getattr(msi, name)
        function.argtypes, function.restype = arguments, result
    database, view = handle(), handle()
    try:
        require(msi.MsiOpenDatabaseW(str(path), None, ctypes.byref(database)) == 0, "Cannot inspect MSI database")
        query = "SELECT `Property`, `Value` FROM `Property` WHERE `Property` = 'ProductName' OR `Property` = 'ProductVersion' OR `Property` = 'UpgradeCode'"
        require(msi.MsiDatabaseOpenViewW(database, query, ctypes.byref(view)) == 0 and msi.MsiViewExecute(view, 0) == 0,
                "Cannot query MSI identity")
        values = {}
        for _ in range(4):
            record = handle()
            status = msi.MsiViewFetch(view, ctypes.byref(record))
            if status == 259:  # ERROR_NO_MORE_ITEMS
                return values
            try:
                require(status == 0, "Cannot read MSI identity")
                fields = []
                for field in (1, 2):
                    buffer, size = ctypes.create_unicode_buffer(256), wintypes.DWORD(256)
                    require(msi.MsiRecordGetStringW(record, field, buffer, ctypes.byref(size)) == 0, "Invalid or excessive MSI identity")
                    fields.append(buffer.value)
                require(fields[0] not in values, "Duplicate MSI identity property")
                values[fields[0]] = fields[1]
            finally:
                if record.value:
                    msi.MsiCloseHandle(record)
        raise RuntimeError("Excessive MSI identity rows")
    finally:
        for item in (view, database):
            if item.value:
                msi.MsiCloseHandle(item)


def inspect_windows_metadata(path: Path) -> None:
    properties = windows_installer_properties(path)
    require(properties.get("ProductName") == "Parlor", "MSI application identity differs")
    require(properties.get("ProductVersion") == version()["name"], "MSI product version differs")
    require(properties.get("UpgradeCode", "").lower() == "{" + WINDOWS_UPGRADE_UUID + "}", "MSI upgrade identity differs")


def inspect_installer(platform: str, path: Path, verify_image=None) -> None:
    if platform.startswith("macos-"):
        with tempfile.TemporaryDirectory(prefix="parlor-macos-inspect-") as temporary:
            app = macos.extract_zip(path, Path(temporary) / "extracted")
            require_same_image(image_path(platform), app)
            inspect_mac_metadata(app)
            if verify_image is not None:
                verify_image(app)
            else:
                macos.verify_app(app, platform)
            inspect_notices(list(app.rglob("*.jar")))
            # No macOS host can launch it; the identical bytecode was probed through the Linux image.
    elif platform == "linux-x64":
        require(run(["dpkg-deb", "-f", str(path), "Package"]).strip() == "parlor", "Debian package identity differs")
        require(run(["dpkg-deb", "-f", str(path), "Architecture"]).strip() == "amd64", "Debian architecture differs")
        require(run(["dpkg-deb", "-f", str(path), "Version"]).strip() == f"{version()['name']}-{version()['build']}",
                "Debian version/build differs")
        with tempfile.TemporaryDirectory(prefix="parlor-deb-inspect-") as temporary:
            run(["dpkg-deb", "-x", str(path), temporary])
            apps = list(Path(temporary).glob("opt/*/bin/Parlor"))
            require(len(apps) == 1, "Debian launcher is missing or ambiguous")
            require_same_image(image_path(platform), apps[0].parent.parent)
            if verify_image is not None:
                verify_image(apps[0].parent.parent)
            probe(apps[0].parent.parent, platform)
            inspect_notices(list(Path(temporary).rglob("*.jar")))
    else:
        inspect_windows_metadata(path)
        with tempfile.TemporaryDirectory(prefix="parlor-msi-inspect-") as temporary:
            run(["msiexec.exe", "/a", str(path), "/qn", f"TARGETDIR={temporary}"], timeout=180)
            apps = list(Path(temporary).rglob("Parlor.exe"))
            require(len(apps) == 1, "MSI launcher is missing or ambiguous")
            require_same_image(image_path(platform), apps[0].parent)
            if verify_image is not None:
                verify_image(apps[0].parent)
            probe(apps[0].parent, platform)
            inspect_notices(list(Path(temporary).rglob("*.jar")))


def build(platform: str) -> None:
    check_host(platform)
    require(not WORK.exists() and not (OUT / "frozen").exists(), "Refusing to overwrite a previous package build")
    WORK.mkdir(parents=True)
    if platform == "android":
        gradle([":composeApp:verifyApplicationIdentities", ":composeApp:assembleRelease"])
        apks = list((ROOT / "composeApp/build/outputs/apk/release").glob("*.apk"))
        require(len(apks) == 1, "Expected one release APK")
        final = WORK / filename(platform, version())
        shutil.copyfile(apks[0], final)
        inspect_apk(final)
    elif platform.startswith("macos-"):
        gradle(["productionDesktopCheck", ":composeApp:createDistributable", ":composeApp:resolveMacosDesktopSkikoRuntime"])
        # The macOS launcher cannot run here. Probe the Linux image that supplies the identical
        # application JARs, then assemble the macOS app from it and pinned macOS inputs.
        probe(macos.LINUX_IMAGE, "linux-x64")
        macos.assemble(platform)
        image = image_path(platform)
        prepare_image(image, platform)
        inspect_notices(list(image.rglob("*.jar")))
        final = package(platform)
        inspect_installer(platform, final)
    else:
        gradle(["productionDesktopCheck", ":composeApp:createDistributable"])
        image = image_path(platform)
        prepare_image(image, platform)
        inspect_notices(list(image.rglob("*.jar")))
        probe(image, platform)
        final = package(platform)
        inspect_installer(platform, final)
    receipt = {"passed": True, "signing": "unsigned-rehearsal", "artifact_sha256": digest(final), "package_inspection": True}
    if platform != "android":
        receipt["image_sha256"] = inventory_digest(image)
    (OUT / "validation.json").write_bytes(canonical(receipt))
    print(f"Verified unsigned build rehearsal: {final.name}")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("operation", choices=["build", "package", "inspect"])
    parser.add_argument("--platform", choices=list(PLATFORMS), required=True)
    args = parser.parse_args()
    if args.operation == "build":
        build(args.platform)
    elif args.operation == "package":
        package(args.platform)
    else:
        inspect_installer(args.platform, WORK / filename(args.platform, version()))


if __name__ == "__main__":
    try:
        main()
    except (RuntimeError, OSError, ValueError, subprocess.SubprocessError) as error:
        print(f"Packaging failed: {type(error).__name__}: {error}", file=sys.stderr)
        raise SystemExit(2)
