#!/usr/bin/env python3
"""CLI wrapper for scripts.ci.apple_xcuitest_shards."""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[2]))
from scripts.ci.apple_xcuitest_shards import main  # noqa: E402

if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except RuntimeError as error:
        print(f"xcuitest-shards: FAIL: {error}", file=sys.stderr)
        raise SystemExit(2)
