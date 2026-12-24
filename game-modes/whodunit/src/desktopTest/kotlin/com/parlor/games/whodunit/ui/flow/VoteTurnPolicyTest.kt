package com.parlor.games.whodunit.ui.flow

import com.parlor.core.ids.PlayerId
import com.parlor.games.whodunit.domain.state.VoteState
import kotlin.test.Test
import kotlin.test.assertEquals

class VoteTurnPolicyTest {
    private val host = PlayerId("host")
    private val alice = PlayerId("alice")
    private val bob = PlayerId("bob")
    private val ballot = listOf(host, alice, bob)

    @Test
    fun pass_and_play_can_sequence_every_local_voter() {
        ballot.forEachIndexed { index, voter ->
            assertEquals(
                VoteTurnPresentation.LocalBallot(voter),
                voteTurnPresentation(WhodunitViewer.PassAndPlay, collecting(index)),
            )
        }
    }

    @Test
    fun multi_device_host_can_open_only_the_hosts_own_ballot() {
        val hostMode = WhodunitViewer.MultiDevice(selfPlayerId = host, isHost = true)

        assertEquals(
            VoteTurnPresentation.LocalBallot(host),
            voteTurnPresentation(hostMode, collecting(0)),
        )
        assertEquals(
            VoteTurnPresentation.WaitingForVoter(alice),
            voteTurnPresentation(hostMode, collecting(1)),
        )
        assertEquals(
            VoteTurnPresentation.WaitingForVoter(bob),
            voteTurnPresentation(hostMode, collecting(2)),
        )
    }

    @Test
    fun multi_device_peer_can_open_only_its_own_ballot() {
        val aliceMode = WhodunitViewer.MultiDevice(selfPlayerId = alice, isHost = false)

        assertEquals(
            VoteTurnPresentation.WaitingForVoter(host),
            voteTurnPresentation(aliceMode, collecting(0)),
        )
        assertEquals(
            VoteTurnPresentation.LocalBallot(alice),
            voteTurnPresentation(aliceMode, collecting(1)),
        )
        assertEquals(
            VoteTurnPresentation.WaitingForVoter(bob),
            voteTurnPresentation(aliceMode, collecting(2)),
        )
    }

    @Test
    fun only_authoritative_devices_close_a_completed_vote() {
        val complete = collecting(ballot.size)

        assertEquals(
            VoteTurnPresentation.CloseByHost,
            voteTurnPresentation(WhodunitViewer.PassAndPlay, complete),
        )
        assertEquals(
            VoteTurnPresentation.CloseByHost,
            voteTurnPresentation(
                WhodunitViewer.MultiDevice(selfPlayerId = host, isHost = true),
                complete,
            ),
        )
        assertEquals(
            VoteTurnPresentation.WaitingForHostTally,
            voteTurnPresentation(
                WhodunitViewer.MultiDevice(selfPlayerId = alice, isHost = false),
                complete,
            ),
        )
    }

    @Test
    fun unsupported_or_malformed_turns_fail_closed() {
        assertEquals(
            VoteTurnPresentation.Unsupported,
            voteTurnPresentation(WhodunitViewer.Unsupported, collecting(0)),
        )
        assertEquals(
            VoteTurnPresentation.Unsupported,
            voteTurnPresentation(WhodunitViewer.PassAndPlay, collecting(-1)),
        )
        assertEquals(
            VoteTurnPresentation.Unsupported,
            voteTurnPresentation(WhodunitViewer.PassAndPlay, collecting(ballot.size + 1)),
        )
    }

    private fun collecting(currentVoterIndex: Int) = VoteState.Collecting(
        isElimination = true,
        ballotPlayerIds = ballot,
        currentVoterIndex = currentVoterIndex,
    )
}
