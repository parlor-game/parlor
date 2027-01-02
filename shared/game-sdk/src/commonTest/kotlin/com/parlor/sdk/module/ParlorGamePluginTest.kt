package com.parlor.sdk.module

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.parlor.core.ids.CaseId
import com.parlor.core.ids.GameId
import com.parlor.core.ids.ModeId
import com.parlor.core.ids.PlayerId
import com.parlor.core.ids.SessionId
import com.parlor.core.localization.UiText
import com.parlor.core.time.DurationRange
import com.parlor.engine.action.GameAction
import com.parlor.engine.definition.GameDefinition
import com.parlor.engine.definition.GameMetadata
import com.parlor.engine.definition.GameMode
import com.parlor.engine.event.GameEvent
import com.parlor.engine.phase.GamePhase
import com.parlor.engine.projection.HostProjection
import com.parlor.engine.projection.PrivateProjection
import com.parlor.engine.projection.ProjectionPolicy
import com.parlor.engine.projection.PublicProjection
import com.parlor.engine.reducer.GameReducer
import com.parlor.engine.reducer.ReducerContext
import com.parlor.engine.reducer.Reduction
import com.parlor.engine.session.SessionConfig
import com.parlor.engine.snapshot.SnapshotCodec
import com.parlor.engine.state.GameState
import com.parlor.engine.state.Player
import com.parlor.sdk.codec.GameWireCodec
import com.parlor.sdk.host.SdkHostServices
import com.parlor.sdk.local.LocalGameFeature
import com.parlor.sdk.local.LocalSessionStartRequest
import com.parlor.sdk.local.LocalTableSession
import com.parlor.sdk.local.RestoredSnapshotEnvelope
import com.parlor.sdk.local.SnapshotRecoveryValidation
import com.parlor.sdk.multiplayer.DisconnectedSeatPolicy
import com.parlor.sdk.multiplayer.GameStartOffer
import com.parlor.sdk.multiplayer.MultiplayerGameFeature
import com.parlor.sdk.multiplayer.MultiplayerTableSession
import com.parlor.sdk.rules.RosterPolicy
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ParlorGamePluginTest {
    private object StubPhase : GamePhase {
        override val id: String = "ready"
    }

    private data class StubState(override val players: List<Player>) : GameState {
        override val phase: GamePhase = StubPhase
    }

    private sealed interface StubAction : GameAction {
        data object Abort : StubAction
        data class Disconnected(val playerId: PlayerId) : StubAction
        data class Reconnected(val playerId: PlayerId) : StubAction
    }

    private data object StubEvent : GameEvent

    private val stubDefinition = object : GameDefinition<StubState, StubAction, StubEvent> {
        override val id: GameId = GameId("stub-game")
        override val metadata: GameMetadata = GameMetadata(
            displayName = UiText.Literal("Stub"),
            tagline = UiText.Literal("Stub tagline"),
            estimatedDuration = DurationRange(5.minutes, 10.minutes),
            themeOverlayId = "stub",
        )
        override val supportedModes: List<GameMode> = listOf(
            object : GameMode {
                override val id: ModeId = ModeId("standard")
                override val displayName: UiText = UiText.Literal("Standard")
                override val description: UiText = UiText.Literal("Standard mode")
                override val supportedPlayerCounts: IntRange = 2..4
                override val estimatedDuration: DurationRange = DurationRange(5.minutes, 10.minutes)
            },
        )
        override val supportedPlayerCounts: IntRange = 2..4

        override fun createInitialState(config: SessionConfig): StubState = StubState(config.players)

        override fun reducer(): GameReducer<StubState, StubAction, StubEvent> =
            object : GameReducer<StubState, StubAction, StubEvent> {
                override fun reduce(
                    state: StubState,
                    action: StubAction,
                    ctx: ReducerContext,
                ): Reduction<StubState, StubEvent> = Reduction(state)
            }

        override fun projectionPolicy(): ProjectionPolicy<StubState> = object : ProjectionPolicy<StubState> {
            override fun toPublic(state: StubState) = PublicProjection(state)
            override fun toPlayer(state: StubState, playerId: PlayerId) = PrivateProjection(state, playerId)
            override fun toHost(state: StubState) = HostProjection(state)
        }

        override fun snapshotCodec(): SnapshotCodec<StubState> = object : SnapshotCodec<StubState> {
            override fun encode(state: StubState): ByteArray = ByteArray(1)
            override fun decode(payload: ByteArray): StubState = StubState(emptyList())
        }
    }

    private val stubWireCodec = object : GameWireCodec<StubState, StubAction> {
        override fun encodeAction(action: StubAction): ByteArray = ByteArray(1)
        override fun decodeAction(bytes: ByteArray): StubAction = StubAction.Abort
        override fun encodePublic(state: StubState): ByteArray = ByteArray(1)
        override fun encodePrivate(state: StubState, playerId: PlayerId): ByteArray = ByteArray(1)
        override fun decodePublic(bytes: ByteArray): StubState = StubState(emptyList())
        override fun decodePlayer(publicState: StubState, privateBytes: ByteArray, playerId: PlayerId): StubState =
            publicState
    }

    private val stubMultiplayer = object : MultiplayerGameFeature<StubState, StubAction, StubEvent> {
        override val supportedPlayerCounts: IntRange = 2..4
        override val defaultModeId: ModeId = ModeId("standard")
        override val defaultSettingsToken: CaseId = CaseId("default")
        override val wireCodec: GameWireCodec<StubState, StubAction> = stubWireCodec
        override val disconnectedSeatPolicy: DisconnectedSeatPolicy<StubState, StubAction> =
            DisconnectedSeatPolicy.AbortOnGraceExpiry(StubAction.Abort)

        override fun acceptsSettings(settingsToken: String, playerCount: Int): Boolean =
            settingsToken == "default" && playerCount in supportedPlayerCounts

        override fun validRoster(players: List<Player>): Boolean =
            RosterPolicy.isValidRoster(players, supportedPlayerCounts)

        override fun isPlayerAction(action: StubAction): Boolean = false
        override fun isAllowed(action: StubAction, actor: PlayerId, host: PlayerId, state: StubState): Boolean = false
        override fun disconnectedPlayers(state: StubState): Set<PlayerId> = emptySet()
        override fun isAborted(state: StubState): Boolean = false
        override fun disconnectedAction(playerId: PlayerId): StubAction = StubAction.Disconnected(playerId)
        override fun reconnectedAction(playerId: PlayerId): StubAction = StubAction.Reconnected(playerId)
        override suspend fun createInitialHostState(config: SessionConfig, host: SdkHostServices): StubState =
            StubState(config.players)

        override suspend fun createPeerPlaceholderState(offer: GameStartOffer, host: SdkHostServices): StubState =
            StubState(offer.players)

        @Composable
        override fun Table(session: MultiplayerTableSession<StubState, StubAction>, modifier: Modifier) = Unit
    }

    private val stubLocal = object : LocalGameFeature<StubState, StubAction, StubEvent> {
        override val snapshotEngineVersion: Int = 1

        override suspend fun validateRestoredSnapshot(
            envelope: RestoredSnapshotEnvelope<StubState>,
            host: SdkHostServices,
        ): SnapshotRecoveryValidation<StubState> = SnapshotRecoveryValidation.Incompatible("stub")

        @Composable
        override fun Setup(
            host: SdkHostServices,
            onStart: (LocalSessionStartRequest<StubState>) -> Unit,
            onBack: () -> Unit,
            modifier: Modifier,
        ) = Unit

        @Composable
        override fun Table(session: LocalTableSession<StubState, StubAction>, modifier: Modifier) = Unit
    }

    @Test
    fun derivesCapabilitiesAndDefaultPartyFeatureFromDeclaredFeatures() {
        val multiplayerOnly = object : ParlorGamePlugin<StubState, StubAction, StubEvent> {
            override val definition = stubDefinition
            override val protocolVersion = 1
            override val multiplayer = stubMultiplayer

            @Composable
            override fun catalogDescriptor() = GameCatalogDescriptor(
                title = "Stub",
                subtitle = "Sub",
                tagline = "Tag",
                openLabel = "Open",
                openContentDescription = "Open Stub",
                genre = "Party",
            )
        }
        assertEquals(setOf(GameEntryCapability.Host, GameEntryCapability.Join), multiplayerOnly.capabilities)
        assertSame(multiplayerOnly.capabilities, multiplayerOnly.capabilities)
        assertNotNull(multiplayerOnly.party)
        assertEquals(multiplayerOnly.party, multiplayerOnly.party)

        val localOnly = object : ParlorGamePlugin<StubState, StubAction, StubEvent> {
            override val definition = stubDefinition
            override val protocolVersion = 1
            override val local = stubLocal

            @Composable
            override fun catalogDescriptor() = GameCatalogDescriptor(
                title = "Stub",
                subtitle = "Sub",
                tagline = "Tag",
                openLabel = "Open",
                openContentDescription = "Open Stub",
                genre = "Party",
            )
        }
        assertEquals(setOf(GameEntryCapability.PassAndPlay), localOnly.capabilities)
        assertNull(localOnly.party)

        val hybridWithSolo = object : ParlorGamePlugin<StubState, StubAction, StubEvent> {
            override val definition = stubDefinition
            override val protocolVersion = 1
            override val local = stubLocal
            override val multiplayer = stubMultiplayer
            override val capabilities: Set<GameEntryCapability>
                get() = super.capabilities + GameEntryCapability.Solo

            @Composable
            override fun catalogDescriptor() = GameCatalogDescriptor(
                title = "Stub",
                subtitle = "Sub",
                tagline = "Tag",
                openLabel = "Open",
                openContentDescription = "Open Stub",
                genre = "Party",
            )
        }
        assertEquals(GameEntryCapability.entries.toSet(), hybridWithSolo.capabilities)
    }

    @Test
    fun defaultValidateStartOfferEnforcesRosterSettingsHostSeatAndSelfPresence() = runTest {
        val p1 = PlayerId("seat-0")
        val p2 = PlayerId("seat-1")
        val validPlayers = listOf(Player(p1, "Alice", 0), Player(p2, "Bob", 1))
        val validOffer = GameStartOffer(
            gameId = stubDefinition.id,
            gameVersion = 1,
            sessionId = SessionId("s-1"),
            caseId = CaseId("default"),
            modeId = ModeId("standard"),
            players = validPlayers,
            hostPlayerId = p1,
            selfPlayerId = p2,
        )

        val dummyHost = object : SdkHostServices {
            override val clock = com.parlor.core.time.FakeClock(kotlin.time.Instant.fromEpochMilliseconds(0L))
            override fun randomLong(): Long = 0L
            override fun randomId128(): String = "0".repeat(32)
            override val visibility = kotlinx.coroutines.flow.MutableStateFlow(
                com.parlor.sdk.host.GameVisibilityState(true, false, 0L),
            )
            override val contentPacks = object : com.parlor.sdk.host.ContentPackPort {
                override fun used(pack: com.parlor.content.pack.ContentPack): Set<String> = emptySet()
                override suspend fun record(pack: com.parlor.content.pack.ContentPack, itemId: String): Boolean = true
                override suspend fun reset(pack: com.parlor.content.pack.ContentPack): Boolean = true

                @Composable
                override fun PackSelector(
                    choices: List<com.parlor.sdk.host.ContentPackOption>,
                    selectedPackId: String,
                    enabled: Boolean,
                    onSelect: (com.parlor.content.pack.ContentPack) -> Unit,
                ) = Unit
            }
            override val caseCatalog = object : com.parlor.sdk.host.CaseCatalogPort {
                override suspend fun listCases(gameId: GameId) =
                    com.parlor.core.result.Result.Success(emptyList<com.parlor.content.schema.CaseSummary>())

                override suspend fun <TPayload> loadCase(
                    caseId: CaseId,
                    payloadValidator: com.parlor.content.validation.PayloadValidator<TPayload>,
                ) = com.parlor.core.result.Result.Failure(com.parlor.core.result.DataError.NotFound)
            }
        }

        assertTrue(stubMultiplayer.validateStartOffer(validOffer, dummyHost))
        assertFalse(stubMultiplayer.validateStartOffer(validOffer.copy(sessionId = SessionId("s".repeat(65))), dummyHost))
        assertFalse(stubMultiplayer.validateStartOffer(validOffer.copy(sessionId = SessionId("bad\u202Eid")), dummyHost))
        assertFalse(stubMultiplayer.validateStartOffer(validOffer.copy(sessionId = SessionId("bad\u0000id")), dummyHost))
        assertFalse(stubMultiplayer.validateStartOffer(validOffer.copy(caseId = CaseId("unknown")), dummyHost))
        assertFalse(stubMultiplayer.validateStartOffer(validOffer.copy(hostPlayerId = p2), dummyHost))
        assertFalse(stubMultiplayer.validateStartOffer(validOffer.copy(selfPlayerId = PlayerId("outsider")), dummyHost))
    }
}
