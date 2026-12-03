package com.parlor.games.whodunit.content

import com.parlor.content.datasource.InMemoryCachedCaseDataSource
import com.parlor.content.datasource.OfflineRemoteCaseDataSource
import com.parlor.content.repository.DefaultCaseRepository
import com.parlor.content.validation.DefaultCaseValidator
import com.parlor.core.ids.CaseId
import com.parlor.core.ids.PlayerId
import com.parlor.core.ids.SessionId
import com.parlor.core.random.RandomSource
import com.parlor.core.result.Result
import com.parlor.core.time.SystemClock
import com.parlor.core.versioning.SemVer
import com.parlor.engine.registry.DefaultGameRegistry
import com.parlor.engine.session.SessionConfig
import com.parlor.engine.state.Player
import com.parlor.games.whodunit.WhodunitDefinition
import com.parlor.games.whodunit.WhodunitIds
import com.parlor.games.whodunit.domain.action.WhodunitAction
import com.parlor.games.whodunit.domain.phase.WhodunitPhase
import com.parlor.games.whodunit.domain.reducer.WhodunitReducerContext
import com.parlor.games.whodunit.domain.state.PlayerRole
import com.parlor.games.whodunit.resources.Res
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.jetbrains.compose.resources.ExperimentalResourceApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalResourceApi::class)
class WhodunitContentPackTest {
    @Test
    fun absent_or_out_of_range_history_keeps_all_seven_cases_eligible() {
        val pack = checkNotNull(WhodunitPacks.resolve())
        val invalid = setOf(Int.MIN_VALUE, -1, pack.metadata.itemCount, Int.MAX_VALUE)
        val cases = pack.available(emptySet())
        assertEquals(7, cases.size)
        assertEquals(cases, pack.available(invalid))
        val first = checkNotNull(pack.draw(invalid, RandomSource.seeded(12)))
        val used = pack.record(invalid, first)
        assertEquals(1, pack.progress(used))
        assertEquals(cases - first, pack.available(used + invalid))
    }

    @Test
    fun offlinePackStartsEachValidatedCaseOnceAndKeepsOtherCasesAndSolutionsPrivate() = runTest {
        val pack = checkNotNull(WhodunitPacks.resolve())
        val game = WhodunitIds.GameId
        assertNull(WhodunitPacks.catalog.resolve(game, WhodunitIds.VERSION + 1, pack.metadata.id))
        val json = Json { encodeDefaults = true }
        val definition = WhodunitDefinition(json)
        val repository = DefaultCaseRepository(
            remote = OfflineRemoteCaseDataSource(),
            cache = InMemoryCachedCaseDataSource(),
            bundled = BundledWhodunitCases(bundledWhodunitCaseIds, { id ->
                Res.readBytes("files/cases/$id.json").decodeToString()
            }, json),
            validator = DefaultCaseValidator(json, 1, SemVer(4, 0, 0), DefaultGameRegistry(listOf(definition))),
            json = json,
        )
        val summaries = assertIs<Result.Success<*>>(repository.listCases(game))
        assertEquals(pack.metadata.itemCount, (summaries.data as List<*>).size)
        val seen = mutableSetOf<String>()
        var history = emptySet<Int>()
        val random = RandomSource.seeded(12)
        repeat(pack.metadata.itemCount) { index ->
            val id = checkNotNull(pack.draw(history, random))
            assertTrue(seen.add(id))
            history = pack.record(history, id)
            val case = when (val loaded = repository.loadCase(CaseId(id), WhodunitPayloadValidator(json))) {
                is Result.Success -> loaded.data
                is Result.Failure -> error("Offline case validation failed")
            }
            assertTrue(case.envelope.language in pack.metadata.locales)
            val players = List(6) { Player(PlayerId("p$it"), "Player $it", it) }
            val seed = index.toLong()
            val config = SessionConfig(SessionId("session-$index"), CaseId(id), WhodunitIds.ClassicVoteModeId, players, seed)
            val state = definition.reducer().reduce(
                definition.createInitialState(config), WhodunitAction.AssignRoles(seed),
                WhodunitReducerContext(SystemClock, RandomSource.seeded(seed), case),
            ).newState
            assertIs<WhodunitPhase.PublicIntro>(state.phase)
            val public = definition.projectionPolicy().toPublic(state).state
            assertTrue(public.privatePerPlayer.isEmpty())
            assertEquals("redacted", public.hostOnly.killerCharacterId.raw)
            val publicPayload = json.encodeToString(public)
            assertTrue((bundledWhodunitCaseIds - id).none { it in publicPayload })
            assertFalse(pack.metadata.id in publicPayload)
            assertTrue(case.payload.revealNarratives.values.none { it in publicPayload })
            val innocent = players.first { it.id != state.hostOnly.killerId }
            val projection = definition.projectionPolicy().toPlayer(state, innocent.id).state
            assertEquals(setOf(innocent.id), projection.privatePerPlayer.keys)
            assertEquals(PlayerRole.Innocent, projection.privatePerPlayer.getValue(innocent.id).role)
            assertEquals(public.hostOnly, projection.hostOnly)
        }
        assertEquals(bundledWhodunitCaseIds.toSet(), seen)
        assertEquals(1, pack.record(history, checkNotNull(pack.draw(history, random))).size)
    }
}
