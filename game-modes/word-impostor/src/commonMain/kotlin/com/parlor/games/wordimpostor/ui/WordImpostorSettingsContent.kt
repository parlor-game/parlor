package com.parlor.games.wordimpostor.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.parlor.core.ids.CaseId
import com.parlor.designsystem.components.ParlorCard
import com.parlor.designsystem.components.ParlorOptionChipRow
import com.parlor.designsystem.components.ParlorSettingDivider
import com.parlor.designsystem.components.ParlorSettingSection
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.games.wordimpostor.domain.WordImpostorSettings
import com.parlor.games.wordimpostor.domain.WordTopic
import com.parlor.games.wordimpostor.resources.Res
import com.parlor.games.wordimpostor.resources.wi_impostor_option
import com.parlor.games.wordimpostor.resources.wi_impostors
import com.parlor.games.wordimpostor.resources.wi_majority
import com.parlor.games.wordimpostor.resources.wi_need_players
import com.parlor.games.wordimpostor.resources.wi_round_option
import com.parlor.games.wordimpostor.resources.wi_rounds
import com.parlor.games.wordimpostor.resources.wi_rules
import com.parlor.games.wordimpostor.resources.wi_settings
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
    val settings = requireNotNull(WordImpostorSettings.fromCaseId(caseId.raw))
    val colors = ParlorTheme.colors
    val spacing = ParlorTheme.spacing

    Column(verticalArrangement = Arrangement.spacedBy(spacing.m)) {
        Text(
            text = stringResource(Res.string.wi_settings),
            color = colors.textPrimary,
            style = ParlorTheme.typography.headingLarge,
        )

        if (packSelector != null) {
            packSelector()
        } else {
            ParlorSettingSection(stringResource(Res.string.wi_topic)) {
                val choices = WordTopic.entries
                ParlorOptionChipRow(
                    options = choices.map { count -> stringResource(WordContentResources.title(count)) },
                    selectedIndex = choices.indexOf(settings.topic),
                    enabled = enabled,
                    onSelect = { onChange(settings.copy(topic = choices[it]).caseId) },
                )
            }
        }
        ParlorSettingSection(stringResource(Res.string.wi_impostors)) {
            val choices = (1..3).toList()
            ParlorOptionChipRow(
                options = choices.map { count -> pluralStringResource(Res.plurals.wi_impostor_option, count, count) },
                selectedIndex = choices.indexOf(settings.impostors),
                enabled = enabled,
                onSelect = { onChange(settings.copy(impostors = choices[it]).caseId) },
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
                )
            }
        }
        ParlorSettingSection(stringResource(Res.string.wi_rounds)) {
            val choices = WordImpostorSettings.ROUND_COUNTS
            ParlorOptionChipRow(
                options = choices.map { count -> pluralStringResource(Res.plurals.wi_round_option, count, count) },
                selectedIndex = choices.indexOf(settings.rounds),
                enabled = enabled,
                onSelect = { onChange(settings.copy(rounds = choices[it]).caseId) },
            )
        }
        ParlorCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = ParlorTheme.radii.card,
            contentPadding = spacing.m,
        ) {
            Text(
                text = stringResource(Res.string.wi_rules),
                color = colors.textSecondary,
                style = ParlorTheme.typography.bodySmall,
            )
        }
    }
}

fun wordPackTitle(topic: WordTopic) = WordContentResources.title(topic)
