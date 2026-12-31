package com.parlor.app.shell.playmode

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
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
import com.parlor.app.resources.setup_host_body
import com.parlor.app.resources.setup_host_choose_description
import com.parlor.app.resources.setup_host_title
import com.parlor.app.resources.setup_join_body
import com.parlor.app.resources.setup_join_choose_description
import com.parlor.app.resources.setup_join_title
import com.parlor.app.resources.setup_lan_note
import com.parlor.app.resources.setup_one_device_label
import com.parlor.app.resources.setup_solo_requires_exact
import com.parlor.app.resources.setup_solo_requires_range
import com.parlor.app.resources.setup_solo_unavailable_description_format
import com.parlor.app.resources.setup_solo_unavailable_title
import com.parlor.app.shell.game.GameCatalogPresentation
import com.parlor.app.shell.game.GameEntryMode
import com.parlor.app.shell.game.GameShellCapabilities
import com.parlor.app.shell.home.playerRangeLabel
import com.parlor.app.shell.profile.LocalPreferredDisplayName
import com.parlor.app.shell.profile.SeatIdentityCard
import com.parlor.designsystem.components.AdaptiveCardGrid
import com.parlor.designsystem.components.CatalogBanner
import com.parlor.designsystem.components.LibrarySurface
import com.parlor.designsystem.components.LibraryText
import com.parlor.designsystem.components.ParlorButton
import com.parlor.designsystem.components.ParlorIconButton
import com.parlor.designsystem.components.ParlorIconButtonVariant
import com.parlor.designsystem.components.parlorSafeContentPadding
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
                .parlorSafeContentPadding(
                    horizontal = ParlorTheme.spacing.m,
                    top = ParlorTheme.spacing.m,
                    bottom = ParlorTheme.spacing.xl,
                ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SelectedGameHeader(presentation, model, onBack)
            if (availability.solo || availability.passAndPlay) {
                LocalPlayOptions(model, onModeSelected)
            }
            if (availability.host || availability.join) {
                NearbyPlayOptions(
                    availability = availability,
                    onHost = onHost,
                    onJoin = onJoin,
                )
                LocalPreferredDisplayName.current?.let { SeatIdentityCard(it, stringResource(Res.string.profile_saved_seat)) }
            }
        }
    }
}

@Composable
private fun SelectedGameHeader(presentation: GameCatalogPresentation, model: PlayModePickerModel, onBack: () -> Unit) {
    val players = model.supportedPlayerCounts
    val colors = ParlorTheme.colors
    CatalogBanner(
        presentation.artwork,
        Modifier.clip(RoundedCornerShape(HeroBannerCornerRadius)),
        minHeight = HeroBannerMinHeight,
    ) { ink ->
        Column(Modifier.padding(bottom = ParlorTheme.spacing.m)) {
            ParlorIconButton(
                icon = ParlorIcons.Back,
                contentDescription = stringResource(Res.string.setup_back_description),
                onClick = onBack,
                modifier = Modifier.padding(start = ParlorTheme.spacing.s, top = ParlorTheme.spacing.s),
                variant = ParlorIconButtonVariant.Ghost,
                tint = ink,
            )
            Spacer(Modifier.height(HeroBackTitleSpacing))
            Column(
                Modifier.padding(start = ParlorTheme.spacing.m, end = ParlorTheme.spacing.s),
                verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.xs),
            ) {
                LibraryText(presentation.title, ParlorTheme.typography.headingLarge, ink,
                    Modifier.semantics { heading() })
                LibraryText(playerRangeLabel(players), ParlorTheme.typography.labelMedium, ink)
            }
        }
    }
    LibraryText(presentation.tagline, ParlorTheme.typography.bodyMedium, colors.textSecondary, preferredLines = 2)
}

@Composable
private fun NearbyPlayOptions(
    availability: PlayModePickerAvailability,
    onHost: () -> Unit,
    onJoin: () -> Unit,
) {
    TopologyHeading(
        text = stringResource(Res.string.setup_each_device_label),
    )
    val options = buildList {
        if (availability.host) add(SetupIcon.Host)
        if (availability.join) add(SetupIcon.Join)
    }
    AdaptiveCardGrid(options, columns = options.size) { icon ->
        val host = icon == SetupIcon.Host
        val description = stringResource(
            if (host) Res.string.setup_host_choose_description else Res.string.setup_join_choose_description,
        )
        val colors = ParlorTheme.colors
        val action = if (host) onHost else onJoin
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.surfaceElevated)
                .semantics {
                    contentDescription = description
                    onClick { action(); true }
                }
                .clickable(role = Role.Button, onClick = action)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(if (host) ParlorIcons.Wifi else ParlorIcons.Phone, null, tint = colors.accentEmber,
                modifier = Modifier.size(24.dp))
            LibraryText(stringResource(if (host) Res.string.setup_host_title else Res.string.setup_join_title),
                ParlorTheme.typography.labelLarge, colors.textPrimary)
            LibraryText(stringResource(if (host) Res.string.setup_host_body else Res.string.setup_join_body),
                ParlorTheme.typography.bodySmall, colors.textSecondary, preferredLines = 2)
        }
    }
    LibraryText(stringResource(Res.string.setup_lan_note), ParlorTheme.typography.labelMedium, ParlorTheme.colors.textPrimary)

}

@Composable
private fun LocalPlayOptions(model: PlayModePickerModel, onModeSelected: (PlayMode) -> Unit) {
    val availability = model.availability
    val inlineHint = !availability.solo && LocalDensity.current.fontScale < PICKER_LARGE_TYPE
    TopologyHeading(stringResource(Res.string.setup_one_device_label)) {
        if (inlineHint) SoloUnavailable(model.supportedPlayerCounts)
    }
    if (!availability.solo && !inlineHint) SoloUnavailable(model.supportedPlayerCounts)
    if (availability.solo) {
        SetupOptionCard(
            title = stringResource(Res.string.playmode_solo_title),
            body = stringResource(Res.string.playmode_solo_body),
            contentDescription = stringResource(Res.string.playmode_solo_choose_description),
            onClick = { onModeSelected(PlayMode.Solo) },
        )
    }
    if (availability.passAndPlay) {
        SetupOptionCard(
            title = stringResource(Res.string.playmode_passandplay_title),
            body = stringResource(Res.string.playmode_passandplay_body),
            contentDescription = stringResource(Res.string.playmode_passandplay_choose_description),
            onClick = { onModeSelected(PlayMode.PassAndPlay) },
        )
    }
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
        style = ParlorTheme.typography.bodySmall,
        color = ParlorTheme.colors.textTertiary,
    )
}

@Composable
private fun TopologyHeading(
    text: String,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LibraryText(
            text = text,
            modifier = Modifier.weight(1f).semantics { heading() },
            style = ParlorTheme.typography.headingMedium,
            color = ParlorTheme.colors.textPrimary,
        )
        trailing()
    }
}

@Composable
private fun SetupOptionCard(
    title: String,
    body: String,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val colors = ParlorTheme.colors
    ParlorButton(title, onClick, contentDescription, Modifier.fillMaxWidth(), icon = ParlorIcons.Play)
    LibraryText(body, ParlorTheme.typography.bodySmall, colors.textSecondary)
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

private const val PICKER_LARGE_TYPE = 1.5f
private val PickerWidth = 560.dp
private val HeroBannerCornerRadius = 24.dp
private val HeroBannerMinHeight = 176.dp
private val HeroBackTitleSpacing = 14.dp

private enum class SetupIcon { Host, Join }
