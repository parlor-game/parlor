"""Plan one concurrent native roster per selected host direction."""

import json
import os
from pathlib import Path

from lobbies import BY_ID
from viewports import VIEWPORTS

# iOS runs as the arm64 Simulator app in x86sim, translated on ubuntu-24.04 (no macOS runner).
PLATFORMS = {"android": "ubuntu-24.04", "ios": "ubuntu-24.04"}
# x86sim's mDNSResponder stand-in answers Bonjour only on the device itself or through its own
# broker; it neither sends nor receives wire mDNS, so an x86sim seat can neither discover nor be
# discovered by the Android seats' P2pKit NSD
# (https://github.com/ios-linux/ios-on-linux/issues/17). Distributed rosters are therefore
# Android-only; the lost Android-iOS interoperability is a documented release gate.
DISTRIBUTED_PLATFORMS = ("android",)
PRESET_GAMES = ("ghamza", "word-impostor", "egyptian-dominoes")
UX = "ux-and-single-device"
SOCIAL = "social-features"
PRESETS = "multiplayer-presets-351"
MULTIPLAYER = "six-games-multiplayer"
VISUAL = "visual-review"


def plan(suite, game, host_platform):
    if suite not in (UX, SOCIAL, PRESETS, MULTIPLAYER, VISUAL) or game not in ("all", *BY_ID):
        raise ValueError("Invalid suite or game")
    if host_platform not in DISTRIBUTED_PLATFORMS:
        raise ValueError("Invalid host platform")
    if suite in (UX, SOCIAL):
        return [row(platform, platform, 1, [], (), False) for platform in PLATFORMS]
    if suite == VISUAL:
        return [dict(row(platform, platform, 1, [], (), False), viewport=viewport)
                for platform in PLATFORMS for viewport in VIEWPORTS]
    games = PRESET_GAMES if suite == PRESETS else tuple(BY_ID) if game == "all" else (game,)
    count = max(BY_ID[entry].seats for entry in games)
    rows = []
    for host in DISTRIBUTED_PLATFORMS:
        layout = [host] * count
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
