# Project status — December 31, 2026

## December 31, 2026 — P2pKit `0.9.2`, Nativra Clubhouse UI redesign, pre-release cleanup & release readiness

- **P2pKit upgraded to `io.github.p2pkit:p2p-{core,transport-lan}:0.9.2` (PR #431):**
  Migrated from `io.github.apdelrahman1911:*:0.7.0-rc3` to Maven Central
  `io.github.p2pkit:*:0.9.2` with independently SHA-256 verified dependency
  metadata (`gradle/verification-metadata.xml`), Bouncy Castle `1.85.2` notice
  provenance (`config/third-party-notices.json`), and Android AAB native
  library allowlisting for `libp2pkit_lan_sockets.so` across all four ABIs
  (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`). `0.9.2` preserves the public
  Kotlin API and requires a coordinated upgrade across peers (`secure-v2` wire
  format). All 18 CI checks in `Production verification` and `UI screens preview`
  passed on PR #431 before merge to `main` (`9aaecd987`).
- **Nativra Clubhouse UI redesign & mobile edge-to-edge fixes (PR #430):**
  Merged the full UI redesign across the app shell and all six games onto
  `main` (`f1433db1f`), including pure `#000000` dark / `#FFFFFF` light
  canvases, mango-gold primary and deep-teal secondary controls, full-bleed
  game cover cards, unified edge-to-edge safe-area chrome across iOS and
  Android, bottom-navigation Party Room discovery with direct room join,
  rounded text fields, and clean Whodunit story/case-picker layouts.
- **Repository, dead-code, duplication & branch cleanup:**
  Removed orphaned drawable assets (`~265.5 KB`), unused design-system/shell/
  game declarations and unused EN/AR strings, and obsolete
  `scripts/apple-linux/process-inventory.py`; deduplicated
  `CaseEnvelope.toSummary()`, `SystemBarScrims`, iOS secure random generation,
  and Android Keystore/atomic-write helpers; pruned 17 merged/obsolete remote
  branches (retaining only `main`, `testing`, `release`, and `archive`).
- **Documentation & release preparation:**
  Consolidated operational docs (`README.md`, `docs/README.md`, architecture,
  runbook, iOS setup, dependency review/inventory, lint triage, third-party
  notices, store/GitHub guides, and `CHANGELOG.md`) to reflect the current
  toolchain (Gradle `9.7.1`, AGP `9.4.0`, Kotlin `2.4.20`, CMP `1.12.0`,
  `compileSdk = 37`, `targetSdk = 36`, P2pKit `0.9.2`, `darwinkit v1.2.5`,
  `ui-test-actions v5.9.0`, `Xcode 27.2 / 27B52`).
- **Exact status of all 11 open GitHub issues (none bypassed or faked):**
  - **Store release prerequisites (`#230`):** `me.parlor.android` /
    `me.parlor.ios` remain `store_identity_ownership: blocked` in
    `config/release-policy.json` with all Store candidate/promotion workflows
    disabled (`if: ${{ always() && false }}`) until Store ownership, signing
    credentials, privacy/support URLs, and `ITSAppUsesNonExemptEncryption`
    export-compliance review are completed.
  - **Physical iPhone file-protection gate (`#258`):** Requires physical
    passcode-locked iPhone verification of iOS `Complete` Data Protection
    keybag enforcement (`A37`).
  - **Physical-device sign-offs for implemented fixes & features (`#182`,
    `#251`, `#252`, `#253`, `#259`, `#260`, `#350`, `#357`):** Code and
    automated CI / emulator / `x86sim` verification are merged on `main`;
    remaining closure criterion is real multi-device LAN/hotspot and
    TalkBack/VoiceOver verification per `docs/P2P_MANUAL_TEST.md` and
    `docs/ACCESSIBILITY_AUDIT.md`.
  - **Umbrella execution tracker (`#342`):** Tracks overall pre-release
    coordination and remains open until external physical/Store gates close.

---

## December 26, 2026 — `darwinkit v1.2.5`, `:shared:game-sdk`, `me.parlor.*`, and mixed Android+iOS hosted LAN rosters

- **Pinned Linux-Apple & UI automation toolchains:** Apple CI pins
  [`ios-linux/darwinkit`](https://github.com/ios-linux/darwinkit) `v1.2.5`
  (`d2a54a0b2b9c3f6f09b22bc6617dc8d45e6e9a79`, `darwinkit-1.2.5-x86_64.AppImage`
  SHA-256 `e9591710…3015`, cross-checked across `config/release-policy.json`,
  workflows, `linux-apple-setup/action.yml`, and `install-darwinkit.sh` by
  `scripts/release/workflow_contract.py`), and
  [`ui-test-actions/ui-test-actions`](https://github.com/ui-test-actions/ui-test-actions)
  `v5.9.0` (`08b217d7d09cf1504d99a7dc920212b2a0a669c5`).
- **Modular SDK & design-system architecture:** Shared shell integration and UI
  tokens live in `:shared:design-system` and `:shared:game-sdk`
  (`ParlorGamePlugin` / `SdkGameShellBinding`), with isolated non-shipping
  fixtures in `:shared:game-sdk-testing` and `:shared:content-testing`. All six
  shipping game modules (`whodunit`, `mafia`, `last-light`,
  `egyptian-dominoes`, `ghamza`, `word-impostor`) compose through
  `GameShellRegistry` with zero game-specific dispatch in central shell files.
- **Application identities:** Store identities are `me.parlor.android` and
  `me.parlor.ios` (with `.debug` isolation for local/CI installs), pinned by
  `verifyApplicationIdentities` and kept `store_identity_ownership: blocked` in
  `config/release-policy.json` with all Store workflows disabled until external
  ownership and signing credentials are verified.
- **CI & hosted installed-app verification:** `production-verification.yml`
  qualifies five required check groups across twelve gating producer job
  definitions (including two Apple Release lanes `ios-release-simulator` and
  `ios-release-device`, and five Apple runtime lanes `ios-kmp`, `ios-app-build`,
  `ios-shard-1..3`), with Apple runtime evidence labelled
  `x86sim-translated-linux-x86_64`. `installed-app-suite.yml` now drives mixed
  Android + iOS (`x86sim` veth `uilan0`/`uilan1` + `X86SIM_MDNS_WIRE`)
  distributed LAN rosters in both host directions (`android`, `ios`, `both`,
  `android-only`), alongside `visual-review` (136 screenshots = 17 screens × 8
  variants), `pass-and-play-audit`, and `mobile-interop-audit`.
- **Remaining external physical-device & Store gates (11 open issues):**
  Physical-device LAN/hotspot/accessibility/lifecycle rows (`#182`, `#251`,
  `#252`, `#253`, `#259`, `#260`), iOS `Complete` file-protection physical
  keybag verification (`#258`), Store identity ownership/signing/legal/review
  (`#230`), and upstream runner/platform items (`#267`, `#276`) plus external
  release readiness remain open and are never inferred from simulator or CI
  passes.

---

## December 12, 2026 — Unified `ios-linux/darwinkit` toolchain and UI Test Actions v5.4.3

- **One toolchain source.** Apple CI now pins [`ios-linux/darwinkit`](https://github.com/ios-linux/darwinkit)
  v1.0.2 (`0ec46852677a5ac97bcea29424cc52d1e6654cc5`): one `darwinkit-1.0.2-x86_64.AppImage`
  (SHA-256 `822af60b…3c02`, also checked against the release's `SHA256SUMS`) serves `xtool` and `x86sim`. The
  Kotlin/Native overlay (`integrations/kotlin-linux-apple`), the option-a bridge, the setup scripts, the JUnit
  check, `actool` and the x86sim CI scripts come from the same commit. The archived split repositories
  (`ios-on-linux`, `x86sim`, `xtool`, `ios-linux-qualification`) are gone from workflows and scripts, and the
  workflow contract rejects them.
- **Workarounds removed:** the second AppImage, the `LD_LIBRARY_PATH` / `libnghttp2` git, curl and actool wrappers,
  and the lowest-PID restart fallback. The XCUITest build keeps `/usr/bin/plutil` and `/usr/libexec/PlistBuddy`
  linked straight to darwinkit x86sim's native plist tools: the Xcode project's metadata phase calls them by
  absolute path, and without them Swift Build's `-showBuildSettings` reported a placeholder Xcode 27.0 SDK. UI Test Actions v5.4.3 reports x86sim's main
  `pid` ([ui-test-actions#131](https://github.com/ui-test-actions/ui-test-actions/issues/131)), and both platforms
  pin that release. darwinkit v1.0.1/v1.0.2 fixed the issues filed during this migration, so these went too:
  the device-delete overlay-workdir cleanup ([darwinkit#2](https://github.com/ios-linux/darwinkit/issues/2):
  `device delete --stop` must now exit 0) and the `XTOOL_REF`/`SIM_REF` bridge
  ([darwinkit#4](https://github.com/ios-linux/darwinkit/issues/4): option-a records `DARWINKIT_REF`).
- **Kept:** distributed rosters stay Android-only. darwinkit's opt-in wire mDNS bridge
  ([darwinkit#1](https://github.com/ios-linux/darwinkit/issues/1)) works on the runner host's default-route
  network, and the roster's overlay joins only Android TAP devices, so an iOS seat needs a host overlay endpoint
  first. The Kotlin/Native compile → `./gradlew --stop` → `--no-daemon` link memory split and its link-only swap
  stay (Kotlin/Native link memory, not the x86sim boot spike). `kotlin-linux-apple`'s SDK version check is
  opt-in, so CI pins it to the policy's Xcode inputs version (27.2) through `EXPECTED_SDK_VERSION`.

## December 12, 2026 — All Apple CI moved to Linux runners (PR #381)

- **No macOS runner remains.** Every Apple job runs on `ubuntu-24.04`. It used the then-pinned
  ios-on-linux toolchain (`xtool`, `kotlin-linux-apple`, x86sim `v0.11.0-wave-l.3`; replaced by
  `ios-linux/darwinkit` above) and age-encrypted Xcode 27.2 (`27B52`) SDK inputs.
  Only `./.github/actions/linux-apple-setup` decrypts those inputs, with the `APPLE_LINUX_AGE_IDENTITY` secret.
  Runtime evidence is labelled `x86sim-translated-linux-x86_64`. It is never native ARM64.
- **Production verification:** the KMP `iosSimulatorArm64` runtime tests and the original XCUITest suite run in
  cycle-owned x86sim devices. The three-architecture Release links and Apple static analysis follow the
  compile + Detekt → `./gradlew --stop` → `--no-daemon --max-workers=1` link memory split.
  The unsigned arm64 Simulator wrapper is built by `xtool`. The required check names are unchanged.
- **Release paths on Linux, live operations gated off:** the iOS App Store candidate is signed and validated by
  `scripts/release/ios_candidate_linux.py`, and every verification rehearses it with a throwaway identity.
  The macOS desktop apps are assembled, signed (`rcodesign`) and re-verified by
  `scripts/release/macos_desktop_linux.py` and shipped as zipped `.app`s. Neither path has run with real
  credentials.
- **Installed-app suite:** the iOS lane builds, installs and drives the Debug app in x86sim through
  UI Test Actions v5.4.1. Distributed rosters are Android-only because x86sim has no wire mDNS
  ([darwinkit#1](https://github.com/ios-linux/darwinkit/issues/1), first filed as ios-on-linux#17).
- **Removed:** the Mac-host-only jobs (`desktop-macos-x64`, `ios-protection-probe`, `darwin-host-capability`, the
  macOS labs), the Darwin diagnostics and the Xcode/XCUITest readiness harness. The coverage this gave up
  (macOS Desktop host compatibility, native Apple-silicon execution, Xcode-built products, macOS launcher and
  Gatekeeper checks, DMGs, Android↔iOS LAN interoperability) is listed in
  [`RELEASE_GATES.md`](RELEASE_GATES.md#coverage-removed-with-the-macos-runners-2026-12-11).
- **Upstream defects filed during the move:**
  ios-on-linux#16 (device delete exits 3 and leaves the overlay workdir; now
  [darwinkit#2](https://github.com/ios-linux/darwinkit/issues/2)), ios-on-linux#17 (no wire mDNS; now
  [darwinkit#1](https://github.com/ios-linux/darwinkit/issues/1)), and
  [ui-test-actions#131](https://github.com/ui-test-actions/ui-test-actions/issues/131) (x86sim `app.status` has no `pid`).
  Each issue has a narrowly scoped workaround that links to it.
- The Windows distribution rehearsal's packaged crypto/native probe also fails on `main`
  ([run 48919968241](https://github.com/parlor-game/parlor/actions/runs/48919968241)). That failure predates this move.

## December 3, 2026 — Production CI optimization, Parlor v2 UI redesign, and hosted installed-app verification

### 1. Production CI performance (`#342` P1.3) — verified on protected `main`

- **PRs #375, #376, #377, #378** merged cleanly to `main` (`81a90bf0b360b18f8ec5293965ab08671212822e`) without weakening any mandatory check, architecture (`iosArm64`, `iosSimulatorArm64`, `iosX64`), Detekt (`maxIssues: 0`), strict dependency verification, Android lint/R8/AAB, or release contract.
- Post-merge `main` [`Production verification` run `47042837923`](https://github.com/parlor-game/parlor/actions/runs/47042837923) passed **15/15 mandatory jobs and 3/3 required aggregates** on warm `main` caches:
  - Total workflow wall time: **`77m26s` → `39m27s`** (`-49%`, vs pre-optimization baseline `47001614330`).
  - `ios-release-simulator`: **`77m05s` → `19m37s`** (`-75%`).
  - `ios-release-device`: **`63m02s` → `17m30s–25m26s`** (`-60% to -72%`).
  - `ios-release-x64`: **`59m22s` → `19m21s`** (`-67%`).
  - Supporting tuning lab run: [`47007980701`](https://github.com/parlor-game/parlor/actions/runs/47007980701).

### 2. Parlor v2 UI/UX redesign — verified on real installed Android & iOS builds

- Complete visual refresh merged to `main` across shared shell and all six game tables (Whodunit, Mafia, Last Light, Egyptian Dominoes, Ghamza, Word Impostor): pure `#000000` OLED Dark Mode (zero green tint) with neutral charcoal cards (`#141417`/`#1C1C21`), tactile Light Mode, full Arabic RTL mirroring, and 200% font-scale reflow.
- Pixel-verified **`RGB = (0, 0, 0)`** OLED black canvas on real installed **Android** and **iOS** (`393×852` iPhone 16) builds (`47065230563`).
- Real installed-app visual verification:
  - `visual-review` Android large ([`47090422362`](https://github.com/parlor-game/parlor/actions/runs/47090422362), artifact `15713395750`, 22 MB): **PASSED 100% — all 104/104 PNGs** (`EN/AR × Light/Dark × Default/200% Large × 13 screens`).
  - `ux-and-single-device` Android ([`47156955148`](https://github.com/parlor-game/parlor/actions/runs/47156955148), [`47178165141`](https://github.com/parlor-game/parlor/actions/runs/47178165141)): **PASSED 100%** (all 48 EN/AR × Light/Dark × Default/200% Large captures + Ghamza & Word Impostor single-host presets).
  - `ux-and-single-device` iOS ([`47111372232`](https://github.com/parlor-game/parlor/actions/runs/47111372232), [`47134573576`](https://github.com/parlor-game/parlor/actions/runs/47134573576), [`47156955148`](https://github.com/parlor-game/parlor/actions/runs/47156955148)): all **48/48** iOS EN/AR × Light/Dark × Default/200% Large captures completed with zero crashes.

### 3. Production app fixes caught by hosted installed-app verification (PR #379)

1. **200% font-scale small-phone case picker compression (`51364fc44`):** `WhodunitCasePickerScreen.kt` reflows `ScreenHeader`, `FilterRow`, and the bottom `Continue` action into the scrolling `LazyColumn` at `fontScale >= 1.3f` (`COMPACT_FONT_SCALE_LIMIT`), preventing 0dp shelf compression on 360×640dp phones while keeping default font scale unchanged.
2. **Android native share inside `ProvideAppLanguage` (`8e7b429af`, `066183089`):** `LocalAppLocale.android.kt` wraps `LocalContext` via `createConfigurationContext(...)` (a bare `ContextImpl`), causing `LocalActivityResultRegistryOwner.current` in `PlatformShareBridge.android.kt` to return `null` on real Android devices, and `hasWindowFocus()` lagged `onResume()` after dismissing the first chooser. Fixed via `LocalView.current.context.findActivity()` + `DisposableEffect` registration + `Lifecycle.State.RESUMED`.
3. **Hosted installed-app harness alignment (`scripts/verification/installed-suite/`):** Updated selectors for Parlor v2, disabled mid-transition `settle="fast"` polling on iOS (eliminating the Compose Multiplatform 1.10.3 `AccessibilityElement` `SIGSEGV` race during iOS's 500ms `NavDisplay` slide transition), resolved real node bounds from cached `format="full"` snapshots, added fixed-bar detection, handled iOS 26 `dismiss popup` backdrop scrim and Keychain reset behavior (`76/76` installed-suite unit tests passing).

### 4. Hosted installed-app functional receipts (exact PR #379 shipping app tree)

- **`multiplayer-presets-351` (`#351`):**
  - iOS host + 3 Android peers **PASSED 4/4 GREEN twice**: [`47156943851`](https://github.com/parlor-game/parlor/actions/runs/47156943851) (host artifact `15754458452`, `sha256:56ed0981c0855aef03d8ad468390c778136f95964dc3c6fa7e75956cfc24e071`) and [`47178153719`](https://github.com/parlor-game/parlor/actions/runs/47178153719) — covering Ghamza, Word Impostor, and Egyptian Dominoes (4-seat Teams gating), process restarts across 3 distinct PIDs, incompatible-roster guard, standalone QR scan, named admission, preset load/delete, and native P2pKit mDNS + bidirectional TCP.
  - Android host + iOS peer + 2 Android peers ([`47188784040`](https://github.com/parlor-game/parlor/actions/runs/47188784040)): passed all 10/10 Ghamza checks + Word Impostor save/restart/incompatible-roster/QR/admission.
- **`social-features` (`#352`, `#353`, `#354`):**
  - Android **PASSED 100% across 7 consecutive runs**, latest [`47199498277`](https://github.com/parlor-game/parlor/actions/runs/47199498277) (artifact `15773109306`, `sha256:2b8d5e695167497d7fc696f8e3d541f55507d2e468c32fc6eec254a1b6fe335f`), proving `#354` (public-only highlights + native share open/dismiss twice), `#353` (display-name prefill, stats/history/achievement persistence & clear across restart), and `#352` (Whodunit repeat reset + all 12 EN and 12 AR Word Impostor offline packs with zero secret leaks).
  - iOS ([`47168665212`](https://github.com/parlor-game/parlor/actions/runs/47168665212), [`47188727497`](https://github.com/parlor-game/parlor/actions/runs/47188727497), [`47199498277`](https://github.com/parlor-game/parlor/actions/runs/47199498277)): completed full 6-player Whodunit match, verified public-only highlight card, and observed real iOS 26.3 `UIActivityViewController` opening with the public-only summary (`ios_sheet_seen=True`); full single-pass iOS `social-features` green receipt remains tracked after PR #379 merges.
- **`six-games-multiplayer` (`#350`, `#357`):** Android host + iOS peer + 4 Android peers proved real cross-platform P2pKit LAN discovery, QR verification, room-code join, named admission, and 6-player Whodunit start with public-only disconnect banner (`47096267790`, `47166984579`); full 6-game Party Night + reconnect run remains available via `installed-app-suite.yml` on `main`.

### 5. Remaining external gates (explicitly preserved — never claimed from simulator/CI)

- Physical Android & iPhone/iPad multiplayer rows (`P2P_MANUAL_TEST.md`), real Wi-Fi/hotspot topologies, and TalkBack/VoiceOver accessibility passes (`#182`, `#251`, `#252`, `#253`, `#259`, `#260`).
- `#258` iOS `Complete` file protection on a passcode-locked physical iPhone / supported-volume keybag gate.
- `#230` Store identity ownership (replacing `com.parlor.app`), signing credentials/provisioning, privacy/legal URLs, and Store review (Store workflows remain disabled).
- Upstream GitHub runner/platform issues (`#267`, `#276`) and 6-iOS Whodunit hosted runner capacity (>5 free macOS slots).

---

## Historical status — November 20, 2026

## Active execution plan

[Issue #342](https://github.com/parlor-game/parlor/issues/342) tracks the work.
CI performance and issue resolution now proceed concurrently. Verify compatible
changes in one full integration run after focused local checks. Keep separate
commits and reserve subsequent full runs for protected integration. The
architecture, branch and UI/UX objectives remain tracked.

The current batch carries the Mafia concealment fix from draft PR #341 and
makes detailed Kotlin/Native phase profiling an explicit full manual dispatch
option. Ordinary builds still capture Xcode timing and run the complete
optimized Release wrapper. Issue #338 was closed using original PR and distinct
main evidence, without a new CI run.

The latest two successful `main` workflows took 68m50s and 65m45s from run
creation to the last job's completion. Optimized Apple Release determined both
finish times. GitHub reports all nine producers and both joins passed on
`7affb37c`; independent artifact-by-artifact qualification for that run is
pending. See the [baseline and benchmark procedure](audits/2026-10-29-FREE-HYBRID-CI.md#november-19-phase-1-baseline).

[PR #291](https://github.com/Apdelrahman1911/parlor/pull/291) retains Xcode
Release timing after the matched runner experiment. The ARM64 dispatch passed
in 45m27s. Hybrid finished in 56m54s with a Swift input test failure, and its
optimized x64 link job was slower. Keep the ARM64 default. The next performance
investigation targets the Gradle/Kotlin Release build, which accounts for most of
the wrapper time. The architecture work is tracked separately from this measurement.

The timing-only PR merged as `3ca41cd`. Its
[post-merge workflow](https://github.com/Apdelrahman1911/parlor/actions/runs/44658002775)
failed at the original Swift simulator inventory deadline, before simulator
creation or Swift tests. The eight other producers and Apple Release aggregate
passed. The Release wrapper recorded 47m38s in two build scripts and 0.807s
in SwiftCompile. Issue #342 records the retained failure and scoped evidence.

Parlor transferred to [parlor-game/parlor](https://github.com/parlor-game/parlor).
PR #343 also updates exact repository checks for new CI evidence and releases.
Historical run links and frozen receipts retain their original source identity.

The next Phase 1 measurement enables the documented Kotlin/Native compiler
logging on the ARM64 Release wrapper only. Compare native phase times alongside
the original Xcode timing summary. Keep existing optimized binaries, test
commands, and gates. The change is measurement instrumentation and needs a
hosted run to verify that the pinned compiler emits the phase timings.

PR #343 merged as `ab989d1`. Its [distinct main workflow](https://github.com/parlor-game/parlor/actions/runs/44690241068)
passed. Native profiling measured 27m57s for static-initializer call removal.
The matched unsigned simulator [CMS](https://github.com/parlor-game/parlor/actions/runs/44709185201)
and [PMCS](https://github.com/parlor-game/parlor/actions/runs/44716538115)
runs passed all gates, with 50m47s and 56m02s workflow elapsed respectively.
Keep shipping CMS. A single pair does not establish a compiler speedup or
evaluate app responsiveness.

The next CI change preserves a cache family for dependency files across
Gradle script-only changes. Its fallback requires the same runner OS and
architecture, toolchain pins, version catalog, wrapper and strict dependency
verification metadata. The first run in the new cache namespace starts cold.
Require evidence of a later same-family fallback before quantifying savings.

Mafia [PR #341](https://github.com/Apdelrahman1911/parlor/pull/341) remains draft.
Its prior full run ended with eight successful producers and a pre-test Swift
Simulator inventory timeout. Phase 3 owns its current-base qualification. The
existing iOS input, physical-device, protection, signing and Store gates apply.

## Active solo issue-resolution goal

The [current thirteen-Issue queue](audits/2026-11-06-OPEN-ISSUE-CI-ACCEPTANCE.md#november-11-execution-queue)
records actionable work and deferred native/platform, security-volume, physical
and owner-account prerequisites. Each issue follows understand/research,
implement, verify; slow or repeatedly unsuccessful work moves to the end for a
later evidence-based revisit. No subagents, unchanged probe retries, weakened
acceptance, owner-reserved device work or release-hold changes are authorized.

## Current execution — merged Android correction; main DNS failure retained

PR336's authored `2ffa5d6d` passes complete original-artifact qualification in
[PR42693043730](https://github.com/Apdelrahman1911/parlor/actions/runs/42693043730),
all nine producers and both Apple joins, before normal protected merge as
`46fdc96d` on November9 at21:37:22UTC. The actual merge has the same qualified
tree. No bypass, direct main push or rules change was used.

Distinct automatic [main42704248797](https://github.com/Apdelrahman1911/parlor/actions/runs/42704248797)
is terminal **FAILURE**, not pending or qualified. macOS x64 fails its first
wrapper distribution download with `UnknownHostException: services.gradle.org`
after cache restore also reports `ENOTFOUND`. That producer never starts Gradle
or tests; its original artifact contains zero test XML. Original logs, ZIPs,
run/job metadata and successful owned cleanup are retained. This establishes a
name-resolution failure boundary, not its internal platform cause or an app bug.

The other eight main producers independently pass source/artifact/XML/log/
cleanup readback:34 API34/3 optimized API35 methods;12 actual Android process
cases/24 original native phases with retirement receipts;828 KMP/47 Swift/457
readiness methods;880 release/80 worker controls; and2,050 PASS/3 established
LAN skips on each of three completed Desktop hosts. All257 uploaded synthetic
PNGs per completed Desktop host decode; only22 prior manual observations are
reused after exact-byte parity. These are scoped results, not whole-main,
physical UX, original iOS input-cause or security acceptance. #332/#335 remain OPEN.

[Issue338's failure-only evidence correction](audits/2026-11-11-MACOS-DNS-EVIDENCE.md)
retains a bounded post-failure DNS snapshot on this standard macOS x64 lane.
It makes no success-path/native-input changes, retries, DNS/hosts/proxy changes,
wrapper/checksum changes or qualification substitutions. Its regression fails
before correction; all124 focused controls pass after. Fresh protected PR and
distinct-main qualification are still required; the original failed main stays
failed. All security, supported-volume, physical Phase4 and Store holds remain.

## Earlier November 9 checkpoint — PID shell framing correction

The November 7 focused [run42320315818](https://github.com/Apdelrahman1911/parlor/actions/runs/42320315818)
is terminal **FAILURE**, not running. Original digest-verified XML matches all34
API34 methods, including EN/AR/System handled rotation, with34 PASS/0 FAIL/0 SKIP.
The application source is `ba00f075`, separate from workflow source `721448b5`.
Process acceptance fails on the first case's post-launch PID observation; zero
complete process cases are recorded. Owned output cleanup passes. This is scoped
locale evidence, not full protected PR/main or physical acceptance.

The [retained evidence and framing correction](audits/2026-11-07-ANDROID-LOCALE-RESOURCE-AUTHORITY.md#november-9-terminal-readback-and-pid-framing-correction)
identify a reproducible producer/parser mismatch: normal newline-terminated
`pidof` output plus the marker's leading newline produces an extra separator the
strict parser rejects. The command now captures PID output and prints one exact
separator while preserving the device exit status. The parser, absence checks,
single actions, original deadlines and retirement requirements stay unchanged.
Two real-shell regressions extend the focused controls to51 passing methods.
The original failed PID bytes were not retained; the controlled reproduction is
not a claim that those bytes or the older main's exit cause were captured.

At the source-authoring checkpoint, PR336's earlier `21b22216` head has a failed
required check. On November 9 the owner authorized committing and publishing the
prepared corrections to that existing PR and continuing qualification without
another approval question. Local verification is51 focused methods,879 release
methods with one environment skip, and2,050 Desktop methods with three established
LAN skips. These results are not clean-commit or native/protected acceptance.
Fresh corrected-source process acceptance, complete protected PR qualification
and distinct main remain required. No Issue closes here. #258 security, original
iOS input causes, owner-reserved physical Phase4 and Store/account holds remain.

## Previous execution — recurring Android locale reset

[PR336 run42314073678](https://github.com/Apdelrahman1911/parlor/actions/runs/42314073678)
fails the actual Arabic handled-rotation method:32/33 API34 methods and3/3
optimized API35 methods pass, but the same Activity renders English after
rotation. Process-retirement acceptance does not start. Earlier passing Android
samples do not establish that the callback-only #332 correction is permanent.

The [application-resource authority correction](audits/2026-11-07-ANDROID-LOCALE-RESOURCE-AUTHORITY.md)
supplies Android's callback-free process-locale resets with an exact-owner,
locale-only configuration context. System/default-list restoration, no shared
Resources mutation, one-rotation native assertions and privacy remain required.
This authored correction and #335's preserved retirement work require fresh
protected PR and distinct-main qualification. No issue closes or release hold
lifts at this checkpoint. Issue332/335 and PR336 retain live terminal evidence;
the following entries preserve their own earlier source/result boundaries.

## Previous execution — Android instrumentation retirement correction

PR334 passed complete source-specific protected qualification
[42298070702](https://github.com/Apdelrahman1911/parlor/actions/runs/42298070702)
and merged normally as `1e08bab4`. Distinct
[main42307325714](https://github.com/Apdelrahman1911/parlor/actions/runs/42307325714)
fails Android process acceptance after3 cases/7 original phases. The fourth
preparation and normal launch status pass, but the next PID command exits1;
its withheld output does not prove an app crash versus a transport failure.
API34 33/33, optimized API35 3/3,819 KMP/47 Swift/457 readiness methods pass;
these do not qualify the failed whole main.

The [reviewed correction](audits/2026-11-06-ANDROID-INSTRUMENTATION-RETIREMENT.md)
joins instrumentation PID retirement within the existing phase deadline before
the next single operation. Android's result callback precedes its ordinary
teardown; this confirms a driver gap, not the original uncaptured native cause.
New [#335](https://github.com/Apdelrahman1911/parlor/issues/335) records evidence,
regressions and pending fresh protected/main qualification. #332 remains open
for its whole-main gate. Original #267/#276 platform causes, #258 supported-volume
positive security and owner-reserved physical/Store requirements remain open.
The twelve-Issue audit and already closed #285/#308/#312 work are not repeated.

## Prior source-authoring checkpoint — retained, not current status

## Current qualification checkpoint — ARM64 runtime isolation prepared

Actual main `3fde30d5` (protected PR333) passes the scoped Android EN/AR
handled-configuration and process recovery corrections, but distinct
[main42261837661](https://github.com/Apdelrahman1911/parlor/actions/runs/42261837661)
failed the iOS public-control pre-tap observer. PR334 corrects that redundant
query traversal; all five new native controls pass. Its subsequent full
[42274478001](https://github.com/Apdelrahman1911/parlor/actions/runs/42274478001)
passes seven producers/optimized Apple join,819 KMP/457 readiness methods, but
Swift is **46 PASS /1 FAIL** at Arabic Name typing. Original native evidence
places a27.547310s delay before UIKit insertion; the deeper service-start cause
is not established. This source has not qualified as a complete main.

The unchanged full47-method Swift suite independently passes supplemental
free Intel [42286948623](https://github.com/Apdelrahman1911/parlor/actions/runs/42286948623),
including exact source/artifact and owned cleanup. It is not ARM64/main or
permanent native-cause acceptance. The [current CI correction](audits/2026-11-06-ISOLATED-ARM64-RUNTIME.md)
isolates **both original ARM64 suites**, retains the original required check as
a fail-closed source/custody join, and preserves every optimized Release target.
It needs fresh protected and distinct-main verification before qualification.
This is a source-authoring checkpoint; [#276](https://github.com/Apdelrahman1911/parlor/issues/276)
and [PR334](https://github.com/Apdelrahman1911/parlor/pull/334) retain subsequent
terminal workflow evidence, not assumptions that a queued/run-started job passed.

## Latest independently accepted main

PR328 is normally protected-merged as `6028009f`, tree
`70b4cbe78dde95c1ea4519f60dbbda36f79c133a`. Fresh
[PR42185129610](https://github.com/Apdelrahman1911/parlor/actions/runs/42185129610)
and distinct automatic
[main42193749434](https://github.com/Apdelrahman1911/parlor/actions/runs/42193749434)
pass all eight producers and the optimized Apple Release join. Independent
original XML/log/artifact/source/cleanup readback passes; main receipt SHA256:
`a481e50621ba1ab7370a372979175154b39fbab57228afbee5a789ba778a5bb8`.

Per Desktop host: 2,030 methods (2,027 pass; three established single-JVM LAN
skips). Android: 763 methods per unit variant, 120 GitHub-test methods,
27 API34 native / 3 optimized API35 native methods, and 12 actual process cases
with 24 original native phases. iOS: 809 KMP Simulator / 42 Swift / 457 readiness
methods pass. All 844 release and 73 worker controls pass. All 257 synthetic
PNG files per Desktop host are retained and decoded; only explicitly recorded
scoped original-image reviews are claimed, not manual inspection of every frame.

#329 is resolved by exact locale-effect ownership, seven common regressions,
actual EN/AR Activity relaunch journeys, protected merge and distinct main.
The Android native storage/Home/process acceptance for #253 is integrated.
The separate iOS keyboard-tutorial observer correction passes without longer
waits, repeated input or weakened assertions; original native HID/service-startup
causes in #267/#276 remain unresolved. Earlier failed runs remain failed.

## Phase5 game-UI corrections merged; newer main qualification failed

Four reproduced large-text layout defects are corrected in this focused branch:
[Word Impostor voting](audits/2026-11-06-WORD-IMPOSTOR-LARGE-TEXT.md),
[Ghamza initial/rematch reveal](audits/2026-11-06-GHAMZA-LARGE-TEXT-REVEAL.md),
[Last Light initial hand](audits/2026-11-06-LASTLIGHT-FIRST-ACTION.md), and
[Last Light Arabic exit title](audits/2026-11-06-LASTLIGHT-EXIT-TITLE.md).
Full instructions, accessible descriptions, privacy, game rules and user font
scaling remain. Existing before-scroll/whole-word assertions are strengthened.
Scoped Word30 / Ghamza28 / combined Last Light204 module methods and Detekt
pass; corrected EN/AR original images were inspected. PR330's fresh full
[42201793916](https://github.com/Apdelrahman1911/parlor/actions/runs/42201793916)
and source/22 preselected original-image review passed before protected merge.
Subsequent PR331/333 correct the Android preparation/configuration boundaries,
and their current main passes native Android process acceptance. The new iOS
observer failure above still blocks **whole-main acceptance**; scoped layout
evidence remains valid.

## Open acceptance and external prerequisites

Of the twelve Issues at intake, #285/#308 are closed; ten remain open.
The additional #329 is also closed; new #332 remains open for its whole-main
gate, making **eleven open Issues** in total. The
[acceptance matrix](audits/2026-11-06-OPEN-ISSUE-CI-ACCEPTANCE.md) maps each
remaining requirement, including exact device scenarios; generic green CI
cannot replace those criteria.

- #182/#251/#252/#253/#259/#260 retain recorded native/physical accessibility,
  cross-platform LAN, gameplay, recovery and energy requirements. Positive iOS
  protected persistence also depends on #258.
- #267/#276 retain the external [runner/platform boundary](https://github.com/actions/runner-images/issues/15252).
  No supported deeper HID/keyboard-service correction is available; do not retry
  unchanged probes or count a later passing run as causal resolution.
- #258's held Complete candidate `c3406ec3` has six compiled iOS frontends, not
  positive supported-volume/security qualification. Original strict **0 PASS /
  6 FAIL**, supported-volume save/load/migration/recovery, applicable candidate
  qualification/merge and physical lock/keybag acceptance remain unmet.
- #230 still needs Store identity ownership, credentials/provisioning and
  privacy/legal/release approvals. Store workflows stay disabled.

Phase2 and #312's skills playbook are already complete; do not repeat them.
Physical Phase4 remains owner-reserved and has not started here. No overall
production, original input-cause, security, physical-device or Store completion
is claimed.

## Retained previous checkpoints — historical, not current certification


## Latest qualification and active correction

PR328 remains draft/unmerged. Its full42177783654 iOS producer failed with
809 KMP PASS /39 Swift PASS /1 FAIL: sequential keyboard-tutorial queries
exhausted the unchanged exact-value waiter before its first successful field
snapshot. The [source/evidence correction](audits/2026-11-06-IOS-KEYBOARD-TUTORIAL-OBSERVATION.md)
uses one bounded coherent observation, retains native hittability/single input
and adds two native regressions. It does not resolve the older upstream input
cause. Fresh complete checks on the corrected source and distinct main remain
required; no failed required check is bypassed.

Separately, the [Android process-boundary matrix](audits/2026-11-06-ANDROID-PROCESS-RECOVERY.md)
passed all12 cases/24 original native phases in42182051742. Independent receipt
`ef829bb50e1c916dc2b2b5ae09201787a929899bade122f7634bb7fc4c25b236`
binds exact source/artifacts/process nonces/cleanup. This prepared normal
implementation is now integrated into PR328's same recovery-acceptance scope;
the auxiliary preview workflow is excluded. Full native27+3 and process24,
protected merge and distinct main are pending. #253/#329 stay open; real
admission, positive iOS protected persistence and physical accessibility remain
separate gates.

## Twelve-Issue acceptance audit and active CI work

Current independently accepted main is `705c934b`,
[42150601522](https://github.com/Apdelrahman1911/parlor/actions/runs/42150601522),
all eight producers/optimized Apple join. PR326/327 and scoped #324 are complete.
The [twelve-Issue acceptance matrix](audits/2026-11-06-OPEN-ISSUE-CI-ACCEPTANCE.md)
distinguishes implemented scope, new CI work, physical gates and external
runner/security/credential prerequisites. It is not an all-work-complete claim.

#285 is closed after its missing Intel native control passed42141604588.
PR327/#308 passed full42142636265 (all eight producers and Apple join) and the
real constrained-capacity42143063097 experiment, then protected-merged as
`705c934b`. Distinct main42150601522 finished successfully and independent
source/artifact/cleanup readback passed; #308 is now closed. Receipt SHA256:
`12c9f1adc9ffeb65ee84c81de871584e8a6b8aabaa72de3ed4aeae9c6fc40541`.
The experiment held its reservation from about26.015GiB free before restore
through both Android lanes/upload, not a historical small total filesystem or a
speed benchmark. Ten of the original twelve Issues remain open.

Android native Resume/storage acceptance and the public screenshot-custody
corrections are prepared separately for #253/#259. Actual earlier preview
readback found a 200%-text catalog defect: first-game requirements/Open were
offscreen. The new adaptive layout prioritizes those choices and strengthens
320/390dp EN/AR assertions without shrinking text. These later changes and the
eight native Home methods (six legal-game journeys and two actual deletion-error
live-region checks) still require fresh full/protected/main qualification;
preview success does not qualify them or complete the broad UX/device gates.
PR328 revision04 passed Release3 and actual API34 navigation3/storage7, but
Home8 failed at the first control lookup. The test incorrectly required a
Compose button's native description and action on the same node. Revision05
resolves the exact label's nearest unique action owner, with five additional
native boundary controls; it retains single actions and all outcome assertions.
Corrected preview42165263589 passed19/23: all owner/navigation/storage controls
and all four English Home journeys. Arabic4 pass Cancel/deletion and storage
assertions but fail only at the subsequent Activity-relaunch label. Isolated
42167369595 failed first at unsynchronized test-runner/Koin startup (0.012s).
The fixture now joins Application's main-thread startup turn before graph
resolution. Corrected42169900414 reached the original relaunch boundary:
English actually renders while the preference is Arabic; process/Compose
defaults reverted to English across overlapping old/new Activity lifetimes.
New [#329](https://github.com/Apdelrahman1911/parlor/issues/329) tracks the
equality-only locale-disposal defect. Exact scope ownership now prevents late
old disposal from overwriting a newer owner; seven common regressions and
focused Detekt pass locally. The corrected public-SDK adapter now passes all23
actual API34 methods in [42174962013](https://github.com/Apdelrahman1911/parlor/actions/runs/42174962013),
including all eight English/Arabic Home journeys. Independent original XML,
source/artifact and owned-cleanup readback receipt SHA256:
`503d40a6851009ea8f5ded09aad61f89206628b10257d39dfe634aa4b52b7940`.
This scoped pass does not qualify the full PR or main. Fresh full PR328 checks,
protected merge and distinct main remain pending; #329 stays open. No timeout,
repeated tap or weakened language assertion masks the original failure.
Last Light's fresh EN/AR wrapped-nameplate images were also inspected: insets
and complete names are retained. This scoped visual result is not native play.

Phase2 remains complete. Original native HID/keyboard-service causes in #267/#276
remain open/upstream. #258's reconciled held Complete candidate `c3406ec3` compiles
all six iOS frontends, but original strict0 PASS/6 FAIL, supported-volume positive
acceptance and physical locked-keybag behavior remain unmet. Physical Phase4 is
reserved for the owner. No release, signing or physical success is claimed.

## Historical checkpoints below — not the current execution status

## Source checkpoint before PR326 and outstanding acceptance

At this checkpoint, main `40b02d74ce8e1529120e2a9bf7ee160ccb09e2c2` (PR325) has a
terminal **failed** independent
[42030154806](https://github.com/Apdelrahman1911/parlor/actions/runs/42030154806):
802 KMP Simulator methods pass, but Swift is39 PASS/1 FAIL at Arabic public Name
typing. Seven other producers pass; passing PR325 checks do not replace this
failed main. Latest independently accepted main remains `ffaa001b`,
[42011471187](https://github.com/Apdelrahman1911/parlor/actions/runs/42011471187).

Phase1/#267/#276 remain open: original archives establish cancelled native HID
delivery and delayed keyboard-service insertion, not their deeper platform
causes. Supported upstream correction remains pending at runner-images#15252.
No unchanged native retries or larger assertions are selected. A separately
confirmed application input-ownership correction is published in draft
[PR326](https://github.com/Apdelrahman1911/parlor/pull/326), at `d5c43a3d`;
see the [route ownership report](audits/2026-11-05-CONFIRMED-INPUT-ROUTE-OWNERSHIP.md).
Fresh final-source/protected/main acceptance is pending; #182/#324 stay open.
Subsequent PR326/main evidence is tracked on [#182](https://github.com/Apdelrahman1911/parlor/issues/182).
The new fifteen ownership methods cover explicit EN/AR, not System; their initial
Linux ARM64/Windows passes are not complete protected qualification.

Phase2 is complete: #293/#299/#301 integrations and #312's published skills
playbook must not be repeated. Phase3/#258's existing candidate `2e7de440` has
all six iOS main/test frontends compiled, but original strict0 PASS/6 FAIL,
supported-volume positive protection and applicable native qualification remain
unsatisfied. Physical Phase4 is owner-reserved; Phase5 has not started. No
physical-device success, phase completion or Store release is claimed.

## Earlier independently verified checkpoint — November 4

Main `42efb22ac930447ab841ea1e0a385f50be49fa01`, tree
`77d873600193bda1e5871d2bf9b44b72282a2a01`, is independently qualified by
terminal-success [41793010312](https://github.com/Apdelrahman1911/parlor/actions/runs/41793010312),
all eight producers and the optimized Apple Release join. Receipt SHA256
`b6d3058217d2d677bce80511841c871aec0e580cf991a0ecc305455413665ad7`.
29 Swift/781 KMP Simulator/454 readiness pass without native/readiness skips;
both Android runtime lanes pass3/3, both754-method unit variants pass, all1,996
Desktop methods retain three established LAN skips. Standard free runners,
required architectures, Release optimizations, strict verification and custody
are preserved. PR296/PR300 fixes are reused and protected-merged; scoped
#293/#299/#301/#312/#313 are closed. Skills playbook PR13 is already published.

Phase1 remains open: the iOS26.2 surface/AX-key-plane and invalid-frame observer
correction now passes all15 fresh scoped native methods, including EN/AR
typing/Done/reopen, Last Light and eleven regressions, zero native skips.
[41805623717](https://github.com/Apdelrahman1911/parlor/actions/runs/41805623717)
independently binds frozen a5f0f027 source, actual Debug app and owned cleanup;
all measured public Name/code gaps are16pt. Protected PR/full-check and distinct
resulting-main acceptance remain pending. See the
[keyboard geometry report](audits/2026-11-04-IOS-KEYBOARD-GEOMETRY.md).
Original #267/#276 HID/service-startup causality remains unresolved.
Phase3/#258 is open: original six strict Complete checks remain failed; four
native negative/readback controls pass on the isolated candidate, not positive
Complete/lock-state acceptance. Physical Phase4 remains owner-reserved and
Phase5 has not started. No physical verification or Store release is claimed.

## Retained earlier source-bound checkpoints — not current certification

## Current merged source and qualification

PR311 normally protected-merged as `bda97cde2aaa923b0ecf1adf2e3316c05c059baf`,
tree `25ecb66f1a147516785790f32bf548222a53209f`. Its fresh
[PR41726503501](https://github.com/Apdelrahman1911/parlor/actions/runs/41726503501)
independently passes all eight producers and the optimized Apple Release join:
29 Swift/763 KMP Simulator/454 readiness methods without native/readiness
skips, all1,976 Desktop methods (three established LAN skips), both736-method
Android variants, and the unchanged37-row lint inventory and release gates.
Complete PR receipt `c012804770c5da031a6faa077e59146ea871d43ba036dc4f0ec7de8007bb98c2`.

[Distinct actual-main41737820087](https://github.com/Apdelrahman1911/parlor/actions/runs/41737820087)
is terminal **SUCCESS**, independently qualified at the exact merge/tree above.
All eight producer receipts and the optimized Release join match source,
artifact and owned-cleanup custody. Complete actual-main receipt SHA256:
`a90f3a88c6da443cfa9b2fffab883126996f6cb93a5062f78d7513b3e492163e`.
Scoped CI #308/#310 are closed: pre-build reclamation measured11,529,482,240
bytes (10.74GiB), and fresh official repository inputs retain all37 lint rows.
This is not peak disk usage, a speed benchmark, original input causality or
physical-device/Store acceptance. Earlier failed main364214/d821 runs remain
failed; PR qualification was not substituted for this distinct push. No release.

PR309 corrects the original nested XCTest query-interruption boundary; PR311
fixes #182's reproduced post-Name retained-callback navigation bug and #310's
missing live lint repository inputs. Original Host's HID cancellation and
Arabic keyboard-service delay are distinct unresolved causes, not masked by
those corrections. See the
[input-boundary report](audits/2026-11-03-IOS-INPUT-FAILURE-BOUNDARIES.md).
#267/#276 and Phase1 remain open; #182 physical accessibility stays pending.

## Prepared next-phase fixes — not newer-source qualification

PR296's existing authored-scalar policy/nine authored regressions and PR295's
two Ghamza regressions/reports are reused byte-identically in a clean local
integration with bda97cde. Exact local610c8213/tree421057ed passes fresh strict
`productionCheck allTests`:1,987 Desktop methods (three established LAN skips),
747 Android per unit-test variant,120 GitHub-test methods,795 release controls
(one exact local procfs skip), Detekt/type-aware analysis,37-row lint,optimized
R8,unsigned AAB,shell and inventory gates. Receipt SHA256:
`ad10f767f814f0e2400baca6a4b6d175ce2f839a21d586453a0d4a5e3daceead`.
Documentation updates invalidate declared transport contracts, not this
unchanged authored-policy bytecode; affected checks remain required on final
source. No newer hosted/native, publication or merge is inferred.
PR300's #299/#301 ownership union is also preserved. At fbbf3075/tree5515a709,
fresh complete affected Desktop suites pass306 Mafia/384 Whodunit/176 session
methods, baseline identities plus seven common regressions,zero skips/failures.
Scoped receipt SHA256:
`306b31dae6e83b18d99e7d82b08446db4f0ab3361d3a561e4cc6ce3145645802`.
Its two Desktop-only pointer methods and full hosted/native/current-main
qualification are not certified by that scoped command. PR282 was
already closed as superseded; PR295 closure waits for its qualified replacement.
#293/#299/#301 and #258 remain open. Physical Phase4 is owner-reserved.

## Preserved October31 checkpoints — not current-source certification


## Current verified main and pending Phase 2 integration

Verified `main` is `706e0ecb8766bb8de1671f64e2250c7a53b0bf9c` (PR305),
[distinct automatic run41173438833](https://github.com/Apdelrahman1911/parlor/actions/runs/41173438833).
All eight producers and the optimized Apple Release join were independently
qualified, including23 Swift/763 KMP Simulator/450 readiness methods, zero
native/readiness skips and source/artifact/owned-cleanup custody. Receipt SHA256:
`01f642bfac254e408043319c0bf629695bbc3711a85d0649eac4539449134190`.
This is not physical-device, strict lock-state or Store acceptance.

PR296 has been reconciled with that exact main. Its existing authored-scalar
policy and all nine authored/two Ghamza regressions remain byte-identical to
`40ae511d`; no input workaround, dependencies or diagnostic implementation
is imported. The old41135053853 iOS failures remain failed. New integrated-source
local/native/protected and distinct-main qualification remain pending.
#293 is partly resolved by PR294; only authored-text follow-up remains here.
#267/#276 root causes and #258 security evidence remain unresolved. PR300 and
#299/#301 require their own current-main qualification. Phase4 real-device
acceptance is reserved for the owner's separate campaign; no Store release.

## Prior checkpoint retained below — not newer-source certification

## Current independently qualified main

Latest independently accepted application checkpoint is main
`16d4ecabc74d29690edd22ba278d6bb86d8c70dd`, tree
`079b8cd36021df541b340ff405ed204bf2f3f02f`. Normally protected
[PR303](https://github.com/Apdelrahman1911/parlor/pull/303) fixes queued-event
cancellation ordering. Its separate automatic
[actual-main41158996451](https://github.com/Apdelrahman1911/parlor/actions/runs/41158996451)
qualifies all eight producers and the optimized Apple Release join with exact
checkout/tree/artifact/native/cleanup custody, **23 Swift /759 KMP Simulator
/450 macOS readiness methods**, zero native/readiness skips. Qualification SHA256:
`5a21fa0ffc207e84527b6ec5c0fc94864f8eaf83922e1326100e14df47dd6a32`.
Scoped #302 is closed; the wider overhaul is not complete. This receipt does not
certify changes after that checkpoint, physical devices or Store readiness.

The hosted main run completed in **43m43s** on standard free public runners.
That is this run's observed elapsed time, not a matched-source speedup or proof
of the fastest possible configuration. Checks, architectures and Release
optimizations were preserved. Prior accepted main35288/41118248151 and normally
merged PR294/PR298 retain their source-bound evidence; #297 is already closed.
PR256 was already merged. Do not replay completed integrations or substitute a
PR pass for newer main verification.

## Current unmerged work and failed runs

- [#304](https://github.com/Apdelrahman1911/parlor/issues/304): actual current-main
  coordinator regressions reproduce caller-owned snapshot-buffer corruption:
  **four Desktop methods /two assertion failures /two passing size controls**.
  Reusing a private encoding buffer can overwrite a different recipient's queued
  bytes; later producer mutation can change an in-flight revision's body.
  The isolated correction copies validated public/private bytes before asynchronous
  outbox handoff. This is not an observed shipping-device disclosure: current game
  encoders allocate fresh buffers. Corrected affected suites pass **173 Desktop
  /170 Android per Debug/Release**, zero failures/errors/skips, all earlier
  methods plus four common regressions; plain/type-aware Detekt pass. Final-source
  and fresh hosted/native, protected and actual-main qualification remain required.
  [Source-bound audit](audits/2026-10-31-SNAPSHOT-PAYLOAD-OWNERSHIP.md).
- [Draft PR296](https://github.com/Apdelrahman1911/parlor/pull/296) remains failed
  at `40ae511df882cb29070a94ef3c25f95c1b4ba93e`.
  [41135053853](https://github.com/Apdelrahman1911/parlor/actions/runs/41135053853):
  **21 Swift PASS /2 FAIL**,764 KMP Simulator methods passing, zero skips.
  Arabic Ghamza Host's single settled tap does not transition; English Ghamza
  Join permission Continue fails settlement **before any Continue tap**.
  Seven passing producers and the passing optimized join cannot qualify the run.
- [Draft PR300](https://github.com/Apdelrahman1911/parlor/pull/300) stays failed
  at published `22c67a6c`;41126885894 was not retried. The unpublished local
  #299/#301 ownership union `52bc7a82` / tree `f4c22663` passes fresh strict
  full local gates: **1,950 Desktop /733 Android per Debug/Release /120
  GitHub-test /777 release /450 readiness methods**, established local skips
  only. Exact local receipt SHA256:
  `67d7459296f658b6f2eff3f1c8919d3423244029dd1e08c1f3f29012a1161810`.
  This is not fresh hosted/native, a blind retry, publication or merge.
- [Completed frozen PIN06 experiment41145628399](https://github.com/Apdelrahman1911/parlor/actions/runs/41145628399)
  runs unchanged failed application40ae511d on one standard free `macos-15`
  runner: original, Compose copy and native+Compose copy each **2 PASS**.
  No journey failed, so no failed-only capture executed. Independent readback
  matches1,211 original source hashes, all arm manifests/48 exited-reaped
  commands,239 hosted preflight controls and owned cleanup receipts;63
  in-memory actual-artifact mutations reject. Receipt SHA256:
  `d8800fe4326e568e5aafe84f27dbbb2d9a92d3a78168f05ec38b98d462ebf34d`.
  [Published report](https://github.com/Apdelrahman1911/parlor/blob/59e60c323e0bf9a46cdf97ff07a8f80ce5a6200c/docs/audits/2026-10-30-IOS-PUBLIC-SETUP-PAIR-READBACK.md).
  This scoped pass is **not** original causality, full60-journey neutrality,
  live process re-attestation, a mobile/CI benchmark or PR296/300 clearance.
- #267/#276 and #293/#299/#301 remain open. Draft295's Ghamza evidence,
  draft282's input observers and draft291's hybrid benchmark are unqualified;
  no production dependency, verification threshold or Release optimization is
  weakened. No new Store release or real-device qualification is claimed.

## Earlier accepted checkpoints and investigation history

The dated observations below retain their original source/run identities;
they do not certify the current unmerged corrections.

## Prior accepted checkpoint (PR290)

[PR #290](https://github.com/Apdelrahman1911/parlor/pull/290) normally merged as
`26eb15b630d9348fa5964b012c27a703e6c4fe06`, qualified tree
`c936c0157f571e949bb3ac3fce03c0a576b3e59b`.
[PR40972918577](https://github.com/Apdelrahman1911/parlor/actions/runs/40972918577)
independently qualifies all eight producers/the original optimized Apple Release
join, **23 Swift /716 source-derived KMP Simulator /450 ordinary readiness methods**,
zero macOS skips and exact source/artifact/native/output custody. Qualification
SHA256 `36c1b4e70f39119702afd82013968564c47da982a95c293901fd09373c0c8f27`.

The distinct automatic
[actual-main40979550743](https://github.com/Apdelrahman1911/parlor/actions/runs/40979550743)
independently qualifies that exact merge with the same complete counts/custody;
qualification SHA256
`adba10d36861ac678aeb7d722c8455fef6da022c227d21471571731e6e0efe79`.
This is not PR-pass substitution or certification of newer work. PR289's copied
diagnostic integration and scoped #284 closure remain accepted; original input
causality stays separate. Protections remain active.
PR #256 already merged as `81ee9b7b`; do not replay earlier integrations.

## Application and verification repairs

- [Cold-peer recovery](audits/2026-10-29-COLD-RECOVERY-INTEGRATION.md): selected
  Resume/Leave membership, one foreground startup attempt, explicit Retry.
- [Host-opening intent](audits/2026-10-29-HOST-OPENING-INTENT.md): all six games
  prevent implicit failed Host replay after root recreation.
- [Continuous hard-recovery budgets](audits/2026-10-29-RECOVERY-ELAPSED-BUDGET.md):
  wall rollback and delayed timers cannot renew the120-second recovery window.
- [Readiness copied-input boundaries](audits/2026-10-29-READINESS-COPIED-INPUTS.md)
  and [copy-only diagnostic integration](audits/2026-10-29-INPUT-DIAGNOSTIC-INTEGRATION.md):
  hidden/nested inputs, output symlinks and unregistered suffixes fail closed;
  hash-bound original-file software fixtures work in shallow hosted checkouts.

The [short-grace correction](audits/2026-10-29-CONNECTION-GRACE-ELAPSED.md) is
**merged and independently main-qualified through PR290**; follow
[#252](https://github.com/Apdelrahman1911/parlor/issues/252) for physical-device
acceptance still required. Actual host/peer fault tests reproduce remote
command eligibility and retained validation exceeding15 elapsed seconds when
wall clocks/timers are stale. Immutable elapsed stamps fix those paths and carry
spent time into hard recovery. Combined local `f3784375` / tree `1c165500` passes strict
full gates: 1,901 Desktop (three existing LAN skips),689 Android per Debug/Release,
120 GitHub-test,768 release controls (one platform skip),Detekt/lint/R8/AAB/inventory;
all 450 readiness methods (six Apple-only Linux skips). Its 388.2 seconds uses caches,
not a cold/hosted benchmark. A tree-identical normal local merge `102b38ae` aligns
with `c81f75b4`; old receipts remain bound to `f378`, not relabeled as final-source tests.
That local preparation receipt remains historical; final-source checks, protected
PR290 and distinct actual-main verification above supply accepted-source evidence.

Three fresh real pinned-P2pKit Linux host/peer Resume pairs at `f378` pass, six
natural zero exits, selected seat/game/version, credential rotation/revocation,
terminal delivery and cleanup. Receipt SHA256
`13a16a1d25798ee453e3e8735e2207b14ac26a6fc804888522a01260d5965a5f`.
Preparation explicitly lowers private Gradle workers 2 to 1/adds no-parallel; actual
pair/helper/assertion/deadline source stays unchanged. These surviving same-machine
JVMs/in-memory stores are not phones, short-grace faults, OS sleep, process death,
game reducers or mobile energy measurements.

## Native-input investigation

[Draft PR291 ARM baseline40987141694](https://github.com/Apdelrahman1911/parlor/actions/runs/40987141694)
finishes **failed**,22 Swift PASS/1FAIL: Arabic Egyptian Dominoes Join/name after
the single full typing synthesis. Seven other producers/original optimized Apple
join pass, but the whole run cannot qualify a hybrid benchmark. Separate read-only
[decoder40994699843](https://github.com/Apdelrahman1911/parlor/actions/runs/40994699843)
passes; independent readback matches1,257 original objects/all23 identifiers.
Actually viewed original image/movie samples show empty Arabic name and keyboard,
not the earlier visible QuickPath overlay. These are not native causal proof.
The [shared-UI return regression report](audits/2026-10-30-NAME-INPUT-RETURN.md)
records nine local methods/15 added journeys and an executed input-loss negative
control. Tests are locally prepared, not a shipping keyboard fix or merged
qualification. Keep PR291 draft and #276/#267 open; no blind rerun, longer deadline,
replayed input or hybrid dispatch from a failed baseline.

PR294's additional copy-only input experiments and original failures remain
[source-bound in its prior status](https://github.com/Apdelrahman1911/parlor/blob/b758f25d4f83c0c05e99526f4f2239ce0bd60336/docs/PROJECT_STATUS.md#native-input-investigation).
Their source-set/compiler and bounded-build diagnostics do not qualify shipping
input, erase original failures or certify this integration. Existing #267/#276
remain open; no copied diagnostic code is imported into production here.

[Current-harness40953628450](https://github.com/Apdelrahman1911/parlor/actions/runs/40953628450)
independently matches all three frozen original/Compose/native plans and EN/AR
results:2 PASS per arm, zero failures/skips, owned cleanup receipts and exact
archive custody. ZIP SHA256
`f8ac28ea9a96a6e50d9a72b63b8adef0a32067dc1ac614aca6b8d9a969951537`.
Actual runtime is **iOS 18.5 / 22F77 / iPhone 16 Pro**, Xcode 26.3 / 17C529. Consistent producer
cleanup receipts are not independent live process re-attestation; passing scoped
journeys do not prove failed-only capture, full 60-journey neutrality or causality.

The prior [40940007224](https://github.com/Apdelrahman1911/parlor/actions/runs/40940007224)
remains **22 Swift PASS / 1 FAIL**: English Egyptian Dominoes Join/name fails settlement
before field tap, keyboard, typing or networking; identical frame, enabled true
then false. Shipping name field has no dynamic disabled condition. Read-only
[original xcresult decoder40955026246](https://github.com/Apdelrahman1911/parlor/actions/runs/40955026246)
independently matches1,247objects/all23 Swift identifiers and exports one actually
viewed empty Join screenshot: no keyboard/tutorial/alert/overlay. This rules out
only a visible overlay in that frame, **not** stale-lookup or runtime causality.
No deadline increase, replayed gestures or removed settlement checks. Original
failures remain failed; #267/#276 stay open; PR #282 stays draft/unmerged.

## Outstanding acceptance gates

- **Release:** #230 Store identity/ownership; #258 Strict Complete Protection
  **0 PASS / 6 FAIL**, cause unresolved; signing, legal/security and Store approvals.
  Candidate/promotion workflows remain disabled; no Store publication.
- **Physical recovery:** #251/#252/#253 Android/iOS admission, selected-seat
  restoration/deletion, locked storage, calls/lock/Wi-Fi/process death,
  simultaneous recovery and CPU/RAM/battery/thermal. Standalone host death
  ends the room. A Party host can restore the original room from its protected
  checkpoint on the same installation. Guests rejoin with their existing
  credentials while those credentials and their rejoin windows remain valid.
  An interrupted match returns to the Party lobby with earlier committed results.
- **Six games/UX:** #259/#260 physical LAN/gameplay/accessibility, hidden-information
  isolation, large text/RTL and full resource matrices. No real-device claim.
- **Native/tooling:** #267/#276 input causality/failed-only pipeline/full 60-journey
  neutrality; #284 copied-input integration is closed after actual-main acceptance, as are
  scoped #283/#285. Closed #6 covers separate-process automation, not physical phones.
- **RPC:** reviewed P2pKit 0.7.0-rc3 Maven Central single-connection messaging remains.
  October30 publication/source readback confirms upstream
  [0.8.0-rc8](https://github.com/p2pKit/P2pKit/tree/6c85fdc2977386e572830c243f9aa8bb17d84ec3)
  includes #524; publication is no longer the reason to defer. No comparative
  mobile benefit or qualified replacement graph is established. A separate
  detailed documentation reassessment is locally prepared; the
  [older decision](audits/RPC_AND_LIFECYCLE_2026-10-25.md) retains dated rc7 evidence.

Only standard free public runners (documented 20 total / five macOS ceilings, no allocation
guarantee), no paid infrastructure/additional agents, weakened verification or
Release deoptimization. Local Linux lacks Xcode and physical mobile devices.
Historical checkpoints remain [preserved](archives/README.md), never certificates
for newer source. Source/tests/build wiring take precedence over this checkpoint.
