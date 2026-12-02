package com.parlor.app.shell.game.multiplayer

import com.parlor.app.shell.game.GhamzaGameShellBinding
import com.parlor.app.shell.profile.ProfileCompletionRecorder
import com.parlor.app.storage.DesktopSnapshotFileSystem
import com.parlor.games.ghamza.GhamzaDefinition
import com.parlor.games.ghamza.domain.GhamzaAction
import com.parlor.games.ghamza.domain.GhamzaSettings
import com.parlor.networking.room.SendTarget
import com.parlor.storage.profile.InMemoryProfileStatsStore
import com.parlor.storage.profile.MatchStanding
import com.parlor.storage.profile.PersistentProfileStatsStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class MatchProfileRecordingTest {
    @Test
    fun authenticated_ghamza_completion_and_rematch_record_once_across_peer_restart() = runTest {
        val directory = Files.createTempDirectory("parlor-profile-test")
        val dispatcher = StandardTestDispatcher(testScheduler)
        fun peerStore() = PersistentProfileStatsStore(
            DesktopSnapshotFileSystem(directory.resolve("profile"), ioDispatcher = dispatcher), dispatcher,
        )
        val hostProfile = InMemoryProfileStatsStore()
        val peerProfile = peerStore()
        val players = gamePlayers(3)
        val peerId = players.last().id
        val fixture = MultiplayerGameFixture(
            this, GhamzaGameShellBinding(GhamzaDefinition()), players,
            caseId = GhamzaSettings(rounds = 1).caseId,
            hostCompletion = ProfileCompletionRecorder(hostProfile),
            peerCompletions = mapOf(peerId to ProfileCompletionRecorder(peerProfile)),
        )
        try {
            fixture.attachPeers()
            assertEquals(0, peerProfile.ledger.value.statistics.matchesPlayed)
            val first = fixture.session.currentState()
            repeat(2) { index ->
                val round = fixture.session.currentState()
                val token = round.public.token
                val winker = checkNotNull(round.hostOnly.winker)
                val guests = players.filter { it.id != winker }
                players.forEach { fixture.perform(GhamzaAction.Ready(it.id, token), it.id) }
                fixture.perform(GhamzaAction.Winked(guests.first().id, token, 1), guests.first().id)
                fixture.perform(GhamzaAction.Guess(guests.last().id, token, winker), guests.last().id)
                if (index == 0) fixture.perform(GhamzaAction.Rematch(first.public.token))
            }
            assertEquals(2, hostProfile.ledger.value.statistics.matchesPlayed)
            val profile = peerProfile.ledger.value
            assertEquals(2, profile.statistics.matchesPlayed)
            assertEquals(0, profile.statistics.wins)
            assertTrue(profile.recentMatches.all { it.localStanding == MatchStanding.NoWinner })
            assertEquals(hostProfile.ledger.value.recentMatches.map { it.completionId }, profile.recentMatches.map { it.completionId })

            val lastSnapshot = fixture.latestSnapshot(peerId)
            fixture.peers.getValue(peerId).close()
            val reloaded = peerStore()
            fixture.peers[peerId] = fixture.createPeer(peerId, ProfileCompletionRecorder(reloaded))
            fixture.deliver(SendTarget.Direct(peerId), lastSnapshot)
            runCurrent()
            reloaded.load()
            assertEquals(profile, reloaded.ledger.value)
        } finally {
            fixture.close()
            directory.toFile().deleteRecursively()
        }
    }

    @Test
    fun abandoning_an_active_match_leaves_no_history() = runTest {
        val profile = InMemoryProfileStatsStore()
        val fixture = MultiplayerGameFixture(
            this, GhamzaGameShellBinding(GhamzaDefinition()), hostCompletion = ProfileCompletionRecorder(profile),
        )
        try {
            fixture.attachPeers()
            fixture.host.terminate(com.parlor.networking.protocol.SessionEndReason.Cancelled)
            runCurrent()
            assertEquals(0, profile.ledger.value.statistics.matchesPlayed)
            assertEquals(0, profile.ledger.value.statistics.wins)
        } finally {
            fixture.close()
        }
    }
}
