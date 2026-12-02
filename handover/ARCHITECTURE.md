# Architecture, toolchains and operating rules

## Source of truth

Read [AGENTS.md](https://github.com/parlor-game/parlor/blob/396bc2cc3d367071fd9cb54f4be71fbef84c1468/AGENTS.md), [Production architecture](https://github.com/parlor-game/parlor/blob/396bc2cc3d367071fd9cb54f4be71fbef84c1468/docs/PRODUCTION_ARCHITECTURE.md), [release gates](https://github.com/parlor-game/parlor/blob/396bc2cc3d367071fd9cb54f4be71fbef84c1468/docs/RELEASE_GATES.md), [game registration guide](https://github.com/parlor-game/parlor/blob/396bc2cc3d367071fd9cb54f4be71fbef84c1468/docs/HOW_TO_ADD_A_GAME.md), [archive index](https://github.com/parlor-game/parlor/blob/396bc2cc3d367071fd9cb54f4be71fbef84c1468/docs/archives/README.md). Use executable pins when old prose differs. The original GitHub owner was Apdelrahman1911. This is the same transferred repository. Historical URLs can redirect.

## Module map and invariants

- `:composeApp` owns the application shell, catalog, setup, navigation, composition-root game registration, DI and application/permission/lifecycle boundaries. `verifyGameShellDispatch` guards against per-game coupling in `App.kt`, `AppBackPolicy.kt`, `LocalResumeRouter.kt`, `HomeScreen.kt` and shell multiplayer files. Register additional games by a module and its binding. Do not add game-specific branching to generic session or transport.
- `:shared:core` and `:shared:engine` provide domain primitives, game definitions, pure reducer contracts and projections. Games are Egyptian Dominoes, Ghamza, Last Light, Mafia, Whodunit and Word Impostor. Rules and codecs belong in `game-modes/<game>`. `shared:engine-testing` and `shared:networking-testing` supply test fixtures and stay out of shipping dependencies.
- `:shared:session` sets local and authoritative multiplayer state. The host alone applies gameplay commands, revisions and outcomes. Peers admit one expected snapshot/credential envelope, never mutate canonical state optimistically and never silently retry rejected non-idempotent actions. Command completion and Party score replay must deduplicate stable identifiers.
- `:shared:networking` defines transport-independent envelopes. Standalone wire is exactly **4.3** and current Party wire is exactly **5.2** in `PartyProtocol.kt`. #360 initially introduced Party 5.0, so cite the tested version when reading a historical log. Game IDs are canonical, kebab-case and persisted. Keep game identity, game version, protocol version and room-instance identity as distinct validation dimensions. Payload ceilings in `Protocol.kt` are 32 KiB commands, 256 KiB snapshots, 8 KiB control and 272 KiB room frame.
- `:shared:transport-p2p` alone imports P2pKit. Discovery is same LAN and game scoped, sockets authenticated/encrypted. No raw IP/manual join, spectator or public internet mode. A wrong-game peer must fail before host approval. Room codes/invitations must not redirect across versions or rooms. A standalone room owns one game. A persistent Party explicitly starts matched games with fresh match IDs on one authorized roster. Same-install host restart restores a protected between-matches checkpoint. No player migration or replay of an active gameplay reducer on a new host.
- Start is prepare → Ready quorum → immutable commit → commit acknowledgement. Start ID is stable through replay. A peer installs a validated initial projection before gameplay. A commit acknowledgement is delivery evidence and does not roll back commit. A host projects public plus the recipient’s private slice, never raw host or another recipient’s secret state. Recipient validators reject inconsistent payloads before publishing UI state. Only the game’s authorized disclosure policy determines what can be shown.
- `:shared:storage` separates settings, protected authenticated snapshots and rejoin credentials. Recover and remove only authorized records. Preserve fail-closed behavior under authentication or protection failure. `:shared:content` is the offline bundled-content foundation. `:shared:design-system` holds reusable typography/adaptive controls. Native host interfaces must honor locale, sizes and accessibility, no artificial title or secret accessibility text.

## Toolchain and configuration

- Use JDK 21 and repo `./gradlew` (8.13). Kotlin **2.4.10**, Compose Multiplatform **1.10.3**, Compose Material3 **1.9.0-beta03**, Navigation3 runtime **1.0.0**, UI **1.0.0-alpha06** (still publishes iosX64), Koin **4.0.0**, Ktor **3.0.3**, coroutines and serialization **1.11.0**, datetime **0.7.1**. Android AGP **8.13.2**, min SDK **26**, compile/target **36**, separate lint **9.1.1** and R8 **9.1.41**. Audit pins in `gradle/libs.versions.toml`. Do not move Kotlin or Compose for cosmetic reasons or weigh timing alone against compatibility.
- `p2p-core` and `p2p-transport-lan` use **0.7.0-rc3** together from Maven Central. No mavenLocal, sibling composite, bin override or blind verification-metadata regeneration. Qualification of a later release is an independent tracked task. See [provenance](https://github.com/parlor-game/parlor/blob/396bc2cc3d367071fd9cb54f4be71fbef84c1468/docs/P2PKIT_MAVEN_PROVENANCE.md).
- Swift imports dynamic `ComposeApp` framework from `iosApp/iosApp.xcodeproj`. Store-qualified Xcode **26.3 / 17C529**, iOS deployment target **16**, no CocoaPods. Verify device ARM64 and Simulator ARM64/x64 Release separately, plus real runtime lanes.
- Managed Android Release uses Pixel 2 / API 35 / Google x86_64 image revision 9 per release policy. Navigation/restart API 34 image revision 14 appears in release policy. Inspect workflow effective renderer/profile per lane. Swift and KMP runtime are separate producers.
- `config/parlor-version.xcconfig` is sole release version/build source. `config/release-policy.json` and executable identity checks use **me.parlor.android** and **me.parlor.ios** with `.debug` companions. Old collision `com.parlor.app` refers to retired Store identity, although it can still appear as Kotlin package/activity and in stale AGENTS wording. #230 remains `store_ownership_unverified` for both IDs. Do not re-enable disabled candidate/promotion gates or publish.
- GitHub Android/iOS/desktop distribution packages and production fixtures do not qualify Store, signature ownership or supported protection volumes. Test automation repos are separate upstreams. Pin audited controller commits per lab, do not assume latest version solves a specific native fault.

## Commands and source paths

```bash
./gradlew :composeApp:run
./gradlew :composeApp:installDebug
./gradlew :game-modes:whodunit:desktopTest --tests '*FooTest*'
./gradlew :shared:session:desktopTest
./gradlew productionDesktopCheck
./gradlew productionCheck
./gradlew allTests --dependency-verification=strict
./gradlew productionAppleCheck --dependency-verification=strict
./gradlew productionIosSimulatorRuntimeTests --dependency-verification=strict
./gradlew productionAndroidSigningCheck --no-configuration-cache
./gradlew staticAnalysis
python3 scripts/generate_review_inventory.py
python3 scripts/generate_review_inventory.py --check
```

`allTests` is an explicit root aggregate. Host-independent `productionCheck` includes Android/Desktop verification, lint/R8/unsigned AAB, Detekt, shell dispatch and release-system controls. It does not exercise Apple runtime. Regenerate the inventory from committed source and then commit the changed inventory. Never interpret generator freshness or warning output as independent review attestation. `.github/workflows/production-verification.yml` owns hosted qualification, `scripts/ci` owns custody and aggregate receipts, `scripts/android` owns Android managed/process verification, and `scripts/verification/ios-input-boundaries` owns older input diagnostics. `scripts/smart-lobby-native` is experimental lab content recovered from archive history rather than a required current Production lane.
