# Production release gates

Android and iOS are the mobile targets. Desktop supports development/tests and
the separately gated [GitHub distribution channel](GITHUB_DISTRIBUTION.md).
Desktop signing/notarization are mandatory for that production channel, not for
mobile Store validation or an ordinary `productionDesktopCheck`. The separate,
explicitly authorized [public testing prerelease channel](GITHUB_TEST_RELEASES.md)
uses unsigned/ad-hoc Desktop packages and an isolated test-signed Android APK;
it never qualifies those artifacts as signed production releases.

No single Gradle task proves store readiness. Automated gates prove source and
unsigned artifact quality. Signing, devices, privacy forms, and store review
remain separate evidence.

## Automated gates

| Gate | Command | Passing evidence |
|---|---|---|
| Common/domain/desktop tests | `./gradlew productionDesktopCheck` | Every KMP module's `desktopTest` passes; the app's desktop main code compiles as a dependency. |
| Repository test aggregate | `./gradlew allTests` | The explicit root aggregate runs every KMP module's `allTests` task that exists; platform-host limitations are reported by Gradle rather than silently omitted. |
| iOS simulator runtime tests | CI `ios-kmp` on `ubuntu-24.04`: `scripts/apple-linux/gradle-apple.sh ios_simulator_arm64 linkDebugTestIosSimulatorArm64`, then `scripts/apple-linux/run-kmp-tests-x86sim.sh` in a cycle-owned x86sim device (`./gradlew productionIosSimulatorRuntimeTests` remains the Apple Silicon developer equivalent) | Every KMP module's `iosSimulatorArm64` test executable links and runs; new KMP modules join automatically and `check-kmp-test-coverage.sh` rejects an omitted one. This is x86sim-translated simulator evidence only, not native-ARM64 or physical-device evidence. |
| iOS app launch UI test | CI `ios-app-build`, `ios-shard-1`, `ios-shard-2`, and `ios-shard-3` on `ubuntu-24.04`: `scripts/apple-linux/build-ios-simulator-app.sh`, then `scripts/apple-linux/run-swift-host-x86sim.sh --shard 1/3`, `2/3`, and `3/3` | The real SwiftUI wrapper is built once and its complete original Debug XCUITest suite runs across three deterministic shards in fresh x86sim devices, with `apple_runtime_gate` verifying 100% disjoint union coverage: the exported Kotlin controller is instantiated, the Compose home screen renders, the app remains foreground, and no alert appears during the observation window. This is simulator launch evidence, not Local Network permission evidence. |
| Android release | `./gradlew productionAndroidCheck` | Android debug and release unit tests, release Kotlin compilation, R8, unsigned release AAB, `lintRelease`, and the allowlist-enforcing `verifyReleaseLintWarnings` task all pass. |
| Android device runtime | `scripts/android/run_release_managed_device_smoke.sh` | Both lanes are mandatory: black-box launch/settings-I/O/multicast checks on the R8-shrunk Release (API 35), then internal navigator, native recovery-storage and EN/AR Home discard assertions on Debug (API 34, below `List.removeLast` availability). Debug requires 36 methods: navigation 3, native label/action-owner 5, reveal-decision 4, heading 4, storage 7, Home 8, locale/orientation 3, share chooser 1, and status-bar appearance 1; Release retains 3. Native storage uses real Keystore/files/preferences with isolated synthetic records, including deletion, migration, authentication, sibling preservation and reconstructed adapters. Home uses the shipping Activity and accessibility actions with legal Last Light/Mafia/Whodunit fixtures, selected deletion after Activity relaunch and actual deletion-failure/polite-live-region checks. No UI or store is replaced. This is not process-death, physical screen-reader, complete in-game resume or lock acceptance. Separate test source sets avoid retaining test-only APIs in the Store binary; no R8 keep-rule or optimization relaxation is used. Each Linux lane records its own descendant cleanup receipt. |
| Android saved-session process boundary | `python3 -B -m scripts.android.run_resume_process_acceptance --output build/ci-evidence/android-process-acceptance`, inside the existing isolated hosted supervisor after APK build | Twelve actual Last Light/Mafia/Whodunit × EN/AR × local/multiplayer Home cancel/remove cases, each with separate native prepare/verify invocations, real app launch, forced process termination, independent PID absence and a new process nonce. Exact decoded sibling state, unrelated credential, preferences and selected-entry absence must survive. Synthetic membership storage does not prove authenticated admission/rejoin; this is not physical memory-pressure, iOS lock/keybag or TalkBack acceptance. All24 original JUnit outcomes, source/APK/log hashes and owned cleanup are required. |
| iOS KMP release | CI `ios-release-device`/`ios-release-simulator` on `ubuntu-24.04` with the pinned `kotlin-linux-apple` (`./gradlew productionAppleCheck` remains the macOS developer equivalent) | Apple type-aware static analysis passes (compile + Detekt, `./gradlew --stop`, then each link with `--no-daemon --max-workers=1`) and Release frameworks link for `iosArm64` and `iosSimulatorArm64` without concurrent-LTO heap pressure. |
| Unsigned Swift Release wrapper | CI `ios-release-simulator`: the pinned `xtool` builds the arm64 Simulator Release wrapper unsigned | The arm64 simulator `.app` builds, its executable and plist/privacy inputs are inspected with the Linux LLVM tools, and its checksum is recorded. Other Kotlin/Native architectures remain independently linked; neither result is physical-device runtime evidence. |
| Host-independent aggregate | `./gradlew productionCheck` | Desktop/common, Android unit, repository-wide Detekt/static-analysis, shell-dispatch validation, and unsigned Android release gates (including lint warning verification) pass. Apple remains separate `ubuntu-24.04` x86sim/xtool jobs. |
| Release automation security | `./gradlew productionReleaseAutomationCheck` | Candidate/provenance tampering tests, exact-tree/history tests, no-publication tests, workflow contracts, immutable Action pins, pinned ShellCheck/actionlint, and shell/YAML checks pass. |
| Desktop host compatibility | `./gradlew productionDesktopCheck` on Linux x64, Linux arm64, and Windows x64; the Windows job also runs `:composeApp:downloadKotlinNativeDistribution`, and Windows runs `:composeApp:processDebugResources` | Each supported host resolves and executes its real host-selected dependency graph under strict verification. Linux arm64 support is Desktop-only because Kotlin Native does not publish a Linux arm64 host distribution. |
| Exact-candidate aggregate | Full verification: Linux runs `./gradlew productionCheck allTests`; independent `ubuntu-24.04` Apple jobs link and run every KMP `iosSimulatorArm64` test and the complete Swift XCUITest suite in x86sim, and split the complete Apple analysis across the two-architecture Release fan-out, all with strict dependency verification | All five mandatory check groups, their twelve gating producer job definitions (fourteen concrete producer runs including Android matrix lanes), and the three fail-closed joins — including the Debug XCUITest suite and unsigned Release wrapper/package inspection — pass in one full dispatch at the same recorded clean Git SHA. No cross-run/SHA evidence stitching or duplicate common/desktop/Android aggregate on Apple. Apple runtime evidence is `x86sim-translated-linux-x86_64`, not native ARM64. |
| GitHub distribution packaging | `.github/workflows/github-distribution.yml`, rehearsal | Android Release APK, zipped macOS arm64/x64 `Parlor.app`s assembled, ad-hoc signed and independently re-verified on `ubuntu-24.04` (`scripts/release/macos_desktop_linux.py`), Windows x64 MSI and Linux x64 DEB; installed-image/native-graphics/crypto probes (for macOS only on the Linux source image; the macOS launcher itself never runs, see below), notices, checksums and source-bound attestations. Unsigned rehearsal output is not publishable. |
| Public GitHub testing | `.github/workflows/github-test-release.yml` | Explicit build/publish dispatches; five native packages, isolated non-debuggable Android `.test` APK with disposable key and normal-install emulator smoke, exact-source five-check-group verification, closed test manifest and attestations. Public prereleases only, never Latest or signed-production acceptance. |

The root tasks discover KMP modules through the multiplatform plugin. A newly
included game module therefore joins the desktop gate automatically.

Production dependency resolution uses the pinned P2pKit Maven Central
coordinates. Release CI must not use `mavenLocal()`, a sibling checkout, a
repository override, or a developer home repository. Gradle's checked-in
verification metadata is enforced in strict mode by default; generation mode
is prohibited in ordinary CI and release builds.

Automated evidence is attributable only when the command starts and finishes
at the same recorded commit and `git status --short` is empty. A later code or
repository-contract change invalidates that receipt and requires a new run.

The Linux managed-device supervisor gives each runtime invocation a fresh
`ANDROID_AVD_HOME`. After a passing runtime and verified descendant retirement,
it removes only that owned AVD data before the next lane and records actual
allocated/free bytes. Failed runs retain their AVD; test reports and all build
artifacts remain subject to the existing upload-before-output-cleanup policy.
This avoids overlapping API35/API34 writable images without shrinking devices,
skipping tests, changing the GPU mode, or removing SDK/dependency caches.

## External gates

These are `UNVERIFIED` until the release evidence folder contains a dated
receipt:

| Gate | Required receipt |
|---|---|
| Android signing | `./gradlew productionAndroidSigningCheck --no-configuration-cache` with protected credentials, then a signed AAB receipt; Play App Signing enrollment confirmed; key fingerprints recorded out of band. |
| iOS archive/signing | Successful protected `testing-candidate.yml` run on `ubuntu-24.04`: the pinned `xtool` builds the device Release app against the Xcode `27.2` (`27B52`) SDK inputs (physical iOS SDK major `26` or newer), and `scripts/release/ios_candidate_linux.py sign`/`validate` sign it with the distribution certificate and provisioning profile of the intended App Store Connect team. The IPA validator also proves deployment target `16.0`, the stamped SDK identity and device-platform Mach-O metadata. Every verification only rehearses this path with a throwaway identity; it has not yet run with real credentials or been accepted by App Store Connect. |
| Android devices | Canonical `P2P_MANUAL_TEST.md` rows on supported APIs: Android-to-Android in both host directions, three-device play, normal LAN, relevant hotspot topologies, background/foreground, network change, transient resume versus final Leave, host exit, rematch, and repeated sessions. Confirm no Nearby/Location runtime prompt appears. |
| Apple devices | Canonical rows on physical iPhone/iPad pairs and mixed Android/iOS pairs in both host directions, including Local Network denial/Settings recovery, three devices, normal LAN, applicable Personal Hotspot topologies, lifecycle/process death, and repeated sessions. |
| Cross-platform synchronization | All registered games complete on Android host/iOS peer and iOS host/Android peer; simultaneous commands, snapshots, resume, terminal state, and private-state isolation have dated evidence. |
| Signed multiplayer artifacts | Required device rows rerun from Play internal and TestFlight-delivered candidates with artifact build IDs/checksums, not debug installs. |
| Accessibility | TalkBack and VoiceOver passes in EN and AR, 200% text, reduced motion, contrast, touch targets, and RTL. |
| Store/privacy | Final privacy policy/support URLs, Google Data safety, Apple privacy answers/manifest, age-rating questionnaires, export-compliance answer, and reviewer notes approved. |
| Legal | Product distribution license, third-party notices, content rights, trademarks, and dependency licenses approved. |
| Operations | Signed-artifact dependency/network inspection confirms no analytics or crash-upload provider; local `ParlorP2p` diagnostics remain bounded and redacted. Any future provider reopens privacy, consent, retention, and payload testing. |
| GitHub signing/publication | Protected exact-SHA acceptance; real Android key, Developer ID and Accepted/stapled notarization, timestamped Windows Code Signing identity; all five immutable platform variants and exact-source five-check-group qualification. Publication verifies independent certificate pins and downloads every final Release asset. No rebuild, Store upload or unsigned fallback. |

Device or store evidence must never be inferred from a simulator, compiler, or
unit test.

## CI policy

`.github/workflows/production-verification.yml` configures 17 job definitions.
The Android verification graph runs four independent producers (`desktop-android`
for `common-and-package` and `managed-release`, plus `android-debug-apks` feeding
`desktop-android-debug` for `managed-navigation` and `process-restart`) for full
verification. Its join, the Apple Release join, and the Apple runtime join retain
the original required check names. All gating producers and the three joins must
qualify; `ios-ui-flows` is a non-gating x86sim UI-flow lane, and
`seed-gradle-deps` runs on trusted `main` pushes only (with zero secrets) to
publish verified Gradle dependency caches to GHCR.
The five required check groups cover these full producers and joins:

- Linux x64: strict dependency verification, the root `productionCheck` and
  `allTests` aggregates, Android debug/release unit tests, repository-wide
  Detekt, release compilation/R8/lint plus the enforced
  `verifyReleaseLintWarnings` contract, unsigned AAB, merged-manifest
  inspection, and artifact hashes. The managed-device and process-restart lanes
  must also pass, with separate reports and cleanup receipts.
- Linux arm64: the real host-selected Desktop graph and tests. This job does
  not claim Kotlin Native support.
- Windows x64: the real host-selected Desktop graph, tests, Kotlin Native
  distribution download, and Android resource processing through Windows
  `aapt2`.
- Every Apple lane runs on `ubuntu-24.04` with no macOS runner: the pinned
  `ios-linux/darwinkit` v1.2.5 toolchain (`xtool` and `kotlin-linux-apple`),
  LLVM 20 and Swift build the app and frameworks, and darwinkit's `x86sim`
  executes arm64 iOS Simulator binaries under translation. The
  executor is labelled honestly as `x86sim-translated-linux-x86_64`
  (`config/release-policy.json`); nothing in CI claims native ARM64 or a real
  Apple host. The private Xcode `27.2` (`27B52`) SDK inputs arrive from an
  age-encrypted GHCR store through `./.github/actions/linux-apple-setup`, the
  only consumer of the `APPLE_LINUX_AGE_IDENTITY` secret. Decrypted Apple
  material is deleted before any upload and is never cached; only ciphertext is.
- KMP runtime (`ios-kmp`): Linux host, executor and SDK-floor guards, the
  complete native-readiness controls, linkage of every KMP
  `iosSimulatorArm64` test executable, a coverage check that no module was
  dropped, and execution of each one in a cycle-owned x86sim device. The job
  owns only `apple-aggregate`.
- Swift runtime (`ios-app-build`, `ios-shard-1`, `ios-shard-2`, `ios-shard-3`): `ios-app-build`
  compiles the simulator Compose framework and SwiftUI app once with plist/privacy
  checks and publishes only the inspected simulator app and framework (never XCTest
  products) for `ios-shard-1`, `ios-shard-2`, `ios-shard-3`, and `ios-ui-flows`. Each shard runs
  with identical guards, builds `iosAppUITests` locally, and executes its deterministic
  partition of the **complete original** Debug SwiftUI/Compose XCUITest suite on its
  own fresh x86sim device, with JUnit execution, shard verification, and crash
  collection. `ios-app-build` owns `apple-app-build` and each shard owns `apple-ui`.
- The Linux `ios-runtime` join retains the protected check name **iOS simulator
  runtime and Swift host**. All five x86sim runtime lanes (`ios-kmp`, `ios-app-build`,
  `ios-shard-1`, `ios-shard-2`, `ios-shard-3`), their current-source artifact identity, the reviewed
  executor label, exact 100% disjoint XCUITest union coverage across all three shards, and
  successful output cleanup are required. Failed, skipped, cancelled, missing, stale
  or relabelled outputs fail closed.
- Apple Release: two independent `ubuntu-24.04` checkouts with identical
  guards. `ios-release-simulator` compiles and runs `IosSimulatorArm64` Detekt,
  stops Gradle, then builds the unsigned arm64 Simulator Release wrapper with
  `xtool` in a separate `--no-daemon` JVM, and inspects its plist/privacy,
  notices, identity, version and Mach-O metadata with the Linux LLVM tools.
  `ios-release-device` runs `IosArm64` plus shared Apple-metadata Detekt, stops
  Gradle, then links optimized `iosArm64` in a single-worker `--no-daemon` JVM
  with swap as a safety net, builds the unsigned device Release app, and
  rehearses the candidate sign/IPA/validation path. Together the two lanes
  cover every task of the local `productionAppleStaticAnalysis`, which the
  Kotlin overlay cannot run as one invocation on Linux. The Linux `ios-release`
  join retains the original required check name and rejects any unsuccessful,
  skipped, cancelled, missing-custody or differing-source lane. The local
  `productionAppleCheck` stays unchanged for macOS developers.

Both runtime groups are independent of all Release workers. No parallel LTO
links share one JVM. KMP evidence is `ios-runtime-verification`, app-build
evidence is `ios-app-build-verification`, Swift shard evidence is
`ios-swift-verification-shard-{1,2,3}`, and their join retains
`ios-runtime-gate-verification`. Simulator Release package evidence remains
`ios-release-verification`, with distinct device
(`ios-release-device-verification`) and Release-join records. Every lane keeps
source/run/job ownership and cleanup receipts. `ios-kmp` owns
`apple-aggregate`, `ios-app-build` owns `apple-app-build`, the Swift runtime
shards own `apple-ui`, and the simulator Release job owns `apple-wrapper`. The
device Release job owns `apple-static-analysis` and `apple-aggregate`. Its
evidence includes the Detekt reports and both cycle receipts. Every cycle
immediately stops Gradle and retires owned resources. Successful upload custody
precedes output deletion and publication of lane identity. Dependency caches
never restore workspace outputs or verification reports, and only protected
`main` pushes write them.

The workflow deliberately labels framework linkage separately from executable
simulator runtime tests. A successful link is not reported as a runtime test.
Every full job prints the checked-out SHA and fails if the checkout is dirty.
All five mandatory checks, all twelve gating producer job definitions (fourteen
concrete producer runs), and the fail-closed joins must succeed against one
frozen source in the same full dispatch; focused or historical passes cannot
fill a missing full job.

The workflow has read-only repository permission and receives no signing or
Store secrets on pull requests. Signed delivery and promotion use the separate
manual protected-environment workflows defined in
[`RELEASE_AUTOMATION.md`](RELEASE_AUTOMATION.md). Candidate creation builds once
on `testing`; external and production workflows promote recorded Store IDs and
contain no mobile compilation/signing command.

Action revisions and the actionlint/ShellCheck/bundletool release checksums are
locked in source and mechanically enforced. Review their official release pages
before updating:

- <https://github.com/actions/checkout/releases>
- <https://github.com/actions/setup-java/releases>
- <https://github.com/actions/upload-artifact/releases>
- <https://github.com/actions/attest-build-provenance/releases>
- <https://github.com/rhysd/actionlint/releases>
- <https://github.com/koalaman/shellcheck/releases>
- <https://github.com/google/bundletool/releases>

Dependabot proposes action updates. Updating an action still requires its
release/security notes and CI result to be reviewed.

## Coverage removed with the macOS runners (2026-12-11)

CI moved off macOS runners. These Mac-host-only checks were removed rather than
ported, and no Linux job replaces their evidence:

- `desktop-macos-x64` (former required check **Desktop and Kotlin Native strict
  verification (macOS x64)**): the real macOS x64 host-selected Desktop graph,
  its tests, the Kotlin Native distribution download, and the failure-only
  macOS network evidence. macOS Desktop host compatibility is no longer
  qualified by CI.
- `ios-protection-probe` (**iOS strict protection diagnostic**) and its
  `protection-host-only` selection: the standalone same-inode protection and
  loaded-image attribution diagnostics.
- `darwin-host-capability`: native process identity, tracking, and
  audit-token-bound cleanup on both free macOS host architectures.
- The macOS labs `apple-debug-and-swift-lab`, `ios-input-investigation`,
  `ios-release-tuning-lab`, and `native-link-lab`, which were never required
  checks. Their recorded results remain in
  [`CI_PERFORMANCE_LAB.md`](CI_PERFORMANCE_LAB.md).
- The focused `native-preflight`, `native-evidence` and `native-process-probe`
  dispatch scopes and their `native_selection` input, which ran the
  native-continuation and process-probe diagnostics in the macOS `ios` job. Those
  Darwin-only tools (`darwin_worker_identity`, `native_continuation`,
  `native_process_probe`, `owned_ci_simulator`) and the Xcode/XCUITest readiness
  harness they drove (`scripts/verification/ios-readiness`,
  `ios-input-boundaries`, `ios-os-recovery`, `ios-settings-sheet`) were deleted;
  `ios-kmp` no longer runs their control tests. Their history is under
  `remediation-runs/` and `docs/audits/`.
- Native Apple-silicon execution. The KMP and Swift runtime lanes now execute
  arm64 Simulator binaries under x86sim translation on Linux x86_64 (executor
  `x86sim-translated-linux-x86_64`), not on Apple hardware; timing, memory and
  CoreSimulator-specific behaviour are not native-ARM64 evidence.
- Xcode-built products. The app, XCUITest bundle and Release wrapper are built
  by `xtool`, `kotlin-linux-apple` and x86sim's Swift Build `xcodebuild`, not by
  Xcode on macOS. The App Store candidate is signed by `xtool sign` (embedded
  `rcodesign`) instead of `xcodebuild -exportArchive`/`codesign`.
- macOS Desktop packaging on a Mac. Compose cannot build a foreign-OS app image,
  so `macos_desktop_linux.py` assembles `Parlor.app` from the Linux Compose image,
  the verified macOS Skiko runtime, a runtime cross-linked by the pinned Linux
  `jlink` from the pinned macOS Temurin `jmods`, and jpackage's own macOS
  launcher. Lost: the packaged launcher and its crypto/native-graphics probe are
  never executed (no macOS host); Gatekeeper `spctl` assessment is replaced by
  notarization acceptance and the stapled ticket (`rcodesign`); the distribution
  is a zipped `.app`, not a DMG.
- Native Apple-hosted LAN interoperability. The hosted installed-app suite now
  runs mixed Android + iOS (`x86sim`) distributed rosters on `ubuntu-24.04` over
  a veth (`uilan0`/`uilan1`) + `X86SIM_MDNS_WIRE` overlay in both host
  directions (`android`, `ios`, `both`, and `android-only`), replacing the
  earlier macOS simulator LAN lab. That hosted evidence is still
  `x86sim-translated-linux-x86_64`, not physical Wi-Fi or Personal Hotspot
  interoperability; physical mixed Android/iOS LAN play remains an external
  physical-device gate (`P2P_MANUAL_TEST.md`).

Any release claim that depends on this coverage needs separate physical-Mac
evidence.
