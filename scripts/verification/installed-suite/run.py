"""Drive one exact installation or one distributed native roster."""

import asyncio
from contextlib import suppress
import hashlib
import json
import os
from pathlib import Path
import re
import secrets
import subprocess
import sys
import time
import traceback
from types import SimpleNamespace

from audit_extras import (
    audit_whodunit_multiplayer_pause,
    capture_lobby_settings,
    capture_phase,
    mobile_interop_audit_suite,
    pass_and_play_audit_suite,
    save_audit_screenshot,
)
from control import RemoteUI, request_parts, worker
from lobbies import BY_ID, GAMES, ROOM_CODE, open_host
from packages import APP_IDS, UITA_SHA, check_installed, command, revision
from plan import INTEROP_AUDIT, PASS_AND_PLAY_AUDIT, PRESETS, SOCIAL, UX, VISUAL
from scenarios import (
    UNSUPPORTED_PRESETS, assert_preset, delete_preset, party_match, play, recover,
    saved_preset_after_restart, standalone, visual,
)
from social import social_suite
from ui_driver import Device
from visual_review import visual_review

ROOT = Path(__file__).resolve().parents[3]
FONT = {"android": {"default": "1.0", "large": "2.0"},
        "ios": {"default": "large", "large": "accessibility-extra-large"}}


def font_size(platform, device, size):
    wanted = FONT[platform][size]
    if platform == "android":
        settings = ("adb", "-s", device, "shell", "settings")
        for attempt in range(2):
            try:
                command(*settings, "put", "system", "font_scale", wanted, timeout=15)
                observed = command(*settings, "get", "system", "font_scale", timeout=15)
                break
            except subprocess.CalledProcessError:
                if attempt == 1:
                    raise
                time.sleep(1.0)
        if float(observed) != float(wanted):
            raise ValueError("Android font scale readback mismatch")
    else:
        settings = ("x86sim", "--phone", device, "ui", "content_size")
        # The change re-lays out every app in the translated phone: switching to an accessibility
        # size outlasted 15 s on ubuntu-24.04 (run 49043856834), so allow a bounded 90 s.
        for attempt in range(5):
            try:
                command(*settings, wanted, timeout=90)
                observed = command(*settings, timeout=90).split()[-1]
                break
            except subprocess.CalledProcessError:
                if attempt == 4:
                    raise
                time.sleep(2.0 * (attempt + 1))
        if observed != wanted:
            raise ValueError("Simulator content size readback mismatch")
    return observed


def await_profile(work):
    deadline = time.monotonic() + 400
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


def reset_ios(native_device, app_id, work):
    """The x86sim backend has no app.reset; reinstall the receipt-checked bundle for the same fresh state."""
    try:
        command("x86sim", "--phone", native_device, "terminate", app_id, timeout=60)
    except (OSError, subprocess.SubprocessError):
        pass  # Not running is the expected state; uninstall below is checked.
    # Narrow retry workaround for ios-linux/darwinkit#91: wait briefly after content_size/terminate
    # and retry uninstall/install while installd settles.
    time.sleep(1.5)
    last_error = None
    for attempt in range(4):
        try:
            command("x86sim", "--phone", native_device, "uninstall", app_id, timeout=120)
            last_error = None
            break
        except subprocess.CalledProcessError as error:
            last_error = error
            try:
                command("x86sim", "--phone", native_device, "get_app_container", app_id, "app", timeout=30)
            except subprocess.CalledProcessError:
                last_error = None
                break
            if attempt < 3:
                time.sleep(2.0 * (attempt + 1))
    if last_error is not None:
        raise last_error
    for attempt in range(2):
        try:
            command("x86sim", "--phone", native_device, "install", str(work / "parlor-extracted" / "Parlor.app"), timeout=300)
            break
        except subprocess.CalledProcessError:
            if attempt == 1:
                raise
            time.sleep(2.0)


def prepare(device, native_device, receipt):
    if device.platform == "ios":
        reset_ios(native_device, device.app_id, Path(os.environ["RUNNER_TEMP"]))
    else:
        device.action("app.reset", id=device.app_id)
    check_installed(device.platform, native_device, receipt)
    for attempt in range(2):
        try:
            device.action("app.launch", id=device.app_id)
        except Exception as error:
            if (device.platform != "ios" or type(error).__name__ != "ClientError"
                    or getattr(error, "code", None) != "backend_failed"):
                raise
        try:
            device.ready()
            break
        except Exception:
            if device.platform != "ios" or attempt == 1:
                raise
            time.sleep(2.0)
    if device.platform == "ios":
        # iOS Keychain survives app reinstall; if startup multiplayer recovery
        # auto-navigated into the Local Network rationale screen for a prior
        # game's stale credential, back out cleanly to the catalog.
        time.sleep(0.8)
        for _ in range(5):
            if not device.find(r"LOCAL NETWORK|Continue and retry the real local-network operation\."):
                break
            if not device.maybe(
                r"Return to the home screen without starting networking\.|Back|Return to the previous screen\.|Go back"
            ):
                break
            time.sleep(0.5)


def local_suite(device, reset, evidence, report):
    device.ready()
    visual(device, evidence / "public", report)
    if len(report["captures"]) != len(GAMES) * 8:
        raise AssertionError("Incomplete public visual matrix")
    device.font("default")
    for game_id in ("ghamza", "word-impostor"):
        reset()
        restart = saved_preset_after_restart(device, BY_ID[game_id])
        delete_preset(device)
        # Prove the deletion also survives process recreation.
        device.restart()
        open_host(device, BY_ID[game_id])
        device.absent_until_stable("Load saved rules|Delete saved rules")
        report["journeys"].append({"game": game_id, "restart": restart,
                                   "checks": ["saved", "persisted_after_restart", "load_disabled_for_one_player",
                                              "deleted_and_stayed_deleted_after_restart"]})


def lan_counts(proof):
    return json.loads((proof / "distributed-relay.json").read_text())["frames"]


def lan_advanced(before, after, peers):
    paths = [path for seat in range(2, peers + 1)
             for path in (f"1->{seat}:p2pkit_mdns_response", f"1->{seat}:tcp", f"{seat}->1:tcp")]
    return all(after.get(path, 0) > before.get(path, 0) for path in paths)


def verify_lan(proof, baseline, peers):
    deadline = time.monotonic() + 12
    while time.monotonic() < deadline:
        if lan_advanced(baseline, lan_counts(proof), peers):
            return
        time.sleep(0.5)
    raise AssertionError("Missing native host advertising or bidirectional app TCP evidence")


def host_suite(suite, host, guests, reset, proof, report):
    remote_devices = [Device(ui, platform, APP_IDS[platform], f"TestSeat{seat}", None)
                      for seat, (ui, platform) in enumerate(guests, 2)]
    devices = [host, *remote_devices]
    for ui, platform in guests:
        ui.call("app.status", {"id": APP_IDS[platform]}, wait=360)
    if suite == INTEROP_AUDIT:
        def reset_all_guests():
            for peer in devices[1:]:
                peer.ui.call("prepare")

        def reset_all():
            reset()
            reset_all_guests()

        mobile_interop_audit_suite(
            devices, ROOT, proof / "public", reset_all, reset_all_guests, proof, verify_lan, lan_counts, report
        )
        return
    for game_id in json.loads(os.environ["LAB_GAMES"]):
        game = BY_ID[game_id]
        seats = devices[:game.seats]
        cross_peer = next((d for d in seats[1:] if d.platform != host.platform), seats[1])
        journey = {"game": game_id, "checks": []}
        report["journeys"].append(journey)

        def reset_guests():
            for peer in seats[1:]:
                peer.ui.call("prepare")

        def reset_roster():
            reset()
            reset_guests()

        reset_roster()
        baseline = lan_counts(proof)
        on_phase = (
            (lambda label, target_seats: capture_phase(label, target_seats, proof / "public", report))
            if suite != PRESETS
            else None
        )
        on_lobby_settings = (
            (lambda label, target_seats: capture_lobby_settings(label, target_seats, proof / "public", report))
            if suite != PRESETS
            else None
        )
        standalone(
            seats,
            game,
            journey,
            preset=suite == PRESETS,
            reset_guests=reset_guests,
            on_lobby_settings=on_lobby_settings,
            on_phase=on_phase,
        )
        verify_lan(proof, baseline, len(seats))
        if suite == PRESETS:
            assert_preset(seats, game, ROOT)
            journey["checks"].append("loaded-rule-observed-on-all-seats-after-start")
        else:
            recover(seats, game, party=False)
            journey["checks"].append("peer-process-recovered-in-match")
            if game.id == "whodunit":
                play(
                    seats,
                    game,
                    ROOT,
                    on_whodunit_round=lambda: audit_whodunit_multiplayer_pause(
                        host, cross_peer, proof / "public", report
                    ),
                    on_phase=on_phase,
                )
                journey["checks"].append("host-and-peer-pause-resume")
                host.press(r"Continue|Acknowledge the reveal and continue to post-game\.", scroll=5)
                host.wait("Whodunit match highlights", scroll=5)
                on_phase("whodunit-lan-postgame", seats)
            else:
                play(seats, game, ROOT, on_phase=on_phase)
            save_audit_screenshot(
                host, proof / "public",
                f"audit/multiplayer/{host.platform}-host/{game.id}-outcome-{host.platform}.png", report,
            )
            save_audit_screenshot(
                cross_peer, proof / "public",
                f"audit/multiplayer/{host.platform}-host/{game.id}-outcome-{cross_peer.platform}.png", report,
            )
            journey["checks"].append("standalone-public-outcome")
            reset_roster()
            baseline = lan_counts(proof)
            party_match(seats, game, ROOT, journey)
            verify_lan(proof, baseline, len(seats))
        journey["checks"].append("native-discovery-and-directed-tcp")


def guest_suite(work, device, reset, proof=None):
    root = work / "parlor-distributed"
    hub = root / "identities/1"
    args = SimpleNamespace(cert=root / "public/cert.pem", key=root / "key.pem", trust=hub / "relay-cert.pem")
    origin = (hub / "origin").read_text().strip()
    public_dir = (proof / "public") if proof is not None else (work / "parlor-proof" / "public")

    def dispatch(name, params):
        request_parts({"operation": name, "args": params})
        if name == "prepare":
            reset()
        elif name == "finish":
            return True
        elif name == "audit_screenshot":
            rel_path = str(params.get("rel_path") or "")
            if not rel_path or rel_path.startswith("/") or ".." in Path(rel_path).parts:
                raise ValueError("Invalid audit screenshot path")
            guest_report = {}
            saved = save_audit_screenshot(
                device,
                public_dir,
                rel_path,
                guest_report,
                allow_system_sheet=bool(params.get("allow_system_sheet", False)),
                require_public=bool(params.get("require_public", True)),
            )
            return {
                "saved": saved is not None,
                "skipped_private": bool(guest_report.get("audit_skipped_private")),
            }
        else:
            if name.startswith("app.") and params.get("id") != device.app_id:
                raise ValueError("Wrong target application")
            return device.ui.action(name, params)
        return True

    return asyncio.run(worker(args, origin, dispatch))


def initialize(work):
    token = secrets.token_hex(32)
    (work / "parlor-session.token").write_text(token + "\n")
    with Path(os.environ["GITHUB_OUTPUT"]).open("a") as output:
        print("digest=" + hashlib.sha256(token.encode()).hexdigest(), file=output)
        print("device=" + (work / "parlor-devices").read_text().strip(), file=output)
    artifact = work / ("parlor-package/app.apk" if os.environ["TARGET"] == "android" else
                       "parlor-extracted/Parlor.app")
    with Path(os.environ["GITHUB_OUTPUT"]).open("a") as output:
        print("installs=" + json.dumps({APP_IDS[os.environ["TARGET"]]: str(artifact)}), file=output)


SUITE_DIR = Path(__file__).resolve().parent
SENSITIVE_FAILURE = re.compile(
    rf"\b{ROOM_CODE}\b|\S+@\S+|https?://\S+|parlor://\S+|\b(?:\d{{1,3}}\.){{3}}\d{{1,3}}\b"
)


def sanitize_failure(error):
    location = None
    for frame in reversed(traceback.extract_tb(error.__traceback__)):
        frame_path = Path(frame.filename).resolve()
        if SUITE_DIR in frame_path.parents or frame_path.parent == SUITE_DIR:
            location = f"{frame_path.name}:{frame.lineno} in {frame.name}"
            break
    message = getattr(error, "message", None)
    raw_text = f"{error}: {message}" if isinstance(message, str) and message and message not in str(error) else str(error)
    raw = " ".join(raw_text.split())
    detail = SENSITIVE_FAILURE.sub("[redacted]", raw)[:760]
    return {"failure_type": type(error).__name__, "failure_location": location, "failure_detail": detail}


def _ios_process_diagnostic(device):
    try:
        pid = device.tag()
    except Exception:
        pid = None
    if pid is not None:
        return f"ios_pid={pid}"
    # x86sim keeps crash reports in the phone's data folder; the workflow collects only this run's
    # Parlor reports (collect-x86sim-crashes.sh) after the session, so none is parsed here.
    return "ios_pid=None (see the collected x86sim crash reports)"


def observe(work):
    from ui_sdk import LiveUI

    suite, platform = os.environ["SUITE"], os.environ["TARGET"]
    number = int(os.environ["LAB_SEAT"])
    native_device = (work / "parlor-devices").read_text().strip()
    proof = work / "parlor-proof"
    report = {"status": "failed", "suite": suite, "platform": platform, "seat": number,
              "controller_sha": UITA_SHA[platform], "source": revision(), "journeys": [], "captures": []}
    if suite == PRESETS:
        report["games_without_preset_controls"] = list(UNSUPPORTED_PRESETS)
    layout = json.loads(os.environ["LAB_LAYOUT"])
    guests = [(RemoteUI(work / "parlor-distributed/control.sock", seat), guest)
              for seat, guest in enumerate(layout[1:], 2)] if number == 1 else []
    ui = None
    try:
        if command("git", "-C", os.environ["LAN_UI_DIR"], "rev-parse", "HEAD") != UITA_SHA[platform]:
            raise ValueError("Unexpected UI Test Actions revision")
        receipt = json.loads((proof / "installed.json").read_text())
        ui = LiveUI.open(await_profile(work), work / "parlor-session.token", timeout=38)
        if ui.identify()["target"] != platform:
            raise ValueError("Unexpected controller target")
        device = Device(ui, platform, APP_IDS[platform], f"TestSeat{number}",
                        lambda size: font_size(platform, native_device, size))

        def reset():
            prepare(device, native_device, receipt)

        if suite == UX:
            local_suite(device, reset, proof, report)
        elif suite == SOCIAL:
            reset()
            social_suite(device, ROOT, report["journeys"], output_dir=proof / "public")
        elif suite == PASS_AND_PLAY_AUDIT:
            pass_and_play_audit_suite(device, ROOT, proof / "public", reset, report)
        elif suite == VISUAL:
            evidence = work / "parlor-visual"
            viewport = json.loads((evidence / "viewport.json").read_text())
            if viewport["viewport"] != os.environ["LAB_VIEWPORT"]:
                raise ValueError("Viewport receipt does not match the workflow matrix")
            visual_review(device, reset, evidence, viewport, receipt, report)
        elif number == 1:
            host_suite(suite, device, guests, reset, proof, report)
        elif not guest_suite(work, device, reset, proof=proof):
            raise AssertionError("The coordinated roster failed")
        report["status"] = "passed"
    except Exception as error:
        failure = sanitize_failure(error)
        if platform == "ios" and ui is not None:
            with suppress(Exception):
                diag = _ios_process_diagnostic(device)
                if diag:
                    failure["failure_detail"] = (failure.get("failure_detail") or "") + f" [{diag}]"
        report.update(failure)
        where = f" at {failure['failure_location']}" if failure["failure_location"] else ""
        detail = f": {failure['failure_detail']}" if failure["failure_detail"] else ""
        print(f"Seat {number} failed ({failure['failure_type']}{where}){detail}", file=sys.stderr)
    finally:
        for remote, _ in guests:
            try:
                remote.call("finish", {"passed": report["status"] == "passed"}, wait=45)
            except Exception:
                report["status"] = "failed"
                report["failure_type"] = "GuestFinalization"
        (proof / "result.json").write_text(json.dumps(report, indent=2) + "\n")
        if ui is not None:
            with suppress(Exception):
                ui.close_session()
    return 0 if report["status"] == "passed" else 1


if __name__ == "__main__":
    root = Path(os.environ["RUNNER_TEMP"])
    os.umask(0o077)
    if sys.argv[1:] == ["initialize"]:
        initialize(root)
    else:
        sys.exit(observe(root))
