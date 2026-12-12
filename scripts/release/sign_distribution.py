#!/usr/bin/env python3
"""Protected, validation-only distribution signing. No Store or Release upload."""
from __future__ import annotations

import argparse
import base64
from contextlib import contextmanager
import os
from pathlib import Path
import plistlib
import re
import shutil
import signal
import sys
import tempfile

from scripts.release import desktop_package as packages
from scripts.release import macos_desktop_linux as macos
from scripts.release.distribution_image import inventory_digest
from scripts.release.github_distribution import (
    GitHub, OUT, ROOT, PLATFORMS, SIGNING_ENVIRONMENTS, canonical, digest, filename, load,
    require, require_approval, run, source, version,
)



def secret(name: str) -> str:
    value = os.environ.get(name, "")
    require(bool(value) and len(value) <= 16 * 1024 * 1024, f"Required protected signing secret is missing: {name}")
    return value


def decode_secret(name: str, path: Path) -> None:
    try:
        data = base64.b64decode(secret(name), validate=True)
    except ValueError:
        raise RuntimeError("Signing material is not valid base64") from None
    require(0 < len(data) <= 10 * 1024 * 1024 and not path.exists(), "Invalid private signing material")
    with path.open("xb") as stream:
        os.chmod(path, 0o600)
        stream.write(data)


def certificate_pin() -> str:
    value = os.environ.get("GH_DIST_CERT_SHA256", "")
    require(re.fullmatch(r"[0-9a-f]{64}", value) is not None, "Protected expected signing certificate pin is missing")
    return value


def verify_android(path: Path, pin: str) -> None:
    packages.inspect_apk(path)
    text = run([packages.android_tool("apksigner"), "verify", "--verbose", "--print-certs", "--Werr", str(path)])
    pins = re.findall(r"^Signer #[0-9]+ certificate SHA-256 digest: ([0-9a-f]+)$", text, re.M)
    require(pins == [pin], "APK signer differs from the approved certificate")
    require("Verified using v2 scheme (APK Signature Scheme v2): true" in text
            and "Verified using v3 scheme (APK Signature Scheme v3): true" in text, "APK requires v2 and v3 signatures")
    require("Android Debug" not in text and "AndroidDebugKey" not in text, "Debug signing is forbidden")
    run([packages.android_tool("zipalign"), "-c", "-P", "16", "4", str(path)])


def sign_android(path: Path, temporary: Path) -> dict:
    pin = certificate_pin()
    key = temporary / "signing.keystore"
    decode_secret("GH_DIST_ANDROID_KEYSTORE_BASE64", key)
    alias = secret("GH_DIST_ANDROID_KEY_ALIAS")
    require(re.fullmatch(r"[A-Za-z0-9_.-]{1,128}", alias) is not None and alias.lower() != "androiddebugkey", "Invalid release-key alias")
    secret("GH_DIST_ANDROID_KEYSTORE_PASSWORD")
    secret("GH_DIST_ANDROID_KEY_PASSWORD")
    cert = temporary / "certificate.der"
    run([packages.java_tool("keytool"), "-exportcert", "-keystore", str(key), "-alias", alias,
         "-storepass:env", "GH_DIST_ANDROID_KEYSTORE_PASSWORD", "-file", str(cert)])
    require(digest(cert) == pin, "Android key does not match the protected public certificate pin")
    run(["openssl", "x509", "-inform", "DER", "-in", str(cert), "-checkend", "2592000", "-noout"])
    aligned = temporary / "aligned.apk"
    signed = temporary / "signed.apk"
    run([packages.android_tool("zipalign"), "-P", "16", "4", str(path), str(aligned)])
    run([packages.android_tool("apksigner"), "sign", "--ks", str(key), "--ks-key-alias", alias,
         "--ks-pass", "env:GH_DIST_ANDROID_KEYSTORE_PASSWORD", "--key-pass", "env:GH_DIST_ANDROID_KEY_PASSWORD",
         "--v1-signing-enabled", "true", "--v2-signing-enabled", "true", "--v3-signing-enabled", "true",
         "--v4-signing-enabled", "false", "--out", str(signed), str(aligned)])
    verify_android(signed, pin)
    shutil.copyfile(signed, path)
    verify_android(path, pin)
    return {"signing": "android-apk", "certificate_sha256": pin}


def mac_identity(temporary: Path) -> tuple[Path, Path, str, str]:
    """Decode and check the Developer ID PKCS#12 before any code is signed.

    The password and PKCS#12 exist only as 0600 files below this job's private temporary
    directory; rcodesign reads them from there (no macOS keychain exists on Linux).
    """
    pin = certificate_pin()
    team = os.environ.get("GH_DIST_MACOS_TEAM_ID", "")
    require(re.fullmatch(r"[A-Z0-9]{10}", team) is not None, "Invalid Developer ID team")
    p12 = temporary / "publisher.p12"
    decode_secret("GH_DIST_MACOS_CERTIFICATE_BASE64", p12)
    password = temporary / "publisher.password"
    with password.open("x", encoding="utf-8") as stream:
        os.chmod(password, 0o600)
        stream.write(secret("GH_DIST_MACOS_CERTIFICATE_PASSWORD") + "\n")
    pem, der = temporary / "publisher.pem", temporary / "publisher.der"
    key, public = temporary / "publisher.key", temporary / "publisher.pub"
    run(["openssl", "pkcs12", "-in", str(p12), "-clcerts", "-nokeys", "-passin", f"file:{password}", "-out", str(pem)])
    require(pem.read_text().count("-----BEGIN CERTIFICATE-----") == 1, "Expected one Developer ID leaf certificate")
    run(["openssl", "x509", "-in", str(pem), "-outform", "DER", "-out", str(der)])
    require(digest(der) == pin, "Developer ID certificate differs from the protected pin")
    run(["openssl", "x509", "-in", str(pem), "-checkend", "2592000", "-noout"])
    description = run(["openssl", "x509", "-in", str(pem), "-subject", "-nameopt", "RFC2253", "-text", "-noout"])
    require(f"OU={team}," in description and "CN=Developer ID Application:" in description
            and "1.2.840.113635.100.6.1.13" in description,
            "Certificate is not the approved team's Developer ID Application identity")
    try:
        run(["openssl", "pkcs12", "-in", str(p12), "-nocerts", "-nodes", "-passin", f"file:{password}", "-out", str(key)])
        os.chmod(key, 0o600)
        private_public = run(["openssl", "pkey", "-in", str(key), "-pubout"])
        run(["openssl", "x509", "-in", str(pem), "-pubkey", "-noout", "-out", str(public)])
        require(private_public.strip() == public.read_text().strip(), "Developer ID certificate has no matching private key")
    finally:
        key.unlink(missing_ok=True)
    return p12, password, pin, team


def sign_mac(platform: str, temporary: Path) -> dict:
    image = packages.image_path(platform)
    p12, password, pin, team = mac_identity(temporary)
    entitlements = temporary / "jvm-entitlements.plist"
    entitlements.write_bytes(plistlib.dumps(macos.JVM_ENTITLEMENTS))
    # Developer ID + hardened runtime + secure timestamp on every Mach-O; JVM entitlements on the launcher.
    macos.sign_developer_id(image, platform, p12, password, entitlements)
    password.unlink()
    p12.unlink()
    macos.verify_app(image, platform, signer=pin, team=team, hardened=True)
    key = temporary / "notary.p8"
    decode_secret("GH_DIST_APPLE_API_KEY_BASE64", key)
    key_id, issuer = secret("GH_DIST_APPLE_API_KEY_ID"), secret("GH_DIST_APPLE_API_ISSUER_ID")
    require(re.fullmatch(r"[A-Z0-9]{10}", key_id) is not None and
            re.fullmatch(r"[0-9a-fA-F-]{36}", issuer) is not None, "Invalid notarization credential identifiers")
    unified = temporary / "notary.json"
    macos.encode_api_key(platform, issuer, key_id, key, unified)
    key.unlink()
    # Exits non-zero unless the notary service returns Accepted; staples the ticket into the app.
    macos.notarize_and_staple(image, platform, unified)
    unified.unlink()
    macos.verify_app(image, platform, signer=pin, team=team, hardened=True, stapled=True)
    final = packages.package(platform)
    packages.inspect_installer(platform, final, lambda app: macos.verify_app(
        app, platform, signer=pin, team=team, hardened=True, stapled=True))
    return {"signing": "developer-id-notarized", "certificate_sha256": pin, "team_id": team,
            "notarization": "Accepted", "stapled": True, "nested_signatures": True}


def sign_windows(temporary: Path) -> dict:
    require(os.environ.get("GH_DIST_WINDOWS_PFX_APPROVED_SHA") == os.environ.get("GITHUB_SHA"),
            "An exportable Windows PFX needs explicit source-bound owner authorization")
    decode_secret("GH_DIST_WINDOWS_PFX_BASE64", temporary / "publisher.pfx")
    secret("GH_DIST_WINDOWS_PFX_PASSWORD")
    pin = certificate_pin()
    env = {**os.environ, "GH_DIST_PRIVATE_DIRECTORY": str(temporary)}
    script = ROOT / "scripts/release/sign_windows_distribution.ps1"
    run(["pwsh", "-NoProfile", "-NonInteractive", "-File", str(script), "-Operation", "SignImage"], timeout=1800, env=env)
    final = packages.package("windows-x64")
    run(["pwsh", "-NoProfile", "-NonInteractive", "-File", str(script), "-Operation", "SignInstaller"], timeout=300, env=env)

    def verify(image: Path):
        run(["pwsh", "-NoProfile", "-NonInteractive", "-File", str(script), "-Operation", "VerifyImage", "-Image", str(image)],
            timeout=600, env=env)
    packages.inspect_installer("windows-x64", final, verify)
    return {"signing": "authenticode-timestamped", "certificate_sha256": pin, "timestamped": True, "nested_signatures": True}


@contextmanager
def retire_on_sigterm():
    def interrupted(_signal, _frame):
        raise RuntimeError("Signing interrupted; retiring private material")
    previous = signal.signal(signal.SIGTERM, interrupted)
    try:
        yield
    finally:
        signal.signal(signal.SIGTERM, previous)


@retire_on_sigterm()
def sign(platform: str) -> None:
    require(os.environ.get("GH_DIST_MODE") == "candidate", "Signing is validation-only candidate work, never rehearsal/publication")
    packages.check_host(platform)
    acceptance = require_approval(GitHub(), SIGNING_ENVIRONMENTS[platform], source())
    final = packages.WORK / filename(platform, version())
    before = load(OUT / "validation.json")
    require(before.get("signing") == "unsigned-rehearsal" and before.get("artifact_sha256") == digest(final)
            and before.get("passed") is True and before.get("package_inspection") is True, "Build receipt or unsigned bytes differ")
    if platform != "android":
        require(load(OUT / "prepared-image.json")["image_sha256"] == before.get("image_sha256")
                == inventory_digest(packages.image_path(platform)), "Native image changed after its build/probe")
    (OUT / "validation.json").unlink()  # No stale passing receipt can survive a signing failure.
    try:
        with tempfile.TemporaryDirectory(prefix="parlor-private-signing-") as temporary:
            scratch = Path(temporary)
            if platform == "android":
                receipt = sign_android(final, scratch)
            elif platform.startswith("macos-"):
                receipt = sign_mac(platform, scratch)
            elif platform == "windows-x64":
                receipt = sign_windows(scratch)
            else:
                packages.inspect_installer(platform, final)
                receipt = {"signing": "checksum-and-provenance"}
        receipt.update({"passed": True, "artifact_sha256": digest(final), "package_inspection": True, "acceptance": acceptance})
        if platform != "android":
            receipt["image_sha256"] = inventory_digest(packages.image_path(platform))
        (OUT / "validation.json").write_bytes(canonical(receipt))
    except BaseException:
        cleanup_candidate(platform)
        raise


def cleanup_candidate(platform: str) -> None:
    """Only disposable outputs of this job; never an installed app, cache or user data."""
    for path in (packages.WORK, OUT / "frozen", packages.image_path(platform)):
        require(path.is_relative_to(ROOT / "build") or path.is_relative_to(ROOT / "composeApp/build/compose/binaries/main/app"),
                "Unexpected cleanup scope")
        require(not path.is_symlink(), "Refusing redirected signing cleanup")
        if path.exists():
            shutil.rmtree(path)
    (OUT / "validation.json").unlink(missing_ok=True)


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("operation", choices=["sign", "cleanup"])
    parser.add_argument("--platform", choices=list(PLATFORMS), required=True)
    args = parser.parse_args()
    if args.operation == "cleanup":
        cleanup_candidate(args.platform)
    else:
        sign(args.platform)


if __name__ == "__main__":
    try:
        main()
    except (Exception, KeyboardInterrupt) as error:
        safe = str(error) if type(error) is RuntimeError else type(error).__name__
        print(f"Distribution signing failed: {safe}", file=sys.stderr)
        raise SystemExit(2)
