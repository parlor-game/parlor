package com.parlor.app.shell.playmode

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.parlor.app.resources.Res
import com.parlor.app.resources.playmode_passandplay_body
import com.parlor.app.resources.playmode_passandplay_choose_description
import com.parlor.app.resources.playmode_passandplay_title
import com.parlor.app.resources.playmode_solo_body
import com.parlor.app.resources.playmode_solo_choose_description
import com.parlor.app.resources.playmode_solo_title
import com.parlor.app.resources.profile_saved_seat
import com.parlor.app.resources.setup_back_description
import com.parlor.app.resources.setup_each_device_label
import com.parlor.app.resources.setup_eyebrow
import com.parlor.app.resources.setup_host_body
import com.parlor.app.resources.setup_host_choose_description
import com.parlor.app.resources.setup_host_title
import com.parlor.app.resources.setup_join_body
import com.parlor.app.resources.setup_join_choose_description
import com.parlor.app.resources.setup_join_title
import com.parlor.app.resources.setup_lan_join_steps
import com.parlor.app.resources.setup_lan_note
import com.parlor.app.resources.setup_one_device_label
import com.parlor.app.resources.setup_solo_requires_exact
import com.parlor.app.resources.setup_solo_requires_range
import com.parlor.app.resources.setup_solo_unavailable_description_format
import com.parlor.app.resources.setup_solo_unavailable_title
import com.parlor.app.shell.game.GameCatalogPresentation
import com.parlor.app.shell.game.GameEntryMode
import com.parlor.app.shell.game.GameShellCapabilities
import com.parlor.app.shell.home.CatalogBadge
import com.parlor.app.shell.home.catalogModeLabel
import com.parlor.app.shell.home.playerRangeLabel
import com.parlor.app.shell.profile.LocalPreferredDisplayName
import com.parlor.app.shell.profile.SeatIdentityCard
import com.parlor.designsystem.components.CatalogCover
import com.parlor.designsystem.components.LibrarySurface
import com.parlor.designsystem.components.LibraryText
import com.parlor.designsystem.components.ParlorCard
import com.parlor.designsystem.components.ParlorIconButton
import com.parlor.designsystem.components.libraryFocusOutline
import com.parlor.designsystem.components.parlorSafeContentPadding
import com.parlor.designsystem.components.printedSurface
import com.parlor.designsystem.components.stockWash
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.session.PlayMode
import org.jetbrains.compose.resources.stringResource

internal data class PlayModePickerAvailability(
    val solo: Boolean,
    val passAndPlay: Boolean,
    val host: Boolean,
    val join: Boolean,
)

internal data class PlayModePickerModel(
    val availability: PlayModePickerAvailability,
    val supportedPlayerCounts: IntRange,
) {
    init {
        require(!supportedPlayerCounts.isEmpty()) {
            "Play-mode player bounds must not be empty"
        }
    }
}

internal fun GameShellCapabilities.toPlayModePickerAvailability() = PlayModePickerAvailability(
    solo = supports(GameEntryMode.Solo),
    passAndPlay = supports(GameEntryMode.PassAndPlay),
    host = supports(GameEntryMode.Host),
    join = supports(GameEntryMode.Join),
)

internal fun GameShellCapabilities.toPlayModePickerModel(
    supportedPlayerCounts: IntRange,
) = PlayModePickerModel(
    availability = toPlayModePickerAvailability(),
    supportedPlayerCounts = supportedPlayerCounts,
)

/** Registry-driven topology picker; presentation never invents a new play mode. */
@Composable
internal fun PlayModePickerScreen(
    onModeSelected: (PlayMode) -> Unit,
    onHost: () -> Unit,
    onJoin: () -> Unit,
    onBack: () -> Unit,
    presentation: GameCatalogPresentation,
    modifier: Modifier = Modifier,
    capabilities: GameShellCapabilities,
    supportedPlayerCounts: IntRange,
) {
    val model = capabilities.toPlayModePickerModel(supportedPlayerCounts)
    val availability = model.availability
    LibrarySurface(modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.widthIn(max = PickerWidth).fillMaxSize()
                .verticalScroll(rememberScrollState())
                .parlorSafeContentPadding(ParlorTheme.spacing.m),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SelectedGameHeader(presentation, model, onBack)
            val savedName = LocalPreferredDisplayName.current
            if (savedName != null && (availability.host || availability.join)) {
                SeatIdentityCard(savedName, stringResource(Res.string.profile_saved_seat))
            }
            if (availability.solo || availability.passAndPlay) {
                LocalPlayOptions(model, onModeSelected)
            }
            if (availability.host || availability.join) {
                NearbyPlayOptions(availability, onHost, onJoin)
            }
        }
    }
}

@Composable
private fun SelectedGameHeader(presentation: GameCatalogPresentation, model: PlayModePickerModel, onBack: () -> Unit) {
    val players = model.supportedPlayerCounts
    val availability = model.availability
    val coverShape = RoundedCornerShape(18.dp)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.m)) {
        ParlorIconButton(
            icon = ParlorIcons.Back,
            contentDescription = stringResource(Res.string.setup_back_description),
            onClick = onBack,
            modifier = Modifier.libraryFocusOutline(RoundedCornerShape(ParlorTheme.radii.pill)),
        )
        LibraryText(
            text = stringResource(Res.string.setup_eyebrow),
            style = ParlorTheme.typography.labelSmall,
            color = ParlorTheme.colors.textSecondary,
            modifier = Modifier.weight(1f),
        )
        if (LocalDensity.current.fontScale < PICKER_LARGE_TYPE) CatalogBadge(playerRangeLabel(players))
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val largeText = LocalDensity.current.fontScale >= PICKER_LARGE_TYPE
        val caption: @Composable () -> Unit = {
            Column(verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.xs)) {
                LibraryText(
                    text = presentation.title,
                    modifier = Modifier.semantics { heading() },
                    style = ParlorTheme.typography.headingLarge.copy(fontSize = 24.sp, lineHeight = 29.sp),
                    color = ParlorTheme.colors.coverScreenTextPrimary,
                )
                if (largeText) {
                    LibraryText(playerRangeLabel(players), ParlorTheme.typography.bodyMedium,
                        ParlorTheme.colors.coverScreenTextPrimary)
                }
            }
        }
        if (largeText && maxWidth < NarrowPickerWidth) {
            Column(
                Modifier.fillMaxWidth().clip(coverShape).printedSurface(presentation.artwork.pigment)
                    .padding(ParlorTheme.spacing.m),
                verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
            ) {
                CatalogCover(presentation.artwork, Modifier.size(ParlorTheme.spacing.xxxl).clip(coverShape))
                caption()
            }
        } else {
            ParlorCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp, contentPadding = 0.dp) {
                Row(Modifier.fillMaxWidth().printedSurface(presentation.artwork.pigment).padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.m),
                ) {
                    CatalogCover(
                        presentation.artwork,
                        Modifier.size(82.dp).shadow(5.dp, coverShape).clip(coverShape)
                            .border(1.dp, ParlorTheme.colors.coverScreenTextPrimary.copy(alpha = PRINT_EDGE), coverShape),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        caption()
                        if (!largeText) {
                            LibraryText(
                                text = presentation.tagline,
                                style = ParlorTheme.typography.bodySmall,
                                color = ParlorTheme.colors.coverScreenTextPrimary,
                                preferredLines = 2,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                CatalogBadge(presentation.genre ?: playerRangeLabel(players))
                                val mode = catalogModeLabel(
                                    local = availability.solo || availability.passAndPlay,
                                    nearby = availability.host || availability.join,
                                )
                                CatalogBadge(mode)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NearbyPlayOptions(availability: PlayModePickerAvailability, onHost: () -> Unit, onJoin: () -> Unit) {
    TopologyHeading(stringResource(Res.string.setup_each_device_label))
    Box(
        Modifier.fillMaxWidth().background(ParlorTheme.colors.surfaceInset, RoundedCornerShape(ParlorTheme.radii.subtle))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
        ) {
            ModeGlyph(SetupIcon.Host, Modifier.size(ParlorTheme.spacing.l))
            LibraryText(
                text = stringResource(Res.string.setup_lan_note),
                style = ParlorTheme.typography.bodySmall,
                color = ParlorTheme.colors.textSecondary,
            )
        }
    }
    if (availability.host) {
        SetupOptionCard(
            icon = SetupIcon.Host,
            title = stringResource(Res.string.setup_host_title),
            body = stringResource(Res.string.setup_host_body),
            contentDescription = stringResource(Res.string.setup_host_choose_description),
            onClick = onHost,
        )
    }
    if (availability.join) {
        SetupOptionCard(
            icon = SetupIcon.Join,
            title = stringResource(Res.string.setup_join_title),
            body = stringResource(Res.string.setup_join_body),
            contentDescription = stringResource(Res.string.setup_join_choose_description),
            onClick = onJoin,
        )
        LibraryText(
            text = stringResource(Res.string.setup_lan_join_steps),
            modifier = Modifier.fillMaxWidth(),
            style = ParlorTheme.typography.bodySmall,
            color = ParlorTheme.colors.textSecondary,
            textAlign = TextAlign.Center,
            preferredLines = 2,
        )
    }
}

@Composable
private fun LocalPlayOptions(model: PlayModePickerModel, onModeSelected: (PlayMode) -> Unit) {
    val availability = model.availability
    val inlineHint = !availability.solo && LocalDensity.current.fontScale < PICKER_LARGE_TYPE
    TopologyHeading(stringResource(Res.string.setup_one_device_label)) {
        if (inlineHint) SoloUnavailable(model.supportedPlayerCounts)
    }
    if (availability.solo) {
        SetupOptionCard(
            icon = SetupIcon.Solo,
            title = stringResource(Res.string.playmode_solo_title),
            body = stringResource(Res.string.playmode_solo_body),
            contentDescription = stringResource(Res.string.playmode_solo_choose_description),
            onClick = { onModeSelected(PlayMode.Solo) },
        )
    }
    if (availability.passAndPlay) {
        SetupOptionCard(
            icon = SetupIcon.PassAndPlay,
            title = stringResource(Res.string.playmode_passandplay_title),
            body = stringResource(Res.string.playmode_passandplay_body),
            contentDescription = stringResource(Res.string.playmode_passandplay_choose_description),
            onClick = { onModeSelected(PlayMode.PassAndPlay) },
        )
    }
    if (!availability.solo && !inlineHint) SoloUnavailable(model.supportedPlayerCounts)
}

@Composable
private fun SoloUnavailable(players: IntRange) {
    val explanation = stringResource(Res.string.setup_solo_unavailable_description_format, soloRequirement(players))
    LibraryText(
        text = stringResource(Res.string.setup_solo_unavailable_title),
        modifier = Modifier.semantics {
            disabled()
            contentDescription = explanation
        },
        style = ParlorTheme.typography.labelSmall,
        color = ParlorTheme.colors.textSecondary,
    )
}

@Composable
private fun TopologyHeading(text: String, trailing: @Composable () -> Unit = {}) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LibraryText(
            text = text,
            modifier = Modifier.weight(1f).semantics { heading() },
            style = ParlorTheme.typography.labelSmall,
            color = ParlorTheme.colors.accentEmber,
        )
        trailing()
    }
}

@Composable
private fun SetupOptionCard(
    icon: SetupIcon,
    title: String,
    body: String,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val colors = ParlorTheme.colors
    val emphasized = icon == SetupIcon.PassAndPlay
    val shape = RoundedCornerShape(ParlorTheme.radii.card)
    ParlorCard(
        modifier = Modifier.fillMaxWidth().clip(shape).libraryFocusOutline(shape)
            .semantics { this.contentDescription = contentDescription }
            .clickable(role = Role.Button, onClick = onClick),
        cornerRadius = 17.dp,
        bordered = !emphasized,
        contentPadding = 0.dp,
    ) {
        val cardContent = if (emphasized) {
            Modifier.background(colors.surfaceElevated).stockWash(colors.accentEmber)
                .border(1.dp, colors.borderAccent, shape)
        } else {
            Modifier
        }
        Box(cardContent.fillMaxWidth().padding(horizontal = 14.dp, vertical = 16.dp)) {
            val label: @Composable () -> Unit = {
                LibraryText(
                    title,
                    style = ParlorTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = ParlorTheme.colors.textPrimary,
                )
            }
            val caption: @Composable () -> Unit = {
                LibraryText(body, style = ParlorTheme.typography.bodySmall, color = ParlorTheme.colors.textSecondary, preferredLines = 2)
            }
            if (LocalDensity.current.fontScale >= PICKER_LARGE_TYPE) {
                Column(verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ModeGlyph(icon, Modifier.size(ParlorTheme.spacing.xl))
                        label()
                    }
                    caption()
                }
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ModeGlyph(icon, Modifier.size(46.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        label()
                        caption()
                    }
                    Icon(
                        ParlorIcons.ChevronNext,
                        contentDescription = null,
                        tint = colors.accentEmber,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ModeGlyph(icon: SetupIcon, modifier: Modifier) {
    val emphasized = icon == SetupIcon.PassAndPlay
    val colors = ParlorTheme.colors
    val iconColor = if (emphasized) colors.textOnAccent else colors.accentEmber
    val shape = RoundedCornerShape(13.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .then(
                if (emphasized) Modifier.background(colors.accentEmber)
                else Modifier.background(colors.accentEmber.copy(alpha = GLYPH_TINT)).border(1.dp, colors.borderGlow, shape),
            )
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(ParlorTheme.iconSize.l)) {
            val stroke = Stroke(width = size.minDimension * ICON_STROKE_RATIO)
            when (icon) {
                SetupIcon.Solo -> drawSoloGlyph(iconColor, stroke)
                SetupIcon.PassAndPlay -> drawPassAndPlayGlyph(iconColor, stroke)
                SetupIcon.Host -> drawHostGlyph(iconColor, stroke)
                SetupIcon.Join -> drawJoinGlyph(iconColor, stroke)
            }
        }
    }
}

private fun DrawScope.drawSoloGlyph(color: Color, stroke: Stroke) {
    drawRoundRect(
        color = color,
        topLeft = Offset(size.width * SOLO_PHONE_LEFT, size.height * PHONE_TOP),
        size = Size(size.width * SOLO_PHONE_WIDTH, size.height * PHONE_HEIGHT),
        cornerRadius = CornerRadius(size.width * PHONE_CORNER_RADIUS),
        style = stroke,
    )
    drawCircle(color, radius = size.width * PHONE_HOME_RADIUS)
}

private fun DrawScope.drawPassAndPlayGlyph(color: Color, stroke: Stroke) {
    drawRoundRect(
        color = color,
        topLeft = Offset(size.width * PASS_PHONE_LEFT, size.height * PHONE_TOP),
        size = Size(size.width * PASS_PHONE_WIDTH, size.height * PHONE_HEIGHT),
        cornerRadius = CornerRadius(size.width * PHONE_CORNER_RADIUS),
        style = stroke,
    )
    drawCircle(
        color = color,
        radius = size.width * PRIMARY_PERSON_RADIUS,
        center = Offset(size.width * PRIMARY_PERSON_X, size.height * PRIMARY_PERSON_Y),
    )
    drawCircle(
        color = color,
        radius = size.width * SECONDARY_PERSON_RADIUS,
        center = Offset(size.width * SECONDARY_PERSON_X, size.height * SECONDARY_PERSON_Y),
    )
}

private fun DrawScope.drawHostGlyph(color: Color, stroke: Stroke) {
    drawCircle(
        color = color,
        radius = size.width * HOST_NODE_RADIUS,
        center = Offset(size.width * HOST_NODE_X, size.height * HOST_NODE_Y),
    )
    drawArc(
        color = color,
        startAngle = HOST_ARC_START_ANGLE,
        sweepAngle = HOST_ARC_SWEEP_ANGLE,
        useCenter = false,
        topLeft = Offset(size.width * HOST_INNER_ARC_LEFT, size.height * HOST_INNER_ARC_TOP),
        size = Size(size.width * HOST_INNER_ARC_WIDTH, size.height * HOST_INNER_ARC_HEIGHT),
        style = stroke,
    )
    drawArc(
        color = color,
        startAngle = HOST_ARC_START_ANGLE,
        sweepAngle = HOST_ARC_SWEEP_ANGLE,
        useCenter = false,
        topLeft = Offset(size.width * HOST_OUTER_ARC_LEFT, size.height * HOST_OUTER_ARC_TOP),
        size = Size(size.width * HOST_OUTER_ARC_WIDTH, size.height * HOST_OUTER_ARC_HEIGHT),
        style = stroke,
    )
}

private fun DrawScope.drawJoinGlyph(color: Color, stroke: Stroke) {
    drawRoundRect(
        color = color,
        topLeft = Offset(size.width * JOIN_LARGE_DEVICE_LEFT, size.height * JOIN_LARGE_DEVICE_TOP),
        size = Size(size.width * JOIN_LARGE_DEVICE_WIDTH, size.height * JOIN_LARGE_DEVICE_HEIGHT),
        cornerRadius = CornerRadius(size.width * JOIN_LARGE_DEVICE_CORNER_RADIUS),
        style = stroke,
    )
    drawRoundRect(
        color = color,
        topLeft = Offset(size.width * JOIN_SMALL_DEVICE_LEFT, size.height * JOIN_SMALL_DEVICE_TOP),
        size = Size(size.width * JOIN_SMALL_DEVICE_WIDTH, size.height * JOIN_SMALL_DEVICE_HEIGHT),
        cornerRadius = CornerRadius(size.width * JOIN_SMALL_DEVICE_CORNER_RADIUS),
        style = stroke,
    )
}

@Composable
private fun soloRequirement(playerCounts: IntRange): String =
    if (playerCounts.first == playerCounts.last) {
        stringResource(
            Res.string.setup_solo_requires_exact,
            playerCounts.first,
        )
    } else {
        stringResource(
            Res.string.setup_solo_requires_range,
            playerCounts.first,
            playerCounts.last,
        )
    }

private const val PRINT_EDGE = 0.42f
private const val GLYPH_TINT = 0.10f
private const val PICKER_LARGE_TYPE = 1.5f
private val NarrowPickerWidth = 420.dp
private val PickerWidth = 560.dp

private const val ICON_STROKE_RATIO = 0.07f
private const val PHONE_TOP = 0.08f
private const val PHONE_HEIGHT = 0.84f
private const val PHONE_CORNER_RADIUS = 0.10f
private const val PHONE_HOME_RADIUS = 0.05f
private const val SOLO_PHONE_LEFT = 0.22f
private const val SOLO_PHONE_WIDTH = 0.56f
private const val PASS_PHONE_LEFT = 0.30f
private const val PASS_PHONE_WIDTH = 0.48f
private const val PRIMARY_PERSON_RADIUS = 0.10f
private const val PRIMARY_PERSON_X = 0.23f
private const val PRIMARY_PERSON_Y = 0.42f
private const val SECONDARY_PERSON_RADIUS = 0.08f
private const val SECONDARY_PERSON_X = 0.18f
private const val SECONDARY_PERSON_Y = 0.66f
private const val HOST_NODE_RADIUS = 0.07f
private const val HOST_NODE_X = 0.50f
private const val HOST_NODE_Y = 0.76f
private const val HOST_ARC_START_ANGLE = 220f
private const val HOST_ARC_SWEEP_ANGLE = 100f
private const val HOST_INNER_ARC_LEFT = 0.28f
private const val HOST_INNER_ARC_TOP = 0.44f
private const val HOST_INNER_ARC_WIDTH = 0.44f
private const val HOST_INNER_ARC_HEIGHT = 0.34f
private const val HOST_OUTER_ARC_LEFT = 0.12f
private const val HOST_OUTER_ARC_TOP = 0.18f
private const val HOST_OUTER_ARC_WIDTH = 0.76f
private const val HOST_OUTER_ARC_HEIGHT = 0.60f
private const val JOIN_LARGE_DEVICE_LEFT = 0.08f
private const val JOIN_LARGE_DEVICE_TOP = 0.18f
private const val JOIN_LARGE_DEVICE_WIDTH = 0.52f
private const val JOIN_LARGE_DEVICE_HEIGHT = 0.68f
private const val JOIN_LARGE_DEVICE_CORNER_RADIUS = 0.09f
private const val JOIN_SMALL_DEVICE_LEFT = 0.62f
private const val JOIN_SMALL_DEVICE_TOP = 0.30f
private const val JOIN_SMALL_DEVICE_WIDTH = 0.30f
private const val JOIN_SMALL_DEVICE_HEIGHT = 0.48f
private const val JOIN_SMALL_DEVICE_CORNER_RADIUS = 0.07f

private enum class SetupIcon { Solo, PassAndPlay, Host, Join }
