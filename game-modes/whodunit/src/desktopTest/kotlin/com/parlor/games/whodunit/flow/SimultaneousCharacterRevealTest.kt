package com.parlor.games.whodunit.flow

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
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
import com.parlor.engine.state.Player
import com.parlor.games.whodunit.TestWhodunitDriver
import com.parlor.games.whodunit.WhodunitDefinition
import com.parlor.games.whodunit.WhodunitIds
import com.parlor.games.whodunit.ackBriefingForAll
import com.parlor.games.whodunit.ackIntroForAll
import com.parlor.games.whodunit.content.BundledWhodunitCases
import com.parlor.games.whodunit.content.WhodunitCase
import com.parlor.games.whodunit.content.WhodunitPayloadValidator
import com.parlor.games.whodunit.domain.action.WhodunitAction
import com.parlor.games.whodunit.domain.phase.WhodunitPhase
import com.parlor.games.whodunit.domain.reducer.WhodunitReducerContext
import com.parlor.games.whodunit.testing.validatedWhodunitCaseForTest
import com.parlor.games.whodunit.resources.Res
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.time.Instant
import kotlinx.serialization.json.Json
import org.jetbrains.compose.resources.ExperimentalResourceApi
import kotlin.test.Test

/**
 * Wave 9H-3: CharacterReveal is now the simultaneous-reveal phase.
 *
 *  - `CompleteCharacterReveal(p)` adds `p` to
 *    `public.rolesViewed` without auto-advancing.
 *  - `AdvanceFromCharacterReveal` (HostOnly) advances to `Round(1)` only
 *    when every active-roster player is in `rolesViewed`.
 *  - Reducer rejects `AdvanceFromCharacterReveal` while the set is
 *    incomplete; UI cannot mutate this — the gate is in the reducer.
 */
@OptIn(ExperimentalResourceApi::class, ExperimentalCoroutinesApi::class)
class SimultaneousCharacterRevealTest {

    private val json = Json {
        ignoreUnknownKeys = false
        isLenient = false
        encodeDefaults = true
    }

    private val players = listOf(
        Player(PlayerId("p1"), "Alice", seat = 0),
        Player(PlayerId("p2"), "Bob", seat = 1),
        Player(PlayerId("p3"), "Cara", seat = 2),
        Player(PlayerId("p4"), "Diego", seat = 3),
    )

    @Test
    fun advance_from_character_reveal_blocked_until_every_active_player_confirms() = runTest {
        val payload = loadCase()
        val (session, _) = buildSession(payload, WhodunitIds.ClassicVoteModeId, players, seed = 1L)
        session.submit(WhodunitAction.AssignRoles(seed = 1L))
        session.ackIntroForAll(players)
        session.submit(WhodunitAction.AdvanceFromIntro)
        session.ackBriefingForAll(players)
        for (i in 1..4) session.submit(WhodunitAction.AdvanceBriefingCard(i))
        assertThat(phaseOf(session)).isInstanceOf(WhodunitPhase.CharacterReveal::class)

        // No confirms — host's advance is a no-op.
        session.submit(WhodunitAction.AdvanceFromCharacterReveal)
        assertThat(phaseOf(session)).isInstanceOf(WhodunitPhase.CharacterReveal::class)

        // Partial — still blocked.
        revealAndComplete(session, players[0].id)
        revealAndComplete(session, players[1].id)
        session.submit(WhodunitAction.AdvanceFromCharacterReveal)
        assertThat(phaseOf(session)).isInstanceOf(WhodunitPhase.CharacterReveal::class)

        // Complete the set — host's advance now succeeds and the set clears.
        revealAndComplete(session, players[2].id)
        revealAndComplete(session, players[3].id)
        session.submit(WhodunitAction.AdvanceFromCharacterReveal)
        assertThat(phaseOf(session)).isInstanceOf(WhodunitPhase.Round::class)
        assertThat(stateOf(session).public.rolesViewed).isEmpty()
    }

    @Test
    fun canonicalCompletionCollectsEveryPlayersReadiness() = runTest {
        val payload = loadCase()
        val (session, _) = buildSession(payload, WhodunitIds.ClassicVoteModeId, players, seed = 2L)
        session.submit(WhodunitAction.AssignRoles(seed = 2L))
        session.ackIntroForAll(players)
        session.submit(WhodunitAction.AdvanceFromIntro)
        session.ackBriefingForAll(players)
        for (i in 1..4) session.submit(WhodunitAction.AdvanceBriefingCard(i))

        revealAndComplete(session, players[0].id)
        revealAndComplete(session, players[1].id)
        revealAndComplete(session, players[2].id)
        revealAndComplete(session, players[3].id)
        session.submit(WhodunitAction.AdvanceFromCharacterReveal)
        assertThat(phaseOf(session)).isInstanceOf(WhodunitPhase.Round::class)
    }

    @Test
    fun canonicalRevealCompletionClosesAllPrivateExposureFlags() = runTest {
        val payload = loadCase()
        val (session, _) = buildSession(payload, WhodunitIds.ClassicVoteModeId, players, seed = 22L)
        session.submit(WhodunitAction.AssignRoles(seed = 22L))
        session.ackIntroForAll(players)
        session.submit(WhodunitAction.AdvanceFromIntro)
        session.ackBriefingForAll(players)
        for (i in 1..4) session.submit(WhodunitAction.AdvanceBriefingCard(i))

        val generation = hostStateOf(session).public.roleAssignmentGeneration
        val completed = players[0].id
        session.submit(WhodunitAction.StartCharacterReveal(completed, generation))
        session.submit(WhodunitAction.CompleteCharacterReveal(completed, generation))

        val state = hostStateOf(session)
        assertThat(state.public.rolesViewed).isEqualTo(setOf(completed))
        val privateState = state.privatePerPlayer.getValue(completed)
        assertThat(privateState.dossierUnlocked).isEqualTo(false)
        assertThat(privateState.privateReviewOpen).isEqualTo(false)
    }

    @Test
    fun disconnect_during_character_reveal_pauses_and_expiry_ends_the_case() = runTest {
        val payload = loadCase()
        val (session, _) = buildSession(payload, WhodunitIds.ClassicVoteModeId, players, seed = 3L)
        session.submit(WhodunitAction.AssignRoles(seed = 3L))
        session.ackIntroForAll(players)
        session.submit(WhodunitAction.AdvanceFromIntro)
        session.ackBriefingForAll(players)
        for (i in 1..4) session.submit(WhodunitAction.AdvanceBriefingCard(i))

        session.submit(WhodunitAction.MarkPlayerDisconnected(players[3].id))
        assertThat(stateOf(session).public.paused).isEqualTo(true)

        // Private readiness submitted after the disconnect cannot advance a
        // partially revealed case.
        val generation = hostStateOf(session).public.roleAssignmentGeneration
        session.submit(WhodunitAction.CompleteCharacterReveal(players[0].id, generation))
        session.submit(WhodunitAction.CompleteCharacterReveal(players[1].id, generation))
        session.submit(WhodunitAction.CompleteCharacterReveal(players[2].id, generation))
        session.submit(WhodunitAction.AdvanceFromCharacterReveal)
        assertThat(phaseOf(session)).isInstanceOf(WhodunitPhase.CharacterReveal::class)

        session.submit(WhodunitAction.ContinueWithoutPlayer(players[3].id))
        assertThat(phaseOf(session)).isInstanceOf(WhodunitPhase.Reveal::class)
    }

    @Test
    fun reveal_completion_requires_an_authoritative_unlock_for_the_current_assignment() = runTest {
        val payload = loadCase()
        val (session, _) = buildSession(payload, WhodunitIds.ClassicVoteModeId, players, seed = 4L)
        session.submit(WhodunitAction.AssignRoles(seed = 4L))
        session.ackIntroForAll(players)
        session.submit(WhodunitAction.AdvanceFromIntro)
        session.ackBriefingForAll(players)
        for (i in 1..4) session.submit(WhodunitAction.AdvanceBriefingCard(i))

        val playerId = players.first().id
        val generation = hostStateOf(session).public.roleAssignmentGeneration
        session.submit(WhodunitAction.CompleteCharacterReveal(playerId, generation))

        var state = hostStateOf(session)
        assertThat(state.public.rolesViewed).isEmpty()
        assertThat(state.privatePerPlayer.getValue(playerId).dossierUnlocked).isEqualTo(false)

        session.submit(WhodunitAction.StartCharacterReveal(playerId, generation))
        session.submit(WhodunitAction.CompleteCharacterReveal(playerId, generation))
        state = hostStateOf(session)
        assertThat(state.public.rolesViewed).contains(playerId)
        assertThat(state.privatePerPlayer.getValue(playerId).dossierUnlocked).isEqualTo(false)
    }

    @Test
    fun delayed_reveal_commands_from_before_reroll_cannot_touch_the_new_dossier() = runTest {
        val payload = loadCase()
        val (session, _) = buildSession(payload, WhodunitIds.ClassicVoteModeId, players, seed = 5L)
        session.submit(WhodunitAction.AssignRoles(seed = 5L))
        session.ackIntroForAll(players)
        session.submit(WhodunitAction.AdvanceFromIntro)
        session.ackBriefingForAll(players)
        for (i in 1..4) session.submit(WhodunitAction.AdvanceBriefingCard(i))

        val playerId = players.first().id
        val oldGeneration = hostStateOf(session).public.roleAssignmentGeneration
        session.submit(WhodunitAction.StartCharacterReveal(playerId, oldGeneration))
        session.submit(WhodunitAction.RequestReroll)

        var state = hostStateOf(session)
        val newGeneration = state.public.roleAssignmentGeneration
        assertThat(newGeneration).isEqualTo(oldGeneration + 1L)
        assertThat(state.public.rolesViewed).isEmpty()
        assertThat(state.privatePerPlayer.getValue(playerId).dossierUnlocked).isEqualTo(false)

        session.submit(WhodunitAction.StartCharacterReveal(playerId, oldGeneration))
        session.submit(WhodunitAction.CompleteCharacterReveal(playerId, oldGeneration))
        state = hostStateOf(session)
        assertThat(state.public.rolesViewed).isEmpty()
        assertThat(state.privatePerPlayer.getValue(playerId).dossierUnlocked).isEqualTo(false)

        session.submit(WhodunitAction.StartCharacterReveal(playerId, newGeneration))
        session.submit(WhodunitAction.CompleteCharacterReveal(playerId, oldGeneration))
        state = hostStateOf(session)
        assertThat(state.privatePerPlayer.getValue(playerId).dossierUnlocked).isEqualTo(true)
        session.submit(WhodunitAction.CompleteCharacterReveal(playerId, newGeneration))
        state = hostStateOf(session)
        assertThat(state.public.rolesViewed).contains(playerId)
        assertThat(state.privatePerPlayer.getValue(playerId).dossierUnlocked).isEqualTo(false)
        assertThat(state.privatePerPlayer.getValue(playerId).privateReviewOpen).isEqualTo(false)
    }

    // ============================================================ Fixture ==

    private suspend fun loadCase(): WhodunitCase {
        val bundled = BundledWhodunitCases(
            knownCaseIds = listOf("last-dinner"),
            loadJson = { id -> runCatching { Res.readBytes("files/cases/$id.json").decodeToString() }.getOrNull() },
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
                installedAppVersion = SemVer(1, 0, 0),
                gameRegistry = DefaultGameRegistry(listOf(definition)),
            ),
            json = json,
        )
        val result = repo.loadCase(CaseId("last-dinner"), WhodunitPayloadValidator(json))
        return (result as Result.Success).data.payload
    }

    private fun TestScope.buildSession(
        payload: WhodunitCase,
        modeId: ModeId,
        players: List<Player>,
        seed: Long,
    ): Pair<TestWhodunitDriver, CoroutineScope> {
        val sessionScope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        val session = TestWhodunitDriver(
            definition = WhodunitDefinition(json),
            config = SessionConfig(
                sessionId = SessionId("simul-$seed"),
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
        return session to sessionScope
    }

    private fun phaseOf(session: TestWhodunitDriver) = session.publicState.value.state.phase

    private fun stateOf(session: TestWhodunitDriver) = session.publicState.value.state

    private fun hostStateOf(session: TestWhodunitDriver) = session.hostState.value.state

    private suspend fun revealAndComplete(
        session: TestWhodunitDriver,
        playerId: PlayerId,
    ) {
        val generation = hostStateOf(session).public.roleAssignmentGeneration
        session.submit(WhodunitAction.StartCharacterReveal(playerId, generation))
        session.submit(WhodunitAction.CompleteCharacterReveal(playerId, generation))
    }

}
