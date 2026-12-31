import json
from pathlib import Path
import re
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import MagicMock, call, patch

from lobbies import BY_ID, CLASSIC_VOTE, NATIVE_ALLOW, opened, start_button, verify_link, wait_network
from matches import GHAMZA_RESULT, WORD_RESULT, ghamza, word, word_bank
from packages import bundle_manifest, digest, verify_package
from plan import INTEROP_AUDIT, MULTIPLAYER, PASS_AND_PLAY_AUDIT, PRESETS, SOCIAL, UX, plan
from scenarios import assert_preset, party_match, public_nodes, select_party_game, standalone
from social import (HIGHLIGHTS, PLAYERS, SHARE, assert_share_card, assert_word_setup, check_word_packs,
                    clear_profile_history, profile_history, reset_story_cycle, social_suite, verify_share)
from ui_driver import Device, actionable, folded_label, labels, matching


class InviteTest(unittest.TestCase):
    code = "ABCDEF"
    target = f"c={code}&r={'0' * 32}&t=ABCD&f=p2f1-{'a' * 52}"
    standalone = f"parlor://join?v=1&p=4.3&g=ghamza&gv=2&{target}"

    def test_matching_game_and_party_invites(self):
        verify_link(self.standalone, self.code, BY_ID["ghamza"])
        verify_link(f"parlor://join?v=2&p=5.2&party={'1' * 32}&{self.target}", self.code)

    def test_rejects_extra_fields_wrong_game_version_or_room(self):
        for link in (
            self.standalone + "&c=BBBBBB",
            self.standalone + "&secret=should-not-be-here",
            self.standalone.replace("gv=2", "gv=1"),
            self.standalone.replace("c=ABCDEF", "c=BBBBBB"),
            self.standalone.replace("p=4.3", "p=4.2"),
            self.standalone.replace("t=ABCD", "t=AB00"),
        ):
            with self.subTest(link=link), self.assertRaises(AssertionError):
                verify_link(link, self.code, BY_ID["ghamza"])


class ReceiptTest(unittest.TestCase):
    def test_refuses_archive_changed_after_packaging_or_different_source(self):
        source = {"sha": "a" * 40, "tree": "b" * 40}
        with TemporaryDirectory() as directory:
            package = Path(directory)
            apk = package / "app.apk"
            apk.write_bytes(b"original")
            receipt = {"source": source, "platform": "android", "archive": digest(apk)}
            (package / "source.json").write_text(json.dumps(receipt))
            self.assertEqual(receipt, verify_package(package, "android", source))
            with self.assertRaises(ValueError):
                verify_package(package, "android", {**source, "tree": "c" * 40})
            apk.write_bytes(b"changed")
            with self.assertRaises(ValueError):
                verify_package(package, "android", source)

    def test_bundle_receipt_detects_nested_mutations_and_symlink_target(self):
        with TemporaryDirectory() as directory:
            bundle = Path(directory) / "Parlor.app"
            bundle.mkdir()
            nested = bundle / "Frameworks"
            nested.mkdir()
            native = nested / "binary"
            native.write_bytes(b"executable")
            native.chmod(0o755)
            link = bundle / "binary"
            link.symlink_to("Frameworks/binary")
            original = bundle_manifest(bundle)
            native.chmod(0o644)
            self.assertEqual(original, bundle_manifest(bundle))
            link.unlink()
            link.symlink_to("somewhere-else")
            self.assertNotEqual(original, bundle_manifest(bundle))
            link.unlink()
            link.symlink_to("Frameworks/binary")
            native.write_bytes(b"replacement")
            self.assertNotEqual(original, bundle_manifest(bundle))

    def test_ios_check_installed_verifies_the_x86sim_container_and_reports_relative_path_diff(self):
        from packages import check_installed

        with TemporaryDirectory() as directory:
            root = Path(directory)
            expected = root / "expected.app"
            installed = root / "installed.app"
            for bundle in (expected, installed):
                bundle.mkdir()
                (bundle / "Parlor").write_bytes(b"macho")
                (bundle / "Info.plist").write_bytes(b"plist")
            receipt = {"installed": bundle_manifest(expected)}
            with patch("packages.command", return_value=str(installed)) as cmd, \
                    patch("packages.verify_simulator_bundle") as verify:
                self.assertEqual(receipt["installed"], check_installed("ios", "phone", receipt, reference_bundle=expected))
                cmd.assert_called_once_with("x86sim", "--phone", "phone", "get_app_container", "me.parlor.ios.debug",
                                            "app", timeout=120)
                verify.assert_called_once_with(installed, "me.parlor.ios.debug")
            (installed / "Extra.plist").write_bytes(b"surprise")
            with patch("packages.command", return_value=str(installed)), patch("packages.verify_simulator_bundle"):
                with self.assertRaisesRegex(ValueError, r"added=1 \[Extra\.plist\]"):
                    check_installed("ios", "phone", receipt, reference_bundle=expected)

    def test_ios_package_round_trips_through_a_link_preserving_tar(self):
        from packages import extract_bundle_tar, write_bundle_tar

        with TemporaryDirectory() as directory:
            root = Path(directory)
            bundle = root / "Parlor.app"
            (bundle / "Frameworks").mkdir(parents=True)
            (bundle / "Frameworks/binary").write_bytes(b"native")
            (bundle / "current").symlink_to("Frameworks/binary")
            write_bundle_tar(bundle, root / "app.tar")
            extracted = extract_bundle_tar(root / "app.tar", root / "out")
            self.assertEqual(bundle_manifest(bundle), bundle_manifest(extracted))
            with self.assertRaises(FileExistsError):
                write_bundle_tar(bundle, root / "app.tar")

    def test_simulator_bundle_check_rejects_identity_architecture_and_unsigned_images(self):
        import plistlib
        import struct
        from packages import verify_simulator_bundle

        def image(cputype, platform, signed):
            build = struct.pack("<IIIIII", 0x32, 24, platform, 16 << 16, 26 << 16, 0)
            commands = build + (struct.pack("<IIII", 0x1D, 16, 4096, 0) if signed else b"")
            header = struct.pack("<IiiIIIII", 0xFEEDFACF, cputype, 0, 2, len(commands) // 16 + 1 - (not signed),
                                 len(commands), 0, 0)
            return header + commands + bytes(64)

        with TemporaryDirectory() as directory:
            app = Path(directory) / "Parlor.app"
            app.mkdir()
            (app / "Info.plist").write_bytes(plistlib.dumps({"CFBundleIdentifier": "other", "CFBundleExecutable": "Parlor"}))
            (app / "Parlor").write_bytes(image(0x0100000C, 7, False))
            with self.assertRaisesRegex(ValueError, "identifier"):
                verify_simulator_bundle(app, "me.parlor.ios.debug")
            (app / "Info.plist").write_bytes(plistlib.dumps({"CFBundleIdentifier": "me.parlor.ios.debug",
                                                             "CFBundleExecutable": "Parlor"}))
            (app / "Parlor").write_bytes(image(0x01000007, 7, False))
            with self.assertRaisesRegex(ValueError, "thin arm64"):
                verify_simulator_bundle(app, "me.parlor.ios.debug")
            (app / "Parlor").write_bytes(image(0x0100000C, 2, False))
            with self.assertRaisesRegex(ValueError, "iOS Simulator"):
                verify_simulator_bundle(app, "me.parlor.ios.debug")
            (app / "Parlor").write_bytes(image(0x0100000C, 7, False))
            with self.assertRaisesRegex(Exception, "not code signed"):
                verify_simulator_bundle(app, "me.parlor.ios.debug")


class JourneyTest(unittest.TestCase):
    def test_network_prompt_is_handled_after_beginning_the_native_operation(self):
        device = MagicMock(spec=Device)
        device.find.side_effect = [None, {"label": "Waiting for approval"}]
        device.maybe.return_value = True
        wait_network(device, "Waiting for approval")
        device.maybe.assert_called_once_with(NATIVE_ALLOW)

    def test_whodunit_classic_action_and_custom_lobby_start_descriptions(self):
        self.assertTrue(matching([{"label": "Choose Classic Vote"}], CLASSIC_VOTE))
        self.assertFalse(matching([{"label": "Classic Vote"}], CLASSIC_VOTE))
        for game_id, label in (
            ("whodunit", "Begin the game with the current roster."),
            ("mafia", "Start the Mafia game"),
            ("last-light", "Start the Last Light game"),
        ):
            game = BY_ID[game_id]
            node = {"label": label}
            with self.subTest(game=game_id):
                self.assertTrue(matching([node], opened(game)))
                self.assertTrue(matching([node], start_button(game, game.seats)))

    def test_party_configures_playlist_after_admission_then_sets_readiness(self):
        events = MagicMock()
        host = MagicMock(spec=Device, platform="android")
        guest = MagicMock(spec=Device, platform="ios")
        host.name = "Host"
        host.find.side_effect = lambda pattern, **_: None if pattern == r"Selected · Ghamza" else {"label": pattern}
        events.attach_mock(host, "host")
        events.attach_mock(guest, "guest")
        game = BY_ID["ghamza"]
        with (patch("scenarios.code_on", return_value="ABCDEF"),
              patch("scenarios.invitation"),
              patch("scenarios.join_party", events.admit),
              patch("scenarios.play")):
            party_match([host, guest], game, None, {"checks": []})
        expected = [
            call.host.press("Ghamza", scroll=6),
            call.admit(host, guest, "ABCDEF"),
            call.host.press("Add Ghamza", scroll=8),
            call.host.press("Save playlist", scroll=8),
            call.host.wait("Next game · Ghamza", scroll=8),
            call.guest.press("Ready", scroll=8, exact=True),
            call.guest.wait("Not ready", scroll=4, exact=True),
            call.host.press(r"Start game|Start Party Night", scroll=8),
        ]
        indices = [events.mock_calls.index(event) for event in expected]
        self.assertEqual(indices, sorted(indices))

    def test_word_guessing_opens_private_controls_and_accepts_the_final_title(self):
        events = MagicMock()
        host, peer, guest = [MagicMock(spec=Device, name=name) for name in ("Host", "Peer", "Guest")]
        devices = [host, peer, guest]
        for device, name in zip(devices, ("Host", "Peer", "Guest"), strict=True):
            events.attach_mock(device, name)
            device.name = name
            device.find.side_effect = lambda pattern, is_host=device is host: (
                is_host and pattern == "You are the Impostor")
        pairs = iter(("Host asks Peer", "Peer asks Guest", "Guest asks Host"))

        def observe(pattern, **_):
            if pattern == r".+ asks .+":
                return {"label": next(pairs)}
            if pattern == WORD_RESULT:
                return {"label": "Party champions: Host"}
            return {}

        host.wait.side_effect = observe
        with patch("matches.public_result") as public_result:
            word(devices, {"Pizza"})
        for device in devices:
            device.press.assert_any_call("Reveal my secret", scroll=4)
        self.assertLess(events.mock_calls.index(call.Host.press("Reveal my secret", scroll=4)),
                        events.mock_calls.index(call.Host.press("Pizza", scroll=5)))
        self.assertTrue(matching([{"label": "Behind the words"}], WORD_RESULT))
        self.assertTrue(matching([{"label": "Party champions: Host"}], WORD_RESULT))
        public_result.assert_called_once_with(devices, WORD_RESULT, r".+ · Points: \d+ \(\+\d+\)")

    def test_ghamza_observes_the_match_complete_label_instead_of_advancing(self):
        host, first_guest, finalist = [MagicMock(spec=Device) for _ in range(3)]
        host.name = "Host"
        host.find.return_value = {"label": "You are the Winker"}
        host.wait.return_value = {"label": "All rounds complete"}
        for guest in (first_guest, finalist):
            guest.find.return_value = None
        devices = [host, first_guest, finalist]
        with patch("matches.public_result") as public_result:
            ghamza(devices)
        host.wait.assert_called_once_with(GHAMZA_RESULT, scroll=4)
        host.press.assert_has_calls([call("Reveal my role", scroll=3), call("I know my role · cover it", scroll=3)])
        self.assertNotIn(call("New round · new secret", scroll=5), host.press.call_args_list)
        public_result.assert_called_once_with(devices, GHAMZA_RESULT, r".+ wins this round")

    def test_preset_restarts_then_admits_before_load_and_starts_after_delete(self):
        actions = MagicMock(unsafe=True)
        host = actions.host = MagicMock(unsafe=True)
        actions.attach_mock(host, "host")
        host.restart.return_value = (101, 102)
        devices = [host, MagicMock(unsafe=True), MagicMock(unsafe=True)]
        report = {"checks": []}
        with (patch("scenarios.open_host", actions.open_host),
              patch("scenarios.disabled", actions.disabled),
              patch("scenarios.code_on", return_value="ABCDEF"),
              patch("scenarios.invitation", actions.invitation),
              patch("scenarios.join", actions.join)):
            standalone(devices, BY_ID["ghamza"], report, preset=True)
        operations = [str(call) for call in actions.mock_calls]
        restart = next(i for i, call in enumerate(operations) if "restart" in call)
        load = next(i for i, call in enumerate(operations) if "press('Load saved rules'" in call)
        joins = [i for i, call in enumerate(operations) if call.startswith("call.join(")]
        delete = next(i for i, call in enumerate(operations) if "press('Delete saved rules'" in call)
        start = next(i for i, call in enumerate(operations) if "press('Start with 3 players'" in call)
        self.assertEqual(2, len(joins))
        self.assertLess(restart, min(joins))
        self.assertLess(max(joins), load)
        self.assertLess(load, delete)
        self.assertLess(delete, start)

    def test_compact_flags_and_bidi_label_matching(self):
        row = {"label": "Approve \u2067Guest\u2069", "pinned_ref": "@e3-s4", "states": ["disabled"]}
        self.assertIn("Approve Guest", list(labels(row)))
        self.assertFalse(actionable(row))
        row["states"] = []
        self.assertTrue(actionable(row))

    def test_case_and_handoff_selectors_recognize_labels_folded_by_controller(self):
        for expected, observed in (
            ("The Last Dinner", "Language: English · The Last Dinner · 6 players · Bundled · Offline"),
            ("Bundled · Offline", "Language: English · The Last Dinner · 6 players · Bundled · Offline"),
            ("Bundled · Offline", "Language: English, The Last Dinner, 6 players, Modes: Classic, Elimination, Bundled · Offline"),
            ("Bundled · Offline",
             "Language: English\nThe Last Dinner\nA country-manor murder mystery.\n6 players\nModes: Classic, Elimination\nBundled · Offline"),
            ("Pass to TestSeat2.", "PRIVATE SCREEN · Pass to TestSeat2. · Tap to continue"),
        ):
            self.assertTrue(matching([{"label": observed}], folded_label(expected)))
        self.assertFalse(matching([{"label": "Pass to TestSeat20."}], folded_label("Pass to TestSeat2.")))
        self.assertIn(
            "Bundled · Offline",
            list(labels({"label": "Language: English\nThe Last Dinner\nBundled · Offline"})),
        )

    def test_dominoes_saves_with_four_then_blocks_loading_until_four_rejoin(self):
        actions = MagicMock(unsafe=True)
        host = MagicMock(unsafe=True)
        actions.attach_mock(host, "host")
        host.restart.return_value = (101, 102)
        devices = [host, *(MagicMock(unsafe=True) for _ in range(3))]
        report = {"checks": []}
        game = BY_ID["egyptian-dominoes"]
        with (patch("scenarios.open_host", actions.open_host),
              patch("scenarios.disabled", actions.disabled),
              patch("scenarios.code_on", side_effect=["AAAAAA", "BBBBBB"]),
              patch("scenarios.invitation", actions.invitation),
              patch("scenarios.join", actions.join)):
            standalone(devices, game, report, preset=True, reset_guests=actions.reset_guests)
        calls = actions.mock_calls
        ordered = [*(call.join(host, guest, game, "AAAAAA") for guest in devices[1:]),
                   call.host.press("Teams", scroll=8), call.host.press("Save these rules", scroll=8),
                   call.host.restart(), call.disabled(host, "Load saved rules"), call.reset_guests(),
                   call.join(host, devices[1], game, "BBBBBB"), call.disabled(host, "Load saved rules"),
                   call.join(host, devices[2], game, "BBBBBB"), call.disabled(host, "Load saved rules"),
                   call.join(host, devices[3], game, "BBBBBB"), call.host.press("Load saved rules", scroll=8),
                   call.host.press("Delete saved rules", scroll=5), call.host.press("Start with 4 players", scroll=6)]
        cursor = 0
        for step in ordered:
            cursor = calls.index(step, cursor) + 1
        self.assertEqual(3, calls.count(call.disabled(host, "Load saved rules")))
        self.assertEqual({"previous_pid": 101, "restarted_pid": 102}, report["restart"])
        with self.assertRaises(ValueError):
            standalone(devices[:3], game, report, preset=True, reset_guests=actions.reset_guests)

    def test_dominoes_observes_opposite_partners_and_covered_rack_on_every_client(self):
        devices = [MagicMock(unsafe=True) for _ in range(4)]
        for seat, device in enumerate(devices, 1):
            device.name = f"TestSeat{seat}"
        assert_preset(devices, BY_ID["egyptian-dominoes"], None)
        for seat, device in enumerate(devices):
            team = 1 + seat % 2
            for label in (f"Team {team} · Shared points: 0 · Your team",
                          f"Team {3 - team} · Shared points: 0",
                          "TestSeat1 · TestSeat3", "TestSeat2 · TestSeat4"):
                device.wait.assert_any_call(re.escape(label) if "TestSeat" in label else label, scroll=10)
            device.wait.assert_any_call(r"Your tiles are covered\.", scroll=10)
            device.assert_absent.assert_called_once()


class HostedPlanTest(unittest.TestCase):
    def test_local_matrix_contains_two_disposable_linux_hosted_jobs(self):
        for suite in (UX, SOCIAL, PASS_AND_PLAY_AUDIT):
            rows = plan(suite, "all", "android")
            self.assertEqual([("ubuntu-24.04", "android"), ("ubuntu-24.04", "ios")],
                             [(row["runner"], row["target"]) for row in rows])
            self.assertTrue(all(not row["distributed"] and row["seat"] == 1 for row in rows))

    def test_preset_uses_four_seat_mixed_android_and_ios_roster(self):
        rows = plan(PRESETS, "mafia", "android")
        self.assertEqual([1, 2, 3, 4], [row["seat"] for row in rows])
        layout = ["android", "ios", "ios", "android"]
        self.assertEqual(layout, [row["target"] for row in rows])
        for row in rows:
            self.assertEqual(("android", "ubuntu-24.04"), (row["host"], row["runner"]))
            self.assertTrue(row["distributed"])
            self.assertEqual(layout, json.loads(row["layout"]))
            self.assertEqual(["ghamza", "word-impostor", "egyptian-dominoes"], json.loads(row["games"]))

    def test_whodunit_and_all_reuse_a_six_seat_mixed_roster(self):
        for game in ("all", "whodunit"):
            rows = plan(MULTIPLAYER, game, "android")
            self.assertEqual([1, 2, 3, 4, 5, 6], [row["seat"] for row in rows])
            self.assertEqual(["android", "ios", "ios", "android", "ios", "android"], [row["target"] for row in rows])
            self.assertTrue(all(row["host"] == "android" for row in rows))
            self.assertEqual(list(BY_ID) if game == "all" else [game], json.loads(rows[0]["games"]))

    def test_filters_game_without_starting_idle_jobs(self):
        rows = plan(MULTIPLAYER, "egyptian-dominoes", "android")
        self.assertEqual(["android", "ios", "ios", "android"], [row["target"] for row in rows])
        android_only = plan(MULTIPLAYER, "egyptian-dominoes", "android-only")
        self.assertEqual(["android"] * 4, [row["target"] for row in android_only])

    def test_ios_host_and_both_schedule_cross_platform_rosters_on_ubuntu(self):
        ios_rows = plan(INTEROP_AUDIT, "all", "ios")
        self.assertEqual(["ios", "android", "android", "ios"], [row["target"] for row in ios_rows])
        self.assertTrue(all(row["host"] == "ios" and row["runner"] == "ubuntu-24.04" for row in ios_rows))
        both_rows = plan(INTEROP_AUDIT, "all", "both")
        self.assertEqual(8, len(both_rows))
        self.assertEqual(["android"] * 4 + ["ios"] * 4, [row["host"] for row in both_rows])

    def test_audit_screenshot_refuses_private_or_room_code_surfaces(self):
        from audit_extras import save_audit_screenshot

        with TemporaryDirectory() as directory:
            out = Path(directory)
            device = MagicMock(spec=Device)
            device.platform = "android"
            device.ui = MagicMock()
            device.ui.screenshot.return_value = {"png": b"\x89PNG\r\n\x1a\n" + b"0" * 40}
            device.tree.return_value = {"nodes": [{"label": "ROOM CODE"}, {"label": "ABCDEF"}]}
            self.assertIsNone(save_audit_screenshot(device, out, "audit/test.png"))
            device.tree.return_value = {"nodes": [{"label": "You are the Winker"}]}
            self.assertIsNone(save_audit_screenshot(device, out, "audit/test.png"))
            device.tree.return_value = {"nodes": [{"label": "Public table"}, {"label": "LAST LIGHT STANDING"}]}
            saved = save_audit_screenshot(device, out, "audit/test.png")
            self.assertEqual(out / "audit/test.png", saved)
            self.assertTrue(saved.is_file())

    def test_invalid_inputs_fail_before_writing_a_matrix(self):
        for args in (("reset", "all", "android"), (UX, "'; exit 1", "android"), (PRESETS, "all", "macos")):
            with self.subTest(args=args), self.assertRaises(ValueError):
                plan(*args)


class EvidenceTest(unittest.TestCase):
    def test_guard_allows_only_public_setup_fields(self):
        device = MagicMock()
        device.tree.return_value = {"nodes": [{"label": "GAME SETUP"}, {"label": "Ghamza",
                                "pinned_ref": "@e1-s1", "value": "not exported"}]}
        self.assertEqual([{"label": "GAME SETUP"}, {"label": "Ghamza"}],
                         public_nodes(device, BY_ID["ghamza"], "en"))

    def test_guard_rejects_wrong_language_game_and_private_content(self):
        device = MagicMock()
        game = BY_ID["ghamza"]
        for label in ("You are the Winker", "Room QR code", "ABCDEF", "parlor://join?secret=example"):
            with self.subTest(label=label), self.assertRaises(AssertionError):
                device.tree.return_value = {"nodes": [{"label": item} for item in ("GAME SETUP", "Ghamza", label)]}
                public_nodes(device, game, "en")
        with self.assertRaises(AssertionError):
            public_nodes(device, game, "ar")
        with self.assertRaises(AssertionError):
            public_nodes(device, BY_ID["whodunit"], "en")

    def test_lan_counts_require_fresh_native_evidence_for_every_peer(self):
        from run import lan_advanced

        frames = {path: 1 for seat in (2, 3) for path in
                  (f"1->{seat}:p2pkit_mdns_response", f"1->{seat}:tcp", f"{seat}->1:tcp")}
        self.assertTrue(lan_advanced({}, frames, 3))
        self.assertFalse(lan_advanced(frames, frames, 3))
        del frames["3->1:tcp"]
        self.assertFalse(lan_advanced({}, frames, 3))
        self.assertTrue(lan_advanced({}, frames, 2))

    def test_token_and_install_mapping_are_separate(self):
        import hashlib
        import os
        from run import initialize

        with TemporaryDirectory() as directory:
            work = Path(directory)
            output = work / "output"
            (work / "parlor-devices").write_text("emulator-5554\n")
            with patch.dict(os.environ, {"TARGET": "android", "GITHUB_OUTPUT": str(output)}):
                initialize(work)
            fields = dict(line.split("=", 1) for line in output.read_text().splitlines())
            token = (work / "parlor-session.token").read_text().strip()
            self.assertEqual(64, len(token))
            self.assertEqual(hashlib.sha256(token.encode()).hexdigest(), fields["digest"])
            self.assertNotIn(token, output.read_text())
            self.assertEqual({"me.parlor.android.debug": str(work / "parlor-package/app.apk")},
                             json.loads(fields["installs"]))

    def test_package_verification_checks_the_installed_digest_and_only_base_apk(self):
        from packages import check_installed

        for path in ("package:/a/base.apk\npackage:/b/split.apk", "package:/a/split.apk"):
            with self.subTest(path=path), patch("packages.command", return_value=path), self.assertRaises(ValueError):
                check_installed("android", "emulator-5554", {"installed": "a" * 64})
        location = "package:/data/app/sample/base.apk"
        for actual in ("a" * 64, "b" * 64):
            with patch("packages.command", side_effect=[location, f"{actual}  /data/app/sample/base.apk"]):
                if actual.startswith("a"):
                    self.assertEqual(actual, check_installed("android", "emulator-5554", {"installed": "a" * 64}))
                else:
                    with self.assertRaises(ValueError):
                        check_installed("android", "emulator-5554", {"installed": "a" * 64})

    def test_local_profile_rejects_remote_transport(self):
        from run import await_profile

        with TemporaryDirectory() as directory:
            work = Path(directory)
            control = work / "ui-session-test"
            control.mkdir()
            profile = control / "connection.json"
            profile.write_text('{"transport": "cloudflare-quick"}')
            with self.assertRaises(ValueError):
                await_profile(work)
            profile.write_text('{"transport": "local"}')
            self.assertEqual(profile, await_profile(work))


class ProcessTagTest(unittest.TestCase):
    def test_restart_proof_reads_only_the_native_pid(self):
        # ui-test-actions v5.4.3 (#131): x86sim's app.status reports pid next to process_ids; a status
        # without pid is never inferred from process_ids.
        for status, expected in (({"pid": 41, "process_ids": [41, 44]}, 41), ({"pid": None, "process_ids": []}, None),
                                 ({"running": True, "process_ids": [9, 7]}, None), ({"running": False}, None)):
            ui = MagicMock()
            ui.action.return_value = {"ok": True, "result": status}
            with self.subTest(status=status):
                self.assertEqual(expected, Device(ui, "ios", "me.parlor.ios.debug", "TestSeat1", None).tag())
        ui = MagicMock()
        ui.action.side_effect = [{"ok": True, "result": {"pid": 5, "process_ids": [5]}}, {"ok": True, "result": {"pid": 5}},
                                 {"ok": True, "result": {"pid": 12, "process_ids": [12]}}]
        device = Device(ui, "ios", "me.parlor.ios.debug", "TestSeat1", None)
        with patch.object(device, "ready"):
            self.assertEqual((5, 12), device.restart())
        ui = MagicMock()
        ui.action.side_effect = [{"ok": True, "result": {"process_ids": [5]}}, {"ok": True, "result": {}},
                                 {"ok": True, "result": {"process_ids": [12]}}]
        device = Device(ui, "ios", "me.parlor.ios.debug", "TestSeat1", None)
        with patch.object(device, "ready"), self.assertRaisesRegex(AssertionError, "expected a new app process"):
            device.restart()


class WaitDiagnosticsTest(unittest.TestCase):
    def test_bottom_clipped_target_that_stops_moving_is_the_end_of_the_content(self):
        # Run 49027270400: at maximum scroll on an iPhone 17 Pro the Word Impostor card stayed below the
        # 60% safe band while the status-bar clock kept changing the scroll signature.
        ui = MagicMock()
        ui.action.return_value = {"ok": True, "result": {"viewport": {"width": 402, "height": 874}}}
        device = Device(ui, "ios", "me.parlor.ios.debug", "TestSeat1", None)
        card = {"label": "Open Word Impostor", "pinned_ref": "r1", "bounds": {"x": 16, "y": 640, "width": 370, "height": 96}}
        clock = iter(range(100))
        with patch.object(device, "find", return_value=card), patch.object(device, "scroll") as scroll, \
                patch.object(device, "_scroll_signature", side_effect=lambda: next(clock)):
            self.assertEqual("r1", device.wait("Open Word Impostor", enabled=True, scroll=9, timeout=1)["pinned_ref"])
        self.assertEqual(1, scroll.call_count)
        moving = iter([{**card, "bounds": {**card["bounds"], "y": y}} for y in (800, 700, 600, 600)])
        with patch.object(device, "find", side_effect=lambda *a, **k: next(moving)), patch.object(device, "scroll"), \
                patch.object(device, "_scroll_signature", side_effect=lambda: next(clock)):
            self.assertEqual(600, device.wait("Open Word Impostor", enabled=True, scroll=9, timeout=1)["bounds"]["y"])
        # Run 49030378594: eight bottom-clipped matches in a row whose y never repeats (or is unknown).
        for ys in ((700, 690, 705, 695, 700), (None, None, None, None, None)):
            frames = iter([{**card, "bounds": None if y is None else {**card["bounds"], "y": y}} for y in ys + ys[-1:]])
            with self.subTest(ys=ys), patch.object(device, "find", side_effect=lambda *a, **k: next(frames)), \
                    patch.object(device, "_edge_clip_side", return_value="bottom"), patch.object(device, "scroll") as scroll, \
                    patch.object(device, "_offscreen", return_value=False), \
                    patch.object(device, "_scroll_signature", side_effect=lambda: next(clock)):
                self.assertEqual("r1", device.wait("Open Word Impostor", enabled=True, scroll=9, timeout=1)["pinned_ref"])
                self.assertEqual(2, scroll.call_count)

    def test_end_of_content_target_is_re_read_after_the_swipe_settles(self):
        # Run 49036260349: the tap on the card right after the last swipe did not open it on x86sim.
        ui = MagicMock()
        ui.action.return_value = {"ok": True, "result": {"viewport": {"width": 402, "height": 874}}}
        device = Device(ui, "ios", "me.parlor.ios.debug", "TestSeat1", None)
        card = {"label": "Open Word Impostor", "pinned_ref": "r1", "bounds": {"x": 205, "y": 513, "width": 181, "height": 156}}
        settled = {**card, "pinned_ref": "r2"}
        clock = iter(range(100))
        moved = {**settled, "bounds": {**card["bounds"], "y": 474}}
        rested = {**settled, "pinned_ref": "r3", "bounds": {**card["bounds"], "y": 458}}
        frames = [{**card, "bounds": {**card["bounds"], "y": y}} for y in (513, 513, 524, 509)] + [moved, rested, rested]
        with patch.object(device, "find", side_effect=frames), patch.object(device, "scroll"), \
                patch.object(device, "_scroll_signature", side_effect=lambda: next(clock)), \
                patch("ui_driver.time.sleep") as sleep:
            self.assertEqual("r3", device.wait("Open Word Impostor", enabled=True, scroll=9, timeout=1)["pinned_ref"])
        sleep.assert_any_call(0.5)
        # A target that never stops moving is returned after the bounded number of reads.
        drifting = iter([{**card, "bounds": {**card["bounds"], "y": 400 + step}} for step in range(20)])
        with patch.object(device, "find", side_effect=lambda *a, **k: next(drifting)), patch("ui_driver.time.sleep"):
            self.assertEqual(407, device._settled("Open Word Impostor", True, card, reads=8)["bounds"]["y"])

    def test_failed_wait_reports_the_step_trace(self):
        ui = MagicMock()
        ui.action.return_value = {"ok": True, "result": {"viewport": {"width": 402, "height": 874}}}
        device = Device(ui, "ios", "me.parlor.ios.debug", "TestSeat1", None)
        now = [0.0]

        def fake_sleep(dt):
            now[0] += dt

        with patch.object(device, "find", return_value=None), patch.object(device, "scroll"), \
                patch.object(device, "tree", return_value={"nodes": []}), \
                patch("ui_driver.time.monotonic", side_effect=lambda: now[0]), \
                patch("ui_driver.time.sleep", side_effect=fake_sleep):
            with self.assertRaisesRegex(AssertionError, r"steps=d0,d0,u0,u0,u0,u0"):
                device.wait("Open Word Impostor", scroll=2, timeout=1)

    def test_failed_wait_reports_only_counts_for_private_labels(self):
        device = Device(MagicMock(), "ios", "me.parlor.ios.debug", "TestSeat1", None)
        snapshot = {"nodes": [{"label": "Word Impostor, 3–12 players", "states": ["occluded"], "pinned_ref": "r1"},
                              {"label": "Game library"}], "truncated": True, "offscreen": {"below": 4}}
        with patch.object(device, "tree", return_value=snapshot), patch("ui_driver.time.sleep"):
            with self.assertRaises(AssertionError) as raised:
                device.wait(r"Word\ Impostor", timeout=0)
        message = str(raised.exception)
        self.assertIn("tree=nodes:2,truncated:True,offscreen:{'below': 4},matches:1,actionable:0", message)
        self.assertNotIn("Word Impostor", message.split("(", 1)[1])
        with patch.object(device, "tree", side_effect=RuntimeError("gone")):
            self.assertEqual("tree=unavailable:RuntimeError", device._tree_counts("x"))


class RestartGatewayTimeoutTest(unittest.TestCase):
    def test_a_late_ios_restart_still_needs_a_new_pid_and_is_not_sent_twice(self):
        class ClientError(Exception):
            def __init__(self, code):
                super().__init__(code)
                self.code = code

        for platform, code, pids, outcome in (("ios", "backend_failed", (5, 9), (5, 9)),
                                              ("ios", "backend_failed", (5, 5), "expected a new app process"),
                                              ("ios", "invalid_arguments", (5, 9), "invalid_arguments"),
                                              ("android", "backend_failed", (5, 9), "backend_failed")):
            device = Device(MagicMock(), platform, "app", "TestSeat1", None)
            sent = []

            def action(name, **params):
                sent.append(name)
                raise ClientError(code)

            with self.subTest(platform=platform, code=code, pids=pids), patch.object(device, "tag", side_effect=list(pids)), \
                    patch.object(device, "action", side_effect=action), patch.object(device, "ready"):
                if isinstance(outcome, tuple):
                    self.assertEqual(outcome, device.restart())
                else:
                    with self.assertRaisesRegex(Exception, outcome):
                        device.restart()
                self.assertEqual(["app.restart"], sent)
        ui = MagicMock()
        ui.action.side_effect = [{"ok": True, "result": {"pid": 5}}, {"ok": True, "result": {}}, {"ok": True, "result": {"pid": 9}}]
        for platform, options in (("ios", {"id": "app", "wait_ready": False, "timeout_ms": 60000}), ("android", {"id": "app"})):
            ui.action.side_effect = [{"ok": True, "result": {"pid": 5}}, {"ok": True, "result": {}},
                                     {"ok": True, "result": {"pid": 9}}]
            device = Device(ui, platform, "app", "TestSeat1", None)
            with self.subTest(platform=platform), patch.object(device, "ready"):
                self.assertEqual((5, 9), device.restart())
                self.assertEqual(call("app.restart", options), ui.action.call_args_list[-2])


class StaleSnapshotPressTest(unittest.TestCase):
    def test_a_click_refused_for_a_stale_snapshot_is_found_and_tried_once_more(self):
        class ClientError(Exception):
            def __init__(self, code):
                super().__init__(code)
                self.code = code

        device = Device(MagicMock(), "ios", "app", "TestSeat1", None)
        nodes = [{"label": "Open Word Impostor", "pinned_ref": "r1"}, {"label": "Open Word Impostor", "pinned_ref": "r2"}]
        with patch.object(device, "wait", side_effect=nodes), patch.object(device, "_node_bounds", return_value=None), \
                patch.object(device, "click_node", side_effect=[ClientError("stale_snapshot"), None]) as click, \
                patch.object(device, "scroll"), patch("ui_driver.time.sleep"):
            device.press("Open Word Impostor", scroll=9)
        self.assertEqual(["r1", "r2"], [c.args[0]["pinned_ref"] for c in click.call_args_list])
        with patch.object(device, "wait", side_effect=nodes), patch.object(device, "_node_bounds", return_value=None), \
                patch.object(device, "click_node", side_effect=ClientError("stale_snapshot")), \
                patch.object(device, "scroll"), patch("ui_driver.time.sleep"), self.assertRaisesRegex(ClientError, "stale"):
            device.press("Open Word Impostor", scroll=9)


class ContentPackJourneyTest(unittest.TestCase):
    def test_wait_scrolls_past_starting_offset_to_reach_controls_above(self):
        device = Device(MagicMock(), "android", "me.parlor.android.debug", "TestSeat1", None)
        offset = {"y": 2}

        def scroll(direction):
            offset["y"] = min(4, offset["y"] + 1) if direction == "down" else max(0, offset["y"] - 1)

        def find(pattern, enabled=False):
            return {"label": pattern, "pinned_ref": "ref-top"} if offset["y"] == 0 else None

        with patch.object(device, "scroll", side_effect=scroll), patch.object(device, "find", side_effect=find):
            node = device.wait("Display name", enabled=True, scroll=2, timeout=1)
        self.assertEqual("ref-top", node["pinned_ref"])

    def test_wait_recenter_scrolls_ios_bottom_edge_button_into_safe_viewport(self):
        ui = MagicMock()
        ui.action.return_value = {"ok": True, "result": {"viewport": {"width": 375, "height": 667}}}
        device = Device(ui, "ios", "me.parlor.ios.debug", "TestSeat1", None)
        clipped = {"label": "I'm Done", "pinned_ref": "r1", "bounds": {"x": 20, "y": 635, "width": 335, "height": 48}}
        centered = {"label": "I'm Done", "pinned_ref": "r2", "bounds": {"x": 20, "y": 320, "width": 335, "height": 48}}
        with patch("ui_driver.time.sleep"), \
                patch.object(device, "find", side_effect=[clipped, clipped, centered, centered]), \
                patch.object(device, "scroll") as scroll:
            node = device.wait("I'm Done", enabled=True, scroll=4, timeout=1)
        self.assertEqual("r2", node["pinned_ref"])
        scroll.assert_called_once_with("down")

    def test_wait_switches_to_up_scroll_when_target_is_clipped_behind_top_status_bar(self):
        ui = MagicMock()
        ui.action.return_value = {"ok": True, "result": {"viewport": {"width": 393, "height": 852}}}
        device = Device(ui, "ios", "me.parlor.ios.debug", "TestSeat1", None)
        top_clipped = {"label": "Save these rules", "pinned_ref": "r1", "bounds": {"x": 20, "y": 18, "width": 353, "height": 52}}
        safe_mid = {"label": "Save these rules", "pinned_ref": "r2", "bounds": {"x": 20, "y": 320, "width": 353, "height": 52}}
        with patch("ui_driver.time.sleep"), \
                patch.object(device, "find", side_effect=[top_clipped, top_clipped, top_clipped, top_clipped, safe_mid, safe_mid]), \
                patch.object(device, "scroll") as scroll:
            node = device.wait("Save these rules", enabled=True, scroll=4, timeout=1)
        self.assertEqual("r2", node["pinned_ref"])
        scroll.assert_called_once_with("up")

    def test_idempotent_action_retries_once_on_driver_timeout_but_click_never_retries(self):
        class ClientError(Exception):
            def __init__(self, code, retryable=True):
                super().__init__(code)
                self.code = code
                self.retryable = retryable

        ui = MagicMock()
        ui.action.side_effect = [
            ClientError("driver_timeout", True),
            {"ok": True, "result": {"viewport": {"width": 375, "height": 667}}},
        ]
        device = Device(ui, "ios", "me.parlor.ios.debug", "TestSeat1", None)
        with patch("ui_driver.time.sleep"):
            info = device.action("device.info")
        self.assertEqual(667, info["viewport"]["height"])
        self.assertEqual(2, ui.action.call_count)

        ui.action.reset_mock()
        ui.action.side_effect = [
            ClientError("driver_error", False),
            {"ok": True, "result": {"viewport": {"width": 375, "height": 667}}},
        ]
        with patch("ui_driver.time.sleep"):
            info = device.action("device.info")
        self.assertEqual(667, info["viewport"]["height"])
        self.assertEqual(2, ui.action.call_count)

        ui.action.reset_mock()
        ui.action.side_effect = ClientError("driver_timeout", True)
        with self.assertRaises(ClientError):
            device.action("element.click", ref="r1")
        self.assertEqual(1, ui.action.call_count)

    def test_assert_share_card_accepts_comma_split_privacy_note_and_rejects_extra_text(self):
        from social import HIGHLIGHTS, SHARE, SHARE_DESCRIPTION, SHARE_PRIVACY_NOTE, assert_share_card

        nodes = [
            {"label": HIGHLIGHTS, "bounds": {"x": 0, "y": 100, "width": 400, "height": 30}},
            {"label": "The culprit wins", "bounds": {"x": 0, "y": 140, "width": 400, "height": 30}},
            {"label": SHARE_PRIVACY_NOTE, "bounds": {"x": 0, "y": 180, "width": 400, "height": 30}},
            {"label": f"{SHARE_DESCRIPTION} · {SHARE}", "bounds": {"x": 0, "y": 220, "width": 400, "height": 50}},
        ]
        self.assertEqual("The culprit wins", assert_share_card(nodes, ("Profile Lantern",)))
        with self.assertRaises(AssertionError):
            assert_share_card(nodes + [{"label": "Unexpected extra text",
                                        "bounds": {"x": 0, "y": 195, "width": 400, "height": 20}}], ("Profile Lantern",))

    def test_scroll_alternates_upper_and_lower_middle_bands(self):
        ui = MagicMock()
        ui.action.side_effect = [
            {"ok": True, "result": {"viewport": {"width": 720, "height": 1280}}},
            {"ok": True, "result": {}},
            {"ok": True, "result": {}},
        ]
        device = Device(ui, "android", "me.parlor.android.debug", "TestSeat1", None)
        device.scroll("down")
        device.scroll("down")
        first = ui.action.call_args_list[1].args[1]
        second = ui.action.call_args_list[2].args[1]
        self.assertEqual((int(1280 * 0.56), int(1280 * 0.22)), (first["y"], first["end_y"]))
        self.assertEqual((int(1280 * 0.64), int(1280 * 0.30)), (second["y"], second["end_y"]))

    def test_sanitize_failure_captures_suite_location_and_redacts_sensitive_tokens(self):
        from run import sanitize_failure

        try:
            raise AssertionError("TestSeat1 failed for ABCDEF parlor://join?c=ABCDEF user@example.test 192.168.1.9")
        except AssertionError as error:
            failure = sanitize_failure(error)
        self.assertEqual("AssertionError", failure["failure_type"])
        self.assertRegex(failure["failure_location"], r"test_installed_suite\.py:\d+ in test_sanitize_failure")
        self.assertNotIn("ABCDEF", failure["failure_detail"])
        self.assertNotIn("parlor://", failure["failure_detail"])
        self.assertNotIn("user@example.test", failure["failure_detail"])
        self.assertNotIn("192.168.1.9", failure["failure_detail"])
        self.assertIn("TestSeat1 failed", failure["failure_detail"])

    def test_reset_checks_spent_story_then_reselects_it_at_zero(self):
        device = MagicMock()
        device.wait.return_value = {"states": ["disabled"]}
        reset_story_cycle(device)
        ordered = [call.wait("1 of 7 used in this cycle", scroll=5), call.press("English", scroll=5),
                   call.wait(r"No stories are available in this language\. Choose another filter\.", scroll=5),
                   call.press("Reset repeat history", scroll=5), call.wait("0 of 7 used in this cycle", scroll=5),
                   call.press(folded_label("The Last Dinner"), scroll=5),
                   call.wait(r"Continue with The Last Dinner\.", scroll=3)]
        cursor = 0
        for step in ordered:
            cursor = device.mock_calls.index(step, cursor) + 1

    def test_checks_every_word_pack_and_matching_localized_count(self):
        root = Path(__file__).resolve().parents[3]
        for language, food, details, progress in (
            ("en", "Food", "Food · 20 items", "0 of 20 used in this cycle"),
            ("ar", "أكل", "أكل · 20 عنصرًا", "استُخدم 0 من 20 في هذه الدورة"),
        ):
            with self.subTest(language=language), patch("social.open_name"), patch("social.wait_network"):
                device = MagicMock()
                device.tree.return_value = {"nodes": []}
                check_word_packs(device, root, language)
                device.press.assert_any_call(food, scroll=8)
                device.wait.assert_any_call(re.escape(details), scroll=8)
                self.assertEqual(12, device.wait.call_args_list.count(call(re.escape(progress), scroll=4)))
                self.assertEqual(12, sum(args.kwargs.get("scroll") == 8 for args in device.press.call_args_list))

    def test_public_word_setup_rejects_role_markers_and_words_in_any_label_field(self):
        root = Path(__file__).resolve().parents[3]
        for language, word, role in (("en", "Pizza", "Your secret word"),
                                      ("ar", "بيتزا", "إنت الإمبوستر")):
            self.assertIn(word.casefold(), {item.casefold() for item in word_bank(root, "food", language=language)})
            pattern = re.compile(rf"(?<!\w){re.escape(word)}(?!\w)", re.I)
            assert_word_setup([{"label": "Offline content packs"}], pattern)
            for tree in ([{"text": role}], [{"label": f"Unexpected value: {word}"}], [{"value": word}]):
                with self.subTest(tree=tree), self.assertRaises(AssertionError):
                    assert_word_setup(tree, pattern)


class ProfileJourneyTest(unittest.TestCase):
    def test_completed_profile_requires_exactly_one_row_and_checks_stats_and_achievement(self):
        device = MagicMock()
        row = {"label": "Shared-device match"}
        device.tree.return_value = {"nodes": [row]}
        profile_history(device, 1)
        for pattern in ("Matches played: 1", "Unlocked", "Shared-device match"):
            device.wait.assert_any_call(pattern, scroll=5)
        for invalid in ([], [row, row]):
            device.tree.return_value = {"nodes": invalid}
            with self.assertRaises(AssertionError):
                profile_history(device, 1)

    def test_clear_history_cancels_first_then_confirms_in_dialog_window(self):
        device = MagicMock()
        title = {"label": "Clear your local history?", "window_id": "dialog"}
        underlay = {"label": "Clear local history", "window_id": "main", "role": "button",
                    "bounds": {"x": 60, "y": 100, "width": 40, "height": 40}}
        accept = {**underlay, "window_id": "dialog", "bounds": {**underlay["bounds"], "x": 400}}
        cancel = {**accept, "label": "Cancel", "bounds": {**underlay["bounds"], "x": 300}}
        device.tree.side_effect = [
            {"nodes": [title, cancel, accept, underlay]}, {"nodes": []},
            {"nodes": [title, cancel, accept, underlay]}, {"nodes": []},
        ]
        clear_profile_history(device)
        self.assertEqual([call("pointer.click", x=320, y=120, settle="fast"),
                          call("pointer.click", x=420, y=120, settle="fast")],
                         device.action.call_args_list)
        device.wait.assert_called_once_with("Matches played: 1", scroll=6)


class NativeShareJourneyTest(unittest.TestCase):
    @staticmethod
    def card():
        # Accessibility order may differ from visual order.
        return [{"label": label, "bounds": {"y": y, "height": 10}} for y, label in
                [(100, HIGHLIGHTS), (155, SHARE), (125, "The investigators win"), (181, "AFTER THE GAME")]]

    def test_strict_public_template_and_private_screen_guard(self):
        self.assertEqual("The investigators win", assert_share_card(self.card(), PLAYERS))
        for label in (PLAYERS[0], "ABC234", "https://example.test", "192.0.2.123", "fe80::123",
                      "Another public-looking sentence", "Your secret word", "abcd@example.test"):
            with self.subTest(label=label), self.assertRaises(AssertionError):
                injected = {"value": label, "bounds": {"y": 142, "height": 9}}
                assert_share_card(self.card() + [injected], PLAYERS)
        with self.assertRaises(AssertionError):
            assert_share_card(self.card() + [{"value": f"Other player: {PLAYERS[2]}"}], PLAYERS)
        with self.assertRaises(AssertionError):
            assert_share_card(self.card()[1:], PLAYERS)

    def test_android_and_ios_dismiss_system_sheet_twice_and_keep_result(self):
        for platform in ("android", "ios"):
            with self.subTest(platform=platform):
                device = MagicMock(platform=platform)
                device._settle.return_value = "off" if platform == "ios" else "fast"
                if platform == "android":
                    native = {"window": {"title": "com.android.intentresolver/.ChooserActivity"}}
                    device.action.side_effect = [native, {}, {}, native, {}, {}]
                    device.tree.return_value = {"nodes": self.card()}
                else:
                    sheet = {"nodes": [{"label": "Copy"}, {"label": "Close", "role": "button",
                              "bounds": {"x": 80, "y": 10, "width": 20, "height": 20}}]}
                    result = {"nodes": self.card()}
                    device.tree.side_effect = [result, sheet, result, result, sheet, result, result]
                verify_share(device, "The investigators win")
                self.assertEqual(2, device.wait.call_args_list.count(
                    call(r"Share summary|Share the public results summary", enabled=True, scroll=5)))
                if platform == "android":
                    self.assertEqual(2, device.action.call_args_list.count(call("keyboard.press", keys=["back"])))
                else:
                    self.assertEqual([call("pointer.click", x=90, y=20, settle="off")] * 2,
                                     device.action.call_args_list)

    def test_verdict_mismatch_fails_before_any_share(self):
        device = MagicMock()
        device.tree.return_value = {"nodes": self.card()}
        with self.assertRaises(AssertionError):
            verify_share(device, "The culprit wins")
        device.press.assert_not_called()


class SocialSuiteTest(unittest.TestCase):
    def test_runs_concrete_journeys_with_restarts_and_no_data_clear(self):
        device = MagicMock()
        operations = MagicMock()
        operations.attach_mock(device, "device")
        proof = []
        names = ("set_language", "profile_before_match", "start_story", "finish_story", "verify_share",
                 "profile_history", "clear_profile_history", "reset_story_cycle", "check_word_packs")
        from contextlib import ExitStack

        with ExitStack() as stack:
            for name in names:
                stack.enter_context(patch(f"social.{name}", getattr(operations, name)))
            social_suite(device, "root", proof)
        expected = [call.profile_before_match(device), call.start_story(device), call.finish_story(device),
                    call.verify_share(device, operations.finish_story.return_value),
                    call.profile_history(device, 1), call.device.restart(), call.profile_history(device, 1),
                    call.clear_profile_history(device), call.device.restart(), call.profile_history(device, 0),
                    call.reset_story_cycle(device), call.device.restart(), call.set_language(device, "en"),
                    call.check_word_packs(device, "root", "en"), call.device.restart(),
                    call.set_language(device, "ar"), call.check_word_packs(device, "root", "ar")]
        cursor = 0
        for step in expected:
            cursor = operations.mock_calls.index(step, cursor) + 1
        device.action.assert_not_called()
        self.assertEqual({352, 353, 354}, {entry["issue"] for entry in proof})

    def test_failed_feature_propagates_without_pass_receipt(self):
        proof = []
        with (patch("social.set_language"), patch("social.profile_before_match"), patch("social.start_story"),
              patch("social.finish_story", side_effect=AssertionError("incomplete result"))):
            with self.assertRaisesRegex(AssertionError, "incomplete result"):
                social_suite(MagicMock(), "root", proof)
        self.assertEqual([], proof)


class ParlorV2HarnessRegressionTest(unittest.TestCase):
    def test_catalog_and_peer_confirm_match_current_strings(self):
        from lobbies import PEER_NAME_CONFIRM, catalog
        from ui_driver import matching

        self.assertTrue(matching([{"label": "Save your name and continue to enter a room code."}], PEER_NAME_CONFIRM))
        device = MagicMock()
        catalog(device, BY_ID["mafia"])
        pattern = device.press.call_args.args[0]
        self.assertTrue(matching([{"label": "Open the Mafia game."}], pattern))

    def test_catalog_taps_a_still_visible_card_once_more_when_setup_does_not_open(self):
        from lobbies import catalog

        device = MagicMock()
        device.wait.side_effect = [AssertionError("no setup"), None]
        device.find.return_value = {"label": "Open Last Light", "pinned_ref": "r1"}
        catalog(device, BY_ID["last-light"])
        self.assertEqual(2, device.press.call_count)
        self.assertEqual({}, device.press.call_args_list[1].kwargs)  # the retry never swipes again
        expected_setup = r"GAME SETUP|Nearby phones|Return to the home screen\."
        self.assertEqual([call(expected_setup, timeout=10), call(expected_setup)], device.wait.call_args_list)
        device = MagicMock()
        device.wait.side_effect = [AssertionError("no setup")]
        device.find.return_value = None
        with self.assertRaisesRegex(AssertionError, "no setup"):
            catalog(device, BY_ID["last-light"])
        self.assertEqual(1, device.press.call_count)

    def test_a_failed_catalog_tap_keeps_only_the_public_home_catalog(self):
        from scenarios import catalog_failure

        home = [{"label": "Game library", "bounds": {"x": 0, "y": 0, "width": 10, "height": 10}, "pinned_ref": "r"},
                {"label": "Open Word Impostor", "role": "button", "bounds": {"x": 205, "y": 499, "width": 181, "height": 156}},
                {"label": "Ghamza"}]
        for nodes, kept in ((home, True), (home + [{"label": "K7PQ2M"}], False), (home + [{"label": "Your secret word"}], False),
                            ([], False), ([{"label": "Open Egyptian Dominoes"}, {"label": "Open the game library."}], True)):
            with self.subTest(kept=kept, nodes=len(nodes)), TemporaryDirectory() as directory:
                device = MagicMock(platform="ios")
                device.tree.return_value = {"nodes": nodes}
                device.ui.screenshot.return_value = {"png": b"png"}
                catalog_failure(device, Path(directory), BY_ID["word-impostor"])
                target = Path(directory) / "ios/catalog-failure/word-impostor"
                self.assertEqual(kept, (target / "home.png").is_file())
                if kept:
                    saved = json.loads((target / "home.json").read_text())
                    self.assertNotIn("pinned_ref", saved[0])
                    if nodes is home:
                        self.assertEqual({"x": 205, "y": 499, "width": 181, "height": 156}, saved[1]["bounds"])

    def test_ios_content_size_waits_up_to_90_seconds_and_checks_the_readback(self):
        import run

        with patch("run.command", side_effect=["", "content size: accessibility-extra-large"]) as command:
            self.assertEqual("accessibility-extra-large", run.font_size("ios", "phone", "large"))
        self.assertEqual([call("x86sim", "--phone", "phone", "ui", "content_size", "accessibility-extra-large", timeout=90),
                          call("x86sim", "--phone", "phone", "ui", "content_size", timeout=90)], command.call_args_list)
        with patch("run.command", side_effect=["", "large"]), self.assertRaisesRegex(ValueError, "readback"):
            run.font_size("ios", "phone", "large")

    def test_ios_field_never_calls_keyboard_dismiss_escape_when_only_next_key_is_present(self):
        calls = []

        class FakeUI:
            def action(self, name, params):
                calls.append((name, params))
                if name == "tree.snapshot":
                    if params.get("scope") == "all":
                        return {"ok": True, "result": {"nodes": [
                            {"pinned_ref": "k1", "label": "Next", "bounds": {"x": 300, "y": 700, "width": 80, "height": 44}},
                        ]}}
                    return {"ok": True, "result": {"nodes": [
                        {"pinned_ref": "f1", "label": "Player 1", "bounds": {"x": 20, "y": 200, "width": 300, "height": 48}},
                    ]}}
                if name == "device.info":
                    return {"ok": True, "result": {"viewport": {"width": 393, "height": 852}}}
                return {"ok": True, "result": {}}

        device = Device(FakeUI(), "ios", "me.parlor.ios.debug", "Seat1", MagicMock())
        device.field("Player 1", "Profile Lantern")
        self.assertNotIn("keyboard.dismiss", [name for name, _ in calls])

    def test_ios_set_visual_uses_rendered_luminance_when_axe_omits_selected_trait(self):
        import struct
        import zlib
        from scenarios import set_visual

        def chunk(tag, data):
            return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

        def solid_png(rgb):
            width, height = 64, 128
            ihdr = struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0)
            row = b"\x00" + bytes(rgb) * width
            idat = zlib.compress(row * height)
            return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr) + chunk(b"IDAT", idat) + chunk(b"IEND", b"")

        for theme, rgb, should_pass in (("light", (247, 245, 238), True),
                                        ("dark", (0, 0, 0), True),
                                        ("dark", (247, 245, 238), False)):
            with self.subTest(theme=theme, should_pass=should_pass):
                device = MagicMock(spec=Device, platform="ios")
                device.ui = MagicMock()
                device.ui.screenshot.return_value = {"png": solid_png(rgb)}
                label = "Light" if theme == "light" else "Dark"
                device.tree.return_value = {"nodes": [{"label": label, "states": []}]}
                with patch("scenarios.set_language"), patch("scenarios.time.sleep"), \
                        patch("scenarios.time.monotonic", side_effect=[0.0, 0.5, 9.0]):
                    if should_pass:
                        set_visual(device, "en", theme, return_to_games=False)
                    else:
                        with self.assertRaisesRegex(AssertionError, "Appearance selector"):
                            set_visual(device, "en", theme, return_to_games=False)

    def test_ios_disables_fast_settle_polling_and_bottom_limit_clears_sticky_bar(self):
        calls = []

        class FakeUI:
            def action(self, name, params):
                calls.append((name, params))
                if name == "device.info":
                    return {"ok": True, "result": {"viewport": {"width": 393, "height": 852}}}
                return {"ok": True, "result": {}}

        with patch("ui_driver.time.sleep"):
            ios = Device(FakeUI(), "ios", "me.parlor.ios.debug", "Seat1", MagicMock())
            ios.click_node({"pinned_ref": "r1"})
            ios.scroll("down")
            android = Device(FakeUI(), "android", "me.parlor.android.debug", "Seat1", MagicMock())
            android.click_node({"pinned_ref": "r2"})
        self.assertEqual("off", calls[0][1]["settle"])
        self.assertEqual("off", calls[2][1]["settle"])
        self.assertEqual("fast", calls[3][1]["settle"])
        # Target at 65% of height is treated as bottom-clipped so taps never hit StickyActionBar.
        android._cached_viewport = {"width": 1080, "height": 2280}
        self.assertEqual("bottom", android._edge_clip_side({"bounds": {"x": 40, "y": 1440, "width": 200, "height": 132}}))
        self.assertIsNone(android._edge_clip_side({"bounds": {"x": 40, "y": 900, "width": 200, "height": 132}}))
        # Full-screen privacy shield overlays span y=0..height and must never be treated as edge-clipped.
        self.assertIsNone(android._edge_clip_side({"bounds": {"x": 0, "y": 0, "width": 1080, "height": 2280}}))

    def test_compact_snapshot_resolves_real_bounds_from_cached_full_snapshot(self):
        swipes = []
        state = {"y": 1750}

        class FakeUI:
            def action(self, name, params):
                if name == "device.info":
                    return {"ok": True, "result": {"viewport": {"width": 1080, "height": 2280}}}
                if name == "pointer.swipe":
                    swipes.append(params)
                    state["y"] = 900
                    return {"ok": True, "result": {}}
                if name == "tree.snapshot":
                    if params.get("format") == "full":
                        self.assertFalse_flag = params.get("force_refresh", True)
                        return {"ok": True, "result": {"nodes": [
                            {"id": "n1", "label": "Save these rules", "role": "button",
                             "bounds": {"x": 40, "y": state["y"], "width": 400, "height": 120}},
                        ]}}
                    return {"ok": True, "result": {"nodes": [
                        {"id": "n1", "pinned_ref": "@e1-s1", "label": "Save these rules", "role": "button"},
                    ]}}
                return {"ok": True, "result": {}}

        ui = FakeUI()
        with patch("ui_driver.time.sleep"):
            device = Device(ui, "android", "me.parlor.android.debug", "Seat1", MagicMock())
            node = device.wait("Save these rules", enabled=True, scroll=4)
        self.assertEqual(1, len(swipes))
        self.assertFalse(ui.assertFalse_flag)
        self.assertEqual(900, device._node_bounds(node)["y"])

    def test_fixed_bottom_bar_button_returns_after_one_scroll_when_body_moves(self):
        swipes = []
        body_y = {"value": 300}

        class FakeUI:
            def action(self, name, params):
                if name == "device.info":
                    return {"ok": True, "result": {"viewport": {"width": 393, "height": 852}}}
                if name == "pointer.swipe":
                    swipes.append(params)
                    body_y["value"] -= 250
                    return {"ok": True, "result": {}}
                if name == "tree.snapshot":
                    if params.get("format") == "full":
                        return {"ok": True, "result": {"nodes": [
                            {"id": "body", "label": "Game library", "role": "heading",
                             "bounds": {"x": 20, "y": body_y["value"], "width": 300, "height": 40}},
                            {"id": "tab", "label": "Open settings.", "role": "button",
                             "bounds": {"x": 260, "y": 768, "width": 120, "height": 52}},
                        ]}}
                    return {"ok": True, "result": {"nodes": [
                        {"id": "body", "label": "Game library", "role": "heading"},
                        {"id": "tab", "pinned_ref": "@e2-s1", "label": "Open settings.", "role": "button"},
                    ]}}
                return {"ok": True, "result": {}}

        with patch("ui_driver.time.sleep"):
            device = Device(FakeUI(), "ios", "me.parlor.ios.debug", "Seat1", MagicMock())
            node = device.wait(r"Open settings\.", enabled=True, scroll=4)
        self.assertEqual("@e2-s1", node["pinned_ref"])
        self.assertEqual(1, len(swipes))

    def test_ios_field_clear_uses_text_replace_and_keeps_android_text_insert(self):
        def run_field(platform, clear):
            calls = []

            class FakeUI:
                def action(self, name, params):
                    calls.append((name, params))
                    if name == "tree.snapshot":
                        return {"ok": True, "result": {"nodes": [
                            {"pinned_ref": "f1", "label": "Your name", "bounds": {"x": 20, "y": 200, "width": 300, "height": 48}},
                        ]}}
                    if name == "device.info":
                        return {"ok": True, "result": {"viewport": {"width": 393, "height": 852}}}
                    return {"ok": True, "result": {}}

            with patch("ui_driver.time.sleep"):
                device = Device(FakeUI(), platform, f"me.parlor.{platform}.debug", "Seat1", MagicMock())
                device.field("Your name", "TestSeat1", clear=clear)
            return calls

        ios_clear = run_field("ios", True)
        self.assertIn(("text.replace", {"text": "TestSeat1", "settle": "off"}), ios_clear)
        self.assertNotIn("text.insert", [name for name, _ in ios_clear])

        ios_append = run_field("ios", False)
        self.assertIn(("text.insert", {"text": "TestSeat1", "replace": False, "settle": "off"}), ios_append)

        android_clear = run_field("android", True)
        self.assertIn(("text.insert", {"text": "TestSeat1", "replace": True, "settle": "fast"}), android_clear)

    def test_sanitize_failure_includes_and_redacts_client_error_message(self):
        from run import sanitize_failure

        class FakeClientError(Exception):
            def __init__(self, text, message):
                super().__init__(text)
                self.message = message

        try:
            raise FakeClientError("HTTP 400 (invalid_arguments)", "x86Sim rejected ABCDEF parlor://join?c=ABCDEF")
        except FakeClientError as error:
            failure = sanitize_failure(error)
        self.assertIn("HTTP 400 (invalid_arguments)", failure["failure_detail"])
        self.assertIn("x86Sim rejected", failure["failure_detail"])
        self.assertNotIn("ABCDEF", failure["failure_detail"])
        self.assertNotIn("parlor://", failure["failure_detail"])

    def test_ios_scrolled_in_band_target_waits_until_bounds_stop_moving(self):
        reads = iter([
            # Grace polls (3) + first loop iteration before swipe: absent
            [], [], [], [],
            # After swipe: target enters the safe band at y=280 while still decelerating
            [{"pinned_ref": "r1", "label": "Save these rules", "role": "button",
              "bounds": {"x": 28, "y": 280, "width": 346, "height": 52}}],
            # First settle read: still moving (y=310)
            [{"pinned_ref": "r2", "label": "Save these rules", "role": "button",
              "bounds": {"x": 28, "y": 310, "width": 346, "height": 52}}],
            # Second settle read: stopped (y=310)
            [{"pinned_ref": "r3", "label": "Save these rules", "role": "button",
              "bounds": {"x": 28, "y": 310, "width": 346, "height": 52}}],
        ])

        class FakeUI:
            def action(self, name, params):
                if name == "device.info":
                    return {"ok": True, "result": {"viewport": {"width": 402, "height": 874}}}
                if name == "tree.snapshot":
                    return {"ok": True, "result": {"nodes": next(reads)}}
                return {"ok": True, "result": {}}

        with patch("ui_driver.time.sleep"):
            device = Device(FakeUI(), "ios", "me.parlor.ios.debug", "Seat1", MagicMock())
            node = device.wait("Save these rules", enabled=True, scroll=4)
        self.assertEqual("r3", node["pinned_ref"])
        self.assertEqual(310, node["bounds"]["y"])

    def test_up_scroll_accepts_tall_bottom_clipped_card_instead_of_pushing_it_offscreen(self):
        swipes = []
        state = {"y": 13, "reads": 0}

        class FakeUI:
            def action(self, name, params):
                if name == "device.info":
                    return {"ok": True, "result": {"viewport": {"width": 402, "height": 874}}}
                if name == "pointer.swipe":
                    swipes.append(params)
                    state["y"] = 433
                    return {"ok": True, "result": {}}
                if name == "tree.snapshot":
                    state["reads"] += 1
                    return {"ok": True, "result": {"nodes": [
                        {"pinned_ref": f"r{state['reads']}", "label": "Last Light", "role": "button",
                         "bounds": {"x": 20, "y": state["y"], "width": 360, "height": 300}},
                    ]}}
                return {"ok": True, "result": {}}

        with patch("ui_driver.time.sleep"):
            device = Device(FakeUI(), "ios", "me.parlor.ios.debug", "Seat1", MagicMock())
            node = device.wait("Last Light", enabled=True, scroll=4)
        self.assertEqual(433, node["bounds"]["y"])
        self.assertEqual(1, len(swipes))

    def test_ios_absent_until_stable_allows_slow_x86sim_reads_with_three_consecutive_checks(self):
        clock = {"now": 0.0}
        reads = iter([{"label": "Delete saved rules"}, None, None, None])

        def monotonic():
            return clock["now"]

        def fake_find(_pattern, enabled=False):
            clock["now"] += 3.0  # 4 reads = 12 s > old 8 s limit, well within 25 s iOS bound
            return next(reads)

        device = Device(MagicMock(), "ios", "me.parlor.ios.debug", "Seat1", MagicMock())
        with patch("ui_driver.time.monotonic", side_effect=monotonic), \
                patch("ui_driver.time.sleep"), \
                patch.object(device, "find", side_effect=fake_find) as find_mock:
            device.absent_until_stable("Load saved rules|Delete saved rules")
        self.assertEqual(4, find_mock.call_count)

    def test_recover_selects_first_peer_for_homogeneous_android_roster(self):
        from scenarios import recover

        host = MagicMock(platform="android", name="TestSeat1", app_id="me.parlor.android.debug")
        peer = MagicMock(platform="android", name="TestSeat2", app_id="me.parlor.android.debug")
        peer.tag.side_effect = ["pid-before", "pid-after", "pid-after"]
        peer.action.side_effect = lambda name, **_kw: {"running": False} if name == "app.status" else {}
        peer.find.return_value = {"label": "Case File"}

        recover([host, peer], BY_ID["whodunit"], party=False)
        peer.action.assert_any_call("app.terminate", id="me.parlor.android.debug")
        peer.action.assert_any_call("app.launch", id="me.parlor.android.debug")
        host.wait.assert_called_once()

    def test_folded_label_composes_safely_in_alternations(self):
        import re
        import social
        from ui_driver import folded_label, matching

        combined = rf"{folded_label('Join a room')}|{folded_label('Join with a code')}|fallback"
        for pattern in (combined, social.JOIN, social.HOST["en"], social.HOST["ar"],
                        social.BUNDLED, social.PASS_AND_PLAY,
                        rf"{folded_label('انضم إلى غرفة')}|{folded_label('انضم برمز')}"):
            re.compile(pattern, re.I)
        nodes = [
            {"label": "Join with a code\nEnter the host's room code to join their table."},
            {"label": "Language: English\nThe Last Dinner\n6 players\nBundled · Offline"},
        ]
        self.assertEqual([nodes[0]], matching(nodes, social.JOIN))
        self.assertEqual([nodes[1]], matching(nodes, rf"other|{folded_label('Bundled · Offline')}"))

    def test_safe_label_keeps_public_card_text_and_redacts_private_text(self):
        self.assertEqual(
            "Language: English, The Last Dinner",
            Device._safe_label({"label": "Language: English, The Last Dinner"}),
        )
        self.assertEqual("[redacted]", Device._safe_label({"label": "Your secret word is Lantern"}))
        self.assertEqual("[redacted]", Device._safe_label({"label": "Join ABCDEF now"}))

    def test_dismiss_native_share_ios_falls_back_to_scrim_tap_and_swipe_when_close_absent(self):
        import social

        sheet_nodes = [
            {"label": "Copy", "role": "button", "bounds": {"x": 20, "y": 460, "width": 360, "height": 50}},
            {"label": "Save to Files", "role": "button", "bounds": {"x": 20, "y": 520, "width": 360, "height": 50}},
        ]
        dismissed_nodes = [{"label": "Whodunit match highlights", "role": "text"}]
        actions = []

        class FakeDevice:
            platform = "ios"

            def _viewport(self):
                return {"width": 402, "height": 874}

            def tree(self, fmt="compact", **_kw):
                # Dismiss on the swipe fallback (second gesture) to verify both scrim-tap and swipe-down paths.
                return {"nodes": dismissed_nodes if any(a[0] == "pointer.swipe" for a in actions) else sheet_nodes}

            def action(self, name, **params):
                actions.append((name, params))
                return {}

        clock = {"t": 0.0}

        def fake_sleep(dt):
            clock["t"] += dt

        with patch("social.time.monotonic", side_effect=lambda: clock["t"]), \
                patch("social.time.sleep", side_effect=fake_sleep):
            social.dismiss_native_share(FakeDevice())

        self.assertEqual(["pointer.click", "pointer.swipe"], [a[0] for a in actions])
        self.assertEqual(201, actions[0][1]["x"])
        self.assertLess(actions[0][1]["y"], 460)
        self.assertGreater(actions[1][1]["end_y"], actions[1][1]["y"])

    def test_wait_started_resumes_host_when_whodunit_peer_sees_post_disconnect_pause(self):
        import matches
        from scenarios import STARTED, wait_started

        state = {"paused": True}

        class FakeSeat:
            def __init__(self, name, *, is_host=False):
                self.name = name
                self.is_host = is_host
                self.resumed = 0

            def find(self, pattern, **_kw):
                if self.is_host:
                    if pattern == matches.WHODUNIT_HOST_PAUSED:
                        return {"label": "The room is paused."} if state["paused"] else None
                    if pattern == STARTED["whodunit"]:
                        return None if state["paused"] else {"label": "Continue"}
                    return None
                if pattern == STARTED["whodunit"]:
                    return None if state["paused"] else {"label": "Hold tight"}
                if pattern == matches.WHODUNIT_PEER_PAUSED:
                    return {"label": "The host paused the game."} if state["paused"] else None
                return None

            def maybe(self, pattern, **_kw):
                if self.is_host and pattern == matches.WHODUNIT_HOST_RESUME and state["paused"]:
                    state["paused"] = False
                    self.resumed += 1
                    return True
                return False

            def scroll(self, _direction):
                raise AssertionError("Should not scroll while paused")

            def wait(self, *_args, **_kw):
                raise AssertionError("Should not time out after host resumes")

        host = FakeSeat("TestSeat1", is_host=True)
        peer = FakeSeat("TestSeat3")
        with patch("scenarios.time.sleep"):
            wait_started([host, peer], BY_ID["whodunit"], timeout=5)
        self.assertEqual(1, host.resumed)
        self.assertFalse(state["paused"])

    def test_recover_resumes_whodunit_host_pause_after_peer_rejoins(self):
        import matches
        from scenarios import STARTED, recover

        state = {"rejoined": False, "paused": True}
        host = MagicMock(platform="android", name="TestSeat1", app_id="me.parlor.android.debug")
        peer = MagicMock(platform="android", name="TestSeat2", app_id="me.parlor.android.debug")
        peer.tag.side_effect = ["pid-before", "pid-after", "pid-after"]
        peer.action.side_effect = lambda name, **_kw: {"running": False} if name == "app.status" else {}

        def host_find(pattern, **_kw):
            if pattern == matches.WHODUNIT_HOST_PAUSED and state["rejoined"] and state["paused"]:
                return {"label": "The room is paused."}
            return None

        def host_maybe(pattern, **_kw):
            if pattern == matches.WHODUNIT_HOST_RESUME and state["rejoined"] and state["paused"]:
                state["paused"] = False
                return True
            return False

        def peer_find(pattern, **_kw):
            if not state["rejoined"]:
                return None
            if pattern == STARTED["whodunit"]:
                return None if state["paused"] else {"label": "Hold tight"}
            if pattern == matches.WHODUNIT_PEER_PAUSED:
                return {"label": "The host paused the game."} if state["paused"] else None
            return None

        def peer_maybe(_pattern, **_kw):
            state["rejoined"] = True
            return True

        host.find.side_effect = host_find
        host.maybe.side_effect = host_maybe
        peer.find.side_effect = peer_find
        peer.maybe.side_effect = peer_maybe

        with patch("scenarios.time.sleep"):
            recover([host, peer], BY_ID["whodunit"], party=False)
        self.assertTrue(state["rejoined"])
        self.assertFalse(state["paused"])

    def test_whodunit_match_driver_resumes_host_pause_before_advancing(self):
        import matches

        state = {"paused": True, "verdict": False}
        host = MagicMock(name="TestSeat1")
        host.name = "TestSeat1"
        peer = MagicMock(name="TestSeat2")
        peer.name = "TestSeat2"

        def host_find(pattern, **_kw):
            if pattern == matches.WHODUNIT_VERDICT:
                return {"label": "The room has chosen correctly."} if state["verdict"] else None
            if pattern == matches.WHODUNIT_HOST_PAUSED:
                return {"label": "The room is paused."} if state["paused"] else None
            return None

        def host_maybe(pattern, **_kw):
            if pattern == matches.WHODUNIT_HOST_RESUME and state["paused"]:
                state["paused"] = False
                return True
            if not state["paused"] and "Continue" in pattern:
                state["verdict"] = True
                return True
            return False

        host.find.side_effect = host_find
        host.maybe.side_effect = host_maybe
        peer.find.return_value = None
        peer.maybe.return_value = False

        with patch("matches.public_result"), patch("matches.time.sleep"):
            matches.whodunit([host, peer])
        self.assertFalse(state["paused"])
        self.assertTrue(state["verdict"])

    def test_whodunit_match_driver_completes_dossier_and_hide_and_pass_screen(self):
        import matches

        state = {"stage": "seal", "verdict": False}
        host = MagicMock(spec=Device)
        host.name = "TestSeat1"
        peer = MagicMock(spec=Device)
        peer.name = "TestSeat2"

        host.find.side_effect = lambda pattern, **_kw: (
            {"label": "The room has chosen correctly."}
            if pattern == matches.WHODUNIT_VERDICT and state["verdict"]
            else None
        )
        host.maybe.return_value = False

        def peer_find(pattern, **_kw):
            if state["stage"] == "seal" and "wax seal" in pattern:
                return {"label": "Press and hold the wax seal to reveal your dossier."}
            return None

        def peer_action(name, **_kw):
            if name == "pointer.long_press":
                state["stage"] = "dossier"
            return {}

        def peer_press(pattern, **_kw):
            if pattern == matches.WHODUNIT_DOSSIER_DONE and state["stage"] == "dossier":
                state["stage"] = "hide"
                return
            if pattern == matches.WHODUNIT_HIDE_PASS and state["stage"] == "hide":
                state["stage"] = "done"
                state["verdict"] = True
                return
            raise AssertionError(f"Unexpected press {pattern} in stage {state['stage']}")

        peer.find.side_effect = peer_find
        peer.maybe.return_value = False
        peer.tree.return_value = {
            "nodes": [{
                "label": "Press and hold the wax seal to reveal your dossier.",
                "role": "button",
                "pinned_ref": "seal-1",
                "bounds": {"x": 100, "y": 200, "width": 80, "height": 80},
            }]
        }
        peer.action.side_effect = peer_action
        peer.press.side_effect = peer_press

        with patch("matches.public_result"), patch("matches.time.sleep"):
            matches.whodunit([host, peer])
        self.assertEqual("done", state["stage"])
        self.assertTrue(state["verdict"])

    def test_drive_timeout_reports_privacy_safe_seat_snapshot(self):
        import matches

        host = MagicMock(spec=Device)
        host.name = "TestSeat1"
        host.find.return_value = None
        host.tree.return_value = {
            "nodes": [
                {"label": "Discussion"},
                {"label": "Your secret word is Lantern"},
                {"label": "Move On"},
            ]
        }
        with self.assertRaises(AssertionError) as ctx:
            matches.drive([host], "Verdict", lambda: False, budget=1, idle_seconds=0)
        message = str(ctx.exception)
        self.assertIn("moves=0", message)
        self.assertIn("Discussion", message)
        self.assertIn("[redacted]", message)
        self.assertNotIn("Lantern", message)

    def test_whodunit_driver_reuses_one_tree_snapshot_per_seat_per_move(self):
        import matches

        tree_calls = {"host": 0, "peer": 0}
        clicked = []

        class SnapshotSeat:
            def __init__(self, name, key, nodes):
                self.name = name
                self.key = key
                self._nodes = nodes

            def tree(self, *_args, **_kw):
                tree_calls[self.key] += 1
                return {"nodes": self._nodes}

            def find(self, pattern, enabled=False):
                from ui_driver import find_in
                return find_in(self._nodes, pattern, enabled=enabled)

            def click_node(self, node):
                clicked.append((self.name, node["pinned_ref"]))
                host._nodes = [{"label": "The room has chosen correctly."}]

        host = SnapshotSeat("TestSeat1", "host", [{"label": "Hold tight"}])
        peer = SnapshotSeat("TestSeat2", "peer", [
            {"label": "Pass to TestSeat2.", "role": "button", "pinned_ref": "r1"},
        ])
        with patch("matches.public_result"), patch("matches.time.sleep"):
            matches.whodunit([host, peer])
        self.assertEqual([("TestSeat2", "r1")], clicked)
        self.assertLessEqual(tree_calls["peer"], 2)

    def test_select_party_game_skips_disabled_preselected_default_chip(self):
        host = MagicMock(spec=Device)
        selected_node = {"label": "Selected · Whodunit", "role": "button", "enabled": False}
        host.wait.return_value = selected_node
        host.find.return_value = selected_node
        select_party_game(host, BY_ID["whodunit"])
        host.wait.assert_called_once_with(r"Selected · Whodunit|Whodunit", scroll=6)
        host.find.assert_called_once_with(r"Selected · Whodunit")
        host.press.assert_not_called()

    def test_select_party_game_presses_unselected_game_chip_and_waits_selected(self):
        host = MagicMock(spec=Device)
        host.wait.return_value = {"label": "Mafia", "role": "button", "enabled": True}
        host.find.return_value = None
        select_party_game(host, BY_ID["mafia"])
        host.press.assert_called_once_with("Mafia", scroll=6)
        self.assertEqual(
            [call(r"Selected · Mafia|Mafia", scroll=6), call(r"Selected · Mafia", scroll=4)],
            host.wait.call_args_list,
        )

    def test_whodunit_does_not_click_reveal_continue_when_verdict_arrives_before_move(self):
        import matches

        host = MagicMock(spec=Device)
        host.name = "TestSeat1"
        peer = MagicMock(spec=Device)
        peer.name = "TestSeat2"
        # First drive() terminal check misses the verdict; by the time move() snapshots host,
        # RevealStageScreen has mounted with both the verdict and Continue.
        find_calls = iter([None, {"label": "The room has chosen correctly."}])
        host.find.side_effect = lambda pattern, **_: next(find_calls)
        host.tree.return_value = {"nodes": [
            {"label": "The room has chosen correctly.", "role": "text"},
            {"label": "Continue", "name": "Acknowledge the reveal and continue to post-game.",
             "role": "button", "enabled": True, "pinned_ref": "c1"},
        ]}
        peer.tree.return_value = {"nodes": []}
        with patch("matches.public_result"), patch("matches.time.sleep"):
            matches.whodunit([host, peer])
        host.click_node.assert_not_called()

    def test_mafia_does_not_click_continue_when_verdict_arrives_before_move(self):
        import matches

        host = MagicMock(spec=Device)
        host.name = "TestSeat1"
        peer = MagicMock(spec=Device)
        peer.name = "TestSeat2"
        find_calls = iter([None, {"label": "Town wins"}])
        host.find.side_effect = lambda pattern, **_: next(find_calls)
        host.tree.return_value = {"nodes": [
            {"label": "Town wins", "role": "text"},
            {"label": "Continue", "role": "button", "enabled": True, "pinned_ref": "c1"},
        ]}
        peer.tree.return_value = {"nodes": []}
        with patch("matches.public_result"), patch("matches.time.sleep"):
            matches.mafia([host, peer])
        host.click_node.assert_not_called()

    def test_drive_snapshot_skips_android_status_bar_chrome(self):
        import matches

        host = MagicMock(spec=Device)
        host.name = "TestSeat1"
        host.tree.return_value = {"nodes": [
            {"label": "4:06 PM"},
            {"label": "Android System notification:"},
            {"label": "Phone three bars."},
            {"label": "3G"},
            {"label": "THE VERDICT"},
            {"label": "Back to Library"},
        ]}
        summary = matches._drive_snapshot([host], 57, "idle")
        self.assertNotIn("4:06 PM", summary)
        self.assertNotIn("Android System notification:", summary)
        self.assertIn("THE VERDICT", summary)
        self.assertIn("Back to Library", summary)

    def test_whodunit_dismisses_privacy_concern_dialog_with_continue_anyway(self):
        import matches

        host = MagicMock(spec=Device)
        host.name = "TestSeat1"
        peer = MagicMock(spec=Device)
        peer.name = "TestSeat2"
        reroll = {
            "label": "Reshuffle roles and restart character reveal. Anyone who saw their old role must forget it. · Reroll All Roles",
            "role": "button",
            "enabled": True,
            "pinned_ref": "reroll",
        }
        continue_anyway = {
            "label": "Continue the game with the existing roles. · Continue Anyway",
            "role": "button",
            "enabled": True,
            "pinned_ref": "cont",
        }
        find_calls = iter([None, {"label": "The room has chosen correctly."}])
        host.find.side_effect = lambda pattern, **_: next(find_calls)
        host.tree.return_value = {"nodes": [{"label": "PRIVACY CONCERN"}, reroll, continue_anyway]}
        peer.tree.return_value = {"nodes": [{"label": "HOLD TIGHT"}]}
        with patch("matches.public_result"), patch("matches.time.sleep"):
            matches.whodunit([host, peer])
        host.click_node.assert_called_once_with(continue_anyway)

    def test_party_invitation_retries_invite_button_when_inline_qr_shifts_layout(self):
        from lobbies import invitation

        host = MagicMock(spec=Device)
        host.ui = MagicMock()
        host.ui.screenshot.return_value = {"png": b"fake-png"}
        waits = iter([AssertionError("still on lobby"), {"label": "Back to party"}, {"label": "Room QR code"}])
        host.wait.side_effect = lambda *args, **kwargs: (
            (_ for _ in ()).throw(result) if isinstance((result := next(waits)), Exception) else result
        )
        host.find.return_value = {"label": "Invite players", "enabled": True}
        link = f"parlor://join?v=2&p=5.2&c=ABCDEF&r={'a' * 32}&t=ABCD&f=p2f1-{'a' * 51}a&party={'b' * 32}\n"
        decoded = MagicMock(returncode=0, stdout=link.encode())
        with patch("lobbies.subprocess.run", return_value=decoded):
            invitation(host, "ABCDEF")
        self.assertEqual(
            [call("Invite players", scroll=5), call("Invite players", scroll=5), call("Back to party|Back", scroll=3)],
            host.press.call_args_list,
        )

    def test_confirm_game_setup_submits_mafia_settings_and_skips_other_games(self):
        from scenarios import confirm_game_setup

        host = MagicMock(spec=Device)
        confirm_game_setup(host, BY_ID["whodunit"])
        host.press.assert_not_called()
        confirm_game_setup(host, BY_ID["mafia"])
        host.press.assert_called_once_with(r"Start game|Start the Mafia game with these settings", scroll=4)

    def test_mafia_scrolls_to_skip_on_night_action_screens(self):
        import matches

        host = MagicMock(spec=Device)
        host.name = "TestSeat1"
        peer = MagicMock(spec=Device)
        peer.name = "TestSeat2"
        find_calls = iter([None, {"label": "Town wins"}])
        host.find.side_effect = lambda pattern, **_: next(find_calls)
        host.tree.return_value = {"nodes": [{"label": "Waiting for other players"}]}
        peer.tree.return_value = {"nodes": [{"label": "Protect a player"}]}
        with patch("matches.public_result"), patch("matches.time.sleep"):
            matches.mafia([host, peer])
        peer.press.assert_called_once_with(r"Skip(?: \(.*\))?", scroll=6)

    def test_away_pattern_matches_last_light_waiting_to_return_banner(self):
        from scenarios import AWAY

        nodes = [
            {"label": "Waiting for TestSeat2"},
            {"label": "Waiting for TestSeat2 to return. The game resumes automatically when they reconnect."},
        ]
        self.assertTrue(matching(nodes, AWAY))

    def test_last_light_scrolls_to_next_round_on_truth_or_bluff_result(self):
        import matches

        host = MagicMock(spec=Device)
        host.name = "TestSeat1"
        peer = MagicMock(spec=Device)
        peer.name = "TestSeat2"
        host.maybe.return_value = False
        terminal_checks = iter([None, None, {"label": "LAST LIGHT STANDING"}])

        def host_find(pattern, **_):
            if pattern == "LAST LIGHT STANDING":
                return next(terminal_checks)
            if "The claim was" in pattern:
                return {"label": "The claim was true."}
            return None

        host.find.side_effect = host_find
        with patch("matches.public_result"), patch("matches.time.sleep"):
            matches.last_light([host, peer])
        host.press.assert_called_once_with("Deal next round|Next round", scroll=6)

    def test_last_light_scrolls_up_to_rehide_hand_after_playing_card(self):
        import matches

        host = MagicMock(spec=Device)
        host.name = "TestSeat1"
        peer = MagicMock(spec=Device)
        peer.name = "TestSeat2"
        terminal_checks = iter([None, {"label": "LAST LIGHT STANDING"}])
        hide_attempts = iter([False, True])

        def host_find(pattern, **_):
            if pattern == "LAST LIGHT STANDING":
                return next(terminal_checks)
            if pattern in (r"Your turn|One hand left\.", "Hide hand"):
                return {"label": pattern}
            return None

        def host_maybe(pattern):
            if pattern == matches.LAST_LIGHT_CARD:
                return True
            if pattern == "Hide hand":
                return next(hide_attempts)
            return False

        host.find.side_effect = host_find
        host.maybe.side_effect = host_maybe
        peer.find.return_value = None
        with patch("matches.public_result"), patch("matches.time.sleep"):
            matches.last_light([host, peer])
        host.scroll.assert_called_once_with("up")

    def test_mafia_hides_revealed_role_card_before_next_seat_can_reveal(self):
        import matches

        host = MagicMock(spec=Device)
        host.name = "TestSeat1"
        peer = MagicMock(spec=Device)
        peer.name = "TestSeat2"
        reveal = {"label": "Reveal private screen for TestSeat1", "role": "button", "enabled": True, "pinned_ref": "r1"}
        find_calls = iter([None, {"label": "Town wins"}])
        host.find.side_effect = lambda pattern, **_: next(find_calls)
        host.tree.return_value = {"nodes": [reveal]}
        peer.tree.return_value = {"nodes": []}
        with patch("matches.public_result"), patch("matches.time.sleep"):
            matches.mafia([host, peer])
        host.click_node.assert_called_once_with(reveal)
        peer.assert_absent.assert_called_once_with(r"Your job|Your teammates")
        host.press.assert_called_once_with(
            r"Got it [—–-] hide screen|Acknowledge (?:your role and hide the screen|inspection result)",
            scroll=4,
        )
        host.assert_absent.assert_called_once_with(r"Your job|Your teammates")

    def test_dominoes_scrolls_up_to_rehide_tiles_after_placing(self):
        import matches

        host = MagicMock(spec=Device)
        host.name = "TestSeat1"
        peer = MagicMock(spec=Device)
        peer.name = "TestSeat2"
        tile = {"label": "Tile 6 – 6", "role": "button", "enabled": True, "pinned_ref": "t1"}
        terminal_checks = iter([None, {"label": "Table champions"}])
        hide_attempts = iter([False, True])

        def host_find(pattern, **_):
            if pattern == matches.DOMINO_TERMINAL:
                return next(terminal_checks)
            if pattern in ("Your move", "Hide tiles"):
                return {"label": pattern}
            if pattern == matches.DOMINO_TILE:
                return tile
            return None

        def host_maybe(pattern):
            if pattern == "Hide tiles":
                return next(hide_attempts)
            return False

        host.find.side_effect = host_find
        host.maybe.side_effect = host_maybe
        peer.find.return_value = None
        with patch("matches.public_result"), patch("matches.time.sleep"):
            matches.dominoes([host, peer])
        host.click_node.assert_called_once_with(tile)
        host.scroll.assert_called_once_with("up")

    def test_maybe_retries_stale_snapshot_once_and_returns_false_when_gone(self):
        class ClientError(Exception):
            def __init__(self, code):
                super().__init__(code)
                self.code = code

        device = Device(ui=MagicMock(), platform="android", app_id="a", name="TestSeat2", font=MagicMock())
        node = {"pinned_ref": "n1", "label": "Hide hand", "role": "button", "enabled": True}
        with patch.object(device, "find", side_effect=[node, node]), \
             patch.object(device, "click_node", side_effect=[ClientError("stale_snapshot"), None]) as click, \
             patch("ui_driver.time.sleep"):
            self.assertTrue(device.maybe("Hide hand"))
        self.assertEqual(2, click.call_count)

        with patch.object(device, "find", side_effect=[node, None]), \
             patch.object(device, "click_node", side_effect=ClientError("element_not_actionable")), \
             patch("ui_driver.time.sleep"):
            self.assertFalse(device.maybe("Hide hand"))

    def test_maybe_cached_falls_back_to_fresh_maybe_on_stale_snapshot(self):
        import matches

        class ClientError(Exception):
            def __init__(self, code):
                super().__init__(code)
                self.code = code

        device = MagicMock(spec=Device)
        stale = {"pinned_ref": "s1", "label": "Continue", "role": "button", "enabled": True}
        device.click_node.side_effect = ClientError("stale_snapshot")
        device.maybe.return_value = False
        self.assertFalse(matches._maybe_cached(device, [stale], "Continue"))
        device.maybe.assert_called_once_with("Continue")

    def test_dominoes_identifies_scrolled_turn_seat_from_peer_header(self):
        import matches

        host = MagicMock(spec=Device)
        host.name = "TestSeat1"
        peer = MagicMock(spec=Device)
        peer.name = "TestSeat2"
        hide_btn = {"label": "Hide tiles", "role": "view", "enabled": True, "pinned_ref": "h1"}
        tile = {"label": "Tile 6 – 6", "role": "button", "enabled": True, "pinned_ref": "t66"}
        place_btn = {"label": "Place opening tile", "role": "button", "enabled": True, "pinned_ref": "p1"}
        selected = {"done": False}
        terminal_checks = iter([None, {"label": "Table champions"}])

        # Host is scrolled below its own "Your move" header; peer's header names TestSeat1.
        host.tree.side_effect = lambda: {
            "nodes": [{"label": "The domino chain"}, hide_btn, tile, *([place_btn] if selected["done"] else [])]
        }
        host.click_node.side_effect = lambda node: selected.__setitem__("done", True) if node is tile else None
        peer.tree.return_value = {"nodes": [{"label": "HAND 1"}, {"label": "TestSeat1 to play"}]}
        host.find.side_effect = lambda pattern, **_: next(terminal_checks) if pattern == matches.DOMINO_TERMINAL else None
        peer.find.return_value = None
        with patch("matches.public_result"), patch("matches.time.sleep"):
            matches.dominoes([host, peer])
        self.assertIn(call(tile), host.click_node.call_args_list)
        host.press.assert_called_once_with(matches.DOMINO_PLACE, scroll=4)

    def test_dominoes_scrolls_down_to_pass_turn_below_tile_rack(self):
        import matches

        host = MagicMock(spec=Device)
        host.name = "TestSeat1"
        peer = MagicMock(spec=Device)
        peer.name = "TestSeat2"
        terminal_checks = iter([None, {"label": "Table champions"}])
        scrolled_down = {"done": False}
        hide_btn = {"label": "Hide tiles", "role": "view", "enabled": True, "pinned_ref": "h1"}
        pass_btn = {"label": "Pass turn", "role": "view", "enabled": True, "pinned_ref": "p1"}
        blocked = {"label": "Tile 0 – 1", "bounds": {"x": 20, "y": 1500, "width": 120, "height": 200}}

        def host_tree():
            nodes = [{"label": "HAND 1"}, {"label": "Your move"}, hide_btn, blocked]
            if scrolled_down["done"]:
                nodes.append(pass_btn)
            return {"nodes": nodes}

        def host_scroll(direction, **kwargs):
            if direction == "down":
                scrolled_down["done"] = True

        host.tree.side_effect = host_tree
        peer.tree.return_value = {"nodes": [{"label": "HAND 1"}, {"label": "TestSeat1 to play"}]}
        host.find.side_effect = lambda pattern, **_: next(terminal_checks) if pattern == matches.DOMINO_TERMINAL else None
        host.scroll.side_effect = host_scroll
        peer.find.return_value = None
        with patch("matches.public_result"), patch("matches.time.sleep"):
            matches.dominoes([host, peer])
        self.assertTrue(scrolled_down["done"])
        self.assertIn(call(pass_btn), host.click_node.call_args_list)

    def test_dominoes_swipes_horizontal_rack_at_visible_tile_y(self):
        import matches

        host = MagicMock(spec=Device)
        host.name = "TestSeat1"
        peer = MagicMock(spec=Device)
        peer.name = "TestSeat2"
        hide_btn = {"label": "Hide tiles", "role": "view", "enabled": True, "pinned_ref": "h1"}
        blocked = {"label": "Tile 0 – 1", "bounds": {"x": 20, "y": 1500, "width": 120, "height": 200}}
        playable = {"label": "Tile 6 – 5", "role": "button", "enabled": True, "pinned_ref": "t65"}
        swiped_right = {"done": False}
        terminal_checks = iter([None, None, {"label": "Table champions"}])

        def host_tree():
            nodes = [{"label": "HAND 1"}, {"label": "Your move"}, hide_btn, blocked]
            if swiped_right["done"]:
                nodes.append(playable)
            return {"nodes": nodes}

        def host_scroll(direction, **kwargs):
            if direction == "right":
                swiped_right["done"] = True

        host.tree.side_effect = host_tree
        peer.tree.return_value = {"nodes": [{"label": "HAND 1"}, {"label": "TestSeat1 to play"}]}
        host._node_bounds.side_effect = lambda node: node.get("bounds") if isinstance(node, dict) else None
        host.find.side_effect = lambda pattern, **_: next(terminal_checks) if pattern == matches.DOMINO_TERMINAL else None
        host.scroll.side_effect = host_scroll
        peer.find.return_value = None
        with patch("matches.public_result"), patch("matches.time.sleep"):
            matches.dominoes([host, peer])
        self.assertIn(call("right", y=1600), host.scroll.call_args_list)
        self.assertIn(call(playable), host.click_node.call_args_list)

    def test_dominoes_finds_active_seat_from_domino_hand_when_all_headers_scrolled_away(self):
        import matches

        host = MagicMock(spec=Device)
        host.name = "TestSeat1"
        peer = MagicMock(spec=Device)
        peer.name = "TestSeat2"
        hide_btn = {"label": "Hide tiles", "role": "view", "enabled": True, "pinned_ref": "h2"}
        tile = {"label": "Tile 5 – 3", "role": "button", "enabled": True, "pinned_ref": "t53"}
        place_btn = {"label": "Place at A · 5", "role": "button", "enabled": True, "pinned_ref": "p2"}
        selected = {"done": False}
        terminal_checks = iter([None, {"label": "Table champions"}])

        host.tree.return_value = {"nodes": [{"label": "The domino chain"}]}
        peer.tree.side_effect = lambda: {
            "nodes": [hide_btn, tile, *([place_btn] if selected["done"] else [])]
        }
        peer.click_node.side_effect = lambda node: selected.__setitem__("done", True) if node is tile else None
        host.find.side_effect = lambda pattern, **_: next(terminal_checks) if pattern == matches.DOMINO_TERMINAL else None
        peer.find.return_value = None
        with patch("matches.public_result"), patch("matches.time.sleep"):
            matches.dominoes([host, peer])
        self.assertIn(call(tile), peer.click_node.call_args_list)
        peer.press.assert_called_once_with(matches.DOMINO_PLACE, scroll=4)

    def test_dominoes_ignores_board_tiles_and_clicks_hand_tile_after_hide_tiles(self):
        import matches

        host = MagicMock(spec=Device)
        host.name = "TestSeat1"
        peer = MagicMock(spec=Device)
        peer.name = "TestSeat2"
        board_tile = {"label": "Tile 6 – 6", "role": "view", "enabled": True, "pinned_ref": "board66"}
        hide_btn = {"label": "Hide tiles", "role": "view", "enabled": True, "pinned_ref": "h1"}
        blocked_hand = {"label": "Tile 0 – 1", "value": "Does not fit this turn", "role": "view", "enabled": True, "pinned_ref": "hand01"}
        playable_hand = {"label": "Tile 4 – 6", "value": "Playable tile", "role": "view", "enabled": True, "pinned_ref": "hand46"}
        place_btn = {"label": "Place at A · 6 · 3–6", "role": "button", "enabled": True, "pinned_ref": "p46"}
        selected = {"done": False}
        terminal_checks = iter([None, {"label": "Table champions"}])

        host.tree.side_effect = lambda: {"nodes": [
            {"label": "HAND 1"}, {"label": "Your move"}, {"label": "The domino chain"}, board_tile,
            {"label": "YOUR TILES"}, hide_btn, blocked_hand, playable_hand,
            *([place_btn] if selected["done"] else []),
        ]}
        host.click_node.side_effect = lambda node: selected.__setitem__("done", True) if node is playable_hand else None
        peer.tree.return_value = {"nodes": [{"label": "HAND 1"}, {"label": "TestSeat1 to play"}]}
        host.find.side_effect = lambda pattern, **_: next(terminal_checks) if pattern == matches.DOMINO_TERMINAL else None
        peer.find.return_value = None
        with patch("matches.public_result"), patch("matches.time.sleep"):
            matches.dominoes([host, peer])
        self.assertNotIn(call(board_tile), host.click_node.call_args_list)
        self.assertNotIn(call(blocked_hand), host.click_node.call_args_list)
        self.assertIn(call(playable_hand), host.click_node.call_args_list)
        host.press.assert_called_once_with(matches.DOMINO_PLACE, scroll=4)

    def test_dominoes_swipes_edge_clipped_playable_tile_before_clicking(self):
        import matches

        host = MagicMock(spec=Device)
        host.name = "TestSeat1"
        host.platform = "android"
        peer = MagicMock(spec=Device)
        peer.name = "TestSeat2"
        hide_btn = {"label": "Hide tiles", "role": "view", "enabled": True, "pinned_ref": "h1"}
        clipped_tile = {
            "label": "Tile 4 – 6", "role": "radio", "enabled": True, "pinned_ref": "t46_clip",
            "bounds": {"x": 270, "y": 440, "width": 52, "height": 100},
        }
        centered_tile = {
            "label": "Tile 4 – 6", "role": "radio", "enabled": True, "pinned_ref": "t46_mid",
            "bounds": {"x": 120, "y": 440, "width": 52, "height": 100},
        }
        place_btn = {"label": "Place at A · 6 · 3–6", "role": "button", "enabled": True, "pinned_ref": "p46"}
        state = {"swiped": False, "selected": False}
        terminal_checks = iter([None, None, {"label": "Table champions"}])

        def host_tree():
            tile = centered_tile if state["swiped"] else clipped_tile
            return {"nodes": [
                {"label": "HAND 1"}, {"label": "Your move"}, {"label": "YOUR TILES"}, hide_btn, tile,
                *([place_btn] if state["selected"] else []),
            ]}

        host.tree.side_effect = host_tree
        host._viewport.return_value = {"width": 320, "height": 640}
        host._node_bounds.side_effect = lambda node: node.get("bounds") if isinstance(node, dict) else None
        host.scroll.side_effect = lambda direction, **kw: state.__setitem__("swiped", True) if direction == "right" else None
        host.click_node.side_effect = lambda node: state.__setitem__("selected", True) if node is centered_tile else None
        host.find.side_effect = lambda pattern, **_: next(terminal_checks) if pattern == matches.DOMINO_TERMINAL else None
        peer.tree.return_value = {"nodes": [{"label": "HAND 1"}, {"label": "TestSeat1 to play"}]}
        peer.find.return_value = None
        with patch("matches.public_result"), patch("matches.time.sleep"):
            matches.dominoes([host, peer])
        self.assertIn(call("right", y=490), host.scroll.call_args_list)
        self.assertNotIn(call(clipped_tile), host.click_node.call_args_list)
        self.assertIn(call(centered_tile), host.click_node.call_args_list)
        host.press.assert_called_once_with(matches.DOMINO_PLACE, scroll=4)

    def test_dominoes_skips_unresponsive_tile_and_selects_real_playable_tile(self):
        import matches

        host = MagicMock(spec=Device)
        host.name = "TestSeat1"
        host.platform = "android"
        peer = MagicMock(spec=Device)
        peer.name = "TestSeat2"
        hide_btn = {"label": "Hide tiles", "role": "view", "enabled": True, "pinned_ref": "h1"}
        stuck_tile = {"label": "Tile 5 – 5", "role": "radio", "enabled": True, "pinned_ref": "t55"}
        real_tile = {"label": "Tile 4 – 6", "role": "radio", "enabled": True, "pinned_ref": "t46"}
        place_btn = {"label": "Place at A · 6 · 3–6", "role": "button", "enabled": True, "pinned_ref": "p46"}
        selected = {"done": False}
        terminal_checks = iter([None, None, None, {"label": "Table champions"}])

        host.tree.side_effect = lambda: {"nodes": [
            {"label": "HAND 1"}, {"label": "Your move"}, {"label": "YOUR TILES"}, hide_btn,
            stuck_tile, real_tile, *([place_btn] if selected["done"] else []),
        ]}
        host.click_node.side_effect = lambda node: selected.__setitem__("done", True) if node is real_tile else None
        host.find.side_effect = lambda pattern, **_: next(terminal_checks) if pattern == matches.DOMINO_TERMINAL else None
        peer.tree.return_value = {"nodes": [{"label": "HAND 1"}, {"label": "TestSeat1 to play"}]}
        peer.find.return_value = None
        with patch("matches.public_result"), patch("matches.time.sleep"):
            matches.dominoes([host, peer])
        self.assertIn(call(real_tile), host.click_node.call_args_list)
        host.press.assert_called_once_with(matches.DOMINO_PLACE, scroll=4)

    def test_click_node_records_last_click_and_labels_preserve_dot_phrase_in_comma_text(self):
        from ui_driver import matching

        node = {"pinned_ref": "e9", "label": "Place at A · 6, 4–6", "role": "button", "enabled": True}
        self.assertEqual(matching([node], r"Place at [AB] · \d+"), [node])
        device = Device(ui=MagicMock(), platform="android", app_id="a", name="TestSeat4", font=MagicMock())
        device.action = MagicMock(return_value={})
        device._node_bounds = MagicMock(return_value={"x": 40, "y": 420, "width": 240, "height": 52})
        device.click_node(node)
        self.assertEqual(device._last_click[0], "click_node")
        self.assertEqual(device._last_click[4], "Place at A · 6, 4–6")

    def test_dominoes_scrolls_all_seats_up_after_failed_fallback_and_redacts_tile_pips(self):
        import matches

        host = MagicMock(spec=Device)
        host.name = "TestSeat1"
        peer = MagicMock(spec=Device)
        peer.name = "TestSeat2"
        hide_btn = {"label": "Hide tiles", "role": "view", "enabled": True, "pinned_ref": "h2"}
        stale_tile = {"label": "Tile 5 – 5", "role": "radio", "enabled": True, "pinned_ref": "t55"}
        real_tile = {"label": "Tile 4 – 6", "role": "radio", "enabled": True, "pinned_ref": "t46"}
        place_btn = {"label": "Place at A · 6 · 3–6", "role": "button", "enabled": True, "pinned_ref": "p46"}
        state = {"scrolled_up": False, "selected": False}
        terminal_checks = iter([None, None, None, {"label": "Table champions"}])

        summary = matches._domino_safe_summary(peer, [{"label": "YOUR TILES"}, hide_btn, stale_tile])
        self.assertNotIn("5 – 5", summary)
        self.assertIn("radio:act", summary)

        def host_tree():
            if not state["scrolled_up"]:
                return {"nodes": [{"label": "TestSeat1"}, {"label": "Points · 0"}]}
            return {"nodes": [
                {"label": "HAND 1"}, {"label": "Your move"}, {"label": "YOUR TILES"},
                {"label": "Hide tiles", "role": "view", "enabled": True, "pinned_ref": "h1"},
                real_tile, *([place_btn] if state["selected"] else []),
            ]}

        host.tree.side_effect = host_tree
        host.scroll.side_effect = lambda direction, **kw: state.__setitem__("scrolled_up", True) if direction == "up" else None
        host.click_node.side_effect = lambda node: state.__setitem__("selected", True) if node is real_tile else None
        host.find.side_effect = lambda pattern, **_: next(terminal_checks) if pattern == matches.DOMINO_TERMINAL else None
        peer.tree.return_value = {"nodes": [{"label": "The domino chain"}, {"label": "YOUR TILES"}, hide_btn, stale_tile]}
        peer.find.return_value = None
        with patch("matches.public_result"), patch("matches.time.sleep"):
            matches.dominoes([host, peer])
        self.assertTrue(state["scrolled_up"])
        self.assertIn(call(real_tile), host.click_node.call_args_list)
        host.press.assert_called_once_with(matches.DOMINO_PLACE, scroll=4)

    def test_dominoes_terminates_on_match_highlights_and_checks_symmetric_public_scores(self):
        import matches

        host = MagicMock(spec=Device)
        host.name = "TestSeat1"
        peer = MagicMock(spec=Device)
        peer.name = "TestSeat2"
        host.find.side_effect = lambda pattern, **_: (
            {"label": "Egyptian Dominoes match highlights"} if pattern == matches.DOMINO_TERMINAL else None
        )
        with patch("matches.public_result") as pub, patch("matches.time.sleep"):
            matches.dominoes([host, peer])
        pub.assert_called_once_with(
            [host, peer],
            "Table champions",
            r".+ · Remaining pips: \d+|Points · \d+",
        )

    def test_exact_press_skips_peer_ready_roster_card_and_clicks_ready_button(self):
        roster_card = {"pinned_ref": "seat2", "label": "TestSeat2 · Ready", "role": "view", "enabled": True}
        ready_button = {"pinned_ref": "btn", "label": "Ready", "role": "view", "enabled": True}
        device = Device(ui=MagicMock(), platform="android", app_id="a", name="TestSeat3", font=MagicMock())
        scrolled = {"done": False}
        device.tree = MagicMock(side_effect=lambda *a, **kw: {
            "nodes": [roster_card, ready_button] if scrolled["done"] else [roster_card],
        })
        device._viewport = MagicMock(return_value={"width": 1080, "height": 2400})
        device._node_bounds = MagicMock(return_value={"x": 40, "y": 900, "width": 1000, "height": 120})
        device.scroll = MagicMock(side_effect=lambda direction, **kw: scrolled.__setitem__("done", True))
        device.click_node = MagicMock()
        with patch("ui_driver.time.sleep"):
            device.press("Ready", scroll=8, exact=True)
        self.assertTrue(scrolled["done"])
        device.click_node.assert_called_once_with(ready_button)

    def test_mafia_night_privacy_gate_handles_night_action_without_hide_screen_button(self):
        import matches

        host = MagicMock(spec=Device)
        host.name = "TestSeat1"
        peer = MagicMock(spec=Device)
        peer.name = "TestSeat2"
        reveal = {"label": "Reveal private screen for TestSeat1", "role": "button", "enabled": True, "pinned_ref": "r1"}
        night_doctor = [{"label": "Protect a player"}, {"label": "Skip (protect no one)", "role": "button", "enabled": True}]
        night_mafia = [
            {"label": "Choose your target"},
            {"label": "TestSeat2", "role": "button", "enabled": True, "pinned_ref": "t2"},
        ]

        # Doctor night gate -> opens Protect a player -> presses Skip without looking for Got it — hide screen
        find_calls = iter([None, {"label": "Town wins"}])
        host.find.side_effect = lambda pattern, **_: next(find_calls)
        host.tree.side_effect = [{"nodes": [reveal]}, {"nodes": night_doctor}]
        peer.tree.return_value = {"nodes": []}
        with patch("matches.public_result"), patch("matches.time.sleep"):
            matches.mafia([host, peer])
        host.click_node.assert_called_once_with(reveal)
        host.press.assert_called_once_with(r"Skip(?: \(.*\))?", scroll=6)

        # Mafia kill night gate -> opens Choose your target -> picks target & submits vote
        host.reset_mock()
        peer.reset_mock()
        find_calls = iter([None, {"label": "Mafia wins"}])
        host.find.side_effect = lambda pattern, **_: next(find_calls)
        host.tree.side_effect = [{"nodes": [reveal]}, {"nodes": night_mafia}]
        peer.tree.return_value = {"nodes": []}
        with patch("matches.public_result"), patch("matches.time.sleep"):
            matches.mafia([host, peer])
        self.assertEqual([call(reveal), call(night_mafia[1])], host.click_node.call_args_list)
        host.press.assert_called_once_with(r"Submit vote|Cast vote", scroll=5)

    def test_audit_screenshot_logs_skipped_private_and_capture_phase_never_crashes_match(self):
        from audit_extras import capture_phase, save_audit_screenshot

        with TemporaryDirectory() as directory:
            out = Path(directory)
            report = {}
            host = MagicMock(spec=Device)
            host.platform = "android"
            host.ui = MagicMock()
            host.ui.screenshot.return_value = {"png": b"\x89PNG\r\n\x1a\n" + b"0" * 40}
            peer = MagicMock(spec=Device)
            peer.platform = "ios"
            peer.ui = MagicMock(spec=["call"])
            peer.ui.call.return_value = {"saved": True, "skipped_private": False}

            # Private Mafia night target screen is refused cleanly and recorded in report
            host.tree.return_value = {"nodes": [{"label": "Choose your target"}]}
            self.assertIsNone(save_audit_screenshot(host, out, "audit/private.png", report))
            self.assertEqual(["audit/private.png"], report["audit_skipped_private"])

            # Public screen saves on host AND dispatches remote audit_screenshot on cross-platform peer
            host.tree.return_value = {"nodes": [{"label": "Day 1 · Discussion"}]}
            saved = capture_phase("mafia-lan-discussion", [host, peer], out, report)
            self.assertEqual(
                [
                    "audit/multiplayer/android-host/mafia-lan-discussion-host-android.png",
                    "audit/multiplayer/android-host/mafia-lan-discussion-peer-ios.png",
                ],
                saved,
            )
            peer.ui.call.assert_called_once_with(
                "audit_screenshot",
                {
                    "rel_path": "audit/multiplayer/android-host/mafia-lan-discussion-peer-ios.png",
                    "allow_system_sheet": False,
                    "require_public": True,
                },
                wait=60,
            )

            # Remote failure never raises out of capture_phase
            peer.ui.call.side_effect = RuntimeError("transient transport drop")
            saved_after_error = capture_phase("mafia-lan-results", [host, peer], out, report)
            self.assertEqual(
                ["audit/multiplayer/android-host/mafia-lan-results-host-android.png"],
                saved_after_error,
            )

    def test_word_and_ghamza_emit_expected_multiplayer_phase_labels(self):
        import matches

        # Word Impostor phases
        host, peer, guest = [MagicMock(spec=Device) for _ in range(3)]
        devices = [host, peer, guest]
        for device, name in zip(devices, ("Host", "Peer", "Guest"), strict=True):
            device.name = name
            device.find.side_effect = lambda pattern, is_host=device is host: (
                is_host and pattern == "You are the Impostor"
            )
        pairs = iter(("Host asks Peer", "Peer asks Guest", "Guest asks Host"))

        def observe(pattern, **_):
            if pattern == r".+ asks .+":
                return {"label": next(pairs)}
            if pattern == matches.WORD_RESULT:
                return {"label": "Party champions: Host"}
            return {}

        host.wait.side_effect = observe
        wi_phases = []
        with patch("matches.public_result"):
            matches.word(devices, {"Pizza"}, on_phase=lambda label, seats: wi_phases.append(label))
        self.assertEqual(
            [
                "wi-reveal-covered",
                "wi-questions",
                "wi-discussion",
                "wi-voting",
                "wi-guessing-covered",
                "wi-results",
            ],
            wi_phases,
        )

        # Ghamza phases
        host, first_guest, finalist = [MagicMock(spec=Device) for _ in range(3)]
        host.name, first_guest.name, finalist.name = "Host", "Peer", "Guest"
        host.find.return_value = {"label": "You are the Winker"}
        host.wait.return_value = {"label": "All rounds complete"}
        for g in (first_guest, finalist):
            g.find.return_value = None
        ghamza_phases = []
        with patch("matches.public_result"):
            matches.ghamza([host, first_guest, finalist], on_phase=lambda label, seats: ghamza_phases.append(label))
        self.assertEqual(
            ["ghamza-reveal-covered", "ghamza-social", "ghamza-final-guess", "ghamza-results"],
            ghamza_phases,
        )

    def test_word_voting_waits_on_voting_prompt_before_selecting_suspect_and_locking_vote(self):
        import matches

        host, peer, guest = [MagicMock(spec=Device) for _ in range(3)]
        devices = [host, peer, guest]
        events = []
        for device, name in zip(devices, ("Host", "Peer", "Guest"), strict=True):
            device.name = name
            device.find.side_effect = lambda pattern, is_host=device is host: (
                is_host and pattern == "You are the Impostor"
            )
            device.press.side_effect = lambda pattern, n=name, **kw: events.append((n, "press", pattern))
        pairs = iter(("Host asks Peer", "Peer asks Guest", "Guest asks Host"))

        def host_wait(pattern, **kw):
            events.append(("Host", "wait", pattern))
            if pattern == r".+ asks .+":
                return {"label": next(pairs)}
            if pattern == matches.WORD_RESULT:
                return {"label": "Party champions: Host"}
            return {}

        host.wait.side_effect = host_wait
        for device in (peer, guest):
            device.wait.side_effect = lambda pattern, n=device.name, **kw: events.append((n, "wait", pattern)) or {}

        with patch("matches.public_result"):
            matches.word(devices, {"Pizza"}, on_phase=lambda label, seats: events.append(("phase", label, None)))

        voting_wait_idx = events.index(("Host", "wait", matches.WORD_VOTING))
        peer_voting_wait_idx = events.index(("Peer", "wait", matches.WORD_VOTING))
        voting_phase_idx = events.index(("phase", "wi-voting", None))
        lock_vote_press_idx = events.index(("Host", "press", "Lock my vote"))
        self.assertLess(voting_wait_idx, voting_phase_idx)
        self.assertLess(peer_voting_wait_idx, voting_phase_idx)
        self.assertLess(voting_phase_idx, lock_vote_press_idx)
        self.assertNotIn(("Host", "wait", "Lock my vote"), events)

    def test_finish_story_uses_scroll_14_for_narrative_and_vote_confirm_controls(self):
        from social import finish_story

        device = MagicMock(spec=Device)
        device.maybe.return_value = True
        device.find.return_value = None
        device.tree.return_value = {
            "nodes": [{"label": "Press and hold the wax seal to reveal your dossier.",
                       "bounds": {"x": 20, "y": 200, "width": 200, "height": 200}}]
        }
        device.wait.return_value = {"label": "The room has chosen correctly."}
        with patch("social.time.sleep"):
            outcome = finish_story(device, "en")
        self.assertEqual("The investigators win", outcome)
        device.press.assert_any_call(
            r"Move On|Advance from discussion to the next round or the vote\.", scroll=24
        )
        device.press.assert_any_call("Confirm accusation", scroll=14)
        device.press.assert_any_call(
            r"Continue|Acknowledge the reveal and continue to post-game\.", scroll=14
        )

    def test_return_from_case_picker_settles_before_deciding_on_second_back_tap(self):
        from audit_extras import _return_from_case_picker
        from social import BACK

        # Case 1: first Back transitions directly to Home -> no second Back tap.
        device = MagicMock(spec=Device)
        device.tree.return_value = {"nodes": [{"label": "Game library"}, {"label": "Party room"}]}
        with patch("audit_extras.time.sleep") as sleep:
            _return_from_case_picker(device, arabic=False)
        sleep.assert_called_once_with(0.8)
        self.assertEqual([call(r"Return to the previous screen\.|Back", scroll=6)], device.press.call_args_list)

        # Case 2: first Back lands on Game Setup -> taps BACK once more and waits for Home.
        device = MagicMock(spec=Device)
        device.tree.return_value = {"nodes": [{"label": "GAME SETUP"}, {"label": "Pass and Play"}]}
        with patch("audit_extras.time.sleep") as sleep:
            _return_from_case_picker(device, arabic=False)
        sleep.assert_called_once_with(0.8)
        self.assertEqual(
            [call(r"Return to the previous screen\.|Back", scroll=6), call(BACK, scroll=5)],
            device.press.call_args_list,
        )

    def test_android_ready_warms_up_a11y_daemon_with_two_tree_reads(self):
        import sys
        from types import SimpleNamespace

        class ClientError(Exception):
            def __init__(self, code, retryable=True):
                super().__init__(code)
                self.code = code
                self.retryable = retryable

        for platform, expected_trees in (("android", 2), ("ios", 0)):
            with self.subTest(platform=platform):
                ui = MagicMock()
                ui.wait_ready.return_value = {"ok": True, "result": {"ready": True}}
                device = Device(ui=ui, platform=platform, app_id="me.parlor.debug", name="TestSeat1", font=None)
                with patch.dict(sys.modules, {"agent": SimpleNamespace(ClientError=ClientError)}), \
                        patch.object(device, "tree", return_value={"nodes": []}) as tree, \
                        patch("ui_driver.time.sleep") as sleep:
                    device.ready()
                self.assertEqual(expected_trees, tree.call_count)
                if platform == "android":
                    sleep.assert_called_once_with(0.75)
                else:
                    sleep.assert_not_called()

    def test_android_click_503_action_outcome_unknown_retries_once_only_when_control_unchanged(self):
        class ClientError(Exception):
            def __init__(self, message, *, status=503, code="action_outcome_unknown"):
                super().__init__(message)
                self.status = status
                self.code = code

        err_503 = ClientError("HTTP 503 (action_outcome_unknown): daemon reset", status=503, code="action_outcome_unknown")
        btn_before = {"pinned_ref": "r1", "label": "Settings", "role": "button", "states": [],
                      "bounds": {"x": 10, "y": 800, "width": 120, "height": 48}}
        btn_fresh = {"pinned_ref": "r2", "label": "Settings", "role": "button", "states": [],
                     "bounds": {"x": 10, "y": 800, "width": 120, "height": 48}}
        home_other = {"pinned_ref": "h1", "label": "Game library", "role": "heading", "states": []}

        # Case 1: target control is still present and unchanged -> sleeps 1.0s, checks tree(), retries ONCE with fresh ref.
        device = Device(ui=MagicMock(), platform="android", app_id="a", name="TestSeat1", font=None)
        device._last_tree_nodes = [home_other, btn_before]
        with patch.object(device, "action", side_effect=[err_503, {}]) as action, \
                patch.object(device, "tree", return_value={"nodes": [home_other, btn_fresh]}) as tree, \
                patch("ui_driver.time.sleep") as sleep:
            device.click_node(btn_before)
        sleep.assert_called_once_with(1.0)
        tree.assert_called_once()
        self.assertEqual(
            [call("element.click", ref="r1", settle="fast"), call("element.click", ref="r2", settle="fast")],
            action.call_args_list,
        )

        # Case 2: already navigated (target control gone) -> treats as succeeded WITHOUT double-tap.
        device = Device(ui=MagicMock(), platform="android", app_id="a", name="TestSeat1", font=None)
        device._last_tree_nodes = [home_other, btn_before]
        with patch.object(device, "action", side_effect=[err_503]) as action, \
                patch.object(device, "tree", return_value={"nodes": [{"pinned_ref": "s1", "label": "Appearance", "role": "heading"}]}) as tree, \
                patch("ui_driver.time.sleep") as sleep:
            device.click_node(btn_before)
        sleep.assert_called_once_with(1.0)
        tree.assert_called_once()
        self.assertEqual([call("element.click", ref="r1", settle="fast")], action.call_args_list)

        # Case 3: already navigated to another screen that happens to share the same button label ("Continue") -> NO double-tap.
        cont_before = {"pinned_ref": "c1", "label": "Continue", "role": "button", "states": []}
        cont_after = {"pinned_ref": "c2", "label": "Continue", "role": "button", "states": []}
        device = Device(ui=MagicMock(), platform="android", app_id="a", name="TestSeat1", font=None)
        device._last_tree_nodes = [{"label": "Briefing card 1", "role": "text"}, cont_before]
        with patch.object(device, "action", side_effect=[err_503]) as action, \
                patch.object(device, "tree", return_value={"nodes": [{"label": "Briefing card 2", "role": "text"}, cont_after]}), \
                patch("ui_driver.time.sleep"):
            device.click_node(cont_before)
        self.assertEqual([call("element.click", ref="c1", settle="fast")], action.call_args_list)

        # Case 4: iOS or non-503 error -> re-raises immediately without retry.
        for platform, error in (
            ("ios", err_503),
            ("android", ClientError("HTTP 500 (action_outcome_unknown)", status=500, code="action_outcome_unknown")),
            ("android", ClientError("HTTP 503 (driver_not_ready)", status=503, code="driver_not_ready")),
        ):
            with self.subTest(platform=platform, error=str(error)):
                device = Device(ui=MagicMock(), platform=platform, app_id="a", name="TestSeat1", font=None)
                with patch.object(device, "action", side_effect=[error]) as action, \
                        patch.object(device, "tree") as tree, \
                        patch("ui_driver.time.sleep") as sleep, \
                        self.assertRaises(ClientError):
                    device.click_node(btn_before)
                tree.assert_not_called()
                sleep.assert_not_called()
                self.assertEqual(1, action.call_count)

    def test_start_story_uses_scroll_24_for_public_intro_continue_at_200_percent_font(self):
        from social import start_story

        device = MagicMock(spec=Device)
        with patch("social.story_library"), patch("social.disabled"):
            start_story(device, "en")
        device.press.assert_any_call(
            r"Continue|Advance from the public intro to the rules briefing\.", scroll=24
        )

    def test_set_language_and_set_visual_press_bottom_dock_tabs_without_scrolling_home(self):
        from scenarios import GAMES_TAB, SETTINGS, set_language, set_visual

        device = MagicMock(spec=Device)
        device.platform = "android"
        device.tree.return_value = {"nodes": [{"label": "Light", "states": ["selected"]}]}
        set_language(device, "en")
        self.assertEqual(call(SETTINGS, scroll=0), device.press.call_args_list[0])
        device.reset_mock()
        device.tree.return_value = {"nodes": [{"label": "Light", "states": ["selected"]}]}
        set_visual(device, "en", "light", return_to_games=True)
        self.assertEqual(call(SETTINGS, scroll=0), device.press.call_args_list[0])
        self.assertEqual(call(GAMES_TAB, scroll=0), device.press.call_args_list[-1])

    def test_audit_sensitive_ui_allows_whodunit_public_and_covered_labels_but_blocks_codes_and_secrets(self):
        from audit_extras import _nodes_have_sensitive_ui

        # Public & covered Whodunit screens that contain 6-letter uppercase English words
        # ("SCREEN", "REVEAL", "PAUSED") must NOT trigger false-positive room-code skips.
        for nodes in (
            [{"label": "PRIVATE SCREEN"}, {"label": "Pass to Profile Lantern."}, {"label": "Continue"}],
            [{"label": "PUBLIC SCREEN"}, {"label": "ROUND 1 · CLUE"}, {"label": "Begin Discussion"}],
            [{"label": "PUBLIC SCREEN"}, {"label": "Discussion"}, {"label": "PAUSED"}, {"label": "Move On"}],
            [{"label": "THE REVEAL"}, {"label": "YES."}, {"label": "The room has chosen correctly."}],
        ):
            with self.subTest(allowed=nodes):
                self.assertFalse(_nodes_have_sensitive_ui(nodes))

        # Real room codes, invitation chrome, and private role/dossier UI MUST remain blocked.
        for nodes in (
            [{"label": "ABCDEF"}],
            [{"label": "K7M3P9"}],
            [{"label": "PRIVATE SCREEN · K7M3P9"}],
            [{"label": "ROOM CODE"}],
            [{"label": "Room QR code"}],
            [{"label": "parlor://join?c=ABCDEF"}],
            [{"label": "Press and hold the wax seal to reveal your dossier."}],
            [{"label": "YOUR SECRET."}],
            [{"label": "YOUR MOTIVE."}],
            [{"label": "YOUR ALIBI."}],
            [{"label": "Your job"}],
            [{"label": "Hide hand"}],
        ):
            with self.subTest(blocked=nodes):
                self.assertTrue(_nodes_have_sensitive_ui(nodes))

    def test_last_light_table_options_reads_all_windows_and_handles_android_privacy_rehandoff(self):
        from audit_extras import play_last_light_pass_and_play

        device = MagicMock(spec=Device)
        device.platform = "android"
        device.name = "TestSeat1"
        state = {"phase": "show_hand", "dialog_open": False, "turns": 0}

        def find(pattern, enabled=False, exact=False):
            if pattern == "LAST LIGHT STANDING":
                return {"label": "LAST LIGHT STANDING"} if state["phase"] == "finished" else None
            if pattern == "Show hand":
                return {"label": "Show hand"} if state["phase"] == "show_hand" else None
            if pattern == r"Pass the device to .+":
                return {"label": "Pass the device to Casey"} if state["phase"] == "rehandoff" else None
            return None

        def maybe(pattern):
            if pattern == "Table options":
                # Opening the Android Compose Dialog bumps privacyEpoch -> background re-covers.
                state["dialog_open"] = True
                state["phase"] = "rehandoff"
                return True
            return False

        def tree(format="compact", *, limit=450, **options):
            if options.get("scope") == "all" and state["dialog_open"]:
                return {
                    "nodes": [
                        {"label": "Table options", "window_id": 1, "role": "button",
                         "bounds": {"x": 672, "y": 63, "width": 355, "height": 126}},
                        {"label": "Pass the device to Casey", "window_id": 1},
                        {"label": "Table options", "window_id": 2},
                        {"label": "Sound", "window_id": 2},
                        {"label": "Haptics", "window_id": 2},
                        {"label": "Done", "window_id": 2, "role": "button",
                         "bounds": {"x": 100, "y": 1800, "width": 880, "height": 120}},
                    ],
                    "truncated": False,
                }
            return {
                "nodes": [
                    {"label": "Table options", "window_id": 1},
                    {"label": "Pass the device to Casey", "window_id": 1},
                ],
                "truncated": False,
            }

        def action(name, **params):
            if name == "pointer.click" and params.get("y") == 1860:
                state["dialog_open"] = False
            return {}

        def press(pattern, **kwargs):
            if pattern == r"I am .+":
                state["phase"] = "finished"

        device.find.side_effect = find
        device.maybe.side_effect = maybe
        device.tree.side_effect = tree
        device.action.side_effect = action
        device.press.side_effect = press

        report = {"journeys": []}
        with patch("audit_extras.catalog"), patch("audit_extras.save_audit_screenshot") as snap, \
                patch("audit_extras.time.sleep"):
            play_last_light_pass_and_play(device, Path("/tmp/audit"), report)

        # Must click the Dialog's Done button (window_id=2, y=1860), NOT background Table options.
        device.action.assert_any_call("pointer.click", x=540, y=1860, settle="fast")
        # Must wait for Show hand OR Pass the device to .+ after closing the dialog.
        device.wait.assert_any_call(r"Show hand|Pass the device to .+", scroll=4, timeout=15)
        captured_paths = [c.args[2] for c in snap.call_args_list]
        self.assertIn("audit/android/lastlight/lastlight-options-dialog.png", captured_paths)
        self.assertIn("audit/android/lastlight/lastlight-results.png", captured_paths)

    def test_reset_ios_retries_uninstall_skips_when_already_removed_and_retries_install(self):
        import subprocess
        from run import reset_ios

        work = Path("/tmp/parlor-work")
        err = subprocess.CalledProcessError(1, "x86sim")
        # Uninstall fails once, get_app_container confirms app is already gone, install fails once then succeeds.
        with patch("run.time.sleep") as sleep, patch(
            "run.command",
            side_effect=["", err, err, err, ""],
        ) as cmd:
            reset_ios("phone-1", "me.parlor.ios.debug", work)
        sleep.assert_any_call(1.5)
        self.assertEqual(
            [
                call("x86sim", "--phone", "phone-1", "terminate", "me.parlor.ios.debug", timeout=60),
                call("x86sim", "--phone", "phone-1", "uninstall", "me.parlor.ios.debug", timeout=120),
                call("x86sim", "--phone", "phone-1", "get_app_container", "me.parlor.ios.debug", "app", timeout=30),
                call("x86sim", "--phone", "phone-1", "install", str(work / "parlor-extracted" / "Parlor.app"), timeout=300),
                call("x86sim", "--phone", "phone-1", "install", str(work / "parlor-extracted" / "Parlor.app"), timeout=300),
            ],
            cmd.call_args_list,
        )

    def test_scroll_nudge_uses_gentle_band_without_changing_signature(self):
        device = Device(ui=MagicMock(), platform="ios", app_id="a", name="TestSeat1", font=None)
        device._nudge_next_scroll = True
        with patch.object(device, "_viewport", return_value={"width": 400, "height": 1000}), \
                patch.object(device, "action") as action, \
                patch("ui_driver.time.sleep"):
            device.scroll("down")
            device.scroll("down")
        self.assertFalse(device._nudge_next_scroll)
        first = action.call_args_list[0].kwargs
        second = action.call_args_list[1].kwargs
        self.assertEqual((540, 360), (first["y"], first["end_y"]))
        self.assertEqual((560, 220), (second["y"], second["end_y"]))

    def test_ios_field_clear_retries_backend_failed_but_append_does_not(self):
        class ClientError(Exception):
            def __init__(self, code):
                super().__init__(code)
                self.code = code

        device = Device(ui=MagicMock(), platform="ios", app_id="a", name="TestSeat1", font=None)
        with patch.object(device, "wait", return_value={"pinned_ref": "f1"}), \
                patch.object(device, "click_node"), \
                patch.object(device, "action", side_effect=[ClientError("backend_failed"), {}]) as action, \
                patch.object(device, "maybe", return_value=False), \
                patch.object(device, "_dismiss_ios_keyboard"), \
                patch("ui_driver.time.sleep") as sleep:
            device.field("Player 1", "Alex", clear=True)
        self.assertEqual(2, action.call_count)
        sleep.assert_any_call(1.0)

        # Without clear=True, text.insert is non-idempotent and must NOT retry backend_failed.
        device = Device(ui=MagicMock(), platform="ios", app_id="a", name="TestSeat1", font=None)
        with patch.object(device, "wait", return_value={"pinned_ref": "f1"}), \
                patch.object(device, "click_node"), \
                patch.object(device, "action", side_effect=[ClientError("backend_failed")]) as action, \
                patch("ui_driver.time.sleep"), \
                self.assertRaises(ClientError):
            device.field("Player 1", "Alex", clear=False)
        self.assertEqual(1, action.call_count)

    def test_dominoes_rechecks_draw_or_pass_when_no_playable_tile_on_rack_cycle(self):
        from matches import dominoes

        host = MagicMock(spec=Device)
        host.name = "TestSeat1"
        host.platform = "android"
        host._node_bounds.return_value = None
        phase = {"step": 0}

        def tree(*args, **kwargs):
            step = phase["step"]
            if step == 0:
                return {"nodes": [
                    {"label": "Your move"},
                    {"label": "Hide tiles", "pinned_ref": "hide", "role": "button"},
                    {"label": "Tile 6-6, Does not fit this turn", "pinned_ref": "t1", "states": ["disabled"]},
                ]}
            if step == 1:
                return {"nodes": [
                    {"label": "Your move"},
                    {"label": "Hide tiles", "pinned_ref": "hide", "role": "button"},
                    {"label": "Draw one tile", "pinned_ref": "draw", "role": "button"},
                ]}
            return {"nodes": [{"label": "Table champions"}, {"label": "Points · 10"}]}

        def scroll(direction, **kwargs):
            if direction == "down" and phase["step"] == 0:
                phase["step"] = 1

        def click_node(node):
            if node.get("pinned_ref") == "draw":
                phase["step"] = 2

        host.tree.side_effect = tree
        host.scroll.side_effect = scroll
        host.click_node.side_effect = click_node
        host.find.side_effect = lambda pattern, *a, **k: (
            {"label": "Table champions"} if phase["step"] == 2 and "Table champions" in pattern else None
        )
        dominoes([host])
        host.scroll.assert_any_call("down")
        host.click_node.assert_any_call({"label": "Draw one tile", "pinned_ref": "draw", "role": "button"})

    def test_finish_story_retries_continue_until_begin_investigation_appears(self):
        from social import finish_story

        device = MagicMock(spec=Device)
        # Card 3 ("67%") needs one extra Continue tap before Begin the Investigation appears.
        begin_checks = iter([None, None, None, None, {"label": "Begin the Investigation"}])

        def find(pattern, *args, **kwargs):
            if "Begin the Investigation" in pattern:
                return next(begin_checks)
            return None

        device.find.side_effect = find
        device.press.side_effect = lambda pattern, **kwargs: (
            (_ for _ in ()).throw(StopIteration("reached-begin"))
            if "Begin the Investigation" in pattern else None
        )
        with patch("social.time.sleep"), self.assertRaisesRegex(StopIteration, "reached-begin"):
            finish_story(device, "en")
        continue_taps = [c for c in device.press.call_args_list if "next briefing card" in c.args[0]]
        self.assertEqual(4, len(continue_taps))

    def test_mafia_pass_and_play_abstains_day_one_to_guarantee_vote_result_capture(self):
        from audit_extras import play_mafia_pass_and_play
        import matches

        device = MagicMock(spec=Device)
        device.platform = "android"
        device.name = "TestSeat1"
        screens = iter([
            [{"label": "Pass the device to Alex"}, {"label": "I'm Alex · continue", "pinned_ref": "c1", "role": "button"}],
            [{"label": "Day 1 · Dawn"}, {"label": "Continue", "pinned_ref": "d1", "role": "button"}],
            [{"label": "Open vote", "pinned_ref": "ov1", "role": "button"}],
            [{"label": "Pass the device to Blair"}, {"label": "I'm Blair · continue", "pinned_ref": "c2", "role": "button"}],
            [{"label": "Cast your vote"}, {"label": "Alex", "pinned_ref": "p1", "role": "button"},
             {"label": "Abstain", "pinned_ref": "ab1", "role": "button"}],
            [{"label": "Day 1 · Verdict"}, {"label": "Continue", "pinned_ref": "v1", "role": "button"}],
            [{"label": "Choose your target"}, {"label": "Alex", "pinned_ref": "p2", "role": "button"}],
            [{"label": "Cast your vote"}, {"label": "Blair", "pinned_ref": "p3", "role": "button"}],
            [{"label": "Town wins"}],
        ])
        current = {"nodes": []}

        def tree(*args, **kwargs):
            try:
                current["nodes"] = next(screens)
            except StopIteration:
                pass
            return {"nodes": current["nodes"]}

        device.tree.side_effect = tree
        device.find.side_effect = lambda pattern, *a, **k: (
            {"label": "Town wins"}
            if pattern == matches.MAFIA_VERDICT and any(n.get("label") == "Town wins" for n in current["nodes"])
            else None
        )
        report = {"journeys": []}
        with patch("audit_extras.catalog"), patch("audit_extras.save_audit_screenshot") as snap, \
                patch("audit_extras.time.sleep"):
            play_mafia_pass_and_play(device, Path("/tmp/audit"), report)

        pressed = [c.args[0] for c in device.press.call_args_list if c.args]
        self.assertIn(r"^Abstain$", pressed)
        self.assertIn(r"Cast vote|Submit vote", pressed)
        self.assertIn(r"Submit vote|Cast vote", pressed)
        captured_paths = [c.args[2] for c in snap.call_args_list]
        self.assertIn("audit/android/mafia/mafia-vote-result.png", captured_paths)
        self.assertIn("audit/android/mafia/mafia-postgame.png", captured_paths)

    def test_finish_story_taps_visible_move_on_without_scrolling_and_retries_if_swallowed(self):
        from social import finish_story

        device = MagicMock(spec=Device)
        device.maybe.return_value = True
        device.tree.return_value = {
            "nodes": [{"label": "Press and hold the wax seal to reveal your dossier.",
                       "bounds": {"x": 20, "y": 200, "width": 200, "height": 200}}]
        }
        device.wait.return_value = {"label": "The room has chosen correctly."}
        move_taps = {"count": 0}

        def press(pattern, **kwargs):
            if "Move On" in pattern:
                move_taps["count"] += 1

        def find(pattern, enabled=False):
            if "Begin the Investigation" in pattern:
                return {"label": "Begin the Investigation"}
            if "Move On" in pattern:
                # First Move On tap is swallowed (Move On stays visible); second tap transitions.
                if enabled:
                    return {"label": "Move On"}
                return {"label": "Move On"} if move_taps["count"] == 1 else None
            return None

        device.press.side_effect = press
        device.find.side_effect = find
        with patch("social.time.sleep"):
            outcome = finish_story(device, "en")
        self.assertEqual("The investigators win", outcome)
        move_calls = [c for c in device.press.call_args_list if "Move On" in c.args[0]]
        self.assertEqual(5, len(move_calls))
        self.assertTrue(all(c.kwargs.get("scroll") == 0 for c in move_calls))

    def test_ios_fixed_bar_waits_for_scroll_signature_to_settle_before_returning(self):
        ui = MagicMock()
        ui.action.return_value = {"ok": True, "result": {"viewport": {"width": 440, "height": 956}}}
        device = Device(ui, "ios", "me.parlor.ios.debug", "TestSeat1", None)
        # StickyActionBar button stays at y=821 while background ScrollView scrolls and decelerates.
        sticky_1 = {"label": "Continue with The Last Dinner.", "pinned_ref": "r1",
                    "bounds": {"x": 24, "y": 821, "width": 392, "height": 61}}
        sticky_2 = {**sticky_1, "pinned_ref": "r2"}
        sticky_fresh = {**sticky_1, "pinned_ref": "r3"}
        # sig1 (before scroll), sig2 (after scroll -> triggers fixed_bar),
        # sig3 (still decelerating), sig4 == sig3 (settled!).
        sigs = iter([(("top", 100),), (("mid", 40),), (("bounced", 60),), (("bounced", 60),)])
        finds = iter([sticky_1, sticky_1, sticky_2])

        def fake_sig():
            value = next(sigs)
            if value == (("bounced", 60),):
                device._last_tree_nodes = [sticky_fresh]
            return value

        with patch.object(device, "find", side_effect=lambda *a, **k: next(finds)), \
                patch.object(device, "scroll") as scroll, \
                patch.object(device, "_scroll_signature", side_effect=fake_sig), \
                patch("ui_driver.time.sleep") as sleep:
            result = device.wait("Continue with The Last Dinner.", enabled=True, scroll=8, timeout=1)
        self.assertEqual("r3", result["pinned_ref"])
        self.assertEqual(1, scroll.call_count)
        self.assertEqual([call(0.45), call(0.45)], sleep.call_args_list)

    def test_wait_enforces_deadline_inside_scroll_loop(self):
        ui = MagicMock()
        ui.action.return_value = {"ok": True, "result": {"viewport": {"width": 402, "height": 874}}}
        device = Device(ui, "ios", "me.parlor.ios.debug", "TestSeat1", None)
        now = [0.0]

        def fake_sleep(dt):
            now[0] += dt

        def slow_scroll(_direction):
            now[0] += 5.0

        with patch.object(device, "find", return_value=None), \
                patch.object(device, "scroll", side_effect=slow_scroll) as scroll, \
                patch.object(device, "tree", return_value={"nodes": []}), \
                patch("ui_driver.time.monotonic", side_effect=lambda: now[0]), \
                patch("ui_driver.time.sleep", side_effect=fake_sleep):
            with self.assertRaises(AssertionError):
                device.wait("Never Appears", scroll=10, timeout=10)
        # Grace poll consumes 0.4s; two 5s scrolls push monotonic past 10s so the loop aborts well before 30 scrolls.
        self.assertEqual(2, scroll.call_count)

    def test_is_private_text_redacts_arabic_private_keywords(self):
        arabic_private = (
            "ملفك الشخصي السري",
            "الدوافع الحقيقية",
            "الحجج ضدك",
            "كلمتك السرية: بيتزا",
            "إنت الإمبوستر",
            "أنت القاتل",
            "أنت الجاسوس",
            "دورك السري هنا",
            "غمزة سرية",
        )
        for sample in arabic_private:
            with self.subTest(sample=sample):
                self.assertTrue(Device._is_private_text(sample))
                self.assertEqual("[redacted]", Device._safe_label({"label": sample}))
        self.assertFalse(Device._is_private_text("مكتبة الألعاب"))
        self.assertEqual("مكتبة الألعاب", Device._safe_label({"label": "مكتبة الألعاب"}))

    def test_await_profile_retries_mid_write_json_decode_error(self):
        from run import await_profile

        with TemporaryDirectory() as directory:
            work = Path(directory)
            session_dir = work / "ui-session-1"
            session_dir.mkdir()
            profile = session_dir / "connection.json"
            profile.write_text('{"transport": ')
            reads = iter(['{"transport": ', '{"transport": "local"}'])

            def fake_read_text(self_path, *args, **kwargs):
                return next(reads)

            with patch.object(Path, "read_text", fake_read_text), patch("run.time.sleep") as sleep:
                resolved = await_profile(work)
            self.assertEqual(profile, resolved)
            sleep.assert_called_once_with(0.25)

    def test_relaunch_after_font_retries_until_pid_changes_and_library_restores_default_font(self):
        from audit_extras import _relaunch_after_font, audit_whodunit_story_library

        device = MagicMock(spec=Device)
        device.platform = "ios"
        device.app_id = "me.parlor.ios.debug"
        device.name = "TestSeat1"
        # First relaunch keeps PID 42; second relaunch yields PID 99.
        device.tag.side_effect = [42, 42, 99]
        with patch("audit_extras.time.sleep"):
            _relaunch_after_font(device)
        self.assertEqual(2, sum(1 for c in device.action.call_args_list if c.args == ("app.launch",)))

        # If PID never changes across both attempts, fail closed.
        device.reset_mock()
        device.tag.side_effect = [42, 42, 42]
        with patch("audit_extras.time.sleep"), self.assertRaisesRegex(AssertionError, "new app process"):
            _relaunch_after_font(device)

        # audit_whodunit_story_library restores default font in finally even if large-text check fails.
        failing = MagicMock(spec=Device)
        failing.platform = "android"
        failing.font = MagicMock()
        with patch("audit_extras.catalog"), patch("audit_extras.save_audit_screenshot"), \
                patch("audit_extras._return_from_case_picker"), \
                patch("audit_extras._relaunch_after_font", side_effect=RuntimeError("boom")):
            with self.assertRaisesRegex(RuntimeError, "boom"):
                audit_whodunit_story_library(failing, Path("/tmp/audit"), {"journeys": []})
        self.assertEqual([call("large"), call("default")], failing.font.call_args_list)
