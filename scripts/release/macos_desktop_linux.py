#!/usr/bin/env python3
"""Assemble, sign and independently verify the macOS desktop app on ubuntu-24.04.

There is no macOS host in CI. Compose's `createDistributable` only builds an app image for
the host OS, so the macOS `Parlor.app` is assembled from reviewed, pinned inputs instead:

* the application JARs and launcher configuration of the Linux Compose image (identical
  bytecode; the only OS-specific JAR is Skiko's native runtime);
* the strictly verified macOS Skiko runtime JAR resolved by
  `:composeApp:resolveMacosDesktopSkikoRuntime` under Gradle dependency verification;
* a runtime cross-linked by the pinned Linux Temurin `jlink` from the pinned macOS Temurin
  `jmods` of the identical JDK build (jlink supports foreign-platform module paths of the
  same version);
* jpackage's own macOS launcher and default icon, read from the pinned macOS
  `jdk.jpackage.jmod`, the same bytes jpackage would copy on a Mac.

Signing and notarization use the pinned `rcodesign` (apple-codesign) CLI. Rehearsals are
ad-hoc signed; protected candidates are Developer ID signed with the hardened runtime and
notarized through the App Store Connect API key. `verify_app` independently re-reads every
Mach-O, CodeDirectory page hash, special slot, CMS signer and `CodeResources` seal.

Lost coverage, documented in docs/RELEASE_GATES.md: the packaged launcher is not executed
(no macOS host), and Gatekeeper (`spctl`) assessment is replaced by notarization acceptance
plus the stapled ticket.
"""
from __future__ import annotations

import hashlib
import json
import os
import plistlib
import re
import shutil
import stat
import struct
import subprocess
import sys
import tarfile
import tempfile
import time
import urllib.error
import urllib.request
import zipfile
from pathlib import Path

from scripts.release import ios_candidate_linux as codesign
from scripts.release.distribution_image import NATIVE_NAMES, verified_skiko_jar
from scripts.release.github_distribution import MAX_FILE, OUT, ROOT, require, version

CONFIG = ROOT / "config/github-distribution/macos/toolchain.json"
TOOLS = OUT / "macos-toolchain"
IMAGE_ROOT = OUT / "macos-image"
LINUX_IMAGE = ROOT / "composeApp/build/compose/binaries/main/app/Parlor"
APP_NAME = "Parlor.app"
ARCHITECTURES = {"macos-arm64": ("arm64", "aarch64"), "macos-x64": ("x86_64", "x86_64")}
JVM_ENTITLEMENTS = {"com.apple.security.cs.allow-jit": True, "com.apple.security.cs.allow-unsigned-executable-memory": True}
# jpackage's default jlink options (jdk.jpackage JLinkBundlerHelper) for a self-contained runtime.
LINK_OPTIONS = ("--strip-debug", "--no-header-files", "--no-man-pages", "--strip-native-commands")
LC_VERSION_MIN_MACOSX = 0x24
PLATFORM_MACOS = 1
CS_ADHOC = 0x2
CS_RUNTIME = 0x10000
ZIP_TIME = (1980, 1, 1, 0, 0, 0)
MAX_PATHS = 50_000
MAX_MACHOS = 1_000
MAX_DOWNLOAD_ATTEMPTS = 3
TOOL_OUTPUT_TAIL = 6_000


def config() -> dict:
    value = json.loads(CONFIG.read_text(encoding="utf-8"))
    require(isinstance(value, dict) and value.get("schema") == 1, "Unsupported macOS desktop toolchain pins")
    records = [*value["temurin"]["assets"].values(), value["rcodesign"]]
    require(set(value["temurin"]["assets"]) == {"linux-x64", *ARCHITECTURES}, "macOS desktop JDK pins are incomplete")
    for record in records:
        require(record["url"].startswith("https://github.com/") and re.fullmatch(r"[0-9a-f]{64}", record["sha256"]) is not None
                and type(record["bytes"]) is int and 0 < record["bytes"] <= MAX_FILE, "Invalid pinned macOS desktop input")
    return value


def tool_output(command: list[str], *, timeout: int = 900, env: dict | None = None) -> str:
    """Credential-free tools only: print a bounded diagnostic tail on failure."""
    try:
        completed = subprocess.run(command, capture_output=True, text=True, timeout=timeout, env=env, check=False)
    except subprocess.TimeoutExpired:
        raise RuntimeError(f"{Path(command[0]).name} timed out") from None
    if completed.returncode != 0:
        tail = (completed.stdout + completed.stderr)[-TOOL_OUTPUT_TAIL:]
        print(tail, file=sys.stderr)
        raise RuntimeError(f"{Path(command[0]).name} {command[1] if len(command) > 1 else ''} failed (exit {completed.returncode})")
    return completed.stdout


def fetch(record: dict, destination: Path) -> Path:
    """Download one pinned input; its exact size and SHA-256 are the only trust anchor."""
    require(not destination.exists() and not destination.is_symlink(), "Refusing to overwrite a pinned download")
    partial = destination.with_name(destination.name + ".part")
    for attempt in range(1, MAX_DOWNLOAD_ATTEMPTS + 1):
        partial.unlink(missing_ok=True)
        try:
            value, total = hashlib.sha256(), 0
            with urllib.request.urlopen(record["url"], timeout=120) as response, partial.open("xb") as output:
                for block in iter(lambda: response.read(1024 * 1024), b""):
                    total += len(block)
                    require(total <= record["bytes"], "Pinned download exceeds its reviewed size")
                    value.update(block)
                    output.write(block)
            require(total == record["bytes"] and value.hexdigest() == record["sha256"], "Pinned download digest differs")
            os.replace(partial, destination)
            return destination
        except (urllib.error.URLError, ConnectionError, TimeoutError) as error:
            partial.unlink(missing_ok=True)
            if attempt == MAX_DOWNLOAD_ATTEMPTS:
                raise RuntimeError(f"Pinned download failed: {type(error).__name__}") from None
            time.sleep(5 * attempt)
        except BaseException:
            partial.unlink(missing_ok=True)  # A digest/size mismatch never leaves unverified bytes behind.
            raise
    raise RuntimeError("Pinned download failed")


def extract_tar(archive: Path, destination: Path) -> Path:
    require(not destination.exists(), "Refusing to overwrite an extracted toolchain")
    destination.mkdir(parents=True)
    with tarfile.open(archive, "r:gz") as tar:
        members = tar.getmembers()
        require(0 < len(members) <= MAX_PATHS, "Toolchain archive has an unreviewed entry count")
        # The data filter rejects absolute/parent paths, links escaping the destination and devices.
        tar.extractall(destination, filter="data")
    children = [child for child in destination.iterdir()]
    require(len(children) == 1 and children[0].is_dir() and not children[0].is_symlink(), "Toolchain archive layout differs")
    return children[0]


def read_release(home: Path) -> dict[str, str]:
    values = {}
    for line in (home / "release").read_text(encoding="utf-8").splitlines():
        match = re.fullmatch(r'([A-Z_]+)="(.*)"', line)
        if match:
            values[match[1]] = match[2]
    return values


def toolchain(platform: str) -> dict[str, Path]:
    require(platform in ARCHITECTURES, "Unknown macOS desktop platform")
    pins = config()
    TOOLS.mkdir(parents=True, exist_ok=True)
    downloads = TOOLS / "downloads"
    downloads.mkdir(exist_ok=True)

    def jdk(name: str) -> Path:
        root = TOOLS / f"jdk-{name}"
        if not root.exists():
            extract_tar(fetch(pins["temurin"]["assets"][name], downloads / f"jdk-{name}.tar.gz"), root)
        children = list(root.iterdir())
        require(len(children) == 1, "Pinned JDK layout differs")
        return children[0] / "Contents/Home" if name.startswith("macos-") else children[0]

    host, target = jdk("linux-x64"), jdk(platform)
    host_release, target_release = read_release(host), read_release(target)
    require(host_release.get("OS_NAME") == "Linux" and target_release.get("OS_NAME") == "Darwin"
            and target_release.get("OS_ARCH") == ARCHITECTURES[platform][1], "Pinned JDK platform differs")
    # Cross-linking requires the identical JDK build on both sides; jlink also enforces this.
    for key in ("JAVA_VERSION", "JAVA_RUNTIME_VERSION", "IMPLEMENTOR_VERSION"):
        require(host_release.get(key) and host_release.get(key) == target_release.get(key), "Host and macOS JDK builds differ")
    require(pins["temurin"]["java_version"] in host_release.get("IMPLEMENTOR_VERSION", "")
            or pins["temurin"]["java_version"] in host_release.get("JAVA_RUNTIME_VERSION", ""), "Pinned JDK version differs")
    rcodesign = TOOLS / "rcodesign"
    if not rcodesign.exists():
        record = pins["rcodesign"]
        archive = fetch(record, downloads / "rcodesign.tar.gz")
        with tarfile.open(archive, "r:gz") as tar:
            member = tar.getmember(record["member"])
            require(member.isfile() and 0 < member.size <= 256 * 1024 * 1024, "rcodesign archive layout differs")
            stream = tar.extractfile(member)
            require(stream is not None, "rcodesign archive layout differs")
            with rcodesign.open("xb") as output:
                shutil.copyfileobj(stream, output)
        rcodesign.chmod(0o755)
    require(pins["rcodesign"]["version"] in tool_output([str(rcodesign), "--version"], timeout=60), "rcodesign version differs")
    return {"host": host, "target": target, "rcodesign": rcodesign}


def image_path(platform: str) -> Path:
    require(platform in ARCHITECTURES, "Unknown macOS desktop platform")
    return IMAGE_ROOT / platform / APP_NAME


def reject_links(root: Path) -> None:
    paths = list(root.rglob("*"))
    require(len(paths) <= MAX_PATHS, "Application image has too many paths")
    for path in paths:
        require(not path.is_symlink(), f"Symbolic links are not reviewed in the macOS app: {path.relative_to(root).as_posix()}")


def copy_application_payload(source: Path, destination: Path) -> None:
    require(source.is_dir() and not source.is_symlink() and (source / "Parlor.cfg").is_file(), "Linux application payload is missing")
    reject_links(source)
    shutil.copytree(source, destination, ignore=shutil.ignore_patterns(".jpackage.xml"))


def swap_skiko(directory: Path, platform: str) -> dict:
    """Replace the host Skiko runtime JAR with the verified macOS one and extract its JNI library."""
    skiko = json.loads((ROOT / "config/third-party-notices.json").read_text(encoding="utf-8"))["upstream_versions"]["skiko"]
    host_jars = list(directory.glob("skiko-awt-runtime-*.jar"))
    require(len(host_jars) == 1 and host_jars[0].name.startswith(f"skiko-awt-runtime-linux-x64-{skiko}"),
            "Expected exactly the reviewed Linux Skiko runtime JAR in the source image")
    # Compose's Linux createDistributable unpacks the host JNI library (and its checksum) beside the
    # JAR. Only that exact pair may be present; it is dropped with the Linux runtime JAR it came from.
    host_native = NATIVE_NAMES["linux-x64"]
    extracted = {path.name for path in directory.iterdir()
                 if path.suffix in {".so", ".dylib", ".dll", ".jnilib"} or path.name.endswith(".so.sha256")}
    require(extracted <= {host_native, host_native + ".sha256"},
            "The source image contains unreviewed native code")
    for name in sorted(extracted):
        path = directory / name
        require(path.is_file() and not path.is_symlink(), "Host native code is redirected")
        path.unlink()
    source = verified_skiko_jar(platform)
    host_name = host_jars[0].name
    target_name = host_name.replace("linux-x64", platform, 1)
    shutil.copyfile(source, directory / target_name)
    host_jars[0].unlink()
    cfg = directory / "Parlor.cfg"
    lines = cfg.read_text(encoding="utf-8").splitlines()
    entry = f"app.classpath=$APPDIR/{host_name}"
    require(lines.count(entry) == 1, "Launcher configuration does not reference the Skiko runtime exactly once")
    cfg.write_text("\n".join(f"app.classpath=$APPDIR/{target_name}" if line == entry else line for line in lines) + "\n",
                   encoding="utf-8")
    native = directory / NATIVE_NAMES[platform]
    with zipfile.ZipFile(source) as archive:
        info = archive.getinfo(NATIVE_NAMES[platform])
        require(0 < info.file_size <= 128 * 1024 * 1024, "Invalid macOS Skiko JNI payload")
        with native.open("xb") as output:
            output.write(archive.read(info))
    native.chmod(0o755)
    return {"source_jar": target_name, "source_jar_sha256": codesign.sha256_file(source)}


def materialize_links(home: Path) -> list[str]:
    """jlink may alias duplicate legal notices; replace only bounded internal file links with bytes."""
    root = home.resolve(strict=True)
    replaced = []
    for path in sorted(home.rglob("*")):
        if not path.is_symlink():
            continue
        target = path.resolve(strict=True)
        require(target.is_relative_to(root) and target.is_file() and target.stat().st_size <= 1024 * 1024
                and "legal" in path.relative_to(home).parts, "Runtime link escapes the legal notices or exceeds its bound")
        content = target.read_bytes()
        path.unlink()
        with path.open("xb") as output:
            output.write(content)
        path.chmod(0o644)
        replaced.append(path.relative_to(home).as_posix())
    return replaced


def link_runtime(tools: dict[str, Path], bundle: Path, platform: str) -> dict:
    home = bundle / "Contents/Home"
    jmods = tools["target"] / "jmods"
    # includeAllModules = true in composeApp/build.gradle.kts: the same complete module set jpackage links on a Mac.
    modules = sorted(path.name[:-len(".jmod")] for path in jmods.glob("*.jmod"))
    require(len(modules) >= 50 and "java.base" in modules, "Pinned macOS JDK has no complete jmods directory")
    tool_output([str(tools["host"] / "bin/jlink"), "--module-path", str(jmods), "--add-modules", ",".join(modules),
                 "--release-info", str(tools["target"] / "release"), *LINK_OPTIONS, "--output", str(home)])
    release = read_release(home)
    require(release.get("OS_NAME") == "Darwin" and release.get("OS_ARCH") == ARCHITECTURES[platform][1],
            "Linked runtime targets the wrong platform")
    linked = set(release.get("MODULES", "").split())
    require(linked == set(modules), "Linked runtime module set differs")
    aliases = materialize_links(home)
    macos = bundle / "Contents/MacOS"
    macos.mkdir(parents=True)
    shutil.copyfile(home / "lib/libjli.dylib", macos / "libjli.dylib")
    (macos / "libjli.dylib").chmod(0o755)
    identifier = config()["info_plist"]["CFBundleIdentifier"]
    (bundle / "Contents/Info.plist").write_bytes(plistlib.dumps({
        "CFBundleDevelopmentRegion": "English", "CFBundleExecutable": "libjli.dylib",
        "CFBundleIdentifier": f"com.oracle.java.{identifier}", "CFBundleInfoDictionaryVersion": "6.0",
        "CFBundleName": "Java Runtime Image", "CFBundlePackageType": "BNDL",
        "CFBundleShortVersionString": release["JAVA_VERSION"], "CFBundleSignature": "????",
        "CFBundleVersion": release["JAVA_VERSION"],
    }, sort_keys=True))
    return {"modules": len(modules), "java_runtime_version": release.get("JAVA_RUNTIME_VERSION"), "materialized_links": aliases}


def jpackage_resources(tools: dict[str, Path], work: Path) -> tuple[Path, Path]:
    extracted = work / "jdk.jpackage"
    tool_output([str(tools["host"] / "bin/jmod"), "extract", "--dir", str(extracted),
                 str(tools["target"] / "jmods/jdk.jpackage.jmod")], timeout=300)
    launchers = [path for path in extracted.rglob("jpackageapplauncher*") if path.is_file()]
    icons = [path for path in extracted.rglob("JavaApp.icns") if path.is_file()]
    require(len(launchers) == 1 and launchers[0].name == "jpackageapplauncher" and len(icons) == 1,
            "The pinned macOS jdk.jpackage launcher resources differ from the reviewed layout: "
            + json.dumps(sorted(path.relative_to(extracted).as_posix() for path in launchers)))
    return launchers[0], icons[0]


def info_plist() -> dict:
    pins = config()["info_plist"]
    value = version()
    return {
        **pins,
        "CFBundleAllowMixedLocalizations": True, "CFBundleDevelopmentRegion": "English",
        "CFBundleInfoDictionaryVersion": "6.0", "CFBundlePackageType": "APPL", "CFBundleSignature": "????",
        "CFBundleShortVersionString": value["name"], "CFBundleVersion": str(value["build"]),
        "NSHighResolutionCapable": True, "NSSupportsAutomaticGraphicsSwitching": True,
    }


def macho_records(root: Path, platform: str) -> list[dict]:
    """Every Mach-O must be macOS code for exactly this job's architecture."""
    expected = ARCHITECTURES[platform][0]
    records = []
    for path in sorted(root.rglob("*")):
        if path.is_symlink() or not path.is_file() or not codesign.is_macho(path):
            continue
        require(path.stat().st_size <= codesign.MAX_MACHO_BYTES, "Mach-O exceeds its inspection bound")
        architectures, platforms = [], set()
        for cputype, data in codesign.macho_slices(path.read_bytes()):
            architectures.append(codesign.CPU_NAMES.get(cputype, hex(cputype)))
            for command, offset, _size in codesign.load_commands(data):
                if command == codesign.LC_BUILD_VERSION:
                    platforms.add(struct.unpack_from("<I", data, offset + 8)[0])
                elif command == LC_VERSION_MIN_MACOSX:
                    platforms.add(PLATFORM_MACOS)
        relative = path.relative_to(root).as_posix()
        require(architectures == [expected], f"Mach-O is not thin {expected}: {relative}")
        require(platforms == {PLATFORM_MACOS}, f"Mach-O does not target macOS: {relative}")
        records.append({"path": relative, "sha256": codesign.sha256_file(path)})
    require(0 < len(records) <= MAX_MACHOS, "Unexpected macOS native code count")
    return records


def assemble(platform: str) -> dict:
    """Build the unsigned macOS app from the Linux image and pinned macOS inputs."""
    require(sys.platform.startswith("linux"), "The macOS desktop app is assembled on the Linux runner")
    require((LINUX_IMAGE / "lib/app/Parlor.cfg").is_file() and (LINUX_IMAGE / "lib/runtime/release").is_file(),
            "The Linux Compose application image is missing")
    tools = toolchain(platform)
    app = image_path(platform)
    require(not app.exists(), "Refusing to overwrite a macOS app image")
    contents = app / "Contents"
    (contents / "MacOS").mkdir(parents=True)
    (contents / "Resources").mkdir()
    copy_application_payload(LINUX_IMAGE / "lib/app", contents / "app")
    skiko = swap_skiko(contents / "app", platform)
    runtime = link_runtime(tools, contents / "runtime", platform)
    with tempfile.TemporaryDirectory(prefix="parlor-jpackage-resources-") as temporary:
        launcher, icon = jpackage_resources(tools, Path(temporary))
        shutil.copyfile(launcher, contents / "MacOS/Parlor")
        shutil.copyfile(icon, contents / "Resources/Parlor.icns")
    (contents / "MacOS/Parlor").chmod(0o755)
    (contents / "Info.plist").write_bytes(plistlib.dumps(info_plist(), sort_keys=True))
    (contents / "PkgInfo").write_bytes(b"APPL????")
    reject_links(app)
    return {"skiko": skiko, "runtime": runtime, "machos": len(macho_records(app, platform))}


def machos_with_entitlements(root: Path, *, exclude: set[str] | None = None) -> list[str]:
    """Return bundle-relative paths of Mach-O binaries carrying embedded entitlements."""
    skip = exclude or set()
    found = []
    for path in sorted(root.rglob("*")):
        if path.is_symlink() or not path.is_file() or not codesign.is_macho(path):
            continue
        relative = path.relative_to(root).as_posix()
        if relative in skip:
            continue
        data = path.read_bytes()
        for _cputype, slice_data in codesign.macho_slices(data):
            try:
                _offset, entries = codesign.superblob(slice_data)
            except RuntimeError:
                continue
            if codesign.CSSLOT_ENTITLEMENTS in entries:
                found.append(relative)
                break
    return found


def sign_bundle(app: Path, platform: str, identity: list[str], *, entitlements: Path | None = None,
                protected: bool = False) -> None:
    """Sign the Skiko JNI library first, refresh its sealed checksum, then the whole bundle.

    rcodesign re-signs every nested Mach-O (unlike `codesign` without --deep) and preserves
    upstream entitlements by default. Temurin's bundled macOS binaries ship with Eclipse-signed
    entitlements (including library-validation bypasses), so explicitly override every Mach-O's
    entitlements with an empty plist (or the reviewed JVM entitlements on the main launcher).
    Signing the JNI library on its own first keeps the `.sha256` resource beside it truthful when
    the bundle seal is computed; the bundle pass excludes it so its bytes cannot change after that.
    """
    rcodesign = str(toolchain(platform)["rcodesign"])
    native = app / "Contents/app" / NATIVE_NAMES[platform]
    checksum = native.with_name(native.name + ".sha256")
    require(native.is_file() and checksum.is_file(), "Prepared Skiko JNI library or checksum is missing")
    from scripts.release.github_distribution import run as protected_run  # never echoes output

    def execute(command: list[str]) -> None:
        if protected:
            protected_run(command, timeout=1800, env=signing_environment())
        else:
            tool_output(command, timeout=1800)

    with tempfile.TemporaryDirectory(prefix="parlor-macos-entitlements-") as temporary:
        empty_entitlements = Path(temporary) / "empty-entitlements.plist"
        empty_entitlements.write_bytes(plistlib.dumps({}))
        execute([rcodesign, "sign", *identity, "--entitlements-xml-file", str(empty_entitlements), str(native)])
        checksum.write_text(codesign.sha256_file(native), encoding="ascii")
        main_entitlements = entitlements if entitlements is not None else empty_entitlements
        bundle_options = [
            *identity,
            "--exclude", f"Contents/app/{native.name}",
            "--entitlements-xml-file", str(main_entitlements),
        ]
        # Clear any pre-embedded upstream Temurin/JDK entitlements on nested Mach-O binaries.
        for relative in machos_with_entitlements(app, exclude={f"Contents/app/{native.name}", "Contents/MacOS/Parlor"}):
            bundle_options += ["--entitlements-xml-file", f"{relative}:{empty_entitlements}"]
        execute([rcodesign, "sign", *bundle_options, str(app)])
    require(checksum.read_text(encoding="ascii") == codesign.sha256_file(native),
            "Skiko JNI library changed after its checksum was sealed")


def sign_adhoc(app: Path, platform: str) -> None:
    """Rehearsal/public-test seal: ad-hoc, like the retired `codesign --force --sign -`."""
    sign_bundle(app, platform, [])


# --- independent verification -------------------------------------------------------------


def code_directory_fields(directory: bytes) -> tuple[int, str]:
    version_value, flags = struct.unpack_from(">II", directory, 8)
    team = ""
    if version_value >= 0x20200:
        team_offset = struct.unpack_from(">I", directory, 48)[0]
        if team_offset:
            team = directory[team_offset:directory.index(b"\0", team_offset)].decode("utf-8")
    return flags, team


def verify_macho(path: Path, work: Path, *, signer: str | None, team: str | None, hardened: bool,
                 info: Path | None = None, resources: Path | None = None) -> dict:
    data = path.read_bytes()
    cdhashes, entitlements, identifier = set(), None, ""
    for _cputype, slice_data in codesign.macho_slices(data):
        offset, entries = codesign.superblob(slice_data)
        special = {1: info.read_bytes() if info else None, 2: entries.get(codesign.CSSLOT_REQUIREMENTS),
                   3: resources.read_bytes() if resources else None, 5: entries.get(codesign.CSSLOT_ENTITLEMENTS),
                   7: entries.get(codesign.CSSLOT_DER_ENTITLEMENTS)}
        directories = codesign.code_directories(entries)
        for directory in directories:
            identifier = codesign.verify_code_directory(slice_data, offset, directory, special, allow_adhoc=signer is None)
            flags, recorded_team = code_directory_fields(directory)
            if signer is None:
                require(flags & CS_ADHOC != 0, f"Rehearsal code is not ad-hoc sealed: {path.name}")
            else:
                require(flags & CS_ADHOC == 0 and recorded_team == team, f"Native team differs: {path.name}")
                require(not hardened or flags & CS_RUNTIME != 0, f"Hardened runtime is missing: {path.name}")
            cdhashes.add(codesign.cdhash(directory))
        wrapper = entries.get(codesign.CSSLOT_SIGNATURESLOT)
        if signer is None:
            require(wrapper is None or len(wrapper) == 8, f"Ad-hoc code unexpectedly carries a CMS signature: {path.name}")
        else:
            require(wrapper is not None, f"Signed code has no CMS signature: {path.name}")
            der = codesign.cms_signer_certificate(wrapper, directories[0], work)
            require(codesign.certificate_sha256_der(der) == signer, f"Native signature certificate differs: {path.name}")
        blob = entries.get(codesign.CSSLOT_ENTITLEMENTS)
        if blob is not None:
            require(struct.unpack_from(">I", blob, 0)[0] == codesign.CSMAGIC_EMBEDDED_ENTITLEMENTS, "Malformed entitlements")
            entitlements = plistlib.loads(blob[8:])
    if entitlements is not None:
        require(isinstance(entitlements, dict) and all(JVM_ENTITLEMENTS.get(key) is True and value is True
                                                       for key, value in entitlements.items()),
                "Unexpected production entitlement (debug/library-validation bypass is forbidden)")
    return {"cdhashes": cdhashes, "identifier": identifier, "entitlements": entitlements}


def nested_bundles(contents: Path) -> list[Path]:
    found = []
    for info in sorted(contents.rglob("Contents/Info.plist")):
        bundle = info.parent.parent
        if bundle != contents.parent and (bundle / "Contents/_CodeSignature/CodeResources").is_file():
            found.append(bundle)
    return found


def verify_bundle(bundle: Path, work: Path, *, signer: str | None, team: str | None, hardened: bool,
                  report: dict, stapled_allowed: bool) -> dict:
    contents = bundle / "Contents"
    info_path = contents / "Info.plist"
    info = codesign.read_plist(info_path)
    executable = info.get("CFBundleExecutable") if isinstance(info, dict) else None
    require(isinstance(executable, str) and executable and "/" not in executable, f"{bundle.name} has no CFBundleExecutable")
    main = contents / "MacOS" / executable
    resources = contents / "_CodeSignature/CodeResources"
    require(main.is_file() and os.access(main, os.X_OK) and resources.is_file(), f"{bundle.name} is not a sealed bundle")
    main_code = verify_macho(main, work, signer=signer, team=team, hardened=hardened, info=info_path, resources=resources)
    require(main_code["identifier"] == info.get("CFBundleIdentifier"), f"{bundle.name} signing identifier differs")
    report["signed_code"].append(main.relative_to(report["root"]).as_posix())
    nested = {path.relative_to(contents).as_posix(): path for path in nested_bundles(contents)}
    for relative, path in nested.items():
        verify_bundle(path, work, signer=signer, team=team, hardened=hardened, report=report, stapled_allowed=False)
    seal = codesign.read_plist(resources)
    files2 = seal.get("files2") if isinstance(seal, dict) else None
    require(isinstance(files2, dict), f"{bundle.name} resource seal has no files2 dictionary")
    seen = set()
    for path in sorted(contents.rglob("*")):
        relative = path.relative_to(contents).as_posix()
        require(not path.is_symlink(), f"{bundle.name} contains a symbolic link: {relative}")
        if path.is_dir():
            continue
        if relative.startswith("_CodeSignature/") or relative in {f"MacOS/{executable}", "Info.plist", "PkgInfo"}:
            continue
        if relative == "CodeResources" and stapled_allowed:
            continue  # The stapled notarization ticket lives outside the seal by design.
        entry = files2.get(relative)
        require(isinstance(entry, dict), f"{bundle.name} contains an unsealed file: {relative}")
        seen.add(relative)
        machine_code = codesign.is_macho(path)
        if machine_code and not any(relative.startswith(name + "/") for name in nested):
            verified = verify_macho(path, work, signer=signer, team=team, hardened=hardened)
            report["signed_code"].append(path.relative_to(report["root"]).as_posix())
        else:
            verified = None
        if "cdhash" in entry:
            require(verified is not None and entry["cdhash"] in verified["cdhashes"],
                    f"{bundle.name} resource seal does not match nested code {relative}")
        else:
            require(isinstance(entry.get("hash2"), bytes) and hashlib.sha256(path.read_bytes()).digest() == entry["hash2"],
                    f"{bundle.name} sealed resource hash mismatch: {relative}")
    for relative, entry in files2.items():
        require(relative in seen or (isinstance(entry, dict) and entry.get("optional") is True),
                f"{bundle.name} sealed resource is missing: {relative}")
    return main_code


def verify_app(app: Path, platform: str, *, signer: str | None = None, team: str | None = None,
               hardened: bool = False, stapled: bool = False) -> dict:
    """Independent structural and signature verification of a macOS app on Linux."""
    require(app.name == APP_NAME and app.is_dir() and not app.is_symlink(), "Invalid macOS app")
    reject_links(app)
    info = codesign.read_plist(app / "Contents/Info.plist")
    expected = info_plist()
    differing = sorted(key for key, value in expected.items() if info.get(key) != value)
    require(not differing, "macOS app Info.plist differs: " + ", ".join(differing))
    require((app / "Contents/PkgInfo").read_bytes() == b"APPL????", "macOS PkgInfo differs")
    for name in ("en", "ar"):
        require((app / f"Contents/Resources/{name}.lproj/InfoPlist.strings").is_file(), "Missing native Local Network translation")
    report: dict = {"root": app, "signed_code": []}
    machos = macho_records(app, platform)
    with tempfile.TemporaryDirectory(prefix="parlor-macos-verify-") as temporary:
        main = verify_bundle(app, Path(temporary), signer=signer, team=team, hardened=hardened, report=report,
                             stapled_allowed=stapled)
    signed = set(report["signed_code"])
    unsigned = sorted(record["path"] for record in machos if record["path"] not in signed)
    require(not unsigned, "Mach-O outside every verified signature: " + json.dumps(unsigned[:10]))
    if stapled:
        ticket = app / "Contents/CodeResources"
        require(ticket.is_file() and 0 < ticket.stat().st_size <= 1024 * 1024, "Notarization ticket is not stapled")
    if signer is not None:
        require(main["entitlements"] == JVM_ENTITLEMENTS, "Launcher entitlements differ from the reviewed JVM set")
    return {"machos": len(machos), "signed_code": len(signed), "signing": "adhoc" if signer is None else "developer-id",
            "hardened_runtime": hardened, "stapled": stapled}


# --- archive ------------------------------------------------------------------------------


def write_zip(app: Path, destination: Path) -> None:
    """Deterministic zip of Parlor.app (what `ditto -c -k --keepParent` ships), modes preserved."""
    require(not destination.exists(), "Refusing to overwrite a macOS archive")
    reject_links(app)
    entries = [app, *sorted(app.rglob("*"))]
    require(len(entries) <= MAX_PATHS, "macOS archive has too many paths")
    with zipfile.ZipFile(destination, "x", compression=zipfile.ZIP_DEFLATED, compresslevel=9) as archive:
        for path in entries:
            name = path.relative_to(app.parent).as_posix()
            mode = path.lstat().st_mode
            if path.is_dir():
                info = zipfile.ZipInfo(name + "/", ZIP_TIME)
                info.external_attr = (stat.S_IFDIR | 0o755) << 16 | 0x10
                archive.writestr(info, b"")
            else:
                info = zipfile.ZipInfo(name, ZIP_TIME)
                info.external_attr = (stat.S_IFREG | (0o755 if mode & 0o111 else 0o644)) << 16
                info.compress_type = zipfile.ZIP_DEFLATED
                info.create_system = 3
                with path.open("rb") as source, archive.open(info, "w") as output:
                    shutil.copyfileobj(source, output, 1024 * 1024)


def extract_zip(archive: Path, destination: Path) -> Path:
    require(not destination.exists(), "Refusing to overwrite an extracted macOS app")
    destination.mkdir(parents=True)
    with zipfile.ZipFile(archive) as zipped:
        entries = zipped.infolist()
        require(0 < len(entries) <= MAX_PATHS and sum(entry.file_size for entry in entries) <= 2 * MAX_FILE,
                "macOS archive exceeds its bound")
        names = set()
        for entry in entries:
            name = entry.filename
            mode = entry.external_attr >> 16
            require(name == f"{APP_NAME}/" or name.startswith(f"{APP_NAME}/"), "macOS archive has an unexpected root")
            require(".." not in name.split("/") and not name.startswith("/") and "\\" not in name and name not in names,
                    "Unsafe or duplicate macOS archive path")
            require(not stat.S_ISLNK(mode), "macOS archive contains a symbolic link")
            names.add(name)
            target = destination / name
            if name.endswith("/"):
                target.mkdir(parents=True, exist_ok=True)
                continue
            target.parent.mkdir(parents=True, exist_ok=True)
            with zipped.open(entry) as source, target.open("xb") as output:
                shutil.copyfileobj(source, output, 1024 * 1024)
            target.chmod(0o755 if mode & 0o111 else 0o644)
    return destination / APP_NAME


# --- protected Developer ID signing and notarization (candidate only) ---------------------


def signing_environment() -> dict[str, str]:
    """rcodesign never inherits protected variables; secrets reach it only as 0600 files."""
    return {key: value for key, value in os.environ.items()
            if not key.startswith(("GH_DIST_", "GH_TOKEN", "GITHUB_TOKEN", "ACTIONS_"))}


def sign_developer_id(app: Path, platform: str, p12: Path, password_file: Path, entitlements: Path) -> None:
    # --for-notarization: Developer ID required, Apple time-stamp server, hardened runtime on every Mach-O.
    sign_bundle(app, platform, ["--p12-file", str(p12), "--p12-password-file", str(password_file), "--for-notarization"],
                entitlements=entitlements, protected=True)


def notarize_and_staple(app: Path, platform: str, key_json: Path) -> None:
    from scripts.release.github_distribution import run as protected_run
    rcodesign = toolchain(platform)["rcodesign"]
    # notary-submit zips the bundle, uploads it through the App Store Connect notary API, waits for
    # the verdict (non-zero exit unless Accepted) and staples the ticket into Contents/CodeResources.
    protected_run([str(rcodesign), "notary-submit", "--api-key-file", str(key_json), "--staple",
                   "--max-wait-seconds", "1800", str(app)], timeout=2100, env=signing_environment())


def encode_api_key(platform: str, issuer: str, key_id: str, p8: Path, destination: Path) -> None:
    from scripts.release.github_distribution import run as protected_run
    rcodesign = toolchain(platform)["rcodesign"]
    protected_run([str(rcodesign), "encode-app-store-connect-api-key", "-o", str(destination), issuer, key_id, str(p8)],
                  timeout=60, env=signing_environment())
    destination.chmod(0o600)
