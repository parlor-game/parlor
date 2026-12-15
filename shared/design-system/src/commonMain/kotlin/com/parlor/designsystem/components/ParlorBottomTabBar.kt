package com.parlor.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.designsystem.tokens.neonShell

/** A destination in the shell dock, with a localized label and accessible description. */
data class ParlorBottomTab(
    val label: String,
    val contentDescription: String,
    val icon: ImageVector,
    val hasBadge: Boolean = false,
)

@Composable
fun ParlorBottomTabBar(
    tabs: List<ParlorBottomTab>,
    selectedIndex: Int,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    floating: Boolean = true,
) {
    val colors = ParlorTheme.colors.neonShell
    val tabShape = RoundedCornerShape(22.dp)
    val dock = RoundedCornerShape(28.dp)
    val enlarged = LocalDensity.current.fontScale >= 1.5f
    val containerBackdrop = if (floating) Modifier else Modifier.background(colors.surfaceCanvas)
    val dockSurface = if (floating) colors.surfaceElevated.copy(alpha = FLOATING_DOCK_ALPHA) else colors.surfaceElevated
    val dockBorder = if (floating) colors.borderElevated.copy(alpha = FLOATING_BORDER_ALPHA) else colors.borderSubtle
    Column(
        modifier = modifier.fillMaxWidth().then(containerBackdrop)
            .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
            .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = DockMaxWidth)
                .fillMaxWidth()
                .shadow(if (floating) 10.dp else 6.dp, dock, ambientColor = colors.surfaceCanvas, spotColor = colors.surfaceCanvas)
                .clip(dock)
                .background(dockSurface, dock)
                .border(1.dp, dockBorder, dock)
                .selectableGroup()
                .padding(5.dp),
            horizontalArrangement = Arrangement.spacedBy(if (enlarged) 0.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEachIndexed { index, tab ->
                val selected = index == selectedIndex
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = ParlorTheme.spacing.xxl)
                        .clip(tabShape)
                        .background(if (selected) colors.accentEmber.copy(alpha = SELECTED_WASH_ALPHA) else colors.transparent)
                        .libraryFocusOutline(tabShape)
                        .selectable(
                            selected = selected,
                            role = Role.Tab,
                            onClick = { onTabSelected(index) },
                        )
                        .padding(vertical = 5.dp)
                        // Keep the localized name on the selectable node. The visible
                        // caption repeats it and would create a separate Android label node.
                        .clearAndSetSemantics {
                            contentDescription = tab.contentDescription
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                ) {
                    val contentColor = if (selected) colors.accentEmber else colors.textTertiary
                    Box {
                        Icon(tab.icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(20.dp))
                        if (tab.hasBadge) {
                            Box(
                                Modifier.align(Alignment.TopEnd).offset(x = 5.dp)
                                    .size(5.dp).background(colors.accentEmber, CircleShape),
                            )
                        }
                    }
                    Text(
                        text = tab.label,
                        style = ParlorTheme.typography.labelMedium.copy(
                            fontSize = if (enlarged) 10.sp else 11.sp,
                            lineHeight = if (enlarged) 14.sp else 13.sp,
                        ),
                        color = contentColor,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

private val DockMaxWidth = 480.dp
private const val SELECTED_WASH_ALPHA = 0.14f
private const val FLOATING_DOCK_ALPHA = 0.78f
private const val FLOATING_BORDER_ALPHA = 0.72f
