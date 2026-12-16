package com.parlor.games.dominoes.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.parlor.core.ids.CaseId
import com.parlor.designsystem.components.ParlorNumberSegments
import com.parlor.designsystem.components.ParlorOptionChipRow
import com.parlor.designsystem.components.ParlorRulesPreview
import com.parlor.designsystem.components.ParlorSettingDivider
import com.parlor.designsystem.components.ParlorSettingSection
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.games.dominoes.domain.DominoCompetition
import com.parlor.games.dominoes.domain.DominoSettings
import com.parlor.games.dominoes.domain.DominoVariant
import com.parlor.games.dominoes.resources.Res
import com.parlor.games.dominoes.resources.dom_block_variant
import com.parlor.games.dominoes.resources.dom_default_variant
import com.parlor.games.dominoes.resources.dom_draw_variant
import com.parlor.games.dominoes.resources.dom_full_rules
import com.parlor.games.dominoes.resources.dom_hide_details
import com.parlor.games.dominoes.resources.dom_individual
import com.parlor.games.dominoes.resources.dom_quick_start
import com.parlor.games.dominoes.resources.dom_rules
import com.parlor.games.dominoes.resources.dom_settings
import com.parlor.games.dominoes.resources.dom_step_one
import com.parlor.games.dominoes.resources.dom_step_three
import com.parlor.games.dominoes.resources.dom_step_two
import com.parlor.games.dominoes.resources.dom_target
import com.parlor.games.dominoes.resources.dom_target_value
import com.parlor.games.dominoes.resources.dom_teams
import com.parlor.games.dominoes.resources.dom_teams_hint
import org.jetbrains.compose.resources.stringResource

@Composable
fun DominoSettingsContent(
    caseId: CaseId,
    playerCount: Int,
    enabled: Boolean,
    onChange: (CaseId) -> Unit,
) {
    val settings = requireNotNull(DominoSettings.fromCaseId(caseId.raw))
    val colors = ParlorTheme.colors
    val spacing = ParlorTheme.spacing

    Column(verticalArrangement = Arrangement.spacedBy(spacing.m)) {
        ParlorSettingSection(stringResource(Res.string.dom_settings)) {
            val variants = DominoVariant.entries
            ParlorOptionChipRow(
                options = variants.map {
                    stringResource(
                        when (it) {
                            DominoVariant.Default -> Res.string.dom_default_variant
                            DominoVariant.Draw -> Res.string.dom_draw_variant
                            DominoVariant.Block -> Res.string.dom_block_variant
                        },
                    )
                },
                selectedIndex = variants.indexOf(settings.variant),
                enabled = enabled,
                onSelect = {
                    onChange(settings.copy(variant = variants[it], competition = DominoCompetition.Individual).caseId)
                },
            )
            if (settings.variant == DominoVariant.Default &&
                (playerCount == 4 || settings.competition == DominoCompetition.Teams)
            ) {
                ParlorSettingDivider()
                val modes = DominoCompetition.entries
                ParlorOptionChipRow(
                    options = modes.map {
                        stringResource(if (it == DominoCompetition.Teams) Res.string.dom_teams else Res.string.dom_individual)
                    },
                    selectedIndex = modes.indexOf(settings.competition),
                    enabled = enabled,
                    optionEnabled = { modes[it] == DominoCompetition.Individual || playerCount == 4 },
                    onSelect = { onChange(settings.copy(competition = modes[it]).caseId) },
                )
                Text(stringResource(Res.string.dom_teams_hint), color = colors.textSecondary, style = ParlorTheme.typography.bodySmall)
            }
        }
        ParlorSettingSection(stringResource(Res.string.dom_target)) {
            val choices = DominoSettings.TARGETS
            ParlorNumberSegments(
                choices.map { stringResource(Res.string.dom_target_value, it) },
                choices.indexOf(settings.target),
                enabled,
            ) { onChange(settings.copy(target = choices[it]).caseId) }
        }
        ParlorRulesPreview(
            title = stringResource(Res.string.dom_quick_start),
            steps = listOf(
                stringResource(Res.string.dom_step_one),
                stringResource(Res.string.dom_step_two),
                stringResource(Res.string.dom_step_three),
            ),
            details = stringResource(Res.string.dom_rules),
            showLabel = stringResource(Res.string.dom_full_rules),
            hideLabel = stringResource(Res.string.dom_hide_details),
        )
    }
}
