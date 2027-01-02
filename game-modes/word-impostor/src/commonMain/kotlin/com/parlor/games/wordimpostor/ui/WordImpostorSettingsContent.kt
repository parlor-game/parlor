package com.parlor.games.wordimpostor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.parlor.core.ids.CaseId
import com.parlor.designsystem.components.ParlorOptionChipRow
import com.parlor.designsystem.components.ParlorRoundOptions
import com.parlor.designsystem.components.ParlorRulesPreview
import com.parlor.designsystem.components.ParlorSettingDivider
import com.parlor.designsystem.components.ParlorSettingSection
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.games.wordimpostor.domain.WordImpostorSettings
import com.parlor.games.wordimpostor.domain.WordTopic
import com.parlor.games.wordimpostor.resources.Res
import com.parlor.games.wordimpostor.resources.wi_full_rules
import com.parlor.games.wordimpostor.resources.wi_hide_details
import com.parlor.games.wordimpostor.resources.wi_impostor_option
import com.parlor.games.wordimpostor.resources.wi_impostors
import com.parlor.games.wordimpostor.resources.wi_majority
import com.parlor.games.wordimpostor.resources.wi_need_players
import com.parlor.games.wordimpostor.resources.wi_quick_start
import com.parlor.games.wordimpostor.resources.wi_round_option
import com.parlor.games.wordimpostor.resources.wi_rounds
import com.parlor.games.wordimpostor.resources.wi_rules
import com.parlor.games.wordimpostor.resources.wi_settings
import com.parlor.games.wordimpostor.resources.wi_step_one
import com.parlor.games.wordimpostor.resources.wi_step_three
import com.parlor.games.wordimpostor.resources.wi_step_two
import com.parlor.games.wordimpostor.resources.wi_topic
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

@Composable
fun WordImpostorSettingsContent(
    caseId: CaseId,
    playerCount: Int,
    enabled: Boolean,
    onChange: (CaseId) -> Unit,
    packSelector: (@Composable () -> Unit)? = null,
) {
    val settings = WordImpostorSettings.fromCaseId(caseId.raw) ?: WordImpostorSettings()
    val colors = ParlorTheme.colors
    val spacing = ParlorTheme.spacing

    Column(verticalArrangement = Arrangement.spacedBy(spacing.m)) {
        Text(
            text = stringResource(Res.string.wi_settings),
            color = colors.textPrimary,
            style = ParlorTheme.typography.headingLarge,
            modifier = Modifier.semantics { heading() },
        )

        ParlorSettingSection(stringResource(Res.string.wi_impostors)) {
            ParlorOptionChipRow(
                options = IMPOSTOR_COUNTS.map { count -> pluralStringResource(Res.plurals.wi_impostor_option, count, count) },
                selectedIndex = IMPOSTOR_COUNTS.indexOf(settings.impostors),
                enabled = enabled,
                onSelect = { onChange(settings.copy(impostors = IMPOSTOR_COUNTS[it]).caseId) },
            )
            ParlorSettingDivider()
            Text(
                text = stringResource(Res.string.wi_majority),
                style = ParlorTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
            if (!settings.supports(playerCount)) {
                Text(
                    text = stringResource(Res.string.wi_need_players, settings.impostors * 2 + 1),
                    style = ParlorTheme.typography.labelMedium,
                    color = colors.semanticDanger,
                    modifier = Modifier.fillMaxWidth()
                        .background(colors.semanticDanger.copy(alpha = .08f), WarningShape)
                        .border(1.dp, colors.semanticDanger.copy(alpha = .32f), WarningShape)
                        .padding(10.dp),
                )
            }
            val rounds = WordImpostorSettings.ROUND_COUNTS
            ParlorRoundOptions(
                title = stringResource(Res.string.wi_rounds),
                options = rounds.map { count -> pluralStringResource(Res.plurals.wi_round_option, count, count) },
                selectedIndex = rounds.indexOf(settings.rounds),
                enabled = enabled,
                onSelect = { onChange(settings.copy(rounds = rounds[it]).caseId) },
            )
        }
        if (packSelector != null) {
            packSelector()
        } else {
            ParlorSettingSection(stringResource(Res.string.wi_topic)) {
                val choices = WordTopic.entries
                ParlorOptionChipRow(
                    options = choices.map { topic -> stringResource(WordContentResources.title(topic)) },
                    selectedIndex = choices.indexOf(settings.topic),
                    enabled = enabled,
                    onSelect = { onChange(settings.copy(topic = choices[it]).caseId) },
                )
            }
        }
        ParlorRulesPreview(
            title = stringResource(Res.string.wi_quick_start),
            steps = listOf(
                stringResource(Res.string.wi_step_one),
                stringResource(Res.string.wi_step_two),
                stringResource(Res.string.wi_step_three),
            ),
            details = stringResource(Res.string.wi_rules),
            showLabel = stringResource(Res.string.wi_full_rules),
            hideLabel = stringResource(Res.string.wi_hide_details),
        )
    }
}

fun wordPackTitle(topic: WordTopic) = WordContentResources.title(topic)

private val IMPOSTOR_COUNTS = listOf(1, 2, 3)
private val WarningShape = RoundedCornerShape(10.dp)
