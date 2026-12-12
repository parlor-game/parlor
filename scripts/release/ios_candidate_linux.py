#!/usr/bin/env python3
"""Sign, package and validate the App Store iOS candidate on ubuntu-24.04.

This replaces the retired macOS keychain + `xcodebuild -exportArchive` + `codesign`
flow with Linux tools only:

* `xtool dev build --triple arm64-apple-ios` produces the unsigned Release app
  (scripts/apple-linux/build-ios-device-release.sh);
* `stamp-sdk-metadata` records the Xcode/SDK identity the app was compiled against
  (xtool does not stamp the DT* keys App Store Connect reads);
* `sign` signs a copy of that app with the protected distribution identity through
  `xtool sign` (embedded rcodesign), embeds the App Store provisioning profile, builds
  an xcarchive-shaped directory and a deterministic IPA;
* `validate` independently re-reads every Mach-O, code signature, CMS signer,
  entitlement, resource seal, provisioning profile and Info.plist field;
* `rehearse` exercises `sign` + `validate` end to end with a throwaway self-signed
  identity and profile generated inside the job, so the reviewed path runs on every
  verification without any Store credential.

Secrets are read only from files/environment named by the caller, written only below a
0700 temporary directory and removed before the command returns.
"""
from __future__ import annotations

import argparse
import datetime as dt
import hashlib
import json
import os
import plistlib
import re
import secrets
import shutil
import signal
import stat
import struct
import subprocess
import sys
import tempfile
import uuid
import zipfile
from pathlib import Path, PurePosixPath
from typing import Any

ROOT = Path(__file__).resolve().parents[2]
STORE_BUNDLE_ID = "me.parlor.ios"
REHEARSAL_TEAM_ID = "PRLR000000"
MAX_IPA_BYTES = 2 * 1024 * 1024 * 1024
MAX_ENTRIES = 100_000
MAX_MACHO_BYTES = 1024 * 1024 * 1024

CPU_TYPE_ARM64 = 0x0100000C
CPU_NAMES = {CPU_TYPE_ARM64: "arm64", 0x01000007: "x86_64", 7: "i386", 12: "arm", 0x0200000C: "arm64_32"}
LC_CODE_SIGNATURE = 0x1D
LC_BUILD_VERSION = 0x32
LC_VERSION_MIN_IPHONEOS = 0x25
PLATFORM_IOS = 2
PLATFORM_NAMES = {1: "MACOS", 2: "IOS", 3: "TVOS", 4: "WATCHOS", 6: "MACCATALYST", 7: "IOSSIMULATOR",
                  8: "TVOSSIMULATOR", 9: "WATCHOSSIMULATOR"}
CSMAGIC_EMBEDDED_SIGNATURE = 0xFADE0CC0
CSMAGIC_CODEDIRECTORY = 0xFADE0C02
CSMAGIC_REQUIREMENTS = 0xFADE0C01
CSMAGIC_EMBEDDED_ENTITLEMENTS = 0xFADE7171
CSMAGIC_EMBEDDED_DER_ENTITLEMENTS = 0xFADE7172
CSMAGIC_BLOBWRAPPER = 0xFADE0B01
CSSLOT_CODEDIRECTORY = 0
CSSLOT_REQUIREMENTS = 2
CSSLOT_ENTITLEMENTS = 5
CSSLOT_DER_ENTITLEMENTS = 7
CSSLOT_ALTERNATE_CODEDIRECTORIES = 0x1000
CSSLOT_SIGNATURESLOT = 0x10000
HASH_TYPES = {1: ("sha1", 20), 2: ("sha256", 32), 3: ("sha256", 20), 4: ("sha384", 48)}
ALLOWED_ENTITLEMENTS = {
    "application-identifier",
    "beta-reports-active",
    "com.apple.developer.team-identifier",
    "get-task-allow",
    "keychain-access-groups",
}
DT_COMPILER = "com.apple.compilers.llvm.clang.1_0"
MACHO_MAGICS = {b"\xcf\xfa\xed\xfe", b"\xce\xfa\xed\xfe", b"\xca\xfe\xba\xbe", b"\xca\xfe\xba\xbf"}


class CandidateError(RuntimeError):
    pass


def fail(message: str) -> None:
    raise CandidateError(message)


def policy() -> dict[str, Any]:
    return json.loads((ROOT / "config/release-policy.json").read_text(encoding="utf-8"))


def apple_policy() -> dict[str, Any]:
    return policy()["toolchains"]["apple"]


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def read_plist(path: Path) -> Any:
    try:
        return plistlib.loads(path.read_bytes())
    except (OSError, plistlib.InvalidFileException, ValueError) as error:
        fail(f"{path.name} is not a valid property list: {type(error).__name__}")
    return None


def run(command: list[str], *, env: dict[str, str] | None = None, capture: bool = False,
        input_bytes: bytes | None = None) -> bytes:
    result = subprocess.run(command, env=env, input=input_bytes, check=False,
                            stdout=subprocess.PIPE if capture else None, stderr=subprocess.PIPE)
    if result.returncode != 0:
        detail = result.stderr.decode("utf-8", "replace").strip().splitlines()[-1:] if result.stderr else []
        fail(f"{Path(command[0]).name} {command[1] if len(command) > 1 else ''} failed"
             + (f": {detail[0][:300]}" if detail else ""))
    return result.stdout or b""


def xcconfig_versions() -> tuple[str, str]:
    text = (ROOT / "config/parlor-version.xcconfig").read_text(encoding="utf-8")
    values = []
    for name in ("PARLOR_VERSION_NAME", "PARLOR_BUILD_NUMBER"):
        found = re.findall(r"(?m)^" + name + r"\s*=\s*(\S+)\s*$", text)
        if len(found) != 1:
            fail(f"expected exactly one {name} assignment")
        values.append(found[0])
    return values[0], values[1]


def normalize_fingerprint(value: str) -> str:
    return value.replace(":", "").strip().lower()


def certificate_sha256_der(der: bytes) -> str:
    return hashlib.sha256(der).hexdigest()


def pem_to_der(pem: bytes) -> bytes:
    return run(["openssl", "x509", "-outform", "DER"], capture=True, input_bytes=pem)


# ----------------------------------------------------------------------------------------
# Mach-O and code-signature parsing (independent of the signer that produced it)


def macho_slices(data: bytes) -> list[tuple[int, bytes]]:
    magic = data[:4]
    if magic in (b"\xca\xfe\xba\xbe", b"\xca\xfe\xba\xbf"):
        wide = magic == b"\xca\xfe\xba\xbf"
        count = struct.unpack_from(">I", data, 4)[0]
        if count == 0 or count > 16:
            fail("universal Mach-O has an unreviewed slice count")
        slices = []
        for index in range(count):
            if wide:
                cputype, _sub, offset, size, _align, _reserved = struct.unpack_from(">iiQQII", data, 8 + index * 32)
            else:
                cputype, _sub, offset, size, _align = struct.unpack_from(">iiIII", data, 8 + index * 20)
            if offset + size > len(data) or size < 32:
                fail("universal Mach-O slice is outside the file")
            slices.append((cputype & 0xFFFFFFFF, data[offset:offset + size]))
        return slices
    if magic == b"\xcf\xfa\xed\xfe":
        return [(struct.unpack_from("<I", data, 4)[0], data)]
    if magic == b"\xce\xfa\xed\xfe":
        return [(struct.unpack_from("<I", data, 4)[0], data)]
    fail("file is not a Mach-O image")
    return []


def load_commands(slice_data: bytes) -> list[tuple[int, int, int]]:
    magic = slice_data[:4]
    header = 32 if magic == b"\xcf\xfa\xed\xfe" else 28
    ncmds, sizeofcmds = struct.unpack_from("<II", slice_data, 16)
    if ncmds > 4096 or header + sizeofcmds > len(slice_data):
        fail("Mach-O load commands are outside the reviewed bound")
    commands = []
    offset = header
    for _ in range(ncmds):
        cmd, cmdsize = struct.unpack_from("<II", slice_data, offset)
        if cmdsize < 8 or offset + cmdsize > header + sizeofcmds:
            fail("Mach-O load command is malformed")
        commands.append((cmd, offset, cmdsize))
        offset += cmdsize
    return commands


def decode_version(value: int) -> str:
    return f"{value >> 16}.{(value >> 8) & 0xFF}.{value & 0xFF}"


def version_tuple(value: str) -> tuple[int, ...]:
    parts = [int(part) for part in value.split(".")]
    while len(parts) < 3:
        parts.append(0)
    return tuple(parts)


def build_platforms(slice_data: bytes) -> list[tuple[str, str]]:
    found = []
    for cmd, offset, _size in load_commands(slice_data):
        if cmd == LC_BUILD_VERSION:
            platform, minos = struct.unpack_from("<II", slice_data, offset + 8)
            found.append((PLATFORM_NAMES.get(platform, str(platform)), decode_version(minos)))
        elif cmd == LC_VERSION_MIN_IPHONEOS:
            version = struct.unpack_from("<I", slice_data, offset + 8)[0]
            found.append(("IOS", decode_version(version)))
    return found


def superblob(slice_data: bytes) -> tuple[int, dict[int, bytes]]:
    for cmd, offset, _size in load_commands(slice_data):
        if cmd == LC_CODE_SIGNATURE:
            dataoff, datasize = struct.unpack_from("<II", slice_data, offset + 8)
            if dataoff + datasize > len(slice_data) or datasize < 12:
                fail("Mach-O code signature is outside the image")
            blob = slice_data[dataoff:dataoff + datasize]
            magic, length, count = struct.unpack_from(">III", blob, 0)
            if magic != CSMAGIC_EMBEDDED_SIGNATURE or length > datasize or count > 64:
                fail("Mach-O code signature is not an embedded signature SuperBlob")
            entries = {}
            for index in range(count):
                slot, blob_offset = struct.unpack_from(">II", blob, 12 + index * 8)
                if blob_offset + 8 > length:
                    fail("code signature blob index is outside the SuperBlob")
                _blob_magic, blob_length = struct.unpack_from(">II", blob, blob_offset)
                if blob_offset + blob_length > length or blob_length < 8:
                    fail("code signature blob is outside the SuperBlob")
                if slot in entries:
                    fail("code signature SuperBlob repeats a slot")
                entries[slot] = blob[blob_offset:blob_offset + blob_length]
            return dataoff, entries
    fail("Mach-O image is not code signed")
    return 0, {}


def code_directories(entries: dict[int, bytes]) -> list[bytes]:
    directories = []
    for slot in [CSSLOT_CODEDIRECTORY] + [CSSLOT_ALTERNATE_CODEDIRECTORIES + n for n in range(5)]:
        if slot in entries:
            if struct.unpack_from(">I", entries[slot], 0)[0] != CSMAGIC_CODEDIRECTORY:
                fail("code signature slot does not hold a CodeDirectory")
            directories.append(entries[slot])
    if not directories:
        fail("code signature has no CodeDirectory")
    return directories


def cdhash(directory: bytes) -> bytes:
    hash_type = directory[37]
    name, _size = HASH_TYPES.get(hash_type, (None, 0))
    if name is None:
        fail("CodeDirectory uses an unsupported hash type")
    return hashlib.new(name, directory).digest()[:20]


def verify_code_directory(slice_data: bytes, signature_offset: int, directory: bytes,
                          special: dict[int, bytes | None], *, allow_adhoc: bool = False) -> str:
    (_magic, length, version, flags, hash_offset, ident_offset, n_special, n_code, code_limit, hash_size,
     hash_type, _platform, page_size_log2) = struct.unpack_from(">IIIIIIIIIBBBB", directory, 0)
    if length != len(directory):
        fail("CodeDirectory length is inconsistent")
    if flags & 0x2 and not allow_adhoc:
        fail("signed code carries an ad-hoc CodeDirectory")
    name, expected_size = HASH_TYPES.get(hash_type, (None, 0))
    if name is None or hash_size != expected_size:
        fail("CodeDirectory hash parameters are not reviewed")
    if version >= 0x20300:
        code_limit_64 = struct.unpack_from(">Q", directory, 56)[0]
        if code_limit_64:
            fail("64-bit code limits are outside the reviewed iOS signature contract")
    if code_limit != signature_offset:
        fail("CodeDirectory does not cover the image up to its signature")
    page_size = 1 << page_size_log2 if page_size_log2 else code_limit
    if hash_offset + n_code * hash_size > len(directory) or hash_offset < n_special * hash_size:
        fail("CodeDirectory hash table is outside the blob")
    expected_pages = (code_limit + page_size - 1) // page_size if code_limit else 0
    if n_code != expected_pages:
        fail("CodeDirectory page count does not match the signed image")
    for page in range(n_code):
        start = page * page_size
        actual = hashlib.new(name, slice_data[start:min(start + page_size, code_limit)]).digest()[:hash_size]
        if actual != directory[hash_offset + page * hash_size:hash_offset + (page + 1) * hash_size]:
            fail("signed code page hash mismatch")
    zero = bytes(hash_size)
    for slot in range(1, n_special + 1):
        recorded = directory[hash_offset - slot * hash_size:hash_offset - (slot - 1) * hash_size]
        value = special.get(slot)
        if value is None:
            if slot in (1, 2, 3, 5, 7) and recorded != zero:
                fail(f"CodeDirectory seals special slot -{slot} whose content is absent")
            continue
        if hashlib.new(name, value).digest()[:hash_size] != recorded:
            fail(f"CodeDirectory special slot -{slot} hash mismatch")
    for slot in (1, 3, 5):
        if special.get(slot) is not None and n_special < slot:
            fail(f"CodeDirectory does not seal special slot -{slot}")
    identifier_end = directory.index(b"\0", ident_offset)
    return directory[ident_offset:identifier_end].decode("utf-8")


def cms_signer_certificate(cms_blob: bytes, signed_content: bytes, work: Path) -> bytes:
    magic, length = struct.unpack_from(">II", cms_blob, 0)
    if magic != CSMAGIC_BLOBWRAPPER or length <= 8:
        fail("code signature has no CMS signature")
    cms = work / f"cms-{secrets.token_hex(6)}.der"
    content = work / f"cd-{secrets.token_hex(6)}.bin"
    signer = work / f"signer-{secrets.token_hex(6)}.pem"
    cms.write_bytes(cms_blob[8:length])
    content.write_bytes(signed_content)
    try:
        # -noverify skips chain building only; the CMS signature, its signed attributes and the
        # messageDigest over the primary CodeDirectory are still verified by OpenSSL.
        run(["openssl", "cms", "-verify", "-binary", "-inform", "DER", "-in", str(cms), "-content", str(content),
             "-noverify", "-signer", str(signer), "-out", os.devnull])
        pem = signer.read_bytes()
    finally:
        for path in (cms, content, signer):
            path.unlink(missing_ok=True)
    certificates = re.findall(rb"-----BEGIN CERTIFICATE-----.+?-----END CERTIFICATE-----\n?", pem, re.S)
    if len(certificates) != 1:
        fail("CMS signature must have exactly one signer certificate")
    return pem_to_der(certificates[0])


class SignedCode:
    def __init__(self, path: Path, architectures: list[str], platforms: list[tuple[str, str]],
                 cdhashes: set[bytes], entitlements: dict[str, Any] | None, signer_sha256: str,
                 signer_der: bytes, identifier: str) -> None:
        self.path = path
        self.architectures = architectures
        self.platforms = platforms
        self.cdhashes = cdhashes
        self.entitlements = entitlements
        self.signer_sha256 = signer_sha256
        self.signer_der = signer_der
        self.identifier = identifier


def verify_macho(path: Path, work: Path, *, info_plist: Path | None, resources: Path | None) -> SignedCode:
    if path.stat().st_size > MAX_MACHO_BYTES:
        fail("Mach-O image exceeds the reviewed inspection bound")
    data = path.read_bytes()
    architectures, platforms, hashes = [], [], set()
    entitlements = None
    signer_sha = ""
    signer_der = b""
    identifier = ""
    for cputype, slice_data in macho_slices(data):
        architectures.append(CPU_NAMES.get(cputype, hex(cputype)))
        platforms.extend(build_platforms(slice_data))
        offset, entries = superblob(slice_data)
        special: dict[int, bytes | None] = {
            1: info_plist.read_bytes() if info_plist else None,
            2: entries.get(CSSLOT_REQUIREMENTS),
            3: resources.read_bytes() if resources else None,
            5: entries.get(CSSLOT_ENTITLEMENTS),
            7: entries.get(CSSLOT_DER_ENTITLEMENTS),
        }
        directories = code_directories(entries)
        for directory in directories:
            identifier = verify_code_directory(slice_data, offset, directory, special)
            hashes.add(cdhash(directory))
        if CSSLOT_SIGNATURESLOT not in entries:
            fail("signed code has no CMS signature slot")
        der = cms_signer_certificate(entries[CSSLOT_SIGNATURESLOT], directories[0], work)
        fingerprint = certificate_sha256_der(der)
        if signer_sha and fingerprint != signer_sha:
            fail("universal Mach-O slices use different signing certificates")
        signer_sha, signer_der = fingerprint, der
        blob = entries.get(CSSLOT_ENTITLEMENTS)
        if blob is not None:
            if struct.unpack_from(">I", blob, 0)[0] != CSMAGIC_EMBEDDED_ENTITLEMENTS:
                fail("entitlements slot has an unexpected magic")
            try:
                entitlements = plistlib.loads(blob[8:])
            except (plistlib.InvalidFileException, ValueError):
                fail("embedded entitlements are not a property list")
    return SignedCode(path, architectures, platforms, hashes, entitlements, signer_sha, signer_der, identifier)


def is_macho(path: Path) -> bool:
    with path.open("rb") as stream:
        return stream.read(4) in MACHO_MAGICS


def nested_code_roots(bundle: Path) -> list[Path]:
    roots = []
    for directory in ("Frameworks", "PlugIns", "Extensions"):
        base = bundle / directory
        if not base.is_dir():
            continue
        for child in sorted(base.iterdir()):
            if child.is_symlink():
                fail("nested code must not be a symbolic link")
            if child.suffix in {".framework", ".appex", ".app"} and child.is_dir():
                roots.append(child)
            elif child.is_file() and child.suffix == ".dylib":
                roots.append(child)
    return roots


def verify_bundle(bundle: Path, work: Path, expected_signer: str, report: dict[str, Any]) -> SignedCode:
    info_path = bundle / "Info.plist"
    info = read_plist(info_path)
    executable = info.get("CFBundleExecutable") if isinstance(info, dict) else None
    if not isinstance(executable, str) or "/" in executable or not executable:
        fail(f"{bundle.name} has no reviewed CFBundleExecutable")
    main = bundle / executable
    resources = bundle / "_CodeSignature" / "CodeResources"
    if not main.is_file() or not os.access(main, os.X_OK):
        fail(f"{bundle.name} main executable is missing or not executable")
    if not resources.is_file():
        fail(f"{bundle.name} has no sealed resources")
    nested_results: dict[str, SignedCode] = {}
    for nested in nested_code_roots(bundle):
        relative = nested.relative_to(bundle).as_posix()
        if nested.is_dir():
            nested_results[relative] = verify_bundle(nested, work, expected_signer, report)
        else:
            nested_results[relative] = verify_macho(nested, work, info_plist=None, resources=None)
            record_code(report, nested, nested_results[relative], expected_signer)
    code = verify_macho(main, work, info_plist=info_path, resources=resources)
    record_code(report, main, code, expected_signer)
    seal = read_plist(resources)
    files2 = seal.get("files2") if isinstance(seal, dict) else None
    if not isinstance(files2, dict):
        fail(f"{bundle.name} resource seal has no files2 dictionary")
    # rcodesign records nested code either Apple-style (a cdhash keyed by the nested bundle, or by its
    # main executable) or flat: SHA-256 seals of the nested executable and its CodeResources envelope,
    # which bind the same final CodeDirectory. ios-linux-qualification's verify-xtool-ipa.py accepts both.
    code_keys = {name: name for name in nested_results}
    code_keys.update({name + "/" + nested_results[name].path.name: name for name in nested_results
                      if (bundle / name).is_dir()})
    sealed_nested, file_sealed = set(), set()
    for relative, entry in files2.items():
        if not isinstance(entry, dict):
            fail(f"{bundle.name} resource seal uses a legacy SHA-1-only entry")
        if "cdhash" in entry:
            owner = code_keys.get(relative)
            nested = nested_results.get(owner) if owner is not None else None
            if nested is None or entry["cdhash"] not in nested.cdhashes:
                fail(f"{bundle.name} resource seal does not match nested code {relative}")
            sealed_nested.add(owner)
            continue
        if "symlink" in entry:
            fail(f"{bundle.name} resource seal contains a symbolic link")
        target = bundle / relative
        if target.is_symlink() or not target.is_file():
            if entry.get("optional") is True and not target.exists():
                continue
            fail(f"{bundle.name} sealed resource is missing: {relative}")
        hash2 = entry.get("hash2")
        if not isinstance(hash2, bytes) or hashlib.sha256(target.read_bytes()).digest() != hash2:
            fail(f"{bundle.name} sealed resource hash mismatch: {relative}")
        file_sealed.add(relative)
    for name in set(nested_results) - sealed_nested:
        executable_key = name + "/" + nested_results[name].path.name
        flat = {executable_key, name + "/_CodeSignature/CodeResources"} if (bundle / name).is_dir() else {name}
        if flat <= file_sealed:
            sealed_nested.add(name)
    if sealed_nested != set(nested_results):
        missing = sorted(set(nested_results) - sealed_nested)
        under = sorted(key for key in files2 if any(key == name or key.startswith(name + "/") for name in missing))
        fail(f"{bundle.name} nested code is not sealed by its parent: missing={','.join(missing)[:200]} "
             f"entries={','.join(under[:6])[:300]} ({len(under)} total)")
    nested_prefixes = tuple(name + "/" for name in nested_results)
    for candidate in sorted(bundle.rglob("*")):
        relative = candidate.relative_to(bundle).as_posix()
        if candidate.is_symlink():
            fail(f"{bundle.name} contains a symbolic link: {relative}")
        if candidate.is_dir() or relative.startswith(nested_prefixes) or relative in nested_results:
            continue
        if relative.startswith("_CodeSignature/") or relative in {executable, "Info.plist", "PkgInfo"}:
            continue
        if relative not in files2:
            fail(f"{bundle.name} contains an unsealed file: {relative}")
    return code


def record_code(report: dict[str, Any], path: Path, code: SignedCode, expected_signer: str) -> None:
    if code.signer_sha256 != expected_signer:
        fail("signed code uses an unexpected signing certificate")
    architectures = sorted(code.architectures)
    if architectures != ["arm64"]:
        fail("signed code contains a non-device architecture")
    if not code.platforms or any(platform != "IOS" for platform, _minos in code.platforms):
        fail("signed code targets a non-device platform")
    root = report["root"]
    relative = path.relative_to(root).as_posix()
    report["macho_architectures"][relative] = architectures
    report["macho_minimum_os_versions"][relative] = sorted({minos for _platform, minos in code.platforms})


# ----------------------------------------------------------------------------------------
# Provisioning profiles, identities and entitlements


def decode_profile(profile: Path, work: Path) -> dict[str, Any]:
    if profile.is_symlink() or not profile.is_file() or profile.stat().st_size > 1024 * 1024:
        fail("provisioning profile is not a bounded regular file")
    output = work / f"profile-{secrets.token_hex(6)}.plist"
    try:
        run(["openssl", "cms", "-verify", "-inform", "DER", "-in", str(profile), "-noverify", "-out", str(output)])
        values = read_plist(output)
    finally:
        output.unlink(missing_ok=True)
    if not isinstance(values, dict):
        fail("provisioning profile payload is not a dictionary")
    return values


def validate_profile(values: dict[str, Any], team_id: str, bundle_id: str, certificate_sha256: str) -> None:
    entitlements = values.get("Entitlements")
    if not isinstance(entitlements, dict):
        fail("provisioning profile has no entitlements")
    teams = values.get("TeamIdentifier")
    if not isinstance(teams, list) or not teams or teams[0] != team_id:
        fail("provisioning profile Team ID mismatch")
    if entitlements.get("application-identifier") != f"{team_id}.{bundle_id}":
        fail("provisioning profile application identifier mismatch")
    if entitlements.get("get-task-allow", False) is not False:
        fail("development provisioning profile rejected")
    if "ProvisionedDevices" in values:
        fail("device provisioning profile rejected for App Store export")
    if "ProvisionsAllDevices" in values:
        fail("enterprise provisioning profile rejected for App Store export")
    if not re.fullmatch(r"[0-9A-Fa-f-]{36}", str(values.get("UUID", ""))):
        fail("provisioning profile UUID is invalid")
    if not isinstance(values.get("Name"), str) or not values["Name"]:
        fail("provisioning profile has no name")
    expiration = values.get("ExpirationDate")
    if not isinstance(expiration, dt.datetime):
        fail("provisioning profile has no expiration date")
    if expiration.replace(tzinfo=dt.timezone.utc) <= dt.datetime.now(dt.timezone.utc):
        fail("provisioning profile is expired")
    platforms = values.get("Platform", [])
    if not isinstance(platforms, list) or "iOS" not in platforms:
        fail("provisioning profile is not valid for iOS")
    digests = {hashlib.sha256(value).hexdigest() for value in values.get("DeveloperCertificates", [])
               if isinstance(value, bytes)}
    if certificate_sha256 not in digests:
        fail("provisioning profile does not contain the signing certificate")


def signing_entitlements(profile: dict[str, Any], team_id: str, bundle_id: str) -> dict[str, Any]:
    application = f"{team_id}.{bundle_id}"
    source = profile["Entitlements"]
    result: dict[str, Any] = {
        "application-identifier": application,
        "com.apple.developer.team-identifier": team_id,
        "get-task-allow": False,
        "keychain-access-groups": [application],
    }
    groups = source.get("keychain-access-groups", [])
    if not isinstance(groups, list) or not any(group in (application, f"{team_id}.*") for group in groups):
        fail("provisioning profile does not grant the app's Keychain access group")
    if source.get("beta-reports-active") is True:
        result["beta-reports-active"] = True
    if source.get("com.apple.developer.team-identifier", team_id) != team_id:
        fail("provisioning profile team-identifier entitlement mismatch")
    return result


def validate_entitlements(values: Any, team_id: str, bundle_id: str, label: str) -> dict[str, Any]:
    if not isinstance(values, dict):
        fail(f"{label} has no embedded entitlements")
    unexpected = set(values) - ALLOWED_ENTITLEMENTS
    if unexpected:
        fail(f"{label} has unreviewed entitlements: {sorted(unexpected)}")
    if values.get("get-task-allow", False) is not False:
        fail(f"{label} permits debugging")
    if values.get("com.apple.developer.team-identifier") != team_id:
        fail(f"{label} Team ID mismatch")
    application = f"{team_id}.{bundle_id}"
    if values.get("application-identifier") != application:
        fail(f"{label} application identifier mismatch")
    groups = values.get("keychain-access-groups", [])
    if groups not in ([], [application]):
        fail(f"{label} has an unreviewed Keychain access group")
    return values


def certificate_subject(der: bytes) -> str:
    return run(["openssl", "x509", "-inform", "DER", "-noout", "-subject", "-nameopt", "RFC2253"],
               capture=True, input_bytes=der).decode("utf-8", "replace").strip()


def validate_certificate(der: bytes, team_id: str) -> None:
    run(["openssl", "x509", "-inform", "DER", "-checkend", "0", "-noout"], input_bytes=der)
    subject = certificate_subject(der)
    if f"OU={team_id}" not in subject:
        fail("distribution certificate Team ID mismatch")
    if not re.search(r"CN=Apple Distribution(?:[,:]|$)", subject):
        fail("non-distribution Apple certificate rejected")


# ----------------------------------------------------------------------------------------
# Info.plist SDK identity


# DTPlatformName -> the CFBundleSupportedPlatforms value xtool writes for that SDK.
SDK_PLATFORMS = {"iphoneos": "iPhoneOS", "iphonesimulator": "iPhoneSimulator"}


def sdk_identity(sdk: Path, xcode: Path, manifest: Path, platform: str = "iphoneos") -> dict[str, str]:
    if platform not in SDK_PLATFORMS:
        fail("unreviewed SDK platform")
    settings_path = sdk / "SDKSettings.json"
    if not settings_path.is_file():
        fail(f"{SDK_PLATFORMS[platform]} SDK has no SDKSettings.json")
    settings = json.loads(settings_path.read_text(encoding="utf-8"))
    canonical = str(settings.get("CanonicalName", ""))
    version = str(settings.get("Version", ""))
    if not re.fullmatch(platform + r"[0-9]+(?:\.[0-9]+)*", canonical) or canonical != f"{platform}{version}":
        fail("SDK is not a physical iPhoneOS SDK" if platform == "iphoneos" else
             f"SDK is not the {SDK_PLATFORMS[platform]} SDK")
    system_version = read_plist(sdk / "System/Library/CoreServices/SystemVersion.plist")
    sdk_build = str(system_version.get("ProductBuildVersion", ""))
    if not re.fullmatch(r"[0-9]+[A-Z][0-9]+[a-z]?", sdk_build):
        fail("SDK build version is missing")
    xcode_version_plist = read_plist(xcode / "Contents/version.plist")
    xcode_version = str(xcode_version_plist.get("CFBundleShortVersionString", ""))
    xcode_build = str(xcode_version_plist.get("ProductBuildVersion", ""))
    inputs = json.loads(manifest.read_text(encoding="utf-8"))
    expected = apple_policy()
    if (xcode_version, xcode_build) != (inputs.get("xcode_version"), inputs.get("xcode_build")):
        fail("Xcode inputs differ from their manifest")
    if (xcode_version, xcode_build) != (expected["xcode_version"], expected["xcode_build"]):
        fail("Xcode inputs differ from the release-policy Apple toolchain")
    parts = [int(part) for part in xcode_version.split(".")] + [0, 0]
    return {
        "DTCompiler": DT_COMPILER,
        "DTPlatformBuild": sdk_build,
        "DTPlatformName": platform,
        "DTPlatformVersion": version,
        "DTSDKBuild": sdk_build,
        "DTSDKName": canonical,
        "DTXcode": f"{parts[0]:02d}{parts[1]}{parts[2]}",
        "DTXcodeBuild": xcode_build,
    }


def stamp_sdk_metadata(args: argparse.Namespace) -> None:
    app = Path(args.app)
    info_path = app / "Info.plist"
    info = read_plist(info_path)
    before = {key: info.get(key) for key in sorted(info) if key.startswith("DT")}
    platform = getattr(args, "platform", "iphoneos")
    identity = sdk_identity(Path(args.sdk), Path(args.xcode), Path(args.inputs_manifest), platform)
    if info.get("CFBundleSupportedPlatforms") != [SDK_PLATFORMS[platform]]:
        fail("app was not built for the physical iOS platform" if platform == "iphoneos" else
             f"app was not built for the {SDK_PLATFORMS[platform]} platform")
    for key, value in before.items():
        if key in identity and value != identity[key]:
            fail(f"app already records a different {key}")
    info.update(identity)
    info_path.write_bytes(plistlib.dumps(info, fmt=plistlib.FMT_BINARY))
    Path(args.evidence).write_text(json.dumps({"schema_version": 1, "xtool_dt_keys": before,
                                               "stamped_dt_keys": identity}, indent=2, sort_keys=True) + "\n")


# ----------------------------------------------------------------------------------------
# Signing and packaging


def fresh_output(path: Path) -> None:
    if not str(path) or path == Path("/") or path == Path.home():
        fail("unsafe iOS build output path")
    if path.exists() or path.is_symlink():
        fail("iOS build output already exists; use a fresh candidate workspace")


def write_ipa(app: Path, ipa: Path) -> int:
    entries = 0
    fixed = (1980, 1, 1, 0, 0, 0)
    with zipfile.ZipFile(ipa, "x", compression=zipfile.ZIP_DEFLATED, compresslevel=9) as archive:
        for path in [app] + sorted(app.rglob("*")):
            relative = PurePosixPath("Payload") / app.name / path.relative_to(app).as_posix()
            if path.is_symlink():
                fail("signed app contains a symbolic link")
            if path.is_dir():
                info = zipfile.ZipInfo(str(relative).rstrip("/") + "/", fixed)
                info.external_attr = (stat.S_IFDIR | 0o755) << 16 | 0x10
                archive.writestr(info, b"")
            else:
                info = zipfile.ZipInfo(str(relative), fixed)
                mode = 0o755 if os.access(path, os.X_OK) else 0o644
                info.external_attr = (stat.S_IFREG | mode) << 16
                info.compress_type = zipfile.ZIP_DEFLATED
                with path.open("rb") as source, archive.open(info, "w") as target:
                    shutil.copyfileobj(source, target, 1024 * 1024)
            entries += 1
            if entries > MAX_ENTRIES:
                fail("IPA entry count is outside the reviewed bound")
    if ipa.stat().st_size > MAX_IPA_BYTES:
        fail("IPA exceeds the reviewed 2 GiB bound")
    return entries


def sign_candidate(app: Path, dsym: Path | None, archive: Path, export: Path, evidence: Path, *,
                   p12: Path, password: str, profile: Path, team_id: str, bundle_id: str,
                   certificate_sha256: str, rehearsal: bool) -> Path:
    if not rehearsal:
        run([sys.executable, str(ROOT / "scripts/release/release_tool.py"), "assert-store-identity-approved",
             "--platform", "ios"])
    if bundle_id != STORE_BUNDLE_ID:
        fail("non-Store iOS Bundle ID rejected")
    if not re.fullmatch(r"[A-Z0-9]{10}", team_id):
        fail("invalid Apple Team ID")
    if rehearsal != (team_id == REHEARSAL_TEAM_ID):
        fail("the rehearsal Team ID is reserved for throwaway rehearsal identities")
    expected = normalize_fingerprint(certificate_sha256)
    if not re.fullmatch(r"[0-9a-f]{64}", expected):
        fail("invalid certificate fingerprint")
    for path in (p12, profile):
        if path.is_symlink() or not path.is_file():
            fail("signing input is not a regular file")
    if app.is_symlink() or not (app / "Info.plist").is_file():
        fail("unsigned app is missing")
    for output in (archive, export):
        fresh_output(output)
    evidence.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="parlor-ios-signing.", dir=os.environ.get("RUNNER_TEMP")) as raw:
        work = Path(raw)
        os.chmod(work, 0o700)
        password_file = work / "p12-password"
        password_file.write_text(password, encoding="utf-8")
        os.chmod(password_file, 0o600)
        certificate_pem = run(["openssl", "pkcs12", "-in", str(p12), "-clcerts", "-nokeys",
                               "-passin", f"file:{password_file}"], capture=True)
        certificate_der = pem_to_der(certificate_pem)
        actual = certificate_sha256_der(certificate_der)
        if actual != expected:
            fail("distribution certificate fingerprint mismatch")
        validate_certificate(certificate_der, team_id)
        key_path = work / "signing-key.pem"
        key_fd = os.open(key_path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
        with os.fdopen(key_fd, "wb") as stream:
            stream.write(run(["openssl", "pkcs12", "-in", str(p12), "-nocerts", "-nodes",
                              "-passin", f"file:{password_file}"], capture=True))
        password_file.unlink()
        certificate_path = work / "signing-certificate.der"
        certificate_path.write_bytes(certificate_der)
        profile_values = decode_profile(profile, work)
        validate_profile(profile_values, team_id, bundle_id, actual)
        entitlements = signing_entitlements(profile_values, team_id, bundle_id)
        entitlements_path = work / "entitlements.plist"
        entitlements_path.write_bytes(plistlib.dumps(entitlements, fmt=plistlib.FMT_XML, sort_keys=True))

        products = archive / "Products" / "Applications"
        products.mkdir(parents=True)
        signed_app = products / app.name
        shutil.copytree(app, signed_app, symlinks=True)
        stale = signed_app / "_CodeSignature"
        if stale.exists():
            shutil.rmtree(stale)
        # Only the throwaway signing files are passed to xtool; no Store credential, PKCS#12
        # password or provisioning source path is exported to its environment.
        environment = {key: value for key, value in os.environ.items()
                       if not key.startswith(("PARLOR_APPLE_", "APP_STORE_CONNECT_", "API_KEY"))}
        run(["xtool", "sign", str(signed_app), "--signing-cert", str(certificate_path),
             "--signing-key", str(key_path), "--provisioning-profile", str(profile),
             "--entitlements", str(entitlements_path)], env=environment)
        key_path.unlink()
        if dsym is not None:
            (archive / "dSYMs").mkdir()
            shutil.copytree(dsym, archive / "dSYMs" / dsym.name, symlinks=True)
        info = read_plist(signed_app / "Info.plist")
        archive_info = {
            "ArchiveVersion": 2,
            "CreationDate": dt.datetime.now(dt.timezone.utc).replace(tzinfo=None, microsecond=0),
            "Name": "Parlor",
            "SchemeName": "iosApp",
            "ApplicationProperties": {
                "ApplicationPath": f"Applications/{app.name}",
                "Architectures": ["arm64"],
                "CFBundleIdentifier": info["CFBundleIdentifier"],
                "CFBundleShortVersionString": info["CFBundleShortVersionString"],
                "CFBundleVersion": str(info["CFBundleVersion"]),
                "SigningIdentity": "Apple Distribution",
                "Team": team_id,
            },
        }
        (archive / "Info.plist").write_bytes(plistlib.dumps(archive_info, fmt=plistlib.FMT_XML, sort_keys=True))
        export.mkdir(parents=True)
        ipa = export / "Parlor.ipa"
        write_ipa(signed_app, ipa)
        (evidence / "ipa-path.txt").write_text(f"{ipa}\n", encoding="utf-8")
        (evidence / "provisioning-profile-uuid.txt").write_text(f"{profile_values['UUID']}\n", encoding="utf-8")
        (evidence / "distribution-certificate.sha256").write_text(f"{actual}\n", encoding="utf-8")
        (evidence / "signing-entitlements.json").write_text(
            json.dumps(entitlements, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    return ipa


def sign_command(args: argparse.Namespace) -> None:
    required = ("PARLOR_APPLE_CERTIFICATE_P12_PATH", "PARLOR_APPLE_CERTIFICATE_PASSWORD", "PARLOR_APPLE_PROFILE_PATH",
                "PARLOR_APPLE_TEAM_ID", "PARLOR_APPLE_BUNDLE_ID", "PARLOR_APPLE_DISTRIBUTION_CERT_SHA256")
    missing = [name for name in required if not os.environ.get(name)]
    if missing:
        fail(f"missing signing inputs: {', '.join(missing)}")
    password = os.environ.pop("PARLOR_APPLE_CERTIFICATE_PASSWORD")
    p12 = Path(os.environ.pop("PARLOR_APPLE_CERTIFICATE_P12_PATH"))
    profile = Path(os.environ.pop("PARLOR_APPLE_PROFILE_PATH"))
    sign_candidate(Path(args.app), Path(args.dsym) if args.dsym else None, Path(args.archive), Path(args.export),
                   Path(args.evidence), p12=p12, password=password, profile=profile,
                   team_id=os.environ["PARLOR_APPLE_TEAM_ID"], bundle_id=os.environ["PARLOR_APPLE_BUNDLE_ID"],
                   certificate_sha256=os.environ["PARLOR_APPLE_DISTRIBUTION_CERT_SHA256"], rehearsal=False)


# ----------------------------------------------------------------------------------------
# Validation


def check_ipa_archive(ipa: Path) -> int:
    if ipa.is_symlink() or not ipa.is_file():
        fail("IPA is not a regular file")
    if ipa.stat().st_size > MAX_IPA_BYTES:
        fail("IPA exceeds the reviewed 2 GiB bound")
    with zipfile.ZipFile(ipa) as archive:
        infos = archive.infolist()
        if not infos or len(infos) > MAX_ENTRIES:
            fail("IPA entry count is outside the reviewed bound")
        if len({info.filename for info in infos}) != len(infos):
            fail("IPA contains duplicate archive paths")
        total = 0
        for info in infos:
            path = PurePosixPath(info.filename)
            if path.is_absolute() or ".." in path.parts or stat.S_ISLNK(info.external_attr >> 16):
                fail("IPA contains an unsafe archive entry")
            if info.flag_bits & 1:
                fail("IPA contains an encrypted archive entry")
            if not path.parts or path.parts[0] != "Payload":
                fail("IPA contains an entry outside Payload/")
            total += info.file_size
            if total > MAX_IPA_BYTES:
                fail("IPA expands beyond the reviewed 2 GiB bound")
        if archive.testzip() is not None:
            fail("IPA contains a corrupt entry")
    return len(infos)


def extract_ipa(ipa: Path, destination: Path) -> Path:
    with zipfile.ZipFile(ipa) as archive:
        for info in archive.infolist():
            target = destination / info.filename
            if info.is_dir():
                target.mkdir(parents=True, exist_ok=True)
                continue
            target.parent.mkdir(parents=True, exist_ok=True)
            with archive.open(info) as source, target.open("xb") as output:
                shutil.copyfileobj(source, output, 1024 * 1024)
            mode = (info.external_attr >> 16) & 0o777
            os.chmod(target, 0o755 if mode & 0o111 else 0o644)
    apps = [path for path in (destination / "Payload").iterdir() if path.suffix == ".app" and path.is_dir()]
    if len(apps) != 1:
        fail("IPA must contain exactly one application")
    return apps[0]


def validate_app(app: Path, work: Path, *, label: str, bundle_id: str, marketing_version: str, build_number: str,
                 team_id: str, certificate: str) -> dict[str, Any]:
    expected = apple_policy()
    info = read_plist(app / "Info.plist")
    checks = {
        "CFBundleIdentifier": bundle_id,
        "CFBundleShortVersionString": marketing_version,
        "CFBundleVersion": build_number,
        "DTXcodeBuild": expected["xcode_build"],
        "MinimumOSVersion": expected["deployment_target"],
        "CFBundleSupportedPlatforms": ["iPhoneOS"],
        "DTPlatformName": "iphoneos",
    }
    for key, value in checks.items():
        if info.get(key) != value:
            fail(f"{label} {key} differs from the release contract")
    sdk = re.fullmatch(r"iphoneos([0-9]+)(?:\..*)?", str(info.get("DTSDKName", "")))
    if sdk is None or int(sdk.group(1)) < int(expected["minimum_ios_sdk_major"]):
        fail(f"{label} was built with an iOS SDK below the release-policy floor")
    if list(app.rglob("*.appex")):
        fail(f"{label} contains an app extension outside the reviewed signing/entitlement contract")
    for required in ("PrivacyInfo.xcprivacy", "embedded.mobileprovision"):
        if not (app / required).is_file():
            fail(f"{label} lacks {required}")
    read_plist(app / "PrivacyInfo.xcprivacy")
    report: dict[str, Any] = {"root": app, "macho_architectures": {}, "macho_minimum_os_versions": {}}
    main = verify_bundle(app, work, certificate, report)
    entitlements = validate_entitlements(main.entitlements, team_id, bundle_id, label)
    validate_certificate(main.signer_der, team_id)
    for candidate in sorted(path for path in app.rglob("*") if path.is_file() and is_macho(path)):
        relative = candidate.relative_to(app).as_posix()
        if relative not in report["macho_architectures"]:
            fail(f"{label} contains Mach-O code outside the sealed code tree: {relative}")
    for versions in report["macho_minimum_os_versions"].values():
        if any(version_tuple(version) > version_tuple(expected["deployment_target"]) for version in versions):
            fail(f"{label} contains Mach-O code requiring a newer OS than the app deployment target")
    profile = decode_profile(app / "embedded.mobileprovision", work)
    validate_profile(profile, team_id, bundle_id, certificate)
    return {"info": info, "entitlements": entitlements, "profile": profile, "report": report}


def validate_candidate(archive: Path, ipa: Path, bundle_id: str, marketing_version: str, build_number: str,
                       team_id: str, certificate_sha256: str, output: Path) -> dict[str, Any]:
    certificate = normalize_fingerprint(certificate_sha256)
    if bundle_id != STORE_BUNDLE_ID:
        fail("non-Store iOS identity rejected")
    if not re.fullmatch(r"[1-9][0-9]*", build_number):
        fail("invalid iOS build number")
    if not re.fullmatch(r"[A-Z0-9]{10}", team_id):
        fail("invalid Apple Team ID")
    if not re.fullmatch(r"[0-9a-f]{64}", certificate):
        fail("invalid certificate fingerprint")
    if archive.is_symlink() or not archive.is_dir():
        fail("xcarchive is not a directory")
    entry_count = check_ipa_archive(ipa)
    archive_apps = [path for path in (archive / "Products/Applications").iterdir() if path.suffix == ".app"]
    if len(archive_apps) != 1:
        fail("xcarchive must contain exactly one application")
    with tempfile.TemporaryDirectory(prefix="parlor-ipa-validation.") as raw:
        work = Path(raw)
        archived = validate_app(archive_apps[0], work, label="xcarchive", bundle_id=bundle_id,
                                marketing_version=marketing_version, build_number=build_number,
                                team_id=team_id, certificate=certificate)
        app = extract_ipa(ipa, work / "ipa")
        exported = validate_app(app, work, label="IPA", bundle_id=bundle_id, marketing_version=marketing_version,
                                build_number=build_number, team_id=team_id, certificate=certificate)
        archived_files = {path.relative_to(archive_apps[0]).as_posix(): sha256_file(path)
                          for path in archive_apps[0].rglob("*") if path.is_file()}
        exported_files = {path.relative_to(app).as_posix(): sha256_file(path) for path in app.rglob("*")
                          if path.is_file()}
        if archived_files != exported_files:
            fail("IPA contents differ from the signed xcarchive application")
        info, entitlements, profile, report = (exported[key] for key in ("info", "entitlements", "profile", "report"))
        result = {
            "schema_version": 1,
            "artifact_type": "ios-ipa",
            "bundle_id": info["CFBundleIdentifier"],
            "marketing_version": info["CFBundleShortVersionString"],
            "build_number": str(info["CFBundleVersion"]),
            "minimum_os_version": info["MinimumOSVersion"],
            "xcode_build": info["DTXcodeBuild"],
            "sdk_name": info["DTSDKName"],
            "team_id": entitlements["com.apple.developer.team-identifier"],
            "application_identifier": entitlements["application-identifier"],
            "get_task_allow": bool(entitlements.get("get-task-allow", False)),
            "entitlement_keys": sorted(entitlements),
            "archive_entitlement_keys": sorted(archived["entitlements"]),
            "architectures": report["macho_architectures"][info["CFBundleExecutable"]],
            "macho_architectures": report["macho_architectures"],
            "macho_minimum_os_versions": report["macho_minimum_os_versions"],
            "signing_certificate_sha256": certificate,
            "provisioning_profile_uuid": profile["UUID"],
            "provisioning_profile_name": profile["Name"],
            "provisioning_profile_expiration": profile["ExpirationDate"].strftime("%Y-%m-%dT%H:%M:%SZ"),
            "provisioning_profile_sha256": sha256_file(app / "embedded.mobileprovision"),
            "privacy_manifest_sha256": sha256_file(app / "PrivacyInfo.xcprivacy"),
            "embedded_framework_count": len(list(app.rglob("*.framework"))),
            "embedded_extension_count": len(list(app.rglob("*.appex"))),
            "archive_entry_count": entry_count,
            "artifact_sha256": sha256_file(ipa),
            "size_bytes": ipa.stat().st_size,
            "signing_toolchain": "xtool-rcodesign-linux",
        }
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(json.dumps(result, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    os.chmod(output, 0o600)
    return result


def validate_command(args: argparse.Namespace) -> None:
    validate_candidate(Path(args.archive), Path(args.ipa), args.bundle_id, args.marketing_version, args.build_number,
                       args.team_id, args.certificate_sha256, Path(args.output))


# ----------------------------------------------------------------------------------------
# Throwaway rehearsal


def rehearse_command(args: argparse.Namespace) -> None:
    evidence = Path(args.evidence)
    evidence.mkdir(parents=True, exist_ok=True)
    version, build = xcconfig_versions()
    with tempfile.TemporaryDirectory(prefix="parlor-ios-rehearsal.", dir=os.environ.get("RUNNER_TEMP")) as raw:
        work = Path(raw)
        os.chmod(work, 0o700)
        key = work / "rehearsal-key.pem"
        certificate = work / "rehearsal-certificate.pem"
        subject = f"/CN=Apple Distribution: Parlor Rehearsal ({REHEARSAL_TEAM_ID})/OU={REHEARSAL_TEAM_ID}/O=Parlor Rehearsal/C=US"
        run(["openssl", "req", "-x509", "-newkey", "rsa:2048", "-nodes", "-keyout", str(key), "-out", str(certificate),
             "-days", "2", "-subj", subject, "-addext", "keyUsage=critical,digitalSignature",
             "-addext", "extendedKeyUsage=codeSigning"])
        certificate_der = pem_to_der(certificate.read_bytes())
        fingerprint = certificate_sha256_der(certificate_der)
        application = f"{REHEARSAL_TEAM_ID}.{STORE_BUNDLE_ID}"
        now = dt.datetime.now(dt.timezone.utc).replace(tzinfo=None, microsecond=0)
        profile_values = {
            "AppIDName": "Parlor Rehearsal",
            "ApplicationIdentifierPrefix": [REHEARSAL_TEAM_ID],
            "CreationDate": now,
            "DeveloperCertificates": [certificate_der],
            "Entitlements": {
                "application-identifier": application,
                "beta-reports-active": True,
                "com.apple.developer.team-identifier": REHEARSAL_TEAM_ID,
                "get-task-allow": False,
                "keychain-access-groups": [f"{REHEARSAL_TEAM_ID}.*"],
            },
            "ExpirationDate": now + dt.timedelta(days=1),
            "Name": "Parlor Rehearsal App Store",
            "Platform": ["iOS"],
            "TeamIdentifier": [REHEARSAL_TEAM_ID],
            "TeamName": "Parlor Rehearsal",
            "TimeToLive": 1,
            "UUID": str(uuid.uuid4()).upper(),
            "Version": 1,
        }
        profile_plist = work / "profile.plist"
        profile_plist.write_bytes(plistlib.dumps(profile_values, fmt=plistlib.FMT_XML, sort_keys=True))
        profile = work / "rehearsal.mobileprovision"
        run(["openssl", "cms", "-sign", "-nodetach", "-binary", "-outform", "DER", "-signer", str(certificate),
             "-inkey", str(key), "-in", str(profile_plist), "-out", str(profile)])
        password = secrets.token_hex(24)
        password_file = work / "p12-password"
        password_file.write_text(password, encoding="utf-8")
        p12 = work / "rehearsal.p12"
        run(["openssl", "pkcs12", "-export", "-inkey", str(key), "-in", str(certificate), "-out", str(p12),
             "-passout", f"file:{password_file}"])
        key.unlink()
        archive = work / "Parlor.xcarchive"
        export = work / "export"
        signing_evidence = work / "signing-evidence"
        ipa = sign_candidate(Path(args.app), Path(args.dsym) if args.dsym else None, archive, export, signing_evidence,
                             p12=p12, password=password, profile=profile, team_id=REHEARSAL_TEAM_ID,
                             bundle_id=STORE_BUNDLE_ID, certificate_sha256=fingerprint, rehearsal=True)
        result = validate_candidate(archive, ipa, STORE_BUNDLE_ID, version, build, REHEARSAL_TEAM_ID, fingerprint,
                                    work / "validation.json")
        # The rehearsal IPA, archive and identity stay inside the temporary directory and are
        # deleted with it; only non-secret evidence leaves the job.
        summary = {
            "schema_version": 1,
            "status": "PASS",
            "execution_kind": "throwaway-identity-ios-candidate-rehearsal",
            "limitation": ("Self-signed throwaway identity and locally signed profile; proves the Linux sign, "
                           "package and validation path, not Apple trust, App Store Connect acceptance or "
                           "TestFlight processing."),
            "validation": {key: value for key, value in result.items() if key not in {"provisioning_profile_uuid"}},
            "signing_entitlements": json.loads((signing_evidence / "signing-entitlements.json").read_text()),
        }
    (evidence / "ios-candidate-rehearsal.json").write_text(json.dumps(summary, indent=2, sort_keys=True) + "\n",
                                                           encoding="utf-8")


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    stamp = commands.add_parser("stamp-sdk-metadata")
    stamp.add_argument("--app", required=True)
    stamp.add_argument("--sdk", required=True)
    stamp.add_argument("--xcode", required=True)
    stamp.add_argument("--inputs-manifest", required=True)
    stamp.add_argument("--evidence", required=True)
    stamp.add_argument("--platform", choices=sorted(SDK_PLATFORMS), default="iphoneos")
    sign = commands.add_parser("sign")
    sign.add_argument("--app", required=True)
    sign.add_argument("--dsym")
    sign.add_argument("--archive", required=True)
    sign.add_argument("--export", required=True)
    sign.add_argument("--evidence", required=True)
    validate = commands.add_parser("validate")
    for name in ("archive", "ipa", "bundle-id", "marketing-version", "build-number", "team-id",
                 "certificate-sha256", "output"):
        validate.add_argument(f"--{name}", required=True)
    rehearse = commands.add_parser("rehearse")
    rehearse.add_argument("--app", required=True)
    rehearse.add_argument("--dsym")
    rehearse.add_argument("--evidence", required=True)
    args = parser.parse_args(argv)

    def terminate(signum: int, _frame: Any) -> None:
        # Unwind through the TemporaryDirectory contexts so no key, password or profile copy remains.
        raise SystemExit(128 + signum)

    signal.signal(signal.SIGTERM, terminate)
    signal.signal(signal.SIGINT, terminate)
    handlers = {"stamp-sdk-metadata": stamp_sdk_metadata, "sign": sign_command, "validate": validate_command,
                "rehearse": rehearse_command}
    try:
        handlers[args.command](args)
    except CandidateError as error:
        print(f"ios candidate: {error}", file=sys.stderr)
        return 2
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
