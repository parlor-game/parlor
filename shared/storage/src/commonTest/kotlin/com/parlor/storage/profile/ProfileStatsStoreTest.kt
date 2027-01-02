package com.parlor.storage.profile

import com.parlor.core.ids.GameId
import com.parlor.core.ids.SessionId
import com.parlor.core.result.Result
import com.parlor.storage.snapshot.FileBackedSnapshotStore
import com.parlor.storage.snapshot.SnapshotFileSystem
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import kotlinx.serialization.json.Json
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ProfileStatsStoreTest {
    @Test
    fun six_games_and_neutral_results_have_accurate_statistics_and_leaderboard() = runTest {
        val store = InMemoryProfileStatsStore()
        val games = listOf("whodunit", "mafia", "last-light", "word-impostor", "ghamza", "egyptian-dominoes")
        games.forEachIndexed { index, game ->
            val standing = when (game) {
                "ghamza" -> MatchStanding.NoWinner
                "egyptian-dominoes" -> MatchStanding.Loss
                else -> MatchStanding.Win
            }
            store.recordMatch(record(index, game, standing))
        }
        store.recordPartyNight("night:five", "match:5")
        store.recordPartyNight("night:five", "match:5")
        store.recordPartyNight("night:missing", "match:missing")

        val profile = store.ledger.value
        assertEquals(6, profile.statistics.matchesPlayed)
        assertEquals(4, profile.statistics.wins)
        assertEquals(4, profile.statistics.bestStreak)
        assertEquals(0, profile.statistics.currentStreak)
        assertEquals(1, profile.statistics.partyNights)
        assertEquals(games.toSet(), profile.statistics.byGame.keys.map { it.raw }.toSet())
        assertEquals(GameStatistics(1, 0), profile.statistics.byGame[GameId("ghamza")])
        assertEquals(MatchStanding.NoWinner, profile.recentMatches.first { it.gameId == GameId("ghamza") }.localStanding)
        assertEquals(listOf(LocalLeaderboardEntry("Guest", 6, 1)), profile.leaderboard)
        assertTrue(profile.achievements.all { it.unlocked })
    }

    @Test
    fun duplicate_calls_eviction_restart_and_explicit_reset_never_resurrect_a_receipt() = runTest {
        val files = ProfileFiles()
        var store = PersistentProfileStatsStore(files)
        val first = record(0)
        List(5) { async { store.recordMatch(first) } }.awaitAll()
        assertEquals(1, store.ledger.value.statistics.matchesPlayed)
        for (id in 1..MAX_HISTORY) store.recordMatch(record(id))
        val total = MAX_HISTORY + 1
        assertEquals(MAX_HISTORY, store.ledger.value.recentMatches.size)
        val newest = store.ledger.value.recentMatches.first()
        assertFalse(first in store.ledger.value.recentMatches)

        store = PersistentProfileStatsStore(files)
        store.recordMatch(first)
        store.recordMatch(newest)
        assertEquals(total, store.ledger.value.statistics.matchesPlayed)
        assertEquals(total, store.ledger.value.statistics.bestStreak)
        files.data["saved.snapshot.json"] = byteArrayOf(1)
        assertTrue(store.reset())
        store = PersistentProfileStatsStore(files)
        store.recordMatch(first)
        store.recordMatch(newest)
        assertEquals(0, store.ledger.value.statistics.matchesPlayed)
        assertTrue(store.ledger.value.recentMatches.isEmpty())
        assertTrue(store.ledger.value.achievements.none { it.unlocked })
        assertNotNull(files.data["saved.snapshot.json"])
        assertFalse(files.profile.orEmpty().contains("Guest"))
        store.recordMatch(record(total))
        assertEquals(1, store.ledger.value.statistics.matchesPlayed)
    }

    @Test
    fun a_full_receipt_index_stays_bounded_and_cannot_count_a_replay() = runTest {
        val files = ProfileFiles()
        val receipts = Json.encodeToString(List(MAX_RECEIPTS) { "match:$it" })
        files.profile = """{"version":2,"receipts":$receipts}"""
        val store = PersistentProfileStatsStore(files)
        val payload = files.profile
        store.recordMatch(record(0))
        store.recordMatch(record(MAX_RECEIPTS))
        assertEquals(ProfileHistoryStatus.Full, store.ledger.value.status)
        assertEquals(0, store.ledger.value.statistics.matchesPlayed)
        assertEquals(payload, files.profile)
    }

    @Test
    fun legacy_records_migrate_once_and_duplicates_do_not_inflate_stats() = runTest {
        val files = ProfileFiles()
        val first = Json.encodeToString(record(0))
        files.profile = """{"version":1,"matches":[$first,$first]}"""
        var store = PersistentProfileStatsStore(files)
        store.load()
        assertEquals(1, store.ledger.value.statistics.matchesPlayed)
        assertTrue(files.profile.orEmpty().contains(""""version":2"""))

        store = PersistentProfileStatsStore(files)
        store.recordMatch(record(0))
        assertEquals(1, store.ledger.value.statistics.matchesPlayed)
    }

    @Test
    fun corrupt_future_and_oversized_payloads_fail_closed_until_explicit_reset() = runTest {
        val invalidBlobs = listOf(
            """{"version":99}""",
            """{"receipts":[]}""",
            """{"version":2,"history":[[[]}""",
            "[".repeat(100),
            " ".repeat(PersistentProfileStatsStore.MAX_PROFILE_BYTES + 1),
        )
        for (blob in invalidBlobs) {
            val files = ProfileFiles().apply { profile = blob }
            val store = PersistentProfileStatsStore(files)
            store.recordMatch(record(0))
            assertEquals(ProfileHistoryStatus.Unavailable, store.ledger.value.status)
            assertEquals(0, store.ledger.value.statistics.matchesPlayed)
            assertTrue(files.profile == blob)
            assertTrue(store.reset())
            store.recordMatch(record(1))
            assertEquals(ProfileHistoryStatus.Ready, store.ledger.value.status)
            assertEquals(1, store.ledger.value.statistics.matchesPlayed)
        }
    }

    @Test
    fun schema_accepts_only_public_outcome_fields() = runTest {
        val files = ProfileFiles()
        val store = PersistentProfileStatsStore(files)
        store.recordMatch(record(0))
        val saved = assertNotNull(files.profile)
        val recordJson = Json.encodeToString(record(0))
        for (field in listOf("roleMap", "privateHand", "roomSecret", "rejoinCredential", "playerId")) {
            assertFalse(saved.contains(field))
            val withPrivateField = recordJson.replaceFirst("{", """{"$field":"private",""")
            files.profile = """{"version":1,"matches":[$withPrivateField]}"""
            val reloaded = PersistentProfileStatsStore(files)
            reloaded.load()
            assertEquals(ProfileHistoryStatus.Unavailable, reloaded.ledger.value.status)
        }
    }

    @Test
    fun failed_write_leaves_visible_statistics_at_last_persisted_value() = runTest {
        val files = ProfileFiles()
        val store = PersistentProfileStatsStore(files)
        store.recordMatch(record(0))
        files.failWrites = true
        store.recordMatch(record(1))
        assertEquals(ProfileHistoryStatus.Unavailable, store.ledger.value.status)
        assertEquals(1, store.ledger.value.statistics.matchesPlayed)
        files.failWrites = false
        store.recordMatch(record(1))
        assertEquals(ProfileHistoryStatus.Ready, store.ledger.value.status)
        assertEquals(2, store.ledger.value.statistics.matchesPlayed)
    }

    @Test
    fun cancellation_after_disk_commit_cannot_make_the_next_write_overwrite_the_receipt() = runTest {
        val files = ProfileFiles()
        val store = PersistentProfileStatsStore(files)
        store.load()
        val first = launch { store.recordMatch(record(0)) }
        files.afterCommit = {
            first.cancel()
            yield()
        }
        first.join()
        files.afterCommit = {}
        assertTrue(first.isCancelled)
        assertEquals(1, store.ledger.value.statistics.matchesPlayed)

        store.recordMatch(record(1))
        val reopened = PersistentProfileStatsStore(files)
        reopened.recordMatch(record(0))
        assertEquals(listOf("match:1", "match:0"), reopened.ledger.value.recentMatches.map { it.completionId })
        assertEquals(2, reopened.ledger.value.statistics.matchesPlayed)
    }

    @Test
    fun receipt_enrichment_requires_the_same_local_identity_but_allows_a_roster_reorder() = runTest {
        val store = InMemoryProfileStatsStore()
        val first = record(0)
        val partial = first.copy(participants = listOf(first.participants.first(), MatchParticipant("Guest", MatchStanding.Unknown)))
        store.recordMatch(partial)
        val differentLocal = first.copy(
            participants = listOf(MatchParticipant("Local", MatchStanding.Loss), MatchParticipant("Guest", MatchStanding.Win)),
            localSeatIndex = 1,
        )
        store.recordMatch(differentLocal)
        assertEquals(listOf(partial), store.ledger.value.recentMatches)

        val duplicateGuest = first.copy(participants = first.participants + MatchParticipant("Guest", MatchStanding.Win))
        store.recordMatch(duplicateGuest)
        assertEquals(listOf(partial), store.ledger.value.recentMatches)

        store.recordMatch(first.copy(participants = first.participants.reversed(), localSeatIndex = 1))
        assertEquals(listOf(first), store.ledger.value.recentMatches)
        assertEquals(1, store.ledger.value.statistics.matchesPlayed)
    }

    @Test
    fun unfinished_snapshot_listing_ignores_the_profile_ledger_even_after_reset() = runTest {
        val files = ProfileFiles()
        val store = PersistentProfileStatsStore(files)
        val snapshots = FileBackedSnapshotStore(files, Json)
        store.recordMatch(record(0))
        assertNotNull(files.profile)
        assertEquals(Result.Success(emptyList<SessionId>()), snapshots.listUnfinished())

        files.data["saved.snapshot.json"] = byteArrayOf(1)
        files.data["player-profile-ledger.json.tmp"] = byteArrayOf(2)
        assertTrue(store.reset())
        assertEquals(Result.Success(listOf(SessionId("saved"))), snapshots.listUnfinished())
    }

    @Test
    fun filesystem_operations_stay_outside_serialization_context_and_ledger_properties_are_memoized() = runTest {
        val marker = ProfileSerializationContext()
        val files = ProfileFiles(forbiddenContext = marker)
        val store = PersistentProfileStatsStore(
            files = files,
            serializationContext = StandardTestDispatcher(testScheduler) + marker,
        )

        store.recordMatch(record(0))
        val ledger = store.ledger.value
        assertEquals(1, ledger.statistics.matchesPlayed)
        assertSame(ledger.achievements, ledger.achievements)
        assertSame(ledger.leaderboard, ledger.leaderboard)

        val reloaded = PersistentProfileStatsStore(
            files = files,
            serializationContext = StandardTestDispatcher(testScheduler) + marker,
        )
        reloaded.load()
        assertEquals(1, reloaded.ledger.value.statistics.matchesPlayed)
    }

    private fun record(id: Int, game: String = "last-light", standing: MatchStanding = MatchStanding.Win): MatchHistoryRecord {
        val opponent = when (standing) {
            MatchStanding.Win -> MatchStanding.Loss
            MatchStanding.Loss -> MatchStanding.Win
            else -> standing
        }
        return MatchHistoryRecord(
            "match:$id", GameId(game), listOf(MatchParticipant("Local", standing), MatchParticipant("Guest", opponent)), 0,
        )
    }
}

private class ProfileSerializationContext : CoroutineContext.Element {
    override val key: CoroutineContext.Key<*> = Key

    companion object Key : CoroutineContext.Key<ProfileSerializationContext>
}

private class ProfileFiles(
    private val forbiddenContext: ProfileSerializationContext? = null,
) : SnapshotFileSystem {
    val data = mutableMapOf<String, ByteArray>()
    var failWrites = false
    var afterCommit: suspend () -> Unit = {}
    var profile: String?
        get() = data[PersistentProfileStatsStore.FILE_NAME]?.decodeToString()
        set(value) {
            if (value != null) data[PersistentProfileStatsStore.FILE_NAME] = value.encodeToByteArray()
            else data.remove(PersistentProfileStatsStore.FILE_NAME)
        }
    override suspend fun read(name: String): ByteArray? {
        forbiddenContext?.let { assertNull(currentCoroutineContext()[ProfileSerializationContext.Key]) }
        return data[name]
    }
    override suspend fun readAuthenticated(name: String): ByteArray? {
        forbiddenContext?.let { assertNull(currentCoroutineContext()[ProfileSerializationContext.Key]) }
        return data[name]
    }
    override suspend fun write(name: String, bytes: ByteArray) {
        forbiddenContext?.let { assertNull(currentCoroutineContext()[ProfileSerializationContext.Key]) }
        check(!failWrites)
        data[name] = bytes
        afterCommit()
    }
    override suspend fun delete(name: String) { data.remove(name) }
    override suspend fun list(): List<String> = data.keys.toList()
}
