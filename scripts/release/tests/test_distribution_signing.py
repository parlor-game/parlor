from __future__ import annotations

import base64
import hashlib
import os
from pathlib import Path
import signal
import tempfile
import unittest
from unittest.mock import Mock, patch

from scripts.release import sign_distribution as signing
from scripts.release import github_distribution as dist


class DistributionSigningTest(unittest.TestCase):
    def test_decoded_material_is_scoped_owner_only_and_invalid_base64_is_not_echoed(self):
        with tempfile.TemporaryDirectory() as temporary:
            path = Path(temporary) / "secret"
            with patch.dict(os.environ, {"FIXTURE_KEY": base64.b64encode(b"synthetic private fixture").decode()}, clear=True):
                signing.decode_secret("FIXTURE_KEY", path)
                self.assertEqual(path.read_bytes(), b"synthetic private fixture")
                if os.name != "nt":
                    self.assertEqual(path.stat().st_mode & 0o777, 0o600)
                with self.assertRaises(RuntimeError):
                    signing.decode_secret("FIXTURE_KEY", path)
            marker = "NEVER_ECHO_PRIVATE_INVALID_BASE64"
            with patch.dict(os.environ, {"FIXTURE_KEY": marker}, clear=True), self.assertRaises(RuntimeError) as error:
                signing.decode_secret("FIXTURE_KEY", Path(temporary) / "bad")
            self.assertNotIn(marker, str(error.exception))

    def identity_fake(self, subject="subject=OU=TEAM1234AA,CN=Developer ID Application: Fixture\n1.2.840.113635.100.6.1.13",
                      matching_key=True):
        calls = []
        certificate = b"synthetic public certificate fixture"

        def fake(command, **kwargs):
            calls.append(command)
            if command[:2] == ["openssl", "pkcs12"]:
                if "-nokeys" in command:
                    Path(command[-1]).write_text("-----BEGIN CERTIFICATE-----\nfixture\n-----END CERTIFICATE-----\n")
                else:
                    Path(command[-1]).write_text("synthetic private key fixture")
            if command[:2] == ["openssl", "x509"]:
                if "-outform" in command:
                    Path(command[-1]).write_bytes(certificate)
                if "-subject" in command:
                    return subject
                if "-pubkey" in command:
                    Path(command[-1]).write_text("PUBLIC-KEY-FIXTURE\n")
            if command[:2] == ["openssl", "pkey"]:
                return "PUBLIC-KEY-FIXTURE\n" if matching_key else "OTHER-KEY\n"
            return ""
        return fake, calls, hashlib.sha256(certificate).hexdigest()

    def identity_env(self, pin):
        return {"GH_DIST_MACOS_CERTIFICATE_BASE64": base64.b64encode(b"fixture").decode(),
                "GH_DIST_MACOS_CERTIFICATE_PASSWORD": "NEVER_ON_A_COMMAND_LINE", "GH_DIST_CERT_SHA256": pin,
                "GH_DIST_MACOS_TEAM_ID": "TEAM1234AA"}

    def test_developer_id_identity_is_checked_and_its_private_key_copy_is_retired(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            fake, calls, pin = self.identity_fake()
            with patch.object(signing, "run", side_effect=fake), patch.dict(os.environ, self.identity_env(pin), clear=True):
                p12, password, actual_pin, team = signing.mac_identity(root)
            self.assertEqual((actual_pin, team), (pin, "TEAM1234AA"))
            self.assertFalse((root / "publisher.key").exists(), "The decrypted private key copy must not survive")
            if os.name != "nt":
                self.assertEqual(password.stat().st_mode & 0o777, 0o600)
                self.assertEqual(p12.stat().st_mode & 0o777, 0o600)
            self.assertFalse(any("NEVER_ON_A_COMMAND_LINE" in " ".join(call) for call in calls))

    def test_wrong_pin_team_or_key_is_rejected_before_any_code_signing(self):
        cases = (
            ({"GH_DIST_CERT_SHA256": "0" * 64}, {}, "protected pin"),
            ({}, {"subject": "subject=OU=OTHER12345,CN=Developer ID Application: Fixture\n1.2.840.113635.100.6.1.13"},
             "approved team"),
            ({}, {"subject": "subject=OU=TEAM1234AA,CN=Apple Development: Fixture"}, "approved team"),
            ({}, {"matching_key": False}, "matching private key"),
        )
        for env_change, fake_options, error in cases:
            with self.subTest(error=error), tempfile.TemporaryDirectory() as temporary:
                root = Path(temporary)
                fake, calls, pin = self.identity_fake(**fake_options)
                with patch.object(signing, "run", side_effect=fake), \
                        patch.dict(os.environ, {**self.identity_env(pin), **env_change}, clear=True), \
                        self.assertRaisesRegex(RuntimeError, error):
                    signing.mac_identity(root)
                self.assertFalse(any("rcodesign" in call[0] for call in calls))
                self.assertFalse((root / "publisher.key").exists())

    def test_mac_candidate_signs_verifies_notarizes_and_staples_before_packaging(self):
        events = []
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            p12, password = root / "publisher.p12", root / "publisher.password"
            p12.write_bytes(b"fixture")
            password.write_text("fixture")
            env = {"GH_DIST_APPLE_API_KEY_BASE64": base64.b64encode(b"synthetic fixture").decode(),
                   "GH_DIST_APPLE_API_KEY_ID": "KEY1234567", "GH_DIST_APPLE_API_ISSUER_ID": "11111111-1111-1111-1111-111111111111"}

            def encode(_platform, _issuer, _key, _p8, destination):
                destination.write_text("{}")
                events.append("encode")

            def notarize(_app, _platform, key_json):
                self.assertFalse(p12.exists() or password.exists(), "Signing secrets must be retired before notarization")
                events.append("notarize")

            with patch.object(signing, "mac_identity", return_value=(p12, password, "a" * 64, "TEAM1234AA")), \
                    patch.object(signing.macos, "sign_developer_id", side_effect=lambda *a: events.append("sign")), \
                    patch.object(signing.macos, "verify_app", side_effect=lambda *a, **k: events.append(
                        "verify-stapled" if k.get("stapled") else "verify")), \
                    patch.object(signing.macos, "encode_api_key", side_effect=encode), \
                    patch.object(signing.macos, "notarize_and_staple", side_effect=notarize), \
                    patch.object(signing.packages, "package", side_effect=lambda _p: events.append("package") or root / "final.zip"), \
                    patch.object(signing.packages, "inspect_installer",
                                 side_effect=lambda _p, _f, verify: events.append("inspect") or verify(root / "Parlor.app")), \
                    patch.object(signing.packages, "image_path", return_value=root / "Parlor.app"), \
                    patch.dict(os.environ, env, clear=True):
                receipt = signing.sign_mac("macos-arm64", root)
            self.assertEqual(events, ["sign", "verify", "encode", "notarize", "verify-stapled", "package", "inspect",
                                      "verify-stapled"])
            self.assertEqual(receipt, {"signing": "developer-id-notarized", "certificate_sha256": "a" * 64,
                                       "team_id": "TEAM1234AA", "notarization": "Accepted", "stapled": True,
                                       "nested_signatures": True})
            self.assertFalse((root / "notary.p8").exists() or (root / "notary.json").exists())

    def test_rcodesign_never_inherits_protected_variables(self):
        with patch.dict(os.environ, {"GH_DIST_MACOS_CERTIFICATE_PASSWORD": "x", "GH_TOKEN": "y", "PATH": "/usr/bin"}, clear=True):
            self.assertEqual(signing.macos.signing_environment(), {"PATH": "/usr/bin"})

    def test_sigterm_runs_context_cleanup_and_restores_original_handler(self):
        before = signal.getsignal(signal.SIGTERM)
        retired = []
        with self.assertRaises(RuntimeError):
            with signing.retire_on_sigterm():
                try:
                    signal.getsignal(signal.SIGTERM)(signal.SIGTERM, None)
                finally:
                    retired.append(True)
        self.assertEqual(retired, [True])
        self.assertEqual(signal.getsignal(signal.SIGTERM), before)

    def test_failed_signing_removes_owned_outputs_and_secrets_but_preserves_other_files(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            out = root / "build/github-distribution"
            work = out / "work"
            work.mkdir(parents=True)
            binary = work / dist.filename("android", dist.version())
            binary.write_bytes(b"synthetic fixture unsigned APK")
            receipt = {"signing": "unsigned-rehearsal", "artifact_sha256": dist.digest(binary), "passed": True, "package_inspection": True}
            (out / "validation.json").write_bytes(dist.canonical(receipt))
            preserved = root / "other-user-work"
            preserved.write_bytes(b"preserve")
            app = root / "composeApp/build/compose/binaries/main/app/Parlor"
            private_directories = []

            def fail(_path, private):
                private_directories.append(private)
                (private / "fixture.p12").write_bytes(b"synthetic private fixture")
                raise RuntimeError("injected partial signing failure")

            with patch.object(signing, "ROOT", root), patch.object(signing, "OUT", out), patch.object(signing.packages, "WORK", work), \
                    patch.object(signing.packages, "image_path", return_value=app), patch.object(signing.packages, "check_host"), \
                    patch.object(signing, "source", return_value={"commit": "a" * 40}), patch.object(signing, "GitHub"), \
                    patch.object(signing, "require_approval", return_value={}), patch.object(signing, "sign_android", side_effect=fail), \
                    patch.dict(os.environ, {"GH_DIST_MODE": "candidate"}, clear=True), self.assertRaisesRegex(RuntimeError, "partial signing"):
                signing.sign("android")
            self.assertFalse(work.exists())
            self.assertFalse((out / "validation.json").exists())
            self.assertTrue(all(not path.exists() for path in private_directories))
            self.assertEqual(preserved.read_bytes(), b"preserve")

    def test_windows_credentials_use_ephemeral_storage_and_independent_timestamped_verification(self):
        script = (signing.ROOT / "scripts/release/sign_windows_distribution.ps1").read_text()
        for required in ("EphemeralKeySet", "Get-AuthenticodeSignature", "TimeStamperCertificate", "RevocationMode",
                         "1.3.6.1.5.5.7.3.3", "GH_DIST_WINDOWS_PFX_APPROVED_SHA", "ArgumentList.Add",
                         "'NotSigned'", "'verify', '/pa', '/all'", "finally", "$certificate.Dispose()"):
            self.assertIn(required, script)
        for forbidden in ("Import-PfxCertificate", "Write-Host $env", "Write-Output $env", "Start-Transcript", "Write-Error $_"):
            self.assertNotIn(forbidden, script)


if __name__ == "__main__":
    unittest.main()
