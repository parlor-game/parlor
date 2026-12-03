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
from viewports import android_configure, android_reset, ios_cleanup, ios_create, select_iphone
from visual_review import (SCREEN_NAMES, VARIANTS, capture_screen, capture_variant, lobby_view, validate_screen,
                           visual_review)

SE3 = "iPhone SE (3rd generation)"
MINI = "iPhone 13 mini"
E16 = "iPhone 16e"
MAX17 = "iPhone 17 Pro Max"
MAX16 = "iPhone 16 Pro Max"
UDID = "D682F91E-8C3D-4DA6-891F-9DE23765B5ED"
OTHER = "C5AD16B3-421B-400E-96EF-CA41956D8EF2"


def iphone(name):
    return {"name": name, "identifier": "com.apple.CoreSimulator.SimDeviceType."
            + name.replace(" ", "-").replace("(", "").replace(")", "")}


def runtime(version, *names, available=True):
    return {"version": version, "identifier": "com.apple.CoreSimulator.SimRuntime.iOS-" + version.replace(".", "-"),
            "isAvailable": available, "supportedDeviceTypes": [iphone(name) for name in names]}


class ViewportPlanTest(unittest.TestCase):
    def test_visual_runs_both_viewports_on_both_hosts_without_lan(self):
        rows = plan(VISUAL, "mafia", "android")
        self.assertEqual([
            ("android", "ubuntu-24.04", "small"), ("android", "ubuntu-24.04", "large"),
            ("ios", "macos-15", "small"), ("ios", "macos-15", "large"),
        ], [(row["target"], row["runner"], row["viewport"]) for row in rows])
        for row in rows:
            self.assertFalse(row["distributed"])
            self.assertEqual((row["host"], row["seat"], row["games"], row["layout"]),
                             (row["target"], 1, "[]", "[]"))

    def test_matrix_entry_point_exports_four_unique_rows(self):
        with TemporaryDirectory() as directory:
            output = Path(directory) / "output"
            with patch.dict(os.environ, {"SUITE": VISUAL, "GAME": "all", "HOST_PLATFORM": "both",
                                         "GITHUB_OUTPUT": str(output)}):
                subprocess.run(["python3", "-B", str(Path(__file__).with_name("plan.py"))], check=True)
            self.assertEqual({"include": plan(VISUAL, "all", "both")},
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


class SimulatorViewportTest(unittest.TestCase):
    def test_runtime_intersection_selects_the_smallest_and_largest_supported_phones(self):
        types = [iphone(name) for name in (MAX16, E16, MINI, MAX17, SE3)]
        supported = [runtime("26.3", MAX17, SE3, available=False),
                     runtime("26.2", MAX16, E16, MINI),
                     runtime("18.5", MAX17, SE3)]
        self.assertEqual("iPhone 13 mini", select_iphone(types, supported, "small")["model"])
        self.assertEqual([1320, 2868], select_iphone(types, supported, "large")["pixels"])
        supported[0]["isAvailable"] = True
        self.assertEqual([375, 667], select_iphone(types, supported, "small")["points"])
        self.assertEqual(MAX17, select_iphone(types, supported, "large")["model"])

    def test_compact_falls_back_to_16e_and_missing_large_fails(self):
        types = [iphone(E16), iphone(SE3)]
        runtimes = [runtime("26.2", E16, MAX17)]
        self.assertEqual(E16, select_iphone(types, runtimes, "small")["model"])
        with self.assertRaisesRegex(RuntimeError, "No supported large iPhone"):
            select_iphone(types, runtimes, "large")

    def test_create_claims_before_native_command_and_checks_created_type(self):
        phone = iphone(SE3)
        ios = runtime("26.2", SE3)
        name = "Parlor visual small 101-2"
        with TemporaryDirectory() as directory:
            work = Path(directory)

            def run(*args, **kwargs):
                if args == ("list", "devicetypes", "-j"):
                    return json.dumps({"devicetypes": [phone]})
                if args == ("list", "runtimes", "-j"):
                    return json.dumps({"runtimes": [ios]})
                if args[0] == "create":
                    self.assertEqual((name, phone["identifier"], ios["identifier"]), args[1:])
                    self.assertEqual({"name": name, "runtime": ios["identifier"]},
                                     json.loads((work / "parlor-visual-simulator.json").read_text()))
                    return UDID
                self.assertEqual(("list", "devices", "-j"), args)
                return json.dumps({"devices": {ios["identifier"]: [
                    {"udid": UDID, "name": name, "isAvailable": True, "deviceTypeIdentifier": phone["identifier"]}
                ]}})

            with patch.dict(os.environ, {"GITHUB_RUN_ID": "101", "GITHUB_RUN_ATTEMPT": "2"}), \
                    patch("viewports.simctl", side_effect=run):
                ios_create("small", work, work)
            self.assertEqual(UDID, (work / "parlor-devices").read_text().strip())
            self.assertEqual(SE3, json.loads((work / "viewport.json").read_text())["model"])

    def test_cleanup_recovers_owned_name_after_create_timeout_and_leaves_other_devices(self):
        ios = runtime("26.2", MAX17)["identifier"]
        owned_name = "Parlor visual large 101-2"
        with TemporaryDirectory() as directory:
            work = Path(directory)
            (work / "parlor-visual-simulator.json").write_text(json.dumps({"name": owned_name, "runtime": ios}))
            other = {"name": "Unowned iPhone", "udid": OTHER, "state": "Booted"}
            owned = {"name": owned_name, "udid": UDID, "state": "Booted"}
            with patch("viewports.simulator_devices", side_effect=[{ios: [other, owned]}, {ios: [other]}]), \
                    patch("viewports.simctl", side_effect=[subprocess.TimeoutExpired("simctl", 30), ""]) as simctl:
                ios_cleanup(work, work)
            self.assertEqual([call("shutdown", UDID, timeout=30), call("delete", UDID, timeout=30)], simctl.call_args_list)
            self.assertEqual({"platform": "ios", "deleted": True,
                              "devices": [{"udid": UDID, "shutdown": "failed", "delete": "passed"}]},
                             json.loads((work / "cleanup.json").read_text()))

    def test_cleanup_retries_delete_and_requires_inventory_absence(self):
        ios = runtime("26.2", MAX17)["identifier"]
        with TemporaryDirectory() as directory:
            work = Path(directory)
            (work / "parlor-visual-simulator.json").write_text(json.dumps({"name": "Claimed simulator", "runtime": ios}))
            (work / "parlor-devices").write_text(UDID)
            inventory = {ios: [{"name": "Renamed simulator", "udid": UDID, "state": "Shutdown"}]}
            failure = subprocess.CalledProcessError(1, "simctl")
            with patch("viewports.simulator_devices", return_value=inventory), patch("viewports.time.sleep"), \
                    patch("viewports.simctl", side_effect=[failure, failure]) as simctl:
                with self.assertRaisesRegex(RuntimeError, "still present"):
                    ios_cleanup(work, work)
            self.assertEqual([call("delete", UDID, timeout=30)] * 2, simctl.call_args_list)
            self.assertFalse(json.loads((work / "cleanup.json").read_text())["deleted"])

    def test_cleanup_records_inventory_failure(self):
        with TemporaryDirectory() as directory:
            work = Path(directory)
            (work / "parlor-visual-simulator.json").write_text(json.dumps(
                {"name": "Claimed simulator", "runtime": runtime("26.2", SE3)["identifier"]}))
            with patch("viewports.simulator_devices", side_effect=subprocess.TimeoutExpired("simctl", 60)):
                with self.assertRaises(subprocess.TimeoutExpired):
                    ios_cleanup(work, work)
            self.assertFalse(json.loads((work / "cleanup.json").read_text())["deleted"])

    def test_cleanup_uses_known_uuid_even_if_the_initial_inventory_fails(self):
        with TemporaryDirectory() as directory:
            work = Path(directory)
            ios = runtime("26.2", SE3)["identifier"]
            (work / "parlor-visual-simulator.json").write_text(json.dumps(
                {"name": "Claimed simulator", "runtime": ios}))
            (work / "parlor-devices").write_text(UDID)
            with patch("viewports.simulator_devices", side_effect=[subprocess.TimeoutExpired("simctl", 60), {ios: []}]), \
                    patch("viewports.simctl") as simctl:
                ios_cleanup(work, work)
            self.assertEqual([call("shutdown", UDID, timeout=30), call("delete", UDID, timeout=30)], simctl.call_args_list)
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
                device.tree.return_value = {"nodes": [{"label": settings}]}
                capture_variant(device, language, "dark", capture)
                self.assertEqual(SCREEN_NAMES, tuple(event.args[0] for event in capture.call_args_list))
                set_visual.assert_called_once_with(device, language, "dark", return_to_games=False)
                start_story.assert_called_once_with(device, language)
                finish_story.assert_called_once_with(device, language)
                self.assertEqual("ملخص مباراة من القاتل" if language == "ar" else "Whodunit match highlights",
                                 capture.call_args.args[1])
                self.assertIn("العب كضيف" if language == "ar" else "Play as a guest",
                              capture.call_args_list[2].args[1])
                for index in (10, 11):
                    self.assertEqual({"code": "ABCDEF"}, capture.call_args_list[index].kwargs)

    def test_visual_matrix_writes_104_verified_pngs_and_manifest_per_job(self):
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
            self.assertEqual(104, len(manifest["captures"]))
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
