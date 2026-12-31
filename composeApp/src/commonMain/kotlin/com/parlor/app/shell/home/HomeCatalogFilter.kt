package com.parlor.app.shell.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.parlor.app.resources.Res
import com.parlor.app.resources.catalog_filter_all
import com.parlor.app.resources.catalog_filter_local
import com.parlor.app.resources.catalog_filter_nearby
import com.parlor.app.shell.game.GameEntryMode
import com.parlor.app.shell.game.GameShellCapabilities
import com.parlor.designsystem.components.ParlorActionLabel
import com.parlor.designsystem.components.libraryFocusOutline
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.designsystem.tokens.actionFill
import com.parlor.designsystem.tokens.actionInk
import org.jetbrains.compose.resources.stringResource

internal enum class HomeCatalogFilter { All, Local, Nearby }

internal fun GameShellCapabilities.supportsLocalPlay(): Boolean =
    supports(GameEntryMode.Solo) || supports(GameEntryMode.PassAndPlay)

internal fun GameShellCapabilities.supportsNearbyPlay(): Boolean =
    supports(GameEntryMode.Host) || supports(GameEntryMode.Join)

internal fun HomeCatalogFilter.accepts(capabilities: GameShellCapabilities): Boolean = when (this) {
    HomeCatalogFilter.All -> true
    HomeCatalogFilter.Local -> capabilities.supportsLocalPlay()
    HomeCatalogFilter.Nearby -> capabilities.supportsNearbyPlay()
}

private const val LARGE_FILTER_FONT_SCALE = 1.5f

@Composable
internal fun CatalogFilters(selected: HomeCatalogFilter, onSelected: (HomeCatalogFilter) -> Unit) {
    val colors = ParlorTheme.colors
    val large = LocalDensity.current.fontScale >= LARGE_FILTER_FONT_SCALE
    val shape = RoundedCornerShape(14.dp)
    val choices = HomeCatalogFilter.entries
    FlowRow(
        modifier = Modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        choices.forEach { filter ->
            val active = filter == selected
            val tint = if (active) colors.actionInk else colors.textSecondary
            val label = stringResource(when (filter) {
                HomeCatalogFilter.All -> Res.string.catalog_filter_all
                HomeCatalogFilter.Local -> Res.string.catalog_filter_local
                HomeCatalogFilter.Nearby -> Res.string.catalog_filter_nearby
            })
            Box(
                Modifier.then(if (large) Modifier else Modifier.weight(1f)).heightIn(min = 48.dp)
                    .clip(shape).background(if (active) colors.actionFill else colors.surfaceElevated)
                    .border(1.dp, if (active) colors.accentEmber else colors.transparent, shape)
                    .libraryFocusOutline(shape).selectable(active, role = Role.RadioButton) { onSelected(filter) }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                ParlorActionLabel(label, tint, ParlorTheme.typography.labelMedium)
            }
        }
    }
}
