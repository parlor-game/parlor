import hashlib
import json
import os
from pathlib import Path
import struct
import subprocess
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import MagicMock, call, patch

from plan import VISUAL, plan
from viewports import IOS, android_configure, android_reset, ios_cleanup, ios_create
from visual_review import (SCREEN_NAMES, VARIANTS, capture_screen, capture_variant, lobby_view, validate_screen,
                           visual_review)

SE3 = "iPhone SE (3rd generation)"
E16 = "iPhone 16e"
MAX17 = "iPhone 17 Pro Max"
ENV = {"GITHUB_RUN_ID": "101", "GITHUB_RUN_ATTEMPT": "2", "IOS_RUNTIME_BUILD": "24B8117"}


def refused(*args, **kwargs):
    raise subprocess.CalledProcessError(1, "x86sim")


class ViewportPlanTest(unittest.TestCase):
    def test_visual_runs_both_viewports_on_both_hosts_without_lan(self):
        rows = plan(VISUAL, "mafia", "android")
        self.assertEqual([
            ("android", "ubuntu-24.04", "small"), ("android", "ubuntu-24.04", "large"),
            ("ios", "ubuntu-24.04", "small"), ("ios", "ubuntu-24.04", "large"),
        ], [(row["target"], row["runner"], row["viewport"]) for row in rows])
        for row in rows:
            self.assertFalse(row["distributed"])
            self.assertEqual((row["host"], row["seat"], row["games"], row["layout"]),
                             (row["target"], 1, "[]", "[]"))

    def test_matrix_entry_point_exports_four_unique_rows(self):
        with TemporaryDirectory() as directory:
            output = Path(directory) / "output"
            with patch.dict(os.environ, {"SUITE": VISUAL, "GAME": "all", "HOST_PLATFORM": "android",
                                         "GITHUB_OUTPUT": str(output)}):
                subprocess.run(["python3", "-B", str(Path(__file__).with_name("plan.py"))], check=True)
            self.assertEqual({"include": plan(VISUAL, "all", "android")},
                             json.loads(output.read_text().removeprefix("matrix=")))


class AndroidViewportTest(unittest.TestCase):
    def test_both_profiles_require_exact_override_readback(self):
        for viewport, size, density, dp in (("small", "750x1334", 320, [375, 667]),
                                            ("large", "1080x2400", 420, [411.43, 914.29])):
            with self.subTest(viewport=viewport), TemporaryDirectory() as directory:
                output = Path(directory)
                with patch("viewports.android_wm", side_effect=[
                    "", "", f"Physical size: 1080x2280\nOverride size: {size}",
                    f"Physical density: 440\nOverride density: {density}",
                ]) as wm:
                    android_configure("emulator-5554", viewport, output)
                self.assertEqual(wm.call_args_list, [
                    call("emulator-5554", "size", size), call("emulator-5554", "density", str(density)),
                    call("emulator-5554", "size"), call("emulator-5554", "density"),
                ])
                receipt = json.loads((output / "viewport.json").read_text())
                self.assertEqual(receipt["dp"], dp)
                self.assertEqual(receipt["density_dpi"], density)
                self.assertEqual(receipt["pixels"], [int(value) for value in size.split("x")])

    def test_partial_setup_failure_rolls_back_both_overrides(self):
        for failure in (OSError("density failed"), ""):
            with self.subTest(failure=failure), TemporaryDirectory() as directory:
                output = Path(directory)
                responses = ["", failure]
                if failure == "":
                    responses.append("Physical size: 1080x2280\nOverride size: 900x900")
                responses += ["", "Physical size: 1080x2280", "", "Physical density: 440"]
                with patch("viewports.android_wm", side_effect=responses) as wm:
                    with self.assertRaises((OSError, RuntimeError)):
                        android_configure("emulator-5554", "small", output)
                self.assertEqual(wm.call_args_list[-4:], [
                    call("emulator-5554", "size", "reset"), call("emulator-5554", "size"),
                    call("emulator-5554", "density", "reset"), call("emulator-5554", "density"),
                ])
                self.assertTrue(json.loads((output / "cleanup.json").read_text())["restored"])
                self.assertFalse((output / "viewport.json").exists())

    def test_cleanup_still_resets_density_after_size_reset_fails(self):
        with TemporaryDirectory() as directory:
            output = Path(directory)
            with patch("viewports.android_wm", side_effect=[
                subprocess.TimeoutExpired("adb", 15), "", "Physical density: 440",
            ]) as wm:
                with self.assertRaisesRegex(RuntimeError, "reset did not pass"):
                    android_reset("emulator-5554", output)
            wm.assert_any_call("emulator-5554", "density", "reset")
            self.assertEqual(json.loads((output / "cleanup.json").read_text()),
                             {"platform": "android", "restored": False, "size": False, "density": True})

    def test_cleanup_rejects_a_surviving_override(self):
        with TemporaryDirectory() as directory, patch("viewports.android_wm", side_effect=[
            "", "Physical size: 1080x2280", "", "Physical density: 440\nOverride density: 320",
        ]):
            with self.assertRaisesRegex(RuntimeError, "reset did not pass"):
                android_reset("emulator-5554", Path(directory))

    def test_device_cleanup_retires_emulator_even_when_viewport_reset_fails(self):
        with TemporaryDirectory() as directory:
            work = Path(directory)
            (work / "parlor-devices").write_text("emulator-5554\n")
            adb = work / "adb"
            adb.write_text("""#!/bin/bash
printf '%s\n' "$*" >> "$RUNNER_TEMP/commands"
[[ "$3" == emu || "$5" == density ]]
""")
            adb.chmod(0o700)
            timeout = work / "timeout"
            timeout.write_text('#!/bin/bash\nshift\nexec "$@"\n')
            timeout.chmod(0o700)
            env = {**os.environ, "TARGET": "android", "DISTRIBUTED": "false", "LAB_VIEWPORT": "small",
                   "RUNNER_TEMP": directory, "PATH": f"{directory}:{os.environ['PATH']}"}
            cleanup = subprocess.run(["bash", str(Path(__file__).with_name("device.sh")), "cleanup"],
                                     env=env, capture_output=True, text=True, check=False)
            self.assertNotEqual(0, cleanup.returncode)
            self.assertEqual([
                "-s emulator-5554 shell wm size reset",
                "-s emulator-5554 shell wm density reset",
                "-s emulator-5554 shell wm density",
                "-s emulator-5554 emu kill",
            ], (work / "commands").read_text().splitlines())


    def test_device_cleanup_copies_emulator_tail_log_to_public_proof(self):
        with TemporaryDirectory() as directory:
            work = Path(directory)
            (work / "parlor-devices").write_text("emulator-5554\n")
            (work / "parlor-proof" / "public").mkdir(parents=True)
            lines = [f"emu line {i}" for i in range(400)]
            (work / "parlor-emulator.log").write_text("\n".join(lines) + "\n")
            adb = work / "adb"
            adb.write_text("#!/bin/bash\nexit 0\n")
            adb.chmod(0o700)
            timeout = work / "timeout"
            timeout.write_text('#!/bin/bash\nshift\nexec "$@"\n')
            timeout.chmod(0o700)
            env = {**os.environ, "TARGET": "android", "DISTRIBUTED": "false", "LAB_VIEWPORT": "",
                   "RUNNER_TEMP": directory, "PATH": f"{directory}:{os.environ['PATH']}"}
            cleanup = subprocess.run(["bash", str(Path(__file__).with_name("device.sh")), "cleanup"],
                                     env=env, capture_output=True, text=True, check=False)
            self.assertEqual(0, cleanup.returncode)
            tail_log = work / "parlor-proof" / "public" / "android-emulator-tail.log"
            self.assertTrue(tail_log.is_file())
            self.assertEqual(lines[-300:], tail_log.read_text().splitlines())

    def test_device_script_uses_lavapipe_and_full_cold_boot_stabilization(self):
        script = Path(__file__).with_name("device.sh").read_text()
        for expected in (
            '"$sdk/sdkmanager" emulator platform-tools "$image"',
            "--device pixel_4",
            '"hw.ramSize": "3072"',
            '"vm.heapSize": "512"',
            '"disk.dataPartition.size": "4096M"',
            '"hw.gpu.enabled": "yes"',
            '"hw.gpu.mode": "lavapipe"',
            '"hw.keyboard": "yes"',
            '"hw.audioInput": "no"',
            '"hw.audioOutput": "no"',
            '"hw.camera.back": "none"',
            '"hw.camera.front": "none"',
            "-gpu lavapipe -memory 3072 -cores 2 -no-snapshot -no-snapshot-save -wipe-data",
            "-no-window -no-audio -no-boot-anim -no-metrics -feature -WiFiPacketStream -delay-adb",
            "init.svc.bootanim",
            "pm path android",
            'patched.replace("-gpu swiftshader_indirect", "-gpu lavapipe")',
            "android-emulator-tail.log",
        ):
            self.assertIn(expected, script)


class SimulatorViewportTest(unittest.TestCase):
    def test_ranked_profiles_keep_the_smallest_and_largest_phones_first(self):
        self.assertEqual((SE3, 375, 667, 2), IOS["small"][0])
        self.assertEqual((MAX17, 440, 956, 3), IOS["large"][0])

    def test_create_claims_before_x86sim_and_falls_back_past_refused_models(self):
        name = "pv-small-101-2"
        with TemporaryDirectory() as directory:
            work = Path(directory)
            calls = []

            def run(*args, **kwargs):
                calls.append(args)
                if args[:2] == ("device", "create"):
                    self.assertEqual({"name": name, "runtime": "24B8117"},
                                     json.loads((work / "parlor-visual-simulator.json").read_text()))
                    self.assertEqual(name, (work / "parlor-devices").read_text().strip())
                    if args[3] != E16:
                        raise subprocess.CalledProcessError(1, "x86sim")
                    self.assertEqual(("--ios", "24B8117", name), args[4:])
                    created.append(name)
                    return ""
                self.assertEqual(("device", "path", name), args)
                if not created:
                    raise subprocess.CalledProcessError(1, "x86sim")
                return f"/mnt/x86sim/var/device-a64-{name}"

            created = []
            with patch.dict(os.environ, ENV), patch("viewports.x86sim", side_effect=run):
                ios_create("small", work, work)
            receipt = json.loads((work / "viewport.json").read_text())
            self.assertEqual((E16, [390, 844], [1170, 2532], name),
                             (receipt["model"], receipt["points"], receipt["pixels"], receipt["device"]))
            models = [call_args[3] for call_args in calls if call_args[:2] == ("device", "create")]
            self.assertEqual([entry[0] for entry in IOS["small"]][:models.index(E16) + 1], models)

    def test_create_fails_when_no_model_is_accepted_or_a_refusal_leaves_a_phone(self):
        with TemporaryDirectory() as directory:
            work = Path(directory)
            with patch.dict(os.environ, ENV), patch("viewports.x86sim", side_effect=refused):
                with self.assertRaisesRegex(RuntimeError, "No supported large iPhone"):
                    ios_create("large", work, work)
            self.assertFalse((work / "viewport.json").exists())

            def partial(*args, **kwargs):
                if args[:2] == ("device", "create"):
                    raise subprocess.CalledProcessError(1, "x86sim")
                return "/mnt/x86sim/var/device-a64-partial"

            with patch.dict(os.environ, ENV), patch("viewports.x86sim", side_effect=partial):
                with self.assertRaisesRegex(RuntimeError, "partial phone"):
                    ios_create("large", work, work)

    def test_cleanup_deletes_the_claimed_phone_and_requires_its_absence(self):
        with TemporaryDirectory() as directory:
            work = Path(directory)
            (work / "parlor-visual-simulator.json").write_text(json.dumps({"name": "owned", "runtime": "24B8117"}))
            with patch("viewports.x86sim", side_effect=["", subprocess.CalledProcessError(1, "x86sim")]) as tool:
                ios_cleanup(work, work)
            self.assertEqual([call("device", "delete", "owned", "--stop", timeout=120),
                              call("device", "path", "owned", timeout=30)], tool.call_args_list)
            self.assertEqual({"platform": "ios", "deleted": True, "devices": [{"device": "owned", "delete": "passed"}]},
                             json.loads((work / "cleanup.json").read_text()))

    def test_cleanup_fails_when_delete_fails_even_if_the_phone_is_gone(self):
        # darwinkit v1.0.1 fixed ios-linux/darwinkit#2: delete --stop removes the overlay work folder and exits 0,
        # so an exit 3 with the phone gone is no longer cleaned up locally.
        with TemporaryDirectory() as directory:
            work = Path(directory)
            (work / "parlor-visual-simulator.json").write_text(json.dumps({"name": "owned", "runtime": "24B8117"}))
            gone = subprocess.CalledProcessError(2, "x86sim")
            with patch("viewports.time.sleep"), patch("viewports.x86sim", side_effect=[
                    subprocess.CalledProcessError(3, "x86sim"), subprocess.CalledProcessError(3, "x86sim"), gone]):
                with self.assertRaisesRegex(RuntimeError, "delete --stop failed"):
                    ios_cleanup(work, work)
            self.assertEqual({"platform": "ios", "deleted": True, "devices": [{"device": "owned", "delete": "failed"}]},
                             json.loads((work / "cleanup.json").read_text()))
            with patch("viewports.time.sleep"), \
                    patch("viewports.x86sim", side_effect=[subprocess.CalledProcessError(3, "x86sim"),
                                                           subprocess.CalledProcessError(3, "x86sim"), "/still/here"]):
                with self.assertRaisesRegex(RuntimeError, "still present"):
                    ios_cleanup(work, work)

    def test_cleanup_retries_delete_and_reports_a_surviving_phone(self):
        with TemporaryDirectory() as directory:
            work = Path(directory)
            (work / "parlor-visual-simulator.json").write_text(json.dumps({"name": "owned", "runtime": "24B8117"}))
            failure = subprocess.CalledProcessError(1, "x86sim")
            with patch("viewports.time.sleep"), \
                    patch("viewports.x86sim", side_effect=[failure, failure, "/still/here"]) as tool:
                with self.assertRaisesRegex(RuntimeError, "still present"):
                    ios_cleanup(work, work)
            self.assertEqual([call("device", "delete", "owned", "--stop", timeout=120)] * 2,
                             tool.call_args_list[:2])
            self.assertFalse(json.loads((work / "cleanup.json").read_text())["deleted"])

    def test_cleanup_without_a_claim_has_nothing_to_retire(self):
        with TemporaryDirectory() as directory:
            work = Path(directory)
            with patch("viewports.x86sim") as tool:
                ios_cleanup(work, work)
            tool.assert_not_called()
            self.assertTrue(json.loads((work / "cleanup.json").read_text())["deleted"])


class VisualEvidenceTest(unittest.TestCase):
    def test_variant_visits_all_screens_in_both_languages(self):
        for language in ("en", "ar"):
            with self.subTest(language=language), patch("visual_review.set_visual") as set_visual, \
                    patch("visual_review.public_nodes"), patch("visual_review.lobby_view", return_value="ABCDEF"), \
                    patch("visual_review.wait_network"), patch("visual_review.start_story") as start_story, \
                    patch("visual_review.finish_story") as finish_story:
                device, capture = MagicMock(), MagicMock()
                settings = ("تُطبّق التغييرات فورًا وتبقى على هذا الجهاز." if language == "ar"
                            else "Changes apply immediately and stay on this device.")
                appearance = "المظهر" if language == "ar" else "Appearance"
                device.tree.return_value = {"nodes": [{"label": settings}, {"label": appearance}]}
                capture_variant(device, language, "dark", capture)
                self.assertEqual(SCREEN_NAMES, tuple(event.args[0] for event in capture.call_args_list))
                set_visual.assert_called_once_with(device, language, "dark", return_to_games=False)
                start_story.assert_called_once_with(device, language)
                finish_story.assert_called_once_with(device, language)
                self.assertEqual("ملخص مباراة من القاتل" if language == "ar" else "Whodunit match highlights",
                                 capture.call_args.args[1])
                self.assertEqual(r"المظهر|تقليل الحركة" if language == "ar" else r"Appearance|Reduce motion",
                                 capture.call_args_list[0].args[1])
                self.assertIn("العب كضيف" if language == "ar" else "Play as a guest",
                              capture.call_args_list[2].args[1])
                self.assertEqual("profile-editing", capture.call_args_list[3].args[0])
                self.assertEqual("name-input", capture.call_args_list[10].args[0])
                self.assertEqual("party-entry", capture.call_args_list[13].args[0])
                self.assertEqual("party-playlist-editor", capture.call_args_list[15].args[0])
                for index in (12, 14):
                    self.assertEqual({"code": "ABCDEF"}, capture.call_args_list[index].kwargs)

    def test_visual_matrix_writes_136_verified_pngs_and_manifest_per_job(self):
        device = MagicMock(platform="android")
        device.font.side_effect = lambda scale: "1.0" if scale == "default" else "2.0"
        reset = MagicMock()
        report = {"captures": []}
        png = b"\x89PNG\r\n\x1a\n\x00\x00\x00\x0dIHDR" + struct.pack(">II", 750, 1334) + bytes(9)
        device.ui.screenshot.return_value = {"png": png, "stable": True, "snapshot_id": "native"}
        device.tree.return_value = {"nodes": [{"label": "Expected screen"}]}
        viewport = {"platform": "android", "viewport": "small", "pixels": [750, 1334]}

        def capture_variant(device, language, theme, capture):
            for screen in SCREEN_NAMES:
                capture(screen, "Expected screen")

        with TemporaryDirectory() as directory, patch("visual_review.capture_variant", side_effect=capture_variant):
            visual_review(device, reset, Path(directory), viewport, {"installed": "verified"}, report)
            manifest = json.loads((Path(directory) / "manifest.json").read_text())
            self.assertEqual("passed", manifest["status"])
            self.assertEqual({"installed": "verified"}, manifest["installed"])
            self.assertEqual(136, len(manifest["captures"]))
            self.assertEqual(8, reset.call_count)
            self.assertEqual([call(scale) for _, _, scale in VARIANTS], device.font.call_args_list)
            self.assertEqual(set(report["captures"]), {
                file.relative_to(directory).as_posix() for file in Path(directory).rglob("*.png")})
            for entry in manifest["captures"]:
                self.assertEqual(entry["path"],
                                 f"android/small/{entry['locale']}-{entry['theme']}-{entry['scale']}/{entry['screen']}.png")
                self.assertEqual(hashlib.sha256(png).hexdigest(), entry["sha256"])
                self.assertEqual(png, (Path(directory) / entry["path"]).read_bytes())

    def test_incomplete_matrix_writes_failed_manifest(self):
        device = MagicMock(platform="ios")
        device.font.return_value = "large"
        with TemporaryDirectory() as directory, patch("visual_review.capture_variant"):
            output = Path(directory)
            with self.assertRaisesRegex(AssertionError, "Incomplete visual review"):
                visual_review(device, MagicMock(), output, {"platform": "ios", "viewport": "large"},
                              {}, {"captures": []})
            self.assertEqual("failed", json.loads((output / "manifest.json").read_text())["status"])

    def test_wrong_viewport_or_unstable_or_private_capture_writes_no_png(self):
        marker = {"label": "Expected screen"}
        png = b"\x89PNG\r\n\x1a\n\x00\x00\x00\x0dIHDR" + struct.pack(">II", 750, 1334) + bytes(9)
        for stable, nodes, pixels in (
            (False, [marker], [750, 1334]),
            (True, [marker, {"label": "ABCDEF"}], [750, 1334]),
            (True, [marker], [1080, 2400]),
        ):
            with self.subTest(stable=stable, nodes=nodes, pixels=pixels), TemporaryDirectory() as directory:
                destination = Path(directory) / "screen.png"
                device = MagicMock()
                device.tree.side_effect = [{"nodes": [marker]}, {"nodes": nodes}]
                device.ui.screenshot.return_value = {"png": png, "stable": stable, "snapshot_id": "native"}
                with self.assertRaises(AssertionError):
                    capture_screen(device, destination, "Expected screen", pixels)
                self.assertFalse(destination.exists())

    def test_lobby_scrolls_past_real_code_without_exporting_it(self):
        marker = {"label": "Make a playlist"}
        code = {"label": "ABCDEF"}
        device = MagicMock()
        device.tree.side_effect = [{"nodes": nodes} for nodes in ([code], [code, marker], [marker])]
        self.assertEqual("ABCDEF", lobby_view(device, "Make a playlist"))
        device.scroll.assert_called_once_with("down")
        device.ui.screenshot.assert_not_called()

    def test_share_card_rejects_story_players_and_private_material(self):
        heading = "ملخص مباراة من القاتل"
        for label in ("Avery Finch", "Your dossier", "الدوافع", "parlor://join"):
            with self.subTest(label=label), self.assertRaises(AssertionError):
                validate_screen([{"label": heading}, {"label": label}], heading, results=True)

    def test_settings_capture_rejects_home_catalog_and_requires_settings_marker(self):
        with self.assertRaises(AssertionError):
            validate_screen([{"label": "Game library"}, {"label": "Party room"}], r"Appearance|Reduce motion")
        with self.assertRaises(AssertionError):
            validate_screen(
                [{"label": "Appearance"}, {"label": "Party room"}],
                r"Appearance|Reduce motion",
                forbidden="Party room",
            )
        validate_screen([{"label": "APPEARANCE"}, {"label": "Reduce motion"}], r"Appearance|Reduce motion",
                        forbidden="Party room")
        validate_screen([{"label": "المظهر"}], r"المظهر|تقليل الحركة", forbidden="غرفة جماعية")

    def test_ios_settings_capture_nudges_top_scroll_when_controls_fit_without_scrolling(self):
        with patch("visual_review.set_visual"), patch("visual_review.public_nodes"), \
                patch("visual_review.lobby_view", return_value="ABCDEF"), \
                patch("visual_review.wait_network"), patch("visual_review.start_story"), \
                patch("visual_review.finish_story"), patch("visual_review.time.sleep") as sleep:
            device, capture = MagicMock(platform="ios"), MagicMock()
            device.tree.return_value = {"nodes": [
                {"label": "Changes apply immediately and stay on this device."},
                {"label": "Appearance"},
            ]}
            capture_variant(device, "en", "light", capture)
        device.scroll.assert_any_call("up")
        sleep.assert_any_call(0.8)
        self.assertEqual("settings", capture.call_args_list[0].args[0])
        self.assertIn("forbidden", capture.call_args_list[0].kwargs)

    def test_tall_viewport_party_night_uses_game_rules_subpage_distinct_from_playlist_editor(self):
        # Host lobby succeeds, Party lobby fails to isolate room code on tall 956pt viewport.
        lobby_results = ["ABCDEF", AssertionError("invitation stayed visible")]
        with patch("visual_review.set_visual"), patch("visual_review.public_nodes"), \
                patch("visual_review.lobby_view", side_effect=lobby_results), \
                patch("visual_review.wait_network"), patch("visual_review.start_story"), \
                patch("visual_review.finish_story"), patch("visual_review.time.sleep"):
            device, capture = MagicMock(), MagicMock()
            screen = {"name": "settings"}

            def press(pattern, **kwargs):
                if pattern == "View game rules":
                    screen["name"] = "rules"
                elif pattern == "Back to party":
                    screen["name"] = "party-lobby"
                elif pattern == "Make a playlist|Edit playlist":
                    screen["name"] = "playlist"

            def tree(*args, **kwargs):
                if screen["name"] == "rules":
                    return {"nodes": [{"label": "Whodunit"}, {"label": "Back to party"}]}
                if screen["name"] == "playlist":
                    return {"nodes": [{"label": "Make a playlist"},
                                      {"label": "Add games in the order you want to play them."}]}
                return {"nodes": [{"label": "Changes apply immediately and stay on this device."},
                                  {"label": "Appearance"}]}

            device.press.side_effect = press
            device.tree.side_effect = tree
            capture_variant(device, "en", "light", capture)

        pressed = [c.args[0] for c in device.press.call_args_list if c.args]
        self.assertIn("View game rules", pressed)
        self.assertIn("Make a playlist|Edit playlist", pressed)
        self.assertLess(pressed.index("View game rules"), pressed.index("Make a playlist|Edit playlist"))
        party_night_call = next(c for c in capture.call_args_list if c.args[0] == "party-night")
        playlist_call = next(c for c in capture.call_args_list if c.args[0] == "party-playlist-editor")
        self.assertEqual("Back to party", party_night_call.args[1])
        self.assertIn("Add games in the order", playlist_call.args[1])

    def test_leave_party_retries_in_place_without_scroll_when_first_tap_is_swallowed(self):
        with patch("visual_review.set_visual"), patch("visual_review.public_nodes"), \
                patch("visual_review.lobby_view", return_value="ABCDEF"), \
                patch("visual_review.wait_network"), patch("visual_review.start_story"), \
                patch("visual_review.finish_story"), patch("visual_review.time.sleep"):
            device, capture = MagicMock(), MagicMock()
            device.tree.return_value = {"nodes": [
                {"label": "Changes apply immediately and stay on this device."},
                {"label": "Appearance"},
            ]}
            confirm_attempts = {"count": 0}

            def wait(pattern, **kwargs):
                if pattern == r"Leave this party\?":
                    confirm_attempts["count"] += 1
                    if confirm_attempts["count"] == 1:
                        raise AssertionError("Leave confirmation not shown after first tap")
                return {"label": pattern}

            device.wait.side_effect = wait
            device.find.return_value = {"label": "Leave party", "pinned_ref": "leave-btn"}
            capture_variant(device, "en", "light", capture)

        self.assertEqual(2, confirm_attempts["count"])
        leave_presses = [c for c in device.press.call_args_list if c.args and c.args[0] == "Leave party"]
        self.assertEqual([call("Leave party", scroll=12), call("Leave party", scroll=0), call("Leave party", scroll=4)],
                         leave_presses)

    def test_party_night_waits_for_lobby_ready_and_playlist_editor_detects_top_prompt_without_double_tap(self):
        with patch("visual_review.set_visual"), patch("visual_review.public_nodes"), \
                patch("visual_review.lobby_view", return_value="ABCDEF"), \
                patch("visual_review.wait_network") as wait_net, \
                patch("visual_review.start_story"), patch("visual_review.finish_story"), \
                patch("visual_review.time.sleep"):
            device, capture = MagicMock(), MagicMock()
            editor_opened = {"value": False}

            def press(pattern, **kwargs):
                if pattern == "Make a playlist|Edit playlist":
                    editor_opened["value"] = True

            def tree(*args, **kwargs):
                if editor_opened["value"]:
                    # At 200% font scale on iOS small, "Back to party" sits below the fold while
                    # the top prompt is visible immediately after tapping "Make a playlist".
                    return {"nodes": [{"label": "Make a playlist"},
                                      {"label": "Add games in the order you want to play them."}]}
                return {"nodes": [{"label": "Changes apply immediately and stay on this device."},
                                  {"label": "Appearance"}]}

            device.press.side_effect = press
            device.tree.side_effect = tree
            capture_variant(device, "en", "light", capture)

        editor_taps = [c for c in device.press.call_args_list if c.args and c.args[0] == "Make a playlist|Edit playlist"]
        self.assertEqual(1, len(editor_taps))
        self.assertIn(call("Back to party", scroll=12), device.press.call_args_list)
        party_waits = [c.args[1] for c in wait_net.call_args_list if "Invite players" in c.args[1]]
        self.assertEqual(1, len(party_waits))
        self.assertIn("ROOM CODE", party_waits[0])
        self.assertIn("Make a playlist", party_waits[0])

    def test_lobby_view_settles_ios_rubber_band_overscroll_before_returning(self):
        marker = {"label": "5 rounds"}
        code = {"label": "ABCDEF"}
        device = MagicMock(platform="ios")
        # 1st read: finds room code; 2nd read: marker visible without code;
        # 3rd read (post-settle): invitation bounced back into view;
        # 4th read (after extra scroll): marker visible without code;
        # 5th read (post-settle): stays isolated cleanly.
        device.tree.side_effect = [
            {"nodes": [code]},
            {"nodes": [marker]},
            {"nodes": [code, marker]},
            {"nodes": [marker]},
            {"nodes": [marker]},
        ]
        with patch("visual_review.time.sleep") as sleep:
            self.assertEqual("ABCDEF", lobby_view(device, r"5 rounds|Start in three steps"))
        self.assertEqual([call(0.65), call(0.65)], sleep.call_args_list)
        device.scroll.assert_called_once_with("down")

    def test_tall_viewport_host_lobby_expands_full_rules_to_isolate_invitation(self):
        # First host lobby_view fails (Arabic 956pt viewport too short when collapsed);
        # expanding "القواعد كاملة" lets the second host lobby_view isolate the room code.
        lobby_results = [AssertionError("invitation stayed visible"), "ABCDEF", "GHIJKL"]
        with patch("visual_review.set_visual"), patch("visual_review.public_nodes"), \
                patch("visual_review.lobby_view", side_effect=lobby_results), \
                patch("visual_review.wait_network"), patch("visual_review.start_story"), \
                patch("visual_review.finish_story"), patch("visual_review.time.sleep"):
            device, capture = MagicMock(), MagicMock()
            device.tree.return_value = {"nodes": [{"label": "تُطبَّق التغييرات فورًا وتبقى على هذا الجهاز."},
                                                  {"label": "المظهر"}]}
            capture_variant(device, "ar", "light", capture)
        device.press.assert_any_call("القواعد كاملة", scroll=6)
        host_call = next(c for c in capture.call_args_list if c.args[0] == "host-lobby")
        self.assertEqual("ABCDEF", host_call.kwargs["code"])
        self.assertIn("اخفي التفاصيل", host_call.args[1])
