package com.parlor.games.whodunit.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.parlor.core.ids.CharacterId
import com.parlor.designsystem.components.EyebrowLabel
import com.parlor.designsystem.components.ParlorButton
import com.parlor.designsystem.components.ParlorButtonVariant
import com.parlor.designsystem.components.ParlorCard
import com.parlor.designsystem.components.PlayerAvatar
import com.parlor.designsystem.localization.asBidiArgument
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.games.whodunit.content.Character
import com.parlor.games.whodunit.domain.state.PlayerRole
import com.parlor.games.whodunit.resources.Res
import com.parlor.games.whodunit.resources.dossier_acting_tips_label
import com.parlor.games.whodunit.resources.dossier_alibi_label
import com.parlor.games.whodunit.resources.dossier_backstory_label
import com.parlor.games.whodunit.resources.dossier_done
import com.parlor.games.whodunit.resources.dossier_done_description
import com.parlor.games.whodunit.resources.dossier_done_self_description
import com.parlor.games.whodunit.resources.dossier_feeling_label
import com.parlor.games.whodunit.resources.dossier_freely_label
import com.parlor.games.whodunit.resources.dossier_goal_label
import com.parlor.games.whodunit.resources.dossier_hide_optional
import com.parlor.games.whodunit.resources.dossier_hide_optional_description
import com.parlor.games.whodunit.resources.dossier_killer_deflection_label
import com.parlor.games.whodunit.resources.dossier_killer_deflection_unknown_format
import com.parlor.games.whodunit.resources.dossier_killer_goal_fallback
import com.parlor.games.whodunit.resources.dossier_killer_method_label
import com.parlor.games.whodunit.resources.dossier_killer_must_hide_fallback
import com.parlor.games.whodunit.resources.dossier_killer_timeline_label
import com.parlor.games.whodunit.resources.dossier_killer_timeline_row_format
import com.parlor.games.whodunit.resources.dossier_motive_label
import com.parlor.games.whodunit.resources.dossier_must_hide_label
import com.parlor.games.whodunit.resources.dossier_relationship_label
import com.parlor.games.whodunit.resources.dossier_secret_label
import com.parlor.games.whodunit.resources.dossier_show_optional
import com.parlor.games.whodunit.resources.dossier_show_optional_description
import com.parlor.games.whodunit.resources.dossier_suggested_label
import com.parlor.games.whodunit.resources.dossier_that_night_label
import com.parlor.games.whodunit.resources.dossier_you_are_eyebrow
import com.parlor.games.whodunit.resources.whodunit_list_separator
import org.jetbrains.compose.resources.stringResource

/**
 * Dossier card. Must Read + Optional Details. Renders text from validated case
 * content — never composes prose itself.
 *
 * [deflectionTargets] comes from the current player's private authoritative
 * slice, already filtered to assigned suspects. [allCharacters] only resolves
 * those safe ids into display names from the locally validated case.
 */
@Composable
fun DossierCard(
    character: Character,
    role: PlayerRole,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    allCharacters: List<Character> = emptyList(),
    deflectionTargets: List<CharacterId> = emptyList(),
    caseDirection: TextDirection = TextDirection.Content,
    isMultiDevice: Boolean = false,
) {
    val killerGoalFallback = stringResource(Res.string.dossier_killer_goal_fallback)
    val killerMustHideFallback = stringResource(Res.string.dossier_killer_must_hide_fallback)

    val brief = remember(character, role, killerGoalFallback, killerMustHideFallback) {
        when (role) {
            PlayerRole.Innocent -> Brief(
                verdict = character.innocentBrief.verdictLine,
                alibi = character.innocentBrief.alibi,
                goal = character.innocentBrief.goal,
                canSay = character.innocentBrief.canSayFreely,
                mustHide = character.innocentBrief.mustHide,
                extra = null,
            )
            PlayerRole.Killer -> Brief(
                verdict = character.guiltyBrief.verdictLine,
                alibi = character.guiltyBrief.fakeAlibi,
                goal = killerGoalFallback,
                canSay = character.guiltyBrief.panicMove,
                mustHide = killerMustHideFallback,
                extra = character.guiltyBrief.actingTips,
            )
        }
    }

    var showOptional by remember(character.id, role) { mutableStateOf(false) }
    val scroll = rememberScrollState()
    LaunchedEffect(character.id, role) { scroll.scrollTo(0) }

    val relationshipLabel = stringResource(Res.string.dossier_relationship_label)
    val secretLabel = stringResource(Res.string.dossier_secret_label)
    val motiveLabel = stringResource(Res.string.dossier_motive_label)
    val alibiLabel = stringResource(Res.string.dossier_alibi_label)
    val goalLabel = stringResource(Res.string.dossier_goal_label)
    val freelyLabel = stringResource(Res.string.dossier_freely_label)
    val mustHideLabel = stringResource(Res.string.dossier_must_hide_label)
    val actingTipsLabel = stringResource(Res.string.dossier_acting_tips_label)

    ParlorCard(
        modifier = modifier
            .fillMaxWidth()
            .padding(ParlorTheme.spacing.s),
        cornerRadius = ParlorTheme.radii.elevated,
        contentPadding = ParlorTheme.spacing.l,
        hero = true,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(scroll),
                verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.m),
            ) {
            PlayerAvatar(character.displayName, Modifier.size(52.dp))
            EyebrowLabel(
                text = stringResource(Res.string.dossier_you_are_eyebrow),
                accent = false,
            )
            Text(
                text = character.displayName,
                style = ParlorTheme.typography.displayMedium.copy(textDirection = caseDirection),
                color = ParlorTheme.colors.textPrimary,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = character.publicIdentity,
                style = ParlorTheme.typography.bodyLarge.copy(textDirection = caseDirection),
                color = ParlorTheme.colors.textSecondary,
            )
            Spacer(modifier = Modifier.height(ParlorTheme.spacing.s))

            val compactVerdict = LocalDensity.current.fontScale >= COMPACT_FONT_SCALE_LIMIT
            Text(
                text = brief.verdict,
                style = (
                    if (compactVerdict) ParlorTheme.typography.headingLarge else ParlorTheme.typography.displayLarge
                    ).copy(textDirection = caseDirection),
                color = when (role) {
                    PlayerRole.Innocent -> ParlorTheme.colors.semanticSuccess
                    PlayerRole.Killer -> ParlorTheme.colors.semanticDanger
                },
            )
            Spacer(modifier = Modifier.height(ParlorTheme.spacing.s))

            if (character.relationshipToVictim.isNotBlank()) {
                LabeledLine(relationshipLabel, character.relationshipToVictim, caseDirection)
            }
            LabeledLine(secretLabel, character.privateSecret, caseDirection)
            LabeledLine(motiveLabel, character.publicMotive, caseDirection)
            LabeledLine(alibiLabel, brief.alibi, caseDirection)
            LabeledLine(
                goalLabel,
                brief.goal,
                if (role == PlayerRole.Killer) TextDirection.Content else caseDirection,
            )
            LabeledLine(freelyLabel, brief.canSay, caseDirection)
            LabeledLine(
                mustHideLabel,
                brief.mustHide,
                if (role == PlayerRole.Killer) TextDirection.Content else caseDirection,
            )

            if (role == PlayerRole.Killer) {
                Spacer(modifier = Modifier.height(ParlorTheme.spacing.s))
                KillerOnlySections(
                    character = character,
                    allCharacters = allCharacters,
                    deflectionTargets = deflectionTargets,
                    caseDirection = caseDirection,
                )
            }

            Spacer(modifier = Modifier.height(ParlorTheme.spacing.m))

            if (character.optionalDetails != null) {
                val toggleLabel = if (showOptional) {
                    stringResource(Res.string.dossier_hide_optional)
                } else {
                    stringResource(Res.string.dossier_show_optional)
                }
                val toggleDescription = if (showOptional) {
                    stringResource(Res.string.dossier_hide_optional_description)
                } else {
                    stringResource(Res.string.dossier_show_optional_description)
                }
                ParlorButton(
                    label = toggleLabel,
                    onClick = { showOptional = !showOptional },
                    contentDescription = toggleDescription,
                    variant = ParlorButtonVariant.Ghost,
                )
                if (showOptional) {
                    OptionalDetailsBlock(character, caseDirection)
                }
            }

            if (brief.extra != null) {
                Spacer(modifier = Modifier.height(ParlorTheme.spacing.s))
                LabeledLine(actingTipsLabel, brief.extra, caseDirection)
            }
            }

            Spacer(modifier = Modifier.height(ParlorTheme.spacing.m))

            ParlorButton(
                label = stringResource(Res.string.dossier_done),
                onClick = onDone,
                contentDescription = stringResource(
                    if (isMultiDevice) {
                        Res.string.dossier_done_self_description
                    } else {
                        Res.string.dossier_done_description
                    },
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private data class Brief(
    val verdict: String,
    val alibi: String,
    val goal: String,
    val canSay: String,
    val mustHide: String,
    val extra: String?,
)

@Composable
private fun LabeledLine(
    label: String,
    value: String,
    textDirection: TextDirection = TextDirection.Content,
) {
    Column(verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.xxs)) {
        EyebrowLabel(text = label)
        Text(
            text = value,
            style = ParlorTheme.typography.bodyLarge.copy(textDirection = textDirection),
            color = ParlorTheme.colors.textPrimary,
        )
    }
}

/**
 * Killer-only dossier sections (method / timeline / deflection targets).
 *
 * Composed only when the dossier owner is the killer. Sourced from the local
 * case payload — no per-player or hostOnly state crosses the projection
 * boundary to render this, so it cannot leak to peer devices: peer projections
 * never carry the killer's `privatePerPlayer` slice, and `role == Killer` is
 * therefore unreachable for any device but the killer's own.
 */
@Composable
private fun KillerOnlySections(
    character: Character,
    allCharacters: List<Character>,
    deflectionTargets: List<CharacterId>,
    caseDirection: TextDirection,
) {
    val methodLabel = stringResource(Res.string.dossier_killer_method_label)
    val timelineLabel = stringResource(Res.string.dossier_killer_timeline_label)
    val deflectionLabel = stringResource(Res.string.dossier_killer_deflection_label)
    val guilty = character.guiltyBrief
    val byId = remember(allCharacters) { allCharacters.associateBy { it.id } }

    Column(verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.m)) {
        if (guilty.method.isNotBlank()) {
            LabeledLine(methodLabel, guilty.method, caseDirection)
        }
        if (guilty.timeline.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.xxs)) {
                EyebrowLabel(text = timelineLabel)
                guilty.timeline.forEach { entry ->
                    Text(
                        text = stringResource(
                            Res.string.dossier_killer_timeline_row_format,
                            entry.time.asBidiArgument(),
                            entry.action.asBidiArgument(),
                        ),
                        style = ParlorTheme.typography.bodyLarge.copy(textDirection = caseDirection),
                        color = ParlorTheme.colors.textPrimary,
                    )
                }
            }
        }
        if (deflectionTargets.isNotEmpty()) {
            val names = mutableListOf<String>()
            for (id in deflectionTargets) {
                val resolved = byId[id.raw]?.displayName ?: stringResource(
                    Res.string.dossier_killer_deflection_unknown_format,
                    id.raw,
                )
                names += resolved.asBidiArgument()
            }
            LabeledLine(
                deflectionLabel,
                names.joinToString(separator = stringResource(Res.string.whodunit_list_separator)),
                caseDirection,
            )
        }
    }
}

@Composable
private fun OptionalDetailsBlock(character: Character, caseDirection: TextDirection) {
    val od = character.optionalDetails ?: return
    val backstoryLabel = stringResource(Res.string.dossier_backstory_label)
    val actingTipsLabel = stringResource(Res.string.dossier_acting_tips_label)
    val feelingLabel = stringResource(Res.string.dossier_feeling_label)
    val suggestedLabel = stringResource(Res.string.dossier_suggested_label)
    val thatNightLabel = stringResource(Res.string.dossier_that_night_label)
    Column(verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.m)) {
        od.backstory?.let { LabeledLine(backstoryLabel, it, caseDirection) }
        od.actingTips?.let { LabeledLine(actingTipsLabel, it, caseDirection) }
        od.emotionalMotivation?.let { LabeledLine(feelingLabel, it, caseDirection) }
        od.suggestedBehavior?.let { LabeledLine(suggestedLabel, it, caseDirection) }
        od.extraNightDetails?.let { LabeledLine(thatNightLabel, it, caseDirection) }
    }
}

private const val COMPACT_FONT_SCALE_LIMIT = 1.3f
