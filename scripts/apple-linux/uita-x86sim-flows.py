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
SPRINGBOARD = "com.apple.springboard"
MAX_SCROLL_RECORDS = 4000


class X86simDevice(Device):
    """The installed-suite device, made ready only through capabilities x86sim advertises.

    The x86sim backend rejects app.wait_ready with 422 unsupported_command
    (ui-test-actions/ui-test-actions#124), so readiness is the same observation done
    by hand: a running process, then the app in front with visible accessibility nodes.
    """

    def ready(self, timeout=180):
        from agent import ClientError

        deadline = time.monotonic() + timeout
        last = {}
        while time.monotonic() < deadline:
            try:
                status = self.action("app.status", id=self.app_id)
                last = {"running": status.get("running"), "lifecycle": status.get("lifecycle")}
                if status.get("running"):
                    snapshot = self.tree("full", scope="active")
                    front = snapshot.get("foreground_app")
                    performance = snapshot.get("performance") or {}
                    visible = sum(1 for node in snapshot.get("nodes") or []
                                  if node.get("owner_app") == self.app_id and node.get("visible", False))
                    last.update(front=front, visible_nodes=visible,
                                incomplete=bool(performance.get("x86sim_foreground_incomplete")))
                    if front in (None, self.app_id) and visible and not last["incomplete"]:
                        self.ui.screenshot()  # Establishes the capture geometry used by swipes.
                        return
                    if front == SPRINGBOARD and not last["incomplete"]:
                        self.action("app.foreground", id=self.app_id, wait_ready=True, timeout_ms=30000)
            except ClientError as error:
                if not (error.retryable or getattr(error, "status", None) in (500, 502, 503, 504)
                        or error.code in ("app_not_running", "app_transition_timeout")):
                    raise
            time.sleep(0.5)
        raise TimeoutError(f"{self.name}: app accessibility tree did not become ready ({json.dumps(last)})")

    def tree(self, format="compact", *, limit=450, **options):
        # The active scope excludes the stale tree of a covered app; x86sim reads can be briefly busy.
        options.setdefault("scope", "active")
        deadline = time.monotonic() + 30
        while True:
            try:
                return super().tree(format, limit=limit, **options)
            except Exception as error:  # noqa: BLE001 - only transient read failures are retried
                if (getattr(error, "status", None) not in (500, 502, 503, 504)
                        and getattr(error, "code", None) not in ("timeout", "transport_error", "device_busy")
                        or time.monotonic() >= deadline):
                    raise
                time.sleep(0.5)

    def scroll(self, direction):
        # Longer, slower drags and a 450 ms settle, as the ios-linux Parlor qualification uses on x86sim:
        # the installed-suite 22-56% band leaves Compose verticalScroll in place under Lavapipe.
        if direction in {"left", "right"}:
            return super().scroll(direction)
        before = self._scroll_signature()
        self._swipe(direction)
        shift = self._shift(before, self._scroll_signature())
        retried = shift is not None and shift <= 2
        if retried:
            # x86sim intermittently delivers a swipe that Compose does not scroll; one more drag
            # on the other band separates that from a list that is already at its edge.
            self._swipe(direction)
            shift = self._shift(before, self._scroll_signature())
        self._record_scroll(direction, shift is None or shift > 2, retried, shift)

    @staticmethod
    def _shift(before, after):
        """Largest vertical move of a control present, once, both before and after a swipe.

        Comparing whole signatures counts the rotating home hero carousel as scrolling. None means
        no control survived the swipe (the screen was replaced), which also counts as moved.
        """
        def positions(signature):
            counts, ys = {}, {}
            for label, y in signature:
                if label and y is not None:
                    counts[label] = counts.get(label, 0) + 1
                    ys[label] = y
            return {label: y for label, y in ys.items() if counts[label] == 1}

        first, second = positions(before), positions(after)
        shared = first.keys() & second.keys()
        if not shared:
            return None
        return max(abs(second[label] - first[label]) for label in shared)

    def _swipe(self, direction):
        view = self._viewport()
        x = int(view["width"] * 0.5)
        phase = getattr(self, "_scroll_phase", 0)
        self._scroll_phase = phase + 1
        top_frac, bottom_frac = (0.20, 0.68) if phase % 2 == 0 else (0.26, 0.74)
        top, bottom = int(view["height"] * top_frac), int(view["height"] * bottom_frac)
        start, end = (bottom, top) if direction == "down" else (top, bottom)
        self.action("pointer.swipe", x=x, y=start, end_x=x, end_y=end, duration_ms=650, settle=self._settle())
        time.sleep(0.45)

    def _record_scroll(self, direction, moved, retried, shift):
        # Bounded, label-free diagnostics: whether each vertical swipe moved the active screen, and by
        # how many points (null when the screen was replaced).
        log = getattr(self, "scroll_log", None)
        if log is not None and len(log) < MAX_SCROLL_RECORDS:
            log.append({"at": round(time.monotonic(), 2), "direction": direction,
                        "moved": moved, "retried": retried, "shift": shift})


def await_profile(work, seconds=900):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        profiles = list(work.glob("ui-session-*/connection.json"))
        if len(profiles) == 1:
            try:
                profile = json.loads(profiles[0].read_text())
            except (json.JSONDecodeError, OSError):
                time.sleep(0.25)
                continue
            if profile.get("transport") != "local":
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
    scroll_log = []
    try:
        ui = LiveUI.open(await_profile(work), token, timeout=38)
        identity = ui.identify()
        if identity["target"] != "ios":
            raise ValueError("Unexpected controller target")
        device = X86simDevice(ui, "ios", BUNDLE_ID, "TestSeat1", None)
        device.scroll_log = scroll_log
        report["capabilities"] = device.action("device.info").get("capabilities")
        device.ready()
        public_setups(device, output, report)
        report["status"] = "passed"
    except Exception as error:  # noqa: BLE001 - every failure is reported, sanitized, in result.json
        report.update(sanitize(error))
        if ui is not None:
            try:  # Only public catalog and setup screens are visited, so the frame holds no secrets.
                (output / "failure.png").write_bytes(ui.screenshot(wait_stable_ms=200)["png"])
            except Exception:  # noqa: BLE001 - the failure report must not depend on a last frame
                pass
        where = f" at {report['failure_location']}" if report["failure_location"] else ""
        print(f"UI flows failed ({report['failure_type']}{where}): {report['failure_detail']}", file=sys.stderr)
    finally:
        moved = sum(1 for item in scroll_log if item["moved"])
        report["scrolls"] = {"vertical": len(scroll_log), "moved": moved,
                             "retried": sum(1 for item in scroll_log if item["retried"]),
                             "unmoved_after_retry": len(scroll_log) - moved}
        (output / "scroll-log.json").write_text(json.dumps(scroll_log) + "\n")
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
