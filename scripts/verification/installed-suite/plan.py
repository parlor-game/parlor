"""Plan one concurrent native roster per selected host direction."""

import json
import os
from pathlib import Path

from lobbies import BY_ID
from viewports import VIEWPORTS

# iOS runs as the arm64 Simulator app in x86sim, translated on ubuntu-24.04 (no macOS runner).
PLATFORMS = {"android": "ubuntu-24.04", "ios": "ubuntu-24.04"}
# Distributed rosters join Android TAP and Linux x86sim veth (X86SIM_MDNS_WIRE) seats across
# separate ubuntu-24.04 runners over the mutually authenticated TLS-1.3 Ethernet relay.
DISTRIBUTED_PLATFORMS = ("android", "ios")
HOST_CHOICES = ("android", "ios", "both", "android-only")
PRESET_GAMES = ("ghamza", "word-impostor", "egyptian-dominoes")
UX = "ux-and-single-device"
SOCIAL = "social-features"
PASS_AND_PLAY_AUDIT = "pass-and-play-audit"
PRESETS = "multiplayer-presets-351"
MULTIPLAYER = "six-games-multiplayer"
INTEROP_AUDIT = "mobile-interop-audit"
VISUAL = "visual-review"
MIXED_LAYOUTS = {
    "android": ("android", "ios", "ios", "android", "ios", "android"),
    "ios": ("ios", "android", "android", "ios", "android", "ios"),
}


def plan(suite, game, host_platform):
    if (suite not in (UX, SOCIAL, PASS_AND_PLAY_AUDIT, PRESETS, MULTIPLAYER, INTEROP_AUDIT, VISUAL)
            or game not in ("all", *BY_ID)):
        raise ValueError("Invalid suite or game")
    if host_platform not in HOST_CHOICES:
        raise ValueError("Invalid host platform")
    if suite in (UX, SOCIAL, PASS_AND_PLAY_AUDIT):
        return [row(platform, platform, 1, [], (), False) for platform in PLATFORMS]
    if suite == VISUAL:
        return [dict(row(platform, platform, 1, [], (), False), viewport=viewport)
                for platform in PLATFORMS for viewport in VIEWPORTS]
    if suite == INTEROP_AUDIT:
        games = ("ghamza", "last-light", "word-impostor")
        count = 4
    else:
        games = PRESET_GAMES if suite == PRESETS else tuple(BY_ID) if game == "all" else (game,)
        count = max(BY_ID[entry].seats for entry in games)
    directions = DISTRIBUTED_PLATFORMS if host_platform == "both" else ("android",) if host_platform == "android-only" else (host_platform,)
    rows = []
    for host in directions:
        layout = ["android"] * count if host_platform == "android-only" else list(MIXED_LAYOUTS[host][:count])
        rows.extend(row(platform, host, seat, layout, games, True)
                    for seat, platform in enumerate(layout, 1))
    return rows


def row(platform, host, seat, layout, games, distributed):
    return dict(target=platform, runner=PLATFORMS[platform], host=host, seat=seat,
                layout=json.dumps(layout), games=json.dumps(games), distributed=distributed)


if __name__ == "__main__":
    matrix = plan(os.environ["SUITE"], os.environ["GAME"], os.environ["HOST_PLATFORM"])
    with Path(os.environ["GITHUB_OUTPUT"]).open("a") as output:
        print("matrix=" + json.dumps({"include": matrix}, separators=(",", ":")), file=output)
