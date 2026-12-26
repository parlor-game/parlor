"""Game-specific moves driven only from each installed seat's accessible UI."""

import re
import time
from xml.etree import ElementTree

from lobbies import assert_covered, public_result
from ui_driver import Device, actionable, find_in, folded_label, labels, matching

GHAMZA_ROLE = r"You are the Winker|You are a guest"
GHAMZA_COMPLETE = "All rounds complete"
GHAMZA_RESULT = rf"The secret is out|{GHAMZA_COMPLETE}"
WORD_ROLE = r"Your secret word|You are the Impostor"
WORD_VOTING = r"Trust your instinct|Pick a player privately\."
WORD_CHAMPIONS = r"Party champions: .+"
WORD_RESULT = rf"Behind the words|{WORD_CHAMPIONS}"
LAST_LIGHT_CARD = r"(?:Crown|Moon|Star|Wild)\. Card \d+ of \d+\."
WHODUNIT_VERDICT = (r"The room has chosen correctly\.|An innocent has been condemned\.|"
                    r"Indecision\. The killer escapes\.|The killer has survived to the final two\.")
WHODUNIT_HOST_PAUSED = r"The room is paused\. Timers will resume when you continue\."
WHODUNIT_HOST_RESUME = r"Resume|Resume the game\."
WHODUNIT_PEER_PAUSED = r"The host paused the game\."
WHODUNIT_DOSSIER_DONE = r"I['’]m Done|Hide the dossier and pass the phone\."
WHODUNIT_HIDE_PASS = r"Hide the phone\. Pass (?:back to the table|to .+ when no one is watching)\."
WHODUNIT_PRIVACY_CONTINUE = "|".join((
    folded_label("Continue Anyway"),
    folded_label("Continue the game with the existing roles."),
    folded_label("I’ll Tell the Host"),
    folded_label("I'll Tell the Host"),
))
DOMINO_TILE = r"Tile \d+ [–-] \d+"
DOMINO_PLACE = r"Place opening tile(?:(?: · |, )\d+[–-]\d+)?|Place at [AB] · \d+(?:(?: · |, )\d+[–-]\d+)?"
DOMINO_TERMINAL = r"Table champions|Egyptian Dominoes match highlights"
MAFIA_VERDICT = r"Mafia wins|Town wins"


def resume_whodunit_if_host_paused(host):
    """Lift Whodunit's intentional post-disconnect host pause once all peers have rejoined."""
    if host.find(WHODUNIT_HOST_PAUSED):
        return bool(host.maybe(WHODUNIT_HOST_RESUME))
    return False


def _seat_nodes(device):
    try:
        tree = device.tree()
        if isinstance(tree, dict) and isinstance(tree.get("nodes"), list):
            return tree["nodes"]
    except Exception:
        pass
    return None


def _find_cached(device, nodes, pattern, *, enabled=False):
    if nodes is not None:
        return find_in(nodes, pattern, enabled=enabled)
    return device.find(pattern, enabled=enabled)


def _maybe_cached(device, nodes, pattern):
    if nodes is not None:
        node = find_in(nodes, pattern, enabled=True)
        if not node:
            return False
        try:
            device.click_node(node)
            return True
        except Exception as error:
            if (type(error).__name__ == "ClientError"
                    and getattr(error, "code", None) in {"element_not_actionable", "stale_snapshot"}):
                return bool(device.maybe(pattern))
            raise
    return bool(device.maybe(pattern))


_SYSTEM_CHROME = re.compile(
    r"^(?:\d{1,2}:\d{2}(?:\s*[AP]M)?|Android System notification:.*|"
    r"Phone .*(?:bar|signal).*|Wifi .*|Battery .*|Charging.*|3G|4G|5G|LTE|No SIM.*|"
    r"Silent mode|Do not disturb|Airplane mode|Bluetooth.*)$",
    re.I,
)


def _drive_snapshot(devices, count, reason):
    parts = [f"reason={reason}", f"moves={count}"]
    for index, device in enumerate(devices):
        nodes = _seat_nodes(device)
        if nodes is None:
            continue
        limit = 6 if index == 0 else 3
        seen = []
        for node in nodes:
            label = Device._safe_label(node)
            if not label or _SYSTEM_CHROME.match(label) or label in seen:
                continue
            seen.append(label)
            if len(seen) >= limit:
                break
        if seen:
            parts.append(f"{device.name}={seen}")
    return "; ".join(parts)


def drive(devices, terminal, move, budget=180, idle_seconds=60, *, diagnostics=None):
    # A fresh UI observation gates every move. Never retry a rejected action.
    count = 0
    idle = time.monotonic() + idle_seconds
    while count < budget and time.monotonic() < idle:
        if devices[0].find(terminal):
            return
        if move():
            count += 1
            idle = time.monotonic() + idle_seconds
        else:
            time.sleep(0.3)
    reason = "budget" if count >= budget else "idle"
    detail = _drive_snapshot(devices, count, reason)
    if callable(diagnostics):
        extra = diagnostics()
        if extra:
            detail = f"{detail}; {extra}"
    raise AssertionError(f"Game did not reach its expected terminal UI ({detail})")


def pick(device, candidates):
    pattern = "|".join(re.escape(name) for name in candidates)
    device.press(pattern, scroll=5)


def _emit_phase(on_phase, captured, label, devices):
    if on_phase is not None and label not in captured:
        captured.add(label)
        on_phase(label, devices)


def ghamza(devices, lives=1, *, on_phase=None):
    host = devices[0]
    captured = set()
    for _ in range(5):
        assert_covered(devices)
        _emit_phase(on_phase, captured, "ghamza-reveal-covered", devices)
        winker = None
        guests = []
        for device in devices:
            device.press("Reveal my role", scroll=3)
            if device.find("You are the Winker"):
                if winker:
                    raise AssertionError("Two seats observed the Winker role")
                winker = device
            else:
                device.wait("You are a guest", scroll=2)
                guests.append(device)
            device.press("I know my role · cover it", scroll=3)
            device.assert_absent(GHAMZA_ROLE)
        if winker is None or len(guests) != len(devices) - 1:
            raise AssertionError("Invalid observed Ghamza role partition")
        _emit_phase(on_phase, captured, "ghamza-social", devices)
        for guest in guests[:-1]:
            for _ in range(lives):
                guest.press("I was winked at", scroll=3, timeout=10)
                guest.press("Yes · record the wink", scroll=2)
                if guest.find(r"One last look|.+ is making the final guess\."):
                    break
        finalist = guests[-1]
        finalist.wait(r"Who is the Winker\? Choose carefully\.", scroll=3)
        _emit_phase(on_phase, captured, "ghamza-final-guess", devices)
        pick(finalist, [winker.name])
        finalist.press("Lock my guess", scroll=2)
        result = host.wait(GHAMZA_RESULT, scroll=4)
        _emit_phase(on_phase, captured, "ghamza-results", devices)
        public_result(devices, GHAMZA_RESULT, r".+ wins this round")
        if matching([result], GHAMZA_COMPLETE):
            return
        host.press("New round · new secret", scroll=5)
    raise AssertionError("Ghamza did not complete all configured rounds")


def word_bank(root, topic=None, *, language="en"):
    directory = {"en": "values", "ar": "values-ar"}[language]
    path = root / "game-modes/word-impostor/src/commonMain/composeResources" / directory / "strings.xml"
    prefix = f"wi_word_{topic}_" if topic else "wi_word_"
    return {item.text for item in ElementTree.parse(path).getroot()
            if item.attrib.get("name", "").startswith(prefix) and item.attrib["name"] != "wi_word_was" and item.text}


def word(devices, words, *, on_phase=None):
    host = devices[0]
    captured = set()
    for _ in range(5):
        assert_covered(devices)
        _emit_phase(on_phase, captured, "wi-reveal-covered", devices)
        impostor = None
        pick_secret = "|".join(re.escape(value) for value in sorted(words))
        for device in devices:
            device.press("Reveal my secret", scroll=3)
            device.wait(WORD_ROLE, scroll=3)
            if device.find("You are the Impostor"):
                if impostor:
                    raise AssertionError("Expected one Word Impostor seat")
                impostor = device
                device.assert_absent(pick_secret)
            else:
                device.wait(pick_secret, scroll=2)
            device.press("I remember · hide it", scroll=4)
            device.assert_absent(f"{WORD_ROLE}|{pick_secret}")
        if impostor is None:
            raise AssertionError("Word Impostor never exposed a role to its owner")
        for _ in devices:
            pair = host.wait(r".+ asks .+", scroll=3)
            if on_phase is not None and "wi-questions" not in captured:
                for device in devices[1:]:
                    device.wait(r".+ asks .+", scroll=3)
            _emit_phase(on_phase, captured, "wi-questions", devices)
            asker = next(device for device in devices if matching([pair], rf"{device.name} asks .+"))
            asker.press("Question answered · next", scroll=3)
            deadline = time.monotonic() + 15
            while host.find(rf"{asker.name} asks .+"):
                if time.monotonic() >= deadline:
                    raise AssertionError("Word Impostor question did not advance")
                time.sleep(0.2)
        if on_phase is not None and "wi-discussion" not in captured:
            host.wait(r"Ready\? Start voting", scroll=3)
            for device in devices[1:]:
                device.wait(r"Open conversation|The host starts voting when the group is ready\.", scroll=3)
            _emit_phase(on_phase, captured, "wi-discussion", devices)
        host.press(r"Ready\? Start voting", scroll=3)
        for device in devices:
            device.wait(WORD_VOTING, scroll=3)
        _emit_phase(on_phase, captured, "wi-voting", devices)
        for device in devices:
            pick(device, [item.name for item in devices if item is not device])
            device.press("Lock my vote", scroll=2)
        for device in devices:
            device.wait("The final bluff", scroll=4)
        _emit_phase(on_phase, captured, "wi-guessing-covered", devices)
        for device in devices:
            device.press("Reveal my secret", scroll=4)
            if device is not impostor:
                device.wait(r"Impostors are guessing privately\. Keep the word secret\.", scroll=4)
                device.assert_absent(pick_secret)
        pick(impostor, words)
        impostor.press("Lock my guess", scroll=2)
        result = host.wait(WORD_RESULT, scroll=4)
        if on_phase is not None and "wi-results" not in captured:
            for device in devices[1:]:
                device.wait(WORD_RESULT, scroll=4)
        _emit_phase(on_phase, captured, "wi-results", devices)
        public_result(devices, WORD_RESULT, r".+ · Points: \d+ \(\+\d+\)")
        if matching([result], WORD_CHAMPIONS):
            return
        host.press("Next round · new word", scroll=6)
    raise AssertionError("Word Impostor did not complete all configured rounds")


def _domino_hand_nodes(nodes):
    if nodes is None:
        return None
    for index, node in enumerate(nodes):
        if matching([node], r"Hide tiles|YOUR TILES"):
            return nodes[index + 1:]
    return []


def _domino_tile_key(node):
    if not isinstance(node, dict):
        return ""
    for label in labels(node):
        if re.fullmatch(DOMINO_TILE, label, re.I):
            return label
    return str(node.get("label") or node.get("id") or "")


def _domino_tile_clip(device, node):
    bounds = device._node_bounds(node) if hasattr(device, "_node_bounds") else None
    if not isinstance(bounds, dict):
        return None
    x, y = bounds.get("x"), bounds.get("y")
    w, h = bounds.get("width"), bounds.get("height")
    if not all(isinstance(v, (int, float)) for v in (x, y, w, h)):
        return None
    try:
        view = device._viewport()
    except Exception:
        return None
    if not isinstance(view, dict):
        return None
    width, height = view.get("width"), view.get("height")
    if not (isinstance(width, (int, float)) and isinstance(height, (int, float)) and width > 0 and height > 0):
        return None
    top_edge = 44 if getattr(device, "platform", None) == "ios" else 96
    bottom_margin = 34 if getattr(device, "platform", None) == "ios" else 48
    min_h = max(28, int(height * 0.04))
    if h < min_h or y + h > height - bottom_margin:
        return "down" if y + h / 2 >= height / 2 else "up"
    if y < top_edge:
        return "up"
    min_w = max(28, int(width * 0.08))
    if w < min_w or x < int(width * 0.10) or x + w > int(width * 0.90):
        return "right" if x + w / 2 >= width / 2 else "left"
    return None


def _playable_domino_tile(device, nodes, *, skip=()):
    if nodes is None:
        return device.find(DOMINO_TILE, enabled=True)
    hand = _domino_hand_nodes(nodes)
    if not hand:
        return None
    candidates = [
        node for node in matching(hand, DOMINO_TILE)
        if actionable(node)
        and not matching([node], r"Does not fit this turn")
        and _domino_tile_key(node) not in skip
    ]
    if not candidates:
        return None
    candidates.sort(key=lambda node: (
        0 if matching([node], r"Playable tile|Selected tile") else 1,
        0 if _domino_tile_clip(device, node) is None else 1,
    ))
    return candidates[0]


def _any_domino_hand_tile(device, nodes):
    if nodes is None:
        return device.find(DOMINO_TILE)
    hand = _domino_hand_nodes(nodes)
    return find_in(hand, DOMINO_TILE) if hand else None


def _domino_safe_summary(device, nodes):
    """Privacy-safe summary of DominoHand controls and tile states (never exposes private tile pips)."""
    if not isinstance(nodes, list):
        return "nodes=none"
    hand = _domino_hand_nodes(nodes) or []
    tiles = []
    controls = []
    for node in hand:
        if matching([node], DOMINO_TILE):
            bounds = device._node_bounds(node) if hasattr(device, "_node_bounds") else None
            bstr = (f"{bounds['x']},{bounds['y']},{bounds['width']}x{bounds['height']}"
                    if isinstance(bounds, dict) and all(k in bounds for k in ("x", "y", "width", "height")) else "?")
            tiles.append(f"{node.get('role')}:{'act' if actionable(node) else 'off'}:{node.get('states')}:{bstr}")
        else:
            label = Device._safe_label(node)
            if label and not _SYSTEM_CHROME.match(label) and not re.search(DOMINO_TILE, label, re.I):
                controls.append(label[:40])
    return f"tiles={tiles[:8]},controls={controls[:8]}"


def dominoes(devices, *, on_phase=None):
    host = devices[0]
    by_name = {device.name: device for device in devices}
    captured = set()
    rack_swipes = {}
    clip_adjusts = {}
    flight_retried = set()
    tried_tiles = {}
    checked_privacy = set()
    state = {"fallback_misses": 0, "idle_ticks": 0, "diag": "", "placed": 0}

    def _clear_turn_tracking():
        rack_swipes.clear()
        clip_adjusts.clear()
        flight_retried.clear()
        tried_tiles.clear()
        state["fallback_misses"] = 0
        state["idle_ticks"] = 0

    def _rehide(device):
        for _ in range(3):
            nodes = _seat_nodes(device)
            if nodes is not None:
                if _maybe_cached(device, nodes, "Hide tiles"):
                    break
                if find_in(nodes, r"Your tiles are covered\.|Table champions"):
                    break
            elif (device.maybe("Hide tiles")
                  or device.find(r"Your tiles are covered\.|Table champions")):
                break
            device.scroll("up")

    def _record_placement(active_device):
        state["placed"] += 1
        if on_phase is not None and "domino-board-midgame" not in captured and state["placed"] >= 3:
            cross_peer = next((d for d in devices[1:] if d.platform != host.platform), devices[1]) if len(devices) > 1 else None
            _rehide(host)
            if cross_peer is not None:
                _rehide(cross_peer)
            _emit_phase(on_phase, captured, "domino-board-midgame", devices)
        elif len(checked_privacy) < len(devices):
            _rehide(active_device)

    def move():
        host_nodes = _seat_nodes(host)
        if host_nodes is not None and find_in(host_nodes, DOMINO_TERMINAL):
            return False
        if _maybe_cached(host, host_nodes, "Deal next hand"):
            _clear_turn_tracking()
            checked_privacy.clear()
            return True
        if _find_cached(host, host_nodes,
                        r".+ takes the hand|The table is blocked|Tied lowest hands|Points awarded · \+\d+"):
            host.press("Deal next hand", scroll=6)
            _clear_turn_tracking()
            checked_privacy.clear()
            return True
        turn_device = None
        turn_source = "none"
        seat_nodes = {}
        for device in devices:
            nodes = host_nodes if device is host else _seat_nodes(device)
            seat_nodes[device.name] = nodes
            if _find_cached(device, nodes, "Your move"):
                turn_device = device
                turn_source = "header_self"
                break
            other_turn = _find_cached(device, nodes, r".+ to play")
            if other_turn:
                for label in labels(other_turn):
                    match = re.fullmatch(r"(.+) to play", label, re.I)
                    if match and match.group(1) in by_name:
                        turn_device = by_name[match.group(1)]
                        turn_source = f"header_peer:{device.name}"
                        break
                if turn_device is not None:
                    break
        if turn_device is None and state["fallback_misses"] == 0:
            # First prefer controls that only compose when isMyTurn == true.
            for device in devices:
                nodes = seat_nodes.get(device.name)
                if nodes is not None and (
                    find_in(nodes, DOMINO_PLACE, enabled=True)
                    or find_in(nodes, "Draw one tile|Pass turn", enabled=True)
                    or find_in(nodes, r"Start with your highlighted opening tile\.|Pick a tile, then choose an open end\.")
                ):
                    turn_device = device
                    turn_source = "fallback_turn_ui"
                    break
            if turn_device is None:
                for device in devices:
                    nodes = seat_nodes.get(device.name)
                    if nodes is not None and _playable_domino_tile(device, nodes):
                        turn_device = device
                        turn_source = "fallback_tile"
                        break
        if turn_device is None:
            # Seats may remain scrolled below the top turn header (e.g. after wait_started or placing a tile).
            state["fallback_misses"] = 0
            state["idle_ticks"] += 1
            state["diag"] = f"stage=scroll_up_all,idle_ticks={state['idle_ticks']}"
            for device in devices:
                device.scroll("up")
            return False
        if turn_source.startswith("fallback"):
            state["fallback_misses"] += 1
        else:
            state["fallback_misses"] = 0
        device = turn_device
        nodes = seat_nodes.get(device.name) if device.name in seat_nodes else _seat_nodes(device)
        need_privacy = device.name not in checked_privacy
        if _find_cached(device, nodes, DOMINO_PLACE, enabled=True):
            device.press(DOMINO_PLACE, scroll=4)
            _clear_turn_tracking()
            checked_privacy.add(device.name)
            _record_placement(device)
            return True
        if _maybe_cached(device, nodes, "Draw one tile|Pass turn"):
            _clear_turn_tracking()
            if need_privacy:
                _rehide(device)
            return True
        if _maybe_cached(device, nodes, "Show my tiles"):
            nodes = _seat_nodes(device)
        for direction in ("down", "up"):
            for _ in range(3):
                if _find_cached(device, nodes, "Hide tiles"):
                    break
                device.scroll(direction)
                nodes = _seat_nodes(device)
                if _find_cached(device, nodes, DOMINO_PLACE, enabled=True):
                    device.press(DOMINO_PLACE, scroll=4)
                    _clear_turn_tracking()
                    checked_privacy.add(device.name)
                    _record_placement(device)
                    return True
                if _maybe_cached(device, nodes, "Draw one tile|Pass turn"):
                    _clear_turn_tracking()
                    if need_privacy:
                        _rehide(device)
                    return True
                if _maybe_cached(device, nodes, "Show my tiles"):
                    nodes = _seat_nodes(device)
            if _find_cached(device, nodes, "Hide tiles"):
                break
        if not _find_cached(device, nodes, "Hide tiles"):
            state["diag"] = f"turn={device.name},src={turn_source},stage=no_hide"
            return False
        if need_privacy:
            for other in devices:
                if other is not device and other.find(r"Your tiles are covered\."):
                    other.assert_absent("Playable tile|Does not fit this turn|Selected tile")
            # Refresh after cross-seat privacy checks so DominoHand's bringIntoView() scroll has settled.
            nodes = _seat_nodes(device)
        if not _any_domino_hand_tile(device, nodes):
            device.scroll("down")
            nodes = _seat_nodes(device)
            if _maybe_cached(device, nodes, "Draw one tile|Pass turn"):
                _clear_turn_tracking()
                if need_privacy:
                    _rehide(device)
                return True
        skip_tiles = tried_tiles.get(device.name, set())
        playable = _playable_domino_tile(device, nodes, skip=skip_tiles)
        if not playable and rack_swipes.get(device.name, 0) % 6 == 0:
            # Draw/Pass may sit below the fold on compact viewports; re-check after scrolling down.
            device.scroll("down")
            nodes = _seat_nodes(device)
            if _maybe_cached(device, nodes, "Draw one tile|Pass turn"):
                _clear_turn_tracking()
                if need_privacy:
                    _rehide(device)
                return True
            playable = _playable_domino_tile(device, nodes, skip=skip_tiles)
        if playable:
            clip = _domino_tile_clip(device, playable)
            if clip is not None and clip_adjusts.get(device.name, 0) < 2:
                clip_adjusts[device.name] = clip_adjusts.get(device.name, 0) + 1
                state["diag"] = (f"turn={device.name},src={turn_source},stage=clip_{clip},"
                                 f"{_domino_safe_summary(device, nodes)}")
                if clip in {"left", "right"}:
                    bounds = device._node_bounds(playable)
                    rack_y = (bounds["y"] + bounds["height"] // 2) if isinstance(bounds, dict) and "y" in bounds and "height" in bounds else None
                    if rack_y is not None:
                        device.scroll(clip, y=rack_y)
                    else:
                        device.scroll(clip)
                else:
                    device.scroll(clip)
                return False
            try:
                device.click_node(playable)
            except Exception as error:
                if (type(error).__name__ == "ClientError"
                        and getattr(error, "code", None) in {"element_not_actionable", "stale_snapshot"}):
                    state["diag"] = (f"turn={device.name},src={turn_source},stage=click_err_{getattr(error, 'code', None)},"
                                     f"{_domino_safe_summary(device, nodes)}")
                    return False
                raise
            post_nodes = _seat_nodes(device)
            scrolled_for_place = False
            if post_nodes is not None and not _find_cached(device, post_nodes, DOMINO_PLACE, enabled=True):
                # The Place button renders below the 100dp tile rack; scroll down once before deciding it did not open.
                device.scroll("down")
                scrolled_for_place = True
                post_nodes = _seat_nodes(device)
            if post_nodes is None or _find_cached(device, post_nodes, DOMINO_PLACE, enabled=True):
                device.press(DOMINO_PLACE, scroll=4)
                _clear_turn_tracking()
                checked_privacy.add(device.name)
                _record_placement(device)
                return True
            state["diag"] = (f"turn={device.name},src={turn_source},stage=no_place_after_click,"
                             f"tried={len(skip_tiles)},post=({_domino_safe_summary(device, post_nodes)})")
            if scrolled_for_place:
                device.scroll("up")
            tile_key = _domino_tile_key(playable)
            retry_key = (device.name, tile_key)
            if retry_key not in flight_retried:
                # DominoMotion disables tile selection during its 620ms flight animation; retry once after it settles.
                flight_retried.add(retry_key)
                time.sleep(0.65)
                return False
            tried_tiles.setdefault(device.name, set()).add(tile_key)
            clip_adjusts.pop(device.name, None)
            return False
        # The playable tile can be beyond the initial horizontal rack viewport; swipe across the rack's actual y.
        sample_tile = _any_domino_hand_tile(device, nodes)
        bounds = device._node_bounds(sample_tile) if sample_tile else None
        rack_y = (bounds["y"] + bounds["height"] // 2) if isinstance(bounds, dict) and "y" in bounds and "height" in bounds else None
        step = rack_swipes.get(device.name, 0)
        rack_swipes[device.name] = step + 1
        if step > 0 and step % 6 == 0:
            tried_tiles.pop(device.name, None)
            flight_retried.clear()
            clip_adjusts.pop(device.name, None)
            # Re-verify turn ownership from DominoStatusHeader if a full rack cycle found no playable move.
            for seat in devices:
                seat.scroll("up")
        direction = "right" if (step // 3) % 2 == 0 else "left"
        state["diag"] = (f"turn={device.name},src={turn_source},stage=rack_swipe_{direction}_{step},"
                         f"tried={len(skip_tiles)},{_domino_safe_summary(device, nodes)}")
        if rack_y is not None:
            device.scroll(direction, y=rack_y)
        else:
            device.scroll(direction)
        return False

    _emit_phase(on_phase, captured, "domino-board-opening", devices)
    drive(devices, DOMINO_TERMINAL, move, budget=2400, diagnostics=lambda: state["diag"])
    _emit_phase(on_phase, captured, "domino-results", devices)
    public_result(devices, "Table champions", r".+ · Remaining pips: \d+|Points · \d+")


def last_light(devices, *, on_phase=None):
    host = devices[0]
    captured = set()

    def move():
        if (
            on_phase is not None
            and "lastlight-lan-round-reveal" not in captured
            and host.find(r"The cards are on the table\.|The claim was (?:true|a bluff)\.|Bluff caught\.|REVEALED CARDS")
            and not host.find("LAST LIGHT STANDING")
        ):
            _emit_phase(on_phase, captured, "lastlight-lan-round-reveal", devices)
        if host.maybe("Deal next round|Next round"):
            return True
        if host.find(r"The cards are on the table\.|The claim was (?:true|a bluff)\.|Bluff caught\.|REVEALED CARDS") and not host.find("LAST LIGHT STANDING"):
            host.press("Deal next round|Next round", scroll=6)
            return True
        for device in devices:
            if not device.find(r"Your turn|One hand left\."):
                continue
            if device.maybe(r"Challenge .+"):
                return True
            if device.find(r"One hand left\."):
                device.press(r"Challenge .+", scroll=5)
                return True
            if not device.find("Hide hand") and not device.maybe("Show hand"):
                continue
            for other in devices:
                if other is not device:
                    other.assert_absent(LAST_LIGHT_CARD)
            if device.maybe(LAST_LIGHT_CARD):
                device.press(r"Play 1 card", scroll=4)
                for _ in range(3):
                    if (device.maybe("Hide hand")
                            or device.find(r"For your eyes only\.|Your cards are down\.|LAST LIGHT STANDING")):
                        break
                    device.scroll("up")
                return True
            device.press(LAST_LIGHT_CARD, scroll=4)
            device.press(r"Play 1 card", scroll=4)
            for _ in range(3):
                if (device.maybe("Hide hand")
                        or device.find(r"For your eyes only\.|Your cards are down\.|LAST LIGHT STANDING")):
                    break
                device.scroll("up")
            return True
        return False

    _emit_phase(on_phase, captured, "lastlight-lan-table-covered", devices)
    drive(devices, "LAST LIGHT STANDING", move)
    _emit_phase(on_phase, captured, "lastlight-lan-results", devices)
    public_result(devices, "LAST LIGHT STANDING", r".+ wins\.")


def mafia(devices, *, on_phase=None):
    host = devices[0]
    players = [device.name for device in devices]
    captured = set()

    def move():
        host_nodes = _seat_nodes(host)
        if _find_cached(host, host_nodes, MAFIA_VERDICT):
            return False
        if on_phase is not None:
            if "mafia-lan-dawn" not in captured and _find_cached(host, host_nodes, r"Day \d+ · Dawn"):
                _emit_phase(on_phase, captured, "mafia-lan-dawn", devices)
            if (
                "mafia-lan-discussion" not in captured
                and _find_cached(host, host_nodes, r"Open vote|End discussion and open the daily vote")
            ):
                _emit_phase(on_phase, captured, "mafia-lan-discussion", devices)
        if _maybe_cached(host, host_nodes,
                         "Open vote|End discussion and open the daily vote|Continue|Acknowledge (?:verdict|night announcement)"):
            return True
        for device in devices:
            nodes = host_nodes if device is host else _seat_nodes(device)
            if _maybe_cached(device, nodes, r"Reveal(?: Role| private screen for .+)?"):
                for other in devices:
                    if other is not device:
                        other.assert_absent(r"Your job|Your teammates")
                post_nodes = _seat_nodes(device)
                if (
                    post_nodes is not None
                    and _find_cached(device, post_nodes, r"Reveal(?: Role| private screen for .+)?")
                    and not _find_cached(
                        device,
                        post_nodes,
                        r"Got it [—–-] hide screen|Protect a player|Inspect a player|Who do you suspect\?|Choose your target|Submit vote|Skip(?: \(.*\))?",
                    )
                ):
                    time.sleep(0.35)
                    post_nodes = _seat_nodes(device)
                if _find_cached(device, post_nodes, r"Protect a player|Inspect a player|Who do you suspect\?"):
                    device.press(r"Skip(?: \(.*\))?", scroll=6)
                    return True
                if _find_cached(device, post_nodes, r"Choose your target|Submit vote"):
                    choices = [player for player in players if player != device.name]
                    candidate = _find_cached(device, post_nodes, "|".join(choices), enabled=True)
                    if candidate:
                        device.click_node(candidate)
                    else:
                        device.press("|".join(choices), scroll=5)
                    device.press(r"Submit vote|Cast vote", scroll=5)
                    return True
                if _find_cached(device, post_nodes, r"Skip(?: \(.*\))?"):
                    device.press(r"Skip(?: \(.*\))?", scroll=6)
                    return True
                device.press(
                    r"Got it [—–-] hide screen|Acknowledge (?:your role and hide the screen|inspection result)",
                    scroll=4,
                )
                device.assert_absent(r"Your job|Your teammates")
                return True
            if _maybe_cached(device, nodes,
                             r"Got it [—–-] hide screen|Acknowledge (?:your role and hide the screen|inspection result|verdict|night announcement)|"
                             r"Continue|Skip(?: \(.*\))?"):
                return True
            if _find_cached(device, nodes, r"Protect a player|Inspect a player|Who do you suspect\?"):
                device.press(r"Skip(?: \(.*\))?", scroll=6)
                return True
            if (_find_cached(device, nodes, r"Day \d+ · (?:Dawn|Verdict)")
                    and not _find_cached(device, nodes, r"You are out of the game|Watch the round play out.*|Waiting for.*")):
                device.press(r"Continue|Acknowledge (?:verdict|night announcement)", scroll=6)
                return True
            choices = [player for player in players if player != device.name]
            if _find_cached(device, nodes, "Choose your target|Cast your vote"):
                if _find_cached(device, nodes, "Cast your vote"):
                    _emit_phase(on_phase, captured, "mafia-lan-vote", devices)
                candidate = _find_cached(device, nodes, "|".join(choices), enabled=True)
                if candidate:
                    device.click_node(candidate)
                else:
                    device.press("|".join(choices), scroll=5)
                device.press(r"Submit vote|Cast vote", scroll=5)
                return True
        return False

    _emit_phase(on_phase, captured, "mafia-lan-role-cover", devices)
    drive(devices, MAFIA_VERDICT, move)
    _emit_phase(on_phase, captured, "mafia-lan-results", devices)
    public_result(devices, MAFIA_VERDICT, MAFIA_VERDICT)


def whodunit(devices, *, on_round_ready=None, on_phase=None):
    host = devices[0]
    players = "|".join(device.name for device in devices)
    round_hook_done = False
    captured = set()
    host_actions = (r"Continue|Advance from the public intro to the rules briefing\.|"
                    r"Advance to the next briefing card\.|Begin the Investigation\.?|"
                    r"Reveal the Clue|Reveal this round's clue\.|Begin Discussion|Start the discussion timer\.|"
                    r"Move On|Advance from discussion to the next round or the vote\.|"
                    r"Begin the Revote|Open the revote between the tied suspects\.")

    def move():
        nonlocal round_hook_done
        host_nodes = _seat_nodes(host)
        if _find_cached(host, host_nodes, WHODUNIT_VERDICT) or _find_cached(
            host, host_nodes, r"Acknowledge the reveal and continue to post-game\."
        ):
            return False
        if on_round_ready is not None and not round_hook_done and _find_cached(
            host, host_nodes, r"Reveal the Clue|Reveal this round's clue\."
        ):
            round_hook_done = True
            on_round_ready()
            return True
        if _find_cached(host, host_nodes, WHODUNIT_HOST_PAUSED):
            if _maybe_cached(host, host_nodes, WHODUNIT_HOST_RESUME):
                return True
        if on_phase is not None:
            if (
                "whodunit-lan-intro" not in captured
                and _find_cached(host, host_nodes, r"Advance from the public intro to the rules briefing\.")
            ):
                _emit_phase(on_phase, captured, "whodunit-lan-intro", devices)
            if (
                "whodunit-lan-briefing" not in captured
                and _find_cached(host, host_nodes, r"Advance to the next briefing card\.|Begin the Investigation\.?")
            ):
                _emit_phase(on_phase, captured, "whodunit-lan-briefing", devices)
            if (
                "whodunit-lan-clue" not in captured
                and _find_cached(host, host_nodes, r"Begin Discussion|Start the discussion timer\.")
            ):
                _emit_phase(on_phase, captured, "whodunit-lan-clue", devices)
            if (
                "whodunit-lan-discussion" not in captured
                and _find_cached(host, host_nodes, r"Move On|Advance from discussion to the next round or the vote\.")
            ):
                _emit_phase(on_phase, captured, "whodunit-lan-discussion", devices)
        if _maybe_cached(host, host_nodes, host_actions):
            return True
        if _find_cached(host, host_nodes, "TIED"):
            host.press(r"Begin the Revote|Open the revote between the tied suspects\.", scroll=5)
            return True
        for device in devices:
            nodes = host_nodes if device is host else _seat_nodes(device)
            if _maybe_cached(device, nodes, WHODUNIT_PRIVACY_CONTINUE):
                return True
            if _maybe_cached(device, nodes, WHODUNIT_HIDE_PASS):
                return True
            if _maybe_cached(device, nodes, WHODUNIT_DOSSIER_DONE):
                device.press(WHODUNIT_HIDE_PASS)
                return True
            if _find_cached(device, nodes, folded_label(f"Pass to {device.name}.")):
                if not _maybe_cached(device, nodes, folded_label(f"Pass to {device.name}.")):
                    device.press("Continue", scroll=4)
                return True
            seal = _find_cached(device, nodes, r"Press and hold the wax seal to reveal your dossier\.", enabled=True)
            if seal:
                for other in devices:
                    if other is not device:
                        other.assert_absent(r"YOUR SECRET\.|YOUR MOTIVE\.|YOUR ALIBI\.")
                seal_pattern = r"Press and hold the wax seal to reveal your dossier\."
                node = None
                for _ in range(3):
                    node = next(
                        (candidate for candidate in matching(device.tree("full")["nodes"], seal_pattern)
                         if candidate.get("bounds")),
                        None,
                    )
                    if node is not None:
                        break
                    time.sleep(0.35)
                if node is None:
                    raise AssertionError(f"{device.name}: wax seal has no accessible bounds")
                bounds = node["bounds"]
                device.action("pointer.long_press", x=int(bounds["x"] + bounds["width"] / 2),
                              y=int(bounds["y"] + bounds["height"] / 2), duration_ms=2600,
                              settle=device._settle())
                device.press(WHODUNIT_DOSSIER_DONE, scroll=24)
                device.press(WHODUNIT_HIDE_PASS)
                return True
            if _find_cached(device, nodes, r".+, cast your vote\."):
                device.press(players, scroll=5)
                device.press("Confirm accusation", scroll=5)
                return True
        return False

    drive(devices, WHODUNIT_VERDICT, move)
    _emit_phase(on_phase, captured, "whodunit-lan-verdict", devices)
    public_result(devices, WHODUNIT_VERDICT, WHODUNIT_VERDICT)
