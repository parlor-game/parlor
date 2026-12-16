package com.parlor.games.mafia.ui.screens.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.components.CatalogArtworkBadge
import com.parlor.designsystem.components.EyebrowLabel
import com.parlor.designsystem.components.ParlorButton
import com.parlor.designsystem.components.ParlorCard
import com.parlor.designsystem.components.ParlorOptionChipRow
import com.parlor.designsystem.components.ParlorSettingDivider
import com.parlor.designsystem.components.ParlorSettingSection
import com.parlor.designsystem.components.ParlorStepperRow
import com.parlor.designsystem.components.parlorImePadding
import com.parlor.designsystem.icons.ParlorArtwork
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.games.mafia.domain.settings.MafiaKillTie
import com.parlor.games.mafia.domain.settings.MafiaRoleCounts
import com.parlor.games.mafia.domain.settings.MafiaSettings
import com.parlor.games.mafia.domain.settings.MafiaSettingsError
import com.parlor.games.mafia.domain.settings.MafiaSettingsPresets
import com.parlor.games.mafia.domain.settings.MafiaSettingsValidation
import com.parlor.games.mafia.domain.settings.TieBehavior
import com.parlor.games.mafia.resources.Res
import com.parlor.games.mafia.resources.role_civilian
import com.parlor.games.mafia.resources.role_detective
import com.parlor.games.mafia.resources.role_detective_brief
import com.parlor.games.mafia.resources.role_doctor
import com.parlor.games.mafia.resources.role_doctor_brief
import com.parlor.games.mafia.resources.role_mafia
import com.parlor.games.mafia.resources.settings_error_detective_above_max_format
import com.parlor.games.mafia.resources.settings_error_detective_negative_format
import com.parlor.games.mafia.resources.settings_error_doctor_above_max_format
import com.parlor.games.mafia.resources.settings_error_doctor_negative_format
import com.parlor.games.mafia.resources.settings_error_duration_too_short_format
import com.parlor.games.mafia.resources.settings_error_mafia_below_one
import com.parlor.games.mafia.resources.settings_error_mafia_not_minority_format
import com.parlor.games.mafia.resources.settings_error_max_revotes_above_maximum_format
import com.parlor.games.mafia.resources.settings_error_negative_max_revotes_format
import com.parlor.games.mafia.resources.settings_error_not_enough_civilians_format
import com.parlor.games.mafia.resources.settings_error_player_count_above_maximum_format
import com.parlor.games.mafia.resources.settings_error_player_count_below_minimum_format
import com.parlor.games.mafia.resources.settings_error_timers_not_supported
import com.parlor.games.mafia.resources.settings_kill_tie_card
import com.parlor.games.mafia.resources.settings_kill_tie_no_kill
import com.parlor.games.mafia.resources.settings_kill_tie_random
import com.parlor.games.mafia.resources.settings_kill_tie_revote
import com.parlor.games.mafia.resources.settings_max_revotes
import com.parlor.games.mafia.resources.settings_player_count_format
import com.parlor.games.mafia.resources.settings_role_count_decrement_description_format
import com.parlor.games.mafia.resources.settings_role_count_increment_description_format
import com.parlor.games.mafia.resources.settings_roles_card
import com.parlor.games.mafia.resources.settings_start
import com.parlor.games.mafia.resources.settings_start_description
import com.parlor.games.mafia.resources.settings_title
import com.parlor.games.mafia.resources.settings_toggle_allow_self_vote
import com.parlor.games.mafia.resources.settings_toggle_detective_self_inspect
import com.parlor.games.mafia.resources.settings_toggle_doctor_repeat
import com.parlor.games.mafia.resources.settings_toggle_doctor_self_heal
import com.parlor.games.mafia.resources.settings_toggle_mafia_target_mafia
import com.parlor.games.mafia.resources.settings_toggle_reveal_role
import com.parlor.games.mafia.resources.settings_validation_card_title
import com.parlor.games.mafia.resources.settings_vote_tie_all
import com.parlor.games.mafia.resources.settings_vote_tie_card
import com.parlor.games.mafia.resources.settings_vote_tie_skip
import com.parlor.games.mafia.resources.settings_vote_tie_tied_only
import com.parlor.games.mafia.resources.setup_classic
import com.parlor.games.mafia.resources.setup_eyebrow
import com.parlor.games.mafia.resources.setup_standard
import com.parlor.games.mafia.ui.components.MafiaTable
import org.jetbrains.compose.resources.stringResource

/**
 * Host-only setup screen for every shipping rule in [MafiaSettings]. Role
 * counts are editable via +/− steppers (Mafia, Detective, Doctor); Civilians
 * are derived from the remainder. Steppers only guard impossible local input
 * while [MafiaSettings.validate] remains the authoritative gate and disables
 * Start for invalid combinations. The three timer fields are retained only
 * for compatibility and are intentionally not exposed until timed phase
 * transitions exist. Submitting fires [onStart] — both flows then dispatch
 * one atomic `ConfigureAndStart`, after which this screen no longer renders
 * (the phase moves off Setup), so the settings are structurally locked.
 */
@Composable
fun MafiaSetupScreen(
    playerCount: Int,
    initialSettings: MafiaSettings,
    onStart: (MafiaSettings) -> Unit,
    modifier: Modifier = Modifier,
) {
    var draft by remember(initialSettings) {
        mutableStateOf(MafiaSetupDraft.from(initialSettings))
    }

    val settings = draft.applyTo(initialSettings)
    val validation = settings.validate(playerCount)
    val canStart = validation is MafiaSettingsValidation.Valid
    val compactTypography = LocalDensity.current.fontScale >= COMPACT_FONT_SCALE_LIMIT

    MafiaTable(
        modifier = modifier.parlorImePadding(),
        actions = {
            ParlorButton(
                label = stringResource(Res.string.settings_start),
                contentDescription = stringResource(Res.string.settings_start_description),
                onClick = { onStart(settings) },
                enabled = canStart,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            )
        },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!compactTypography) {
                CatalogArtworkBadge(
                    artwork = ParlorArtwork.Moon,
                    modifier = Modifier.size(44.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.xxs),
            ) {
                EyebrowLabel(text = stringResource(Res.string.setup_eyebrow), accent = false)
                Text(
                    text = stringResource(Res.string.settings_title),
                    style = ParlorTheme.typography.headingLarge,
                    color = ParlorTheme.colors.textPrimary,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = stringResource(Res.string.settings_player_count_format, playerCount),
                    style = ParlorTheme.typography.bodyMedium,
                    color = ParlorTheme.colors.textSecondary,
                )
            }
        }

        val standard = MafiaSettingsPresets.forPlayerCount(playerCount).roleCounts
        val presets = listOf(standard, standard.copy(doctor = 0, detective = 0))
        ParlorOptionChipRow(
            listOf(stringResource(Res.string.setup_standard), stringResource(Res.string.setup_classic)),
            presets.indexOf(draft.roleCounts),
            { draft = draft.copy(roleCounts = presets[it]) },
        )
        RoleCountsEditorCard(
            playerCount = playerCount,
            roleCounts = draft.roleCounts,
            onMafiaChange = { count ->
                draft = draft.copy(roleCounts = draft.roleCounts.copy(mafia = count))
            },
            onDetectiveChange = { count ->
                draft = draft.copy(roleCounts = draft.roleCounts.copy(detective = count))
            },
            onDoctorChange = { count ->
                draft = draft.copy(roleCounts = draft.roleCounts.copy(doctor = count))
            },
        )

        if (validation is MafiaSettingsValidation.Invalid) {
            ValidationMessagesCard(errors = validation.errors)
        }

        RuleTogglesCard(
            draft = draft,
            onDraftChange = { draft = it },
        )

        RuleChoiceCard(
            title = stringResource(Res.string.settings_vote_tie_card),
            options = mafiaSetupVoteTieOptions,
            selected = draft.voteTieBehavior,
            label = { voteTieLabel(it) },
            onSelected = { draft = draft.copy(voteTieBehavior = it) },
        )

        ParlorCard(modifier = Modifier.fillMaxWidth()) {
            RoleCountStepperRow(
                name = stringResource(Res.string.settings_max_revotes),
                count = draft.maxRevotes,
                onDecrement = { draft = draft.copy(maxRevotes = draft.maxRevotes - 1) },
                onIncrement = { draft = draft.copy(maxRevotes = draft.maxRevotes + 1) },
                decEnabled = draft.maxRevotes > 0,
                incEnabled = draft.maxRevotes < MafiaSettings.MAX_REVOTES,
            )
        }

        RuleChoiceCard(
            title = stringResource(Res.string.settings_kill_tie_card),
            options = mafiaSetupKillTieOptions,
            selected = draft.mafiaKillTieBehavior,
            label = { killTieLabel(it) },
            onSelected = { draft = draft.copy(mafiaKillTieBehavior = it) },
        )
    }
}

@Composable
private fun RuleTogglesCard(
    draft: MafiaSetupDraft,
    onDraftChange: (MafiaSetupDraft) -> Unit,
) {
    ParlorCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
        ) {
            ToggleRow(
                label = stringResource(Res.string.settings_toggle_reveal_role),
                checked = draft.revealRoleOnDeath,
                onCheckedChange = { onDraftChange(draft.copy(revealRoleOnDeath = it)) },
            )
            HorizontalDivider(color = ParlorTheme.colors.borderSubtle, thickness = ParlorTheme.borders.hairline)
            ToggleRow(
                label = stringResource(Res.string.settings_toggle_doctor_self_heal),
                checked = draft.doctorCanSelfHeal,
                onCheckedChange = { onDraftChange(draft.copy(doctorCanSelfHeal = it)) },
            )
            HorizontalDivider(color = ParlorTheme.colors.borderSubtle, thickness = ParlorTheme.borders.hairline)
            ToggleRow(
                label = stringResource(Res.string.settings_toggle_doctor_repeat),
                checked = draft.doctorCanProtectSamePlayerConsecutively,
                onCheckedChange = {
                    onDraftChange(draft.copy(doctorCanProtectSamePlayerConsecutively = it))
                },
            )
            HorizontalDivider(color = ParlorTheme.colors.borderSubtle, thickness = ParlorTheme.borders.hairline)
            ToggleRow(
                label = stringResource(Res.string.settings_toggle_detective_self_inspect),
                checked = draft.detectiveCanInspectSelf,
                onCheckedChange = { onDraftChange(draft.copy(detectiveCanInspectSelf = it)) },
            )
            HorizontalDivider(color = ParlorTheme.colors.borderSubtle, thickness = ParlorTheme.borders.hairline)
            ToggleRow(
                label = stringResource(Res.string.settings_toggle_allow_self_vote),
                checked = draft.allowSelfVote,
                onCheckedChange = { onDraftChange(draft.copy(allowSelfVote = it)) },
            )
            HorizontalDivider(color = ParlorTheme.colors.borderSubtle, thickness = ParlorTheme.borders.hairline)
            ToggleRow(
                label = stringResource(Res.string.settings_toggle_mafia_target_mafia),
                checked = draft.mafiaCanTargetMafia,
                onCheckedChange = { onDraftChange(draft.copy(mafiaCanTargetMafia = it)) },
            )
        }
    }
}

@Composable
private fun <T> RuleChoiceCard(
    title: String,
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelected: (T) -> Unit,
) {
    ParlorSettingSection(title) {
        ParlorOptionChipRow(options.map { label(it) }, options.indexOf(selected), { onSelected(options[it]) })
    }
}

@Composable
private fun voteTieLabel(value: TieBehavior): String = when (value) {
    TieBehavior.REVOTE_TIED_ONLY -> stringResource(Res.string.settings_vote_tie_tied_only)
    TieBehavior.REVOTE_ALL -> stringResource(Res.string.settings_vote_tie_all)
    TieBehavior.SKIP_ELIMINATION -> stringResource(Res.string.settings_vote_tie_skip)
}

@Composable
private fun killTieLabel(value: MafiaKillTie): String = when (value) {
    MafiaKillTie.REVOTE -> stringResource(Res.string.settings_kill_tie_revote)
    MafiaKillTie.RANDOM_TIED -> stringResource(Res.string.settings_kill_tie_random)
    MafiaKillTie.NO_KILL -> stringResource(Res.string.settings_kill_tie_no_kill)
}

@Composable
private fun RoleCountsEditorCard(
    playerCount: Int,
    roleCounts: MafiaRoleCounts,
    onMafiaChange: (Int) -> Unit,
    onDetectiveChange: (Int) -> Unit,
    onDoctorChange: (Int) -> Unit,
) {
    val mafiaLabel = stringResource(Res.string.role_mafia)
    val detectiveLabel = stringResource(Res.string.role_detective)
    val doctorLabel = stringResource(Res.string.role_doctor)
    val civilianLabel = stringResource(Res.string.role_civilian)

    // Block only impossibility: counts below their floor, or any increment
    // that would force civilians negative. Everything else (e.g. Mafia
    // majority, civilians == 0) is allowed in the UI and surfaced via the
    // validation card + disabled Start.
    val assigned = roleCounts.mafia + roleCounts.detective + roleCounts.doctor
    val canIncrement = assigned < playerCount

    ParlorSettingSection(stringResource(Res.string.settings_roles_card)) {
        RoleCountStepperRow(
            mafiaLabel, roleCounts.mafia, { onMafiaChange(roleCounts.mafia - 1) },
            { onMafiaChange(roleCounts.mafia + 1) }, roleCounts.mafia > 1, canIncrement,
        )
        ParlorSettingDivider()
        OptionalRole(detectiveLabel, stringResource(Res.string.role_detective_brief), ParlorIcons.Eye,
            roleCounts.detective, canIncrement, onDetectiveChange)
        ParlorSettingDivider()
        OptionalRole(doctorLabel, stringResource(Res.string.role_doctor_brief), ParlorIcons.Add,
            roleCounts.doctor, canIncrement, onDoctorChange)
        ParlorSettingDivider()
        RoleCountReadOnlyRow(civilianLabel, roleCounts.civilians(playerCount))
    }
}

@Composable
private fun OptionalRole(
    label: String,
    power: String,
    icon: ImageVector,
    count: Int,
    canIncrement: Boolean,
    onChange: (Int) -> Unit,
) {
    RoleCountStepperRow(label, count, { onChange(count - 1) }, { onChange(count + 1) }, count > 0, canIncrement && count == 0)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, null, tint = ParlorTheme.colors.accentEmber)
        Text(power, Modifier.weight(1f), color = ParlorTheme.colors.textSecondary, style = ParlorTheme.typography.bodySmall)
        Switch(
            checked = count > 0, enabled = count > 0 || canIncrement,
            onCheckedChange = { onChange(if (it) 1 else 0) },
            modifier = Modifier.semantics { contentDescription = label },
        )
    }
}

@Composable
private fun RoleCountStepperRow(
    name: String,
    count: Int,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    decEnabled: Boolean,
    incEnabled: Boolean,
) {
    val minimum = if (decEnabled) count - 1 else count
    val maximum = if (incEnabled) count + 1 else count
    ParlorStepperRow(
        name, count, minimum..maximum,
        onChange = { if (it < count) onDecrement() else onIncrement() },
        decreaseDescription = stringResource(Res.string.settings_role_count_decrement_description_format, name),
        increaseDescription = stringResource(Res.string.settings_role_count_increment_description_format, name),
    )
}

@Composable
private fun RoleCountReadOnlyRow(name: String, count: Int) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = name,
            style = ParlorTheme.typography.bodyLarge,
            color = ParlorTheme.colors.textPrimary,
        )
        Text(
            text = count.toString(),
            style = ParlorTheme.typography.bodyLarge,
            color = ParlorTheme.colors.textSecondary,
        )
    }
}

@Composable
private fun ValidationMessagesCard(errors: List<MafiaSettingsError>) {
    ParlorCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .semantics { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
        ) {
            EyebrowLabel(text = stringResource(Res.string.settings_validation_card_title), accent = false)
            errors.forEach { error ->
                Text(
                    text = validationErrorText(error),
                    style = ParlorTheme.typography.bodyMedium,
                    color = ParlorTheme.colors.semanticDanger,
                )
            }
        }
    }
}

@Composable
private fun validationErrorText(error: MafiaSettingsError): String = when (error) {
    is MafiaSettingsError.PlayerCountBelowMinimum -> stringResource(
        Res.string.settings_error_player_count_below_minimum_format,
        MafiaSettings.MIN_PLAYERS,
        error.playerCount,
    )
    is MafiaSettingsError.PlayerCountAboveMaximum -> stringResource(
        Res.string.settings_error_player_count_above_maximum_format,
        MafiaSettings.MAX_PLAYERS,
        error.playerCount,
    )
    MafiaSettingsError.MafiaCountBelowOne -> stringResource(Res.string.settings_error_mafia_below_one)
    is MafiaSettingsError.NegativeDetectiveCount -> stringResource(
        Res.string.settings_error_detective_negative_format,
        error.count,
    )
    is MafiaSettingsError.NegativeDoctorCount -> stringResource(
        Res.string.settings_error_doctor_negative_format,
        error.count,
    )
    is MafiaSettingsError.TooManyDetectives -> stringResource(
        Res.string.settings_error_detective_above_max_format,
        MafiaSettings.MAX_DETECTIVES,
        error.count,
    )
    is MafiaSettingsError.TooManyDoctors -> stringResource(
        Res.string.settings_error_doctor_above_max_format,
        MafiaSettings.MAX_DOCTORS,
        error.count,
    )
    is MafiaSettingsError.NotEnoughCivilians -> stringResource(
        Res.string.settings_error_not_enough_civilians_format,
        error.computed,
    )
    is MafiaSettingsError.MafiaNotMinority -> stringResource(
        Res.string.settings_error_mafia_not_minority_format,
        error.mafiaCount,
        error.playerCount,
    )
    is MafiaSettingsError.NegativeMaxRevotes -> stringResource(
        Res.string.settings_error_negative_max_revotes_format,
        error.value,
    )
    is MafiaSettingsError.MaxRevotesAboveMaximum -> stringResource(
        Res.string.settings_error_max_revotes_above_maximum_format,
        MafiaSettings.MAX_REVOTES,
        error.value,
    )
    MafiaSettingsError.TimersNotSupported ->
        stringResource(Res.string.settings_error_timers_not_supported)
    is MafiaSettingsError.DurationTooShort -> stringResource(
        Res.string.settings_error_duration_too_short_format,
        error.kind,
        error.seconds,
    )
}

@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            ),
        horizontalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = ParlorTheme.typography.bodyLarge,
            color = ParlorTheme.colors.textPrimary,
        )
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = ParlorTheme.colors.accentEmber,
                checkedTrackColor = ParlorTheme.colors.accentEmber.copy(alpha = 0.4f),
                uncheckedThumbColor = ParlorTheme.colors.textSecondary,
                uncheckedTrackColor = ParlorTheme.colors.surfaceElevated,
            ),
        )
    }
}

private const val COMPACT_FONT_SCALE_LIMIT = 1.3f
