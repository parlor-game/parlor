package com.parlor.games.ghamza

import com.parlor.core.ids.CaseId
import com.parlor.core.ids.GameId
import com.parlor.core.ids.ModeId
import com.parlor.core.ids.PlayerId
import com.parlor.core.ids.SessionId
import com.parlor.engine.session.SessionConfig
import com.parlor.engine.state.Player
import com.parlor.games.ghamza.di.ghamzaModule
import com.parlor.games.ghamza.domain.GhamzaAction
import com.parlor.games.ghamza.domain.GhamzaHostOnly
import com.parlor.games.ghamza.domain.GhamzaPhase
import com.parlor.games.ghamza.domain.GhamzaReducer
import com.parlor.games.ghamza.domain.GhamzaRoster
import com.parlor.games.ghamza.domain.GhamzaSettings
import com.parlor.games.ghamza.domain.GhamzaState
import com.parlor.games.ghamza.protocol.GhamzaCodec
import com.parlor.sdk.module.GameEntryCapability
import com.parlor.sdk.multiplayer.DisconnectedSeatPolicy
import com.parlor.sdk.multiplayer.GameStartOffer
import com.parlor.sdk.testing.FakeSdkHostServices
import com.parlor.sdk.testing.GameSdkContractVerifier
import kotlinx.coroutines.test.runTest
import org.koin.dsl.koinApplication
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class GhamzaPluginContractTest {
    private val plugin = GhamzaGamePlugin()
    private val reducer = GhamzaReducer()
    private val players = listOf(
        Player(PlayerId("seat-0"), "Alice", 0),
        Player(PlayerId("seat-1"), "Bob", 1),
        Player(PlayerId("seat-2"), "Cara", 2),
    )

    @Test
    fun plugin_advertises_multiplayer_capabilities_and_satisfies_sdk_contracts() {
        assertEquals(GhamzaIds.Game, plugin.definition.id)
        assertEquals(GhamzaIds.VERSION, plugin.protocolVersion)
        assertEquals(setOf(GameEntryCapability.Host, GameEntryCapability.Join), plugin.capabilities)
        assertNull(plugin.local)
        assertNotNull(plugin.party)

        val multiplayer = plugin.multiplayer
        assertEquals(GhamzaRoster.MIN_PLAYERS..GhamzaRoster.MAX_PLAYERS, multiplayer.supportedPlayerCounts)
        assertEquals(GhamzaIds.Standard, multiplayer.defaultModeId)
        assertEquals(GhamzaSettings().caseId, multiplayer.defaultSettingsToken)
        assertTrue(multiplayer.supportsRulePresets)
        assertEquals<DisconnectedSeatPolicy<GhamzaState, GhamzaAction>>(
            DisconnectedSeatPolicy.AbortOnGraceExpiry(GhamzaAction.Abort),
            multiplayer.disconnectedSeatPolicy,
        )

        val canonicalState = reducer.initial(players, GhamzaSettings(), seed = 987_654_321L)
        val winker = checkNotNull(canonicalState.hostOnly.winker)
        val guest = players.first { it.id != winker }.id

        GameSdkContractVerifier.assertWireCodecRoundTripAndFailClosed(
            codec = multiplayer.wireCodec,
            sampleAction = GhamzaAction.Ready(winker, canonicalState.public.token),
            canonicalState = canonicalState,
            playerId = winker,
            otherPlayerId = guest,
            maxCommandBytes = GhamzaCodec.MAX_COMMAND_BYTES,
            maxProjectionBytes = GhamzaCodec.MAX_PROJECTION_BYTES,
        )
        GameSdkContractVerifier.assertProjectionRedaction(
            projectionPolicy = plugin.definition.projectionPolicy(),
            codec = multiplayer.wireCodec,
            canonicalState = canonicalState,
            secretOwner = winker,
            otherPlayer = guest,
            secretSentinels = listOf("Winker", "987654321"),
        )
        GameSdkContractVerifier.assertDisplayScalarBoundaries(GhamzaRoster::isValidDisplayName)
        GameSdkContractVerifier.assertRosterBounds(
            supportedCounts = multiplayer.supportedPlayerCounts,
            isValidRoster = multiplayer::validRoster,
        )
    }

    @Test
    fun multiplayer_feature_validates_offers_creates_states_and_tracks_lifecycle() = runTest {
        val multiplayer = plugin.multiplayer
        val host = FakeSdkHostServices()
        val hostId = players.first().id
        val guestId = players[1].id
        val defaultCaseId = GhamzaSettings(attempts = 1, rounds = 1).caseId

        assertTrue(multiplayer.acceptsSettings(defaultCaseId.raw, players.size))
        assertFalse(multiplayer.acceptsSettings("invalid-settings", players.size))
        assertFalse(multiplayer.acceptsSettings(defaultCaseId.raw, GhamzaRoster.MIN_PLAYERS - 1))

        val offer = GameStartOffer(
            gameId = GhamzaIds.Game,
            gameVersion = GhamzaIds.VERSION,
            sessionId = SessionId("session-1"),
            caseId = defaultCaseId,
            modeId = GhamzaIds.Standard,
            players = players,
            hostPlayerId = hostId,
            selfPlayerId = guestId,
        )
        assertTrue(multiplayer.validateStartOffer(offer, host))
        assertFalse(multiplayer.validateStartOffer(offer.copy(gameId = GameId("other")), host))
        assertFalse(multiplayer.validateStartOffer(offer.copy(gameVersion = GhamzaIds.VERSION + 1), host))
        assertFalse(multiplayer.validateStartOffer(offer.copy(modeId = ModeId("other")), host))
        assertFalse(multiplayer.validateStartOffer(offer.copy(sessionId = SessionId("bad\u202Eid")), host))
        assertFalse(multiplayer.validateStartOffer(offer.copy(caseId = CaseId("unknown")), host))
        assertFalse(multiplayer.validateStartOffer(offer.copy(hostPlayerId = guestId), host))
        assertFalse(multiplayer.validateStartOffer(offer.copy(selfPlayerId = PlayerId("outsider")), host))

        val config = SessionConfig(
            sessionId = offer.sessionId,
            caseId = defaultCaseId,
            modeId = GhamzaIds.Standard,
            players = players,
            randomSeed = 42L,
        )
        var state = multiplayer.createInitialHostState(config, host)
        assertNotNull(state.hostOnly.winker)
        assertEquals(42L, state.hostOnly.seed)

        val placeholder = multiplayer.createPeerPlaceholderState(offer, host)
        assertEquals(players, placeholder.players)
        assertTrue(placeholder.privatePerPlayer.isEmpty())
        assertEquals(GhamzaHostOnly(), placeholder.hostOnly)

        val readyAction = GhamzaAction.Ready(guestId, state.public.token)
        assertTrue(multiplayer.isPlayerAction(readyAction))
        assertFalse(multiplayer.isPlayerAction(GhamzaAction.Abort))
        assertTrue(multiplayer.isAllowed(readyAction, guestId, hostId, state))
        assertFalse(multiplayer.isAllowed(readyAction, hostId, hostId, state))

        val disconnected = reducer.apply(state, multiplayer.disconnectedAction(guestId))
        assertEquals(setOf(guestId), multiplayer.disconnectedPlayers(disconnected))
        val reconnected = reducer.apply(disconnected, multiplayer.reconnectedAction(guestId))
        assertTrue(multiplayer.disconnectedPlayers(reconnected).isEmpty())

        val aborted = reducer.apply(state, GhamzaAction.Abort)
        assertTrue(multiplayer.isAborted(aborted))
        assertFalse(multiplayer.isCompleted(aborted))
        assertNull(multiplayer.partyMatchWinners(aborted))

        players.forEach { player ->
            state = reducer.apply(state, GhamzaAction.Ready(player.id, state.public.token))
        }
        val winker = checkNotNull(state.hostOnly.winker)
        val nonWinkers = players.filter { it.id != winker }
        state = reducer.apply(state, GhamzaAction.Winked(nonWinkers.first().id, state.public.token, 1))
        state = reducer.apply(state, GhamzaAction.Guess(nonWinkers.last().id, state.public.token, winker))
        assertEquals(GhamzaPhase.MatchResult, state.phase)
        assertTrue(multiplayer.isCompleted(state))
        assertEquals(emptySet(), multiplayer.partyMatchWinners(state))
        assertTrue(multiplayer.isRematchAction(GhamzaAction.Rematch(state.public.token)))
        assertFalse(multiplayer.isRematchAction(readyAction))
    }

    @Test
    fun koin_module_binds_plugin_to_shared_definition() {
        val app = koinApplication { modules(ghamzaModule) }
        try {
            val definition = app.koin.get<GhamzaDefinition>()
            val resolvedPlugin = app.koin.get<GhamzaGamePlugin>()
            assertSame(definition, resolvedPlugin.definition)
        } finally {
            app.close()
        }
    }
}
