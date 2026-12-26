# CLAUDE.md

This file gives repository guidance to Claude Code and other contributors.
Production source and executable tests are authoritative. Historical plans and
audit ledgers are evidence only.

## Product and release scope

Parlor is a Kotlin Multiplatform + Compose Multiplatform party-game container.
Android and iOS are shipping targets; Desktop is a development and deterministic
test target. The application contains six game modules:

- Whodunit, with bundled English/Arabic cases and Classic Vote / Elimination modes;
- Mafia, with local and same-LAN multi-device play;
- Last Light, a 2–6-player bluffing card table;
- Egyptian Dominoes, a 2–4-player double-six table;
- Ghamza, a 3–12-player physical-wink secret-role game;
- Word Impostor, a 3–12-player secret-word question and voting game.

All six use host-authoritative same-LAN multiplayer over P2pKit. Whodunit,
Mafia and Last Light additionally support local play; the three newer games
offer Host/Join only. Their rules and privacy decisions are documented in
`docs/THREE_GAMES_INTEGRATION.md`.
Public-internet play, raw-IP/manual connection, spectators, and host
migration are intentionally unsupported. Physical-device, signed-store,
accessibility, privacy, legal, and operational evidence remain external release
gates even when the automated build is green.

Use these current documents before non-trivial changes:

- `docs/PRODUCTION_ARCHITECTURE.md`
- `docs/RELEASE_GATES.md`
- `docs/P2P_MANUAL_TEST.md`
- `docs/HOW_TO_ADD_A_GAME.md`
- accepted decisions under `docs/adr/`

Use `docs/PROJECT_STATUS.md` for the current execution checkpoint and remaining
gates. Original architecture/game-design plans and phase reports are preserved
under `docs/archives/history/`; superseded handoffs are under
`docs/archives/handoffs/`. They are not current behavior contracts; the
`docs/archives/README.md` index explains original-path references.

## Toolchain

- JDK 21
- checked-in Gradle 9.7.1 wrapper
- Android `compileSdk = 37`, `targetSdk = 36`, `minSdk = 26`
- minimum iOS 16
- P2pKit 0.7.0-rc3, pinned in `gradle/libs.versions.toml` and strict dependency
  verification metadata

Always use `./gradlew`. Do not add `mavenLocal()`, a sibling P2pKit composite
build, or an unverified repository override.

## Verification entry points

```bash
# Local development
./gradlew :composeApp:installDebug
./gradlew :composeApp:run

# Host-independent automated release gates
./gradlew productionCheck allTests --dependency-verification=strict

# Apple static analysis and release framework linkage (local Mac; CI runs the
# same tasks on ubuntu-24.04 through scripts/apple-linux/gradle-apple.sh)
./gradlew productionAppleCheck --dependency-verification=strict

# Protected signing gate; requires real release credentials
./gradlew productionAndroidSigningCheck --no-configuration-cache
```

`productionCheck` includes Desktop/common tests, Android debug/release unit
tests, release compilation, lint policy, R8/AAB creation, shell dispatch, and
repository-wide static analysis. `productionAppleCheck` links the supported
iOS release frameworks; linkage is not runtime validation. See
`docs/RELEASE_GATES.md` for the exact current matrix and external gates.

CI has no macOS runners. Every Apple job runs on `ubuntu-24.04` with the pinned
unified `ios-linux/darwinkit` toolchain (one AppImage serving `xtool` and
`x86sim`, plus its `integrations/kotlin-linux-apple`), using an
age-encrypted Xcode SDK input store that only `./.github/actions/linux-apple-setup`
may decrypt (secret `APPLE_LINUX_AGE_IDENTITY`). Its runtime evidence is labelled
`x86sim-translated-linux-x86_64`; never relabel it as native ARM64, and never
upload or cache decrypted Apple inputs or XCTest products. The Mac-host-only
coverage this gave up is listed in `docs/RELEASE_GATES.md`. The split
`ios-linux/ios-on-linux`, `ios-linux/x86sim`, `ios-linux/xtool` and
`ios-linux/ios-linux-qualification` repositories are archived: never pin or file
on them. File Darwin/iOS/macOS SDK, Swift/Xcode/KMP build, packaging, signing,
xtool, kotlin-linux-apple or x86sim defects on `ios-linux/darwinkit`, and
UI-automation defects on `ui-test-actions/ui-test-actions`, rather than working
around them silently; a necessary workaround stays narrowly scoped and links its
issue. Never file on third-party upstream repositories.

The iOS App Store candidate (`scripts/release/ios_candidate_linux.py`) and the
macOS Desktop apps (`scripts/release/macos_desktop_linux.py`, zipped `.app`,
`rcodesign`) are also built and signed on Linux. Verification only rehearses
them with throwaway identities; real signing, notarization and Store upload
stay behind the protected environments and explicit authorization. Darwin-only
diagnostics and the Xcode readiness harness were removed; do not reintroduce
macOS runners, `xcodebuild`/`xcrun` steps or `continue-on-error` to get green.

## Architecture invariants

The dependency graph points inward toward pure shared contracts:

- `:shared:core` contains common IDs, results, time, randomness, logging, and
  versioning;
- `:shared:design-system` contains shared Parlor UI tokens, typography,
  surfaces, and reusable shell/table components;
- `:shared:engine` contains generic game/reducer/projection contracts and may
  not import UI, DI, transport, storage, or a game module;
- `:shared:engine-testing` is a non-shipping extensibility fixture;
- `:shared:game-sdk` defines the shared `ParlorGamePlugin` and
  `SdkGameShellBinding` integration contracts between game modules and the app
  shell;
- `:shared:game-sdk-testing` is the non-shipping SDK test fixture;
- `:shared:networking` defines the versioned transport-independent wire and
  room contracts;
- `:shared:networking-testing` is the non-shipping in-memory transport fixture;
- `:shared:session` owns local controllers and host/peer authority semantics;
- `:shared:transport-p2p` is the only module allowed to import P2pKit;
- `:shared:storage` owns settings and protected snapshot storage;
- `:shared:content` owns case envelopes, repository contracts, and validation;
- `:shared:content-testing` is the non-shipping content fixture module;
- `:game-modes:whodunit`, `:game-modes:mafia`, `:game-modes:last-light`,
  `:game-modes:egyptian-dominoes`, `:game-modes:ghamza` and
  `:game-modes:word-impostor` own their rules, projections, codecs and UI;
- game bindings (`ParlorGamePlugin` / `SdkGameShellBinding`) at the composition
  root adapt those contracts to the existing multiplayer coordinators, without
  changing shared transport/session code;
- `:composeApp` owns catalog/shell/navigation composition, DI, and platform
  entry points.

Game modules depend on shared contracts, never on P2pKit. Shared modules never
depend on a shipping game module. The app shell composes both sides through
`GameShellRegistry` (`ParlorGamePlugin` / `SdkGameShellBinding`). The
non-shipping fixtures in `:shared:engine-testing`, `:shared:game-sdk-testing`,
`:shared:content-testing`, and `:shared:networking-testing` prove registration,
content, and transport-isolation boundaries without entering production
catalogs.

Konsist tests in `:shared:engine:desktopTest` enforce engine purity and absence
of Whodunit coupling. Detekt is applied repository-wide by the root build and
is part of `productionCheck`; do not add blanket baselines or broad
suppressions.

## State, authority, and privacy

Reducers are pure and topology-agnostic. `SessionController` is the I/O
boundary used by both local and multi-device flows. The host is the only
canonical multiplayer reducer owner. A peer command must pass authenticated
transport identity binding, protocol/session/game checks, sequence and command
deduplication, expected-revision validation, actor authorization, and reducer
validation before mutation.

Game state is separated into public, per-player private, and host-only data.
Peer snapshots contain a public projection plus exactly the receiving player's
private projection. Never serialize a host projection, role map, room secret,
rejoin credential, security key, or another player's private slice to a peer,
log, error, preview, or accessibility label.

## Content and persistence

Production content is bundled and offline-only. Whodunit JSON resources live
under `game-modes/whodunit/src/commonMain/composeResources/files/cases/` and
are enumerated by `BundledWhodunitCatalog`; an executable contract keeps the
resource set and catalog identical. Production uses
`OfflineRemoteCaseDataSource`; Ktor `MockEngine` appears only in tests. Every
case still passes the common envelope validator and the Whodunit payload
validator before use.

Persisted game snapshots use authenticated, platform-protected storage and
game-owned strict recovery validation. Multiplayer rejoin credentials use the
platform secure-storage adapter and are distinct from local game snapshots.
Do not normalize corrupt or reducer-impossible state into a different game.

## Change discipline

- Preserve unrelated and uncommitted work.
- Add a regression test for each correctness defect where practical.
- Preserve `CancellationException` across broad error boundaries.
- Keep queues, payloads, retries, diagnostics, and ledgers explicitly bounded.
- Do not add optimistic peer mutations or blindly retry non-idempotent actions.
- Do not weaken tests, dependency verification, static analysis, lint policy,
  privacy boundaries, or release gates to obtain a green build.
- Keep implementation commits coherent and recoverable; never publish or sign
  without explicit authorization.
