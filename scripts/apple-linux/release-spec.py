#!/usr/bin/env python3
"""Derive Parlor's Release xtool spec from the pinned option-a Debug overlay spec.

Usage: release-spec.py OVERLAY_XTOOL_YML OUT_XTOOL_YML

The overlay pins the Debug identity (me.parlor.ios.debug, "Parlor Debug"). The Release
wrapper must ship the store identity the Xcode project produces for its Release
configuration: bundle me.parlor.ios, display name from Info.plist/InfoPlist.strings and
the version pair from config/parlor-version.xcconfig. Every Gradle invocation is a
--no-daemon JVM so the compile JVM exits before the optimized link JVM starts.
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

import yaml

STORE_BUNDLE = "me.parlor.ios"
TEAM_PREFIX = "PRLR000000."


def versions(root: Path) -> tuple[str, str]:
    text = (root / "config/parlor-version.xcconfig").read_text(encoding="utf-8")
    found = {}
    for name in ("PARLOR_VERSION_NAME", "PARLOR_BUILD_NUMBER"):
        values = re.findall(r"(?m)^" + name + r"\s*=\s*(\S+)\s*$", text)
        if len(values) != 1:
            raise SystemExit(f"expected exactly one {name} assignment")
        found[name] = values[0]
    return found["PARLOR_VERSION_NAME"], found["PARLOR_BUILD_NUMBER"]


def derive(spec: dict, version: str, build: str) -> dict:
    if spec.get("version") != 2 or spec.get("bundleID") != STORE_BUNDLE + ".debug":
        raise SystemExit("unexpected overlay spec identity")
    host = spec["host"]
    spec["bundleID"] = STORE_BUNDLE
    host["marketingVersion"] = version
    host["buildVersion"] = build
    # Release display name comes from Info.plist ($(APP_DISPLAY_NAME) = Parlor) and the
    # committed en/ar InfoPlist.strings, exactly as the Xcode Release configuration.
    host["infoOverrides"] = {"CFBundleDisplayName": "Parlor"}
    host.pop("stringsOverrides", None)
    host["simulatorEntitlementsOverrides"] = {
        "application-identifier": TEAM_PREFIX + STORE_BUNDLE,
        "keychain-access-groups": [TEAM_PREFIX + STORE_BUNDLE],
    }
    framework, = spec["frameworks"]
    if framework.get("bundleID") != STORE_BUNDLE + ".debug.ComposeApp":
        raise SystemExit("unexpected overlay framework identity")
    framework["bundleID"] = STORE_BUNDLE + ".ComposeApp"
    for key in ("preLinkGradleArgs", "linkGradleArgs"):
        arguments = list(framework.get(key) or [])
        if "--no-daemon" not in arguments:
            arguments.insert(0, "--no-daemon")
        framework[key] = arguments
    return spec


def main() -> int:
    source, out = map(Path, sys.argv[1:3])
    spec = yaml.safe_load(source.read_bytes())
    version, build = versions(Path.cwd())
    Path(out).write_text(yaml.safe_dump(derive(spec, version, build), sort_keys=False), encoding="utf-8")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
