package com.parlor.app.shell.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.parlor.app.resources.Res
import com.parlor.app.resources.profile_achievement_complete
import com.parlor.app.resources.profile_achievement_first_match
import com.parlor.app.resources.profile_achievement_first_night
import com.parlor.app.resources.profile_achievement_first_win
import com.parlor.app.resources.profile_achievement_progress
import com.parlor.app.resources.profile_achievement_streak
import com.parlor.app.resources.profile_achievements
import com.parlor.app.resources.profile_best_streak
import com.parlor.app.resources.profile_cancel
import com.parlor.app.resources.profile_current_streak
import com.parlor.app.resources.profile_game_breakdown
import com.parlor.app.resources.profile_game_stats
import com.parlor.app.resources.profile_history
import com.parlor.app.resources.profile_history_empty
import com.parlor.app.resources.profile_history_full
import com.parlor.app.resources.profile_history_unavailable
import com.parlor.app.resources.profile_leaderboard
import com.parlor.app.resources.profile_leaderboard_empty
import com.parlor.app.resources.profile_leaderboard_entry
import com.parlor.app.resources.profile_leaderboard_help
import com.parlor.app.resources.profile_matches_played
import com.parlor.app.resources.profile_matches_won
import com.parlor.app.resources.profile_outcome_loss
import com.parlor.app.resources.profile_outcome_no_winner
import com.parlor.app.resources.profile_outcome_shared
import com.parlor.app.resources.profile_outcome_unknown
import com.parlor.app.resources.profile_outcome_win
import com.parlor.app.resources.profile_party_nights
import com.parlor.app.resources.profile_reset
import com.parlor.app.resources.profile_reset_body
import com.parlor.app.resources.profile_reset_failed
import com.parlor.app.resources.profile_reset_title
import com.parlor.app.resources.profile_stats
import com.parlor.app.resources.profile_stats_help
import com.parlor.app.resources.profile_unknown_game
import com.parlor.app.resources.stat_details
import com.parlor.app.resources.stat_played
import com.parlor.app.resources.stat_streak
import com.parlor.app.resources.stat_wins
import com.parlor.app.shell.game.LocalCatalogArt
import com.parlor.core.ids.GameId
import com.parlor.designsystem.components.AdaptiveCardGrid
import com.parlor.designsystem.components.CatalogCover
import com.parlor.designsystem.components.LibraryText
import com.parlor.designsystem.components.ParlorButton
import com.parlor.designsystem.components.ParlorButtonVariant
import com.parlor.designsystem.components.ParlorCard
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.localization.asBidiArgument
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.storage.profile.AchievementId
import com.parlor.storage.profile.MatchStanding
import com.parlor.storage.profile.PlayerProfileLedger
import com.parlor.storage.profile.ProfileHistoryStatus
import com.parlor.storage.profile.ProfileStatsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun ProfileHistoryContent(ledger: PlayerProfileLedger, titles: Map<GameId, String>) {
    when (ledger.status) {
        ProfileHistoryStatus.Ready -> Unit
        ProfileHistoryStatus.Unavailable -> ProfileStatus(stringResource(Res.string.profile_history_unavailable))
        ProfileHistoryStatus.Full -> ProfileStatus(stringResource(Res.string.profile_history_full))
    }
    StatisticsCard(ledger)
    AchievementsCard(ledger)
    RecentMatchesCard(ledger, titles)
    StatisticsDetails(ledger, titles)
    LeaderboardCard(ledger)
}

private data class ProfileFigure(val value: Int, val label: String, val summary: String)

@Composable
private fun StatisticsCard(ledger: PlayerProfileLedger) {
    val stats = ledger.statistics
    val figures = listOf(
        ProfileFigure(stats.matchesPlayed, stringResource(Res.string.stat_played),
            stringResource(Res.string.profile_matches_played, stats.matchesPlayed)),
        ProfileFigure(stats.wins, stringResource(Res.string.stat_wins),
            stringResource(Res.string.profile_matches_won, stats.wins)),
        ProfileFigure(stats.currentStreak, stringResource(Res.string.stat_streak),
            stringResource(Res.string.profile_current_streak, stats.currentStreak)),
    )
    ProfileSection(stringResource(Res.string.profile_stats)) {
        AdaptiveCardGrid(figures, columns = 3) { figure ->
            Column(Modifier.fillMaxWidth().background(ParlorTheme.colors.surfaceInset, RoundedCornerShape(12.dp))
                .padding(8.dp).clearAndSetSemantics { text = AnnotatedString(figure.summary) }) {
                Text(figure.value.toString(), style = ParlorTheme.typography.displayMedium, color = ParlorTheme.colors.accentEmber)
                ProfileDetail(figure.label)
            }
        }
    }
}

@Composable
private fun StatisticsDetails(ledger: PlayerProfileLedger, titles: Map<GameId, String>) {
    ProfileSection(stringResource(Res.string.stat_details)) {
        val stats = ledger.statistics
        ProfileDetail(stringResource(Res.string.profile_best_streak, stats.bestStreak))
        ProfileDetail(stringResource(Res.string.profile_party_nights, stats.partyNights))
        ProfileDetail(stringResource(Res.string.profile_stats_help))
        if (stats.byGame.isNotEmpty()) {
            ProfileHeading(stringResource(Res.string.profile_game_breakdown))
            val unknown = stringResource(Res.string.profile_unknown_game)
            for ((game, counts) in stats.byGame.entries.sortedBy { titles[it.key] ?: it.key.raw }) {
                ProfileDetail(stringResource(Res.string.profile_game_stats, titles[game] ?: unknown, counts.matchesPlayed, counts.wins))
            }
        }
    }
}

@Composable
private fun AchievementsCard(ledger: PlayerProfileLedger) {
    ProfileSection(stringResource(Res.string.profile_achievements)) {
        AdaptiveCardGrid(ledger.achievements.toList()) { achievement ->
            val criterion = stringResource(when (achievement.id) {
                AchievementId.FirstMatch -> Res.string.profile_achievement_first_match
                AchievementId.FirstWin -> Res.string.profile_achievement_first_win
                AchievementId.ThreeWinStreak -> Res.string.profile_achievement_streak
                AchievementId.FirstPartyNight -> Res.string.profile_achievement_first_night
            })
            Column(Modifier.fillMaxWidth().background(ParlorTheme.colors.surfaceHigher, RoundedCornerShape(12.dp)).padding(8.dp)) {
                Icon(if (achievement.unlocked) ParlorIcons.Award else ParlorIcons.Lock, null,
                    tint = ParlorTheme.colors.accentEmber, modifier = Modifier.size(20.dp))
                LibraryText(criterion, ParlorTheme.typography.labelLarge, ParlorTheme.colors.textPrimary, minLines = 2)
                val status = if (achievement.unlocked) {
                    stringResource(Res.string.profile_achievement_complete)
                } else {
                    stringResource(Res.string.profile_achievement_progress, achievement.current, achievement.id.target)
                }
                ProfileDetail(status)
            }
        }
    }
}

@Composable
private fun RecentMatchesCard(ledger: PlayerProfileLedger, titles: Map<GameId, String>) {
    ProfileSection(stringResource(Res.string.profile_history)) {
        if (ledger.recentMatches.isEmpty()) ProfileDetail(stringResource(Res.string.profile_history_empty))
        val unknown = stringResource(Res.string.profile_unknown_game)
        for (match in ledger.recentMatches) {
            Row(horizontalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s)) {
                LocalCatalogArt.current[match.gameId]?.let { CatalogCover(it, Modifier.size(64.dp, 42.dp).clip(RoundedCornerShape(10.dp))) }
                Column {
                    LibraryText(titles[match.gameId] ?: unknown, ParlorTheme.typography.labelLarge, ParlorTheme.colors.textPrimary)
                    ProfileDetail(stringResource(when (match.localStanding) {
                        MatchStanding.Win -> Res.string.profile_outcome_win
                        MatchStanding.Loss -> Res.string.profile_outcome_loss
                        MatchStanding.NoWinner -> Res.string.profile_outcome_no_winner
                        MatchStanding.Unknown -> Res.string.profile_outcome_unknown
                        null -> Res.string.profile_outcome_shared
                    }))
                }
            }
        }
    }
}

@Composable
private fun LeaderboardCard(ledger: PlayerProfileLedger) {
    ProfileSection(stringResource(Res.string.profile_leaderboard)) {
        ProfileDetail(stringResource(Res.string.profile_leaderboard_help))
        val entries = remember(ledger.recentMatches) { ledger.leaderboard.take(LEADERBOARD_LIMIT) }
        if (entries.isEmpty()) ProfileDetail(stringResource(Res.string.profile_leaderboard_empty))
        for (entry in entries) {
            ProfileDetail(stringResource(
                Res.string.profile_leaderboard_entry, entry.displayName.asBidiArgument(), entry.wins, entry.matchesPlayed,
            ))
        }
    }
}

@Composable
internal fun ResetProfileHistory(store: ProfileStatsStore, scope: CoroutineScope) {
    var confirming by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val clear = stringResource(Res.string.profile_reset)
    ParlorButton(
        label = clear,
        contentDescription = clear,
        variant = ParlorButtonVariant.Destructive,
        modifier = Modifier.fillMaxWidth(),
        onClick = { confirming = true },
    )
    if (confirming) {
        AlertDialog(
            onDismissRequest = { if (!busy) confirming = false },
            title = { ProfileHeading(stringResource(Res.string.profile_reset_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(stringResource(Res.string.profile_reset_body))
                    if (failed) ProfileStatus(stringResource(Res.string.profile_reset_failed))
                }
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    busy = true
                    scope.launch {
                        try {
                            failed = !store.reset()
                            confirming = failed
                        } finally {
                            busy = false
                        }
                    }
                }) { Text(clear) }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { confirming = false }) {
                    Text(stringResource(Res.string.profile_cancel))
                }
            },
        )
    }
}

@Composable
private fun ProfileSection(title: String, content: @Composable () -> Unit) {
    ParlorCard(modifier = Modifier.fillMaxWidth(), contentPadding = ParlorTheme.spacing.m) {
        Column(verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s)) {
            ProfileHeading(title)
            content()
        }
    }
}

@Composable
private fun ProfileHeading(text: String) {
    LibraryText(text, ParlorTheme.typography.headingMedium, ParlorTheme.colors.textPrimary, Modifier.semantics { heading() })
}

@Composable
private fun ProfileDetail(text: String) {
    LibraryText(text, ParlorTheme.typography.bodySmall, ParlorTheme.colors.textSecondary)
}

@Composable
private fun ProfileStatus(text: String) {
    LibraryText(
        text,
        ParlorTheme.typography.bodySmall,
        ParlorTheme.colors.textPrimary,
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

private const val LEADERBOARD_LIMIT = 10
