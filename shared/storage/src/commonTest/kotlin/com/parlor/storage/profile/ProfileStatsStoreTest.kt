package com.parlor.storage.profile

import com.parlor.core.ids.GameId
import com.parlor.storage.snapshot.SnapshotFileSystem
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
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

private class ProfileFiles : SnapshotFileSystem {
    val data = mutableMapOf<String, ByteArray>()
    var failWrites = false
    var profile: String?
        get() = data[PersistentProfileStatsStore.FILE_NAME]?.decodeToString()
        set(value) {
            if (value != null) data[PersistentProfileStatsStore.FILE_NAME] = value.encodeToByteArray()
            else data.remove(PersistentProfileStatsStore.FILE_NAME)
        }
    override suspend fun read(name: String): ByteArray? = data[name]
    override suspend fun readAuthenticated(name: String): ByteArray? = data[name]
    override suspend fun write(name: String, bytes: ByteArray) {
        check(!failWrites)
        data[name] = bytes
    }
    override suspend fun delete(name: String) { data.remove(name) }
    override suspend fun list(): List<String> = data.keys.toList()
}
