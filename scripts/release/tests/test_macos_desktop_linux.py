"""Exercise the Linux macOS desktop verifier against synthetic ad-hoc and Developer ID bundles.

The fixtures build thin arm64 macOS Mach-O images with real embedded signature SuperBlobs
(CodeDirectory with team identifier and flags, requirements, entitlements and, for Developer ID,
a detached OpenSSL CMS signature), nested runtime bundles and rules-2 `CodeResources` seals laid
out the way rcodesign seals a jpackage-shaped `Parlor.app`. No Apple tool is involved.
"""
from __future__ import annotations

import hashlib
import plistlib
import shutil
import struct
import sys
import tempfile
import unittest
import unittest.mock
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
sys.path.insert(0, str(Path(__file__).resolve().parents[3]))
import ios_candidate_linux as codesign  # noqa: E402
from test_ios_candidate_linux import Identity, blob  # noqa: E402

from scripts.release import macos_desktop_linux as macos  # noqa: E402

TEAM = "PRLR000000"
SIGNATURE_SPACE = 16384
CPU_X86_64 = 0x01000007


def macho(identity: Identity | None, identifier: str, *, info: bytes | None = None, resources: bytes | None = None,
          entitlements: dict | None = None, hardened: bool = True, cputype: int = codesign.CPU_TYPE_ARM64,
          platform: int = macos.PLATFORM_MACOS, filetype: int = 6, payload: bytes = b"") -> bytes:
    commands = struct.pack("<IIIIII", codesign.LC_BUILD_VERSION, 24, platform, 11 << 16, 15 << 16, 0)
    header_size = 32 + len(commands) + 16
    body = bytes(range(256)) * 12 + payload
    code_limit = header_size + len(body)
    code_limit += (-code_limit) % 16
    signature_command = struct.pack("<IIII", codesign.LC_CODE_SIGNATURE, 16, code_limit, SIGNATURE_SPACE)
    header = struct.pack("<IiiIIIII", 0xFEEDFACF, cputype, 0, filetype, 2, len(commands) + 16, 0, 0)
    code = (header + commands + signature_command + body).ljust(code_limit, b"\0")
    requirements = blob(codesign.CSMAGIC_REQUIREMENTS, struct.pack(">I", 0))
    entitlement_blob = None
    if entitlements is not None:
        entitlement_blob = blob(codesign.CSMAGIC_EMBEDDED_ENTITLEMENTS, plistlib.dumps(entitlements))
    special = {1: info, 2: requirements, 3: resources, 4: None, 5: entitlement_blob}
    n_special = 5
    pages = [code[offset:offset + 4096] for offset in range(0, len(code), 4096)]
    ident = identifier.encode() + b"\0"
    team = (TEAM.encode() + b"\0") if identity is not None else b""
    fixed = 88
    hash_offset = fixed + len(ident) + len(team) + n_special * 32
    special_hashes = b"".join(hashlib.sha256(special[slot]).digest() if special[slot] is not None else bytes(32)
                              for slot in range(n_special, 0, -1))
    code_hashes = b"".join(hashlib.sha256(chunk).digest() for chunk in pages)
    length = hash_offset + len(code_hashes)
    flags = macos.CS_ADHOC if identity is None else (macos.CS_RUNTIME if hardened else 0)
    team_offset = fixed + len(ident) if identity is not None else 0
    directory = struct.pack(">IIIIIIIIIBBBBIIIIQQQQ", codesign.CSMAGIC_CODEDIRECTORY, length, 0x20400, flags,
                            hash_offset, fixed, n_special, len(pages), code_limit, 32, 2, 0, 12, 0, 0, team_offset, 0,
                            0, 0, 0, 0)
    directory += ident + team + special_hashes + code_hashes
    assert len(directory) == length
    entries = [(codesign.CSSLOT_CODEDIRECTORY, directory), (codesign.CSSLOT_REQUIREMENTS, requirements)]
    if entitlement_blob is not None:
        entries.append((codesign.CSSLOT_ENTITLEMENTS, entitlement_blob))
    if identity is not None:
        entries.append((codesign.CSSLOT_SIGNATURESLOT, blob(codesign.CSMAGIC_BLOBWRAPPER, identity.cms(directory, detached=True))))
    offset = 12 + 8 * len(entries)
    index, data = b"", b""
    for slot, value in entries:
        index += struct.pack(">II", slot, offset + len(data))
        data += value
    superblob = struct.pack(">III", codesign.CSMAGIC_EMBEDDED_SIGNATURE, offset + len(data), len(entries)) + index + data
    return code + superblob.ljust(SIGNATURE_SPACE, b"\0")


def seal(contents: Path, executable: str) -> bytes:
    files2 = {}
    for path in sorted(contents.rglob("*")):
        relative = path.relative_to(contents).as_posix()
        if path.is_dir() or relative in {f"MacOS/{executable}", "Info.plist", "PkgInfo"} or relative.startswith("_CodeSignature/"):
            continue
        files2[relative] = {"hash2": hashlib.sha256(path.read_bytes()).digest()}
    resources = plistlib.dumps({"files": {}, "files2": files2, "rules": {}, "rules2": {}})
    (contents / "_CodeSignature").mkdir()
    (contents / "_CodeSignature/CodeResources").write_bytes(resources)
    return resources


def write(path: Path, data: bytes, mode: int = 0o644) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data)
    path.chmod(mode)


def build_app(root: Path, identity: Identity | None, *, entitlements: dict | None = None, hardened: bool = True,
              native: dict | None = None) -> Path:
    app = root / "Parlor.app"
    contents = app / "Contents"
    runtime = contents / "runtime/Contents"
    runtime_info = plistlib.dumps({"CFBundleExecutable": "libjli.dylib", "CFBundleIdentifier": "com.oracle.java.me.parlor.desktop",
                                   "CFBundlePackageType": "BNDL"})
    write(runtime / "Info.plist", runtime_info)
    write(runtime / "Home/lib/libjvm.dylib", macho(identity, "libjvm", hardened=hardened, **(native or {})), 0o755)
    write(runtime / "Home/release", b'OS_NAME="Darwin"\n')
    runtime_seal = seal(runtime, "libjli.dylib")
    write(runtime / "MacOS/libjli.dylib", macho(identity, "com.oracle.java.me.parlor.desktop", info=runtime_info,
                                                resources=runtime_seal, hardened=hardened), 0o755)
    write(contents / "app/Parlor.cfg", b"[Application]\n")
    write(contents / "app/parlor.jar", b"jar bytes")
    write(contents / "app/libskiko-macos-arm64.dylib", macho(identity, "libskiko", hardened=hardened), 0o755)
    write(contents / "app/libskiko-macos-arm64.dylib.sha256", b"checksum")
    write(contents / "Resources/Parlor.icns", b"icon")
    for language in ("en", "ar"):
        write(contents / f"Resources/{language}.lproj/InfoPlist.strings", b'"NSLocalNetworkUsageDescription" = "x";\n')
    info = plistlib.dumps(macos.info_plist(), sort_keys=True)
    write(contents / "Info.plist", info)
    write(contents / "PkgInfo", b"APPL????")
    app_seal = seal(contents, "Parlor")
    write(contents / "MacOS/Parlor", macho(identity, "me.parlor.desktop", info=info, resources=app_seal,
                                           entitlements=entitlements, hardened=hardened, filetype=2), 0o755)
    return app


class MacosDesktopVerifierTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        cls.keys = tempfile.TemporaryDirectory()
        cls.identity = Identity(Path(cls.keys.name), f"Developer ID Application: Parlor Test ({TEAM})")
        cls.other = Identity(Path(cls.keys.name), f"Developer ID Application: Someone Else ({TEAM})")

    @classmethod
    def tearDownClass(cls) -> None:
        cls.keys.cleanup()

    def setUp(self) -> None:
        self.directory = tempfile.TemporaryDirectory()
        self.root = Path(self.directory.name)

    def tearDown(self) -> None:
        self.directory.cleanup()

    def developer_id(self, app: Path, **options) -> dict:
        return macos.verify_app(app, "macos-arm64", signer=self.identity.sha256, team=TEAM, hardened=True, **options)

    def test_adhoc_rehearsal_and_developer_id_candidate_verify(self) -> None:
        report = macos.verify_app(build_app(self.root / "adhoc", None), "macos-arm64")
        self.assertEqual((report["machos"], report["signed_code"], report["signing"]), (4, 4, "adhoc"))
        app = build_app(self.root / "signed", self.identity, entitlements=macos.JVM_ENTITLEMENTS)
        self.assertEqual(self.developer_id(app)["signing"], "developer-id")
        (app / "Contents/CodeResources").write_bytes(b"stapled ticket fixture")
        self.assertTrue(self.developer_id(app, stapled=True)["stapled"])
        with self.assertRaisesRegex(RuntimeError, "unsealed file"):
            self.developer_id(app)

    def assert_rejected(self, app: Path, message: str, *, signed: bool = False) -> None:
        with self.assertRaisesRegex(RuntimeError, message):
            if signed:
                self.developer_id(app)
            else:
                macos.verify_app(app, "macos-arm64")

    def test_tampered_resources_code_and_unsealed_files_are_rejected(self) -> None:
        cases = (
            (lambda app: (app / "Contents/app/parlor.jar").write_bytes(b"changed"), "sealed resource hash mismatch"),
            (lambda app: (app / "Contents/app/extra.jar").write_bytes(b"new"), "unsealed file"),
            (lambda app: (app / "Contents/runtime/Contents/Home/release").write_bytes(b"x"), "sealed resource hash mismatch"),
            (lambda app: (app / "Contents/Resources/Parlor.icns").unlink(), "sealed resource is missing"),
            (lambda app: (app / "Contents/app/link").symlink_to("parlor.jar"), "Symbolic links"),
        )
        for index, (mutate, message) in enumerate(cases):
            with self.subTest(message=message):
                app = build_app(self.root / str(index), None)
                mutate(app)
                self.assert_rejected(app, message)
        app = build_app(self.root / "page", None)
        path = app / "Contents/app/libskiko-macos-arm64.dylib"
        data = bytearray(path.read_bytes())
        data[200] ^= 1
        path.write_bytes(bytes(data))
        self.assert_rejected(app, "page hash mismatch")
        app = build_app(self.root / "plist", None)
        info = plistlib.loads((app / "Contents/Info.plist").read_bytes())
        (app / "Contents/Info.plist").write_bytes(plistlib.dumps({**info, "CFBundleIdentifier": "other"}))
        self.assert_rejected(app, "Info.plist differs")

    def test_wrong_architecture_platform_signer_runtime_and_entitlements_are_rejected(self) -> None:
        cases = (
            ("x86", None, {"native": {"cputype": CPU_X86_64}}, "not thin arm64", False),
            ("ios", None, {"native": {"platform": 2}}, "does not target macOS", False),
            ("other", "other", {"entitlements": macos.JVM_ENTITLEMENTS}, "certificate differs", True),
            ("runtime", "identity", {"entitlements": macos.JVM_ENTITLEMENTS, "hardened": False}, "Hardened runtime", True),
            ("debug", "identity", {"entitlements": {**macos.JVM_ENTITLEMENTS, "com.apple.security.get-task-allow": True}},
             "Unexpected production entitlement", True),
            ("adhoc", None, {}, "ad-hoc CodeDirectory", True),
        )
        for name, signer, options, message, signed in cases:
            with self.subTest(name=name):
                identity = {"identity": self.identity, "other": self.other, None: None}[signer]
                self.assert_rejected(build_app(self.root / name, identity, **options), message, signed=signed)
        unsigned = build_app(self.root / "unsigned", self.identity, entitlements=macos.JVM_ENTITLEMENTS)
        with self.assertRaisesRegex(RuntimeError, "not ad-hoc"):
            macos.verify_app(unsigned, "macos-arm64")

    def test_info_plist_pins_match_the_compose_configuration(self) -> None:
        gradle = (macos.ROOT / "composeApp/build.gradle.kts").read_text(encoding="utf-8")
        pins = macos.config()["info_plist"]
        for value in (pins["CFBundleIdentifier"], pins["LSMinimumSystemVersion"], pins["LSApplicationCategoryType"],
                      pins["NSLocalNetworkUsageDescription"], *pins["NSBonjourServices"]):
            self.assertIn(value, gradle)
        self.assertIn('packageName = "Parlor"', gradle)
        self.assertIn("includeAllModules = true", gradle)

    def test_pinned_downloads_are_digest_and_size_bound(self) -> None:
        source = self.root / "source.bin"
        source.write_bytes(b"pinned bytes")
        record = {"url": source.as_uri(), "sha256": hashlib.sha256(b"pinned bytes").hexdigest(), "bytes": 12}
        self.assertEqual(macos.fetch(record, self.root / "ok.bin").read_bytes(), b"pinned bytes")
        for change, message in (({"sha256": "0" * 64}, "digest differs"), ({"bytes": 5}, "exceeds")):
            with self.subTest(message=message), self.assertRaisesRegex(RuntimeError, message):
                macos.fetch({**record, **change}, self.root / f"bad-{message}.bin")
            self.assertFalse((self.root / f"bad-{message}.bin").exists())
            self.assertFalse((self.root / f"bad-{message}.bin.part").exists())

    def skiko_payload(self) -> tuple[Path, Path, str]:
        version = macos.json.loads((macos.ROOT / "config/third-party-notices.json").read_text())["upstream_versions"]["skiko"]
        jar = self.root / "skiko-awt-runtime-macos-arm64.jar"
        with macos.zipfile.ZipFile(jar, "w") as archive:
            archive.writestr("libskiko-macos-arm64.dylib", b"mac jni")
            archive.writestr("libskiko-macos-arm64.dylib.sha256", hashlib.sha256(b"mac jni").hexdigest())
        app = self.root / "app"
        app.mkdir()
        host = f"skiko-awt-runtime-linux-x64-{version}-0123.jar"
        (app / host).write_bytes(b"linux jar")
        (app / "Parlor.cfg").write_text(f"[Application]\napp.classpath=$APPDIR/{host}\n", encoding="utf-8")
        return jar, app, host

    def test_skiko_swap_drops_only_the_compose_extracted_linux_library(self) -> None:
        jar, app, host = self.skiko_payload()
        (app / "libskiko-linux-x64.so").write_bytes(b"linux jni")
        (app / "libskiko-linux-x64.so.sha256").write_text("00", encoding="ascii")
        with unittest.mock.patch.object(macos, "verified_skiko_jar", return_value=jar):
            macos.swap_skiko(app, "macos-arm64")
        names = sorted(path.name for path in app.iterdir())
        self.assertEqual(names, ["Parlor.cfg", "libskiko-macos-arm64.dylib", host.replace("linux-x64", "macos-arm64")])
        self.assertEqual((app / "libskiko-macos-arm64.dylib").read_bytes(), b"mac jni")
        self.assertIn(host.replace("linux-x64", "macos-arm64"), (app / "Parlor.cfg").read_text(encoding="utf-8"))

    def test_skiko_swap_rejects_unreviewed_or_redirected_native_code(self) -> None:
        for name, link in (("libother.so", False), ("libskiko-linux-x64.so", True)):
            with self.subTest(name=name):
                shutil.rmtree(self.root / "app", ignore_errors=True)
                jar, app, _host = self.skiko_payload()
                if link:
                    (self.root / "elsewhere.so").write_bytes(b"x")
                    (app / name).symlink_to(self.root / "elsewhere.so")
                else:
                    (app / name).write_bytes(b"x")
                with unittest.mock.patch.object(macos, "verified_skiko_jar", return_value=jar), \
                        self.assertRaisesRegex(RuntimeError, "unreviewed native code|redirected"):
                    macos.swap_skiko(app, "macos-arm64")

    def test_sign_bundle_overrides_upstream_entitlements_on_main_and_nested_machos(self) -> None:
        app = build_app(self.root, None, entitlements={"com.apple.security.cs.disable-library-validation": True})
        nested = app / "Contents/runtime/Contents/Home/lib/jspawnhelper"
        write(nested, macho(None, "jspawnhelper", entitlements={"com.apple.security.cs.disable-library-validation": True}), 0o755)
        self.assertEqual(
            macos.machos_with_entitlements(app, exclude={"Contents/app/libskiko-macos-arm64.dylib", "Contents/MacOS/Parlor"}),
            ["Contents/runtime/Contents/Home/lib/jspawnhelper"],
        )
        commands: list[list[str]] = []
        with unittest.mock.patch.object(macos, "toolchain", return_value={"rcodesign": Path("/fake/rcodesign")}), \
                unittest.mock.patch.object(macos, "tool_output", side_effect=lambda cmd, **_kw: commands.append(cmd) or ""):
            macos.sign_adhoc(app, "macos-arm64")
        self.assertEqual(len(commands), 2)
        self.assertIn("--entitlements-xml-file", commands[0])
        bundle_cmd = commands[1]
        entitlement_args = [bundle_cmd[i + 1] for i, token in enumerate(bundle_cmd) if token == "--entitlements-xml-file"]
        self.assertEqual(len(entitlement_args), 2)
        self.assertTrue(entitlement_args[0].endswith("empty-entitlements.plist"))
        self.assertTrue(entitlement_args[1].startswith("Contents/runtime/Contents/Home/lib/jspawnhelper:"))


if __name__ == "__main__":
    unittest.main()
