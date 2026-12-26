package com.parlor.app.shell.profile

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.parlor.app.LocalShellOwnsBottomBarSpace
import com.parlor.app.resources.Res
import com.parlor.app.resources.home_guest
import com.parlor.app.resources.home_profile_greeting
import com.parlor.app.resources.navigation_profile_description
import com.parlor.app.resources.profile_cancel
import com.parlor.app.resources.profile_clear
import com.parlor.app.resources.profile_display_name
import com.parlor.app.resources.profile_edit
import com.parlor.app.resources.profile_guest_help
import com.parlor.app.resources.profile_name_help
import com.parlor.app.resources.profile_save
import com.parlor.app.resources.profile_saved
import com.parlor.app.resources.profile_subtitle
import com.parlor.app.resources.profile_title
import com.parlor.app.resources.settings_save_failed
import com.parlor.app.shell.game.GameShellRegistry
import com.parlor.app.shell.settings.SettingsMutationDispatcher
import com.parlor.core.ids.GameId
import com.parlor.core.text.DisplayNamePolicy
import com.parlor.designsystem.components.LibrarySurface
import com.parlor.designsystem.components.LibraryText
import com.parlor.designsystem.components.LocalParlorToastState
import com.parlor.designsystem.components.ParlorCard
import com.parlor.designsystem.components.ParlorDeleteButton
import com.parlor.designsystem.components.ParlorIconButton
import com.parlor.designsystem.components.ParlorToastSeverity
import com.parlor.designsystem.components.PlayerAvatar
import com.parlor.designsystem.components.bringIntoViewOnFocus
import com.parlor.designsystem.components.libraryFocusOutline
import com.parlor.designsystem.components.parlorImePadding
import com.parlor.designsystem.components.parlorSafeContentPadding
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.localization.asBidiArgument
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.storage.profile.InMemoryProfileStatsStore
import com.parlor.storage.profile.ProfileHistoryStatus
import com.parlor.storage.profile.ProfileStatsStore
import com.parlor.storage.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.getKoin

/** A device preference for the editable seat label, independent of authenticated room identity. */
internal val LocalPreferredDisplayName = staticCompositionLocalOf<String?> { null }

@Composable
internal fun OpenProfileButton(onClick: () -> Unit) {
    val saved = LocalPreferredDisplayName.current != null
    ParlorIconButton(
        icon = if (saved) ParlorIcons.Lantern else ParlorIcons.Profile,
        contentDescription = stringResource(Res.string.navigation_profile_description),
        onClick = onClick,
        tint = ParlorTheme.colors.accentEmber.takeIf { saved },
    )
}

@Composable
internal fun ProfileRoute(settings: SettingsStore, scope: CoroutineScope, games: GameShellRegistry, modifier: Modifier) {
    val titles = buildMap {
        for (binding in games.all) put(binding.definition.id, binding.catalogPresentation().title)
    }
    ProfileScreen(settings, scope, modifier, getKoin().getOrNull<ProfileStatsStore>(), titles)
}

@Composable
internal fun ProfileScreen(
    settings: SettingsStore,
    scope: CoroutineScope,
    modifier: Modifier = Modifier,
    profileStats: ProfileStatsStore? = null,
    gameTitles: Map<GameId, String> = emptyMap(),
) {
    val stats = remember(profileStats) { profileStats ?: InMemoryProfileStatsStore() }
    val ledger by stats.ledger.collectAsState()
    LaunchedEffect(stats) { stats.load() }
    val saved by settings.preferredDisplayName.collectAsState()
    var editing by remember { mutableStateOf(saved == null) }
    val guest = stringResource(Res.string.home_guest)
    val caption = stringResource(if (saved == null) Res.string.profile_guest_help else Res.string.profile_subtitle)
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val toast = LocalParlorToastState.current
    val failed = stringResource(Res.string.settings_save_failed)
    val success = stringResource(Res.string.profile_saved)
    val mutations = remember(scope, toast, failed) {
        SettingsMutationDispatcher(scope) { toast.show(failed, ParlorToastSeverity.Danger) }
    }

    LibrarySurface(
        modifier = modifier.fillMaxSize(),
        litHeader = false,
        drawNavigationBarScrim = !LocalShellOwnsBottomBarSpace.current,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 560.dp).fillMaxSize().parlorImePadding()
                .verticalScroll(rememberScrollState()).parlorSafeContentPadding(ParlorTheme.spacing.m),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            LibraryText(stringResource(Res.string.profile_title), ParlorTheme.typography.displayMedium,
                ParlorTheme.colors.textPrimary, Modifier.semantics { heading() })
            PlayerPassport(saved ?: guest, caption) {
                if (editing) {
                    ProfileNameEditor(
                        saved = saved,
                        onSave = { name ->
                            focusManager.clearFocus()
                            keyboardController?.hide()
                            mutations.submit {
                                settings.setPreferredDisplayName(name)
                                editing = false
                                toast.show(success)
                            }
                        },
                        onCancel = {
                            focusManager.clearFocus()
                            keyboardController?.hide()
                            editing = false
                        },
                    )
                } else {
                    PassportActions(onEdit = { editing = true }) {
                        mutations.submit {
                            settings.setPreferredDisplayName(null)
                            editing = true
                        }
                    }
                }
            }
            ProfileHistoryContent(ledger, gameTitles)
            if (ledger.statistics.matchesPlayed > 0 || ledger.status != ProfileHistoryStatus.Ready) {
                ResetProfileHistory(stats, scope)
            }
            if (!LocalShellOwnsBottomBarSpace.current) {
                Spacer(Modifier.height(ProfileFloatingDockClearance))
            }
        }
    }
}

private const val PASSPORT_WASH = 0.09f

@Composable
private fun PlayerPassport(name: String, caption: String, controls: @Composable () -> Unit) {
    val colors = ParlorTheme.colors
    val wash = Brush.verticalGradient(listOf(colors.accentEmber.copy(alpha = PASSPORT_WASH), colors.transparent))
    val motion = if (ParlorTheme.reducedMotion) Modifier else Modifier.animateContentSize()
    ParlorCard(Modifier.fillMaxWidth(), contentPadding = 0.dp, hero = true) {
        Column(Modifier.fillMaxWidth().background(wash).then(motion).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val stacked = LocalDensity.current.fontScale >= IDENTITY_STACK_SCALE
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                PlayerAvatar(name, Modifier.size(60.dp).border(1.dp, colors.borderAccent, CircleShape)
                    .padding(4.dp).border(2.dp, colors.accentEmber, CircleShape).clip(CircleShape))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    LibraryText(name, ParlorTheme.typography.displayMedium, colors.textPrimary)
                    if (!stacked) LibraryText(caption, ParlorTheme.typography.bodySmall, colors.textSecondary)
                }
            }
            if (stacked) LibraryText(caption, ParlorTheme.typography.bodySmall, colors.textSecondary)
            controls()
        }
    }
}

@Composable
private fun PassportActions(onEdit: () -> Unit, onClear: () -> Unit) {
    val colors = ParlorTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .libraryFocusOutline(CircleShape)
                .clickable(role = Role.Button, onClick = onEdit),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                Modifier
                    .clip(CircleShape)
                    .background(colors.accentEmber)
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(ParlorIcons.Edit, null, Modifier.size(14.dp), tint = colors.textOnAccent)
                LibraryText(stringResource(Res.string.profile_edit), ParlorTheme.typography.labelMedium, colors.textOnAccent)
            }
        }
        ParlorDeleteButton(stringResource(Res.string.profile_clear), onClear)
    }
}

@Composable
private fun ActionPair(first: @Composable () -> Unit, second: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth / LocalDensity.current.fontScale < 248.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                first()
                second()
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                first()
                second()
            }
        }
    }
}

@Composable
private fun ProfileNameEditor(saved: String?, onSave: (String) -> Unit, onCancel: () -> Unit) {
    // Draft text remains in process memory until explicitly saved.
    var draft by remember(saved) { mutableStateOf(saved.orEmpty()) }
    val normalized = DisplayNamePolicy.normalizeDisplayName(draft)
    val canSave = normalized != saved && DisplayNamePolicy.isValidDisplayName(normalized)
    val colors = ParlorTheme.colors
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val fieldShape = RoundedCornerShape(12.dp)
    Box(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp).height(1.dp).background(colors.borderSubtle))
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        BasicTextField(
            value = draft,
            onValueChange = { draft = DisplayNamePolicy.sanitizeDisplayNameInput(it) },
            singleLine = true,
            textStyle = ParlorTheme.typography.bodyLarge.copy(color = colors.textPrimary),
            cursorBrush = SolidColor(colors.accentEmber),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Words,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(
                onDone = {
                    if (canSave) {
                        onSave(normalized)
                    } else {
                        focusManager.clearFocus()
                        keyboardController?.hide()
                    }
                },
            ),
            modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
            decorationBox = { input ->
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        text = stringResource(Res.string.profile_display_name),
                        style = ParlorTheme.typography.labelMedium,
                        color = colors.accentEmber,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(fieldShape)
                            .background(colors.surfaceInset)
                            .border(1.dp, colors.borderAccent.copy(alpha = 0.45f), fieldShape)
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(ParlorIcons.Edit, null, Modifier.size(16.dp), tint = colors.accentEmber)
                        Box(Modifier.weight(1f)) {
                            if (draft.isEmpty()) {
                                Text(
                                    text = stringResource(Res.string.profile_display_name),
                                    style = ParlorTheme.typography.bodyLarge,
                                    color = colors.textTertiary,
                                    modifier = Modifier.clearAndSetSemantics {},
                                )
                            }
                            input()
                        }
                    }
                }
            },
        )
        LibraryText(
            text = stringResource(Res.string.profile_name_help),
            style = ParlorTheme.typography.bodySmall,
            color = colors.textTertiary,
        )
    }
    val save = stringResource(Res.string.profile_save)
    ActionPair(
        first = {
            ProfilePillAction(
                label = save,
                enabled = canSave,
                primary = true,
                onClick = { onSave(normalized) },
            )
        },
        second = {
            if (saved != null) {
                ProfilePillAction(
                    label = stringResource(Res.string.profile_cancel),
                    enabled = true,
                    primary = false,
                    onClick = onCancel,
                )
            }
        },
    )
}

@Composable
private fun ProfilePillAction(
    label: String,
    enabled: Boolean,
    primary: Boolean,
    onClick: () -> Unit,
) {
    val colors = ParlorTheme.colors
    val container = when {
        primary && enabled -> colors.accentEmber
        primary -> colors.surfaceHigher
        else -> colors.transparent
    }
    val borderColor = when {
        primary && enabled -> colors.accentEmber
        primary -> colors.borderSubtle
        else -> colors.borderElevated
    }
    val textColor = when {
        primary && enabled -> colors.textOnAccent
        !enabled -> colors.textTertiary
        else -> colors.textPrimary
    }
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .libraryFocusOutline(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(container)
                .border(1.dp, borderColor, CircleShape)
                .padding(horizontal = 18.dp, vertical = 9.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(label, style = ParlorTheme.typography.labelLarge, color = textColor)
        }
    }
}

@Composable
internal fun ProfileGreeting(name: String, modifier: Modifier = Modifier) {
    val template = stringResource(Res.string.home_profile_greeting, GREETING_NAME_PLACEHOLDER)
    val colors = ParlorTheme.colors
    val greeting = buildAnnotatedString {
        append(template.substringBefore(GREETING_NAME_PLACEHOLDER))
        withStyle(SpanStyle(color = colors.accentEmber)) { append(name.asBidiArgument()) }
        append(template.substringAfter(GREETING_NAME_PLACEHOLDER, missingDelimiterValue = ""))
    }
    Text(
        text = greeting,
        style = ParlorTheme.typography.headingMedium.copy(
            fontSize = 17.sp,
            lineHeight = 21.sp,
            fontWeight = FontWeight.Bold,
        ),
        color = colors.textPrimary,
        modifier = modifier,
    )
}

internal const val IDENTITY_STACK_SCALE = 1.35f
private val ProfileFloatingDockClearance = 76.dp
private const val GREETING_NAME_PLACEHOLDER = "\uFFF0"

/** A public display label. The emblem is decorative and independent of room identity. */
@Composable
internal fun SeatIdentityCard(
    name: String,
    caption: String,
    modifier: Modifier = Modifier,
    emblemSize: Dp = 38.dp,
    trailing: @Composable () -> Unit = {},
) {
    val colors = ParlorTheme.colors
    ParlorCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = 12.dp,
        hero = emblemSize >= 48.dp,
    ) {
        val stacked = LocalDensity.current.fontScale >= IDENTITY_STACK_SCALE
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PlayerAvatar(name, Modifier.size(emblemSize))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val title = if (emblemSize >= 48.dp) ParlorTheme.typography.headingLarge else ParlorTheme.typography.labelLarge
                    LibraryText(name, title, colors.textPrimary)
                    if (!stacked) LibraryText(caption, ParlorTheme.typography.bodySmall, colors.textSecondary)
                }
                if (!stacked) trailing()
            }
            if (stacked) {
                LibraryText(caption, ParlorTheme.typography.bodySmall, colors.textSecondary)
                trailing()
            }
        }
    }
}
