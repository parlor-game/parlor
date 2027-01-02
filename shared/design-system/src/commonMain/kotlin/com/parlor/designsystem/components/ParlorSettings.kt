package com.parlor.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.designsystem.tokens.actionFill
import com.parlor.designsystem.tokens.actionInk
import io.github.nativra.ui.ExperimentalNativraUiApi
import io.github.nativra.ui.tabs.AdaptiveTabItem
import io.github.nativra.ui.tabs.AdaptiveTabRow

@Composable
fun ParlorSettingSection(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    ParlorCard(modifier.fillMaxWidth(), contentPadding = 0.dp) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            EyebrowLabel(title, Modifier.semantics { heading() })
            SectionDivider()
            content()
        }
    }
}

/** Keep related round settings in one panel. Reflow translated choices at large text sizes. */
@Composable
fun ParlorRoundOptions(
    title: String,
    options: List<String>,
    selectedIndex: Int,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
) {
    ParlorSettingDivider()
    EyebrowLabel(title, Modifier.semantics { heading() })
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth / LocalDensity.current.fontScale < 300.dp) {
            ParlorOptionChipRow(options, selectedIndex, onSelect, enabled = enabled)
        } else {
            ParlorNumberSegments(options, selectedIndex, enabled, onSelect)
        }
    }
}

/** An inset rule between rows inside [ParlorSettingSection]. */
@Composable
fun ParlorSettingDivider() {
    SectionDivider(Modifier.padding(start = 8.dp))
}

@Composable
fun ParlorOptionChipRow(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    optionEnabled: (Int) -> Boolean = { true },
) {
    val colors = ParlorTheme.colors
    FlowRow(
        modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        options.forEachIndexed { index, label ->
            val available = enabled && optionEnabled(index)
            val selected = index == selectedIndex
            Row(
                Modifier.libraryFocusOutline(OptionChipShape, verticalInset = 6.dp)
                    .selectable(selected = selected, enabled = available, role = Role.RadioButton) { onSelect(index) }
                    .padding(vertical = 6.dp)
                    .background(if (selected) colors.accentEmber.copy(alpha = 0.13f) else colors.surfaceInset, OptionChipShape)
                    .border(1.dp, if (selected) colors.accentEmber else colors.borderSubtle, OptionChipShape)
                    .heightIn(min = 36.dp).widthIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                if (selected) Icon(ParlorIcons.Check, null, Modifier.size(14.dp), tint = colors.accentEmber)
                Text(label, style = ParlorTheme.typography.labelMedium, color = if (available) colors.textPrimary else colors.textTertiary)
            }
        }
    }
}

@Composable
fun ParlorStepperRow(
    label: String,
    value: Int,
    range: IntRange,
    onChange: (Int) -> Unit,
    decreaseDescription: String,
    increaseDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueLabel: String = value.toString(),
) {
    val colors = ParlorTheme.colors
    FlowRow(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(label, Modifier.align(Alignment.CenterVertically), color = colors.textPrimary, style = ParlorTheme.typography.labelLarge)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            CompactStepperButton(ParlorIcons.Remove, decreaseDescription, enabled && value > range.first) { onChange(value - 1) }
            Text(
                text = valueLabel,
                modifier = Modifier.widthIn(min = 24.dp).semantics {
                    liveRegion = LiveRegionMode.Polite
                    stateDescription = valueLabel
                },
                color = colors.textPrimary,
                style = ParlorTheme.typography.headingMedium,
                textAlign = TextAlign.Center,
            )
            CompactStepperButton(ParlorIcons.Add, increaseDescription, enabled && value < range.last) { onChange(value + 1) }
        }
    }
}

@Composable
private fun CompactStepperButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    ParlorIconButton(
        icon = icon,
        contentDescription = contentDescription,
        enabled = enabled,
        onClick = onClick,
        tint = ParlorTheme.colors.accentEmber,
        modifier = Modifier.libraryFocusOutline(CircleShape),
    )
}

@Composable
fun ParlorRulesPreview(
    title: String,
    steps: List<String>,
    details: String,
    showLabel: String,
    hideLabel: String,
) {
    var guide by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    AdaptiveCardGrid(RulesPreviewModes) { quick ->
        val active = if (quick) guide else expanded
        val label = if (active) hideLabel else if (quick) title else showLabel
        ParlorButton(label, {
            guide = quick && !active
            expanded = !quick && !active
        }, label, Modifier.fillMaxWidth(), variant = ParlorButtonVariant.Secondary)
    }
    if (guide) QuickStartSteps(title, steps)
    if (expanded) Text(details, color = ParlorTheme.colors.textSecondary, style = ParlorTheme.typography.bodyMedium)
}

/** Equal segments for short numeric choices. The inset is visual only, keeping the entire row interactive. */
@Composable
fun ParlorNumberSegments(options: List<String>, selectedIndex: Int, enabled: Boolean, onSelect: (Int) -> Unit) {
    val colors = ParlorTheme.colors
    Row(
        Modifier.fillMaxWidth().background(colors.surfaceInset, OptionChipShape).border(1.dp, colors.borderSubtle, OptionChipShape)
            .padding(horizontal = 5.dp).selectableGroup(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            val segmentBackground = when {
                selected && enabled -> colors.actionFill
                selected -> colors.surfaceHigher
                else -> colors.surfaceInset
            }
            val segmentInk = when {
                !enabled -> colors.textTertiary
                selected -> colors.actionInk
                else -> colors.textPrimary
            }
            Box(
                Modifier.weight(1f).libraryFocusOutline(SegmentInnerShape, verticalInset = 6.dp)
                    .selectable(selected, enabled, role = Role.RadioButton) { onSelect(index) }
                    .padding(vertical = 6.dp)
                    .background(segmentBackground, SegmentInnerShape)
                    .heightIn(min = 36.dp).padding(4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, color = segmentInk,
                    style = ParlorTheme.typography.labelMedium, textAlign = TextAlign.Center)
            }
        }
    }
}

/** Prefer platform segments for short labels. Always let long translations reflow. */
@OptIn(ExperimentalNativraUiApi::class)
@Composable
fun ParlorTabs(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    enabled: Boolean = true,
) {
    if (options.isEmpty()) return
    val colors = ParlorTheme.colors
    val clampedIndex = selectedIndex.coerceIn(0, options.lastIndex)
    val tabItems = remember(options, enabled) {
        options.map { AdaptiveTabItem(label = it, enabled = enabled) }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxWidth / LocalDensity.current.fontScale
        val required = options.size * (options.maxOf { it.length } * 8 + 32)
        if (width < required.dp || LocalDensity.current.fontScale >= 1.5f || ParlorTheme.reducedMotion) {
            ParlorOptionChipRow(options, clampedIndex, onSelect, enabled = enabled)
        } else {
            AdaptiveTabRow(
                selectedTabIndex = clampedIndex,
                tabs = tabItems,
                onTabSelected = onSelect,
                modifier = Modifier.fillMaxWidth().selectableGroup(),
                equalWidth = true,
                containerColor = colors.surfaceInset,
                indicatorColor = colors.actionFill,
                selectedContentColor = colors.actionInk,
                unselectedContentColor = colors.textPrimary,
            )
        }
    }
}

private val OptionChipShape = RoundedCornerShape(24.dp)
private val SegmentInnerShape = RoundedCornerShape(9.dp)
private val RulesPreviewModes = listOf(true, false)
