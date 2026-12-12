"""Exercise the Linux App Store candidate validator against synthetic, OpenSSL-signed bundles.

The fixtures build minimal arm64 Mach-O images with a real embedded signature SuperBlob
(CodeDirectory, requirements, entitlements and a detached CMS signature over the
CodeDirectory), a sealed resource directory and a CMS-signed provisioning profile. No
Apple toolchain, SDK or simulator is involved.
"""
from __future__ import annotations

import argparse
import datetime as dt
import hashlib
import json
import plistlib
import shutil
import struct
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import ios_candidate_linux as candidate  # noqa: E402

TEAM = "PRLR000000"
BUNDLE = "me.parlor.ios"
SIGNATURE_SPACE = 16384


def run(*command: str, data: bytes | None = None) -> bytes:
    return subprocess.run(command, input=data, check=True, stdout=subprocess.PIPE, stderr=subprocess.PIPE).stdout


class Identity:
    def __init__(self, directory: Path, common_name: str = f"Apple Distribution: Parlor Test ({TEAM})") -> None:
        self.key = directory / f"key-{abs(hash(common_name))}.pem"
        self.certificate = directory / f"certificate-{abs(hash(common_name))}.pem"
        run("openssl", "req", "-x509", "-newkey", "rsa:2048", "-nodes", "-keyout", str(self.key), "-out",
            str(self.certificate), "-days", "2", "-subj", f"/CN={common_name}/OU={TEAM}/O=Parlor Test/C=US")
        self.der = run("openssl", "x509", "-in", str(self.certificate), "-outform", "DER")
        self.sha256 = hashlib.sha256(self.der).hexdigest()
        self.directory = directory

    def cms(self, content: bytes, *, detached: bool) -> bytes:
        source = self.directory / "cms-input.bin"
        output = self.directory / "cms-output.der"
        source.write_bytes(content)
        command = ["openssl", "cms", "-sign", "-binary", "-md", "sha256", "-outform", "DER", "-signer",
                   str(self.certificate), "-inkey", str(self.key), "-in", str(source), "-out", str(output)]
        if not detached:
            command.append("-nodetach")
        run(*command)
        return output.read_bytes()


def blob(magic: int, payload: bytes) -> bytes:
    return struct.pack(">II", magic, 8 + len(payload)) + payload


def macho(identity: Identity, identifier: str, *, filetype: int, info: bytes | None, resources: bytes | None,
          entitlements: dict | None, cputype: int = candidate.CPU_TYPE_ARM64, platform: int = 2,
          minos: str = "16.0.0") -> bytes:
    major, minor, patch = (int(part) for part in minos.split("."))
    commands = struct.pack("<IIIIII", candidate.LC_BUILD_VERSION, 24, platform, major << 16 | minor << 8 | patch,
                           27 << 16 | 2 << 8, 0)
    header_size = 32 + len(commands) + 16
    body = bytes(range(256)) * 24
    code_limit = header_size + len(body)
    code_limit += (-code_limit) % 16
    signature_command = struct.pack("<IIII", candidate.LC_CODE_SIGNATURE, 16, code_limit, SIGNATURE_SPACE)
    header = struct.pack("<IiiIIIII", 0xFEEDFACF, cputype, 0, filetype, 2, len(commands) + 16, 0, 0)
    code = (header + commands + signature_command + body).ljust(code_limit, b"\0")

    requirements = blob(candidate.CSMAGIC_REQUIREMENTS, struct.pack(">I", 0))
    entitlement_blob = None
    if entitlements is not None:
        entitlement_blob = blob(candidate.CSMAGIC_EMBEDDED_ENTITLEMENTS, plistlib.dumps(entitlements))
    special = {1: info, 2: requirements, 3: resources, 4: None, 5: entitlement_blob}
    n_special = 5
    page = 4096
    pages = [code[offset:offset + page] for offset in range(0, len(code), page)]
    ident = identifier.encode() + b"\0"
    fixed = 88
    hash_offset = fixed + len(ident) + n_special * 32
    special_hashes = b"".join(
        hashlib.sha256(special[slot]).digest() if special[slot] is not None else bytes(32)
        for slot in range(n_special, 0, -1)
    )
    code_hashes = b"".join(hashlib.sha256(chunk).digest() for chunk in pages)
    length = hash_offset + len(code_hashes)
    directory = struct.pack(">IIIIIIIIIBBBBIIIIQQQQ", candidate.CSMAGIC_CODEDIRECTORY, length, 0x20400, 0,
                            hash_offset, fixed, n_special, len(pages), code_limit, 32, 2, 0, 12, 0, 0, 0, 0, 0,
                            0, 0, 0)
    directory += ident + special_hashes + code_hashes
    assert len(directory) == length
    signature = blob(candidate.CSMAGIC_BLOBWRAPPER, identity.cms(directory, detached=True))
    entries = [(candidate.CSSLOT_CODEDIRECTORY, directory), (candidate.CSSLOT_REQUIREMENTS, requirements)]
    if entitlement_blob is not None:
        entries.append((candidate.CSSLOT_ENTITLEMENTS, entitlement_blob))
    entries.append((candidate.CSSLOT_SIGNATURESLOT, signature))
    offset = 12 + 8 * len(entries)
    index, payload = b"", b""
    for slot, data in entries:
        index += struct.pack(">II", slot, offset + len(payload))
        payload += data
    superblob = struct.pack(">III", candidate.CSMAGIC_EMBEDDED_SIGNATURE, offset + len(payload), len(entries))
    superblob += index + payload
    assert len(superblob) <= SIGNATURE_SPACE
    return code + superblob.ljust(SIGNATURE_SPACE, b"\0")


def seal(bundle: Path, executable: str, nested: dict[str, bytes], nested_mode: str = "bundle") -> bytes:
    """nested_mode: "bundle"/"executable" record a cdhash keyed by the nested bundle or its executable;
    "flat" seals every nested file with SHA-256, as rcodesign may do; "flat-without-envelope" omits the
    nested CodeResources from that flat seal."""
    files2: dict = {}
    for path in sorted(bundle.rglob("*")):
        relative = path.relative_to(bundle).as_posix()
        if path.is_dir() or relative in {executable, "Info.plist"} or relative.startswith("_CodeSignature/"):
            continue
        if not nested_mode.startswith("flat") and any(relative == name or relative.startswith(name + "/")
                                                      for name in nested):
            continue
        if nested_mode == "flat-without-envelope" and relative.endswith("/_CodeSignature/CodeResources"):
            continue
        data = path.read_bytes()
        files2[relative] = {"hash": hashlib.sha1(data).digest(), "hash2": hashlib.sha256(data).digest()}
    for name, value in nested.items():
        if nested_mode == "bundle":
            files2[name] = {"cdhash": value, "requirement": "anchor apple generic"}
        elif nested_mode == "executable":
            files2[name + "/" + Path(name).stem] = {"cdhash": value, "requirement": "anchor apple generic"}
    resources = plistlib.dumps({"files": {}, "files2": files2, "rules": {}, "rules2": {}})
    (bundle / "_CodeSignature").mkdir()
    (bundle / "_CodeSignature/CodeResources").write_bytes(resources)
    return resources


def signed_framework(identity: Identity, app: Path, resource_text: str = "resource\n", **overrides: object) -> bytes:
    framework = app / "Frameworks/ComposeApp.framework"
    framework.mkdir(parents=True)
    info = plistlib.dumps({"CFBundleExecutable": "ComposeApp", "CFBundleIdentifier": f"{BUNDLE}.ComposeApp"})
    (framework / "Info.plist").write_bytes(info)
    (framework / "compose-resources.txt").write_text(resource_text)
    resources = seal(framework, "ComposeApp", {})
    binary = macho(identity, f"{BUNDLE}.ComposeApp", filetype=6, info=info, resources=resources, entitlements=None,
                   **overrides)
    (framework / "ComposeApp").write_bytes(binary)
    (framework / "ComposeApp").chmod(0o755)
    _offset, entries = candidate.superblob(binary)
    return candidate.cdhash(entries[candidate.CSSLOT_CODEDIRECTORY])


def profile(identity: Identity, *, devices: bool = False, get_task_allow: bool = False) -> bytes:
    now = dt.datetime.now(dt.timezone.utc).replace(tzinfo=None, microsecond=0)
    values = {
        "DeveloperCertificates": [identity.der],
        "Entitlements": {"application-identifier": f"{TEAM}.{BUNDLE}", "get-task-allow": get_task_allow,
                         "com.apple.developer.team-identifier": TEAM, "keychain-access-groups": [f"{TEAM}.*"],
                         "beta-reports-active": True},
        "ExpirationDate": now + dt.timedelta(days=1),
        "Name": "Parlor Test App Store",
        "Platform": ["iOS"],
        "TeamIdentifier": [TEAM],
        "UUID": "0E4F2A57-6B1C-4A5D-9E3F-1234567890AB",
    }
    if devices:
        values["ProvisionedDevices"] = ["00008030-000000000000002E"]
    return identity.cms(plistlib.dumps(values), detached=False)


def build_app(root: Path, identity: Identity, *, entitlements: dict | None = None, info_overrides: dict | None = None,
              framework_overrides: dict | None = None, profile_bytes: bytes | None = None,
              case_text: str = "{}\n", nested_mode: str = "bundle") -> Path:
    app = root / "Parlor.app"
    app.mkdir(parents=True)
    info_values = {
        "CFBundleExecutable": "Parlor",
        "CFBundleIdentifier": BUNDLE,
        "CFBundleShortVersionString": "1.0.0",
        "CFBundleVersion": "7",
        "CFBundleSupportedPlatforms": ["iPhoneOS"],
        "DTPlatformName": "iphoneos",
        "DTSDKName": "iphoneos27.2",
        "DTXcodeBuild": "27B52",
        "MinimumOSVersion": "16.0",
    }
    info_values.update(info_overrides or {})
    info = plistlib.dumps(info_values, fmt=plistlib.FMT_BINARY)
    (app / "Info.plist").write_bytes(info)
    (app / "PrivacyInfo.xcprivacy").write_bytes(plistlib.dumps({"NSPrivacyTracking": False}))
    (app / "embedded.mobileprovision").write_bytes(profile_bytes or profile(identity))
    (app / "compose-resources").mkdir()
    (app / "compose-resources/case.json").write_text(case_text)
    nested = {"Frameworks/ComposeApp.framework": signed_framework(identity, app, **(framework_overrides or {}))}
    resources = seal(app, "Parlor", nested, nested_mode)
    values = entitlements if entitlements is not None else {
        "application-identifier": f"{TEAM}.{BUNDLE}",
        "com.apple.developer.team-identifier": TEAM,
        "get-task-allow": False,
        "keychain-access-groups": [f"{TEAM}.{BUNDLE}"],
        "beta-reports-active": True,
    }
    (app / "Parlor").write_bytes(macho(identity, BUNDLE, filetype=2, info=info, resources=resources,
                                       entitlements=values))
    (app / "Parlor").chmod(0o755)
    return app


class IosCandidateValidatorTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        cls.keys = Path(tempfile.mkdtemp())
        cls.identity = Identity(cls.keys)

    @classmethod
    def tearDownClass(cls) -> None:
        shutil.rmtree(cls.keys)

    def setUp(self) -> None:
        self.work = Path(tempfile.mkdtemp())
        self.addCleanup(shutil.rmtree, self.work)

    def package(self, app: Path) -> tuple[Path, Path]:
        archive = self.work / "Parlor.xcarchive"
        products = archive / "Products/Applications"
        products.mkdir(parents=True)
        shutil.copytree(app, products / app.name)
        ipa = self.work / "Parlor.ipa"
        candidate.write_ipa(products / app.name, ipa)
        return archive, ipa

    def validate(self, archive: Path, ipa: Path, *, certificate: str | None = None) -> dict:
        return candidate.validate_candidate(archive, ipa, BUNDLE, "1.0.0", "7", TEAM,
                                            certificate or self.identity.sha256, self.work / "validation.json")

    def assert_rejected(self, app: Path, message: str, *, mutate=None, certificate: str | None = None) -> None:
        archive, ipa = self.package(app)
        if mutate is not None:
            mutate(archive / "Products/Applications/Parlor.app")
            ipa.unlink()
            candidate.write_ipa(archive / "Products/Applications/Parlor.app", ipa)
        with self.assertRaisesRegex(candidate.CandidateError, message):
            self.validate(archive, ipa, certificate=certificate)

    def test_valid_candidate_produces_bound_evidence(self) -> None:
        archive, ipa = self.package(build_app(self.work / "src", self.identity))
        result = self.validate(archive, ipa)
        self.assertEqual(result["signing_certificate_sha256"], self.identity.sha256)
        self.assertEqual(result["architectures"], ["arm64"])
        self.assertEqual(sorted(result["macho_architectures"]), ["Frameworks/ComposeApp.framework/ComposeApp", "Parlor"])
        self.assertEqual(result["macho_minimum_os_versions"]["Parlor"], ["16.0.0"])
        self.assertEqual(result["xcode_build"], "27B52")
        self.assertEqual(result["artifact_sha256"], candidate.sha256_file(ipa))
        self.assertEqual(result["embedded_framework_count"], 1)

    def test_tampered_code_resource_and_unsealed_files_are_rejected(self) -> None:
        cases = (
            ("signed code page hash mismatch", lambda app: (app / "Parlor").write_bytes(
                (lambda data: data[:200] + bytes([data[200] ^ 1]) + data[201:])((app / "Parlor").read_bytes()))),
            ("sealed resource hash mismatch", lambda app: (app / "compose-resources/case.json").write_text("{\"x\":1}\n")),
            ("unsealed file", lambda app: (app / "extra.txt").write_text("x")),
            ("special slot -1 hash mismatch", lambda app: (app / "Info.plist").write_bytes(plistlib.dumps(
                {**plistlib.loads((app / "Info.plist").read_bytes()), "ParlorUnsealedKey": True}))),
            ("does not match nested code", self.resign_framework),
        )
        for index, (message, mutate) in enumerate(cases):
            with self.subTest(message=message):
                self.work = Path(tempfile.mkdtemp())
                self.addCleanup(shutil.rmtree, self.work)
                self.assert_rejected(build_app(self.work / "src", self.identity), message, mutate=mutate)

    def test_rcodesign_nested_seal_forms_are_accepted(self) -> None:
        # The xtool/rcodesign device rehearsal in run 48965944583 did not use the bundle-keyed cdhash form.
        for mode in ("executable", "flat"):
            with self.subTest(mode=mode):
                self.work = Path(tempfile.mkdtemp())
                self.addCleanup(shutil.rmtree, self.work)
                archive, ipa = self.package(build_app(self.work / "src", self.identity, nested_mode=mode))
                self.assertEqual(self.validate(archive, ipa)["embedded_framework_count"], 1)

    def test_flat_nested_seals_must_cover_the_final_nested_code(self) -> None:
        cases = (
            ("sealed resource hash mismatch: Frameworks/ComposeApp.framework/ComposeApp", "flat",
             self.resign_framework),
            ("not sealed by its parent: missing=Frameworks/ComposeApp.framework entries=", "flat-without-envelope",
             None),
        )
        for message, mode, mutate in cases:
            with self.subTest(message=message):
                self.work = Path(tempfile.mkdtemp())
                self.addCleanup(shutil.rmtree, self.work)
                self.assert_rejected(build_app(self.work / "src", self.identity, nested_mode=mode), message,
                                     mutate=mutate)

    def resign_framework(self, app: Path) -> None:
        # A validly re-signed framework whose new CodeDirectory the parent seal does not record.
        shutil.rmtree(app / "Frameworks/ComposeApp.framework")
        signed_framework(self.identity, app, resource_text="changed\n")

    def test_unexpected_signer_profile_and_entitlements_are_rejected(self) -> None:
        other = Identity(self.keys, f"Apple Distribution: Other ({TEAM})")
        cases = (
            ("unexpected signing certificate", build_app, {}, other.sha256),
            ("permits debugging", build_app, {"entitlements": {
                "application-identifier": f"{TEAM}.{BUNDLE}", "com.apple.developer.team-identifier": TEAM,
                "get-task-allow": True}}, None),
            ("unreviewed entitlements", build_app, {"entitlements": {
                "application-identifier": f"{TEAM}.{BUNDLE}", "com.apple.developer.team-identifier": TEAM,
                "com.apple.developer.associated-domains": ["applinks:example.test"]}}, None),
            ("device provisioning profile", build_app, {"profile_bytes": profile(self.identity, devices=True)}, None),
            ("does not contain the signing certificate", build_app, {"profile_bytes": profile(other)}, None),
            ("DTXcodeBuild differs", build_app, {"info_overrides": {"DTXcodeBuild": "17C529"}}, None),
            ("non-device platform", build_app, {"framework_overrides": {"platform": 7}}, None),
            ("non-device architecture", build_app, {"framework_overrides": {"cputype": 0x01000007}}, None),
            ("newer OS than the app deployment target", build_app, {"framework_overrides": {"minos": "17.0.0"}}, None),
        )
        for message, builder, options, certificate in cases:
            with self.subTest(message=message):
                self.work = Path(tempfile.mkdtemp())
                self.addCleanup(shutil.rmtree, self.work)
                self.assert_rejected(builder(self.work / "src", self.identity, **options), message,
                                     certificate=certificate)

    def test_ipa_must_match_the_archived_application(self) -> None:
        app = build_app(self.work / "src", self.identity)
        archive, ipa = self.package(app)
        other = build_app(self.work / "other", self.identity, case_text="{\"case\": 2}\n")
        ipa.unlink()
        candidate.write_ipa(other, ipa)
        with self.assertRaisesRegex(candidate.CandidateError, "differ from the signed xcarchive"):
            self.validate(archive, ipa)

    def test_profile_and_signing_entitlements_follow_the_store_contract(self) -> None:
        path = self.work / "profile.mobileprovision"
        path.write_bytes(profile(self.identity))
        values = candidate.decode_profile(path, self.work)
        candidate.validate_profile(values, TEAM, BUNDLE, self.identity.sha256)
        self.assertEqual(candidate.signing_entitlements(values, TEAM, BUNDLE), {
            "application-identifier": f"{TEAM}.{BUNDLE}",
            "beta-reports-active": True,
            "com.apple.developer.team-identifier": TEAM,
            "get-task-allow": False,
            "keychain-access-groups": [f"{TEAM}.{BUNDLE}"],
        })
        path.write_bytes(profile(self.identity, get_task_allow=True))
        with self.assertRaisesRegex(candidate.CandidateError, "development provisioning profile"):
            candidate.validate_profile(candidate.decode_profile(path, self.work), TEAM, BUNDLE, self.identity.sha256)

    def test_ipa_writer_is_deterministic_and_rejects_symbolic_links(self) -> None:
        app = build_app(self.work / "src", self.identity)
        first, second = self.work / "a.ipa", self.work / "b.ipa"
        candidate.write_ipa(app, first)
        candidate.write_ipa(app, second)
        self.assertEqual(first.read_bytes(), second.read_bytes())
        (app / "link").symlink_to("Info.plist")
        with self.assertRaisesRegex(candidate.CandidateError, "symbolic link"):
            candidate.write_ipa(app, self.work / "c.ipa")

    def test_rehearsal_team_is_reserved(self) -> None:
        with self.assertRaisesRegex(candidate.CandidateError, "reserved for throwaway rehearsal"):
            candidate.sign_candidate(
                self.work / "Parlor.app", None, self.work / "a", self.work / "e", self.work / "v",
                p12=self.work / "p12", password="x", profile=self.work / "p", team_id="ABCDE12345",
                bundle_id=BUNDLE, certificate_sha256="0" * 64, rehearsal=True)


class SdkMetadataStampTest(unittest.TestCase):
    """xtool writes no DT* keys; both Release wrappers stamp the exact SDK they compiled against."""

    def setUp(self) -> None:
        self.work = Path(tempfile.mkdtemp())
        self.addCleanup(shutil.rmtree, self.work)
        toolchain = candidate.apple_policy()
        self.xcode = self.work / "Xcode.app"
        (self.xcode / "Contents").mkdir(parents=True)
        (self.xcode / "Contents/version.plist").write_bytes(plistlib.dumps(
            {"CFBundleShortVersionString": toolchain["xcode_version"], "ProductBuildVersion": toolchain["xcode_build"]}))
        self.manifest = self.work / "manifest.json"
        self.manifest.write_text(json.dumps({"xcode_version": toolchain["xcode_version"],
                                             "xcode_build": toolchain["xcode_build"]}))

    def sdk(self, canonical: str, version: str) -> Path:
        sdk = self.work / (canonical + ".sdk")
        (sdk / "System/Library/CoreServices").mkdir(parents=True)
        (sdk / "SDKSettings.json").write_text(json.dumps({"CanonicalName": canonical, "Version": version}))
        (sdk / "System/Library/CoreServices/SystemVersion.plist").write_bytes(
            plistlib.dumps({"ProductBuildVersion": "24B8117"}))
        return sdk

    def stamp(self, platforms: list[str], sdk: Path, platform: str | None) -> dict:
        app = self.work / "Parlor.app"
        app.mkdir(exist_ok=True)
        (app / "Info.plist").write_bytes(plistlib.dumps({"CFBundleSupportedPlatforms": platforms}))
        args = argparse.Namespace(app=str(app), sdk=str(sdk), xcode=str(self.xcode),
                                  inputs_manifest=str(self.manifest), evidence=str(self.work / "stamp.json"))
        if platform is not None:
            args.platform = platform
        candidate.stamp_sdk_metadata(args)
        return plistlib.loads((app / "Info.plist").read_bytes())

    def test_device_and_simulator_wrappers_record_their_own_sdk(self) -> None:
        device = self.stamp(["iPhoneOS"], self.sdk("iphoneos27.2", "27.2"), None)
        self.assertEqual((device["DTPlatformName"], device["DTSDKName"]), ("iphoneos", "iphoneos27.2"))
        simulator = self.stamp(["iPhoneSimulator"], self.sdk("iphonesimulator27.2", "27.2"), "iphonesimulator")
        self.assertEqual((simulator["DTPlatformName"], simulator["DTSDKName"]),
                         ("iphonesimulator", "iphonesimulator27.2"))
        self.assertEqual(simulator["DTXcodeBuild"], candidate.apple_policy()["xcode_build"])

    def test_platform_sdk_and_app_must_agree(self) -> None:
        cases = (
            ("not a physical iPhoneOS SDK", ["iPhoneOS"], ("iphonesimulator27.2", "27.2"), "iphoneos"),
            ("not the iPhoneSimulator SDK", ["iPhoneSimulator"], ("iphoneos27.2", "27.2"), "iphonesimulator"),
            ("not built for the iPhoneSimulator platform", ["iPhoneOS"], ("iphonesimulator27.2", "27.2"),
             "iphonesimulator"),
            ("not built for the physical iOS platform", ["iPhoneSimulator"], ("iphoneos27.2", "27.2"), "iphoneos"),
        )
        for message, platforms, sdk, platform in cases:
            with self.subTest(message=message):
                shutil.rmtree(self.work / "Parlor.app", ignore_errors=True)
                with self.assertRaisesRegex(candidate.CandidateError, message):
                    self.stamp(platforms, self.sdk(*sdk) if not (self.work / (sdk[0] + ".sdk")).exists()
                               else self.work / (sdk[0] + ".sdk"), platform)


if __name__ == "__main__":
    unittest.main()
