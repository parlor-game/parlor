package com.parlor.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.theme.ParlorTheme

@Composable
fun ParlorSettingSection(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        EyebrowLabel(title, Modifier.semantics { heading() })
        ParlorCard(Modifier.fillMaxWidth(), contentPadding = 16.dp) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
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
    val shape = RoundedCornerShape(14.dp)
    FlowRow(
        modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEachIndexed { index, label ->
            val available = enabled && optionEnabled(index)
            val selected = index == selectedIndex
            Row(
                Modifier.clip(shape)
                    .background(if (selected) colors.accentEmber.copy(alpha = 0.10f) else colors.surfaceInset)
                    .border(1.dp, if (selected) colors.accentEmber else colors.borderSubtle, shape)
                    .libraryFocusOutline(shape)
                    .selectable(selected = selected, enabled = available, role = Role.RadioButton) { onSelect(index) }
                    .heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                if (selected) Icon(ParlorIcons.Check, null, Modifier.size(16.dp), tint = colors.accentEmber)
                Text(label, style = ParlorTheme.typography.labelLarge, color = if (available) colors.textPrimary else colors.textTertiary)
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
                modifier = Modifier.widthIn(min = 24.dp),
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
    val colors = ParlorTheme.colors
    Box(
        modifier = Modifier
            .size(ParlorTheme.spacing.xxl)
            .libraryFocusOutline(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(StepperVisualSize)
                .clip(CircleShape)
                .background(if (enabled) colors.surfaceHigher else colors.surfaceInset)
                .border(1.dp, if (enabled) colors.borderElevated else colors.borderSubtle, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) colors.textPrimary else colors.textTertiary,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

private val StepperVisualSize = 32.dp

@Composable
fun ParlorRulesPreview(
    title: String,
    steps: List<String>,
    details: String,
    showLabel: String,
    hideLabel: String,
) {
    var expanded by remember { mutableStateOf(false) }
    ParlorCard(Modifier.fillMaxWidth(), contentPadding = 16.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            QuickStartSteps(title, steps)
            ParlorSettingDivider()
            val label = if (expanded) hideLabel else showLabel
            ParlorButton(label, { expanded = !expanded }, label, Modifier.fillMaxWidth(), variant = ParlorButtonVariant.Secondary)
            if (expanded) Text(details, color = ParlorTheme.colors.textSecondary, style = ParlorTheme.typography.bodyMedium)
        }
    }
}
