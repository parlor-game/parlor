"""Exercise invitation navigation and native system UI on an exact installed Parlor package."""
import json
import os
from pathlib import Path
import re
import subprocess
import time
from urllib.parse import urlsplit
from uuid import uuid4

from agent import ClientError
from ui_sdk import LiveUI

RUNNER = Path(os.environ["RUNNER_TEMP"])
PROOF = RUNNER / "parlor-proof"
TARGET = os.environ["TARGET"]
APP = os.environ["APP_ID"]
REPORT = {"platform": TARGET, "transport": "local", "status": "FAIL", "assertions": []}


def action(ui, name, args=None, request_id=None):
    reply = ui.action(name, args or {}, request_id=request_id)
    if not reply["ok"]:
        raise RuntimeError(f"{name} returned {reply['error']['code']}")
    return reply["result"]


def observe(ui):
    started = time.monotonic()
    request_id = uuid4().hex
    params = {"format": "compact", "include_hidden": False, "force_refresh": True, "limit": 260}
    try:
        reply = ui.action("tree.snapshot", params, request_id=request_id)
    except ClientError as error:
        try:
            ledger = ui.action_status(request_id)
            state = ledger.get("state")
        except ClientError:
            state = "unavailable"
        REPORT["observation_failure"] = {
            "http_status": error.status, "code": (error.payload or {}).get("error", {}).get("code"),
            "ledger_state": state, "duration_ms": round((time.monotonic() - started) * 1000),
        }
        raise
    if not reply["ok"]:
        raise RuntimeError(f"Compact snapshot returned {reply['error']['code']}")
    if "first_snapshot_ms" not in REPORT:
        REPORT["first_snapshot_ms"] = round((time.monotonic() - started) * 1000)
        REPORT["first_snapshot_stages_ms"] = reply["result"].get("performance", {}).get("stages_ms", {})
    return reply["result"]["nodes"]


def matching(nodes, pattern):
    for node in nodes:
        if not node.get("pinned_ref") or {"disabled", "occluded"}.intersection(node.get("states", [])):
            continue
        for key in ("label", "value"):
            label = (node.get(key) or "").translate(dict.fromkeys(range(0x2066, 0x206A))).strip()
            if any(re.fullmatch(pattern, variant, re.I) for variant in (label, label.rsplit(", ", 1)[-1])):
                return node
    return None


def await_control(ui, pattern, seconds=20, scroll=False):
    viewport = action(ui, "device.info")["viewport"] if scroll else None
    until = time.monotonic() + seconds
    while time.monotonic() < until:
        if control := matching(observe(ui), pattern):
            return control
        if viewport:
            x = round(viewport["width"] * 0.47)
            height = viewport["height"]
            action(ui, "pointer.drag", {"x": x, "end_x": x, "y": round(height * .75),
                                       "end_y": round(height * .49), "duration_ms": 360, "settle": "fast"})
        else:
            time.sleep(0.25)
    raise AssertionError(f"Expected visible control {pattern}")


def press(ui, pattern, scroll=False):
    control = await_control(ui, pattern, scroll=scroll)
    return action(ui, "element.click", {"ref": control["pinned_ref"], "settle": "fast"})


def create_party(ui):
    started = time.monotonic()
    press(ui, "Party room|Open Party room", scroll=True)
    REPORT["first_navigation_ms"] = round((time.monotonic() - started) * 1000)
    nodes = observe(ui)
    if matching(nodes, "Continue|Continue and retry the real local-network operation\\.?"):
        press(ui, "Continue|Continue and retry the real local-network operation\\.?")
    press(ui, "Your player name")
    action(ui, "text.insert", {"text": "HostQA", "settle": "fast"})
    action(ui, "keyboard.dismiss")
    press(ui, "Last Light", scroll=True)
    press(ui, "Create party", scroll=True)
    if TARGET == "ios":
        dialog = action(ui, "alert.present")
        if dialog.get("present") and any(button["label"] == "Allow" for button in dialog.get("buttons", [])):
            action(ui, "alert.accept", {"label": "Allow"})


def verify_navigation(ui):
    for control, destination in (("Invite players", "Back to party"), ("Back to party", "Invite players")) * 2:
        reference = await_control(ui, control, scroll=True)["pinned_ref"]
        started = time.monotonic()
        request_id = uuid4().hex
        reply = action(ui, "element.click", {"ref": reference, "settle": "fast", "return_diff": True}, request_id)
        elapsed_ms = round((time.monotonic() - started) * 1000, 1)
        assert isinstance(reply.get("diff"), dict), "Navigation returned no incremental diff"
        assert not reply.get("post_action_errors"), "Successful navigation returned a post-action error"
        ledger = ui.action_status(request_id)
        assert ledger["state"] == "succeeded" and ledger["ok"] is True
        await_control(ui, destination, scroll=True)
        REPORT["assertions"].append({"control": control, "destination": destination, "elapsed_ms": elapsed_ms,
                                     "diff": True, "ledger": ledger["state"]})


def verify_share_sheet(ui):
    press(ui, "Invite players", scroll=True)
    press(ui, "Share invitation", scroll=True)
    deadline = time.monotonic() + 30
    while time.monotonic() < deadline:
        windows = action(ui, "ui.windows")["windows"]
        remote = [window for window in windows if window.get("modal") and window.get("is_remote")]
        if remote:
            break
        time.sleep(0.25)
    else:
        raise AssertionError("The native Share Sheet did not appear as an actionable remote modal")
    view = ui.inspect(format="compact", scope="all", force_refresh=True, include_hidden=False, limit=300)
    if not view["ok"]:
        raise RuntimeError(f"Share Sheet snapshot returned {view['error']['code']}")
    assert matching(view["result"]["nodes"], "Copy|Close|Dismiss|Cancel|Save to Files"), "Missing visible Share Sheet control"
    dialog = action(ui, "alert.present")
    assert dialog.get("present"), "alert.present did not detect the native Share Sheet"
    assert action(ui, "alert.dismiss").get("dismissed"), "The Share Sheet remained after semantic dismissal"
    await_control(ui, "Share invitation")
    REPORT["assertions"].append({"remote_modal_count": len(remote), "native_share_controls": True,
                                 "closed_semantically": True, "returned_to_invitation": True})
    press(ui, "Back to party", scroll=True)
    current = action(ui, "app.status", {"id": APP})["pid"]
    action(ui, "app.restart", {"id": APP})
    ready = ui.wait_ready(APP, timeout_ms=30000, require_tree=True)
    assert ready["ok"] and ready["result"]["ready"]
    restarted = action(ui, "app.status", {"id": APP})["pid"]
    assert current and restarted and current != restarted
    press(ui, "Party room|Open Party room", scroll=True)
    press(ui, "Restore hosted party")
    await_control(ui, "Invite players", scroll=True)
    REPORT["assertions"].append({"initial_pid": current, "new_pid": restarted, "hosted_party_restored": True})


def session_file():
    deadline = time.monotonic() + 300
    while time.monotonic() < deadline:
        files = list(RUNNER.glob("ui-session-*/connection.json"))
        if len(files) == 1:
            return files[0]
        time.sleep(0.25)
    raise TimeoutError("No runner-local UI session was published")


def main():
    ui_commit = subprocess.check_output(["git", "-C", os.environ["LAN_UI_DIR"], "rev-parse", "HEAD"], text=True).strip()
    assert ui_commit == "adf005cbd7adb3c150e1eaa326b145e4aa85d939"
    REPORT["controller_sha"] = ui_commit
    path = session_file()
    connection = json.loads(path.read_text())
    url = urlsplit(connection["url"])
    assert connection["transport"] == "local" and url.hostname in ("127.0.0.1", "localhost", "::1")
    ui = LiveUI.open(path, RUNNER / "uita-consumer.token")
    try:
        assert ui.identify()["target"] == TARGET
        info = action(ui, "device.info")
        REPORT["driver"] = info["driver"]
        app = action(ui, "app.status", {"id": APP})
        REPORT["initial_app"] = {key: app.get(key) for key in ("running", "state", "foreground")}
        assert app["running"]
        create_party(ui)
        if TARGET == "android":
            verify_navigation(ui)
        else:
            verify_share_sheet(ui)
        REPORT["status"] = "PASS"
    finally:
        ui.close_session()


try:
    main()
except Exception as failure:
    if isinstance(failure, (AssertionError, RuntimeError, TimeoutError)):
        REPORT["error"] = str(failure)
    else:
        REPORT["error"] = type(failure).__name__
    raise
finally:
    (PROOF / "consumer-result.json").write_text(json.dumps(REPORT, indent=2) + "\n")
