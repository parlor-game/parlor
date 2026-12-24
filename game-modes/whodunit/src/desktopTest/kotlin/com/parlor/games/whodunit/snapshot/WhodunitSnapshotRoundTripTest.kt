package com.parlor.games.whodunit.snapshot

import assertk.assertThat
import assertk.assertions.hasSize
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import assertk.assertions.isNotNull
import assertk.assertions.isTrue
import com.parlor.content.datasource.InMemoryCachedCaseDataSource
import com.parlor.content.datasource.KtorRemoteCaseDataSource
import com.parlor.content.repository.DefaultCaseRepository
import com.parlor.content.validation.DefaultCaseValidator
import com.parlor.core.ids.CaseId
import com.parlor.core.ids.ModeId
import com.parlor.core.ids.PlayerId
import com.parlor.core.ids.SessionId
import com.parlor.core.random.RandomSource
import com.parlor.core.result.Result
import com.parlor.core.time.FakeClock
import com.parlor.core.versioning.SemVer
import com.parlor.engine.registry.DefaultGameRegistry
import com.parlor.engine.session.SessionConfig
import com.parlor.engine.snapshot.GameSnapshot
import com.parlor.engine.state.Player
import com.parlor.games.whodunit.TestWhodunitDriver
import com.parlor.games.whodunit.WhodunitDefinition
import com.parlor.games.whodunit.WhodunitIds
import com.parlor.games.whodunit.ackBriefingForAll
import com.parlor.games.whodunit.ackIntroForAll
import com.parlor.games.whodunit.castSplitVote
import com.parlor.games.whodunit.content.BundledWhodunitCases
import com.parlor.games.whodunit.content.WhodunitCase
import com.parlor.games.whodunit.content.WhodunitPayloadValidator
import com.parlor.games.whodunit.domain.action.WhodunitAction
import com.parlor.games.whodunit.domain.phase.WhodunitPhase
import com.parlor.games.whodunit.domain.reducer.WhodunitReducerContext
import com.parlor.games.whodunit.domain.state.VoteState
import com.parlor.games.whodunit.resources.Res
import com.parlor.games.whodunit.revealRolesAndAdvance
import com.parlor.games.whodunit.testing.validatedWhodunitCaseForTest
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.jetbrains.compose.resources.ExperimentalResourceApi
import kotlin.test.Test
import kotlin.time.Instant

/**
 * Round-trips real Whodunit mid-round and tied-revote states through
 * [WhodunitSnapshotCodec] and [GameSnapshot] envelopes.
 */
@OptIn(ExperimentalResourceApi::class, ExperimentalCoroutinesApi::class)
class WhodunitSnapshotRoundTripTest {

    private val json = Json {
        ignoreUnknownKeys = false
        isLenient = false
        encodeDefaults = true
    }

    private val engineVersion = SemVer(1, 0, 0)

    private suspend fun loadCase(): WhodunitCase {
        val bundled = BundledWhodunitCases(
            knownCaseIds = listOf("last-dinner"),
            loadJson = { id ->
                runCatching { Res.readBytes("files/cases/$id.json").decodeToString() }.getOrNull()
            },
            json = json,
        )
        val emptyRemote = HttpClient(MockEngine { _ ->
            respond(content = ByteReadChannel.Empty, status = HttpStatusCode.NotFound)
        }) {
            install(ContentNegotiation) { json(json) }
        }
        val definition = WhodunitDefinition(json)
        val repo = DefaultCaseRepository(
            remote = KtorRemoteCaseDataSource(client = emptyRemote, baseUrl = "https://test.local"),
            cache = InMemoryCachedCaseDataSource(),
            bundled = bundled,
            validator = DefaultCaseValidator(
                json = json,
                knownSchemaVersion = 1,
                installedAppVersion = engineVersion,
                gameRegistry = DefaultGameRegistry(listOf(definition)),
            ),
            json = json,
        )
        val result = repo.loadCase(CaseId("last-dinner"), WhodunitPayloadValidator(json))
        return (result as Result.Success).data.payload
    }

    private fun buildSession(
        payload: WhodunitCase,
        modeId: ModeId,
        players: List<Player>,
        seed: Long,
        sessionId: SessionId,
    ): TestWhodunitDriver = TestWhodunitDriver(
        definition = WhodunitDefinition(json),
        config = SessionConfig(
            sessionId = sessionId,
            caseId = CaseId("last-dinner"),
            modeId = modeId,
            players = players,
            randomSeed = seed,
        ),
        context = WhodunitReducerContext(
            clock = FakeClock(Instant.fromEpochSeconds(1_700_000_000)),
            random = RandomSource.seeded(seed),
            case = validatedWhodunitCaseForTest(payload, caseId = "last-dinner"),
        ),
    )

    private fun fourPlayers() = listOf(
        Player(PlayerId("p1"), "Alice", seat = 0),
        Player(PlayerId("p2"), "Bob", seat = 1),
        Player(PlayerId("p3"), "Cara", seat = 2),
        Player(PlayerId("p4"), "Diego", seat = 3),
    )

    @Test
    fun mid_round_state_round_trips_through_snapshot_codec() = runTest {
        val payload = loadCase()
        val players = fourPlayers()
        val seed = 12345L
        val sessionId = SessionId("test-round-trip")
        val session = buildSession(payload, WhodunitIds.ClassicVoteModeId, players, seed, sessionId)
        val codec = WhodunitDefinition(json).snapshotCodec()

        session.submit(WhodunitAction.AssignRoles(seed))
        session.ackIntroForAll(players)
        session.submit(WhodunitAction.AdvanceFromIntro)
        session.ackBriefingForAll(players)
        for (i in 1..4) session.submit(WhodunitAction.AdvanceBriefingCard(i))
        session.revealRolesAndAdvance(players)
        session.submit(WhodunitAction.RevealNextClue)
        session.submit(WhodunitAction.StartDiscussionTimer(180))

        val originalState = session.hostState.value.state
        assertThat(originalState.phase).isInstanceOf(WhodunitPhase.Round::class)
        assertThat(originalState.public.revealedClues).hasSize(1)
        assertThat(originalState.public.timer).isNotNull()

        val snapshot = GameSnapshot(
            sessionId = sessionId,
            gameId = WhodunitIds.GameId,
            engineVersion = WHODUNIT_SNAPSHOT_ENGINE_VERSION,
            createdAt = Instant.fromEpochSeconds(1_700_000_000),
            phaseId = originalState.phase.id,
            payload = codec.encode(originalState),
        )
        val serialized = json.encodeToString(GameSnapshot.serializer(), snapshot)
        val restoredSnapshot = json.decodeFromString(GameSnapshot.serializer(), serialized)
        val decoded = codec.decode(restoredSnapshot.payload)

        assertThat(decoded).isEqualTo(originalState)
    }

    @Test
    fun tied_revote_state_with_isSecondRound_round_trips_correctly() = runTest {
        val payload = loadCase()
        val players = fourPlayers()
        val seed = 222L
        val sessionId = SessionId("tied-revote-roundtrip")
        val session = buildSession(payload, WhodunitIds.ClassicVoteModeId, players, seed, sessionId)
        val codec = WhodunitDefinition(json).snapshotCodec()

        session.submit(WhodunitAction.AssignRoles(seed))
        session.ackIntroForAll(players)
        session.submit(WhodunitAction.AdvanceFromIntro)
        session.ackBriefingForAll(players)
        for (i in 1..4) session.submit(WhodunitAction.AdvanceBriefingCard(i))
        session.revealRolesAndAdvance(players)
        repeat(3) {
            session.submit(WhodunitAction.RevealNextClue)
            session.submit(WhodunitAction.StartDiscussionTimer(180))
            session.submit(WhodunitAction.AdvanceFromDiscussion)
        }
        val killer = session.hostState.value.state.hostOnly.killerId
        val innocents = players.filter { it.id != killer }
        val targetA = innocents[0].id
        val targetB = innocents[1].id
        val ballot =
            (session.publicState.value.state.public.voteState as VoteState.Collecting).ballotPlayerIds
        session.castSplitVote(ballot, targetA, 2, targetB, 2)
        session.submit(WhodunitAction.CloseVote)
        session.submit(WhodunitAction.OpenVote)

        val tiedRevoteState = session.hostState.value.state
        val collecting = tiedRevoteState.public.voteState as VoteState.Collecting
        assertThat(collecting.isSecondRound).isTrue()

        val decoded = codec.decode(codec.encode(tiedRevoteState))
        assertThat(decoded).isEqualTo(tiedRevoteState)
        val decodedCollecting = decoded.public.voteState as VoteState.Collecting
        assertThat(decodedCollecting.isSecondRound).isTrue()
    }
}
