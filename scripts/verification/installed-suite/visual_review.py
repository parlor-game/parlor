"""Capture the public visual matrix from the exact installed debug packages."""

import hashlib
from itertools import product
import re
import struct
import time

from lobbies import BY_ID, GAMES, NETWORK_CONTINUE, ROOM_CODE, catalog, wait_network
from scenarios import GAMES_TAB, PUBLIC_HEADING, public_nodes, set_visual
from social import PLAYERS, finish_story, observed_nodes, start_story
from ui_driver import folded_label, labels, matching
from viewports import write_json

VARIANTS = tuple(product(("en", "ar"), ("light", "dark"), ("default", "large")))
SCREEN_NAMES = (
    "settings", "home-catalog", "profile", "profile-editing",
    *(f"{game.id}-setup" for game in GAMES),
    "name-input", "join-lobby", "host-lobby",
    "party-entry", "party-night", "party-playlist-editor",
    "results-share-card",
)
BACK = r"Back|رجوع|Return to the home screen\.|العودة إلى الشاشة الرئيسية\."
PARTY = ("Party room", "غرفة جماعية")
INVITATION = re.compile(rf"\b{ROOM_CODE}\b|parlor://|Room QR code|رمز QR|ROOM CODE|كود الأوضة")
RESULT_PRIVATE = re.compile(r"\b(?:dossier|alibi|motive|credential|secret)\b|ملفك الشخصي|الدوافع|الحجج", re.I)


def png_dimensions(png):
    if len(png) < 33 or png[:16] != b"\x89PNG\r\n\x1a\n\x00\x00\x00\x0dIHDR":
        raise AssertionError("Expected a native PNG with a valid IHDR")
    return list(struct.unpack_from(">II", png, 16))


def visible_nodes(device):
    return observed_nodes(device, visible_only=True, include_hidden=False)


def has_invitation(nodes, code=None):
    return any(INVITATION.search(value) or (code and code in value)
               for node in nodes for value in labels(node))


def has_result_private(nodes):
    return any(RESULT_PRIVATE.search(value) or any(name in value for name in PLAYERS)
               for node in nodes for value in labels(node))


def validate_screen(nodes, marker, *, code=None, results=False, forbidden=None):
    if not matching(nodes, marker):
        raise AssertionError("Expected the requested localized screen to be visible")
    if forbidden and matching(nodes, forbidden):
        raise AssertionError("Unexpected screen remained visible in the screenshot")
    if has_invitation(nodes, code):
        raise AssertionError("Invitation may be visible in the screenshot")
    if results and has_result_private(nodes):
        raise AssertionError("Private story material may be visible in the result screenshot")


def results_view(device, heading):
    for _ in range(14):
        nodes = visible_nodes(device)
        if matching(nodes, heading) and not has_result_private(nodes):
            return
        device.scroll("down")
    device.wait(heading, scroll=8)


def lobby_view(device, marker):
    # First observe the real code in the lobby. Then scroll the invitation
    # completely offscreen before exporting any image of that lobby.
    code = None
    for direction in ("down", "up"):
        for _ in range(8):
            codes = {value for node in visible_nodes(device) for value in labels(node)
                     if re.fullmatch(ROOM_CODE, value)}
            if len(codes) == 1:
                code = codes.pop()
                break
            device.scroll(direction)
        if code is not None:
            break
    if code is None:
        raise AssertionError("Expected one visible invitation code in the hosted lobby")
    for _ in range(16):
        nodes = visible_nodes(device)
        if matching(nodes, marker) and not has_invitation(nodes, code):
            if getattr(device, "platform", None) == "ios":
                # Wait past iOS rubber-band overscroll bounce so the invitation card
                # does not spring back into view before capture_screen validates it (#406).
                time.sleep(0.65)
                settled = visible_nodes(device)
                if not (matching(settled, marker) and not has_invitation(settled, code)):
                    device.scroll("down")
                    continue
            return code
        device.scroll("down")
    seen = device._public_visible_sample() if hasattr(device, "_public_visible_sample") else []
    sample = f" (visible={seen})" if seen else ""
    raise AssertionError(f"A public lobby viewport could not be isolated from the invitation{sample}")


def capture_screen(device, destination, marker, pixels, *, points=None, **guard):
    validate_screen(visible_nodes(device), marker, **guard)
    if getattr(device, "platform", None) == "ios":
        # Allow x86sim single-thread Lavapipe enough time to present a fresh frame on large viewports.
        time.sleep(0.5)
    wait_stable = 400 if getattr(device, "platform", None) == "ios" else 200
    capture = None
    for attempt in range(3):
        try:
            capture = device.ui.screenshot(wait_stable_ms=wait_stable, bind_snapshot=True, timeout_ms=8000)
        except Exception as error:
            if (attempt < 2 and type(error).__name__ == "ClientError"
                    and getattr(error, "code", None) in {"driver_error", "driver_timeout", "driver_not_ready"}):
                time.sleep(1.0)
                continue
            raise
        if capture.get("stable") and capture.get("snapshot_id"):
            break
        if attempt < 2:
            time.sleep(0.5)
    if not capture or not capture.get("stable") or not capture.get("snapshot_id"):
        raise AssertionError("Screenshot did not stabilize with native accessibility")
    validate_screen(visible_nodes(device), marker, **guard)
    png = capture["png"]
    actual = png_dimensions(png)
    allowed = [pixels] + ([points] if device.platform == "ios" and points else [])
    if actual not in allowed:
        raise AssertionError(f"Native screenshot dimensions {actual} differ from the selected viewport {allowed}")
    destination.parent.mkdir(parents=True, exist_ok=True)
    temporary = destination.with_suffix(".tmp")
    temporary.write_bytes(png)
    temporary.replace(destination)
    return hashlib.sha256(png).hexdigest()


def capture_variant(device, language, theme, capture):
    ar = language == "ar"

    def localized(en, arabic):
        return arabic if ar else en

    party = folded_label(localized(*PARTY))
    set_visual(device, language, theme, return_to_games=False)
    settings_marker = localized(r"Appearance|Reduce motion", r"المظهر|تقليل الحركة")
    settings = localized(r"Changes apply immediately and stay on this device\.",
                         r"تُطبّق التغييرات فورًا وتبقى على هذا الجهاز\.")
    # Explicitly verify a Settings-only marker before capturing settings.png so
    # a delayed tab switch can never snap the Home catalog.
    device.wait(settings_marker, scroll=6)
    # The appearance picker may be below the fold at large text sizes.
    scrolled_settings = False
    for _ in range(12):
        nodes = visible_nodes(device)
        if matching(nodes, settings) and matching(nodes, settings_marker):
            break
        if matching(nodes, settings):
            break
        device.scroll("up")
        scrolled_settings = True
    if not matching(visible_nodes(device), settings_marker):
        device.wait(settings_marker, scroll=6)
    if getattr(device, "platform", None) == "ios" and not scrolled_settings:
        # On tall iOS viewports (e.g. iPhone 17 Pro Max at default font scale),
        # all Settings controls fit without scrolling and selecting English/Light
        # on a fresh simulator causes no scroll or palette change, so x86sim's
        # IOSurface can still present the prior Home frame. Trigger a top-edge
        # bounce scroll so CAMetalLayer + UITabBar commit a fresh Settings frame.
        device.scroll("up")
        time.sleep(0.8)
    library = rf"{folded_label(localized('Game library', 'مكتبة الألعاب'))}|{folded_label(localized('All games', 'كل الألعاب'))}"
    capture("settings", settings_marker, forbidden=library)
    device.press(GAMES_TAB)
    device.wait(library, scroll=4)
    capture("home-catalog", library)
    profile = localized(r"Play as a guest or save a name for nearby rooms\.|Your name is saved on this device\.",
                        r"العب كضيف أو احفظ اسمًا للغرف القريبة\.|يُحفظ اسمك على هذا الجهاز\.")
    device.press(localized(r"^Profile$|Open profile\.", r"^الملف الشخصي$|افتح الملف الشخصي\."))
    device.wait(profile, scroll=4)
    capture("profile", profile)
    display_name = localized("Display name", "اسم العرض")
    save_name = localized("Save name", "احفظ الاسم")
    device.field(display_name, device.name, clear=True, scroll=6)
    device.wait(save_name, enabled=True, scroll=4)
    capture("profile-editing", save_name)
    device.press(GAMES_TAB)

    for game in GAMES:
        catalog(device, game, language)
        public_nodes(device, game, language)
        capture(f"{game.id}-setup", PUBLIC_HEADING[language])
        device.press(BACK, scroll=5)

    name = localized("Your name", "اسمك")
    rationale = localized(NETWORK_CONTINUE, r"متابعة|تابع وأعد تنفيذ عملية الشبكة المحلية الفعلية\.")
    catalog(device, BY_ID["word-impostor"], language)
    device.press(localized(rf"{folded_label('Join a room')}|{folded_label('Join with a code')}|Enter the host's room code to join their table\.",
                           rf"{folded_label('انضم إلى غرفة')}|{folded_label('انضم برمز')}|أدخل رمز المضيف للدخول إلى طاولته\."), scroll=5)
    advance = localized(r"Continue to Code|Save your name and continue to enter (?:a|the) room code\.",
                        r"المتابعة إلى الرمز|احفظ اسمك وتابع لإدخال رمز الغرفة\.")
    wait_network(device, advance, rationale=rationale)
    device.field(name, device.name, clear=True)
    device.wait(advance, scroll=5)
    capture("name-input", advance)
    device.press(advance, scroll=5)
    join_title = localized("Join with a code", "الانضمام برمز")
    device.wait(join_title)
    capture("join-lobby", join_title)
    device.press(rf"{BACK}|Cancel|إلغاء", scroll=4)

    catalog(device, BY_ID["ghamza"], language)
    device.press(localized(rf"{folded_label('Host a room')}|Open a room and show a code your friends can join\.",
                           rf"{folded_label('استضف غرفة')}|افتح غرفة وأظهر الرمز لأصدقائك للانضمام\."), scroll=5)
    advance = localized(r"Continue to Table|Save your name and continue to set up your table\.",
                        r"المتابعة إلى الطاولة|احفظ اسمك وتابع لإعداد طاولتك\.")
    wait_network(device, advance, rationale=rationale)
    device.field(name, device.name, clear=True)
    device.press(advance, scroll=5)
    wait_network(
        device,
        localized(r"Your room is open|YOUR ROOM IS OPEN|ROOM CODE|Start with 1 player",
                  r"غرفتك مفتوحة|كود الأوضة|رمز الغرفة|ابدأ بلاعب واحد \([1١]\)"),
        timeout=50,
    )
    host_marker = localized(
        r"Make it your game|Rule presets|Players · 1|Circle settings|LIVES PER GUEST|ROUNDS|5 rounds|Start in three steps|Hide details",
        r"إعداد لعبتك|إعدادات القواعد المحفوظة|اللاعبين · [1١]|إعدادات الدائرة|المحاولات|الجولات|[5٥] جولات|ابدأ في ثلاث خطوات|اخفي التفاصيل",
    )
    full_rules = localized("Full rules", "القواعد كاملة")
    try:
        host_code = lobby_view(device, host_marker)
    except AssertionError:
        # On very tall viewports (e.g. iPhone 17 Pro Max 956pt at default font scale in Arabic),
        # the collapsed 1-player hosted lobby can be shorter than invitation_bottom + viewport_height,
        # so the invitation card remains in view even at max scroll. Expanding inline "Full rules"
        # adds genuine lobby content height so the invitation scrolls completely offscreen.
        device.press(full_rules, scroll=6)
        host_code = lobby_view(device, host_marker)
    capture("host-lobby", host_marker, code=host_code)
    device.press(localized("Leave", "خروج"), scroll=24)

    device.press(party, scroll=6)
    device.press(localized("Host party", "استضف حفلة"), scroll=4)
    create_party = localized("Create party", "أنشئ غرفة")
    device.field(localized("Your player name", "اسمك في اللعب"), device.name, clear=True)
    device.wait(create_party, scroll=18)
    capture("party-entry", create_party)
    device.press(create_party, scroll=18)
    party_lobby_ready = localized(
        r"ROOM CODE|Invite players|Make a playlist|Edit playlist",
        r"كود الأوضة|رمز الغرفة|دعوة اللاعبين|أنشئ قائمة لعب|عدّل قائمة اللعب",
    )
    wait_network(device, party_lobby_ready, rationale=rationale, timeout=50)
    party_marker = localized(
        r"Start game|Start Party Night|Make a playlist|Edit playlist|Change game|View game rules|Leave party",
        r"ابدأ اللعبة|ابدأ الليلة الجماعية|أنشئ قائمة لعب|عدّل قائمة اللعب|تغيير اللعبة|عرض قواعد اللعبة|مغادرة الغرفة",
    )
    editor_marker = localized("Make a playlist|Edit playlist", "أنشئ قائمة لعب|عدّل قائمة اللعب")
    rules_button = localized("View game rules", "عرض قواعد اللعبة")
    back_to_party = localized("Back to party", "العودة إلى المجموعة")
    playlist_open = localized(
        rf"{back_to_party}|Add games in the order.*|Save playlist",
        rf"{back_to_party}|أضف الألعاب بالترتيب.*|احفظ قائمة اللعب",
    )
    try:
        party_code = lobby_view(device, party_marker)
        capture("party-night", party_marker, code=party_code)
    except AssertionError:
        # On very tall viewports (e.g. iPhone 17 Pro Max 956pt at default font scale),
        # a 1-player Party lobby is shorter than invitation_bottom + viewport_height,
        # so the room-code card stays in view at max scroll. Open the public Party
        # game rules subpage (zero room code, distinct from the playlist editor) for
        # the party-night capture, then return to the Party lobby before opening the
        # playlist editor.
        time.sleep(0.8)
        for attempt in range(2):
            if matching(visible_nodes(device), back_to_party):
                break
            rules_scroll = 0 if attempt and device.find(rules_button, enabled=True) else 8
            device.press(rules_button, scroll=rules_scroll)
            time.sleep(0.6)
            if matching(visible_nodes(device), back_to_party):
                break
        device.wait(back_to_party, scroll=8)
        capture("party-night", back_to_party)
        device.press(back_to_party, scroll=12)
        wait_network(device, party_lobby_ready, rationale=rationale, timeout=20)
    for attempt in range(2):
        if matching(visible_nodes(device), playlist_open):
            break
        editor_scroll = 0 if attempt and device.find(editor_marker, enabled=True) else 8
        device.press(editor_marker, scroll=editor_scroll)
        time.sleep(0.6)
        if matching(visible_nodes(device), playlist_open):
            break
    device.wait(playlist_open, scroll=8)
    capture("party-playlist-editor", playlist_open)
    device.press(back_to_party, scroll=12)
    leave_party = localized("Leave party", "مغادرة الغرفة")
    leave_confirm = localized(r"Leave this party\?", "هل تريد مغادرة الغرفة؟")
    device.wait(rf"{party_lobby_ready}|{leave_party}", scroll=8)
    device.press(leave_party, scroll=12)
    try:
        device.wait(leave_confirm, timeout=10)
    except AssertionError:
        # On tall iOS viewports the entire 1-player Party lobby fits without
        # scrolling, so an initial downward-swipe bounce before tapping Leave party
        # can swallow the tap; retry once in place without scrolling.
        if not device.find(leave_party, enabled=True):
            raise
        device.press(leave_party, scroll=0)
        device.wait(leave_confirm)
    device.press(leave_party, scroll=4)
    device.wait(party, scroll=8)

    start_story(device, language)
    finish_story(device, language)
    heading = localized("Whodunit match highlights", "ملخص مباراة من القاتل")
    results_view(device, heading)
    capture("results-share-card", heading, results=True)
    device.wait(localized("Share summary|Share the public results summary",
                          "مشاركة الملخص|مشاركة ملخص النتائج العامة"), enabled=True, scroll=8)


def visual_review(device, reset, evidence, viewport, installed, report):
    manifest_path = evidence / "manifest.json"
    captures = []
    manifest = {"status": "failed", "device": viewport, "installed": installed, "captures": captures}
    expected = {f"{device.platform}/{viewport['viewport']}/{language}-{theme}-{scale}/{screen}.png"
                for language, theme, scale in VARIANTS for screen in SCREEN_NAMES}
    try:
        if viewport["platform"] != device.platform:
            raise AssertionError("Viewport receipt belongs to another platform")
        for language, theme, scale in VARIANTS:
            variant = f"{language}-{theme}-{scale}"
            manifest["active_variant"] = variant
            font = device.font(scale)
            # Reset clears the prior match and preferences. Relaunch reads
            # the OS font setting on a clean, verified installation.
            reset()

            def capture(screen, marker, **guard):
                path = f"{device.platform}/{viewport['viewport']}/{variant}/{screen}.png"
                manifest["active_screen"] = screen
                if path not in expected or path in report["captures"]:
                    raise AssertionError("Unexpected or duplicate visual matrix entry")
                sha256 = capture_screen(device, evidence / path, marker, viewport["pixels"],
                                        points=viewport.get("points"), **guard)
                captures.append({"path": path, "screen": screen, "locale": language, "theme": theme,
                                 "scale": scale, "font_readback": font, "pixels": viewport["pixels"],
                                 "sha256": sha256})
                report["captures"].append(path)
                write_json(manifest_path, manifest)

            capture_variant(device, language, theme, capture)
        if set(report["captures"]) != expected:
            raise AssertionError("Incomplete visual review matrix")
        del manifest["active_variant"], manifest["active_screen"]
        manifest["status"] = "passed"
    finally:
        write_json(manifest_path, manifest)
