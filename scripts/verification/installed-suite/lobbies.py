"""Parlor's public catalog, invitation, admission and lobby surfaces."""

from dataclasses import dataclass
import re
import subprocess
import time

from ui_driver import folded_label, labels, matching

ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
ROOM_CODE = f"[{ALPHABET}]{{6}}"
PENDING = r"Waiting for approval(?: from .+)?|Your request was sent to the host\."
WAIT_START = r"Waiting for the host to start.*|The host is configuring the game|You'll get your role as soon as the host taps Start\."
REJOIN = r"Rejoin multiplayer game|Rejoin the previous multiplayer game\."
CLASSIC_VOTE = r"Choose Classic Vote(?: mode and proceed to player setup\.)?"
HOST_NAME_CONFIRM = r"Continue to Table|Save your name and continue to set up your table\."
PEER_NAME_CONFIRM = r"Continue to Code|Save your name and continue to enter (?:a|the) room code\."
NETWORK_CONTINUE = r"Continue|Continue and retry the real local-network operation\."
NATIVE_ALLOW = r"Allow|Allow while using the app|While using the app|OK"
START_DESCRIPTIONS = {
    "whodunit": r"Begin the game with the current roster\.",
    "mafia": "Start the Mafia game",
    "last-light": "Start the Last Light game",
}
PRIVATE = (
    r"You are the Winker|You are a guest|Your secret word|You are the Impostor|"
    r"Playable tile|Does not fit this turn|Selected tile|(?:Crown|Moon|Star|Wild)\. Card \d+ of \d+\.|"
    r"Your job|Your teammates|Your dossier"
)


@dataclass(frozen=True)
class Game:
    id: str
    title: str
    arabic: str
    seats: int
    version: int


GAMES = (
    Game("whodunit", "Whodunit", "من القاتل", 6, 6),
    Game("mafia", "Mafia", "حرامية وظباط", 5, 2),
    Game("last-light", "Last Light", "الضوء الأخير", 3, 1),
    Game("word-impostor", "Word Impostor", "الإمبوستر", 3, 2),
    Game("ghamza", "Ghamza", "غمزة", 3, 2),
    Game("egyptian-dominoes", "Egyptian Dominoes", "الدومنة المصرية", 4, 2),
)
BY_ID = {game.id: game for game in GAMES}


def catalog(device, game, language="en"):
    title = re.escape(game.title if language == "en" else game.arabic)
    card = rf"{title}|(?:Open(?: the)?|Play|افتح(?: لعبة)?|العب) {title}(?:[ .].*)?"
    setup = (
        r"GAME SETUP|Nearby phones|Return to the home screen\."
        if language == "en"
        else r"إعداد اللعبة|هواتف قريبة|العودة إلى الشاشة الرئيسية\."
    )
    back = r"Back|Return to the home screen\.|رجوع|العودة إلى الشاشة الرئيسية\."
    for attempt in range(2):
        device.press(card, scroll=9)
        try:
            device.wait(setup, timeout=10)
        except AssertionError:
            # Opening a game is idempotent navigation. A tap that lands while the catalog is still
            # decelerating only stops the scroll (x86sim runs 49036260349 and 49038859813); tap the card
            # once more, but only while the catalog card is still on screen, never on another screen. Tap it
            # where it is: another swipe at the end of the catalog leaves the content overscrolled again, and
            # that tap only releases the overscroll (Arabic Word Impostor, run 49061500715).
            if not device.find(card, enabled=True):
                raise
            device.press(card)
            device.wait(setup)
        if device.find(title):
            return
        if attempt == 0:
            # Momentum scroll during catalog tap can land on an adjacent game card; back out and retry once.
            device.press(back, scroll=4)
            continue
        device.wait(title)


def wait_network(device, pattern, *, rationale=None, timeout=45):
    prompt = rf"{rationale}|{NATIVE_ALLOW}" if rationale else NATIVE_ALLOW
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        if device.find(pattern):
            return
        if not device.maybe(prompt):
            time.sleep(0.25)
    seen = device._public_visible_sample() if hasattr(device, "_public_visible_sample") else []
    sample = f" (visible={seen})" if seen else ""
    raise AssertionError(f"{device.name}: expected route after networking permission: {pattern}{sample}")


def permission_and_name(device, is_host):
    confirm = HOST_NAME_CONFIRM if is_host else PEER_NAME_CONFIRM
    wait_network(device, confirm, rationale=NETWORK_CONTINUE)
    device.field("Your name", device.name, clear=True)
    device.press(confirm, scroll=3)


def opened(game):
    if game.id == "whodunit":
        return rf"Start Game \(\d+ players\)|Need at least \d+ players|{START_DESCRIPTIONS[game.id]}|Your room is open|ROOM CODE"
    if game.id in {"mafia", "last-light"}:
        return rf"Start \(need at least \d+ players\)|Start with \d+ players|{START_DESCRIPTIONS[game.id]}|Your room is open|ROOM CODE"
    return r"Start with 1 player|Your room is open|ROOM CODE"


def open_host(device, game):
    catalog(device, game)
    device.press(rf"{folded_label('Host a room')}|Open a room and show a code your friends can join\.", scroll=4)
    permission_and_name(device, True)
    if game.id == "whodunit":
        device.press(r"Continue with this story|Continue with .+\.", scroll=5)
        device.press(CLASSIC_VOTE, scroll=3)
    wait_network(device, opened(game), timeout=50)


def code_on(host):
    deadline = time.monotonic() + 30
    while time.monotonic() < deadline:
        nodes = host.tree()["nodes"]
        codes = {label for node in nodes for label in labels(node) if re.fullmatch(ROOM_CODE, label)}
        if len(codes) == 1:
            return codes.pop()
        time.sleep(0.3)
    raise AssertionError("Host room code did not become uniquely accessible")


def verify_link(raw, code, game=None):
    def valid(value, pattern):
        return re.fullmatch(pattern, value or "") is not None

    prefix = "parlor://join?"
    if not raw.startswith(prefix) or len(raw) > 256:
        raise AssertionError("QR is not a Parlor invitation")
    pairs = [part.split("=") for part in raw[len(prefix):].split("&")]
    if any(len(pair) != 2 for pair in pairs):
        raise AssertionError("Malformed invitation parameters")
    fields = dict(pairs)
    common = {"v", "p", "c", "r", "t", "f"}
    expected = {"g", "gv"} if game else {"party"}
    if len(fields) != len(pairs) or fields.keys() != common | expected:
        raise AssertionError("QR contained missing, extra or duplicate parameters")
    if (fields["c"] != code or not valid(code, ROOM_CODE)
            or not valid(fields["r"], "[0-9a-f]{32}")
            or not valid(fields["t"], f"[{ALPHABET}]{{4}}")
            or not valid(fields["f"], "p2f1-[a-z2-7]{51}[aq]")):
        raise AssertionError("QR room binding did not match the visible invitation")
    if game:
        if [fields[k] for k in ("v", "p", "g", "gv")] != ["1", "4.3", game.id, str(game.version)]:
            raise AssertionError("Standalone game or invitation version mismatch")
    elif [fields["v"], fields["p"]] != ["2", "5.2"] or not valid(fields["party"], "[0-9a-f]{32}"):
        raise AssertionError("Party invitation version or identifier mismatch")


def invitation(host, code, game=None):
    dismiss = "Close" if game else "Back to party|Back"
    host.press("Invite players", scroll=5)
    try:
        host.wait(dismiss, scroll=3, timeout=8)
    except AssertionError:
        # LobbyInvitation renders an inline QR once createLink resolves, which can shift
        # "Invite players" during the tap. Opening the invite sheet is idempotent; retry once
        # while the lobby button is still on screen.
        if not host.find("Invite players", enabled=True):
            raise
        host.press("Invite players", scroll=5)
        host.wait(dismiss, scroll=3)
    host.wait("Room QR code", scroll=2)
    png = None
    for attempt in range(2):
        try:
            png = host.ui.screenshot(wait_stable_ms=200)["png"]
            break
        except Exception:
            if attempt == 1:
                raise
            time.sleep(0.5)
    decoded = subprocess.run(["zbarimg", "--quiet", "--raw", "-"], input=png, capture_output=True, timeout=12)
    if decoded.returncode != 0 or len(decoded.stdout.splitlines()) != 1:
        raise AssertionError("Could not decode exactly one rendered invitation QR")
    verify_link(decoded.stdout.decode().strip(), code, game)
    host.press(dismiss, scroll=3)


def start_button(game, seats):
    if game.id == "whodunit":
        return rf"Start Game \({seats} players\)|{START_DESCRIPTIONS[game.id]}"
    label = f"Start with {seats} players"
    return f"{label}|{START_DESCRIPTIONS[game.id]}" if game.id in START_DESCRIPTIONS else label


def admitted(host, peer, *, party=False):
    wait_network(peer, PENDING, timeout=40)
    requested = peer.name if party else rf"{peer.name} wants to join|Approve {peer.name}(?: to join this room\.)?"
    host.wait(requested, scroll=8)
    host.press(rf"Approve {peer.name}(?: to join this room\.)?|Approve", scroll=8)
    if party:
        peer.wait(r"Ready|Not ready", scroll=6)
    else:
        peer.wait(WAIT_START, scroll=3)


def join(host, peer, game, code):
    catalog(peer, game)
    peer.press(rf"{folded_label('Join a room')}|{folded_label('Join with a code')}|Enter the host's room code to join their table\.", scroll=4)
    permission_and_name(peer, False)
    peer.field("Room code", code)
    peer.press(r"Find the room|Connect to the host using the entered room code\.", scroll=3)
    admitted(host, peer)


def join_party(host, peer, code):
    peer.press(folded_label("Party room"), scroll=7)
    wait_network(peer, "Your player name", rationale=NETWORK_CONTINUE)
    peer.field("Your player name", peer.name, clear=True)
    peer.field("Room code", code)
    peer.press("Request to join", scroll=4)
    admitted(host, peer, party=True)


def assert_covered(devices):
    for device in devices:
        device.assert_absent(PRIVATE)


def disabled(device, pattern):
    node = device.wait(pattern, scroll=5)
    if node.get("enabled") is not False and "disabled" not in node.get("states", []):
        raise AssertionError("Incompatible preset was not visibly disabled")


def public_result(devices, marker, score):
    results = []
    for device in devices:
        device.wait(marker, scroll=4)
        collected = set()
        # Read sticky and scrollable summaries from each independently
        # installed player projection. Raw observations stay in memory.
        for _ in range(5):
            collected.update(label for node in matching(device.tree()["nodes"], score)
                             for label in labels(node) if re.fullmatch(score, label, re.I))
            device.scroll("down")
        results.append(collected)
    if not results[0] or any(result != results[0] for result in results[1:]):
        raise AssertionError("Terminal public outcomes differ between seats")
    return results[0]
