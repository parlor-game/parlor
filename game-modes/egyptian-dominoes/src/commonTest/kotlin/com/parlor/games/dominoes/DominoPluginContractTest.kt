package com.parlor.games.dominoes

import com.parlor.core.ids.CaseId
import com.parlor.core.ids.GameId
import com.parlor.core.ids.ModeId
import com.parlor.core.ids.PlayerId
import com.parlor.core.ids.SessionId
import com.parlor.engine.session.SessionConfig
import com.parlor.engine.state.Player
import com.parlor.games.dominoes.di.dominoModule
import com.parlor.games.dominoes.domain.DominoAction
import com.parlor.games.dominoes.domain.DominoCompetition
import com.parlor.games.dominoes.domain.DominoEnd
import com.parlor.games.dominoes.domain.DominoHostOnly
import com.parlor.games.dominoes.domain.DominoPhase
import com.parlor.games.dominoes.domain.DominoReducer
import com.parlor.games.dominoes.domain.DominoRoster
import com.parlor.games.dominoes.domain.DominoRules
import com.parlor.games.dominoes.domain.DominoSettings
import com.parlor.games.dominoes.domain.DominoState
import com.parlor.games.dominoes.domain.DominoVariant
import com.parlor.games.dominoes.protocol.DominoCodec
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
import kotlin.test.assertTrue

class DominoPluginContractTest {
    private val plugin = DominoGamePlugin()
    private val multiplayer = plugin.multiplayer
    private val reducer = DominoReducer()

    @Test
    fun pluginMetadataCapabilitiesAndDiModuleMatchMultiplayerOnlyContract() {
        assertEquals(DominoIds.Game, plugin.definition.id)
        assertEquals(DominoIds.VERSION, plugin.protocolVersion)
        assertNull(plugin.local)
        assertNotNull(plugin.party)
        assertEquals(setOf(GameEntryCapability.Host, GameEntryCapability.Join), plugin.capabilities)
        assertEquals(DominoRoster.MIN_PLAYERS..DominoRoster.MAX_PLAYERS, multiplayer.supportedPlayerCounts)
        assertEquals(DominoIds.Standard, multiplayer.defaultModeId)
        assertEquals(DominoSettings().caseId, multiplayer.defaultSettingsToken)
        assertTrue(multiplayer.supportsRulePresets)
        assertEquals<DisconnectedSeatPolicy<DominoState, DominoAction>>(
            DisconnectedSeatPolicy.AbortOnGraceExpiry(DominoAction.Abort),
            multiplayer.disconnectedSeatPolicy,
        )

        val app = koinApplication { modules(dominoModule) }
        try {
            val resolvedDefinition = app.koin.get<DominoDefinition>()
            val resolvedPlugin = app.koin.get<DominoGamePlugin>()
            assertEquals(resolvedDefinition.id, resolvedPlugin.definition.id)
            assertEquals(DominoIds.VERSION, resolvedPlugin.protocolVersion)
        } finally {
            app.close()
        }
    }

    @Test
    fun sdkContractVerifierPassesWireCodecRedactionScalarsAndRosterBounds() {
        val players = List(4) { seat -> Player(PlayerId("seat-$seat"), "Player $seat", seat) }
        val seed = 987_654_321L
        val canonicalState = reducer.initial(players, DominoSettings(), seed)
        val leader = checkNotNull(canonicalState.public.turn)
        val otherPlayer = players.first { it.id != leader }.id
        val openingTile = checkNotNull(canonicalState.privatePerPlayer.getValue(leader).requiredOpening)
        val sampleAction = DominoAction.Place(
            by = leader,
            token = canonicalState.public.token,
            move = canonicalState.public.move,
            tileId = openingTile.id,
            end = DominoEnd.Right,
        )

        GameSdkContractVerifier.assertWireCodecRoundTripAndFailClosed(
            codec = multiplayer.wireCodec,
            sampleAction = sampleAction,
            canonicalState = canonicalState,
            playerId = leader,
            otherPlayerId = otherPlayer,
            maxCommandBytes = DominoCodec.MAX_COMMAND_BYTES,
            maxProjectionBytes = DominoCodec.MAX_PROJECTION_BYTES,
        )

        val ownerTileSentinel = "\"low\":${openingTile.low},\"high\":${openingTile.high}"
        assertTrue(ownerTileSentinel in multiplayer.wireCodec.encodePrivate(canonicalState, leader).decodeToString())
        GameSdkContractVerifier.assertProjectionRedaction(
            projectionPolicy = plugin.definition.projectionPolicy(),
            codec = multiplayer.wireCodec,
            canonicalState = canonicalState,
            secretOwner = leader,
            otherPlayer = otherPlayer,
            secretSentinels = listOf(ownerTileSentinel, seed.toString()),
        )

        GameSdkContractVerifier.assertDisplayScalarBoundaries(DominoRoster::isValidDisplayName)
        GameSdkContractVerifier.assertRosterBounds(
            supportedCounts = multiplayer.supportedPlayerCounts,
            isValidRoster = multiplayer::validRoster,
        )
    }

    @Test
    fun multiplayerFeatureValidatesSettingsOffersLifecycleAndAuthority() = runTest {
        val host = FakeSdkHostServices(initialSeed = 42L)
        val players = List(4) { seat -> Player(PlayerId("seat-$seat"), "Player $seat", seat) }
        val teamsCaseId = DominoSettings(DominoVariant.Default, 151, DominoCompetition.Teams).caseId

        assertTrue(multiplayer.acceptsSettings(multiplayer.defaultSettingsToken.raw, 2))
        assertTrue(multiplayer.acceptsSettings(teamsCaseId.raw, 4))
        assertFalse(multiplayer.acceptsSettings(teamsCaseId.raw, 3))
        assertFalse(multiplayer.acceptsSettings("invalid-settings", 4))

        val validOffer = GameStartOffer(
            gameId = DominoIds.Game,
            gameVersion = DominoIds.VERSION,
            sessionId = SessionId("session-1"),
            caseId = teamsCaseId,
            modeId = DominoIds.Standard,
            players = players,
            hostPlayerId = players.first().id,
            selfPlayerId = players[1].id,
        )
        assertTrue(multiplayer.validateStartOffer(validOffer, host))
        assertFalse(multiplayer.validateStartOffer(validOffer.copy(gameId = GameId("other-game")), host))
        assertFalse(multiplayer.validateStartOffer(validOffer.copy(gameVersion = DominoIds.VERSION + 1), host))
        assertFalse(multiplayer.validateStartOffer(validOffer.copy(modeId = ModeId("other")), host))
        assertFalse(multiplayer.validateStartOffer(validOffer.copy(caseId = CaseId("invalid")), host))
        assertFalse(multiplayer.validateStartOffer(validOffer.copy(sessionId = SessionId("s".repeat(65))), host))
        assertFalse(multiplayer.validateStartOffer(validOffer.copy(sessionId = SessionId("bad\u202Eid")), host))

        val hostState = multiplayer.createInitialHostState(
            SessionConfig(
                sessionId = SessionId("session-1"),
                caseId = teamsCaseId,
                modeId = DominoIds.Standard,
                players = players,
                randomSeed = 77L,
            ),
            host,
        )
        val placeholder = multiplayer.createPeerPlaceholderState(validOffer, host)
        assertEquals(DominoPhase.Playing, hostState.phase)
        assertEquals(DominoPhase.Playing, placeholder.phase)
        assertEquals(players, placeholder.players)
        assertTrue(placeholder.privatePerPlayer.isEmpty())
        assertEquals(DominoHostOnly(), placeholder.hostOnly)

        val actor = checkNotNull(hostState.public.turn)
        val other = players.first { it.id != actor }.id
        val disconnectAction = multiplayer.disconnectedAction(other)
        val reconnectAction = multiplayer.reconnectedAction(other)
        assertFalse(multiplayer.isPlayerAction(disconnectAction))
        assertFalse(multiplayer.isPlayerAction(reconnectAction))
        assertFalse(multiplayer.isPlayerAction(DominoAction.Abort))

        val placeAction = DominoAction.Place(
            by = actor,
            token = hostState.public.token,
            move = hostState.public.move,
            tileId = checkNotNull(hostState.privatePerPlayer.getValue(actor).requiredOpening).id,
            end = DominoEnd.Right,
        )
        assertTrue(multiplayer.isPlayerAction(placeAction))
        assertTrue(multiplayer.isAllowed(placeAction, actor, players.first().id, hostState))
        assertFalse(multiplayer.isAllowed(placeAction, other, players.first().id, hostState))
        assertTrue(multiplayer.isRematchAction(DominoAction.Rematch(hostState.public.token)))
        assertFalse(multiplayer.isRematchAction(placeAction))

        val paused = reducer.apply(hostState, disconnectAction)
        assertEquals(setOf(other), multiplayer.disconnectedPlayers(paused))
        val resumed = reducer.apply(paused, reconnectAction)
        assertEquals(emptySet(), multiplayer.disconnectedPlayers(resumed))

        val aborted = reducer.apply(paused, DominoAction.Abort)
        assertTrue(multiplayer.isAborted(aborted))
        assertFalse(multiplayer.isCompleted(aborted))
        assertNull(multiplayer.partyMatchWinners(aborted))

        var finished = reducer.initial(players.take(2), DominoSettings(target = 51), 4L)
        repeat(DominoRules.MAX_HANDS * DominoRules.MAX_MOVE) {
            if (finished.phase == DominoPhase.MatchResult) return@repeat
            val action = if (finished.phase == DominoPhase.RoundResult) {
                DominoAction.NextRound(finished.public.token)
            } else {
                val by = checkNotNull(finished.public.turn)
                val tile = finished.privatePerPlayer.getValue(by).hand.firstOrNull {
                    DominoRules.playableEnds(finished, by, it).isNotEmpty()
                }
                when {
                    tile != null -> DominoAction.Place(
                        by = by,
                        token = finished.public.token,
                        move = finished.public.move,
                        tileId = tile.id,
                        end = DominoRules.playableEnds(finished, by, tile).first(),
                    )
                    DominoRules.canDraw(finished, by) -> DominoAction.Draw(by, finished.public.token, finished.public.move)
                    else -> DominoAction.Pass(by, finished.public.token, finished.public.move)
                }
            }
            finished = reducer.apply(finished, action)
        }
        assertTrue(multiplayer.isCompleted(finished))
        assertEquals(finished.public.matchWinners, multiplayer.partyMatchWinners(finished))
    }
}
