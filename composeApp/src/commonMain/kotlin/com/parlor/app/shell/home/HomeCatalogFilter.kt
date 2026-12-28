package com.parlor.app.shell.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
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
import com.parlor.app.shell.game.GameShellBinding
import com.parlor.app.shell.game.GameShellCapabilities
import com.parlor.designsystem.components.LibraryText
import com.parlor.designsystem.components.libraryFocusOutline
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.theme.ParlorTheme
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

@Composable
internal fun CatalogFilters(selected: HomeCatalogFilter, games: List<GameShellBinding>, onSelected: (HomeCatalogFilter) -> Unit) {
    val colors = ParlorTheme.colors
    val large = LocalDensity.current.fontScale >= 1.5f
    val shape = RoundedCornerShape(18.dp)
    val choices = listOf(HomeCatalogFilter.Local, HomeCatalogFilter.Nearby, HomeCatalogFilter.All)
    FlowRow(
        modifier = Modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        choices.forEach { filter ->
            val active = filter == selected
            val tint = if (active) colors.textOnAccent else colors.textPrimary
            val icon = when (filter) {
                HomeCatalogFilter.All -> ParlorIcons.Play
                HomeCatalogFilter.Local -> ParlorIcons.Phone
                HomeCatalogFilter.Nearby -> ParlorIcons.Wifi
            }
            val label = stringResource(when (filter) {
                HomeCatalogFilter.All -> Res.string.catalog_filter_all
                HomeCatalogFilter.Local -> Res.string.catalog_filter_local
                HomeCatalogFilter.Nearby -> Res.string.catalog_filter_nearby
            })
            Column(
                Modifier.then(if (large) Modifier else Modifier.weight(1f)).heightIn(min = 48.dp)
                    .clip(shape).background(if (active) colors.accentEmber else colors.surfaceElevated)
                    .libraryFocusOutline(shape).selectable(active, role = Role.RadioButton) { onSelected(filter) }
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!large) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
                        LibraryText(games.count { filter.accepts(it.capabilities) }.toString(),
                            ParlorTheme.typography.labelMedium, tint)
                    }
                }
                LibraryText(label, ParlorTheme.typography.labelMedium, tint)
            }
        }
    }
}
