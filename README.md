# Parlor

Parlor is a Kotlin Multiplatform party-game container for Android and iOS.
It contains six game modules:

- **Whodunit** — bundled English/Arabic cases, with Classic Vote and
  Elimination modes.
- **Mafia** — a host-authoritative social-deduction game.
- **Last Light** — PartyDeck's Standard card-bluffing table for 2–6 players.
- **Egyptian Dominoes** — a physical-style double-six table for 2–4 players.
- **Ghamza** — private roles and in-person wink play for 3–12 players.
- **Word Impostor** — secret words, questions, voting and guesses for 3–12 players.

All six support same-LAN multi-device play through P2pKit. Whodunit, Mafia
and Last Light also support local play; the three additions offer Host/Join
with a private device for each player. See the
[three-game rules and integration guide](docs/THREE_GAMES_INTEGRATION.md).
Desktop supports development/tests and a separately gated
[Android/macOS/Windows/Linux GitHub distribution pipeline](docs/GITHUB_DISTRIBUTION.md).
Unsigned package rehearsal is not signed-release or physical-device approval.
Room-code entry uses LAN discovery; raw-IP/manual endpoint connection,
public-internet rendezvous/NAT traversal, relay, spectators, and host migration
are not supported in the first release. Hotspot behavior remains a
device/OS/topology-specific physical release gate, not a universal promise.

Start with the [documentation index](docs/README.md) and
[current project status](docs/PROJECT_STATUS.md). The current architecture and
release contracts are documented in:

- [`docs/PRODUCTION_ARCHITECTURE.md`](docs/PRODUCTION_ARCHITECTURE.md)
- [`docs/GAME_SDK_ARCHITECTURE.md`](docs/GAME_SDK_ARCHITECTURE.md)
- [`docs/adr/0001-game-module-registration.md`](docs/adr/0001-game-module-registration.md)
- [`docs/adr/0002-manual-endpoint-connection.md`](docs/adr/0002-manual-endpoint-connection.md)
- [`docs/HOW_TO_ADD_A_GAME.md`](docs/HOW_TO_ADD_A_GAME.md)
- [`docs/P2P_MANUAL_TEST.md`](docs/P2P_MANUAL_TEST.md)
- [`docs/P2PKIT_MAVEN_PROVENANCE.md`](docs/P2PKIT_MAVEN_PROVENANCE.md)
- [`docs/RELEASE_GATES.md`](docs/RELEASE_GATES.md)
- [`docs/RELEASE_AUTOMATION.md`](docs/RELEASE_AUTOMATION.md)
- [`docs/PRIVACY_AND_COMPLIANCE.md`](docs/PRIVACY_AND_COMPLIANCE.md)

Historical plans, audits, and handoff checkpoints are indexed under
[`docs/archives/`](docs/archives/README.md); they are not current contracts.

## Requirements

- JDK 21
- Android SDK 37 (`compileSdk = 37`, `minSdk = 26`, `targetSdk = 36`)
- Apple builds run on Linux (`ubuntu-24.04`) with the pinned [`ios-linux/darwinkit`](https://github.com/ios-linux/darwinkit) toolchain (`xtool`, `x86sim`, `kotlin-linux-apple`) against policy-pinned Xcode 27.2 (`27B52`) SDK inputs; minimum deployment target iOS 16. A local Mac with Xcode remains a supported development host
- P2pKit 0.9.2 from Maven Central

The checked-in Gradle 9.7.1 wrapper is the build entry point.

## Dependency provenance

Production and local builds resolve the pinned P2pKit modules directly from
Maven Central:

```kotlin
io.github.p2pkit:p2p-core:0.9.2
io.github.p2pkit:p2p-transport-lan:0.9.2
```

The build does not use `mavenLocal()`, a sibling checkout, or a repository
override. Keep both P2pKit modules on the same pinned version. Strict Gradle
dependency verification pins the reviewed release bytes; see the provenance
receipt before changing the coordinate or any checksum.

## Run

```bash
# Android device or emulator
./gradlew :composeApp:installDebug

# Desktop development target
./gradlew :composeApp:run
```

For iOS, open `iosApp/iosApp.xcodeproj`, select a local development team, and
run the app from Xcode.

## Production verification

```bash
# All common/desktop tests plus unsigned Android release bundle and lint
./gradlew productionCheck

# Release Kotlin frameworks for physical iOS and Apple-silicon simulator
./gradlew productionAppleCheck
```

These commands prove local source and unsigned-artifact quality. Store signing,
physical two-device networking, accessibility with TalkBack/VoiceOver, store
privacy forms, and provider configuration remain explicit external gates; see
`docs/RELEASE_GATES.md`.

## Project layout

```text
parlor/
├── build-logic/                  # Gradle convention plugins
├── composeApp/                   # Shared Compose app and platform entry points
├── iosApp/                       # Thin Xcode wrapper
├── game-modes/
│   ├── whodunit/                 # Rules, protocol adapter, UI, assets, tests
│   ├── mafia/                    # Rules, protocol adapter, UI, assets, tests
│   ├── last-light/               # Standard card table, rules, adapters, recovery
│   ├── egyptian-dominoes/        # Double-six rules, animated table, codecs, tests
│   ├── ghamza/                   # Private roles, wink reports, final guess
│   └── word-impostor/            # Bilingual topics, questions, votes, word guesses
├── shared/
│   ├── core/                     # IDs, results, time, randomness, and versioning
│   ├── design-system/            # Tokens, components, localization, motion
│   ├── engine/                   # Generic game contracts and registry
│   ├── engine-testing/           # Non-shipping extensibility fixture
│   ├── game-sdk/                 # Shared plugin, wire/replay codec, and UI contracts
│   ├── game-sdk-testing/         # Non-shipping SDK verifier and UI test harness
│   ├── session/                  # Local and host-authoritative session logic
│   ├── networking/               # Versioned transport-independent protocol
│   ├── networking-testing/       # Non-shipping in-memory transport fixture
│   ├── transport-p2p/            # The only P2pKit adapter
│   ├── content/                  # Bundled offline content and validation
│   ├── content-testing/          # Non-shipping Ktor remote case test adapter
│   └── storage/                  # Settings and protected snapshots
└── docs/                         # Rules, ADRs, test matrices, release runbooks
```

Game modules do not import P2pKit. Discovery, admission, reconnect, ordering,
deduplication, and terminal behavior belong to shared session/networking code.
The non-shipping second-game fixture proves that a definition can be registered
and exercised without changing that networking core.
