# Game SDK architecture

Every Parlor game module (`:game-modes:<game-id>`) is a pure `commonMain` plugin
that depends on `:shared:game-sdk` and nothing in Parlor's host runtime
(`:shared:session`, `:shared:networking`, `:shared:storage`,
`:shared:transport-p2p`, or `dev.p2pkit`). The host application (`:composeApp`)
wraps every `ParlorGamePlugin` in `SdkGameShellBinding`, providing catalog
presentation, LAN multiplayer orchestration, party matches, local pass-and-play
persistence, and platform hardware services through one shared runtime.

## Separation of responsibilities

| Concern | Game Module (`:game-modes:*`) | Host Application (`:composeApp` + `:shared:*` via `:shared:game-sdk`) |
|---|---|---|
| Rules & state | Domain state, actions, events, pure reducer, `ProjectionPolicy`, `GameDefinition` | Generic engine contracts (`:shared:engine`) and immutable `DefaultGameRegistry` |
| Serialization & privacy | `GameWireCodec` (`VersionedEnvelopeWireCodec`) and `SnapshotCodec` (`ReplaySnapshotCodec`) | Bounded frame transport, strict protocol 4.3 framing, atomic public + recipient-private snapshot delivery |
| Multiplayer lifecycle | Roster, settings, action-authority, readiness, and `DisconnectedSeatPolicy` callbacks | LAN discovery, room-code admission, host approval, start barrier, sequencing/dedup, reconnect, and pinned rejoin |
| Local persistence | `LocalGameFeature` setup, table UI, snapshot metadata, and recovery validation | Encrypted/authenticated `SnapshotStore` (Android Keystore, iOS Keychain, owner-only Desktop key) and `SdkLocalGameHost` |
| Party playlists | Optional `PartyGameFeature` (`RulesPreview`, `selectPartySettings`) and winner reporting | Party room orchestration (`ProcessPartySessionOwner`, `PartyMatchContent`) |
| Platform & host services | Consumes `SdkHostServices`, `ScreenAwakeEffect`, `rememberGameFeedbackHost`, `ParlorHashes`, `ParlorRandomIds` | Implements `SdkHostServicesImpl`, lifecycle/privacy epochs, content history store, case repository, and platform `actual`s |
| UI & resources | Setup/lobby-settings/table composables, EN/AR `composeResources`, shared SDK chrome | Home catalog, permissions, back/leave confirmations, `GameShellRouter`, and `SdkGameShellBinding` |
| Testing | Domain, authority, codec, redaction, and UI tests via `:shared:game-sdk-testing` | Cross-module transport/session/shell contracts and architecture guardrails |

## Module dependency graph

```mermaid
flowchart TD
    App[":composeApp (shell, catalog, SdkGameShellBinding)"]
    Games[":game-modes:* (pure commonMain plugins)"]
    Sdk[":shared:game-sdk"]
    SdkTest[":shared:game-sdk-testing (test-only)"]
    Core[":shared:core"]
    Engine[":shared:engine"]
    Design[":shared:design-system"]
    Content[":shared:content"]
    Session[":shared:session"]
    Networking[":shared:networking"]
    Storage[":shared:storage"]
    Transport[":shared:transport-p2p"]
    P2pKit["P2pKit 0.7.0-rc3"]

    App --> Games
    App --> Sdk
    App --> Session
    App --> Storage
    App --> Transport
    Games --> Sdk
    Games -.->|"commonTest / desktopTest"| SdkTest
    SdkTest --> Sdk
    Sdk --> Core
    Sdk --> Engine
    Sdk --> Design
    Sdk --> Content
    Session --> Engine
    Session --> Networking
    Transport --> Networking
    Transport --> Storage
    Transport --> P2pKit
```

`:shared:game-sdk` exposes `:shared:core`, `:shared:engine`,
`:shared:design-system`, and `:shared:content` as `api` dependencies, so game
modules declare a single Parlor project dependency:
`api(project(":shared:game-sdk"))`.

## `:shared:game-sdk` contract reference

| Package | Core contracts | Purpose |
|---|---|---|
| `com.parlor.sdk.module` | `ParlorGamePlugin`, `GameEntryCapability`, `GameCatalogDescriptor` | Single plugin entry point advertising `definition`, `protocolVersion`, accent, catalog copy/artwork, and optional `multiplayer`, `local`, and `party` features. |
| `com.parlor.sdk.multiplayer` | `MultiplayerGameFeature`, `PartyGameFeature`, `MultiplayerTableSession`, `GameStartOffer`, `GameContentIdentity`, `GameLobbySelection`, `DisconnectedSeatPolicy` (`AbortOnGraceExpiry`, `ContinueWithout`), `GameReadinessPolicy`, `GamePendingAck`, `HostViewMode`, `DisconnectPresentationMode` | Game-owned multiplayer rules, wire codec, start-offer validation, initial/placeholder state factories, optional `PreLobbySetup` / `LobbySettings`, `Table` UI, and party-playlist hooks. |
| `com.parlor.sdk.local` | `LocalGameFeature`, `LocalSessionStartRequest`, `LocalTableSession`, `RestoredSnapshotEnvelope`, `SnapshotRecoveryValidation` (`Valid`, `Incompatible`) | Pass-and-play or solo setup, table UI, snapshot metadata, and fail-closed recovery validation hosted by `SdkLocalGameHost`. |
| `com.parlor.sdk.codec` | `GameWireCodec`, `VersionedEnvelopeWireCodec` (`ActionEnvelope`, `PublicEnvelope`, `PrivateEnvelope`), `CanonicalJsonWireFormat`, `ReplaySnapshotCodec` (`ReplaySnapshotPayload`), `SdkWireBounds` | Canonical strict-JSON wire encoding for commands and separated public/private projections, deterministic history-replay authority snapshots, and shared protocol byte ceilings. |
| `com.parlor.sdk.rules` | `RosterPolicy` | Shared player-count, sequential-seat, safe-scalar `PlayerId`, and normalized distinct display-name validation (`MAX_PLAYER_ID_LENGTH = 64`). |
| `com.parlor.sdk.host` | `SdkHostServices`, `GameVisibilityState`, `ContentPackPort`, `ContentPackOption`, `CaseCatalogPort`, `asCaseCatalogPort()` | Injected host capabilities: `clock`, CSPRNG `randomLong()` / `randomId128()`, foreground/privacy-epoch `visibility`, non-repeating content pack history/selector, and validated offline case catalog. |
| `com.parlor.sdk.ui` | `GameTickEffect`, `GameScrollFrame`, `GamePanel`, `GameStatusPill`, `GameTitleText`, `GameBodyText`, `GameActionButton`, `GameButtonTone`, `GameHeaderAction` | Pause-aware periodic timer and responsive, accessible table chrome primitives built on `ParlorTheme`. |

### Shared platform-safe helpers exposed transitively

Game modules never add `androidMain`, `iosMain`, or `desktopMain` source sets.
Platform capabilities live in shared modules exposed transitively by
`:shared:game-sdk`:

| Module & package | Symbols | Purpose |
|---|---|---|
| `:shared:design-system` (`com.parlor.designsystem.platform`) | `ScreenAwakeEffect` (`ScreenAwakeHost`, `LocalScreenAwakeHost`, `ScreenAwakeLeases`) | Per-match foreground screen-awake lease (Android view flag, iOS idle timer; never a wake lock or background entitlement). |
| `:shared:design-system` (`com.parlor.designsystem.platform`) | `rememberGameFeedbackHost` (`GameFeedbackHost`, `GameSoundClip`, `GameFeedbackSettings`, `GameHapticPattern`, `LocalGameFeedbackHost`) | Bounded local game sound and haptic playback with injectable test hook. |
| `:shared:core` (`com.parlor.core.security`) | `ParlorHashes` (`sha256`, `sha256Utf8`, `sha256Hex`, `sha256Utf8Hex`, `constantTimeEquals`) | Cross-platform SHA-256 hashing and constant-work digest comparison. |
| `:shared:core` (`com.parlor.core.security`) | `ParlorRandomIds` (`id128`, `randomLong`, `rejoinToken256`, `randomCharacters`) | Platform CSPRNG identifiers and unbiased entropy helpers. |

## `:shared:game-sdk-testing` TestKit reference

`:shared:game-sdk-testing` is a test-only module consumed in `commonTest` and
`desktopTest` source sets:

| Symbol (`com.parlor.sdk.testing`) | Source set | Purpose |
|---|---|---|
| `GameSdkContractVerifier` | `commonMain` | Reusable negative-case and security verifier: `assertWireCodecRoundTripAndFailClosed`, `assertProjectionRedaction`, `assertDisplayScalarBoundaries`, and `assertRosterBounds`. |
| `FakeSdkHostServices` (`FakeContentPackPort`, `FakeCaseCatalogPort`) | `commonMain` | Deterministic `SdkHostServices` fake with `FakeClock`, seeded RNG, controllable foreground/privacy epoch transitions, in-memory pack history with fault injection, and in-memory case catalog. |
| `GameUiTestFrame.kt` (`GameUiFrame`, `uiPlayers`, `reachable`, `assertFullText`, `assertWordOnSingleLine`, `capturePublicGameFrame`) | `desktopMain` | Compose Desktop UI harness configuring `AppLanguage`, viewport dimensions, `fontScale`, `reducedMotion`, `ThemeMode`, and `InPlaceBackOwner`, plus touch-target, clipping, and public-screen capture helpers. |

## Enforced mechanical guardrails

The SDK boundary is enforced by automated CI gates rather than convention:

1. **`GameDomainPurityTest`** (`:shared:engine:desktopTest`)
   - Dynamically discovers every `game-modes/<name>` module containing a
     `build.gradle.kts`.
   - Enforces pure Kotlin in every game's `src/commonMain/**/domain/`: forbids
     `com.parlor.{networking,session,storage,transport}.*`, `dev.p2pkit.*`,
     `androidx.compose.*`, and `org.koin.compose.*`.
   - Enforces the SDK module boundary across all `src/commonMain/**/*.kt` files
     in every game module and in `:shared:game-sdk`: forbids
     `com.parlor.{networking,session,storage,transport}.*`, `dev.p2pkit.*`, and
     `org.koin.compose.*`.
   - Fails if any game module contains Kotlin files under `src/androidMain`,
     `src/iosMain`, or `src/desktopMain`.
   - Fails if any game module's `build.gradle.kts` omits
     `project(":shared:game-sdk")` or depends on `:shared:session`,
     `:shared:networking`, `:shared:storage`, `:shared:transport-p2p`, or
     `:shared:networking-testing`.
2. **`TestTransportIsolationContractTest`** (`:shared:transport-p2p:desktopTest`)
   - Verifies `:shared:networking-testing` is restricted to `commonTest` of
     `:composeApp` and `:shared:session` (zero game modules).
   - Verifies `com.parlor.sdk.testing` never appears in any shipping source set
     and `project(":shared:game-sdk-testing")` appears only inside
     `commonTest.dependencies` or `desktopTest.dependencies`.
3. **`:composeApp:verifyGameShellDispatch`** (Gradle verification gate)
   - Scans `App.kt`, `AppBackPolicy.kt`, `LocalResumeRouter.kt`,
     `HomeScreen.kt`, `shell/multiplayer/**`, and non-binding `shell/game/**`
     to forbid game-specific dispatch tokens in neutral shell code.
