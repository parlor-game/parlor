package com.parlor.app.shell.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.parlor.app.resources.Res
import com.parlor.app.resources.settings_accessibility_help
import com.parlor.app.resources.settings_appearance_dark
import com.parlor.app.resources.settings_appearance_help
import com.parlor.app.resources.settings_appearance_label
import com.parlor.app.resources.settings_appearance_light
import com.parlor.app.resources.settings_appearance_system
import com.parlor.app.resources.settings_experience_label
import com.parlor.app.resources.settings_language_arabic
import com.parlor.app.resources.settings_language_english
import com.parlor.app.resources.settings_language_help
import com.parlor.app.resources.settings_language_label
import com.parlor.app.resources.settings_language_system
import com.parlor.app.resources.settings_reduced_motion_description
import com.parlor.app.resources.settings_reduced_motion_title
import com.parlor.app.resources.settings_save_failed
import com.parlor.app.resources.settings_subtitle
import com.parlor.app.resources.settings_title
import com.parlor.app.shell.profile.OpenProfileButton
import com.parlor.designsystem.components.EyebrowLabel
import com.parlor.designsystem.components.LibrarySurface
import com.parlor.designsystem.components.LocalParlorToastState
import com.parlor.designsystem.components.ParlorCard
import com.parlor.designsystem.components.ParlorToastSeverity
import com.parlor.designsystem.components.parlorSafeContentPadding
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.localization.AppLanguage
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.designsystem.theme.ThemeMode
import com.parlor.designsystem.tokens.CozyNoirPalette
import com.parlor.designsystem.tokens.LightCozyNoirPalette
import com.parlor.designsystem.tokens.ParlorColors
import com.parlor.storage.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

/**
 * Settings — language, appearance, and accessibility controls backed by
 * shipping behavior. Writes run in the app-owned [mutationScope], so leaving
 * this screen cannot cancel an accepted choice. The running UI updates in
 * place because `App.kt` collects the same [SettingsStore] flows and wires
 * them to [ParlorTheme] + `ProvideAppLanguage`.
 *
 * The screen inherits shared theme tokens and introduces no bespoke colors,
 * while accepted mutations outlive this screen's composition.
 */
@Composable
fun SettingsScreen(
    mutationScope: CoroutineScope,
    modifier: Modifier = Modifier,
    onOpenProfile: (() -> Unit)? = null,
) {
    val settings: SettingsStore = koinInject()
    val toastState = LocalParlorToastState.current
    val saveFailedText = stringResource(Res.string.settings_save_failed)
    val mutations = remember(mutationScope, toastState, saveFailedText) {
        SettingsMutationDispatcher(mutationScope) {
            toastState.show(saveFailedText, ParlorToastSeverity.Danger)
        }
    }

    val languageTag by settings.languageOverride.collectAsState(initial = null)
    val themeModeTag by settings.themeMode.collectAsState(initial = ThemeMode.Default.tag)
    val reducedMotion by settings.reducedMotion.collectAsState(initial = false)

    val currentLanguage = languageTag?.let(AppLanguage::fromTag)
    val currentThemeMode = ThemeMode.fromTag(themeModeTag)

    LibrarySurface(modifier = modifier.fillMaxSize(), litHeader = false) {
        Column(
            modifier = Modifier.widthIn(max = 560.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .parlorSafeContentPadding(ParlorTheme.spacing.m),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            SettingsHeading(onOpenProfile)

            SettingsSection(
                label = stringResource(Res.string.settings_appearance_label),
                description = stringResource(Res.string.settings_appearance_help),
            ) {
                ThemePicker(currentThemeMode) { mode ->
                    mutations.submit { settings.setThemeMode(mode.tag) }
                }
            }

            SettingsSection(
                label = stringResource(Res.string.settings_language_label),
                description = stringResource(Res.string.settings_language_help),
            ) {
                LanguagePicker(currentLanguage) { language ->
                    mutations.submit {
                        if (language == null) settings.setLanguageOverride(null)
                        else settings.setLanguageOverride(language.tag)
                    }
                }
            }

            SettingsSection(
                label = stringResource(Res.string.settings_experience_label),
                description = if (LocalDensity.current.fontScale >= SETTINGS_STACKED_FONT_SCALE) {
                    stringResource(Res.string.settings_accessibility_help)
                } else null,
            ) {
                ToggleOption(
                    title = stringResource(Res.string.settings_reduced_motion_title),
                    description = stringResource(Res.string.settings_reduced_motion_description),
                    checked = reducedMotion,
                    onCheckedChange = { enabled ->
                        mutations.submit { settings.setReducedMotion(enabled) }
                    },
                )
            }

            Spacer(Modifier.height(SettingsFloatingDockClearance))
        }
    }
}

@Composable
private fun SettingsHeading(onOpenProfile: (() -> Unit)?) {
    val title = stringResource(Res.string.settings_title)
    val summary = stringResource(Res.string.settings_subtitle)
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.xs)) {
            Text(
                text = title, style = ParlorTheme.typography.displayMedium, color = ParlorTheme.colors.textPrimary,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = summary,
                style = ParlorTheme.typography.bodySmall.copy(fontSize = 11.5.sp, lineHeight = 15.sp),
                color = ParlorTheme.colors.textSecondary,
            )
        }
        if (onOpenProfile != null) OpenProfileButton(onOpenProfile)
    }
}

@Composable
private fun SettingsSection(
    label: String,
    description: String?,
    content: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            EyebrowLabel(label, Modifier.semantics { heading() })
            if (description != null) {
                Text(description, style = ParlorTheme.typography.bodySmall, color = ParlorTheme.colors.textSecondary)
            }
        }
        content()
    }
}

@Composable
private fun ThemePicker(current: ThemeMode, select: (ThemeMode) -> Unit) {
    val options = listOf(
        ThemeMode.System to stringResource(Res.string.settings_appearance_system),
        ThemeMode.Light to stringResource(Res.string.settings_appearance_light),
        ThemeMode.Dark to stringResource(Res.string.settings_appearance_dark),
    )
    BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
        if (maxWidth / LocalDensity.current.fontScale < 270.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEach { (mode, label) ->
                    ThemeTile(mode, label, current == mode, Modifier.fillMaxWidth(), compact = true) { select(mode) }
                }
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                options.forEach { (mode, label) ->
                    ThemeTile(mode, label, current == mode, Modifier.weight(1f), compact = false) { select(mode) }
                }
            }
        }
    }
}

@Composable
private fun ThemeTile(mode: ThemeMode, label: String, selected: Boolean, modifier: Modifier, compact: Boolean, select: () -> Unit) {
    val colors = ParlorTheme.colors
    val shape = RoundedCornerShape(16.dp)
    val rim = if (selected) colors.accentEmber else colors.borderElevated
    val tile = modifier.clip(shape).background(colors.surfaceElevated)
        .border(if (selected) 2.dp else 1.dp, rim, shape)
        .selectable(selected, role = Role.RadioButton, onClick = select).padding(8.dp)
    val ink = if (selected) colors.accentEmber else colors.textPrimary
    if (compact) {
        Row(tile, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Miniature(mode, Modifier.size(68.dp, 54.dp))
            Text(label, Modifier.weight(1f), style = ParlorTheme.typography.labelMedium, color = ink)
            if (selected) SelectionBadge()
        }
    } else {
        Box(tile) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Miniature(mode, Modifier.fillMaxWidth().height(62.dp))
                Text(label, style = ParlorTheme.typography.labelLarge, color = ink)
            }
            if (selected) SelectionBadge(Modifier.align(Alignment.TopEnd))
        }
    }
}

@Composable
private fun SelectionBadge(modifier: Modifier = Modifier) {
    val colors = ParlorTheme.colors
    Icon(ParlorIcons.Check, null, modifier.size(22.dp).background(colors.accentEmber, CircleShape).padding(4.dp),
        tint = colors.textOnAccent)
}

@Composable
private fun Miniature(mode: ThemeMode, modifier: Modifier) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(modifier.clip(RoundedCornerShape(9.dp)).graphicsLayer { scaleX = if (rtl) -1f else 1f }) {
        drawPreview(if (mode == ThemeMode.Light) LightCozyNoirPalette else CozyNoirPalette)
        if (mode == ThemeMode.System) {
            clipRect(right = size.width / 2) { drawPreview(LightCozyNoirPalette) }
        }
    }
}

private fun DrawScope.drawPreview(palette: ParlorColors) {
    val inset = 8.dp.toPx()
    val radius = CornerRadius(4.dp.toPx())
    drawRect(palette.surfaceCanvas)
    drawCircle(palette.accentEmber, 3.dp.toPx(), Offset(11.dp.toPx(), 11.dp.toPx()))
    drawRoundRect(palette.textPrimary, Offset(18.dp.toPx(), 9.dp.toPx()), Size(24.dp.toPx(), 4.dp.toPx()), radius)
    drawRoundRect(palette.surfaceHigher, Offset(inset, 20.dp.toPx()), Size(size.width - 2 * inset, size.height - 26.dp.toPx()), radius)
    drawRoundRect(palette.textSecondary, Offset(14.dp.toPx(), 26.dp.toPx()), Size(size.width - 28.dp.toPx(), 3.dp.toPx()), radius)
    drawRoundRect(palette.accentEmber, Offset(14.dp.toPx(), size.height - 18.dp.toPx()), Size(28.dp.toPx(), 7.dp.toPx()), radius)
}

@Composable
private fun LanguagePicker(current: AppLanguage?, select: (AppLanguage?) -> Unit) {
    val options = listOf(
        null to stringResource(Res.string.settings_language_system),
        AppLanguage.English to stringResource(Res.string.settings_language_english),
        AppLanguage.Arabic to stringResource(Res.string.settings_language_arabic),
    )
    ParlorCard(Modifier.fillMaxWidth(), contentPadding = 0.dp) {
        Column(Modifier.selectableGroup()) {
            options.forEachIndexed { index, (language, label) ->
                if (index > 0) HorizontalDivider(Modifier.padding(start = 58.dp), 1.dp, ParlorTheme.colors.borderSubtle)
                LanguageRow(language, label, current == language) { select(language) }
            }
        }
    }
}

@Composable
private fun LanguageRow(language: AppLanguage?, label: String, selected: Boolean, select: () -> Unit) {
    val colors = ParlorTheme.colors
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .background(if (selected) colors.accentEmber.copy(alpha = SELECTED_SURFACE_ALPHA) else colors.transparent)
            .selectable(selected, role = Role.RadioButton, onClick = select).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OptionBadge {
            if (language == null) {
                Icon(ParlorIcons.Phone, null, Modifier.size(18.dp), tint = colors.accentEmber)
            } else {
                Text(if (language == AppLanguage.English) "EN" else "ع", color = colors.accentEmber,
                    style = ParlorTheme.typography.labelMedium.copy(
                        fontSize = with(LocalDensity.current) { 12.dp.toSp() },
                        lineHeight = with(LocalDensity.current) { 16.dp.toSp() },
                    ))
            }
        }
        Text(label, Modifier.weight(1f), style = ParlorTheme.typography.labelLarge, color = colors.textPrimary)
        if (selected) Icon(ParlorIcons.Check, null, tint = colors.accentEmber)
    }
}

@Composable
private fun OptionBadge(content: @Composable () -> Unit) {
    Box(Modifier.size(32.dp).background(ParlorTheme.colors.surfaceHigher, CircleShape).clearAndSetSemantics {},
        contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun ToggleOption(title: String, description: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val colors = ParlorTheme.colors
    ParlorCard(Modifier.fillMaxWidth(), contentPadding = 0.dp) {
        BoxWithConstraints(Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(14.dp)) {
            val stacked = maxWidth / LocalDensity.current.fontScale < 270.dp
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    OptionBadge { Icon(ParlorIcons.Pause, null, Modifier.size(18.dp), tint = colors.accentEmber) }
                    if (stacked) {
                        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { SettingsSwitchTrack(checked) }
                    } else {
                        ToggleText(title, description, Modifier.weight(1f))
                        SettingsSwitchTrack(checked)
                    }
                }
                if (stacked) ToggleText(title, description, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun SettingsSwitchTrack(checked: Boolean) {
    val colors = ParlorTheme.colors
    Switch(
        checked = checked,
        onCheckedChange = null,
        colors = SwitchDefaults.colors(
            checkedThumbColor = colors.textOnAccent,
            checkedTrackColor = colors.accentEmber,
            checkedBorderColor = colors.accentEmber,
            uncheckedThumbColor = colors.textSecondary,
            uncheckedTrackColor = colors.surfaceCanvas,
            uncheckedBorderColor = colors.borderElevated,
        ),
    )
}

@Composable
private fun ToggleText(title: String, description: String, modifier: Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.xs)) {
        Text(
            text = title,
            style = if (LocalDensity.current.fontScale >= SETTINGS_STACKED_FONT_SCALE) ParlorTheme.typography.bodyLarge
            else ParlorTheme.typography.labelLarge,
            color = ParlorTheme.colors.textPrimary,
        )
        Text(text = description, style = ParlorTheme.typography.bodySmall, color = ParlorTheme.colors.textSecondary)
    }
}

private const val SELECTED_SURFACE_ALPHA = 0.08f
private val SettingsFloatingDockClearance = 88.dp
private const val SETTINGS_STACKED_FONT_SCALE = 1.4f
