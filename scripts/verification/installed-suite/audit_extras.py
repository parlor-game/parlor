"""Exhaustive mobile QA journeys and privacy-safe audit screenshot captures."""

from pathlib import Path
import re
import sys
import time

from lobbies import (
    BY_ID,
    NATIVE_ALLOW,
    NETWORK_CONTINUE,
    PENDING,
    PRIVATE,
    ROOM_CODE,
    WAIT_START,
    assert_covered,
    catalog,
    code_on,
    invitation,
    join,
    join_party,
    open_host,
    permission_and_name,
    public_result,
    wait_network,
)
import matches
from scenarios import (
    GAMES_TAB,
    PARTY_ROOM,
    PARTY_START,
    SETTINGS,
    confirm_game_setup,
    play,
    select_party_game,
    set_language,
    wait_started,
)
from social import (
    BACK,
    PASS_AND_PLAY,
    PROFILE,
    center,
    finish_story,
    observed_nodes,
    start_story,
    visible_button,
)
from ui_driver import folded_label, labels, matching

INVITATION_ROOM_CODE = re.compile(rf"\b{ROOM_CODE}\b")
INVITATION_CHROME = re.compile(
    r"parlor://|Room QR code|رمز QR|ROOM CODE|كود الأوضة|رمز الغرفة"
)
INVITATION_SENSITIVE = re.compile(
    rf"\b{ROOM_CODE}\b|parlor://|Room QR code|رمز QR|ROOM CODE|كود الأوضة|رمز الغرفة"
)
# Known 6-letter all-caps English UI words on public/covered Whodunit & pause
# screens that happen to fall inside the room-code alphabet (no I/O/0/1).
_PUBLIC_UPPERCASE_WORDS = frozenset({"SCREEN", "REVEAL", "PAUSED"})
AUDIT_PRIVATE_EXTRA = re.compile(
    r"YOUR SECRET\.|YOUR MOTIVE\.|YOUR ALIBI\.|"
    r"Choose your target|Protect a player|Inspect a player|Who do you suspect\?|"
    r"Keep this to yourself\.|"
    r"Hide tiles|Hide hand|"
    r"I remember · hide it|Impostors are guessing privately\.|I know my role · cover it",
    re.I,
)
WRONG_GAME_MESSAGE = (
    r"This room uses a different game or game version\. Select the matching game and check the code\.|"
    r"This room belongs to another game or app version\.|"
    r"Could not continue|"
    r"Check that everyone has the same app version.*"
)
DECLINED_MESSAGE = (
    r"The host declined your request to join this room\.|"
    r"The host declined this join request\.|"
    r"رفض المضيف طلبك للانضمام إلى هذه الغرفة\."
)
LAST_LIGHT_PAP_PLAYERS = ("Alex", "Blair", "Casey")
MAFIA_PAP_PLAYERS = ("Alex", "Blair", "Casey", "Drew", "Eden")


def _has_invitation_text(text):
    if INVITATION_CHROME.search(text):
        return True
    return any(
        match.group(0) not in _PUBLIC_UPPERCASE_WORDS
        for match in INVITATION_ROOM_CODE.finditer(text)
    )


def _nodes_have_sensitive_ui(nodes):
    for node in nodes:
        for text in labels(node):
            if (
                _has_invitation_text(text)
                or re.search(PRIVATE, text, re.I)
                or AUDIT_PRIVATE_EXTRA.search(text)
            ):
                return True
    return False


def save_audit_screenshot(
    device,
    output_dir,
    rel_path,
    report=None,
    *,
    allow_system_sheet=False,
    require_public=True,
):
    """Capture a native PNG for visual audit, refusing to export private or room-code UI."""
    rel = Path(rel_path)
    if rel.is_absolute() or ".." in rel.parts:
        raise ValueError("Audit screenshot path must stay relative")
    if hasattr(device.ui, "call") and not hasattr(device.ui, "screenshot"):
        try:
            result = device.ui.call(
                "audit_screenshot",
                {"rel_path": rel.as_posix(), "allow_system_sheet": bool(allow_system_sheet), "require_public": bool(require_public)},
                wait=60,
            )
        except Exception as error:
            print(f"audit_screenshot remote error ({rel.as_posix()}): {type(error).__name__}", file=sys.stderr)
            return None
        saved = bool(isinstance(result, dict) and result.get("saved"))
        if isinstance(result, dict) and result.get("skipped_private"):
            print(f"audit_screenshot skipped_private: {rel.as_posix()}", file=sys.stderr)
            if report is not None:
                report.setdefault("audit_skipped_private", []).append(rel.as_posix())
        if saved and report is not None:
            report.setdefault("audit_captures", []).append(rel.as_posix())
        return rel.as_posix() if saved else None
    if output_dir is None:
        return None
    if require_public and not allow_system_sheet:
        try:
            nodes = observed_nodes(device, visible_only=True, include_hidden=False)
        except Exception as error:
            print(f"audit_screenshot skipped_private (tree_unreadable:{type(error).__name__}): {rel.as_posix()}", file=sys.stderr)
            if report is not None:
                report.setdefault("audit_skipped_private", []).append(rel.as_posix())
            return None
        if _nodes_have_sensitive_ui(nodes):
            print(f"audit_screenshot skipped_private: {rel.as_posix()}", file=sys.stderr)
            if report is not None:
                report.setdefault("audit_skipped_private", []).append(rel.as_posix())
            return None
    if getattr(device, "platform", None) == "ios":
        time.sleep(0.5)
    wait_stable = 400 if getattr(device, "platform", None) == "ios" else 200
    capture = None
    for attempt in range(2):
        try:
            capture = device.ui.screenshot(wait_stable_ms=wait_stable, bind_snapshot=False, timeout_ms=10000)
            break
        except Exception:
            if attempt == 1:
                return None
            time.sleep(0.5)
    png = capture.get("png") if isinstance(capture, dict) else None
    if not isinstance(png, (bytes, bytearray)) or len(png) < 33:
        return None
    destination = Path(output_dir) / rel
    destination.parent.mkdir(parents=True, exist_ok=True)
    tmp = destination.with_suffix(".tmp")
    tmp.write_bytes(png)
    tmp.replace(destination)
    if report is not None:
        report.setdefault("audit_captures", []).append(rel.as_posix())
    return destination


def capture_phase(label, seats, output_dir, report=None, *, allow_system_sheet=False):
    """Capture a privacy-safe screenshot of `label` on host and cross-platform peer without failing a match."""
    if not seats or output_dir is None:
        return []
    host = seats[0]
    cross_peer = (
        next((d for d in seats[1:] if d.platform != host.platform), seats[1])
        if len(seats) > 1
        else None
    )
    targets = [(host, f"host-{host.platform}")]
    if cross_peer is not None:
        targets.append((cross_peer, f"peer-{cross_peer.platform}"))
    saved = []
    for device, suffix in targets:
        rel_path = f"audit/multiplayer/{host.platform}-host/{label}-{suffix}.png"
        try:
            result = save_audit_screenshot(
                device, output_dir, rel_path, report, allow_system_sheet=allow_system_sheet
            )
        except Exception as error:
            print(f"audit_screenshot error ({rel_path}): {type(error).__name__}", file=sys.stderr)
            result = None
        if result is not None:
            saved.append(rel_path)
    return saved


def capture_lobby_settings(label, seats, output_dir, report=None):
    """Scroll host lobby below the room-code invitation before capturing public settings on host and peer."""
    if not seats or output_dir is None:
        return []
    host = seats[0]
    try:
        for _ in range(10):
            nodes = observed_nodes(host, visible_only=True, include_hidden=False)
            if not _nodes_have_sensitive_ui(nodes):
                break
            host.scroll("down")
    except Exception:
        pass
    return capture_phase(label, seats, output_dir, report)


def _wait_all_windows(device, pattern, *, timeout=15):
    """Wait for a control across all native windows (needed for Android Compose Dialog windows)."""
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        nodes = observed_nodes(device, scope="all")
        matches = matching(nodes, pattern)
        if matches:
            return matches[0]
        time.sleep(0.25)
    seen = device._public_visible_sample() if hasattr(device, "_public_visible_sample") else []
    sample = f" (visible={seen})" if seen else ""
    raise AssertionError(f"{device.name}: expected dialog control {pattern} across all windows{sample}")


def _press_dialog_button(device, dialog_title_pattern, button_pattern, timeout=20):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        nodes = observed_nodes(device, scope="all")
        title = next(iter(matching(nodes, dialog_title_pattern)), None)
        if title:
            in_dialog = [
                node for node in matching(nodes, button_pattern)
                if node.get("bounds")
                and node.get("enabled") is not False
                and node.get("visible") is not False
                and not node.get("occluded")
                and node.get("window_id") == title.get("window_id")
            ]
            buttons = [node for node in in_dialog if visible_button(node)] or in_dialog
            if buttons:
                settle = "off" if device.platform == "ios" else "fast"
                device.action("pointer.click", **center(buttons[-1]), settle=settle)
                if settle == "off":
                    time.sleep(0.70)
                return
        time.sleep(0.25)
    raise AssertionError(f"{device.name}: dialog action {button_pattern!r} was not actionable under {dialog_title_pattern!r}")


def audit_shell_navigation(device, output_dir, report):
    """Verify bottom nav dock switching and game setup back navigation."""
    device.ready()
    device.font("default")
    set_language(device, "en")
    device.press(GAMES_TAB, scroll=4)
    home_label = rf"{folded_label('Game library')}|{folded_label('All games')}"
    device.wait(home_label, scroll=4)
    save_audit_screenshot(device, output_dir, f"audit/{device.platform}/shell/shell-home.png", report)

    device.press(PROFILE, scroll=4)
    device.wait(r"Play as a guest or save a name for nearby rooms\.|Your name is saved on this device\.", scroll=4)
    save_audit_screenshot(device, output_dir, f"audit/{device.platform}/shell/shell-profile.png", report)

    device.press(SETTINGS, scroll=0)
    device.wait(r"Changes apply immediately and stay on this device\.|APPEARANCE|LANGUAGE", scroll=0, timeout=15)
    save_audit_screenshot(device, output_dir, f"audit/{device.platform}/shell/shell-settings.png", report)

    device.press(GAMES_TAB, scroll=4)
    catalog(device, BY_ID["whodunit"], "en")
    save_audit_screenshot(device, output_dir, f"audit/{device.platform}/shell/shell-whodunit-setup.png", report)
    device.press(BACK, scroll=5)
    home_label = rf"{folded_label('Game library')}|{folded_label('All games')}"
    device.wait(home_label, scroll=4)
    report["journeys"].append({"audit": "shell-navigation", "checks": ["dock-tabs", "setup-back-edge"]})


def _relaunch_after_font(device):
    """Relaunch app cleanly after an OS font/content-size change without relying on x86sim app.restart timeout."""
    if device.platform == "ios":
        before_pid = device.tag()
        for _ in range(2):
            time.sleep(1.5)
            try:
                device.action("app.terminate", id=device.app_id)
            except Exception:
                pass
            time.sleep(1.5)
            try:
                device.action("app.launch", id=device.app_id)
            except Exception as error:
                if type(error).__name__ != "ClientError" or getattr(error, "code", None) != "backend_failed":
                    raise
            device.ready()
            after_pid = device.tag()
            if after_pid and after_pid != before_pid:
                return
        raise AssertionError(f"{device.name}: expected a new app process after iOS font relaunch")
    else:
        device.restart()


def _return_from_case_picker(device, *, arabic=False):
    """Leave Whodunit case picker and wait for the transition to settle before deciding on a second Back tap."""
    if arabic:
        back_prev = r"العودة إلى الشاشة السابقة\.|رجوع|Back"
        case_picker = r"مكتبة القصص"
        home_marker = rf"مكتبة الألعاب|كل الألعاب|{folded_label('غرفة جماعية')}"
        settle_marker = rf"{home_marker}|إعداد اللعبة|هواتف قريبة|تمرير ولعب|العودة إلى الشاشة الرئيسية\."
        back_home = r"رجوع|العودة إلى الشاشة الرئيسية\.|Back"
    else:
        back_prev = r"Return to the previous screen\.|Back"
        case_picker = r"STORY LIBRARY"
        home_marker = rf"Game library|All games|{folded_label('Party room')}"
        settle_marker = rf"{home_marker}|GAME SETUP|Nearby phones|Pass and Play|Return to the home screen\."
        back_home = BACK
    device.press(back_prev, scroll=6)
    time.sleep(0.8)
    try:
        device.wait(settle_marker, timeout=10)
    except AssertionError:
        if matching(observed_nodes(device, visible_only=True, include_hidden=False), case_picker):
            device.press(back_prev, scroll=6)
            time.sleep(0.8)
            device.wait(settle_marker, timeout=10)
    if not matching(observed_nodes(device, visible_only=True, include_hidden=False), home_marker):
        device.press(back_home, scroll=5)
        device.wait(home_marker, scroll=4, timeout=15)


def audit_whodunit_story_library(device, output_dir, report):
    """Browse all 7 bundled Whodunit cases in EN, EN large text, and AR."""
    whodunit = BY_ID["whodunit"]
    catalog(device, whodunit, "en")
    device.press(PASS_AND_PLAY, scroll=5)
    device.wait("STORY LIBRARY")
    device.wait("Whodunit case collection · 7 items", scroll=5)
    save_audit_screenshot(device, output_dir, f"audit/{device.platform}/whodunit/whodunit-case-picker-en.png", report)
    for step in range(4):
        device.scroll("down")
        if step == 2:
            save_audit_screenshot(
                device, output_dir, f"audit/{device.platform}/whodunit/whodunit-case-picker-en-scrolled.png", report
            )
    _return_from_case_picker(device, arabic=False)

    # Large text (200% / Accessibility Extra Large) story library check
    device.font("large")
    try:
        _relaunch_after_font(device)
        catalog(device, whodunit, "en")
        device.press(PASS_AND_PLAY, scroll=5)
        device.wait("STORY LIBRARY")
        device.wait("Offline content packs", scroll=5)
        save_audit_screenshot(
            device, output_dir, f"audit/{device.platform}/whodunit/whodunit-case-picker-en-large.png", report
        )
    finally:
        device.font("default")
    _relaunch_after_font(device)

    # Arabic RTL story library check
    set_language(device, "ar")
    device.press(GAMES_TAB, scroll=4)
    catalog(device, whodunit, "ar")
    device.press(r"تمرير ولعب|ابدأ جلسة تمرير ولعب على هذا الجهاز\.", scroll=5)
    device.wait("مكتبة القصص")
    device.wait("حزم محتوى بلا إنترنت", scroll=5)
    save_audit_screenshot(device, output_dir, f"audit/{device.platform}/whodunit/whodunit-case-picker-ar.png", report)
    _return_from_case_picker(device, arabic=True)
    set_language(device, "en")
    device.press(GAMES_TAB, scroll=4)
    report["journeys"].append({"audit": "whodunit-case-catalog", "checks": ["en-7-cases", "en-large", "ar-rtl"]})


def audit_saved_local_session_lifecycle(device, output_dir, report):
    """Save and exit a local Whodunit match, restart, resume, cancel discard, confirm discard, and verify gone."""
    def capture_whodunit(screen):
        save_audit_screenshot(device, output_dir, f"audit/{device.platform}/whodunit/{screen}.png", report)

    start_story(device, "en", on_screen=capture_whodunit)

    # Advance past the 4-card rules briefing into active investigation (DossierHandoff) where Save & Return Home persists state.
    for _ in range(8):
        if device.find(r"Begin the Investigation\.?"):
            break
        device.press(r"Continue|Advance to the next briefing card\.", scroll=5)
        time.sleep(0.35)
    device.press(r"Begin the Investigation\.?", scroll=5)
    device.wait(r"Open options to leave this game\.", scroll=4)

    device.press(r"Open options to leave this game\.", scroll=4)
    device.wait(r"Return home\?", scroll=4)
    save_audit_screenshot(device, output_dir, f"audit/{device.platform}/whodunit/whodunit-pause-overlay.png", report)

    device.press(r"Save and return home|Save this game and return to the home screen\.", scroll=4)
    device.wait(r"Resume Whodunit", scroll=6)
    save_audit_screenshot(device, output_dir, f"audit/{device.platform}/shell/shell-resume-tile.png", report)

    before_pid, after_pid = device.restart()
    device.wait(r"Resume Whodunit", scroll=6)

    # Resume saved match and return to Home via Save and return home
    device.press(r"Resume Whodunit", scroll=6)
    device.wait(r"Open options to leave this game\.|Pass to .+", scroll=5, timeout=40)
    save_audit_screenshot(device, output_dir, f"audit/{device.platform}/saved-session/04-resumed-match.png", report)
    device.press(r"Open options to leave this game\.", scroll=4)
    device.wait(r"Return home\?", scroll=4)
    save_audit_screenshot(device, output_dir, f"audit/{device.platform}/shell/shell-exit-confirm.png", report)
    device.press(r"Save and return home|Save this game and return to the home screen\.", scroll=4)
    device.wait(r"Resume Whodunit", scroll=6)

    # Cancel discard first, then confirm discard
    remove_pattern = r"Remove: Resume Whodunit.*"
    device.press(remove_pattern, scroll=6)
    device.wait(r"Remove saved session\?", timeout=15)
    save_audit_screenshot(
        device, output_dir, f"audit/{device.platform}/shell/shell-discard-dialog.png", report, allow_system_sheet=True
    )
    _press_dialog_button(device, r"Remove saved session\?", r"Keep session")
    device.wait(r"Resume Whodunit", scroll=6)

    device.press(remove_pattern, scroll=6)
    device.wait(r"Remove saved session\?", timeout=15)
    _press_dialog_button(device, r"Remove saved session\?", r"Remove")
    device.absent_until_stable(r"Resume Whodunit")

    # Verify discard survives another full restart
    device.restart()
    device.absent_until_stable(r"Resume Whodunit")
    report["journeys"].append({
        "audit": "saved-local-session-lifecycle",
        "restart": {"previous_pid": before_pid, "restarted_pid": after_pid},
        "checks": [
            "pause-and-resume-later",
            "resume-tile-persists-after-restart",
            "resume-reopens-match",
            "cancel-discard-keeps-session",
            "confirm-discard-removes-session-after-restart",
        ],
    })


def play_whodunit_pass_and_play(device, output_dir, report):
    """Play a complete 6-player Whodunit Pass-and-Play match live end-to-end."""
    def capture_whodunit(screen):
        save_audit_screenshot(device, output_dir, f"audit/{device.platform}/whodunit/{screen}.png", report)

    start_story(device, "en")
    finish_story(device, "en", on_screen=capture_whodunit)
    device.press(r"Back to the Library|Return to the games library\.", scroll=6)
    report["journeys"].append({
        "audit": "whodunit-pass-and-play",
        "checks": ["dossiers", "clues", "discussion", "voting", "verdict", "postgame"],
    })


def play_last_light_pass_and_play(device, output_dir, report):
    """Play a complete 3-player Last Light Pass-and-Play match live end-to-end."""
    catalog(device, BY_ID["last-light"], "en")
    device.press(PASS_AND_PLAY, scroll=5)
    device.wait(r"LAST LIGHT · PASS & PLAY|Gather around one device", scroll=4)
    save_audit_screenshot(device, output_dir, f"audit/{device.platform}/lastlight/lastlight-setup.png", report)

    # Select 3 players via the 2..6 segmented control so Player 1..3 fields appear.
    device.press("3", scroll=4, exact=True)
    device.wait("Player 3", scroll=4)
    for idx, name in enumerate(LAST_LIGHT_PAP_PLAYERS, 1):
        device.field(f"Player {idx}", name, clear=True, scroll=5)
    device.press("Start match", scroll=6)

    captured = set()

    def move():
        if device.find("LAST LIGHT STANDING"):
            return False
        if device.find(r"The cards are on the table\.|The claim was (?:true|a bluff)\.|Bluff caught\.|REVEALED CARDS"):
            if "reveal" not in captured:
                save_audit_screenshot(
                    device, output_dir, f"audit/{device.platform}/lastlight/lastlight-round-reveal.png", report
                )
                captured.add("reveal")
            device.press("Deal next round|Next round", scroll=6)
            return True
        if device.maybe("Deal next round|Next round"):
            return True
        if device.find(r"Pass the device to .+"):
            if "handoff" not in captured:
                save_audit_screenshot(
                    device, output_dir, f"audit/{device.platform}/lastlight/lastlight-turn-handoff.png", report
                )
                captured.add("handoff")
            device.press(r"I am .+", scroll=5)
            return True
        if device.find("Show hand"):
            if "table" not in captured:
                save_audit_screenshot(
                    device, output_dir, f"audit/{device.platform}/lastlight/lastlight-table-covered.png", report
                )
                captured.add("table")
                if device.maybe("Table options"):
                    try:
                        _wait_all_windows(device, r"Sound|Haptics|Done", timeout=15)
                    except AssertionError:
                        if not device.find("Table options", enabled=True):
                            raise
                        device.press("Table options", scroll=0)
                        _wait_all_windows(device, r"Sound|Haptics|Done", timeout=15)
                    save_audit_screenshot(
                        device,
                        output_dir,
                        f"audit/{device.platform}/lastlight/lastlight-options-dialog.png",
                        report,
                        allow_system_sheet=True,
                    )
                    try:
                        _press_dialog_button(device, r"Sound|Haptics|Keep screen awake", r"^Done$", timeout=10)
                    except AssertionError:
                        try:
                            device.press(r"^Done$", scroll=6)
                        except AssertionError:
                            if device.platform == "android":
                                device.action("keyboard.press", keys=["back"])
                            else:
                                raise
                    device.wait(r"Show hand|Pass the device to .+", scroll=4, timeout=15)
                    if not device.find("Show hand"):
                        return True
            if device.maybe(r"Challenge .+"):
                return True
            device.press("Show hand", scroll=5)
            return True
        if device.maybe(r"Challenge .+"):
            return True
        if device.find(r"One hand left\."):
            device.press(r"Challenge .+", scroll=5)
            return True
        if device.find("Hide hand"):
            if device.maybe(matches.LAST_LIGHT_CARD):
                device.press(r"Play 1 card", scroll=5)
                return True
            device.press(matches.LAST_LIGHT_CARD, scroll=4)
            device.press(r"Play 1 card", scroll=5)
            return True
        return False

    matches.drive([device], "LAST LIGHT STANDING", move, budget=240, idle_seconds=75)
    save_audit_screenshot(device, output_dir, f"audit/{device.platform}/lastlight/lastlight-results.png", report)
    device.press(r"Back to room|Back to games|Back to the Library|Leave.*", scroll=6)
    report["journeys"].append({"audit": "last-light-pass-and-play", "checks": ["setup", "handoffs", "options-dialog", "challenge-reveal", "terminal-winner"]})


def play_mafia_pass_and_play(device, output_dir, report):
    """Play a complete 5-player Mafia Pass-and-Play match live end-to-end."""
    catalog(device, BY_ID["mafia"], "en")
    device.press(PASS_AND_PLAY, scroll=5)
    device.wait(r"How many players\?", scroll=4)
    save_audit_screenshot(device, output_dir, f"audit/{device.platform}/mafia/mafia-player-count.png", report)
    device.press(r"5 players|Set up a 5-player game", scroll=5)
    for idx, name in enumerate(MAFIA_PAP_PLAYERS, 1):
        device.field(f"Player {idx}", name, clear=True, scroll=5)
    save_audit_screenshot(device, output_dir, f"audit/{device.platform}/mafia/mafia-player-entry.png", report)
    device.press(r"Continue|Continue to settings", scroll=6)
    device.wait(r"Start game|Start the Mafia game with these settings", scroll=6)
    save_audit_screenshot(device, output_dir, f"audit/{device.platform}/mafia/mafia-setup-rules.png", report)
    device.press(r"Start game|Start the Mafia game with these settings", scroll=6)

    captured = set()
    player_pattern = "|".join(re.escape(name) for name in MAFIA_PAP_PLAYERS)

    def move():
        nodes = matches._seat_nodes(device)
        if matches._find_cached(device, nodes, matches.MAFIA_VERDICT):
            return False
        if matches._find_cached(device, nodes, r"Pass the device to .+"):
            if "role-handoff" not in captured:
                save_audit_screenshot(
                    device, output_dir, f"audit/{device.platform}/mafia/mafia-role-handoff.png", report
                )
                captured.add("role-handoff")
            elif "discussion" in captured and "vote-handoff" not in captured:
                save_audit_screenshot(
                    device, output_dir, f"audit/{device.platform}/mafia/mafia-vote-handoff.png", report
                )
                captured.add("vote-handoff")
            if matches._maybe_cached(device, nodes, r"I[’']m .+ · continue|Confirm that you are .+"):
                return True
            if matches._maybe_cached(device, nodes, r"Pass the device to .+"):
                return True
            device.press(r"I[’']m .+ · continue|Confirm that you are .+|Pass the device to .+", scroll=5)
            return True
        if matches._maybe_cached(device, nodes, r"Reveal(?: Role| private screen for .+)?"):
            return True
        if matches._maybe_cached(
            device,
            nodes,
            r"Got it [—–-] hide screen|Hide the screen|Acknowledge (?:your role and hide the screen|inspection result)",
        ):
            return True
        if matches._find_cached(device, nodes, r"Protect a player|Inspect a player|Who do you suspect\?"):
            device.press(r"Skip(?: \(.*\))?", scroll=6)
            return True
        if matches._find_cached(device, nodes, r"Cast your vote"):
            if "vote-result" not in captured:
                # Abstaining on Day 1 deterministically enters VoteAnnouncement ("Day 1 · Verdict")
                # regardless of random role assignment (eliminating the lone Mafia on Day 1 would
                # jump straight to PostGame, skipping mafia-vote-result.png).
                device.press(r"^Abstain$", scroll=5)
                return True
            candidate = (
                matches._find_cached(device, nodes, rf"^(?:{player_pattern})$", enabled=True)
                or matches._find_cached(device, nodes, player_pattern, enabled=True)
            )
            if candidate:
                device.click_node(candidate)
            else:
                device.press(player_pattern, scroll=5)
            device.press(r"Cast vote|Submit vote", scroll=5)
            return True
        if matches._find_cached(device, nodes, r"Choose your target"):
            candidate = (
                matches._find_cached(device, nodes, rf"^(?:{player_pattern})$", enabled=True)
                or matches._find_cached(device, nodes, player_pattern, enabled=True)
            )
            if candidate:
                device.click_node(candidate)
            else:
                device.press(player_pattern, scroll=5)
            device.press(r"Submit vote|Cast vote", scroll=5)
            return True
        if matches._find_cached(device, nodes, r"Day \d+ · Dawn"):
            if "dawn" not in captured:
                save_audit_screenshot(
                    device, output_dir, f"audit/{device.platform}/mafia/mafia-dawn-announcement.png", report
                )
                captured.add("dawn")
            device.press(r"Continue|Acknowledge (?:verdict|night announcement)", scroll=6)
            return True
        if matches._find_cached(device, nodes, r"Day \d+ · Verdict"):
            if "vote-result" not in captured:
                save_audit_screenshot(
                    device, output_dir, f"audit/{device.platform}/mafia/mafia-vote-result.png", report
                )
                captured.add("vote-result")
            device.press(r"Continue|Acknowledge (?:verdict|night announcement)", scroll=6)
            return True
        if matches._find_cached(device, nodes, r"Open vote|End discussion and open the daily vote"):
            if "discussion" not in captured:
                save_audit_screenshot(
                    device, output_dir, f"audit/{device.platform}/mafia/mafia-day-discussion.png", report
                )
                captured.add("discussion")
            device.press(r"Open vote|End discussion and open the daily vote", scroll=6)
            return True
        if matches._maybe_cached(
            device,
            nodes,
            r"Continue|Acknowledge (?:verdict|night announcement)|Skip(?: \(.*\))?",
        ):
            return True
        return False

    matches.drive([device], matches.MAFIA_VERDICT, move, budget=320, idle_seconds=75)
    if "vote-result" not in captured:
        raise AssertionError("Mafia pass-and-play audit did not capture mafia-vote-result.png")
    save_audit_screenshot(device, output_dir, f"audit/{device.platform}/mafia/mafia-postgame.png", report)
    device.press(r"Back to home|Exit Mafia game|Back to games|Leave.*", scroll=6)
    report["journeys"].append({"audit": "mafia-pass-and-play", "checks": ["setup", "role-handoffs", "night-day-vote", "terminal-verdict"]})


def pass_and_play_audit_suite(device, root, output_dir, reset, report):
    """Run all single-device shell, case catalog, saved session, and Pass-and-Play game audits."""
    reset()
    audit_shell_navigation(device, output_dir, report)
    audit_whodunit_story_library(device, output_dir, report)
    reset()
    audit_saved_local_session_lifecycle(device, output_dir, report)
    reset()
    play_whodunit_pass_and_play(device, output_dir, report)
    reset()
    play_last_light_pass_and_play(device, output_dir, report)
    reset()
    play_mafia_pass_and_play(device, output_dir, report)


def audit_whodunit_multiplayer_pause(host, peer, output_dir, report):
    """Verify Host Pause & Peer Paused overlay + Resume inside an active multiplayer Whodunit match."""
    # Advance past public intro / 4-card rules briefing if Pause is not yet available.
    for _ in range(6):
        if host.find(r"Pause|Pause the game\."):
            break
        if host.maybe(r"Begin the Investigation\.?"):
            time.sleep(0.5)
            continue
        if host.maybe(r"Continue|Advance from the public intro to the rules briefing\.|Advance to the next briefing card\."):
            time.sleep(0.5)
            continue
        break
    if not host.find(r"Pause|Pause the game\."):
        host.scroll("up")
    host.press(r"Pause|Pause the game\.", scroll=4)
    host.wait(matches.WHODUNIT_HOST_PAUSED, scroll=4, timeout=30)
    peer.wait(matches.WHODUNIT_PEER_PAUSED, scroll=4, timeout=30)
    save_audit_screenshot(host, output_dir, f"audit/multiplayer/{host.platform}-host/whodunit-host-paused.png", report)
    save_audit_screenshot(peer, output_dir, f"audit/multiplayer/{host.platform}-host/whodunit-peer-paused.png", report)
    host.press(matches.WHODUNIT_HOST_RESUME, scroll=4)
    peer.absent_until_stable(matches.WHODUNIT_PEER_PAUSED)


def mobile_interop_audit_suite(devices, root, output_dir, reset_roster, reset_guests, proof, verify_lan, lan_counts, report):
    """Run mixed 2 Android + 2 iOS interop checks: wrong-game #251, lobby decline, and 2-game Party Night."""
    host = devices[0]
    cross_peer = next((d for d in devices[1:] if d.platform != host.platform), devices[1])
    prefix = f"audit/interop/{host.platform}-host"

    # 1. Wrong-game cross-platform join rejection (#251) + 2. Lobby decline & retry approve
    reset_roster()
    baseline = lan_counts(proof)
    ghamza = BY_ID["ghamza"]
    word_impostor = BY_ID["word-impostor"]
    open_host(host, ghamza)
    code = code_on(host)
    invitation(host, code, ghamza)

    # Cross-platform peer attempts to join Host's Ghamza room from Word Impostor
    catalog(cross_peer, word_impostor)
    cross_peer.press(
        rf"{folded_label('Join a room')}|{folded_label('Join with a code')}|Enter the host's room code to join their table\.",
        scroll=4,
    )
    permission_and_name(cross_peer, False)
    cross_peer.field("Room code", code)
    cross_peer.press(r"Find the room|Connect to the host using the entered room code\.", scroll=3)
    wait_network(cross_peer, WRONG_GAME_MESSAGE, timeout=45)
    cross_peer.assert_absent(PENDING)
    host.assert_absent(rf"{cross_peer.name} wants to join|Approve {cross_peer.name}(?: to join this room\.)?")
    save_audit_screenshot(cross_peer, output_dir, f"{prefix}/01-wrong-game-rejected-{cross_peer.platform}.png", report)

    # Now cross-platform peer requests to join the matching game (Ghamza), and Host DECLINES
    cross_peer.ui.call("prepare")
    catalog(cross_peer, ghamza)
    cross_peer.press(
        rf"{folded_label('Join a room')}|{folded_label('Join with a code')}|Enter the host's room code to join their table\.",
        scroll=4,
    )
    permission_and_name(cross_peer, False)
    cross_peer.field("Room code", code)
    cross_peer.press(r"Find the room|Connect to the host using the entered room code\.", scroll=3)
    wait_network(cross_peer, PENDING, timeout=40)
    host.wait(rf"{cross_peer.name} wants to join|Approve {cross_peer.name}(?: to join this room\.)?", scroll=8)
    host.press(rf"Decline {cross_peer.name}(?: and close their connection\.)?|Decline", scroll=8)
    cross_peer.wait(DECLINED_MESSAGE, scroll=4, timeout=35)
    cross_peer.assert_absent(WAIT_START)
    save_audit_screenshot(cross_peer, output_dir, f"{prefix}/02-lobby-declined-{cross_peer.platform}.png", report)

    # Retry and approve to prove the declined peer can cleanly re-request and join
    cross_peer.ui.call("prepare")
    join(host, cross_peer, ghamza, code)
    verify_lan(proof, baseline, 2)
    report["journeys"].append({
        "audit": "cross-platform-wrong-game-and-decline",
        "host_platform": host.platform,
        "peer_platform": cross_peer.platform,
        "checks": ["wrong-game-251-rejected", "named-decline-rejected", "clean-retry-admitted"],
    })

    # 3. Party Night 2-game playlist (Last Light + Word Impostor) across all 4 mixed seats
    reset_roster()
    baseline = lan_counts(proof)
    game_one = BY_ID["last-light"]
    game_two = BY_ID["word-impostor"]

    host.press(PARTY_ROOM, scroll=6)
    wait_network(host, "Your player name", rationale=NETWORK_CONTINUE)
    host.press("Host party", scroll=4)
    host.field("Your player name", host.name, clear=True)
    select_party_game(host, game_one)
    host.press("Create party", scroll=6)
    wait_network(host, "Connected")
    host.wait("Invite players", scroll=4)
    party_code = code_on(host)
    invitation(host, party_code)

    for peer in devices[1:]:
        join_party(host, peer, party_code)

    host.press("Make a playlist|Edit playlist", scroll=9)
    host.press(rf"Add {re.escape(game_one.title)}", scroll=8)
    host.press(rf"Add {re.escape(game_two.title)}", scroll=8)
    host.press("Save playlist", scroll=8)
    try:
        host.wait(rf"Next game · {re.escape(game_one.title)}", scroll=8, timeout=15)
    except AssertionError:
        if host.find("Save playlist", enabled=True):
            host.press("Save playlist", scroll=8)
        host.wait(rf"Next game · {re.escape(game_one.title)}", scroll=8)

    # Verify Ready -> Not ready -> Ready toggle on all peers
    for peer in devices[1:]:
        peer.press("Ready", scroll=8, exact=True)
        peer.wait("Not ready", scroll=4, exact=True)
        peer.press("Not ready", scroll=8, exact=True)
        peer.wait("Ready", scroll=4, exact=True)
        peer.press("Ready", scroll=8, exact=True)
        peer.wait("Not ready", scroll=4, exact=True)
    assert_covered(devices)

    # Match 1: Last Light
    host.press(PARTY_START, scroll=8)
    confirm_game_setup(host, game_one)
    wait_started(devices, game_one, timeout=60)
    play(devices, game_one, root)
    save_audit_screenshot(host, output_dir, f"{prefix}/03-party-m1-last-light-{host.platform}.png", report)
    save_audit_screenshot(cross_peer, output_dir, f"{prefix}/03-party-m1-last-light-{cross_peer.platform}.png", report)
    host.press(r"Back to party|Back to room|Retry return to party|Leave party|Leave table|Leave circle", scroll=7)
    for device in devices:
        device.wait("1 of 2 matches completed", scroll=9)
        device.wait("1 of 1 completed matches scored", scroll=9)

    score = r".+ · Points: \d+ · Played: \d+"
    standings_m1 = public_result(devices, "Standings", score)
    host.wait(rf"Next game · {re.escape(game_two.title)}", scroll=8)

    # Match 2: Word Impostor (playlist progression: Select next game -> Ready -> Start game)
    host.press("Select next game", scroll=8)
    host.wait(rf"Selected · {re.escape(game_two.title)}", scroll=8)
    for peer in devices[1:]:
        peer.wait("Ready|Not ready", scroll=8, exact=True)
        if peer.find("Ready", enabled=True, exact=True):
            peer.press("Ready", scroll=8, exact=True)
            peer.wait("Not ready", scroll=4, exact=True)
    host.press(PARTY_START, scroll=8)
    confirm_game_setup(host, game_two)
    wait_started(devices, game_two, timeout=60)
    play(devices, game_two, root)
    save_audit_screenshot(host, output_dir, f"{prefix}/04-party-m2-word-impostor-{host.platform}.png", report)
    save_audit_screenshot(cross_peer, output_dir, f"{prefix}/04-party-m2-word-impostor-{cross_peer.platform}.png", report)
    host.press(r"Back to party|Back to room|Retry return to party|Leave party|Leave table|Leave circle", scroll=7)

    for device in devices:
        device.wait("2 of 2 matches completed", scroll=9)
        device.wait("2 of 2 completed matches scored", scroll=9)
    standings_m2 = public_result(devices, "Standings", score)
    save_audit_screenshot(host, output_dir, f"{prefix}/05-party-standings-{host.platform}.png", report)
    save_audit_screenshot(cross_peer, output_dir, f"{prefix}/05-party-standings-{cross_peer.platform}.png", report)

    # Cross-platform peer kill + restart retains cumulative 2-game standings
    cross_peer.restart()
    if not cross_peer.find("2 of 2 matches completed"):
        if not cross_peer.find("Resume saved party", enabled=True):
            cross_peer.press(PARTY_ROOM, scroll=6)
        wait_network(cross_peer, "2 of 2 matches completed|Resume saved party", rationale=NETWORK_CONTINUE)
        if cross_peer.find("Resume saved party", enabled=True):
            cross_peer.press("Resume saved party", scroll=6)
    wait_network(cross_peer, "2 of 2 matches completed", rationale=NETWORK_CONTINUE, timeout=45)
    cross_peer.wait("2 of 2 completed matches scored", scroll=9)
    if public_result([cross_peer], "Standings", score) != standings_m2:
        raise AssertionError("Cumulative 2-game party standings changed after cross-platform peer restart")

    verify_lan(proof, baseline, len(devices))
    report["journeys"].append({
        "audit": "party-night-2game-progression",
        "host_platform": host.platform,
        "layout": [d.platform for d in devices],
        "standings_m1_count": len(standings_m1),
        "standings_m2_count": len(standings_m2),
        "checks": [
            "mixed-2-android-2-ios",
            "ready-unready-ready-toggle",
            "2-game-playlist-progression",
            "cumulative-scoreboard-agreed",
            "cross-platform-peer-restart-retained",
            "native-discovery-and-directed-tcp",
        ],
    })
