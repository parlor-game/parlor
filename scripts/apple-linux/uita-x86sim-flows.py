#!/usr/bin/env python3
"""Drive the installed Parlor iOS Simulator app in x86sim through ui-test-actions on Ubuntu.

Usage: uita-x86sim-flows.py WORK_DIR TOKEN_FILE EVIDENCE_DIR

The ui-test-actions session (ios-backend x86sim, transport local) writes
WORK_DIR/ui-session-*/connection.json. This agent attaches to it with the
runner-local bearer in TOKEN_FILE and reuses the installed-suite helpers to:
  - open all six public game setups in English and Arabic, light and dark;
  - assert the localized setup heading and that no private or invitation UI is exported;
  - capture a stable, accessibility-bound PNG plus the public node list for each.
EVIDENCE_DIR/result.json records the outcome; the exit status is 0 only when it passed.
"""
import itertools
import json
from pathlib import Path
import re
import sys
import time
import traceback

SUITE_DIR = Path(__file__).resolve().parents[1] / "verification" / "installed-suite"
sys.path.insert(0, str(SUITE_DIR))

from lobbies import GAMES, ROOM_CODE, catalog  # noqa: E402
from scenarios import public_nodes, set_visual  # noqa: E402
from ui_driver import Device  # noqa: E402

BUNDLE_ID = "me.parlor.ios.debug"
BACK = r"Back|رجوع|Return to the home screen\.|العودة إلى الشاشة الرئيسية\."
SENSITIVE = re.compile(rf"\b{ROOM_CODE}\b|\S+@\S+|https?://\S+|parlor://\S+|\b(?:\d{{1,3}}\.){{3}}\d{{1,3}}\b")


def await_profile(work, seconds=900):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        profiles = list(work.glob("ui-session-*/connection.json"))
        if len(profiles) == 1:
            if json.loads(profiles[0].read_text()).get("transport") != "local":
                raise ValueError("Expected a loopback UI controller")
            return profiles[0]
        if len(profiles) > 1:
            raise ValueError("Expected exactly one local UI session")
        time.sleep(0.5)
    raise TimeoutError("Local UI controller did not start")


def sanitize(error):
    location = None
    for frame in reversed(traceback.extract_tb(error.__traceback__)):
        path = Path(frame.filename).resolve()
        if path.parent in (SUITE_DIR, Path(__file__).resolve().parent):
            location = f"{path.name}:{frame.lineno} in {frame.name}"
            break
    detail = SENSITIVE.sub("[redacted]", " ".join(str(error).split()))[:480]
    return {"failure_type": type(error).__name__, "failure_location": location, "failure_detail": detail}


def stable_capture(device):
    capture = None
    for attempt in range(3):
        capture = device.ui.screenshot(wait_stable_ms=200, bind_snapshot=True)
        if capture.get("stable") and capture.get("snapshot_id"):
            return capture
        time.sleep(0.5 * (attempt + 1))
    raise AssertionError("Public screenshot did not stabilize with native accessibility")


def public_setups(device, output, report):
    for language, theme in itertools.product(("en", "ar"), ("light", "dark")):
        set_visual(device, language, theme)
        for game in GAMES:
            catalog(device, game, language)
            public_nodes(device, game, language)
            capture = stable_capture(device)
            tree = public_nodes(device, game, language)
            target = output / "public" / language / theme / game.id
            target.mkdir(parents=True)
            (target / "setup.png").write_bytes(capture["png"])
            (target / "setup.json").write_text(json.dumps(
                {"platform": "ios", "backend": "x86sim", "language": language, "theme": theme,
                 "game": game.id, "nodes": tree}, ensure_ascii=False, indent=2) + "\n")
            report["captures"].append(str(target.relative_to(output)))
            device.press(BACK, scroll=5)
    if len(report["captures"]) != len(GAMES) * 4:
        raise AssertionError("Incomplete public setup matrix")


def main(work, token, output):
    from ui_sdk import LiveUI

    output.mkdir(parents=True, exist_ok=True)
    report = {"status": "failed", "platform": "ios", "backend": "x86sim", "text_size": "default",
              "captures": []}
    ui = None
    try:
        ui = LiveUI.open(await_profile(work), token, timeout=38)
        identity = ui.identify()
        if identity["target"] != "ios":
            raise ValueError("Unexpected controller target")
        device = Device(ui, "ios", BUNDLE_ID, "TestSeat1", None)
        report["capabilities"] = device.action("device.info").get("capabilities")
        device.ready()
        public_setups(device, output, report)
        report["status"] = "passed"
    except Exception as error:  # noqa: BLE001 - every failure is reported, sanitized, in result.json
        report.update(sanitize(error))
        where = f" at {report['failure_location']}" if report["failure_location"] else ""
        print(f"UI flows failed ({report['failure_type']}{where}): {report['failure_detail']}", file=sys.stderr)
    finally:
        (output / "result.json").write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n")
        if ui is not None:
            try:
                ui.close_session()
            except Exception:  # noqa: BLE001 - closing is best effort; the hold step also times out
                pass
    return 0 if report["status"] == "passed" else 1


if __name__ == "__main__":
    if len(sys.argv) != 4:
        sys.exit(__doc__.split("\n\n")[1])
    sys.exit(main(Path(sys.argv[1]), Path(sys.argv[2]), Path(sys.argv[3])))
