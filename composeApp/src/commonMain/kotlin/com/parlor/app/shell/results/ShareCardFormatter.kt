package com.parlor.app.shell.results

import androidx.compose.runtime.Composable
import com.parlor.app.resources.Res
import com.parlor.app.resources.share_final_round_winner
import com.parlor.app.resources.share_match_title
import com.parlor.app.resources.share_no_match_winner
import com.parlor.app.resources.share_party_completed
import com.parlor.app.resources.share_party_row
import com.parlor.app.resources.share_party_scored
import com.parlor.app.resources.share_party_title
import com.parlor.app.resources.share_rounds
import com.parlor.app.resources.share_score
import com.parlor.app.resources.share_seat_separator
import com.parlor.app.resources.share_winning_seat
import com.parlor.app.resources.share_winning_seats
import com.parlor.designsystem.results.PublicMatchFinish
import com.parlor.designsystem.results.PublicMatchOutcome
import org.jetbrains.compose.resources.stringResource

internal class ShareCardContent private constructor(
    val heading: String,
    val details: List<String>,
    val payload: PublicSharePayload,
) {
    companion object {
        fun fromLocalizedLines(heading: String, details: List<String>): ShareCardContent? =
            PublicSharePayload.fromLocalizedLines(listOf(heading) + details)?.let { ShareCardContent(heading, details, it) }
    }
}

@Composable
internal fun formatMatchShareCard(outcome: PublicMatchOutcome): ShareCardContent? {
    val heading = stringResource(Res.string.share_match_title, stringResource(outcome.title))
    val details = when (val finish = outcome.finish) {
        is PublicMatchFinish.Side -> listOf(stringResource(finish.label))
        is PublicMatchFinish.WinningSeats -> winningSeats(finish)
        is PublicMatchFinish.FinalRoundWinner -> listOf(
            stringResource(Res.string.share_final_round_winner, finish.number),
            stringResource(Res.string.share_no_match_winner),
        )
    }
    val rounds = outcome.rounds?.let { stringResource(Res.string.share_rounds, it) }
    return ShareCardContent.fromLocalizedLines(heading, details + listOfNotNull(rounds))
}

@Composable
private fun winningSeats(finish: PublicMatchFinish.WinningSeats): List<String> {
    val numbers = finish.numbers.sorted().distinct()
    val label = if (numbers.size == 1) {
        stringResource(Res.string.share_winning_seat, numbers.single())
    } else {
        stringResource(Res.string.share_winning_seats, numbers.joinToString(stringResource(Res.string.share_seat_separator) + " "))
    }
    return listOfNotNull(label, finish.score?.let { stringResource(Res.string.share_score, it) })
}

@Composable
internal fun formatPartyShareCard(highlights: PartyHighlights): ShareCardContent? {
    val heading = stringResource(Res.string.share_party_title)
    val counts = listOf(
        stringResource(Res.string.share_party_completed, highlights.completedMatches),
        stringResource(Res.string.share_party_scored, highlights.scoredMatches),
    )
    val standings = highlights.standings.map {
        stringResource(Res.string.share_party_row, it.number, it.wins, it.played)
    }
    return ShareCardContent.fromLocalizedLines(heading, counts + standings)
}
