package com.parlor.app.shell.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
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
import com.parlor.app.resources.profile_tab_awards
import com.parlor.app.resources.profile_tab_friends
import com.parlor.app.resources.profile_tab_matches
import com.parlor.app.resources.profile_unknown_game
import com.parlor.app.resources.stat_details
import com.parlor.app.resources.stat_played
import com.parlor.app.resources.stat_streak
import com.parlor.app.resources.stat_wins
import com.parlor.app.shell.game.LocalCatalogArt
import com.parlor.core.ids.GameId
import com.parlor.designsystem.components.CatalogBanner
import com.parlor.designsystem.components.EyebrowLabel
import com.parlor.designsystem.components.LibraryText
import com.parlor.designsystem.components.ParlorButton
import com.parlor.designsystem.components.ParlorButtonVariant
import com.parlor.designsystem.components.ParlorCard
import com.parlor.designsystem.components.ParlorTabs
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.localization.asBidiArgument
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.storage.profile.AchievementId
import com.parlor.storage.profile.AchievementProgress
import com.parlor.storage.profile.MatchStanding
import com.parlor.storage.profile.PlayerProfileLedger
import com.parlor.storage.profile.ProfileHistoryStatus
import com.parlor.storage.profile.ProfileStatsStore
import io.github.nativra.ui.dialog.AdaptiveAlertDialog
import io.github.nativra.ui.dialog.uikit.AlertDialogIosActionStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

private const val ENLARGED_PROFILE_FONT_SCALE = 1.5f

@Composable
internal fun ProfileHistoryContent(ledger: PlayerProfileLedger, titles: Map<GameId, String>) {
    when (ledger.status) {
        ProfileHistoryStatus.Ready -> Unit
        ProfileHistoryStatus.Unavailable -> ProfileStatus(stringResource(Res.string.profile_history_unavailable))
        ProfileHistoryStatus.Full -> ProfileStatus(stringResource(Res.string.profile_history_full))
    }
    StatisticsCard(ledger)
    var selected by rememberSaveable { mutableStateOf(0) }
    val fullLabels = listOf(
        stringResource(Res.string.profile_achievements),
        stringResource(Res.string.profile_history),
        stringResource(Res.string.profile_leaderboard),
    )
    val enlarged = LocalDensity.current.fontScale >= ENLARGED_PROFILE_FONT_SCALE
    ParlorTabs(
        options = if (enlarged) fullLabels else listOf(
            stringResource(Res.string.profile_tab_awards),
            stringResource(Res.string.profile_tab_matches),
            stringResource(Res.string.profile_tab_friends),
        ),
        selectedIndex = selected,
        onSelect = { selected = it },
    )
    if (!enlarged) ProfileHeading(fullLabels[selected])
    when (selected) {
        0 -> AchievementsCard(ledger)
        1 -> RecentMatchesCard(ledger, titles)
        else -> LeaderboardCard(ledger)
    }
    StatisticsDetails(ledger, titles)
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
        ParlorCard(Modifier.fillMaxWidth(), contentPadding = 0.dp) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (maxWidth / LocalDensity.current.fontScale < 280.dp) {
                    Column {
                        figures.forEachIndexed { index, figure ->
                            if (index > 0) InsetDivider()
                            Score(figure, Modifier.fillMaxWidth())
                        }
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        figures.forEachIndexed { index, figure ->
                            if (index > 0) VerticalDivider(Modifier.height(42.dp), 1.dp, ParlorTheme.colors.borderSubtle)
                            Score(figure, Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Score(figure: ProfileFigure, modifier: Modifier) {
    Column(
        modifier.padding(vertical = 10.dp).clearAndSetSemantics { text = AnnotatedString(figure.summary) },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(figure.value.toString(), style = ParlorTheme.typography.displayMedium.copy(fontFeatureSettings = "tnum"),
            color = ParlorTheme.colors.accentEmber)
        ProfileDetail(figure.label)
    }
}

@Composable
private fun InsetDivider() {
    HorizontalDivider(Modifier.padding(horizontal = 16.dp), 1.dp, ParlorTheme.colors.borderSubtle)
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
            val sortedByGame = remember(stats.byGame, titles) {
                stats.byGame.entries.sortedBy { titles[it.key] ?: it.key.raw }
            }
            for ((game, counts) in sortedByGame) {
                ProfileDetail(stringResource(Res.string.profile_game_stats, titles[game] ?: unknown, counts.matchesPlayed, counts.wins))
            }
        }
    }
}

@Composable
private fun AchievementsCard(ledger: PlayerProfileLedger) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ledger.achievements.forEach { AchievementTile(it) }
    }
}

@Composable
private fun AchievementTile(achievement: AchievementProgress) {
    val colors = ParlorTheme.colors
    val criterion = stringResource(when (achievement.id) {
        AchievementId.FirstMatch -> Res.string.profile_achievement_first_match
        AchievementId.FirstWin -> Res.string.profile_achievement_first_win
        AchievementId.ThreeWinStreak -> Res.string.profile_achievement_streak
        AchievementId.FirstPartyNight -> Res.string.profile_achievement_first_night
    })
    val unlocked = achievement.unlocked
    val fraction = (achievement.current.toFloat() / achievement.id.target).coerceIn(0f, 1f)
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        val badge = if (unlocked) Modifier.background(colors.accentEmber, CircleShape)
            else Modifier.border(1.dp, colors.borderElevated, CircleShape)
        Icon(if (unlocked) ParlorIcons.Award else ParlorIcons.Lock, null,
            tint = if (unlocked) colors.textOnAccent else colors.textSecondary,
            modifier = Modifier.size(40.dp).then(badge).padding(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LibraryText(criterion, ParlorTheme.typography.labelLarge, colors.textPrimary)
            Box(Modifier.fillMaxWidth().height(5.dp).background(colors.surfaceHigher, CircleShape)) {
                Spacer(Modifier.fillMaxWidth(fraction).height(5.dp).background(colors.accentEmber, CircleShape))
            }
            val status = if (unlocked) {
                stringResource(Res.string.profile_achievement_complete)
            } else {
                stringResource(Res.string.profile_achievement_progress, achievement.current, achievement.id.target)
            }
            ProfileDetail(status)
        }
    }
}

@Composable
private fun RecentMatchesCard(ledger: PlayerProfileLedger, titles: Map<GameId, String>) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (ledger.recentMatches.isEmpty()) {
            ProfileDetail(stringResource(Res.string.profile_history_empty))
        } else {
            val unknown = stringResource(Res.string.profile_unknown_game)
            ParlorCard(Modifier.fillMaxWidth(), contentPadding = 0.dp) {
                Column {
                    ledger.recentMatches.forEachIndexed { index, match ->
                        if (index > 0) InsetDivider()
                        MatchRow(match.gameId, titles[match.gameId] ?: unknown, match.localStanding)
                    }
                }
            }
        }
    }
}

@Composable
private fun MatchRow(game: GameId, title: String, standing: MatchStanding?) {
    val outcome = stringResource(when (standing) {
        MatchStanding.Win -> Res.string.profile_outcome_win
        MatchStanding.Loss -> Res.string.profile_outcome_loss
        MatchStanding.NoWinner -> Res.string.profile_outcome_no_winner
        MatchStanding.Unknown -> Res.string.profile_outcome_unknown
        null -> Res.string.profile_outcome_shared
    })
    CatalogBanner(LocalCatalogArt.current[game]) { ink ->
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            LibraryText(title, ParlorTheme.typography.labelLarge, ink)
            LibraryText(outcome, ParlorTheme.typography.bodySmall, ink)
        }
    }
}

@Composable
private fun LeaderboardCard(ledger: PlayerProfileLedger) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ProfileDetail(stringResource(Res.string.profile_leaderboard_help))
        val entries = remember(ledger.leaderboard) { ledger.leaderboard.take(LEADERBOARD_LIMIT) }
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
        onClick = {
            failed = false
            confirming = true
        },
    )
    if (confirming) {
        val resetTitle = stringResource(Res.string.profile_reset_title)
        val resetBody = stringResource(Res.string.profile_reset_body)
        val failedText = stringResource(Res.string.profile_reset_failed)
        val cancelLabel = stringResource(Res.string.profile_cancel)
        val dismiss = {
            if (!busy) {
                confirming = false
                failed = false
            }
        }
        val triggerReset = {
            if (!busy) {
                busy = true
                scope.launch {
                    try {
                        val succeeded = try {
                            store.reset()
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
                            false
                        }
                        failed = !succeeded
                        confirming = failed
                    } finally {
                        busy = false
                    }
                }
            }
        }
        AdaptiveAlertDialog(
            onConfirm = triggerReset,
            onDismiss = dismiss,
            confirmText = clear,
            dismissText = cancelLabel,
            title = resetTitle,
            text = if (failed) "$resetBody\n\n$failedText" else resetBody,
            iosConfirmButtonStyle = AlertDialogIosActionStyle.Destructive,
            iosDismissButtonStyle = AlertDialogIosActionStyle.Cancel,
            properties = DialogProperties(dismissOnBackPress = !busy, dismissOnClickOutside = !busy),
            materialTitle = { ProfileHeading(resetTitle) },
            materialText = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(resetBody)
                    if (failed) ProfileStatus(failedText)
                }
            },
            materialConfirmButton = {
                TextButton(
                    enabled = !busy,
                    onClick = triggerReset,
                    modifier = Modifier.heightIn(min = RESET_DIALOG_BUTTON_MIN_HEIGHT),
                ) {
                    Text(clear, color = ParlorTheme.colors.semanticDanger)
                }
            },
            materialDismissButton = {
                TextButton(
                    enabled = !busy,
                    onClick = dismiss,
                    modifier = Modifier.heightIn(min = RESET_DIALOG_BUTTON_MIN_HEIGHT),
                ) {
                    Text(cancelLabel)
                }
            },
        )
    }
}

@Composable
private fun ProfileSection(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        EyebrowLabel(title, Modifier.clearAndSetSemantics {
            heading()
            text = AnnotatedString(title)
        })
        content()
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
private val RESET_DIALOG_BUTTON_MIN_HEIGHT = 48.dp
