#!/usr/bin/env python3
"""Restore the committed dependency-verification metadata after a kotlin-linux-apple build.

The pinned overlay builds the Kotlin/Native compiler jars from source on the runner and, for the
disposable checkout only, adds `also-trust` digests for exactly two of them
(org.jetbrains.kotlin:kotlin-native-utils and kotlin-compiler-embeddable, KOTLIN_VERSION) to
gradle/verification-metadata.xml. Verification lanes must end on the exact committed source, so
this tool proves the rewrite added nothing but those `also-trust` entries and then restores the
committed bytes. Any other difference fails closed and the file is left as found for review.

Usage: overlay-restore.py   (run from the checkout root; prints a one-line JSON summary)
"""
from __future__ import annotations

import json
import os
import subprocess
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

PATH = "gradle/verification-metadata.xml"
TRUSTED = {"kotlin-native-utils", "kotlin-compiler-embeddable"}


def committed() -> bytes:
    return subprocess.run(["git", "show", "HEAD:" + PATH], check=True, stdout=subprocess.PIPE).stdout


def strip_overlay(root: ET.Element, version: str) -> list[str]:
    namespace = root.tag.partition("}")[0] + "}"
    added = []
    for component in root.iter(namespace + "component"):
        if (component.get("group") != "org.jetbrains.kotlin" or component.get("name") not in TRUSTED or
                component.get("version") != version):
            continue
        for artifact in component.findall(namespace + "artifact"):
            if artifact.get("name") != f"{component.get('name')}-{version}.jar":
                continue
            for digest in artifact.findall(namespace + "sha256"):
                for extra in digest.findall(namespace + "also-trust"):
                    value = extra.get("value", "")
                    if set(extra.attrib) != {"value"} or len(value) != 64 or value.strip("0123456789abcdef"):
                        raise SystemExit("unexpected also-trust entry shape")
                    added.append(component.get("name") + ":" + value)
                    digest.remove(extra)
    return added


def canonical(root: ET.Element) -> str:
    return ET.canonicalize(ET.tostring(root, encoding="unicode"), strip_text=True)


def main() -> int:
    version = os.environ.get("KOTLIN_VERSION", "2.4.10")
    path = Path(PATH)
    original = committed()
    current = path.read_bytes()
    if current == original:
        print(json.dumps({"file": PATH, "result": "UNCHANGED"}))
        return 0
    rewritten = ET.fromstring(current)
    added = strip_overlay(rewritten, version)
    if canonical(rewritten) != canonical(ET.fromstring(original)) or not added:
        print(json.dumps({"file": PATH, "result": "FAIL", "reason": "differs beyond overlay also-trust"}))
        return 1
    path.write_bytes(original)
    subprocess.run(["git", "diff", "--quiet", "--", PATH], check=True)
    print(json.dumps({"file": PATH, "result": "RESTORED", "overlay_also_trust": sorted(added)}))
    return 0


if __name__ == "__main__":
    sys.exit(main())
