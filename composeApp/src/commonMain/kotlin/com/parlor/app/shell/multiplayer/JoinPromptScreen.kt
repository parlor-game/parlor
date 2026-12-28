package com.parlor.app.shell.multiplayer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.parlor.app.resources.Res
import com.parlor.app.resources.join_cancel_description
import com.parlor.app.resources.join_change_seat
import com.parlor.app.resources.join_code_field
import com.parlor.app.resources.join_code_help
import com.parlor.app.resources.join_confirm
import com.parlor.app.resources.join_confirm_description
import com.parlor.app.resources.join_paste
import com.parlor.app.resources.join_paste_empty
import com.parlor.app.resources.join_pasted
import com.parlor.app.resources.join_seat_label
import com.parlor.app.resources.join_steps_approval
import com.parlor.app.resources.join_steps_network
import com.parlor.app.resources.join_title
import com.parlor.app.shell.profile.SeatIdentityCard
import com.parlor.designsystem.components.LibrarySurface
import com.parlor.designsystem.components.ParlorButton
import com.parlor.designsystem.components.ParlorCard
import com.parlor.designsystem.components.ParlorIconButton
import com.parlor.designsystem.components.ScreenHeader
import com.parlor.designsystem.components.StickyActionLayout
import com.parlor.designsystem.components.bringIntoViewOnFocus
import com.parlor.designsystem.components.parlorImePadding
import com.parlor.designsystem.components.parlorSafeContentPadding
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.networking.room.DiscoveredRoomSelection
import com.parlor.networking.room.RoomInputPolicy
import com.parlor.networking.transport.HostedGameProtocol
import com.parlor.networking.transport.RoomTransport
import org.jetbrains.compose.resources.stringResource

/**
 * Room-code entry shared by the shipping game-specific peer session flows.
 * [onConfirm] hands the validated code to the app shell, which starts the
 * authoritative join/resume and acknowledged-session-start workflow.
 */
@Composable
internal fun JoinPromptScreen(
    onConfirm: (code: String, room: DiscoveredRoomSelection?) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    gameTitle: String? = null,
    seatName: String? = null,
    onChangeName: (() -> Unit)? = null,
    transport: RoomTransport? = null,
    game: HostedGameProtocol? = null,
) {
    var code by remember { mutableStateOf("") }
    var selection by remember(game) { mutableStateOf<DiscoveredRoomSelection?>(null) }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    LibrarySurface(modifier.fillMaxSize(), litHeader = false) {
        StickyActionLayout(
            modifier = Modifier.fillMaxSize().parlorImePadding(),
            content = {
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .widthIn(max = RoomEntryMaxWidth)
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .parlorSafeContentPadding(ParlorTheme.spacing.m),
                    verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.m),
                ) {
                    ScreenHeader(
                        title = stringResource(Res.string.join_title),
                        eyebrow = gameTitle,
                        subtitle = stringResource(Res.string.join_steps_network),
                        onBack = onCancel,
                        compact = true,
                        backContentDescription = stringResource(Res.string.join_cancel_description),
                    )

                    ParlorCard(modifier = Modifier.fillMaxWidth(), hero = true, contentPadding = ParlorTheme.spacing.m) {
                        Column(verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s)) {
                            RoomCodeInput(
                                code = code,
                                onChange = { code = it },
                                keyboardActions = KeyboardActions(
                                    onDone = {
                                        focusManager.clearFocus()
                                        keyboardController?.hide()
                                    },
                                ),
                            )
                            Text(
                                text = stringResource(Res.string.join_code_help),
                                style = ParlorTheme.typography.bodySmall,
                                color = ParlorTheme.colors.textSecondary,
                            )
                            Text(
                                text = stringResource(Res.string.join_steps_approval),
                                style = ParlorTheme.typography.bodySmall,
                                color = ParlorTheme.colors.textSecondary,
                            )
                        }
                    }
                    if (seatName != null) {
                        SeatIdentityCard(seatName, stringResource(Res.string.join_seat_label)) {
                            if (onChangeName != null) {
                                TextButton(
                                    onClick = onChangeName,
                                    modifier = Modifier.heightIn(min = ParlorTheme.spacing.xxl),
                                    contentPadding = PaddingValues(
                                        horizontal = 0.dp,
                                        vertical = ParlorTheme.spacing.s,
                                    ),
                                ) {
                                    Text(
                                        stringResource(Res.string.join_change_seat),
                                        color = ParlorTheme.colors.accentEmber,
                                    )
                                }
                            }
                        }
                    }
                    if (transport?.capability?.supportsDiscovery == true && game != null) {
                        NearbyRoomsPanel(transport, game, selection) { selection = it }
                    }
                }
            },
            actions = {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    ParlorButton(
                        label = stringResource(Res.string.join_confirm),
                        contentDescription = stringResource(Res.string.join_confirm_description),
                        onClick = {
                            // An enabled callback can outlive the draft it was rendered for.
                            val currentCode = code
                            if (RoomInputPolicy.isValidRoomCode(currentCode)) {
                                focusManager.clearFocus()
                                keyboardController?.hide()
                                onConfirm(currentCode, selection)
                            }
                        },
                        modifier = Modifier.widthIn(max = RoomEntryMaxWidth).fillMaxWidth(),
                        enabled = RoomInputPolicy.isValidRoomCode(code),
                        illuminated = true,
                    )
                }
            },
        )
    }
}

@Composable
private fun RoomCodeInput(code: String, onChange: (String) -> Unit, keyboardActions: KeyboardActions) {
    val colors = ParlorTheme.colors
    val label = stringResource(Res.string.join_code_field)
    var focused by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            feedback ?: label, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            style = ParlorTheme.typography.labelMedium, color = colors.textSecondary,
        )
        PasteCodeButton { pasted, message ->
            if (pasted.isNotEmpty()) onChange(pasted)
            feedback = message
        }
    }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BasicTextField(
            value = TextFieldValue(code, TextRange(code.length)),
            onValueChange = {
                feedback = null
                onChange(RoomInputPolicy.normalizeRoomCode(it.text))
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).bringIntoViewOnFocus().onFocusChanged { focused = it.isFocused }
                .semantics { contentDescription = label },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters,
                keyboardType = KeyboardType.Ascii,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = keyboardActions,
            textStyle = ParlorTheme.typography.timerMedium.copy(
                textDirection = TextDirection.Ltr, fontFamily = FontFamily.Monospace, fontSize = 18.sp, lineHeight = 19.sp,
            ),
            decorationBox = { editor ->
                Box(contentAlignment = Alignment.Center) {
                    // Keep native editing, IME and one complete accessible text layout. Cells supply the visible glyphs.
                    Box(Modifier.fillMaxWidth().alpha(0f)) { editor() }
                    RoomCodeSlots(code, focused)
                }
            },
        )
    }
}

@Suppress("DEPRECATION") // The common clipboard text API also works on iOS.
@Composable
private fun PasteCodeButton(onPaste: (String, String) -> Unit) {
    val clipboard = LocalClipboardManager.current
    val success = stringResource(Res.string.join_pasted)
    val empty = stringResource(Res.string.join_paste_empty)
    ParlorIconButton(ParlorIcons.Paste, stringResource(Res.string.join_paste), onClick = {
        val pasted = RoomInputPolicy.normalizeRoomCode(clipboard.getText()?.text.orEmpty())
        onPaste(pasted, if (pasted.isEmpty()) empty else success)
    }, tint = ParlorTheme.colors.accentEmber)
}

@Composable
private fun RoomCodeSlots(code: String, focused: Boolean) {
    val colors = ParlorTheme.colors
    val shape = RoundedCornerShape(12.dp)
    val compactScale = LocalDensity.current.fontScale > ROOM_CODE_COMPACT_FONT_SCALE
    val glyphSize = if (compactScale) RoomCodeCompactGlyphSize else RoomCodeGlyphSize
    val glyphLineHeight = if (compactScale) RoomCodeCompactGlyphLineHeight else RoomCodeGlyphLineHeight
    Row(
        modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth().clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        repeat(RoomInputPolicy.ROOM_CODE_LENGTH) { index ->
            val active = focused && index == code.length.coerceAtMost(RoomInputPolicy.ROOM_CODE_LENGTH - 1)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = RoomCodeSlotMinHeight)
                    .background(if (active) colors.surfaceHero else colors.surfaceInset, shape)
                    .border(
                        width = if (active) 2.dp else 1.dp,
                        color = if (active) colors.accentEmber else colors.borderElevated,
                        shape = shape,
                    )
                    .padding(vertical = RoomCodeSlotVerticalPadding),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = code.getOrNull(index)?.toString().orEmpty(),
                    color = colors.textPrimary,
                    maxLines = 1,
                    softWrap = false,
                    style = ParlorTheme.typography.timerMedium.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = glyphSize,
                        lineHeight = glyphLineHeight,
                    ),
                )
            }
        }
    }
}

private const val ROOM_CODE_COMPACT_FONT_SCALE = 1.25f
private val RoomCodeSlotMinHeight = 48.dp
private val RoomCodeSlotVerticalPadding = 4.dp
private val RoomCodeGlyphSize = 18.sp
private val RoomCodeCompactGlyphSize = 16.sp
private val RoomCodeGlyphLineHeight = 24.sp
private val RoomCodeCompactGlyphLineHeight = 22.sp
