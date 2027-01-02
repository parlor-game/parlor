package com.parlor.games.whodunit.ui.screens.postgame

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDirection
import com.parlor.designsystem.components.EyebrowLabel
import com.parlor.designsystem.components.ParlorButton
import com.parlor.designsystem.components.ParlorButtonVariant
import com.parlor.designsystem.components.ParlorResultsHero
import com.parlor.designsystem.components.ParlorSettingDivider
import com.parlor.designsystem.components.ParlorSettingSection
import com.parlor.designsystem.results.PublicMatchOutcome
import com.parlor.designsystem.results.PublicMatchSummary
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.games.whodunit.resources.Res
import com.parlor.games.whodunit.resources.postgame_back_to_library
import com.parlor.games.whodunit.resources.postgame_back_to_library_description
import com.parlor.games.whodunit.resources.postgame_eyebrow
import com.parlor.games.whodunit.resources.postgame_party_exit
import com.parlor.games.whodunit.resources.postgame_question
import com.parlor.games.whodunit.resources.postgame_replay
import com.parlor.games.whodunit.resources.postgame_replay_description
import com.parlor.games.whodunit.resources.postgame_try_other_mode
import com.parlor.games.whodunit.resources.postgame_try_other_mode_description
import com.parlor.games.whodunit.resources.reveal_stage_killer_was_label
import com.parlor.games.whodunit.resources.solution_heading
import com.parlor.games.whodunit.resources.solution_method
import com.parlor.games.whodunit.resources.solution_motive
import com.parlor.games.whodunit.ui.components.WhodunitTable
import org.jetbrains.compose.resources.stringResource

@Composable
fun PostGameScreen(
    onReplaySameCase: () -> Unit,
    onTryOtherMode: (() -> Unit)?,
    onBackToLibrary: () -> Unit,
    modifier: Modifier = Modifier,
    returnToParty: Boolean = false,
    canReplay: Boolean = true,
    summary: PublicMatchOutcome? = null,
    solution: CaseSolution? = null,
    caseDirection: TextDirection = TextDirection.Content,
) {
    WhodunitTable(
        modifier = modifier,
    ) {
        ParlorResultsHero(
            title = stringResource(Res.string.postgame_eyebrow),
            subtitle = stringResource(Res.string.postgame_question),
        )
        solution?.let {
            ParlorSettingSection(stringResource(Res.string.solution_heading)) {
                SolutionLine(stringResource(Res.string.reveal_stage_killer_was_label), it.culprit, caseDirection)
                ParlorSettingDivider()
                SolutionLine(stringResource(Res.string.solution_motive), it.motive, caseDirection)
                ParlorSettingDivider()
                SolutionLine(stringResource(Res.string.solution_method), it.method, caseDirection)
            }
        }
        PublicMatchSummary(summary)
        Spacer(Modifier.height(ParlorTheme.spacing.s))
        if (!returnToParty && canReplay) {
            ParlorButton(
                label = stringResource(Res.string.postgame_replay),
                contentDescription = stringResource(Res.string.postgame_replay_description),
                onClick = onReplaySameCase,
                modifier = Modifier.fillMaxWidth(),
            )
            if (onTryOtherMode != null) {
                ParlorButton(
                    label = stringResource(Res.string.postgame_try_other_mode),
                    contentDescription = stringResource(Res.string.postgame_try_other_mode_description),
                    onClick = onTryOtherMode,
                    modifier = Modifier.fillMaxWidth(),
                    variant = ParlorButtonVariant.Secondary,
                )
            }
        }
        val primaryExit = returnToParty || !canReplay
        ParlorButton(
            label = stringResource(if (returnToParty) Res.string.postgame_party_exit else Res.string.postgame_back_to_library),
            contentDescription = stringResource(
                if (returnToParty) Res.string.postgame_party_exit else Res.string.postgame_back_to_library_description,
            ),
            onClick = onBackToLibrary,
            modifier = Modifier.fillMaxWidth(),
            variant = if (primaryExit) ParlorButtonVariant.Primary else ParlorButtonVariant.Ghost,
        )
    }
}

data class CaseSolution(val culprit: String, val motive: String, val method: String)

@Composable
private fun SolutionLine(
    label: String,
    value: String,
    caseDirection: TextDirection = TextDirection.Content,
) {
    Column(verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.xs)) {
        EyebrowLabel(label)
        Text(
            text = value,
            style = ParlorTheme.typography.bodyLarge.copy(textDirection = caseDirection),
            color = ParlorTheme.colors.textPrimary,
        )
    }
}
