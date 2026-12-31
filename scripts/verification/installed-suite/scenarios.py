"""Installed-app verification routes and their evidence boundaries."""

import itertools
import json
import re
import time

import matches
from lobbies import (BY_ID, GAMES, NETWORK_CONTINUE, PRIVATE, REJOIN, ROOM_CODE, WAIT_START, assert_covered,
                     catalog, code_on, disabled, invitation, join, join_party, open_host, public_result,
                     start_button, wait_network)
from ui_driver import folded_label, labels, matching

PARTY_ROOM = folded_label("Party room")
PARTY_START = r"Start game|Start Party Night"

PRESETS = {
    "ghamza": ("2 lives", "1 round"),
    "word-impostor": ("1 round", "Movies"),
    "egyptian-dominoes": ("Teams",),
}
UNSUPPORTED_PRESETS = ("whodunit", "mafia", "last-light")
STARTED = {
    "whodunit": (r"Continue|Advance from the public intro to the rules briefing\.|Listen carefully|"
                 r"The host is reviewing the table rules.*|Hold tight|Press and hold the wax seal to reveal your dossier\."),
    "mafia": r"Your role|Got it [—–-] hide screen|Reveal(?: Role| private screen for .+)?|Everyone needs to see their role before the night begins\.",
    "last-light": r"Show hand|For your eyes only\.",
    "word-impostor": r"Reveal my secret",
    "ghamza": r"Reveal my role",
    "egyptian-dominoes": r"Show my tiles",
}
AWAY = r"A player is away|Waiting for .+ to (?:reconnect|return\..*)|(?:.+ disconnected.*)|Reconnecting safely|Waiting for the table to reconnect"
SETTINGS = r"Settings|الإعدادات|Open settings\.|افتح الإعدادات\."
GAMES_TAB = r"Games|الألعاب|Open the game library\.|افتح مكتبة الألعاب\."


def saved_preset_after_restart(host, game, *, lobby_open=False):
    if not lobby_open:
        open_host(host, game)
    for choice in PRESETS[game.id]:
        host.press(choice, scroll=8)
    host.wait("Restore default rules", scroll=5)
    host.press("Save these rules", scroll=8)
    try:
        host.wait("Delete saved rules", scroll=8)
    except AssertionError:
        # Saving rules is idempotent and disables "Save these rules" once persisted; retry once in
        # place only if the button is still enabled (e.g. a lost tap under x86sim, run 49094979413).
        if not host.find("Save these rules", enabled=True):
            raise
        host.press("Save these rules")
        host.wait("Delete saved rules", scroll=8)
    before, after = host.restart()
    open_host(host, game)
    host.wait("Delete saved rules", scroll=8)
    host.assert_absent("Restore default rules")
    disabled(host, "Load saved rules")
    host.wait(r"Saved rules aren.t available for this game version or number of players\.", scroll=3)
    return {"previous_pid": before, "restarted_pid": after}


def delete_preset(host):
    host.press("Delete saved rules", scroll=5)
    try:
        host.absent_until_stable("Load saved rules|Delete saved rules")
    except AssertionError:
        # Deleting saved rules is idempotent and removes both controls once persisted; retry once
        # in place only if "Delete saved rules" is still enabled on screen.
        if not host.find("Delete saved rules", enabled=True):
            raise
        host.press("Delete saved rules")
        host.absent_until_stable("Load saved rules|Delete saved rules")


def wait_started_seat(host, device, game, *, timeout=60):
    deadline = time.monotonic() + timeout
    scrolled = 0
    while time.monotonic() < deadline:
        if device.find(STARTED[game.id]):
            return
        if device.find(r"LOCAL NETWORK|Let Parlor find the room"):
            device.maybe(NETWORK_CONTINUE)
            time.sleep(0.5)
            continue
        if game.id == "whodunit":
            paused = device is host and bool(host.find(matches.WHODUNIT_HOST_PAUSED))
            if paused or (device is not host and device.find(matches.WHODUNIT_PEER_PAUSED)):
                matches.resume_whodunit_if_host_paused(host)
                time.sleep(0.3)
                continue
        if scrolled < 3:
            device.scroll("down")
            scrolled += 1
        time.sleep(0.3)
    device.wait(STARTED[game.id], scroll=1, timeout=1)


def confirm_game_setup(host, game):
    """Confirm game-owned post-lobby setup when a match opens in its own setup phase."""
    if game.id == "mafia":
        host.press(r"Start game|Start the Mafia game with these settings", scroll=4)


def wait_started(devices, game, *, timeout=60):
    host = devices[0]
    for device in devices:
        wait_started_seat(host, device, game, timeout=timeout)


LOBBY_SETTINGS_LABELS = {
    "word-impostor": "wi-lobby-settings",
    "ghamza": "ghamza-lobby-settings",
    "egyptian-dominoes": "domino-lobby-settings",
}


def standalone(devices, game, report, *, preset=False, reset_guests=None, on_lobby_settings=None, on_phase=None):
    host = devices[0]
    teams = preset and game.id == "egyptian-dominoes"
    if teams:
        if len(devices) != 4 or reset_guests is None:
            raise ValueError("Dominoes Teams preset requires four seats and fresh guest routes")
        open_host(host, game)
        code = code_on(host)
        for device in devices[1:]:
            join(host, device, game, code)
    if preset:
        report["restart"] = saved_preset_after_restart(host, game, lobby_open=teams)
        report["checks"].extend(["save", "process-restart", "incompatible-roster"])
        if teams:
            reset_guests()
        for _ in range(6):
            host.scroll("up")
    else:
        open_host(host, game)
    code = code_on(host)
    invitation(host, code, game)
    report["checks"].append("standalone-qr")
    for seat, device in enumerate(devices[1:], 2):
        join(host, device, game, code)
        if teams and seat < 4:
            disabled(host, "Load saved rules")
    if teams:
        report["checks"].append("teams-saved-at-four-and-load-blocked-at-one-two-three")
    report["checks"].append("named-admission")
    start = start_button(game, len(devices))
    host.wait(start, enabled=True, scroll=4)
    for device in devices[1:]:
        device.wait(WAIT_START, scroll=3)
    assert_covered(devices)
    if preset:
        host.press("Load saved rules", scroll=8)
        try:
            host.wait("Restore default rules", scroll=8)
        except AssertionError:
            if not host.find("Load saved rules", enabled=True):
                raise
            host.press("Load saved rules")
            host.wait("Restore default rules", scroll=8)
        delete_preset(host)
        report["checks"].extend(["load-legal-roster", "delete-keeps-active-selection"])
    if on_lobby_settings is not None and game.id in LOBBY_SETTINGS_LABELS:
        on_lobby_settings(LOBBY_SETTINGS_LABELS[game.id], devices)
    host.press(start, scroll=6)
    if on_phase is not None and game.id == "mafia":
        host.wait(r"Start game|Start the Mafia game with these settings", scroll=6)
        on_phase("mafia-lan-setup", devices)
    confirm_game_setup(host, game)
    wait_started(devices, game, timeout=60)
    report["checks"].append("all-installed-seats-started")


def recover(devices, game, *, party):
    host = devices[0]
    peer = next((device for device in devices[1:] if device.platform != host.platform), devices[1])
    before = peer.tag()
    peer.action("app.terminate", id=peer.app_id)
    if not before or peer.action("app.status", id=peer.app_id)["running"]:
        raise AssertionError("Peer process did not terminate")
    host.wait(AWAY if not party else rf"{AWAY}|{peer.name} · Reconnecting", scroll=3, timeout=60)
    peer.action("app.launch", id=peer.app_id)
    peer.ready()
    if not peer.tag() or peer.tag() == before:
        raise AssertionError("Recovered peer did not start a new process")
    deadline = time.monotonic() + 70
    while time.monotonic() < deadline:
        if peer.find(r"LOCAL NETWORK|Let Parlor find the room"):
            peer.maybe(NETWORK_CONTINUE)
            time.sleep(0.5)
            continue
        if peer.find(STARTED[game.id]):
            return
        if game.id == "whodunit" and peer.find(matches.WHODUNIT_PEER_PAUSED):
            matches.resume_whodunit_if_host_paused(host)
            time.sleep(0.3)
            continue
        if peer.maybe(r"Resume saved party" if party else REJOIN):
            break
        if party and peer.maybe(PARTY_ROOM):
            wait_network(peer, "Resume saved party", rationale=NETWORK_CONTINUE)
            peer.press("Resume saved party", scroll=4)
            break
        time.sleep(0.3)
    if peer.find(r"LOCAL NETWORK|Let Parlor find the room"):
        peer.maybe(NETWORK_CONTINUE)
        time.sleep(0.5)
    wait_started_seat(host, peer, game, timeout=40)


def assert_preset(devices, game, root):
    if game.id == "ghamza":
        for device in devices:
            device.wait(r"ROUND 1 / 1", scroll=2)
            device.press("Reveal my role", scroll=3)
            device.press("I know my role · cover it", scroll=3)
        for device in devices:
            device.wait(r".+ · Lives left: 2|Lives left · 2", scroll=5)
    elif game.id == "word-impostor":
        for device in devices:
            device.wait(r"ROUND 1 / 1", scroll=2)
        matches.word(devices, matches.word_bank(root, "movies"))
    elif game.id == "egyptian-dominoes":
        for seat, device in enumerate(devices):
            own_team = 1 + seat % 2
            device.wait(f"Team {own_team} · Shared points: 0 · Your team", scroll=10)
            device.wait(f"Team {3 - own_team} · Shared points: 0", scroll=10)
            for first, second in ((0, 2), (1, 3)):
                members = f"{devices[first].name} · {devices[second].name}"
                device.wait(re.escape(members), scroll=10)
            device.wait(r"Your tiles are covered\.", scroll=10)
            device.assert_absent(matches.DOMINO_TILE)


def play(devices, game, root, *, on_whodunit_round=None, on_phase=None):
    phase_kwargs = {"on_phase": on_phase} if on_phase is not None else {}
    if game.id == "word-impostor":
        matches.word(devices, matches.word_bank(root), **phase_kwargs)
    elif game.id == "whodunit":
        kwargs = {**phase_kwargs}
        if on_whodunit_round is not None:
            kwargs["on_round_ready"] = on_whodunit_round
        matches.whodunit(devices, **kwargs)
    else:
        {
            "mafia": matches.mafia, "last-light": matches.last_light,
            "ghamza": matches.ghamza, "egyptian-dominoes": matches.dominoes,
        }[game.id](devices, **phase_kwargs)


def select_party_game(host, game):
    """Select `game` on PartyEntry; skip pressing if it is already selected (disabled button)."""
    selected = rf"Selected · {re.escape(game.title)}"
    host.wait(rf"{selected}|{re.escape(game.title)}", scroll=6)
    if host.find(selected):
        return
    host.press(re.escape(game.title), scroll=6)
    host.wait(selected, scroll=4)


def party_match(devices, game, root, report):
    host = devices[0]
    host.press(PARTY_ROOM, scroll=6)
    wait_network(host, "Your player name", rationale=NETWORK_CONTINUE)
    host.press("Host party", scroll=4)
    host.field("Your player name", host.name, clear=True)
    select_party_game(host, game)
    host.press("Create party", scroll=6)
    wait_network(host, "Connected")
    host.wait("Invite players", scroll=4)
    code = code_on(host)
    invitation(host, code)
    for device in devices[1:]:
        join_party(host, device, code)
    host.press("Make a playlist|Edit playlist", scroll=9)
    host.press(rf"Add {re.escape(game.title)}", scroll=8)
    host.press("Save playlist", scroll=8)
    host.wait(rf"Next game · {re.escape(game.title)}", scroll=8)
    for device in devices[1:]:
        device.press("Ready", scroll=8, exact=True)
        device.wait("Not ready", scroll=4, exact=True)
    assert_covered(devices)
    host.press(PARTY_START, scroll=8)
    confirm_game_setup(host, game)
    wait_started(devices, game, timeout=60)
    play(devices, game, root)
    report["checks"].extend(["party-qr", "party-match-public-outcome"])
    if game.id == "whodunit":
        host.press(r"Continue|Acknowledge the reveal and continue to post-game\.", scroll=5)
    host.press(r"Back to party|Back to room|Retry return to party|Leave circle|Leave table|Leave party|"
               r"Play again · (?:new roles|reset scores)", scroll=7)
    count = "0" if game.id == "ghamza" else "1"
    for device in devices:
        device.wait("1 of 1 matches completed", scroll=9)
        if count == "1":
            device.wait("1 of 1 completed matches scored", scroll=9)
        else:
            device.assert_absent("Standings|1 of 1 completed matches scored")

    score = r".+ · Points: \d+ · Played: \d+"
    before = public_result(devices, "Standings", score) if count == "1" else set()
    report["checks"].append("party-score-and-playlist-agree")
    # A resumed seat must still observe the completed playlist. This is distinct
    # from the in-match reconnect tested in the standalone leg.
    peer = next((device for device in devices[1:] if device.platform != host.platform), devices[1])
    peer.restart()
    if not peer.find("1 of 1 matches completed"):
        if not peer.find("Resume saved party", enabled=True):
            peer.press(PARTY_ROOM, scroll=6)
        wait_network(peer, "1 of 1 matches completed|Resume saved party", rationale=NETWORK_CONTINUE)
        if peer.find("Resume saved party", enabled=True):
            peer.press("Resume saved party", scroll=6)
    peer.wait("1 of 1 matches completed", scroll=9, timeout=45)
    if count == "1":

        peer.wait("1 of 1 completed matches scored", scroll=9)
        if public_result([peer], "Standings", score) != before:
            raise AssertionError("Party standings changed after process recreation")
    else:
        peer.assert_absent("Standings|1 of 1 completed matches scored")
    report["checks"].append("party-score-retained-after-peer-restart")


def set_language(device, language):
    device.press(SETTINGS, scroll=0)
    device.wait(r"Appearance|المظهر|Reduce motion|تقليل الحركة", scroll=6)
    device.press("English" if language == "en" else "العربية", scroll=5)


def _decode_png_rgb_rows(png):
    import struct
    import zlib

    if len(png) < 33 or png[:8] != b"\x89PNG\r\n\x1a\n":
        return None
    pos, width, height, color_type, idat = 8, 0, 0, None, bytearray()
    while pos + 8 <= len(png):
        length, chunk_type = struct.unpack_from(">I4s", png, pos)
        pos += 8
        data = png[pos:pos + length]
        pos += length + 4
        if chunk_type == b"IHDR":
            width, height, bit_depth, color_type, comp, filt, interlace = struct.unpack(">IIBBBBB", data)
            if bit_depth != 8 or color_type not in (2, 6) or comp != 0 or filt != 0 or interlace != 0:
                return None
        elif chunk_type == b"IDAT":
            idat.extend(data)
        elif chunk_type == b"IEND":
            break
    if width <= 0 or height <= 0 or color_type is None:
        return None
    bpp = 3 if color_type == 2 else 4
    stride = width * bpp
    raw = zlib.decompress(bytes(idat))
    if len(raw) < height * (stride + 1):
        return None
    rows = []
    prev = bytearray(stride)
    offset = 0
    for _ in range(height):
        flt = raw[offset]
        offset += 1
        row = bytearray(raw[offset:offset + stride])
        offset += stride
        if flt == 1:
            for i in range(bpp, stride):
                row[i] = (row[i] + row[i - bpp]) & 0xFF
        elif flt == 2:
            for i in range(stride):
                row[i] = (row[i] + prev[i]) & 0xFF
        elif flt == 3:
            for i in range(stride):
                left = row[i - bpp] if i >= bpp else 0
                row[i] = (row[i] + ((left + prev[i]) >> 1)) & 0xFF
        elif flt == 4:
            for i in range(stride):
                a = row[i - bpp] if i >= bpp else 0
                b = prev[i]
                c = prev[i - bpp] if i >= bpp else 0
                p = a + b - c
                pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
                pr = a if pa <= pb and pa <= pc else (b if pb <= pc else c)
                row[i] = (row[i] + pr) & 0xFF
        elif flt != 0:
            return None
        rows.append(row)
        prev = row
    return width, height, bpp, rows


def _screenshot_matches_theme(device, theme):
    # AXe v2.1.1 omits UIAccessibilityTraitSelected from describe-ui JSON; verify
    # the real rendered canvas luminance on iOS when selection traits are absent.
    capture = device.ui.screenshot(wait_stable_ms=200, bind_snapshot=False, timeout_ms=8000)
    png = capture.get("png") if isinstance(capture, dict) else None
    decoded = _decode_png_rgb_rows(png) if isinstance(png, (bytes, bytearray)) else None
    if decoded is None:
        return False
    width, height, bpp, rows = decoded
    samples = []
    for y_frac in (0.14, 0.25, 0.50, 0.78):
        y = min(height - 1, max(0, int(height * y_frac)))
        row = rows[y]
        for x_frac in (0.02, 0.98):
            x = min(width - 1, max(0, int(width * x_frac)))
            base = x * bpp
            r, g, b = row[base], row[base + 1], row[base + 2]
            samples.append(0.2126 * r + 0.7152 * g + 0.0722 * b)
    mean_luma = sum(samples) / len(samples)
    return mean_luma >= 160.0 if theme == "light" else mean_luma <= 65.0


def set_visual(device, language, theme, *, return_to_games=True):
    set_language(device, language)
    theme_label = {("en", "light"): "Light", ("en", "dark"): "Dark",
                   ("ar", "light"): "فاتح", ("ar", "dark"): "داكن"}[language, theme]
    device.press(theme_label, scroll=6)
    deadline = time.monotonic() + 8
    while time.monotonic() < deadline:
        selection = matching(device.tree()["nodes"], theme_label)
        if any({"selected", "checked"}.intersection(node.get("states", [])) for node in selection):
            break
        if device.platform == "ios" and selection and _screenshot_matches_theme(device, theme):
            break
        time.sleep(0.25)
    else:
        raise AssertionError("Appearance selector did not report the requested theme")
    if return_to_games:
        device.press(GAMES_TAB, scroll=0)


PUBLIC_HEADING = {
    "en": r"GAME SETUP|Nearby phones|Return to the home screen\.",
    "ar": r"إعداد اللعبة|هواتف قريبة|العودة إلى الشاشة الرئيسية\.",
}
FORBIDDEN_CAPTURE = rf"{PRIVATE}|ROOM CODE|رمز الغرفة|Room QR code|parlor://.*"


def public_nodes(device, game, language):
    snapshot = device.tree("full")
    nodes = snapshot["nodes"]
    title = re.escape(game.title if language == "en" else game.arabic)
    if not matching(nodes, PUBLIC_HEADING[language]) or not matching(nodes, title):
        raise AssertionError("Expected the requested public game setup screen")
    if matching(nodes, FORBIDDEN_CAPTURE) or any(
        re.fullmatch(ROOM_CODE, label) for node in nodes for label in labels(node)
    ):
        raise AssertionError("Private or invitation UI cannot be exported")
    safe = {"label", "name", "text", "role", "states", "bounds", "enabled", "visible"}
    return [{key: value for key, value in node.items() if key in safe} for node in nodes]


def catalog_failure(device, output, game):
    """When a game card does not open, keep what the tap left on screen (its PNG and the visible nodes'
    labels and bounds), never when a private label, a room code or an invitation link is visible."""
    try:
        nodes = device.tree()["nodes"]
        texts = [text for node in nodes for text in labels(node)]
        if not nodes or matching(nodes, rf"{PRIVATE}|.*parlor://.*") or any(re.fullmatch(ROOM_CODE, text) for text in texts):
            return
        capture = device.ui.screenshot(wait_stable_ms=200, bind_snapshot=False, timeout_ms=8000)
        target = output / device.platform / "catalog-failure" / game.id
        target.mkdir(parents=True, exist_ok=True)
        (target / "home.png").write_bytes(capture["png"])
        safe = {"label", "role", "bounds", "enabled", "visible", "states"}
        (target / "home.json").write_text(json.dumps(
            [{key: value for key, value in node.items() if key in safe} for node in nodes],
            ensure_ascii=False, indent=2) + "\n")
    except Exception:  # noqa: BLE001 - the evidence never masks the catalog assertion
        return


def visual(device, output, report):
    for language, theme, size in itertools.product(("en", "ar"), ("light", "dark"), ("default", "large")):
        font = device.font(size)
        # Restart after the OS content size is set and verify the localized
        # setup heading on each captured route.
        try:
            device.restart()
        except AssertionError:
            if getattr(device, "platform", None) != "ios":
                raise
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
                    break
            else:
                raise AssertionError(f"{device.name}: expected a new app process after iOS font relaunch")
        set_visual(device, language, theme)
        for game in GAMES:
            try:
                catalog(device, game, language)
            except AssertionError:
                catalog_failure(device, output, game)
                raise
            public_nodes(device, game, language)
            if getattr(device, "platform", None) == "ios":
                time.sleep(0.5)
            wait_stable = 400 if getattr(device, "platform", None) == "ios" else 200
            capture = None
            for attempt in range(2):
                capture = device.ui.screenshot(wait_stable_ms=wait_stable, bind_snapshot=True)
                if capture.get("stable") and capture.get("snapshot_id"):
                    break
                if attempt == 0:
                    time.sleep(0.5)
            if not capture.get("stable") or not capture.get("snapshot_id"):
                raise AssertionError("Public screenshot did not stabilize with native accessibility")
            tree = public_nodes(device, game, language)
            target = output / device.platform / language / theme / size / game.id
            target.mkdir(parents=True)
            (target / "setup.png").write_bytes(capture["png"])
            (target / "setup.json").write_text(json.dumps(
                {"platform": device.platform, "language": language, "theme": theme,
                 "font_readback": font, "game": game.id, "nodes": tree}, ensure_ascii=False, indent=2) + "\n")
            report["captures"].append(str(target.relative_to(output)))
            # The system back gesture does not depend on localized labels.
            device.press(r"Back|رجوع|Return to the home screen\.|العودة إلى الشاشة الرئيسية\.", scroll=5)
