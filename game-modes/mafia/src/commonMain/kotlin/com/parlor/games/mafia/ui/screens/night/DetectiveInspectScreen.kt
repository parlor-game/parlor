package com.parlor.games.mafia.ui.screens.night

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.parlor.core.ids.PlayerId
import com.parlor.designsystem.backdrop.HeroBackdrop
import com.parlor.designsystem.components.ContextRibbon
import com.parlor.designsystem.components.EyebrowLabel
import com.parlor.designsystem.components.ParlorButton
import com.parlor.designsystem.components.ParlorCard
import com.parlor.designsystem.components.ParlorContextTone
import com.parlor.designsystem.components.parlorSafeContentPadding
import com.parlor.designsystem.localization.asBidiArgument
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.games.mafia.domain.state.DetectiveSeesAs
import com.parlor.games.mafia.resources.Res
import com.parlor.games.mafia.resources.night_detective_eyebrow_format
import com.parlor.games.mafia.resources.night_detective_headline
import com.parlor.games.mafia.resources.night_detective_instructions
import com.parlor.games.mafia.resources.night_detective_result_ack
import com.parlor.games.mafia.resources.night_detective_result_ack_description
import com.parlor.games.mafia.resources.night_detective_result_eyebrow_format
import com.parlor.games.mafia.resources.night_detective_result_keep_private
import com.parlor.games.mafia.resources.night_detective_result_mafia_format
import com.parlor.games.mafia.resources.night_detective_result_town_format
import com.parlor.games.mafia.resources.night_detective_skip
import com.parlor.games.mafia.resources.night_detective_submit
import com.parlor.games.mafia.resources.private_do_not_pass
import com.parlor.games.mafia.resources.private_screen_label
import org.jetbrains.compose.resources.stringResource

@Composable
fun DetectiveInspectScreen(
    detectiveName: String,
    targets: List<PickableTarget>,
    onSubmit: (PlayerId?) -> Unit,
    modifier: Modifier = Modifier,
) {
    TargetPickerScreen(
        eyebrow = stringResource(Res.string.night_detective_eyebrow_format, detectiveName.asBidiArgument()),
        headline = stringResource(Res.string.night_detective_headline),
        instructions = stringResource(Res.string.night_detective_instructions),
        targets = targets,
        submitLabel = stringResource(Res.string.night_detective_submit),
        onSubmit = onSubmit,
        allowSkip = true,
        skipLabel = stringResource(Res.string.night_detective_skip),
        modifier = modifier,
    )
}

/**
 * Private result delivered to the Detective after the night resolves. The
 * flow gates this behind a [com.parlor.games.mafia.ui.screens.handoff.MafiaRoleRevealHandoffScreen]
 * + [com.parlor.games.mafia.ui.screens.handoff.MafiaRoleRevealGateScreen] so
 * non-detectives never glimpse the result.
 */
@Composable
fun DetectiveResultScreen(
    detectiveName: String,
    inspectedName: String,
    seesAs: DetectiveSeesAs,
    onAcknowledged: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isolatedInspected = inspectedName.asBidiArgument()
    val verdict = when (seesAs) {
        DetectiveSeesAs.Mafia -> stringResource(Res.string.night_detective_result_mafia_format, isolatedInspected)
        DetectiveSeesAs.Town -> stringResource(Res.string.night_detective_result_town_format, isolatedInspected)
    }
    val verdictColor = when (seesAs) {
        DetectiveSeesAs.Mafia -> ParlorTheme.colors.semanticDanger
        DetectiveSeesAs.Town -> ParlorTheme.colors.semanticSuccess
    }
    HeroBackdrop(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .parlorSafeContentPadding(ParlorTheme.spacing.xl),
            verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.l, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ContextRibbon(
                label = stringResource(Res.string.private_screen_label),
                detail = stringResource(Res.string.private_do_not_pass),
                tone = ParlorContextTone.Private,
            )
            ParlorCard(modifier = Modifier.fillMaxWidth(), hero = true) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    EyebrowLabel(
                        text = stringResource(
                            Res.string.night_detective_result_eyebrow_format,
                            detectiveName.asBidiArgument(),
                        ),
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = verdict,
                        style = ParlorTheme.typography.displayMedium,
                        color = verdictColor,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = stringResource(Res.string.night_detective_result_keep_private),
                        style = ParlorTheme.typography.bodyLarge,
                        color = ParlorTheme.colors.textSecondary,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            ParlorButton(
                label = stringResource(Res.string.night_detective_result_ack),
                contentDescription = stringResource(Res.string.night_detective_result_ack_description),
                onClick = onAcknowledged,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
