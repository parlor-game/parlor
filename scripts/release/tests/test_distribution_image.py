from __future__ import annotations

import hashlib
import json
from pathlib import Path
import plistlib
import shutil
import tempfile
import unittest
from unittest.mock import patch
import zipfile

from scripts.release import distribution_image as image
from scripts.release import desktop_package as packages
from scripts.release import macos_desktop_linux as macos


class DistributionImageTest(unittest.TestCase):
    def test_linux_materializes_only_internal_jdk_legal_aliases_before_installer_comparison(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            app = root / "app"
            legal = app / "lib/runtime/legal"
            (legal / "java.base").mkdir(parents=True)
            (legal / "java.desktop").mkdir()
            source = legal / "java.base/LICENSE"
            source.write_bytes(b"synthetic vendor license")
            alias = legal / "java.desktop/LICENSE"
            alias.symlink_to("../java.base/LICENSE")
            shutil.copytree(app, root / "before", symlinks=False)
            with self.assertRaisesRegex(RuntimeError, "changed.*LICENSE"):
                image.require_same_image(app, root / "before")
            records = image.materialize_linux_runtime_notices(app, "linux-x64")
            self.assertEqual(len(records), 1)
            self.assertEqual(records[0]["original_link"], "../java.base/LICENSE")
            self.assertFalse(alias.is_symlink())
            self.assertEqual(alias.read_bytes(), source.read_bytes())
            self.assertEqual(source.read_bytes(), b"synthetic vendor license")
            image.require_same_image(app, root / "before")

    def test_runtime_notice_alias_cannot_read_other_application_files_or_escape_image(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            app = root / "app"
            legal = app / "lib/runtime/legal"
            legal.mkdir(parents=True)
            target = app / "other-file"
            target.write_bytes(b"must not be read as a notice")
            alias = legal / "LICENSE"
            alias.symlink_to(target)
            with self.assertRaisesRegex(RuntimeError, "escapes legal"):
                image.materialize_linux_runtime_notices(app, "linux-x64")
            self.assertTrue(alias.is_symlink())
            self.assertEqual(image.materialize_linux_runtime_notices(app, "macos-arm64"), [])

    def fixture(self, root, platform="macos-arm64", extra=None):
        app = root / "App"
        directory = image.app_directory(app, platform)
        directory.mkdir(parents=True)
        (directory / "Parlor.cfg").write_text("[Application]\napp.mainclass=fixture\n[JavaOptions]\njava-options=-Dfixture=yes\n")
        skiko_version = json.loads((image.ROOT / "config/third-party-notices.json").read_text())["upstream_versions"]["skiko"]
        jar = directory / f"skiko-awt-runtime-{platform}-{skiko_version}-packaged.jar"
        names = [image.NATIVE_NAMES[platform]]
        if platform.startswith("macos-"):
            names = [image.NATIVE_NAMES["macos-arm64"], image.NATIVE_NAMES["macos-x64"]]
        original = root / "original.jar"
        with zipfile.ZipFile(original, "w") as archive:
            archive.writestr("META-INF/MANIFEST.MF", "Synthetic test fixture")
            for name in names:
                content = ("fixture-" + name).encode()
                archive.writestr(name, content)
                archive.writestr(name + ".sha256", hashlib.sha256(content).hexdigest())
                if name == image.NATIVE_NAMES[platform]:
                    (directory / name).write_bytes(content)
            if platform == "windows-x64":
                data = b"synthetic ICU data"
                archive.writestr("icudtl.dat", data)
                (directory / "icudtl.dat").write_bytes(data)
            if extra:
                archive.writestr(extra, "unexpected fixture")
        shutil.copyfile(original, jar)
        return app, directory, original, jar

    def test_windows_icu_data_must_remain_external_and_byte_identical_to_pinned_resource(self):
        with tempfile.TemporaryDirectory() as temporary:
            app, directory, original, jar = self.fixture(Path(temporary), "windows-x64")
            with patch.object(image, "verified_skiko_jar", return_value=original):
                receipt = image.prepare_skiko(app, "windows-x64")
                self.assertEqual(receipt["auxiliary_sha256"], {"icudtl.dat": hashlib.sha256(b"synthetic ICU data").hexdigest()})
                with zipfile.ZipFile(jar) as archive:
                    self.assertNotIn("icudtl.dat", archive.namelist())
                (directory / "icudtl.dat").write_bytes(b"changed auxiliary data")
                with self.assertRaisesRegex(RuntimeError, "auxiliary data differs"):
                    image.prepare_skiko(app, "windows-x64")

    def test_only_selected_native_is_extracted_from_pinned_bytes_and_no_native_remains_in_jars(self):
        for platform in image.NATIVE_NAMES:
            with self.subTest(platform=platform), tempfile.TemporaryDirectory() as temporary:
                root = Path(temporary)
                app, directory, original, jar = self.fixture(root, platform)
                before = original.read_bytes()
                with patch.object(image, "verified_skiko_jar", return_value=original):
                    receipt = image.prepare_skiko(app, platform)
                native = directory / image.NATIVE_NAMES[platform]
                self.assertEqual(receipt["native_sha256"], hashlib.sha256(native.read_bytes()).hexdigest())
                self.assertEqual(before, original.read_bytes(), "Dependency cache must never be rewritten")
                with zipfile.ZipFile(jar) as archive:
                    self.assertEqual(archive.namelist(), ["META-INF/MANIFEST.MF"])
                self.assertIn("java-options=-Dskiko.library.path=$APPDIR", (directory / "Parlor.cfg").read_text())
                image.verify_no_embedded_native(app)

    def test_invalid_generated_native_bytes_are_never_rehashed_or_repaired(self):
        with tempfile.TemporaryDirectory() as temporary:
            app, directory, original, jar = self.fixture(Path(temporary))
            name = image.NATIVE_NAMES["macos-arm64"]
            (directory / name).write_bytes(b"compose-transformed-bytes")
            (directory / (name + ".sha256")).write_text("0" * 64)
            with patch.object(image, "verified_skiko_jar", return_value=original):
                with self.assertRaisesRegex(RuntimeError, "differs from the pinned JAR"):
                    image.prepare_skiko(app, "macos-arm64")
            self.assertEqual((directory / name).read_bytes(), b"compose-transformed-bytes")
            self.assertEqual((directory / (name + ".sha256")).read_text(), "0" * 64)

    def test_signed_or_unknown_native_jars_are_never_normalized(self):
        for extra in ("META-INF/PUBLISHER.RSA", "surprise.dylib"):
            with tempfile.TemporaryDirectory() as temporary:
                app, directory, original, jar = self.fixture(Path(temporary), extra=extra)
                with patch.object(image, "verified_skiko_jar", return_value=original), self.assertRaises(RuntimeError):
                    image.prepare_skiko(app, "macos-arm64")

    def test_non_native_vendor_resource_mutation_is_rejected(self):
        with tempfile.TemporaryDirectory() as temporary:
            app, directory, original, jar = self.fixture(Path(temporary))
            with zipfile.ZipFile(jar, "w") as archive:
                archive.writestr("META-INF/MANIFEST.MF", "tampered")
            with patch.object(image, "verified_skiko_jar", return_value=original), self.assertRaisesRegex(RuntimeError, "non-native vendor"):
                image.prepare_skiko(app, "macos-arm64")

    def test_installer_must_preserve_every_resource_not_only_launcher(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            source, installed = root / "source", root / "installed"
            source.mkdir()
            (source / "launcher").write_bytes(b"fixture")
            (source / "private-policy").write_bytes(b"fixture-policy")
            (source / ".jpackage.xml").write_bytes(b"noninstalled-build-recipe")
            shutil.copytree(source, installed)
            (installed / ".jpackage.xml").unlink()
            image.require_same_image(source, installed)
            (installed / "private-policy").write_bytes(b"tampered-policy")
            with self.assertRaisesRegex(RuntimeError, "Installed payload"):
                image.require_same_image(source, installed)

    def test_image_symlinks_cannot_escape_the_bundle(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            app = root / "app"
            app.mkdir()
            (app / "notice").write_bytes(b"fixture")
            (app / "legal-alias").symlink_to("notice")
            image.inventory(app)
            (root / "outside").write_bytes(b"outside")
            (app / "escape").symlink_to("../outside")
            with self.assertRaisesRegex(RuntimeError, "escapes"):
                image.inventory(app)


class NativeEquivalenceTest(unittest.TestCase):
    def test_exact_pinned_bytes_are_preserved(self):
        for platform in image.NATIVE_NAMES:
            with self.subTest(platform=platform), tempfile.TemporaryDirectory() as temporary:
                native = Path(temporary) / "native.dylib"
                original = b"VENDOR|reviewed-native-payload"
                native.write_bytes(original)
                receipt = image.verify_compose_native(native, original, platform)
                self.assertEqual(receipt["method"], "exact-pinned-bytes")
                self.assertEqual(native.read_bytes(), original)

    def test_any_changed_native_is_rejected_without_repair_on_every_platform(self):
        # The retired macOS codesign round-trip no longer exists: no packager may change JNI bytes.
        for platform in image.NATIVE_NAMES:
            for generated in (b"ADHOC|reviewed-native-payload", b"UNSIGNED|reviewed-native-payload", b"VENDOR|changed"):
                with self.subTest(platform=platform, generated=generated), tempfile.TemporaryDirectory() as temporary:
                    native = Path(temporary) / "native.dylib"
                    native.write_bytes(generated)
                    with self.assertRaisesRegex(RuntimeError, "differs from the pinned JAR"):
                        image.verify_compose_native(native, b"VENDOR|reviewed-native-payload", platform)
                    self.assertEqual(native.read_bytes(), generated)


class DistributionMetadataTest(unittest.TestCase):
    def test_installer_generated_metadata_is_bound_before_packaging_not_ignored_afterward(self):
        for platform, relative, expected in (
                ("windows-x64", "app/.package", b"Parlor"),
                ("linux-x64", "share/doc/copyright", (packages.LINUX_RESOURCES / "copyright").read_bytes())):
            with self.subTest(platform=platform), tempfile.TemporaryDirectory() as temporary:
                root = Path(temporary)
                app = root / "app-image"
                app.mkdir()
                records = packages.prepare_installer_metadata(app, platform)
                self.assertEqual(records, [{"path": relative, "sha256": hashlib.sha256(expected).hexdigest()}])
                self.assertEqual((app / relative).read_bytes(), expected)
                shutil.copytree(app, root / "installed")
                image.require_same_image(app, root / "installed")
                (root / "installed" / relative).write_bytes(b"changed installer metadata")
                with self.assertRaisesRegex(RuntimeError, "Installed payload"):
                    image.require_same_image(app, root / "installed")
                (app / relative).write_bytes(b"must not overwrite a conflicting input")
                with self.assertRaisesRegex(RuntimeError, "Pre-existing installer metadata"):
                    packages.prepare_installer_metadata(app, platform)
                (app / relative).unlink()
                (app / relative).symlink_to(root / "outside")
                with self.assertRaisesRegex(RuntimeError, "Redirected installer metadata"):
                    packages.prepare_installer_metadata(app, platform)
                (app / relative).unlink()
                parent = (app / relative).parent
                parent.rmdir()
                parent.symlink_to(root / "outside-directory")
                with self.assertRaisesRegex(RuntimeError, "Redirected installer metadata directory"):
                    packages.prepare_installer_metadata(app, platform)

    def test_linux_packager_uses_the_same_reviewed_copyright_resource(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            app, work = root / "app", root / "work"
            app.mkdir()
            work.mkdir()
            commands = []

            def native(command, **kwargs):
                commands.append(command)
                output = Path(command[command.index("--dest") + 1])
                (output / "fixture.deb").write_bytes(b"synthetic package")

            with patch.object(packages, "image_path", return_value=app), patch.object(packages, "WORK", work), \
                    patch.object(packages, "OUT", root), patch.object(packages, "java_tool", return_value="jpackage"), \
                    patch.object(packages, "run", side_effect=native):
                packages.package("linux-x64")
            self.assertEqual(len(commands), 1)
            self.assertEqual(commands[0][commands[0].index("--resource-dir") + 1], str(packages.LINUX_RESOURCES))

    def test_mac_packages_are_built_on_the_linux_runner(self):
        for platform in ("macos-arm64", "macos-x64"):
            with patch.object(packages.host, "system", return_value="Linux"), \
                    patch.object(packages.host, "machine", return_value="x86_64"):
                packages.check_host(platform)
            with patch.object(packages.host, "system", return_value="Darwin"), \
                    patch.object(packages.host, "machine", return_value="arm64"), \
                    self.assertRaisesRegex(RuntimeError, "Wrong packaging host"):
                packages.check_host(platform)

    def test_mac_package_is_a_deterministic_zip_that_round_trips_modes_and_rejects_links(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            app, work = root / "Parlor.app", root / "work"
            (app / "Contents/MacOS").mkdir(parents=True)
            (app / "Contents/MacOS/Parlor").write_bytes(b"launcher")
            (app / "Contents/MacOS/Parlor").chmod(0o755)
            (app / "Contents/Info.plist").write_bytes(b"plist")
            (app / "Contents/Info.plist").chmod(0o644)
            work.mkdir()
            with patch.object(packages, "image_path", return_value=app), patch.object(packages, "WORK", work), \
                    patch.object(packages, "OUT", root):
                first = packages.package("macos-arm64").read_bytes()
                second = packages.package("macos-arm64")
                self.assertEqual(first, second.read_bytes(), "Re-packaging must be byte-identical and replace atomically")
                self.assertEqual(sorted(path.name for path in work.iterdir()), [second.name])
                extracted = macos.extract_zip(second, root / "extracted")
                image.require_same_image(app, extracted)
                self.assertTrue((extracted / "Contents/MacOS/Parlor").stat().st_mode & 0o111)
                self.assertFalse((extracted / "Contents/Info.plist").stat().st_mode & 0o111)
                (app / "Contents/alias").symlink_to("Info.plist")
                with self.assertRaisesRegex(RuntimeError, "Symbolic links"):
                    packages.package("macos-arm64")
                self.assertEqual(sorted(path.name for path in work.iterdir()), [second.name], "No partial archive survives")

    def test_mac_archive_extraction_rejects_unsafe_entries(self):
        for name, mode in (("Parlor.app/../escape", 0o644), ("Other.app/file", 0o644), ("Parlor.app/link", 0o120777)):
            with self.subTest(name=name), tempfile.TemporaryDirectory() as temporary:
                archive = Path(temporary) / "fixture.zip"
                with zipfile.ZipFile(archive, "w") as output:
                    info = zipfile.ZipInfo(name)
                    info.external_attr = mode << 16
                    output.writestr(info, b"target")
                with self.assertRaises(RuntimeError):
                    macos.extract_zip(archive, Path(temporary) / "out")

    def test_mac_version_build_and_minimum_os_are_verified_not_rewritten(self):
        expected = {"CFBundleIdentifier": "me.parlor.desktop", "CFBundleShortVersionString": packages.version()["name"],
                    "CFBundleVersion": str(packages.version()["build"]), "LSMinimumSystemVersion": "11.0",
                    "NSBonjourServices": ["_p2pkit2._tcp"], "NSLocalNetworkUsageDescription": "Synthetic LAN rationale"}
        with tempfile.TemporaryDirectory() as temporary:
            app = Path(temporary) / "Parlor.app"
            (app / "Contents").mkdir(parents=True)
            plist = app / "Contents/Info.plist"
            plist.write_bytes(plistlib.dumps(expected))
            packages.inspect_mac_metadata(app)
            for key, value in (("CFBundleIdentifier", "wrong"), ("CFBundleShortVersionString", "0.0.0"),
                               ("CFBundleVersion", "0"), ("LSMinimumSystemVersion", "10.13"), ("NSBonjourServices", [])):
                plist.write_bytes(plistlib.dumps({**expected, key: value}))
                before = plist.read_bytes()
                with self.subTest(key=key), self.assertRaises(RuntimeError):
                    packages.inspect_mac_metadata(app)
                self.assertEqual(plist.read_bytes(), before)

    def test_msi_identity_version_and_upgrade_code_must_match(self):
        expected = {"ProductName": "Parlor", "ProductVersion": packages.version()["name"],
                    "UpgradeCode": "{" + packages.WINDOWS_UPGRADE_UUID.upper() + "}"}
        with patch.object(packages, "windows_installer_properties", return_value=expected) as properties:
            packages.inspect_windows_metadata(Path("synthetic.msi"))
            for key in expected:
                properties.return_value = {**expected, key: "incorrect"}
                with self.subTest(key=key), self.assertRaises(RuntimeError):
                    packages.inspect_windows_metadata(Path("synthetic.msi"))

    def test_debian_version_contains_the_source_build_revision(self):
        with patch.object(packages, "run", side_effect=["parlor", "amd64", packages.version()["name"]]):
            with self.assertRaisesRegex(RuntimeError, "Debian version/build differs"):
                packages.inspect_installer("linux-x64", Path("synthetic.deb"))
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            app, work = root / "app", root / "work"
            app.mkdir()
            work.mkdir()

            def package(command, **kwargs):
                self.assertIn("--linux-app-release", command)
                self.assertEqual(command[command.index("--linux-app-release") + 1], str(packages.version()["build"]))
                (work / "installer/test.deb").write_bytes(b"synthetic-deb")

            with patch.object(packages, "image_path", return_value=app), patch.object(packages, "WORK", work), \
                    patch.object(packages, "OUT", root), patch.object(packages, "java_tool", return_value="jpackage"), \
                    patch.object(packages, "run", side_effect=package):
                self.assertEqual(packages.package("linux-x64").read_bytes(), b"synthetic-deb")


if __name__ == "__main__":
    unittest.main()
