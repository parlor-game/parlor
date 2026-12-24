# How to add a game

Parlor games are self-contained `commonMain` plugins built solely against
`:shared:game-sdk`. A game owns its rules, state, wire and snapshot codecs,
UI, EN/AR resources, and tests. It does not own room discovery, admission,
reconnect policy, encrypted snapshot storage, or a P2pKit instance. See
[GAME_SDK_ARCHITECTURE.md](GAME_SDK_ARCHITECTURE.md) for the full contract
reference.

## Required module shape

Create `:game-modes:<game-id>`, include it in `settings.gradle.kts`, and apply
`id("parlor.kmp.compose.library")` plus `alias(libs.plugins.kotlin.serialization)`.
In `build.gradle.kts`, depend on `api(project(":shared:game-sdk"))` in
`commonMain`, and `implementation(project(":shared:game-sdk-testing"))` in
`commonTest` and `desktopTest`. Never depend on `:shared:session`,
`:shared:networking`, `:shared:storage`, `:shared:transport-p2p`, or
`:shared:networking-testing`, and never add Kotlin files under `androidMain`,
`iosMain`, or `desktopMain`.

```text
game-modes/<game-id>/
├── build.gradle.kts
└── src/commonMain/
    ├── composeResources/
    │   ├── values/strings.xml
    │   └── values-ar/strings.xml
    └── kotlin/com/parlor/games/<pkg>/
        ├── domain/                 # pure Kotlin state, actions, events, reducer, projections
        ├── protocol/               # GameWireCodec (e.g. VersionedEnvelopeWireCodec)
        ├── snapshot/               # optional ReplaySnapshotCodec & recovery validator
        ├── ui/                     # setup, lobby-settings, and table composables
        ├── di/<Game>Module.kt      # Koin module exporting definition & plugin
        ├── <Game>Definition.kt     # GameDefinition<State, Action, Event>
        └── <Game>GamePlugin.kt     # ParlorGamePlugin<State, Action, Event>
```

Keep `domain/` pure Kotlin: `GameDomainPurityTest` forbids networking, session,
storage, transport, P2pKit, Compose, and `org.koin.compose` imports inside
`domain/`, and forbids host runtime adapters anywhere in `commonMain`.

## Registration contract

1. **Implement `GameDefinition<State, Action, Event>`** with a stable
   kebab-case `GameId`. IDs are protocol and persistence identifiers; renaming
   one is a migration, not copy editing.
2. **Implement pure rules and codecs**: a deterministic reducer, a
   `ProjectionPolicy` separating public, per-player-private, and host-only
   state, a `GameWireCodec` (prefer `VersionedEnvelopeWireCodec` over
   `CanonicalJsonWireFormat`), and a versioned `SnapshotCodec` (such as
   `ReplaySnapshotCodec`) when local resume is supported.
3. **Implement `ParlorGamePlugin<State, Action, Event>`**:
   - Expose `definition`, `protocolVersion`, `accent`, and localized
     `catalogDescriptor()` (`GameCatalogDescriptor`) with an explicit
     `ParlorArtwork` motif. Accent color never chooses game identity, and
     decorative artwork keeps one localized accessible card label/action.
   - Provide `multiplayer: MultiplayerGameFeature<S, A, E>` for LAN play
     (and optional `party: PartyGameFeature<S, A, E>` for Party Playlists).
   - Provide `local: LocalGameFeature<S, A, E>` only if the game supports
     pass-and-play or solo play with real local recovery validation.
4. **Export one Koin module** (`di/<Game>Module.kt`) binding the
   `GameDefinition` and `<Game>GamePlugin` (plus any game-local helpers), and
   add it to `allModules` in
   `composeApp/src/commonMain/kotlin/com/parlor/app/di/AppModule.kt`.
5. **Register one line at the composition root**: in
   `composeApp/src/commonMain/kotlin/com/parlor/app/di/ContentModule.kt`, wrap
   the plugin with `SdkGameShellBinding(get<<Game>GamePlugin>(), hostServices)`
   inside `DefaultGameShellRegistry`. `SdkGameShellBinding` implements
   `GameShellBinding` and `PartyGameShell` generically. `DefaultGameRegistry`
   derives from `GameShellRegistry`, and `GameShellRouter` remains completely
   game-id neutral.

`DefaultGameRegistry` and `DefaultGameShellRegistry` fail fast on duplicate
game IDs at startup and in tests. Adding a game-specific `when` to lobby,
transport, protocol routing, or shared session code is never allowed.

## Multiplayer & local feature hooks

### `MultiplayerGameFeature`

The host shell (`SdkGameShellBinding`, `SdkMultiplayerAdapter`, and
`MultiplayerShellContent`) owns LAN discovery, room-code admission, Protocol 4.3
start barriers, actor authentication, revision ordering, deduplication,
reconnect, pinned rejoin, and privacy epochs. A game plugin supplies only:

- `supportedPlayerCounts`, `defaultModeId`, `defaultSettingsToken`, and
  `wireCodec`;
- `acceptsSettings`, `validRoster` (prefer `RosterPolicy.isValidRoster`),
  `isPlayerAction`, and `isAllowed`;
- `disconnectedPlayers`, `isAborted`, `isCompleted`, `partyMatchWinners`,
  `isRematchAction`, `disconnectedAction`, `reconnectedAction`, and
  `disconnectedSeatPolicy` (`AbortOnGraceExpiry` or `ContinueWithout`);
- optional `readinessPolicy` (`GameReadinessPolicy`), `hostViewMode`,
  `disconnectPresentationMode`, `startAction`, `nextAutomaticHostAction`,
  `roomLifecycleAction`, and `resolveContentIdentity`;
- `validateStartOffer`, `createInitialHostState`, `createPeerPlaceholderState`,
  and optional `recordHostDeal`;
- `PreLobbySetup` (when `hasPreLobbySetup = true`), `LobbySettings`, and
  `Table(session: MultiplayerTableSession<S, A>, modifier: Modifier)`.

`Table` always receives a detached recipient projection (or host projection
when `HostViewMode.HostProjection` is declared), never direct transport
handles. Use `session.host` (`SdkHostServices`) for `clock`, `randomLong()`,
`randomId128()`, `visibility`, `contentPacks`, and `caseCatalog`.

### `LocalGameFeature`

`SdkLocalGameHost` owns encrypted `SnapshotStore` persistence, local controller
lifecycle, retryable save-failure banners, and back/leave handling. A game
plugin supplies only `snapshotEngineVersion`, `snapshotMetadata`,
`validateRestoredSnapshot` (`SnapshotRecoveryValidation.Valid` or
`Incompatible`), `supportsLocalPlayMode`, `Setup`, and
`Table(session: LocalTableSession<S, A>, modifier: Modifier)`.

### UI, privacy & platform helpers

- Use `InPlaceBackHandler` for transient local UI (private reveal, selection,
  or help) so Back dismisses it before the shared Leave confirmation without
  installing another platform Back handler.
- Invalidate transient reveals and callbacks with `privacyEpoch` rather than
  persisting secret UI state in `rememberSaveable`.
- Use shared SDK chrome (`GameScrollFrame`, `GamePanel`, `GameStatusPill`,
  `GameTitleText`, `GameBodyText`, `GameActionButton`, `GameHeaderAction`,
  `GameTickEffect`) plus `:shared:design-system` `ScreenAwakeEffect` and
  `rememberGameFeedbackHost` instead of platform `expect`/`actual` code.

## Minimum acceptance suite

Use `:shared:game-sdk-testing` in `commonTest` and `desktopTest`:

- **`GameSdkContractVerifier`**: call `assertWireCodecRoundTripAndFailClosed`,
  `assertProjectionRedaction`, `assertDisplayScalarBoundaries`, and
  `assertRosterBounds` to verify canonical strict-JSON fail-closed decoding,
  public/private/host-only redaction sentinels, scalar safety, and roster
  bounds.
- **`FakeSdkHostServices`**: test deterministic time, seeds, visibility/privacy
  epochs, content-pack cycling (`FakeContentPackPort`), and case loading
  (`FakeCaseCatalogPort`).
- **`GameUiFrame`** (`GameUiTestFrame.kt`): verify EN/AR strings, narrow and
  enlarged-font viewports, `reachable()` touch targets, `assertFullText()`,
  `assertWordOnSingleLine()`, and `InPlaceBackOwner` behavior.
- Cover every reducer transition, illegal action, actor authority rule,
  deterministic seed replay, snapshot round-trip/incompatibility handling,
  disconnect/reconnect, terminal abort/completion, and rematch.

The non-shipping fixture at
`shared/engine-testing/.../RoundRobinAnnounceGame.kt` and the registry suites
(`GameRegistryExtensibilityTest`, `GameShellRegistryExtensibilityTest`, and
`GameShellRegistryCompositionTest`) prove the platform seam end to end without
a central game branch or networking-core change:

```bash
./gradlew :shared:engine:desktopTest :shared:transport-p2p:desktopTest :composeApp:desktopTest
```

## Shell boundary & definition of done

The app root is a registry-driven dispatcher. `App.kt`, `AppBackPolicy.kt`,
`LocalResumeRouter.kt`, `HomeScreen.kt`, `shell/multiplayer/**`, and
non-binding `shell/game/**` contain no game IDs or game-specific branches.
Three automated gates lock this boundary permanently:

- `GameDomainPurityTest` (`:shared:engine:desktopTest`)
- `TestTransportIsolationContractTest` (`:shared:transport-p2p:desktopTest`)
- `:composeApp:verifyGameShellDispatch`

A new game is complete only when its module can be removed without editing
shared engine, SDK, session, networking, storage, or transport source, and
re-added through `settings.gradle.kts`, its Koin module in `AppModule.kt`, and
its single `SdkGameShellBinding` entry in `ContentModule.kt`.
`productionDesktopCheck`, `productionAndroidCheck`, and `productionAppleCheck`
must all include it.
