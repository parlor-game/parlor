# Hosted installed-app verification

The manual [Installed app verification workflow](../../../.github/workflows/installed-app-suite.yml) builds the dispatched Git revision once per platform. Every job runs on `ubuntu-24.04`; there is no macOS runner. Ubuntu produces an Android debug APK. The pinned `xtool`/`kotlin-linux-apple` toolchain (`scripts/apple-linux/build-ios-simulator-app.sh`, Xcode 27.2 `27B52` SDK inputs) produces the arm64 debug Simulator bundle, which runs translated in an owned x86sim phone (executor `x86sim-translated-linux-x86_64`, never native ARM64). Before install, the bundle identifier, thin arm64 iOS Simulator Mach-O and ad-hoc code signature are re-read. The installed-file receipts bind the commit, Git tree, archive SHA-256 and observed installed-byte digest. A Simulator bundle digest covers file contents, executable bits and symlink targets.

| Suite | Jobs and assertions |
| --- | --- |
| `ux-and-single-device` | One Android emulator and one x86sim iPhone. Each captures all six public game setups in English and Arabic, light and dark, and standard and large system text. Each locally saves, restarts, checks the disabled Load control, deletes and verifies deletion of the Ghamza and Word Impostor presets. |
| `visual-review` | Four jobs covering small and large Android and x86sim iPhone screens. Each job captures 104 public screenshots across English and Arabic, light and dark, and default and large system text. Each variant covers Home/Catalog, Profile, Settings, all six game setups, the Join code-entry screen, a live Host lobby, a live Party Night lobby, and the Whodunit results share card. |
| `social-features` | One Android emulator and one x86sim iPhone. Each completes a bundled Whodunit case in Pass and Play, checks repeat history and saved profile across restarts, cancels and confirms the history clear, opens and dismisses native sharing twice, and checks all Word Impostor packs and setup privacy in English and Arabic. |
| `multiplayer-presets-351` | One four-seat Android roster (Android host). Ghamza and Word Impostor use three seats. Dominoes uses four seats to save Teams, then tests disabled Load at one, two and three seats after restart. After loading and deleting the preset, all four seats report opposite-seat partners, shared scores and covered tile racks. |
| `six-games-multiplayer` | Select a game or `all`; the host platform is Android. The run provisions one Android roster sized to the largest selected game. Each game uses the smallest planned subset to run separate standalone and Party matches, with invitation decoding, approval, private-view assertions, a standalone peer reconnect, public outcomes, playlist scoring and Party restart recovery. |

The `ux-and-single-device` screenshots use the Pixel 4 Android profile and the x86sim iPhone 17 Pro profile. Standard and large refer to system text settings. For compact and standard viewport coverage on each native platform, the suite would need a viewport matrix and a viewport key in its screenshot artifact paths.

The [archived hosted lab](https://github.com/parlor-game/parlor/tree/20f177b4c0598a9bc9f767a1cadc6a464d1088f4/scripts/smart-lobby-native) supplies the device network design. Each disposable Android device joins a private Ethernet overlay through Android TAP. Ephemeral seat certificates bind the current workflow attempt and host direction. The HTTPS Quick Tunnel carries a byte stream protected by nested mutual TLS. Only public certificates and the temporary carrier address enter the rendezvous artifacts. Directed ICMP preflight precedes play. The result also requires fresh native mDNS and TCP evidence for each active peer.

Distributed rosters are Android-only. x86sim's Bonjour answers only on the phone itself or through its own broker and never speaks wire mDNS ([ios-linux/ios-on-linux#17](https://github.com/ios-linux/ios-on-linux/issues/17)), so an iOS seat can neither discover nor be discovered by an Android P2pKit NSD peer. Mixed Android/iOS LAN play is therefore a physical-device gate in [`docs/RELEASE_GATES.md`](../../../docs/RELEASE_GATES.md) and [`docs/P2P_MANUAL_TEST.md`](../../../docs/P2P_MANUAL_TEST.md).

The action and Python SDK are pinned to [UI Test Actions v4.5.2](https://github.com/ui-test-actions/ui-test-actions/releases/tag/v4.5.2) for Android and [v5.4.1](https://github.com/ui-test-actions/ui-test-actions/releases/tag/v5.4.1) (`ios-backend: x86sim`) for iOS. The x86sim backend cannot reset app data, so the suite resets an iPhone by terminating, uninstalling and reinstalling the verified bundle; it reads `app.status` process IDs from `process_ids` ([ui-test-actions#131](https://github.com/ui-test-actions/ui-test-actions/issues/131)). Each iOS lane collects x86sim crash reports and fails on an app crash. Each controller listens on its own loopback and has a runner-local bearer. A separate mutually authenticated channel coordinates the native seats using bounded SDK operations. Invitation QR images and live-game trees are consumed in memory. The proof artifact exports the installed receipt, assertion outcomes, aggregate LAN counters and public setup PNG/JSON pairs. The action's own temporary connection artifact contains loopback metadata.

The visual suite builds once per platform and uses one owned device per job. Android uses 750 × 1334 at 320 dpi for small and 1080 × 2400 at 420 dpi for large. The iOS jobs create the smallest and largest iPhone the pinned x86sim runtime `24B8117` accepts, preferring iPhone SE (3rd generation) and iPhone 17 Pro Max. Owned phone names fit x86sim's 24-character folder slug. When `device delete` exits 3 with only the phone's root-owned overlay work folder left, cleanup removes exactly that folder ([ios-linux/ios-on-linux#16](https://github.com/ios-linux/ios-on-linux/issues/16)). The large text settings are Android 200% and iOS Accessibility Extra Large. Each variant starts from cleared app data and completes a real, local Whodunit match for the share-card capture. Live lobby images show the area below the invitation.

Download the four `installed-visual-<platform>-<viewport>-<attempt>` artifacts to browse `<platform>/<viewport>/<locale>-<theme>-<scale>/<screen>.png`. Each artifact includes a root `manifest.json` with the installed-package receipt and screenshot paths, dimensions, font readbacks, and SHA-256 digests. Native viewport and cleanup receipts record the Android override resets or the owned x86sim phone deletion. An unsuccessful job can retain a partial matrix with a failed manifest.

Once the workflow is registered on the default branch, dispatch the verification ref with `gh workflow run`. Rerun all jobs together to regenerate build and certificate artifacts for the new attempt. Simulator and emulator results cover the installed debug builds on the named runner images.

```bash
gh workflow run installed-app-suite.yml --ref test/installed-suite-small-large-viewports -f suite=visual-review
gh workflow run installed-app-suite.yml --ref test/hosted-installed-suite-v452 -f suite=ux-and-single-device
gh workflow run installed-app-suite.yml --ref test/installed-suite-social-and-dominoes -f suite=social-features
gh workflow run installed-app-suite.yml --ref test/hosted-installed-suite-v452 -f suite=multiplayer-presets-351
gh workflow run installed-app-suite.yml --ref test/hosted-installed-suite-v452 -f suite=six-games-multiplayer -f game=all -f host_platform=android
```

```bash
python3 -B -m unittest discover -s scripts/verification/installed-suite -v
bash scripts/release/validate_release_system.sh
```
