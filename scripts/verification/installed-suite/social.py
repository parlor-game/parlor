"""Installed content, profile, and native sharing journeys on disposable devices."""

import re
import time
from xml.etree import ElementTree

from lobbies import (BY_ID, CLASSIC_VOTE, HOST_NAME_CONFIRM, NETWORK_CONTINUE, PEER_NAME_CONFIRM,
                     ROOM_CODE, catalog, disabled, wait_network)
from matches import WHODUNIT_VERDICT, word_bank
from scenarios import GAMES_TAB, set_language
from ui_driver import folded_label, labels, matching

WHODUNIT = BY_ID["whodunit"]
WORD_IMPOSTOR = BY_ID["word-impostor"]
STORY = "The Last Dinner"
BUNDLED = folded_label("Bundled · Offline")
PASS_AND_PLAY = rf"{folded_label('Pass and Play')}|Start a pass-and-play session on this device\."
CONTINUE = r"Continue with this story"
RESET_PACK = "Reset repeat history"
PREFERRED = "Profile Lantern"
PLAYERS = (PREFERRED, "Avery Finch", "Drew Rowan", "Riley Pike", "Morgan Vale", "Quinn Reed")
PROFILE = r"Profile|Open profile\."
HOST = {"en": rf"{folded_label('Host a room')}|Open a room and show a code your friends can join\.",
        "ar": rf"{folded_label('استضف غرفة')}|افتح غرفة وأظهر الرمز لأصدقائك للانضمام\."}
JOIN = rf"{folded_label('Join a room')}|{folded_label('Join with a code')}|Enter the host's room code to join their table\."
BACK = r"Back|Return to the home screen\."
HOST_CONFIRM = {"en": HOST_NAME_CONFIRM,
                "ar": r"المتابعة إلى الطاولة|احفظ اسمك وتابع لإعداد طاولتك\."}
SHARE = "Share summary"
SHARE_DESCRIPTION = "Share the public results summary"
SHARE_PRIVACY_NOTE = "Public summary only — no player names, roles, or room codes."
HIGHLIGHTS = "Whodunit match highlights"
OUTCOME = r"The investigators win|The culprit wins"
INVESTIGATORS_WIN = r"The room has chosen correctly\."
WORD_STRINGS = "game-modes/word-impostor/src/commonMain/composeResources"
PRIVATE_WORD_UI = r"Your secret word|You are the Impostor|Reveal my secret|كلمتك السرية|إنت الإمبوستر|اكشف سري"


def open_name(device, game, language="en", *, host=True):
    catalog(device, game, language)
    device.press(HOST[language] if host else JOIN, scroll=5)
    rationale = (NETWORK_CONTINUE if language == "en"
                 else r"متابعة|تابع وأعد تنفيذ عملية الشبكة المحلية الفعلية\.")
    wait_network(device, HOST_CONFIRM[language] if host else PEER_NAME_CONFIRM, rationale=rationale)


def profile_before_match(device):
    device.press(PROFILE, scroll=4)
    device.wait("Matches played: 0", scroll=5)
    device.field("Display name", PREFERRED, clear=True, scroll=6)
    device.press("Save name", scroll=5)
    device.wait("Clear saved name", scroll=5)
    device.press(GAMES_TAB)
    for host in (True, False):
        open_name(device, WHODUNIT, host=host)
        device.wait(f"Seat label in room: {PREFERRED}", scroll=3)
        device.wait(HOST_NAME_CONFIRM if host else PEER_NAME_CONFIRM, enabled=True)
        device.press(BACK, scroll=3)


def story_library(device, used):
    catalog(device, WHODUNIT)
    device.press(PASS_AND_PLAY, scroll=5)
    device.wait("STORY LIBRARY")
    device.wait("Offline content packs", scroll=5)
    device.wait("Whodunit case collection · 7 items", scroll=5)
    device.wait(f"{used} of 7 used in this cycle", scroll=5)


def start_story(device, language="en", *, on_screen=None):
    arabic = language == "ar"
    if arabic:
        catalog(device, WHODUNIT, language)
        device.press(r"تمرير ولعب|ابدأ جلسة تمرير ولعب على هذا الجهاز\.", scroll=5)
        device.wait("مكتبة القصص")
    else:
        story_library(device, 0)
        disabled(device, RESET_PACK)
    device.press(r"الإنجليزية|English" if arabic else "English", scroll=5)
    device.press(folded_label(STORY), scroll=8)
    if not arabic:
        device.wait(BUNDLED, scroll=5)
        device.wait(r"Continue with The Last Dinner\.", scroll=8)
    device.press(r"المتابعة بهذه القصة|المتابعة بقصة The Last Dinner\." if arabic
                 else r"Continue with The Last Dinner\.|" + CONTINUE, scroll=8)
    mode_choice = (r"التصويت الكلاسيكي|اختر نمط التصويت الكلاسيكي وتابع إلى إعداد اللاعبين\."
                   if arabic else CLASSIC_VOTE)
    if on_screen is not None:
        device.wait(mode_choice, scroll=5)
        on_screen("whodunit-mode-select")
    device.press(mode_choice, scroll=5)
    device.wait(r"كم لاعبًا|HOW MANY PLAYERS", scroll=4)
    if on_screen is not None:
        on_screen("whodunit-player-count")
    device.press(r"^(?:متابعة|Continue|[6٦])$", scroll=6)
    for index, name in enumerate(PLAYERS, 1):
        device.field(rf"اللاعب [{index}{chr(0x660 + index)}]" if arabic else f"Player {index}", name, clear=True)
    if on_screen is not None:
        on_screen("whodunit-player-entry")
    device.press(r"ابدأ|أكّدوا الأسماء وانتقلوا إلى مقدمة القضية\." if arabic
                 else r"Begin|Confirm player names and continue to the case intro\.", scroll=5)
    device.wait(STORY, scroll=5)
    if on_screen is not None:
        on_screen("whodunit-public-intro")
    device.press(r"متابعة|الانتقال من المقدمة إلى شرح القواعد\." if arabic
                 else r"Continue|Advance from the public intro to the rules briefing\.", scroll=24)
    if on_screen is not None:
        device.wait(r"متابعة|الانتقال إلى البطاقة التالية\." if arabic
                    else r"Continue|Advance to the next briefing card\.", scroll=5)
        on_screen("whodunit-rules-briefing")


def center(node):
    bounds = node["bounds"]
    return {"x": int(bounds["x"] + bounds["width"] / 2), "y": int(bounds["y"] + bounds["height"] / 2)}


def finish_story(device, language="en", *, on_screen=None):
    arabic = language == "ar"

    def press(english, arabic_label, **kwargs):
        device.press(arabic_label if arabic else english, **kwargs)

    def pass_to(name, *, before_tap=None):
        title = folded_label(f"سلّموا الهاتف إلى {name}.") if arabic else folded_label(f"Pass to {name}.")
        device.wait(title, scroll=4)
        if before_tap is not None:
            before_tap()
        if not device.maybe(title):
            press(r"Continue", r"متابعة", scroll=4)

    begin_pattern = r"ابدأ التحقيق\.?" if arabic else r"Begin the Investigation\.?"
    continue_pattern = (r"متابعة|الانتقال إلى البطاقة التالية\." if arabic
                        else r"Continue|Advance to the next briefing card\.")
    for _ in range(8):
        if device.find(begin_pattern):
            break
        device.press(continue_pattern, scroll=5)
        time.sleep(0.35)
    device.press(begin_pattern, scroll=5)
    seal = (r"اضغط مطوّلًا على الختم الشمعي لكشف ملفك الشخصي\." if arabic
            else r"Press and hold the wax seal to reveal your dossier\.")
    for index, name in enumerate(PLAYERS):
        pass_to(name, before_tap=(lambda: on_screen("whodunit-character-handoff"))
                if index == 0 and on_screen is not None else None)
        device.wait(seal, scroll=4)
        node = next((node for node in matching(device.tree("full")["nodes"], seal) if node.get("bounds")), None)
        if node is None:
            raise AssertionError("Wax seal has no accessible bounds")
        for _ in range(2):
            device.action("pointer.long_press", **center(node), duration_ms=2600, settle=device._settle())
            time.sleep(0.5)
            if not device.find(seal):
                break
        press(r"I['’]m Done|Hide the dossier and pass the phone\.", r"انتهيت|إخفاء الملف وتمرير الهاتف\.", scroll=24)
        if index + 1 < len(PLAYERS):
            next_name = re.escape(PLAYERS[index + 1])
            press(rf"Hide the phone\. Pass to {next_name} when no one is watching\.",
                  rf"أخفِ الهاتف\. مرّره إلى {next_name} دون أن يراك أحد\.", scroll=4)
        else:
            press(r"Hide the phone\. Pass back to the table\.", r"أخفِ الهاتف\. ضعه على الطاولة\.", scroll=4)
    move_en = r"Move On|Advance from discussion to the next round or the vote\."
    move_ar = r"تابع|انتقل من النقاش إلى الجولة التالية أو التصويت\."
    move_pattern = move_ar if arabic else move_en
    clue_pattern = (r"اكشف الدليل|اكشف دليل هذه الجولة\." if arabic
                    else r"Reveal the Clue|Reveal this round's clue\.")
    vote_handoff = (folded_label(f"سلّموا الهاتف إلى {PLAYERS[0]}.") if arabic
                    else folded_label(f"Pass to {PLAYERS[0]}."))
    for round_index in range(4):
        press(r"Reveal the Clue|Reveal this round's clue\.", r"اكشف الدليل|اكشف دليل هذه الجولة\.", scroll=5)
        if round_index == 0 and on_screen is not None:
            device.wait(r"ابدأ النقاش|شغّل عداد النقاش\." if arabic
                        else r"Begin Discussion|Start the discussion timer\.", scroll=10)
            on_screen("whodunit-clue-reveal")
        press(r"Begin Discussion|Start the discussion timer\.", r"ابدأ النقاش|شغّل عداد النقاش\.", scroll=14)
        if round_index == 0 and on_screen is not None:
            device.wait(move_pattern, scroll=24)
            on_screen("whodunit-discussion")
        next_marker = vote_handoff if round_index == 3 else clue_pattern
        for _ in range(3):
            # Move On is pinned inside StickyActionBar; tap in-place (scroll=0) whenever it
            # is already visible so iOS clue-list momentum/overscroll never swallows the tap.
            move_scroll = 0 if device.find(move_pattern, enabled=True) else 24
            device.press(move_pattern, scroll=move_scroll)
            time.sleep(0.35)
            if device.find(next_marker) or not device.find(move_pattern):
                break
    for index, name in enumerate(PLAYERS):
        pass_to(name, before_tap=(lambda: on_screen("whodunit-vote-handoff"))
                if index == 0 and on_screen is not None else None)
        device.wait(rf"{name}، أدلِ بصوتك\." if arabic else rf"{name}, cast your vote\.")
        # Five votes for the first seat guarantee a unique tally even though
        # the culprit was assigned randomly.
        device.press(PLAYERS[1] if index == 0 else PLAYERS[0], scroll=10)
        press("Confirm accusation", "أكّد الاتهام", scroll=14)
    ar_win = r"اختارت الغرفة بشكل صحيح\."
    verdict = device.wait(rf"{ar_win}|أُدين بريء\." if arabic else WHODUNIT_VERDICT, scroll=8)
    if on_screen is not None:
        on_screen("whodunit-verdict-reveal")
    press(r"Continue|Acknowledge the reveal and continue to post-game\.",
          r"متابعة|تأكيد الكشف والمتابعة إلى ما بعد اللعبة\.", scroll=14)
    if on_screen is not None:
        device.wait("ملخص مباراة من القاتل" if arabic else HIGHLIGHTS, scroll=8)
        on_screen("whodunit-postgame")
    return "The investigators win" if matching([verdict], ar_win if arabic else INVESTIGATORS_WIN) else "The culprit wins"


def observed_nodes(device, **options):
    tree = device.tree("full", limit=1500, **options)
    if tree.get("truncated"):
        raise AssertionError("Incomplete accessibility observation")
    return tree["nodes"]


def assert_share_card(nodes, private_values):
    # The post-game route contains the summary and navigation actions. Check
    # the entire tree for private data, and require only typed public lines
    # between the summary heading and its Share control.
    room_code = re.compile(rf"\b{ROOM_CODE}\b")
    reserved = re.compile(r"@|://|\bwww\.|\b(?:\d{1,3}\.){3}\d{1,3}\b|"
                          r"\b(?:[0-9a-f]{1,4}:){2,}[0-9a-f:]+\b|"
                          r"\b(?:room code|qr code|credential|secret|dossier|alibi|motive)\b", re.I)
    for node in nodes:
        for value in labels(node):
            if (reserved.search(value) or room_code.search(value)
                    or any(item.casefold() in value.casefold() for item in private_values)):
                raise AssertionError("Private material in post-game accessibility")
    start = next((node["bounds"] for node in matching(nodes, HIGHLIGHTS) if node.get("bounds")), None)
    end = next((node["bounds"] for node in matching(nodes, rf"{SHARE}|{SHARE_DESCRIPTION}")
                if node.get("bounds")), None)
    if not start or not end or start["y"] >= end["y"]:
        raise AssertionError("Public highlight heading and share action must be visible together")
    content = set()
    for node in nodes:
        bounds = node.get("bounds")
        if bounds and start["y"] <= bounds["y"] and bounds["y"] + bounds["height"] <= end["y"] + end["height"]:
            content.update(labels(node))
    outcomes = {value for value in content if re.fullmatch(OUTCOME, value)}
    # A button can expose a merged content description plus visible label.
    allowed = {
        HIGHLIGHTS, SHARE, SHARE_DESCRIPTION, SHARE_PRIVACY_NOTE,
        *labels({"label": SHARE_PRIVACY_NOTE}),
        f"{SHARE_DESCRIPTION}, {SHARE}", f"{SHARE}, {SHARE_DESCRIPTION}",
        f"{SHARE_DESCRIPTION} · {SHARE}", f"{SHARE} · {SHARE_DESCRIPTION}",
    }
    if len(outcomes) != 1 or content - allowed - outcomes:
        raise AssertionError("Result card differs from its public summary template")
    return outcomes.pop()


def _android_window(device):
    return device.action("ui.active_window").get("window") or {}


def android_chooser(device, *, window=None):
    window = _android_window(device) if window is None else window
    title = str(window.get("title") or "")
    package = str(window.get("package") or "")
    return (re.search(r"(?:^|[.$/])(?:Chooser|Resolver)Activity\b", title) is not None
            or package == "com.android.intentresolver"
            or "intentresolver" in title.lower())


def visible_button(node):
    return (node.get("role") == "button" and node.get("bounds") and node.get("enabled") is not False
            and node.get("visible") is not False and not node.get("occluded"))


ANDROID_SHEET = r"Copy|Quick Share|Nearby|Share with|Sharing text|No apps can perform this action"
PARLOR_POST_GAME = r"Back to the Library|Play Again.*"


def dismiss_native_share(device, *, attempt=1):
    deadline = time.monotonic() + 25
    last_window = None
    ios_sheet_seen = False
    ios_fallback = 0
    last_ios_labels = []
    while time.monotonic() < deadline:
        if device.platform == "android":
            window = _android_window(device)
            last_window = window.get("title") or window.get("package")
            if android_chooser(device, window=window):
                device.action("keyboard.press", keys=["back"])
                while time.monotonic() < deadline:
                    if not android_chooser(device):
                        return
                    time.sleep(0.25)
                break
            nodes = observed_nodes(device, scope="all")
            if matching(nodes, ANDROID_SHEET) and not matching(nodes, PARLOR_POST_GAME):
                device.action("keyboard.press", keys=["back"])
                while time.monotonic() < deadline:
                    if matching(observed_nodes(device, scope="all"), PARLOR_POST_GAME):
                        return
                    time.sleep(0.25)
                break
        else:
            nodes = observed_nodes(device, scope="all")
            last_ios_labels = [lbl[:36] for n in nodes for lbl in labels(n)][:12]
            sheet_pat = r"Copy|AirDrop|Save to Files|Edit Actions|Messages|Mail|Reminders|Notes"
            if matching(nodes, sheet_pat):
                ios_sheet_seen = True
                close_matches = matching(nodes, r"Close|Cancel|Dismiss|Close share sheet|Done")
                close = next((node for node in close_matches if visible_button(node)), None)
                if close is None:
                    close = next((node for node in close_matches
                                  if node.get("bounds") and node.get("enabled") is not False
                                  and node.get("visible") is not False and not node.get("occluded")), None)
                if close is None:
                    close = next((node for node in matching(nodes, r"dismiss popup")
                                  if node.get("bounds") and node.get("enabled") is not False
                                  and node.get("visible") is not False), None)
                if close:
                    bounds = close["bounds"]
                    # iOS 26 exposes the sheet dimming backdrop as "dismiss popup" spanning the
                    # full screen; tap the exposed top scrim rather than center() on top of the sheet.
                    if bounds.get("height", 0) > 400:
                        point = {"x": int(bounds["x"] + bounds["width"] / 2), "y": int(bounds["y"] + 80)}
                    else:
                        point = center(close)
                    device.action("pointer.click", **point, settle=device._settle())
                else:
                    # iOS 27.2 UIActivityViewController omits an AX close/backdrop node in SIMAX;
                    # dismiss using the standard UIKit sheet gestures (top scrim tap, then swipe down).
                    view = device._viewport()
                    sheet_nodes = [n for n in matching(nodes, sheet_pat) if n.get("bounds")]
                    sheet_top = min((n["bounds"]["y"] for n in sheet_nodes), default=int(view["height"] * 0.45))
                    mid_x = int(view["width"] / 2)
                    if ios_fallback == 0:
                        device.action("pointer.click", x=mid_x, y=max(80, min(int(sheet_top / 2), 180)), settle="off")
                    else:
                        start_y = max(120, min(int(sheet_top - 40), int(view["height"] * 0.55)))
                        device.action("pointer.swipe", x=mid_x, y=start_y, end_x=mid_x,
                                      end_y=int(view["height"] * 0.92), duration_ms=350, settle="off")
                    ios_fallback += 1
                    time.sleep(0.6)
                dismiss_wait = min(deadline, time.monotonic() + 5.0)
                while time.monotonic() < dismiss_wait:
                    if not matching(observed_nodes(device, scope="all"), sheet_pat):
                        # Wait past UIKit's interactive dismissal animation (isBeingDismissed) and
                        # SHARE_TAP_INTERVAL before a second Share tap on translated x86sim.
                        time.sleep(2.0)
                        return
                    time.sleep(0.25)
                if close:
                    break
        time.sleep(0.25)
    seen = device._public_visible_sample() if hasattr(device, "_public_visible_sample") else []
    last_click = getattr(device, "_last_click", None)
    if last_window is not None:
        suffix = f" (window={last_window!r}, visible={seen})"
    else:
        suffix = (f" (attempt={attempt}, ios_sheet_seen={ios_sheet_seen}, "
                  f"last_click={last_click}, scope_all={last_ios_labels})")
    raise AssertionError(f"Native share sheet was not observed opening and dismissing{suffix}")


def _capture_social(device, output_dir, name, *, allow_system_sheet=False):
    if output_dir is None:
        return
    from audit_extras import save_audit_screenshot

    save_audit_screenshot(
        device, output_dir, f"audit/{device.platform}/social/{name}.png", allow_system_sheet=allow_system_sheet
    )


def verify_share(device, expected_outcome, *, output_dir=None):
    device.wait(HIGHLIGHTS, scroll=5)
    observed = assert_share_card(observed_nodes(device), (*PLAYERS, STORY))
    if observed != expected_outcome:
        raise AssertionError("Public highlight did not match the final verdict")
    _capture_social(device, output_dir, "01-whodunit-share-card")
    for attempt in range(1, 3):
        device.press(rf"{SHARE}|{SHARE_DESCRIPTION}", scroll=5)
        if attempt == 1:
            time.sleep(0.8)
            _capture_social(device, output_dir, "02-native-share-sheet", allow_system_sheet=True)
        dismiss_native_share(device, attempt=attempt)
        device.wait(rf"{SHARE}|{SHARE_DESCRIPTION}", enabled=True, scroll=5)
        if assert_share_card(observed_nodes(device), (*PLAYERS, STORY)) != observed:
            raise AssertionError("Returning from native share changed the match outcome")
    device.press(r"Back to the Library|Return to the games library\.", scroll=5)


def profile_history(device, played):
    device.press(PROFILE, scroll=4)
    device.wait(PREFERRED, scroll=5)
    device.wait(f"Matches played: {played}", scroll=5)
    for detail in ("Wins: 0", "Current win streak: 0", "Best win streak: 0", "Party Nights completed: 0",
                   "Achievements", "Complete a match", "Recent matches"):
        device.wait(re.escape(detail), scroll=5)
    if played:
        device.wait("Whodunit · 1 played · 0 wins", scroll=5)
        device.wait("Unlocked", scroll=5)
        device.wait("Shared-device match", scroll=5)
        nodes = observed_nodes(device)
        if len(matching(nodes, "Shared-device match")) != played:
            raise AssertionError("Unexpected number of shared-device history rows")
    else:
        device.wait(r"Completed matches will appear here\.", scroll=5)
        device.assert_absent("Unlocked|Shared-device match|Clear local history")


def clear_profile_history(device):
    confirmation = r"Clear your local history\?"
    for choose in ("Cancel", "Clear local history"):
        device.press("Clear local history", scroll=6)
        deadline = time.monotonic() + 20
        title = None
        while time.monotonic() < deadline:
            nodes = observed_nodes(device, scope="all")
            title = next(iter(matching(nodes, confirmation)), None)
            if title:
                in_dialog = [node for node in matching(nodes, choose)
                             if node.get("bounds") and node.get("enabled") is not False
                             and node.get("visible") is not False and not node.get("occluded")
                             and node.get("window_id") == title.get("window_id")]
                title_y = (title.get("bounds") or {}).get("y", 0)
                below_title = [node for node in in_dialog if node["bounds"].get("y", 0) > title_y]
                candidates = below_title or in_dialog
                buttons = [node for node in candidates if visible_button(node)] or candidates
                if buttons:
                    settle = "off" if getattr(device, "platform", None) == "ios" else "fast"
                    device.action("pointer.click", **center(buttons[-1]), settle=settle)
                    if settle == "off":
                        time.sleep(0.70)
                    break
            time.sleep(0.25)
        else:
            seen = device._public_visible_sample() if hasattr(device, "_public_visible_sample") else []
            last_click = getattr(device, "_last_click", None)
            raise AssertionError(
                f"Clear local history confirmation was not actionable "
                f"(choose={choose!r}, title={title is not None}, last_click={last_click}, visible={seen})"
            )
        deadline = time.monotonic() + 10
        retried = False
        while matching(observed_nodes(device, scope="all"), confirmation):
            if not retried and time.monotonic() >= deadline - 6:
                nodes = observed_nodes(device, scope="all")
                title = next(iter(matching(nodes, confirmation)), None)
                if title:
                    in_dialog = [node for node in matching(nodes, choose)
                                 if node.get("bounds") and node.get("enabled") is not False
                                 and node.get("visible") is not False and not node.get("occluded")
                                 and node.get("window_id") == title.get("window_id")]
                    title_y = (title.get("bounds") or {}).get("y", 0)
                    below_title = [node for node in in_dialog if node["bounds"].get("y", 0) > title_y]
                    candidates = below_title or in_dialog
                    buttons = [node for node in candidates if visible_button(node)] or candidates
                    if buttons:
                        settle = "off" if getattr(device, "platform", None) == "ios" else "fast"
                        device.action("pointer.click", **center(buttons[0]), settle=settle)
                        if settle == "off":
                            time.sleep(0.70)
                retried = True
            if time.monotonic() >= deadline:
                raise AssertionError("Clear local history confirmation did not close")
            time.sleep(0.25)
        if choose == "Cancel":
            device.wait("Matches played: 1", scroll=6)
    device.press(GAMES_TAB)


def reset_story_cycle(device):
    story_library(device, 1)
    device.press("English", scroll=5)
    device.wait(r"No stories are available in this language\. Choose another filter\.", scroll=5)
    device.press(RESET_PACK, scroll=5)
    device.wait("0 of 7 used in this cycle", scroll=5)
    disabled(device, RESET_PACK)
    device.press(folded_label(STORY), scroll=5)
    device.wait(r"Continue with The Last Dinner\.", scroll=3)
    device.press(r"Return to the previous screen\.|Back")
    device.press(BACK)


def assert_word_setup(nodes, secrets):
    if matching(nodes, PRIVATE_WORD_UI):
        raise AssertionError("Word Impostor exposed private role UI in setup")
    for node in nodes:
        for value in labels(node):
            if secrets.search(value):
                raise AssertionError("Word Impostor exposed a secret word in setup")


def check_word_packs(device, root, language):
    apps = {"en": ("Offline content packs", "items", "{used} of {count} used in this cycle",
                   "Start with 1 player"),
            "ar": ("حزم محتوى بلا إنترنت", "عنصرًا", "استُخدم {used} من {count} في هذه الدورة",
                   r"ابدأ بلاعب واحد \([1١]\)")}
    heading, items, progress, lobby = apps[language]
    directory = "values" if language == "en" else "values-ar"
    resource = root / WORD_STRINGS / directory / "strings.xml"
    topics = {item.attrib["name"].removeprefix("wi_topic_"): item.text
              for item in ElementTree.parse(resource).getroot() if item.attrib["name"].startswith("wi_topic_")}
    words = "|".join(re.escape(word) for word in sorted(word_bank(root, language=language)))
    secrets = re.compile(rf"(?<!\w)(?:{words})(?!\w)", re.I)
    open_name(device, WORD_IMPOSTOR, language)
    device.press(HOST_CONFIRM[language], scroll=5)
    wait_network(device, lobby)
    for _ in range(8):
        assert_word_setup(observed_nodes(device), secrets)
        device.scroll("down")
    device.wait(heading, scroll=8)
    for topic, title in topics.items():
        count = len(word_bank(root, topic, language=language))
        details = re.escape(f"{title} · {count} {items}")
        for attempt in range(2):
            device.press(re.escape(title), scroll=8)
            assert_word_setup(observed_nodes(device), secrets)
            try:
                device.wait(details, scroll=8)
                break
            except AssertionError:
                if attempt == 1:
                    raise
        device.wait(re.escape(progress.format(used=0, count=count)), scroll=4)
        assert_word_setup(observed_nodes(device), secrets)


def social_suite(device, root, journeys, *, output_dir=None):
    device.ready()
    device.font("default")
    set_language(device, "en")
    device.press(GAMES_TAB)
    profile_before_match(device)
    start_story(device)
    if output_dir is None:
        verify_share(device, finish_story(device))
    else:
        verify_share(device, finish_story(device), output_dir=output_dir)
    journeys.append({"issue": 354, "checks": ["public-only-match-highlights", "native-share-open-and-dismiss-twice",
                                             "same-outcome-and-enabled-share-after-each-dismissal"]})
    profile_history(device, 1)
    _capture_social(device, output_dir, "03-profile-populated")
    device.restart()
    profile_history(device, 1)
    clear_profile_history(device)
    device.restart()
    profile_history(device, 0)
    _capture_social(device, output_dir, "04-profile-cleared")
    device.press(GAMES_TAB)
    journeys.append({"issue": 353, "checks": ["saved-name-prefills-host-and-join", "one-shared-device-match",
                                             "stats-history-achievement-persist-on-restart", "cancel-keeps-history",
                                             "confirm-clears-history-and-keeps-name-after-restart"]})
    reset_story_cycle(device)
    for language in ("en", "ar"):
        device.restart()
        set_language(device, language)
        device.press(GAMES_TAB)
        check_word_packs(device, root, language)
    journeys.append({"issue": 352, "checks": ["bundled-story-selected-and-started", "repeat-history-zero-to-one",
                                             "used-story-filtered-after-restart", "reset-restores-story-and-zero-progress",
                                             "compatible-pack-labels-counts-progress-en-ar",
                                             "no-secret-words-in-public-setup-en-ar"]})
