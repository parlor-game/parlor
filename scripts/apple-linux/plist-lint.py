#!/usr/bin/env python3
"""Strictly parse property lists on Linux (the plutil -lint replacement for ubuntu-24.04 lanes).

Usage: plist-lint.py FILE...
Each file must be a well-formed XML or binary property list whose root is a dictionary.
"""
import plistlib
import sys


def main(paths: list[str]) -> int:
    if not paths:
        print("usage: plist-lint.py FILE...", file=sys.stderr)
        return 2
    for path in paths:
        with open(path, "rb") as stream:
            value = plistlib.load(stream)
        if not isinstance(value, dict):
            raise SystemExit(f"{path}: root is not a dictionary")
        print(f"{path}: OK")
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
