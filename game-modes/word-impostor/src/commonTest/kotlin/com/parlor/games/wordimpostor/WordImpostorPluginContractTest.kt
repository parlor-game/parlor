package com.parlor.games.wordimpostor

import com.parlor.core.ids.GameId
import com.parlor.core.ids.ModeId
import com.parlor.core.ids.PlayerId
import com.parlor.core.ids.SessionId
import com.parlor.engine.session.SessionConfig
import com.parlor.engine.state.Player
import com.parlor.games.wordimpostor.content.WordImpostorPacks
import com.parlor.games.wordimpostor.domain.WordImpostorAction
import com.parlor.games.wordimpostor.domain.WordImpostorHostOnly
import com.parlor.games.wordimpostor.domain.WordImpostorPhase
import com.parlor.games.wordimpostor.domain.WordImpostorReducer
import com.parlor.games.wordimpostor.domain.WordImpostorRoster
import com.parlor.games.wordimpostor.domain.WordImpostorSettings
import com.parlor.games.wordimpostor.domain.WordImpostorState
import com.parlor.games.wordimpostor.domain.WordTopic
import com.parlor.games.wordimpostor.protocol.WordImpostorCodec
import com.parlor.sdk.module.GameEntryCapability
import com.parlor.sdk.multiplayer.DisconnectedSeatPolicy
import com.parlor.sdk.multiplayer.GameStartOffer
import com.parlor.sdk.testing.FakeSdkHostServices
import com.parlor.sdk.testing.GameSdkContractVerifier
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WordImpostorPluginContractTest {
    private val plugin = WordImpostorGamePlugin()

    @Test
    fun pluginMetadataCapabilitiesAndMultiplayerPolicyMatchContract() {
        assertEquals(WordImpostorIds.Game, plugin.definition.id)
        assertEquals(WordImpostorIds.VERSION, plugin.protocolVersion)
        assertEquals(setOf(GameEntryCapability.Host, GameEntryCapability.Join), plugin.capabilities)
        assertNull(plugin.local)
        assertNotNull(plugin.party)
        assertEquals(
            WordImpostorRoster.MIN_PLAYERS..WordImpostorRoster.MAX_PLAYERS,
            plugin.multiplayer.supportedPlayerCounts,
        )
        assertEquals(WordImpostorIds.Standard, plugin.multiplayer.defaultModeId)
        assertEquals(WordImpostorSettings().caseId, plugin.multiplayer.defaultSettingsToken)
        assertTrue(plugin.multiplayer.supportsRulePresets)
        assertEquals<DisconnectedSeatPolicy<WordImpostorState, WordImpostorAction>>(
            DisconnectedSeatPolicy.AbortOnGraceExpiry(WordImpostorAction.Abort),
            plugin.multiplayer.disconnectedSeatPolicy,
        )
    }

    @Test
    fun sdkContractVerifierValidatesRosterScalarsWireCodecAndRedaction() {
        GameSdkContractVerifier.assertRosterBounds(
            supportedCounts = plugin.multiplayer.supportedPlayerCounts,
            isValidRoster = plugin.multiplayer::validRoster,
        )
        GameSdkContractVerifier.assertDisplayScalarBoundaries(WordImpostorRoster::isValidDisplayName)

        val players = samplePlayers(5)
        val config = SessionConfig(
            sessionId = SessionId("session-1"),
            caseId = WordImpostorSettings(topic = WordTopic.Food, impostors = 1, rounds = 3).caseId,
            modeId = WordImpostorIds.Standard,
            players = players,
            randomSeed = 42L,
        )
        val state = plugin.definition.createInitialState(config)
        val impostor = state.hostOnly.impostors.single()
        val ordinary = state.players.first { it.id != impostor }.id
        val secretWord = checkNotNull(state.hostOnly.wordId)

        GameSdkContractVerifier.assertWireCodecRoundTripAndFailClosed(
            codec = plugin.multiplayer.wireCodec,
            sampleAction = WordImpostorAction.Ready(ordinary, state.public.token),
            canonicalState = state,
            playerId = ordinary,
            otherPlayerId = impostor,
            maxCommandBytes = WordImpostorCodec.MAX_COMMAND_BYTES,
            maxProjectionBytes = WordImpostorCodec.MAX_PROJECTION_BYTES,
        )
        GameSdkContractVerifier.assertProjectionRedaction(
            projectionPolicy = plugin.definition.projectionPolicy(),
            codec = plugin.multiplayer.wireCodec,
            canonicalState = state,
            secretOwner = ordinary,
            otherPlayer = impostor,
            secretSentinels = listOf(secretWord),
        )
    }

    @Test
    fun contentPackPortPreventsRepeatsAndRespectsTokenTransitionsAndFailure() = runTest {
        val host = FakeSdkHostServices()
        val reducer = WordImpostorReducer()
        val settings = WordImpostorSettings(topic = WordTopic.Movies, impostors = 1, rounds = 3)
        val pack = checkNotNull(WordImpostorPacks.resolve(settings.topic))
        val config = SessionConfig(
            sessionId = SessionId("session-pack"),
            caseId = settings.caseId,
            modeId = WordImpostorIds.Standard,
            players = samplePlayers(4),
            randomSeed = 101L,
        )

        val firstState = plugin.multiplayer.createInitialHostState(config, host)
        val firstWord = checkNotNull(firstState.hostOnly.wordId)
        val firstCanonical = WordImpostorPacks.canonicalWordId(firstWord)
        assertTrue(plugin.multiplayer.recordHostDeal(null, firstState, host))
        assertEquals(setOf(firstCanonical), host.contentPacks.used(pack))

        val sameTokenNext = reducer.apply(
            firstState,
            WordImpostorAction.Ready(firstState.players.first().id, firstState.public.token),
        )
        assertEquals(firstState.public.token, sameTokenNext.public.token)
        assertTrue(plugin.multiplayer.recordHostDeal(firstState, sameTokenNext, host))
        assertEquals(setOf(firstCanonical), host.contentPacks.used(pack))

        val roundResult = finishRound(reducer, firstState)
        assertEquals(WordImpostorPhase.RoundResult, roundResult.phase)
        val roundTwo = reducer.apply(roundResult, WordImpostorAction.NextRound(roundResult.public.token))
        val roundTwoWord = checkNotNull(roundTwo.hostOnly.wordId)
        assertNotEquals(firstWord, roundTwoWord)
        val roundTwoCanonical = WordImpostorPacks.canonicalWordId(roundTwoWord)
        assertTrue(plugin.multiplayer.recordHostDeal(roundResult, roundTwo, host))
        assertEquals(setOf(firstCanonical, roundTwoCanonical), host.contentPacks.used(pack))

        val nextSessionState = plugin.multiplayer.createInitialHostState(config, host)
        val nextSessionWord = checkNotNull(nextSessionState.hostOnly.wordId)
        assertNotEquals(firstWord, nextSessionWord)
        assertNotEquals(roundTwoWord, nextSessionWord)

        host.contentPacks.failNextRecord = true
        assertFalse(plugin.multiplayer.recordHostDeal(null, nextSessionState, host))
    }

    @Test
    fun startOfferValidationPeerPlaceholderAndAuthorityLifecycleMatchContract() = runTest {
        val host = FakeSdkHostServices()
        val players = samplePlayers(5)
        val settings = WordImpostorSettings(topic = WordTopic.Food, impostors = 2, rounds = 3)
        val offer = GameStartOffer(
            gameId = WordImpostorIds.Game,
            gameVersion = WordImpostorIds.VERSION,
            sessionId = SessionId("session-offer"),
            caseId = settings.caseId,
            modeId = WordImpostorIds.Standard,
            players = players,
            hostPlayerId = players.first().id,
            selfPlayerId = players[1].id,
        )

        assertTrue(plugin.multiplayer.validateStartOffer(offer, host))
        assertFalse(plugin.multiplayer.validateStartOffer(offer.copy(gameId = GameId("other-game")), host))
        assertFalse(
            plugin.multiplayer.validateStartOffer(offer.copy(gameVersion = WordImpostorIds.VERSION + 1), host),
        )
        assertFalse(plugin.multiplayer.validateStartOffer(offer.copy(modeId = ModeId("other")), host))
        assertFalse(plugin.multiplayer.validateStartOffer(offer.copy(players = samplePlayers(4)), host))
        assertFalse(plugin.multiplayer.validateStartOffer(offer.copy(hostPlayerId = players[1].id), host))
        assertFalse(plugin.multiplayer.validateStartOffer(offer.copy(selfPlayerId = PlayerId("outsider")), host))

        val placeholder = plugin.multiplayer.createPeerPlaceholderState(offer, host)
        assertEquals(players, placeholder.players)
        assertTrue(placeholder.privatePerPlayer.isEmpty())
        assertEquals(WordImpostorHostOnly(), placeholder.hostOnly)

        assertTrue(plugin.multiplayer.acceptsSettings(settings.caseId.raw, 5))
        assertFalse(plugin.multiplayer.acceptsSettings(settings.caseId.raw, 4))
        assertFalse(plugin.multiplayer.acceptsSettings("missing-case", 5))

        val state = plugin.multiplayer.createInitialHostState(
            SessionConfig(
                sessionId = SessionId("session-auth"),
                caseId = WordImpostorSettings(rounds = 1).caseId,
                modeId = WordImpostorIds.Standard,
                players = players,
                randomSeed = 7L,
            ),
            host,
        )
        val hostId = players.first().id
        val peerId = players[1].id
        assertTrue(plugin.multiplayer.isPlayerAction(WordImpostorAction.Ready(peerId, state.public.token)))
        assertFalse(plugin.multiplayer.isPlayerAction(WordImpostorAction.Abort))
        assertTrue(
            plugin.multiplayer.isAllowed(
                WordImpostorAction.Ready(peerId, state.public.token),
                peerId,
                hostId,
                state,
            ),
        )
        assertFalse(
            plugin.multiplayer.isAllowed(
                WordImpostorAction.Ready(peerId, state.public.token),
                hostId,
                hostId,
                state,
            ),
        )
        assertTrue(
            plugin.multiplayer.isAllowed(
                WordImpostorAction.OpenVoting(state.public.token),
                hostId,
                hostId,
                state,
            ),
        )
        assertFalse(
            plugin.multiplayer.isAllowed(
                WordImpostorAction.OpenVoting(state.public.token),
                peerId,
                hostId,
                state,
            ),
        )
        assertTrue(plugin.multiplayer.isRematchAction(WordImpostorAction.Rematch(state.public.token)))
        assertFalse(plugin.multiplayer.isRematchAction(WordImpostorAction.OpenVoting(state.public.token)))

        val reducer = WordImpostorReducer()
        val disconnected = reducer.apply(state, plugin.multiplayer.disconnectedAction(peerId))
        assertEquals(setOf(peerId), plugin.multiplayer.disconnectedPlayers(disconnected))
        val reconnected = reducer.apply(disconnected, plugin.multiplayer.reconnectedAction(peerId))
        assertTrue(plugin.multiplayer.disconnectedPlayers(reconnected).isEmpty())

        val completed = finishRound(reducer, state)
        assertTrue(plugin.multiplayer.isCompleted(completed))
        assertNotNull(plugin.multiplayer.partyMatchWinners(completed))

        val aborted = reducer.apply(state, WordImpostorAction.Abort)
        assertTrue(plugin.multiplayer.isAborted(aborted))
        assertFalse(plugin.multiplayer.isCompleted(aborted))
        assertNull(plugin.multiplayer.partyMatchWinners(aborted))
    }

    private fun finishRound(
        reducer: WordImpostorReducer,
        initial: WordImpostorState,
    ): WordImpostorState {
        var state = initial
        val token = state.public.token
        state.players.forEach { player ->
            state = reducer.apply(state, WordImpostorAction.Ready(player.id, token))
        }
        state.public.interactions.forEachIndexed { index, pair ->
            state = reducer.apply(state, WordImpostorAction.Answered(pair.asker, token, index))
        }
        state = reducer.apply(state, WordImpostorAction.OpenVoting(token))
        state.players.forEach { player ->
            val target = state.players.first { it.id != player.id }.id
            state = reducer.apply(state, WordImpostorAction.Vote(player.id, token, target))
        }
        val wordId = checkNotNull(state.hostOnly.wordId)
        state.hostOnly.impostors.forEach { impostor ->
            state = reducer.apply(state, WordImpostorAction.Guess(impostor, token, wordId))
        }
        return state
    }

    private fun samplePlayers(count: Int): List<Player> =
        List(count) { seat -> Player(PlayerId("seat-$seat"), "Player $seat", seat) }
}
