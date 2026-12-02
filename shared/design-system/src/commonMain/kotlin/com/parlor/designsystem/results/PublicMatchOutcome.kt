package com.parlor.designsystem.results

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import org.jetbrains.compose.resources.StringResource

/**
 * Completed public facts for the app's summary UI. Labels are bundled resources, and seats
 * are one-based positions at the table. No names, identifiers, or game content cross this boundary.
 */
data class PublicMatchOutcome(
    val title: StringResource,
    val finish: PublicMatchFinish,
    val rounds: Int? = null,
)

sealed interface PublicMatchFinish {
    data class Side(val label: StringResource) : PublicMatchFinish
    data class WinningSeats(val numbers: List<Int>, val score: Int? = null) : PublicMatchFinish
    data class FinalRoundWinner(val number: Int) : PublicMatchFinish
}

/** The composition root supplies the result card. Game-only previews can omit it. */
val LocalPublicMatchSummary = staticCompositionLocalOf<@Composable (PublicMatchOutcome) -> Unit> { {} }

@Composable
fun PublicMatchSummary(outcome: PublicMatchOutcome?) {
    if (outcome != null) LocalPublicMatchSummary.current(outcome)
}
