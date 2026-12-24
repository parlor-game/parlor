package com.parlor.games.whodunit.ui.flow

import com.parlor.core.ids.PlayerId
import com.parlor.games.whodunit.domain.state.VoteState

/**
 * Device-local viewer identity for rendering Whodunit phases and votes.
 *
 * Pass-and-play shares one trusted local device across every player.
 * Multi-device locks each device (host or peer) to its own seated player.
 */
internal sealed interface WhodunitViewer {
    val isHost: Boolean
    val isMultiDevice: Boolean

    data object PassAndPlay : WhodunitViewer {
        override val isHost: Boolean = true
        override val isMultiDevice: Boolean = false
    }

    data class MultiDevice(
        val selfPlayerId: PlayerId,
        override val isHost: Boolean,
    ) : WhodunitViewer {
        override val isMultiDevice: Boolean = true
    }

    data object Unsupported : WhodunitViewer {
        override val isHost: Boolean = true
        override val isMultiDevice: Boolean = false
    }
}

/**
 * Device-local presentation decision for one authoritative voting turn.
 *
 * A multi-device host is still only one player: it may render a ballot for
 * its own identity, never for a remote player. Pass-and-play is deliberately
 * different because every player shares the same trusted local device.
 */
internal sealed interface VoteTurnPresentation {
    data class LocalBallot(val voterId: PlayerId) : VoteTurnPresentation
    data class WaitingForVoter(val voterId: PlayerId) : VoteTurnPresentation
    data object CloseByHost : VoteTurnPresentation
    data object WaitingForHostTally : VoteTurnPresentation
    data object Unsupported : VoteTurnPresentation
}

/**
 * Resolves which voting surface this device may present without mutating
 * state. The returned [VoteTurnPresentation.LocalBallot.voterId] is the only
 * identity the UI may place in CastVote/RefuseToVote actions.
 */
internal fun voteTurnPresentation(
    viewer: WhodunitViewer,
    vote: VoteState.Collecting,
): VoteTurnPresentation {
    if (vote.currentVoterIndex !in 0..vote.ballotPlayerIds.size) {
        return VoteTurnPresentation.Unsupported
    }
    val nextVoter = vote.ballotPlayerIds.getOrNull(vote.currentVoterIndex)
        ?: return if (viewer.isHost) {
            VoteTurnPresentation.CloseByHost
        } else {
            VoteTurnPresentation.WaitingForHostTally
        }

    return when (viewer) {
        WhodunitViewer.PassAndPlay -> VoteTurnPresentation.LocalBallot(nextVoter)
        is WhodunitViewer.MultiDevice -> if (viewer.selfPlayerId == nextVoter) {
            VoteTurnPresentation.LocalBallot(nextVoter)
        } else {
            VoteTurnPresentation.WaitingForVoter(nextVoter)
        }
        WhodunitViewer.Unsupported -> VoteTurnPresentation.Unsupported
    }
}
