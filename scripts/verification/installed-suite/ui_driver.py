"""Bounded accessibility interactions against the pinned controller API."""

from dataclasses import dataclass
import re
import time

BIDI = dict.fromkeys([0x200E, 0x200F, *range(0x2066, 0x206A)])


def raw_labels(node):
    for key in ("label", "name", "text", "value"):
        value = str(node.get(key) or "").translate(BIDI).strip()
        if value:
            yield value
            # Compose on iOS merges identical contentDescription + child Text as "X, X".
            parts = value.split(", ")
            if len(parts) == 2 and parts[0] == parts[1]:
                yield parts[0]


def labels(node):
    for value in raw_labels(node):
        yield value
        for line in value.splitlines():
            line = line.strip()
            if line and line != value:
                yield line
            for comma_part in line.split(", "):
                comma_part = comma_part.strip()
                if comma_part and comma_part != line and comma_part != value:
                    yield comma_part
                for dot_part in comma_part.split(" · "):
                    dot_part = dot_part.strip()
                    if dot_part and dot_part != comma_part and dot_part != line and dot_part != value:
                        yield dot_part


def matching(nodes, pattern, *, exact=False):
    source = raw_labels if exact else labels
    return [node for node in nodes if any(re.fullmatch(pattern, label, re.I) for label in source(node))]


def folded_label(text):
    # Android's controller joins descendants with a middle dot; Compose on iOS joins merged text with ", " or "\n".
    sep = r"(?: · |, |\n)"
    return rf"(?s:(?:.+{sep})?{re.escape(text)}(?:{sep}.+)?)"


def actionable(node):
    return (node.get("pinned_ref") and node.get("visible") is not False and node.get("enabled") is not False
            and not {"disabled", "occluded", "hidden"}.intersection(node.get("states", [])))


def find_in(nodes, pattern, enabled=False, *, exact=False):
    matches = matching(nodes, pattern, exact=exact)
    if not enabled:
        return matches[0] if matches else None
    actionable_nodes = [node for node in matches if actionable(node)]
    if not actionable_nodes:
        return None
    button = next((node for node in actionable_nodes if node.get("role") == "button"), None)
    if button is not None:
        return button
    if not exact:
        exact_match = next(
            (node for node in actionable_nodes if any(re.fullmatch(pattern, label, re.I) for label in raw_labels(node))),
            None,
        )
        if exact_match is not None:
            return exact_match
    return actionable_nodes[0]


IDEMPOTENT_ACTIONS = frozenset({"device.info", "app.status", "tree.snapshot", "pointer.swipe", "element.scroll"})
_STATUS_CHROME = re.compile(
    r"^(?:\d{1,2}:\d{2}(?:\s*[AP]M)?|Battery\b.*|\d+\s*percent\.?|Wifi\b.*|"
    r"Mobile signal\b.*|Android System notification:.*|Phone .*(?:bar|signal).*|"
    r"Charging.*|3G|4G|5G|LTE|No SIM.*)$",
    re.I,
)


@dataclass
class Device:
    ui: object
    platform: str
    app_id: str
    name: str
    font: object

    def action(self, name, **params):
        attempts = 3 if name in IDEMPOTENT_ACTIONS else 1
        for attempt in range(attempts):
            try:
                reply = self.ui.action(name, params)
                break
            except Exception as error:
                code = getattr(error, "code", None)
                if (attempt + 1 < attempts and type(error).__name__ == "ClientError"
                        and ((getattr(error, "retryable", False)
                              and code in {"driver_timeout", "driver_not_ready", "app_not_ready",
                                           "action_outcome_unknown"})
                             or code in {"driver_error", "action_outcome_unknown"})):
                    time.sleep(1.0)
                    continue
                raise
        if not reply["ok"]:
            raise RuntimeError(f"{self.name}: {name} returned {reply['error']['code']}")
        return reply["result"]

    def tree(self, format="compact", *, limit=450, **options):
        snapshot = self.action("tree.snapshot", format=format, force_refresh=True,
                               limit=limit, max_text_len=512, **options)
        if format == "compact" and not options and isinstance(snapshot, dict):
            self._last_tree_nodes = snapshot.get("nodes") or []
        return snapshot

    def _viewport(self):
        cached = getattr(self, "_cached_viewport", None)
        if cached is not None:
            return cached
        view = self.action("device.info")["viewport"]
        self._cached_viewport = view
        return view

    def find(self, pattern, enabled=False, *, exact=False):
        return find_in(self.tree()["nodes"], pattern, enabled=enabled, exact=exact)

    def _settle(self):
        # On iOS, ui-test-actions settle="fast" polls AXe describe-ui continuously
        # during Compose Multiplatform's 500ms NavDisplay slide transition, which
        # can trigger an upstream AccessibilityElement SIGSEGV on detached nodes.
        # Disable settle polling on iOS and sleep explicitly past the transition.
        return "off" if self.platform == "ios" else "fast"

    def scroll(self, direction, *, y=None):
        # Alternate upper-middle (22%..56%) and mid (30%..64%) bands so both
        # sticky-bottom-footer layouts (host lobby) and tall-fixed-header layouts
        # (200%-scale case picker on small phones) scroll cleanly on every viewport
        # without ever starting a drag inside StickyActionBar.
        nudge = getattr(self, "_nudge_next_scroll", False)
        self._nudge_next_scroll = False
        view = self._viewport()
        x = int(view["width"] * 0.5)
        if direction in {"left", "right"}:
            left, right = int(view["width"] * 0.20), int(view["width"] * 0.80)
            start, end = (right, left) if direction == "right" else (left, right)
            swipe_y = int(y) if y is not None else int(view["height"] * 0.62)
            self.action("pointer.swipe", x=start, y=swipe_y, end_x=end, end_y=swipe_y, duration_ms=420, settle=self._settle())
            if self.platform == "ios":
                time.sleep(0.35)
            return
        if nudge:
            top_frac, bottom_frac = (0.36, 0.54)
        else:
            phase = getattr(self, "_scroll_phase", 0)
            self._scroll_phase = phase + 1
            top_frac, bottom_frac = (0.22, 0.56) if phase % 2 == 0 else (0.30, 0.64)
        top, bottom = int(view["height"] * top_frac), int(view["height"] * bottom_frac)
        start, end = (bottom, top) if direction == "down" else (top, bottom)
        # Slow drag + brief settle avoids high-velocity fling deceleration on both
        # Android (including v5.8.1+ fast async-MOVE swipes) and iOS so the next
        # click fires onClick instead of cancelling a fling or overshooting cards.
        drag_ms = 520 if self.platform == "ios" else 900
        self.action("pointer.swipe", x=x, y=start, end_x=x, end_y=end, duration_ms=drag_ms, settle=self._settle())
        time.sleep(0.22 if self.platform == "ios" else 0.18)

    def _node_bounds(self, node):
        if not isinstance(node, dict):
            return None
        bounds = node.get("bounds")
        if bounds:
            return bounds
        cached = node.get("_resolved_bounds")
        if cached is not None:
            return cached or None
        node_id = node.get("id")
        if not node_id:
            return None
        try:
            full_nodes = self.action(
                "tree.snapshot", format="full", force_refresh=False, limit=450, max_text_len=512
            ).get("nodes") or []
        except Exception:
            return None
        for candidate in full_nodes:
            if candidate.get("id") == node_id and candidate.get("bounds"):
                node["_resolved_bounds"] = candidate["bounds"]
                return candidate["bounds"]
        node["_resolved_bounds"] = False
        return None

    def _offscreen(self, node):
        if not isinstance(node, dict):
            return False
        bounds = self._node_bounds(node)
        if not bounds:
            return False
        if bounds.get("height", 0) < 20 or bounds.get("width", 0) < 20:
            return True
        try:
            height = self._viewport()["height"]
        except Exception:
            return False
        return bounds["y"] + bounds["height"] <= 0 or bounds["y"] >= height

    def _edge_clip_side(self, node):
        if self._offscreen(node):
            return "offscreen"
        bounds = self._node_bounds(node)
        if not bounds:
            return None
        try:
            height = self._viewport()["height"]
        except Exception:
            return None
        cy = bounds["y"] + bounds["height"] / 2
        # Full-screen tap overlays (e.g. "Hide the phone. Pass to ..." privacy shields)
        # intentionally span from y=0 to y=height; never treat them as edge-clipped.
        if bounds["height"] >= height * 0.50:
            return None
        # Keep scrolled targets inside the safe middle band [10%..60%] so taps never hit
        # StickyActionBar (up to ~32% height with gradient fade on 19:9 host lobbies),
        # DossierCard's 106pt bottom inset on iOS, or the edge-to-edge top status bar.
        bottom_limit = int(height * 0.60)
        top_margin = max(88, int(height * 0.10)) if self.platform == "ios" else max(140, int(height * 0.10))
        top_edge = 44 if self.platform == "ios" else 96
        if cy < top_margin or bounds["y"] < top_edge:
            return "top"
        if cy > bottom_limit or bounds["y"] + bounds["height"] > height - 20:
            return "bottom"
        return None

    def _clipped_edge(self, node, direction=None):
        return self._edge_clip_side(node) is not None

    @staticmethod
    def _is_private_text(text):
        return bool(re.search(
            r"dossier|secret|impostor|winker|alibi|motive|parlor://|"
            r"ملفك الشخصي|الدوافع|الحجج|كلمتك السرية|إنت الإمبوستر|القاتل|الجاسوس|دورك السري|غمزة",
            text, re.I,
        ) or re.search(r"\b[A-Z2-9]{6}\b", text))

    def _public_visible_sample(self, limit=8):
        seen = []
        chrome = re.compile(r"^(?:\d{1,2}:\d{2}(?:\s*[AP]M)?|Battery\b.*|\d+\s*percent\.?|Wifi\b.*|Mobile signal\b.*)$", re.I)
        try:
            for node in self.tree()["nodes"]:
                for text in labels(node):
                    if not self._is_private_text(text) and not chrome.match(text) and text not in seen:
                        seen.append(text[:40])
                    if len(seen) >= limit:
                        return seen
        except Exception:
            pass
        return seen

    @classmethod
    def _safe_label(cls, node):
        raw = str(node.get("label") or "").strip()
        if not raw:
            return ""
        return "[redacted]" if cls._is_private_text(raw) else raw[:180]

    def _tree_counts(self, pattern):
        """Privacy-safe counts about the current tree for a failed wait: how many nodes, whether the
        snapshot was truncated or left interactive nodes offscreen, and how many nodes match the
        pattern at all versus actionably (labels themselves may be private and are never included)."""
        try:
            snapshot = self.tree()
            nodes = snapshot.get("nodes") or []
            matches = matching(nodes, pattern)
            offscreen = snapshot.get("offscreen") or {}
            return (f"tree=nodes:{len(nodes)},truncated:{bool(snapshot.get('truncated'))},"
                    f"offscreen:{dict(sorted((str(k), int(v)) for k, v in offscreen.items()))},"
                    f"matches:{len(matches)},actionable:{sum(1 for node in matches if actionable(node))}")
        except Exception as error:  # noqa: BLE001 - diagnostics must never mask the assertion
            return f"tree=unavailable:{type(error).__name__}"

    def _settled(self, pattern, enabled, node, *, reads=8, interval=0.5, exact=False):
        """The target once the content stops moving. A swipe that ends at the content edge bounces on iOS,
        slowly under x86sim's translation; a tap during the bounce only stops it (run 49058852244's
        catalog card had moved 61 points by the time of the failure). Wait until two reads agree on the
        target's bounds (at most `reads` reads), then return the latest one."""
        previous = self._node_bounds(node)
        latest = node
        for _ in range(reads):
            time.sleep(interval)
            current = self.find(pattern, enabled, exact=exact)
            if not current:
                continue
            latest = current
            bounds = self._node_bounds(current)
            if bounds is None or bounds == previous:  # unknown bounds cannot be compared
                return current
            previous = bounds
        return latest

    def _wait_scroll_settle(self, previous_sig, *, reads=5, interval=0.45):
        """Wait until two consecutive viewport signatures match (at most `reads` reads)
        so a fixed-bar button tap is never swallowed by an actively decelerating ScrollView."""
        prev = previous_sig
        for _ in range(reads):
            time.sleep(interval)
            current = self._scroll_signature()
            if current == prev:
                return
            prev = current

    def _scroll_signature(self):
        nodes = self.tree().get("nodes") or []
        if nodes and any(n.get("id") and not n.get("bounds") for n in nodes):
            try:
                full_nodes = self.action(
                    "tree.snapshot", format="full", force_refresh=False, limit=450, max_text_len=512
                ).get("nodes") or []
                if full_nodes:
                    nodes = full_nodes
            except Exception:
                pass
        return tuple(
            (tuple(labels(node)), (node.get("bounds") or {}).get("y"))
            for node in nodes
        )

    def wait(self, pattern, *, enabled=False, scroll=0, timeout=30, exact=False):
        deadline = time.monotonic() + timeout
        down_seen = []
        trace = []  # bounded, privacy-safe: direction, whether the pattern matched, and its clip side
        find = (lambda: self.find(pattern, enabled, exact=True)) if exact else (lambda: self.find(pattern, enabled))
        settled_find = (lambda n: self._settled(pattern, enabled, n, exact=True)) if exact else (lambda n: self._settled(pattern, enabled, n))
        if scroll > 0:
            # Brief in-place grace poll so async disk writes / route transitions settle
            # before scrolling away from the current viewport.
            for attempt in range(3):
                node = find()
                if node:
                    if not enabled or not self._clipped_edge(node):
                        return node
                    break
                if attempt < 2 and time.monotonic() < deadline:
                    time.sleep(0.2)
            scrolled = False
            for direction, steps in (("down", scroll), ("up", scroll * 2)):
                if time.monotonic() >= deadline:
                    break
                prev_sig = None
                prev_y = None
                stale = 0
                aligned_streak = 0
                for _ in range(steps):
                    if time.monotonic() >= deadline:
                        break
                    node = find()
                    clip = self._edge_clip_side(node) if node and enabled else None
                    if len(trace) < 32:
                        y = (self._node_bounds(node) or {}).get("y") if node and clip else None
                        trace.append(f"{direction[0]}{'1' if node else '0'}{clip[0] if clip else ''}"
                                     f"{'/' + str(int(y)) if isinstance(y, (int, float)) else ''}")
                    if node and clip is None:
                        if scrolled and enabled and self.platform == "ios":
                            settled = settled_find(node)
                            clip = self._edge_clip_side(settled)
                            if clip is None:
                                return settled
                            node = settled
                        else:
                            return node
                    if node and enabled:
                        # If a target is clipped at the TOP while scrolling DOWN, break
                        # immediately into the UP pass instead of tapping behind the status bar.
                        if direction == "down" and clip == "top":
                            break
                        # If a target is clipped at the BOTTOM while scrolling UP (e.g. a tall card at
                        # large text size jumped past the middle band on an UP swipe, run 49099051898),
                        # another UP swipe pushes it offscreen below. Settle and accept it if its top
                        # stays well above any bottom bar.
                        if direction == "up" and clip == "bottom" and not self._offscreen(node):
                            bounds = self._node_bounds(node)
                            if bounds and bounds.get("y", 0) < int(self._viewport()["height"] * 0.72):
                                return settled_find(node) if self.platform == "ios" else node
                        sig = self._scroll_signature()
                        node_y = (self._node_bounds(node) or {}).get("y")
                        stale = stale + 1 if prev_sig is not None and sig == prev_sig else 0
                        # If the viewport scrolled (sig changed) while the target stayed at the
                        # exact same y, the target lives in a fixed bar (AppNavigationBar or
                        # StickyActionBar) and is already directly clickable.
                        fixed_bar = (
                            node_y is not None and prev_y is not None
                            and abs(node_y - prev_y) <= 2
                            and prev_sig is not None and sig != prev_sig
                        )
                        # Also accept an edge-clipped target at max scroll when scrolling
                        # toward that edge (bottom during down, top during up).
                        aligned = (direction == "down" and clip == "bottom") or (direction == "up" and clip == "top")
                        # A target that stays clipped toward the scroll direction through swipes sits at
                        # the end of the content (e.g. the last catalog cards on a short iPhone): it kept
                        # its y, or three swipes in a row could not bring it into the safe band. Dynamic
                        # labels such as the status-bar clock keep the signature check from seeing that.
                        aligned_streak = aligned_streak + 1 if aligned else 0
                        at_end = aligned and ((node_y is not None and prev_y is not None
                                               and abs(node_y - prev_y) <= 2) or aligned_streak >= 3)
                        if (fixed_bar or at_end or (stale >= 2 and aligned)) and not self._offscreen(node):
                            if fixed_bar:
                                if scrolled and self.platform == "ios":
                                    # A fixed bar's own y never changes during ScrollView momentum/bounce,
                                    # so wait until the viewport scroll signature settles before tapping
                                    # (otherwise iOS swallows the first tap to halt inertial scrolling).
                                    self._wait_scroll_settle(sig)
                                    settled_nodes = getattr(self, "_last_tree_nodes", None)
                                    fresh = find_in(settled_nodes, pattern, enabled=enabled, exact=exact) if settled_nodes else None
                                    return fresh or node
                                return node
                            return settled_find(node)
                        prev_sig = sig
                        prev_y = node_y
                    else:
                        prev_sig = None
                        prev_y = None
                        stale = 0
                        aligned_streak = 0
                    if time.monotonic() >= deadline:
                        break
                    self._nudge_next_scroll = bool(node and clip in {"top", "bottom"})
                    self.scroll(direction)
                    scrolled = True
                if time.monotonic() >= deadline:
                    break
                node = find()
                clip = self._edge_clip_side(node) if node and enabled else None
                if node and (clip is None or (direction == "up" and clip == "top" and not self._offscreen(node))):
                    if scrolled and enabled and self.platform == "ios":
                        return settled_find(node)
                    return node
                if direction == "down":
                    down_seen = self._public_visible_sample()
        while time.monotonic() < deadline:
            node = find()
            if node:
                return node
            time.sleep(0.25)
        end_seen = self._public_visible_sample()
        parts = [self._tree_counts(pattern)]
        if trace:
            parts.append("steps=" + ",".join(trace))
        last_click = getattr(self, "_last_click", None)
        if last_click:
            parts.append(f"last_click={last_click}")
        if down_seen:
            parts.append(f"down={down_seen}")
        if end_seen:
            parts.append(f"end={end_seen}")
        sample = f" ({', '.join(parts)})" if parts else ""
        raise AssertionError(f"{self.name}: expected accessible control {pattern}{sample}")

    @staticmethod
    def _control_identity(node):
        if not isinstance(node, dict):
            return None
        return (
            tuple(raw_labels(node)),
            node.get("role"),
            tuple(sorted(node.get("states") or ())),
        )

    @staticmethod
    def _bounds_match(first, second):
        if not isinstance(first, dict) or not isinstance(second, dict):
            return True
        return first == second

    @classmethod
    def _screen_fingerprint(cls, nodes):
        entries = []
        for node in nodes or ():
            if not isinstance(node, dict):
                continue
            lbls = tuple(lbl for lbl in raw_labels(node) if not _STATUS_CHROME.match(lbl))
            if not lbls:
                continue
            entries.append((lbls, node.get("role"), tuple(sorted(node.get("states") or ()))))
        return tuple(entries)

    def _is_android_action_outcome_unknown(self, error):
        # Narrow workaround for Android cold-boot a11y-daemon HTTP 503 (action_outcome_unknown):
        # https://github.com/ui-test-actions/ui-test-actions/issues/161
        if self.platform != "android" or type(error).__name__ != "ClientError":
            return False
        status = getattr(error, "status", None)
        if status is None:
            status = getattr(error, "status_code", None)
        code = getattr(error, "code", None)
        message = str(error)
        return (
            (status == 503 or "HTTP 503" in message)
            and (code == "action_outcome_unknown" or "action_outcome_unknown" in message)
        )

    def click_node(self, node):
        if not getattr(self, "_in_press", False):
            self._last_click = (
                "click_node",
                node.get("role"),
                self._node_bounds(node),
                node.get("states"),
                self._safe_label(node),
            )
        before_nodes = getattr(self, "_last_tree_nodes", None)
        try:
            self.action("element.click", ref=node["pinned_ref"], settle=self._settle())
        except Exception as error:
            if not self._is_android_action_outcome_unknown(error):
                raise
            # Narrow resilience guard for Android cold-boot HTTP 503 (action_outcome_unknown):
            # https://github.com/ui-test-actions/ui-test-actions/issues/161
            time.sleep(1.0)
            after_nodes = self.tree().get("nodes") or []
            target_id = self._control_identity(node)
            before_has_target = (
                before_nodes is not None
                and any(self._control_identity(candidate) == target_id for candidate in before_nodes)
            )
            if before_has_target and self._screen_fingerprint(before_nodes) != self._screen_fingerprint(after_nodes):
                return
            target_bounds = node.get("bounds")
            fresh = next(
                (candidate for candidate in after_nodes
                 if actionable(candidate)
                 and self._control_identity(candidate) == target_id
                 and self._bounds_match(target_bounds, candidate.get("bounds"))),
                None,
            )
            if fresh is None:
                return
            self.action("element.click", ref=fresh["pinned_ref"], settle=self._settle())
        if self.platform == "ios":
            # Wait past Compose Multiplatform iOS's 500ms NavDisplay slide transition
            # and AccessibilityElement teardown before the next AXe describe-ui call.
            time.sleep(0.58)

    def press(self, pattern, **kwargs):
        for attempt in range(2):
            node = self.wait(pattern, enabled=True, **kwargs)
            self._last_click = (
                pattern[:28],
                node.get("role"),
                self._node_bounds(node),
                node.get("states"),
                self._safe_label(node),
            )
            try:
                self._in_press = True
                try:
                    self.click_node(node)
                finally:
                    self._in_press = False
                return
            except Exception as error:
                # Both are refused before any tap is dispatched (stale_snapshot: the tree changed between
                # the snapshot and the click, run 49051118578), so finding the target again is safe.
                if (attempt == 0 and type(error).__name__ == "ClientError"
                        and getattr(error, "code", None) in {"element_not_actionable", "stale_snapshot"}):
                    if getattr(error, "code", None) == "element_not_actionable" and kwargs.get("scroll", 0) > 0:
                        self.scroll("down")
                    time.sleep(0.35)
                    continue
                raise

    def maybe(self, pattern):
        for attempt in range(2):
            node = self.find(pattern, enabled=True)
            if not node:
                return False
            try:
                self.click_node(node)
                return True
            except Exception as error:
                # Both are refused before any tap is dispatched when the tree changes between find and click.
                if (type(error).__name__ == "ClientError"
                        and getattr(error, "code", None) in {"element_not_actionable", "stale_snapshot"}):
                    if attempt == 0:
                        time.sleep(0.25)
                        continue
                    return False
                raise
        return False

    def _dismiss_ios_keyboard(self):
        # Never invoke keyboard.dismiss on iOS when Done/Return is absent (e.g.
        # ImeAction.Next or Arabic keyboards): ui-test-actions falls back to HID
        # Escape, which triggers Compose Multiplatform iOS Back navigation.
        try:
            view = self.action("device.info")["viewport"]
            cutoff = int(view["height"] * 0.45)
        except Exception:
            view = None
            cutoff = 0
        dismiss_keys = r"Done|Hide keyboard|Dismiss|Return|Go|تم|إخفاء لوحة المفاتيح"
        nodes = self.tree("full", scope="all")["nodes"]
        for node in matching(nodes, dismiss_keys):
            bounds = node.get("bounds")
            if actionable(node) and bounds and bounds.get("y", 0) >= cutoff:
                self.click_node(node)
                return
        # Fallback when x86sim's software keyboard stays open without an actionable
        # Done/Return key: tap top-center safe space (away from top-left Back) so
        # LibrarySurface/HeroBackdrop dismissKeyboardOnTap() hides the keyboard.
        keyboard_keys = {"q", "w", "shift", "delete", "space", "ض", "ص"}
        if view and any(
            (n.get("bounds") or {}).get("y", 0) >= cutoff and any(lbl.lower() in keyboard_keys for lbl in labels(n))
            for n in nodes
        ):
            self.action(
                "pointer.click",
                x=int(view["width"] * 0.5),
                y=max(64, int(view["height"] * 0.08)),
                settle="off",
            )
            time.sleep(0.35)

    def field(self, pattern, text, *, clear=False, scroll=4, dismiss=True):
        for attempt in range(3):
            node = self.wait(pattern, enabled=True, scroll=scroll)
            try:
                self.click_node(node)
                if self.platform == "ios" and clear:
                    # ui-test-actions's x86sim backend rejects text.insert(replace=True) with 400
                    # invalid_arguments (append-only) and exposes verified native replacement via text.replace.
                    self.action("text.replace", text=text, settle=self._settle())
                else:
                    self.action("text.insert", text=text, replace=clear, settle=self._settle())
                break
            except Exception as error:
                code = getattr(error, "code", None)
                # Refused before modifying text (stale_snapshot or unfocused field on translated x86sim),
                # or transient x86sim type subprocess error (ui-test-actions#165) when clear=True allows
                # idempotent native replacement via text.replace.
                if (attempt < 2 and type(error).__name__ == "ClientError"
                        and (code in {"element_not_actionable", "stale_snapshot"}
                             or (self.platform == "ios" and clear and code == "backend_failed"))):
                    if attempt == 0 and scroll > 0 and code != "backend_failed":
                        self.scroll("down")
                    time.sleep(1.0 if code == "backend_failed" else 0.5)
                    continue
                raise
        if self.platform == "ios":
            time.sleep(0.35)
            if not self.maybe("Allow Paste"):
                time.sleep(0.35)
                self.maybe("Allow Paste")
            if dismiss:
                self._dismiss_ios_keyboard()
            return
        if dismiss:
            self.action("keyboard.dismiss")

    def tag(self):
        # Every backend, x86sim included since ui-test-actions v5.4.3, reports the app's main process
        # ID as pid (null while stopped).
        return self.action("app.status", id=self.app_id).get("pid")

    def ready(self):
        from agent import ClientError

        deadline = time.monotonic() + 60
        while time.monotonic() < deadline:
            try:
                reply = self.ui.wait_ready(self.app_id, timeout_ms=6000, require_tree=True)
                if reply["ok"] and reply["result"]["ready"]:
                    if self.platform == "android":
                        # Warm up Android a11y-daemon after cold boot before the first mutating tap:
                        # https://github.com/ui-test-actions/ui-test-actions/issues/161
                        self.tree()
                        time.sleep(0.75)
                        self.tree()
                    return
            except ClientError as error:
                if (error.code not in {"app_not_ready", "driver_not_ready", "driver_timeout", "action_outcome_unknown"}
                        or not error.retryable):
                    raise
            time.sleep(0.25)
        raise TimeoutError(f"{self.name}: app accessibility tree did not become ready")

    def restart(self):
        before = self.tag()
        # x86sim's restart terminates, relaunches and waits for readiness within one budget of at most
        # 60 s (the controller contract's limit); after a content-size change the translated terminate
        # can need most of it. Leave readiness to ready() below, which has its own 60 s.
        options = {"wait_ready": False, "timeout_ms": 60000} if self.platform == "ios" else {}
        try:
            self.action("app.restart", id=self.app_id, **options)
        except Exception as error:
            # An x86sim relaunch right after a content-size change outlasted the controller's gateway
            # timeout (HTTP 504 backend_failed, run 49048707782). The restart is not sent again: the
            # app must become ready and report a new main pid, as for any other restart.
            if (self.platform != "ios" or type(error).__name__ != "ClientError"
                    or getattr(error, "code", None) != "backend_failed"):
                raise
        self.ready()
        after = self.tag()
        if not before or not after or before == after:
            raise AssertionError(f"{self.name}: expected a new app process")
        return before, after

    def assert_absent(self, pattern):
        if self.find(pattern):
            raise AssertionError(f"{self.name}: unexpected accessible control {pattern}")

    def absent_until_stable(self, pattern):
        count = 0
        # Three fresh accessibility reads on translated x86sim can take ~7-8 s on their own;
        # allow a bounded 25 s window on iOS while keeping the exact 3-consecutive-absent check.
        deadline = time.monotonic() + (25 if self.platform == "ios" else 8)
        while time.monotonic() < deadline:
            count = count + 1 if not self.find(pattern) else 0
            if count == 3:
                return
            time.sleep(0.3)
        raise AssertionError("Deleted controls remained in the accessibility tree")
