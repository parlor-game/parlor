import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import MagicMock, patch

from lobbies import BY_ID, verify_link
from packages import bundle_manifest, digest, verify_package
from plan import MULTIPLAYER, PRESETS, UX, plan
from scenarios import public_nodes, social_hooks, standalone
from ui_driver import actionable, labels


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
            link = bundle / "binary"
            link.symlink_to("Frameworks/binary")
            original = bundle_manifest(bundle)
            link.unlink()
            link.symlink_to("somewhere-else")
            self.assertNotEqual(original, bundle_manifest(bundle))
            link.unlink()
            link.symlink_to("Frameworks/binary")
            native.write_bytes(b"replacement")
            self.assertNotEqual(original, bundle_manifest(bundle))


class JourneyTest(unittest.TestCase):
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


class HostedPlanTest(unittest.TestCase):
    def test_local_matrix_contains_two_disposable_hosted_jobs(self):
        rows = plan(UX, "all", "both")
        self.assertEqual([("ubuntu-24.04", "android"), ("macos-15", "ios")],
                         [(row["runner"], row["target"]) for row in rows])
        self.assertTrue(all(not row["distributed"] and row["seat"] == 1 for row in rows))

    def test_preset_uses_two_isolated_three_seat_rosters(self):
        rows = plan(PRESETS, "mafia", "android")
        self.assertEqual(6, len(rows))
        for host in ("android", "ios"):
            roster = [row for row in rows if row["host"] == host]
            self.assertEqual([1, 2, 3], [row["seat"] for row in roster])
            self.assertEqual(host, roster[0]["target"])
            self.assertEqual(1, sum(row["target"] == "ios" for row in roster))
            self.assertTrue(all(json.loads(row["games"]) == ["ghamza", "word-impostor"] for row in roster))

    def test_whodunit_and_all_reuse_a_six_seat_roster_in_each_direction(self):
        for game in ("all", "whodunit"):
            rows = plan(MULTIPLAYER, game, "both")
            self.assertEqual(12, len(rows))
            for host in ("android", "ios"):
                roster = [row for row in rows if row["host"] == host]
                self.assertEqual([1, 2, 3, 4, 5, 6], [row["seat"] for row in roster])
                self.assertEqual(host, roster[0]["target"])
                self.assertNotEqual(host, roster[1]["target"])
                self.assertEqual(list(BY_ID) if game == "all" else [game], json.loads(roster[0]["games"]))

    def test_filters_game_and_direction_without_starting_idle_jobs(self):
        rows = plan(MULTIPLAYER, "egyptian-dominoes", "ios")
        self.assertEqual(4, len(rows))
        self.assertTrue(all(row["host"] == "ios" for row in rows))
        self.assertEqual(["ios", "android", "android", "android"], [row["target"] for row in rows])

    def test_invalid_inputs_fail_before_writing_a_matrix(self):
        for args in (("reset", "all", "both"), (UX, "'; exit 1", "both"), (PRESETS, "all", "macos")):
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



class FeatureHookTest(unittest.TestCase):
    def test_registered_hook_reports_pass_only_after_assertions(self):
        device = MagicMock()
        adapter = MagicMock()
        results = social_hooks(device, {353: adapter})
        device.ready.assert_called_once_with()
        adapter.assert_called_once_with(device)
        self.assertEqual({352: "pending-feature-adapter", 353: "passed", 354: "pending-feature-adapter"},
                         {result["issue"]: result["status"] for result in results})

    def test_failed_hook_propagates_to_the_suite(self):
        device = MagicMock()
        adapter = MagicMock(side_effect=AssertionError("Feature assertion failed"))
        with self.assertRaises(AssertionError):
            social_hooks(device, {354: adapter})
