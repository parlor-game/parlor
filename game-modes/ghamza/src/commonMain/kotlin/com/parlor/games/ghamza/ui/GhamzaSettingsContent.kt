package com.parlor.games.ghamza.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.parlor.core.ids.CaseId
import com.parlor.designsystem.components.ParlorOptionChipRow
import com.parlor.designsystem.components.ParlorRoundOptions
import com.parlor.designsystem.components.ParlorRulesPreview
import com.parlor.designsystem.components.ParlorSettingSection
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.games.ghamza.domain.GhamzaSettings
import com.parlor.games.ghamza.resources.Res
import com.parlor.games.ghamza.resources.gh_attempt_option
import com.parlor.games.ghamza.resources.gh_attempts
import com.parlor.games.ghamza.resources.gh_full_rules
import com.parlor.games.ghamza.resources.gh_hide_details
import com.parlor.games.ghamza.resources.gh_quick_start
import com.parlor.games.ghamza.resources.gh_round_option
import com.parlor.games.ghamza.resources.gh_rounds
import com.parlor.games.ghamza.resources.gh_rules
import com.parlor.games.ghamza.resources.gh_settings
import com.parlor.games.ghamza.resources.gh_step_one
import com.parlor.games.ghamza.resources.gh_step_three
import com.parlor.games.ghamza.resources.gh_step_two
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

@Composable
fun GhamzaSettingsContent(
    caseId: CaseId,
    enabled: Boolean,
    onChange: (CaseId) -> Unit,
) {
    val settings = GhamzaSettings.fromCaseId(caseId.raw) ?: GhamzaSettings()
    val colors = ParlorTheme.colors
    val spacing = ParlorTheme.spacing

    Column(verticalArrangement = Arrangement.spacedBy(spacing.m)) {
        Text(
            text = stringResource(Res.string.gh_settings),
            color = colors.textPrimary,
            style = ParlorTheme.typography.headingLarge,
            modifier = Modifier.semantics { heading() },
        )

        ParlorSettingSection(stringResource(Res.string.gh_attempts)) {
            val choices = GhamzaSettings.ATTEMPT_COUNTS
            ParlorOptionChipRow(
                options = choices.map { count -> pluralStringResource(Res.plurals.gh_attempt_option, count, count) },
                selectedIndex = choices.indexOf(settings.attempts),
                enabled = enabled,
                onSelect = { onChange(settings.copy(attempts = choices[it]).caseId) },
            )
            val rounds = GhamzaSettings.ROUND_COUNTS
            ParlorRoundOptions(
                title = stringResource(Res.string.gh_rounds),
                options = rounds.map { count -> pluralStringResource(Res.plurals.gh_round_option, count, count) },
                selectedIndex = rounds.indexOf(settings.rounds),
                enabled = enabled,
                onSelect = { onChange(settings.copy(rounds = rounds[it]).caseId) },
            )
        }
        ParlorRulesPreview(
            title = stringResource(Res.string.gh_quick_start),
            steps = listOf(
                stringResource(Res.string.gh_step_one),
                stringResource(Res.string.gh_step_two),
                stringResource(Res.string.gh_step_three),
            ),
            details = stringResource(Res.string.gh_rules),
            showLabel = stringResource(Res.string.gh_full_rules),
            hideLabel = stringResource(Res.string.gh_hide_details),
        )
    }
}
