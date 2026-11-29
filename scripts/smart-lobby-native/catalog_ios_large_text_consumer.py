"""Check the installed Ghamza catalog and nearby setup at an iOS accessibility text size."""

import json
import os
from pathlib import Path
import re
import subprocess
import time
from uuid import uuid4

from agent import ClientError
from ui_sdk import LiveUI


ROOT = Path(os.environ["RUNNER_TEMP"])
PROOF = ROOT / "parlor-proof"
PIN = "fc67fd7fbd1b89953f3eccd76a2871fe3f50e157"
REPORT = {"status": "FAIL", "journeys": [], "controller_sha": PIN}


def action(ui, command, params):
    request_id = uuid4().hex
    started = time.monotonic()
    try:
        response = ui.action(command, params, request_id=request_id, timeout=55)
    except ClientError as error:
        failure = {"command": command, "request_id": request_id, "code": error.code,
                   "seconds": round(time.monotonic() - started, 2)}
        if error.code == "action_outcome_unknown":
            try:
                ledger = ui.action_status(request_id)
                failure["ledger"] = {key: ledger[key] for key in ("state", "status", "ok") if key in ledger}
                if isinstance(ledger.get("error"), dict):
                    failure["ledger"]["error_code"] = ledger["error"].get("code")
            except ClientError as lookup:
                failure["ledger_error_code"] = lookup.code
        REPORT["action_failure"] = failure
        raise
    if not response["ok"]:
        raise RuntimeError(f"{command}: {response['error']['code']}")
    return response["result"]


def snapshot(ui):
    return action(ui, "tree.snapshot", {"format": "compact", "force_refresh": True, "limit": 300})


def labels(node):
    for key in ("label", "value", "name", "text"):
        value = (node.get(key) or "").translate(dict.fromkeys(range(0x2066, 0x206A))).strip()
        yield value
        yield from re.split(r", | · ", value)


def find(ui, pattern, *, click=False, scrolls=0):
    for attempt in range(scrolls + 10):
        view = snapshot(ui)
        for node in view["nodes"]:
            if not any(re.fullmatch(pattern, name, re.I) for name in labels(node)):
                continue
            if not click:
                return node
            if node.get("pinned_ref") and not {"disabled", "occluded"}.intersection(node.get("states", [])):
                action(ui, "element.click", {"ref": node["pinned_ref"], "settle": "fast", "return_diff": True})
                return node
        if attempt < scrolls:
            action(ui, "element.scroll", {"selector": {"role": "scrollarea"}, "direction": "down",
                                          "distance": 0.45, "settle": "fast"})
    (PROOF / "last-observation.txt").write_text(view["text"])
    raise AssertionError(f"Expected visible UI: {pattern}")


def check_game(ui, language, nearby, game, host, join):
    row = {"language": language, "steps": []}
    REPORT["journeys"].append(row)
    find(ui, nearby, click=True, scrolls=8)
    row["steps"].append("nearby_filter")
    find(ui, game, click=True, scrolls=8)
    row["steps"].append("ghamza_setup")
    find(ui, host, scrolls=8)
    find(ui, join, scrolls=5)
    row["steps"].append("host_and_join_visible")
    (PROOF / f"{language}-ghamza-setup.png").write_bytes(ui.screenshot())


def apply_category(ui, scale, category, *, restart=False):
    applied = action(ui, "device.configure", {"font_scale": scale})
    device = (ROOT / "parlor-devices").read_text().strip()
    readback = subprocess.check_output(
        ["xcrun", "simctl", "ui", device, "content_size"], text=True, timeout=20,
    ).strip()
    assert category in readback.lower(), readback
    (PROOF / f"content-size-{category}.txt").write_text(readback + "\n")
    if restart:
        action(ui, "app.restart", {"id": os.environ["APP_ID"]})
        find(ui, r"Open the game library\.|Game library")
    return applied


def run(ui):
    assert ui.identify()["target"] == "ios"
    REPORT["driver"] = action(ui, "device.info", {})["driver"]
    REPORT["baseline_configured"] = apply_category(ui, 1.0, "medium")
    check_game(ui, "en", "Nearby", "Ghamza|Open Ghamza", "Host a room", "Join with a code|Join a room")
    REPORT["baseline"] = REPORT["journeys"].pop()
    (PROOF / "en-ghamza-setup.png").rename(PROOF / "en-ghamza-medium.png")
    category = "accessibility-extra-large"
    REPORT["live_configured"] = apply_category(ui, 2.0, category)
    find(ui, "Host a room")
    find(ui, "Join with a code|Join a room")
    (PROOF / "en-ghamza-live-change.png").write_bytes(ui.screenshot())
    REPORT["configured"] = apply_category(ui, 2.0, category, restart=True)
    REPORT["content_size"] = category
    check_game(ui, "en", "Nearby", "Ghamza|Open Ghamza", "Host a room", "Join with a code|Join a room")
    REPORT["status"] = "PASS"


def main():
    pin = subprocess.check_output(["git", "-C", os.environ["LAN_UI_DIR"], "rev-parse", "HEAD"], text=True).strip()
    assert pin == PIN
    deadline = time.monotonic() + 240
    while time.monotonic() < deadline:
        profiles = list(ROOT.glob("ui-session-*/connection.json"))
        if len(profiles) == 1:
            break
        time.sleep(0.4)
    else:
        raise TimeoutError("Runner-local controller was never published")
    ui = LiveUI.open(profiles[0], ROOT / "uita-consumer.token")
    try:
        run(ui)
    finally:
        ui.close_session()


try:
    main()
except Exception as error:
    REPORT["failure"] = str(error)
    raise
finally:
    (PROOF / "consumer-result.json").write_text(json.dumps(REPORT, indent=2) + "\n")
