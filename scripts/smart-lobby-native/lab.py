"""Build a runner plan and manage one UI Test Actions controller per device."""
from concurrent.futures import ThreadPoolExecutor
import hashlib
import ipaddress
import json
import os
from pathlib import Path
import re
import shlex
import subprocess
import struct
import plistlib
import sys
import time
from math import isfinite
from urllib.parse import urlsplit

from diagnostics import STREAM_EVENTS

CONFIG = Path(os.environ.get("PARLOR_NATIVE_CONFIG", "scripts/smart-lobby-native/dispatch.json"))
DURATION = os.environ.get("PARLOR_UI_DURATION", "80")
CONTROLLER_PIN = "ba613cfd496c4bac706ce012fa6f0672e6cb7890"
ANDROID_PRESET_CONTROLLER_PIN = "adf005cbd7adb3c150e1eaa326b145e4aa85d939"
PRESET_CANDIDATE = "ee3f92539e405f4562e3f3a1ea516c6ae4572823"
RETAINED_CANDIDATE = "e4e2b73a6286212c9f8c19ec3e421238fbbf4deb"
DUAL_IOS_SOURCE = "0438fc6ff53780e87fa111f68352b15dd44a3ec3"
DUAL_IOS_PRODUCER = 45121464371


def configuration():
    if os.environ.get("GITHUB_EVENT_NAME") == "push":
        payload = json.loads(CONFIG.read_text())
        pairing, digests = payload["pairing"], payload["token_digests"]
    else:
        pairing = os.environ["PAIRING"]
        digests = json.loads(os.environ["DIGESTS"])
    if pairing not in {"android", "ios", "mixed", "distributed"} or not isinstance(digests, list):
        raise ValueError("Invalid pairing or credential digest array")
    counts = {"mixed": {2}, "distributed": set(range(2, 7))}.get(pairing, {2, 3, 5, 6})
    if os.environ.get("PARLOR_COMPONENT_SMOKE") == "1" and pairing in {"android", "ios"}:
        counts = {1}
    if (
        len(digests) not in counts
        or any(not isinstance(digest, str) or not re.fullmatch(r"[0-9a-f]{64}", digest)
               for digest in digests)
        or len(digests) != len(set(digests))
    ):
        raise ValueError("Provide a distinct SHA-256 digest per requested device")
    return pairing, digests


def plan():
    pairing, digests = configuration()
    payload = json.loads(CONFIG.read_text()) if os.environ.get("GITHUB_EVENT_NAME") == "push" else {}
    candidate = payload.get("candidate", RETAINED_CANDIDATE)
    observe_reconnect = payload.get("observe_reconnect") is True
    reuse_candidate = payload.get("reuse_candidate") is True
    staged_ios_pair = payload.get("staged_ios_pair") is True
    extended_match = payload.get("extended_match") is True
    if not isinstance(candidate, str) or not re.fullmatch(r"[0-9a-f]{40}", candidate):
        raise ValueError("Candidate must be an exact commit SHA")
    if extended_match and (pairing != "mixed" or not reuse_candidate or
                           not observe_reconnect or candidate != DUAL_IOS_SOURCE):
        raise ValueError("The extended match requires the exact retained mixed-platform builds")
    if observe_reconnect and (pairing != "mixed" or reuse_candidate != extended_match or candidate == RETAINED_CANDIDATE):
        raise ValueError("Reconnect observations require a verified mixed pair")
    if staged_ios_pair and (pairing != "ios" or len(digests) != 2 or not reuse_candidate or
                            observe_reconnect or candidate != DUAL_IOS_SOURCE):
        raise ValueError("The staged simulator pair requires the pinned two-iOS build")
    distributed = pairing == "distributed"
    layout = payload.get("platforms")
    producers = payload.get("external_producers")
    ios_runner = payload.get("ios_lab_runner", "macos-26")
    if ios_runner not in ("macos-26", "macos-15") or (ios_runner != "macos-26" and not distributed):
        raise ValueError("Unsupported iOS lab image")
    if distributed and (not isinstance(layout, list) or len(layout) != len(digests) or
                        any(platform not in ("android", "ios") for platform in layout) or
                        layout.count("ios") > 5 or
                        (reuse_candidate and candidate != DUAL_IOS_SOURCE and producers is None)):
        raise ValueError("Distributed jobs require a supported roster and an exact build source")
    if producers is not None and (
        not distributed or not reuse_candidate or not isinstance(producers, dict) or set(producers) != set(layout)
        or any(not isinstance(item, dict) or set(item) != {"run", "harness_sha"}
               or type(item["run"]) is not int or item["run"] <= 0
               or not isinstance(item["harness_sha"], str) or not re.fullmatch(r"[0-9a-f]{40}", item["harness_sha"])
               for item in producers.values())
    ):
        raise ValueError("Expected one exact verified build producer per platform")
    if candidate != RETAINED_CANDIDATE and not (observe_reconnect or staged_ios_pair or distributed):
        raise ValueError("An alternate candidate is only used for the reconnect experiment")
    runners = {"android": "ubuntu-24.04", "ios": "macos-26"}
    targets = ("android", "ios") if pairing == "mixed" else (pairing,)
    if distributed:
        targets = tuple(dict.fromkeys(layout))
        labs = [{"target": platform, "runner": ios_runner if platform == "ios" else runners[platform],
                 "pairing": pairing, "count": 1, "seat": seat} for seat, platform in enumerate(layout, 1)]
    else:
        labs = [{"target": target, "runner": runners[target], "pairing": pairing,
                 "count": 1 if pairing == "mixed" else len(digests)} for target in targets]
    retained_mafia_android = payload.get("retained_mafia_android") is True
    if retained_mafia_android and (
        candidate != "2cafa111b5f4f302e0c3a3239ebd721c9c80c2ca"
        or not distributed or layout != ["ios", "android", "android", "android", "android"]
        or reuse_candidate or observe_reconnect or producers is not None
    ):
        raise ValueError("Retained Mafia APK requires the reviewed five-seat iOS-hosted route")
    builds = [{"target": target, "runner": runners[target]} for target in targets
              if (distributed or observe_reconnect or target == "ios")
              and not (retained_mafia_android and target == "android")]
    with Path(os.environ["GITHUB_OUTPUT"]).open("a") as stream:
        print(f"layout={json.dumps(layout, separators=(',', ':'))}", file=stream)
        print(f"build={json.dumps(builds, separators=(',', ':'))}", file=stream)
        print(f"lab={json.dumps(labs, separators=(',', ':'))}", file=stream)
        print(f"reuse_candidate={str(reuse_candidate).lower()}", file=stream)
        print(f"retained_mafia_android={str(retained_mafia_android).lower()}", file=stream)
        print(f"external_producers={str(producers is not None).lower()}", file=stream)
        print(f"observe_reconnect={str(observe_reconnect).lower()}", file=stream)
        print(f"staged_ios_pair={str(staged_ios_pair).lower()}", file=stream)
        print(f"extended_match={str(extended_match).lower()}", file=stream)
        print(f"ios_retained_run={DUAL_IOS_PRODUCER if staged_ios_pair else 45082889009}", file=stream)
        print(f"candidate={candidate}", file=stream)


def external_producer():
    target = os.environ["TARGET"]
    expected = {
        "android": {"native-android-macos-build.yml": {"build", "build (android)"}},
        "ios": {"smart-lobby-native-ui.yml": {"build (ios, macos-26)"},
                "native-android-macos-build.yml": {"build (ios)"}},
    }
    payload = json.loads(CONFIG.read_text())
    producer = payload["external_producers"][target]
    run_id = producer["run"]
    if type(run_id) is not int or run_id <= 0 or payload["candidate"] != os.environ["CANDIDATE"]:
        raise ValueError("Invalid external build producer request")
    repo = "parlor-game/parlor"
    route = f"repos/{repo}/actions/runs/{run_id}"

    def read(suffix=""):
        return json.loads(subprocess.check_output(["gh", "api", route + suffix], text=True))

    run = read()
    workflow_path = run["path"].split("@", 1)[0]
    retained = {
        "android": (46182909930, "45ebd788ee913c3ee750e0cfd5ec2b8bdf43d012",
                    15278542056, "sha256:1c214351f45b27770aaa9b68c379578aad8bbe52d89811b1c9bfffe750460f93",
                    "build (android, ubuntu-24.04)"),
        "ios": (46188493129, "73e53a83dcafb7a610a4cd5a38392895662abc15",
                15281147952, "sha256:9e280b9a2cedbac99717e69dc77be0a7ea3c6d30a3856488eeba6a3369b8dcfe",
                "build (ios, macos-26)"),
    }
    candidate = payload["candidate"]
    if candidate == "ee3f92539e405f4562e3f3a1ea516c6ae4572823":
        retained = {
            "android": (46249910260, "1434f42ca00cb51f91b68d69b2a9d754c2d480e5",
                        15305448230, "sha256:8ef13056695f1b9e979e191e82bc83740e6804f2f258c423fb2ca3c2d2b61efd",
                        "build (android, ubuntu-24.04)"),
            "ios": (46249910260, "1434f42ca00cb51f91b68d69b2a9d754c2d480e5",
                    15305684202, "sha256:0af8a8bdbcb28c739d4b1526f2dd542dff9acd54403452b072d332fd8f17d6d7",
                    "build (ios, macos-26)"),
        }
    pinned_run, pinned_harness, pinned_artifact, pinned_digest, pinned_job = retained[target]
    reuse_pinned = (run_id == pinned_run and producer["harness_sha"] == pinned_harness
                    and candidate in {"2cafa111b5f4f302e0c3a3239ebd721c9c80c2ca",
                                      "ee3f92539e405f4562e3f3a1ea516c6ae4572823"})
    allowed_branch = "test/smart-lobby-native-ui" if reuse_pinned else "test/distributed-smart-lobby"
    allowed_jobs = expected[target].get(workflow_path.removeprefix(".github/workflows/"), set())
    if reuse_pinned and workflow_path == ".github/workflows/smart-lobby-native-ui.yml":
        allowed_jobs = {pinned_job}
    if (run["id"] != run_id or run["event"] != "push" or run["status"] != "completed"
            or run["repository"]["full_name"] != repo or run["head_repository"]["full_name"] != repo
            or run["head_branch"] != allowed_branch
            or not workflow_path.startswith(".github/workflows/") or not allowed_jobs
            or run["head_sha"] != producer["harness_sha"]):
        raise ValueError("External build is outside the expected workflow and revision")
    jobs = read("/jobs?per_page=60")["jobs"]
    if not any(job["name"] in allowed_jobs and job["status"] == "completed" and job["conclusion"] == "success"
               for job in jobs):
        raise ValueError("The original exact build job has no successful result")
    name = f"candidate-{target}-1"
    matches = [item for item in read("/artifacts?per_page=60")["artifacts"]
               if item["name"] == name and not item["expired"] and item["workflow_run"]["id"] == run_id]
    if len(matches) != 1 or (reuse_pinned and
                            (matches[0]["id"], matches[0]["digest"]) != (pinned_artifact, pinned_digest)):
        raise ValueError("Expected one unexpired artifact from the original build")
    with Path(os.environ["GITHUB_OUTPUT"]).open("a") as stream:
        print(f"run={run_id}", file=stream)


def manifest():
    root = Path(sys.argv[2])
    if not (root / "Info.plist").is_file():
        raise ValueError("Missing application bundle")
    files = {}
    for path in sorted(root.rglob("*")):
        entry = path.relative_to(root).as_posix()
        if path.is_symlink():
            files[entry] = {"link": os.readlink(path)}
        elif path.is_file():
            with path.open("rb") as stream:
                files[entry] = hashlib.file_digest(stream, "sha256").hexdigest()
    print(json.dumps(files, indent=2))


def ios_home_launch():
    device, bundle_label = sys.argv[2:]
    if not re.fullmatch(r"[0-9A-Fa-f-]{36}", device) or not 1 <= len(bundle_label) <= 60:
        raise ValueError("Expected an owned Simulator and the verified application display name")
    binary = (Path(os.environ["RUNNER_TEMP"]) / "parlor-axe-path").read_text().strip()
    observation = subprocess.run([binary, "describe-ui", "--udid", device], capture_output=True, check=True,
                                 timeout=30)
    if len(observation.stdout) > 4_000_000:
        raise ValueError("Unexpectedly large Simulator home observation")
    pending = json.loads(observation.stdout)
    if not isinstance(pending, list):
        raise ValueError("Missing native accessibility inspection")
    points = set()
    while pending:
        item = pending.pop()
        if not isinstance(item, dict):
            continue
        if isinstance(item.get("children"), list):
            pending.extend(item["children"])
        role = str(item.get("role") or item.get("type") or "").lower()
        frame = item.get("frame")
        if (item.get("AXLabel") or item.get("title")) != bundle_label or not isinstance(frame, dict):
            continue
        if "icon" not in role and "button" not in role:
            continue
        geometry = [frame.get(key) for key in ("x", "y", "width", "height")]
        if not all(type(value) in (float, int) and isfinite(value) for value in geometry):
            continue
        x, y, width, height = geometry
        if 0 <= x < 600 and 0 <= y < 1100 and 24 <= width <= 180 and 24 <= height <= 180:
            points.add((round(x + width / 2), round(y + height / 2)))
    if len(points) != 1:
        raise ValueError("Installed app icon was not uniquely visible in this owned Simulator")
    [(x, y)] = points
    subprocess.run([binary, "tap", "-x", str(x), "-y", str(y), "--udid", device], capture_output=True,
                   check=True, timeout=30)


def check_ios_entitlement():
    binary = Path(sys.argv[2]).read_bytes()
    expected = sys.argv[3]
    magic, architecture, _, _, command_count, _, _, _ = struct.unpack_from("<8I", binary)
    expected_architecture = {"arm64": 0x0100000c, "x86_64": 0x01000007}[
        os.environ.get("PARLOR_IOS_BUILD_ARCH", "arm64")]
    if (magic, architecture) != (0xfeedfacf, expected_architecture):
        raise ValueError("Simulator executable architecture does not match the expected Mach-O slice")
    cursor = 32
    for _ in range(command_count):
        command, size = struct.unpack_from("<2I", binary, cursor)
        if command == 0x19:  # LC_SEGMENT_64
            count, = struct.unpack_from("<I", binary, cursor + 64)
            for n in range(count):
                section = cursor + 72 + n * 80
                if binary[section:section + 16].rstrip(b"\x00") != b"__entitlements":
                    continue
                _, length, offset = struct.unpack_from("<QQI", binary, section + 32)
                rights = plistlib.loads(binary[offset:offset + length].rstrip(b"\x00"))
                if rights.get("application-identifier") != expected or rights.get("keychain-access-groups") != [expected]:
                    raise ValueError("Simulator app lacks the pinned test-only Keychain entitlement")
                print(json.dumps({"application_identifier": expected, "keychain_access_groups": [expected]}))
                return
        cursor += size
    raise ValueError("Simulator app lacks embedded entitlements")



def current_wifi_addresses(devices):
    addresses = {}
    for device in devices:
        output = subprocess.run(
            ["adb", "-s", device, "shell", "ip", "-4", "addr", "show", "wlan0"],
            capture_output=True, text=True, check=True, timeout=8,
        ).stdout
        address, = re.findall(r"\binet ([0-9.]+/[0-9]+)", output)
        addresses[device] = ipaddress.IPv4Interface(address)
    if (len({entry.ip for entry in addresses.values()}) != len(devices)
            or len({entry.network for entry in addresses.values()}) != 1
            or not all(entry.ip.is_private for entry in addresses.values())):
        raise ValueError("Guest Wi-Fi addresses do not represent one shared LAN")
    return addresses


def wait_for_wifi_addresses(devices, seconds=35):
    deadline = time.monotonic() + seconds
    while True:
        try:
            return current_wifi_addresses(devices)
        except ValueError as error:
            # DHCP can briefly have no address after reconnecting an emulator.
            if time.monotonic() >= deadline:
                raise ValueError("Distinct guest Wi-Fi addresses did not settle") from error
            time.sleep(2)


def probe_wifi(addresses):
    probes = []
    for source in addresses:
        for peer in addresses:
            if source == peer:
                continue
            reply = subprocess.run(
                ["adb", "-s", source, "shell", "ping", "-I", "wlan0", "-c", "3", "-W", "2",
                 str(addresses[peer].ip)], capture_output=True, text=True, timeout=12,
            )
            match = re.search(r"3 packets transmitted, (\d+) (?:packets )?received", reply.stdout)
            probes.append({"from": source, "to": peer, "sent": 3,
                           "received": int(match[1]) if match else 0})
    return probes


def reassociate_wifi(guests):
    for target in guests:
        for mode in ("disable", "enable"):
            subprocess.run(["adb", "-s", target, "shell", "svc", "wifi", mode], check=True, timeout=8)
            if mode == "disable":
                time.sleep(2)
    time.sleep(8)


def wifi():
    temp = Path(os.environ["RUNNER_TEMP"])
    devices = (temp / "parlor-devices").read_text().splitlines()
    evidence = temp / "parlor-proof"
    for attempt in (1, 2):
        addresses = wait_for_wifi_addresses(devices)
        probes = probe_wifi(addresses)
        missing = sorted({probe["to"] for probe in probes if probe["received"] != 3})
        report = evidence / ("shared-wifi.json" if not missing else f"shared-wifi-incomplete-{attempt}.json")
        report.write_text(json.dumps({"addresses": {k: str(v) for k, v in addresses.items()},
                                      "icmp": probes}, indent=2) + "\n")
        if not missing:
            return
        print(f"Wi-Fi preflight attempt {attempt} missed inbound probes on {len(missing)} guests", flush=True)
        if attempt == 1:
            reassociate_wifi(missing)
    raise ValueError("Guest-to-guest Wi-Fi probes did not all succeed")


def directories(temp):
    root = temp / "parlor-controllers"
    return sorted(root.glob("device-*"))


def stop(temp):
    for root in directories(temp):
        for control in root.glob("attempt-*/ui-session-*"):
            (control / "stop").touch()


def start_one(temp, index, device, digest, pairing):
    target = os.environ["TARGET"]
    root = temp / "parlor-controllers" / f"device-{index}"
    root.mkdir(mode=0o700, parents=True)
    package = "me.parlor.android.debug" if target == "android" else "me.parlor.ios.debug"
    diagnostic_events = pairing == "distributed" or os.environ.get("PARLOR_NATIVE_DIAGNOSTICS") == "1"
    launch = []
    if target == "ios" and re.fullmatch(r"[0-9a-fA-F-]{36}", device):
        if pairing == "distributed":
            # The exact installed app is already running in this guest.
            # Starting the controller need not launch it a second time.
            receipt = temp / "parlor-proof" / device / "app-launch.txt"
            if not re.fullmatch(rf"{re.escape(package)}:\s+[1-9][0-9]*", receipt.read_text().strip()):
                raise ValueError("Missing verified native app process")
        else:
            launch = ["xcrun", "simctl", "launch", device, package]
    environment = {
        **os.environ,
        "UI_TEST_TARGET": target,
        "UI_TEST_DEVICE": device,
        "UI_TEST_TOKEN_SHA256": digest,
        "UI_TEST_DURATION": DURATION,
        "UI_TEST_STARTUP_TIMEOUT": "90",
        "UI_TEST_TRANSPORT": "cloudflare-quick",
        "UI_TEST_APP_IDS": package,
        "UI_TEST_DEEPLINK_SCHEMES": "parlor",
        "UI_TEST_ANDROID_IME": "0",
        "UI_TEST_ANDROID_A11Y_DAEMON": "1",
        "UI_TEST_DEVICE_ISOLATION": "1",
        "UI_TEST_AGENT_ID": f"parlor-{target}-{index}",
        "UI_TEST_IOS_AXE": (temp / "parlor-axe-path").read_text().strip()
        if target == "ios" else "",
        "UI_TEST_LAUNCH": shlex.join(launch),
    }
    lifecycle = Path(os.environ["LAN_UI_DIR"]) / "lifecycle.py"
    if target == "android" and pairing == "mixed" and os.environ.get("LAN_FAULTS") == "1":
        environment["UI_TEST_NETWORK_CONTROL"] = str(temp / "mobile-lan/control/link.sock")
        environment["PARLOR_NETWORK_CONTROL_ROOT"] = str(temp)
    visual_fallback = os.environ.get("GITHUB_EVENT_NAME") != "push" or not json.loads(CONFIG.read_text()).get(
        "require_native_ios", False
    )
    # Lifecycle output can contain control endpoints. Send only closed-vocabulary
    # startup categories to Actions and retain raw output in the job's private dir.
    markers = (
        "timed out", "identity", "screen capture", "accessibility", "booted ios simulator",
        "mid-session", "did not report the geometry", "out of alignment", "modulenotfounderror",
        "no display", "no supported", "failed to start tunnel", "did not publish", "connection refused",
        "rate limit", "too many requests", "failed to fetch", "cloudflared", "device offline",
        "device not found", "no devices/emulators found", "cannot connect", "permission denied",
        "temporary failure", "address already in use", "screenshot", "http 429", "status 429",
        "ui server exited with status", "could not confirm cleanup", "startup was cancelled",
        "no matching distribution found", "could not find a version", "certificate_verify_failed",
        "failed to establish a new connection", "externally-managed-environment", "returned non-zero exit status",
        "jsondecodeerror", "filenotfounderror", "brokenpipeerror", "traceback",
    )
    for attempt in range(1, 3):
        attempt_root = root / f"attempt-{attempt}"
        attempt_root.mkdir(mode=0o700)
        environment.update(RUNNER_TEMP=str(attempt_root), GITHUB_OUTPUT=str(attempt_root / "output"),
                           GITHUB_STEP_SUMMARY=str(attempt_root / "summary"))
        if diagnostic_events:
            events_file = attempt_root / "live-parlor-events.jsonl"
            events_file.touch(mode=0o600)
            environment["UI_TEST_DIAGNOSTIC_LOGS"] = json.dumps({
                "parlor_transport": {"path": events_file.name, "events": sorted(STREAM_EVENTS)},
            })
        logfile = attempt_root / "start.log"
        try:
            with logfile.open("wb") as log:
                subprocess.run([sys.executable, str(lifecycle), "start"], env=environment,
                               stdout=log, stderr=subprocess.STDOUT, check=True, timeout=300)
            break
        except (subprocess.CalledProcessError, subprocess.TimeoutExpired):
            lines = logfile.read_text(errors="replace").lower()
            clues = ", ".join(marker for marker in markers if marker in lines)
            print(f"{target} guest {index} controller startup attempt {attempt}: "
                  f"{clues or 'no recognized diagnostic marker'}", flush=True)
            # The upstream lifecycle creates its directory before startup.
            # A failed attempt is retryable only after it has stopped and
            # never published a connection document.
            sessions = list(attempt_root.glob("ui-session-*"))
            if attempt == 2 or any((s / "connection.json").exists() or not (s / "outcome").exists()
                                   for s in sessions):
                raise
            if target == "ios" and pairing in ("mixed", "distributed") and visual_fallback and any(
                marker in lines for marker in ("axe", "screen capture", "accessibility", "out of alignment")
            ):
                environment["UI_TEST_IOS_AXE"] = ""
            time.sleep(4 + index)
    connection, = attempt_root.glob("ui-session-*/connection.json")
    data = json.loads(connection.read_text())
    origin = urlsplit(data["url"])
    if (data["target"] != target or data["transport"] != "cloudflare-quick"
            or origin.scheme != "https"
            or not re.fullmatch(r"[a-z0-9-]+\.trycloudflare\.com", origin.netloc)
            or origin.path not in {"", "/"} or origin.query or origin.fragment
            or not re.fullmatch(r"[a-zA-Z0-9_-]+", data["session_id"])):
        raise ValueError("Unexpected UI connection format")
    # Publish only bearer-free connection fields. The caller keeps all raw tokens.
    safe = {key: data[key] for key in ("url", "target", "transport", "session_id", "expires_unix")}
    controller_pin = (
        ANDROID_PRESET_CONTROLLER_PIN
        if target == "android" and os.environ["CANDIDATE"] == PRESET_CANDIDATE else CONTROLLER_PIN
    )
    actual_pin = subprocess.check_output(["git", "-C", os.environ["LAN_UI_DIR"], "rev-parse", "HEAD"], text=True).strip()
    if actual_pin != controller_pin:
        raise ValueError("UI controller checkout does not match the expected revision")
    safe.update(device=device, device_index=index, controller_pin=controller_pin)
    (temp / "parlor-connections" / f"{target}-{index}.json").write_text(json.dumps(safe, indent=2))
    if diagnostic_events:
        subprocess.Popen([sys.executable, str(Path(__file__).with_name("diagnostics.py")),
                          "stream", target, device, str(events_file), str(connection.with_name("outcome"))],
                         stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
                         start_new_session=True)
    # Start the lease immediately. The public artifact upload runs in the next step.
    environment.update(UI_TEST_CONNECTION_FILE=str(connection), UI_TEST_PUBLISH_OUTCOME="success")
    with (root / "hold.log").open("wb") as log:
        subprocess.Popen([sys.executable, str(lifecycle), "hold"], env=environment,
                         stdout=log, stderr=subprocess.STDOUT, start_new_session=True)


def start():
    pairing, digests = configuration()
    temp = Path(os.environ["RUNNER_TEMP"])
    target = os.environ["TARGET"]
    devices = (temp / "parlor-devices").read_text().splitlines()
    if pairing == "mixed":
        digests = [digests[0 if target == "android" else 1]]
    offset = 1
    if pairing == "distributed":
        offset = int(os.environ["LAB_SEAT"])
        if not 1 <= offset <= len(digests):
            raise ValueError("Invalid distributed seat")
        digests = [digests[offset - 1]]
    if len(devices) != len(digests) or len(set(devices)) != len(devices):
        raise ValueError("Independent device allocations do not match the operator roster")
    (temp / "parlor-connections").mkdir()
    with ThreadPoolExecutor(max_workers=1 if pairing == "ios" else min(2, len(devices))) as pool:
        jobs = [pool.submit(start_one, temp, index, device, digest, pairing)
                for index, (device, digest) in enumerate(zip(devices, digests), offset)]
        for job in jobs:
            job.result()
    print(f"Opened {len(devices)} independent {target} UI controllers", flush=True)


def hold():
    temp = Path(os.environ["RUNNER_TEMP"])
    outcomes = []
    for root in directories(temp):
        connection, = root.glob("attempt-*/ui-session-*/connection.json")
        outcomes.append(connection.with_name("outcome"))
    if not outcomes:
        raise ValueError("No UI controllers are available")
    deadline = time.monotonic() + int(DURATION) * 60 + 45
    while time.monotonic() < deadline:
        statuses = [path.read_text().strip() if path.exists() else None for path in outcomes]
        if any(status not in {None, "success"} for status in statuses):
            raise ValueError("A UI controller exited before successful teardown")
        if all(status == "success" for status in statuses):
            print(f"Closed {len(outcomes)} UI controllers")
            return
        time.sleep(2)
    raise TimeoutError("The controllers did not finish within the bounded session window")


if __name__ == "__main__":
    operation = sys.argv[1]
    try:
        {
            "plan": plan,
            "external-producer": external_producer,
            "pairing": lambda: print(configuration()[0]),
            "manifest": manifest,
            "ios-home-launch": ios_home_launch,
            "check-ios-entitlement": check_ios_entitlement,
            "wifi": wifi,
            "start": start,
            "hold": hold,
            "stop": lambda: stop(Path(os.environ["RUNNER_TEMP"])),
        }[operation]()
    except (KeyError, OSError, ValueError, StopIteration, subprocess.SubprocessError) as error:
        if operation in {"start", "hold"}:
            stop(Path(os.environ["RUNNER_TEMP"]))
        sys.exit(f"{operation} failed ({type(error).__name__}). Controller logs are private.")
