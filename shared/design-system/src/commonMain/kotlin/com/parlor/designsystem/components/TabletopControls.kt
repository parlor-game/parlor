package com.parlor.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.theme.ParlorTheme

@Composable
fun TablePill(text: String, background: Color, ink: Color, modifier: Modifier = Modifier) {
    Text(text, modifier.background(background, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 4.dp),
        color = ink, style = ParlorTheme.typography.labelMedium)
}

/** The RadioButton semantics live on the entire seat so names wrap and the whole surface is actionable. */
@Composable
fun BallotSeat(name: String, selected: Boolean, onSelect: () -> Unit, enabled: Boolean = true, number: Int? = null) {
    val colors = ParlorTheme.colors
    val shape = RoundedCornerShape(18.dp)
    if (number == null && LocalDensity.current.fontScale < 1.4f) {
        Column(
            Modifier.fillMaxWidth().clip(shape).libraryFocusOutline(shape)
                .background(if (selected) colors.accentEmber else colors.transparent)
                .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)
                .padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                PlayerAvatar(name, Modifier.size(52.dp))
                if (selected) Icon(ParlorIcons.Check, null, Modifier.align(Alignment.TopEnd).size(18.dp), colors.textOnAccent)
            }
            Text(name, style = ParlorTheme.typography.labelLarge, textAlign = TextAlign.Center,
                color = if (selected) colors.textOnAccent else colors.textPrimary)
        }
        return
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(shape)
            .background(if (selected) colors.accentEmber else colors.surfaceElevated)
            .libraryFocusOutline(shape)
            .border(if (selected) 2.dp else 1.dp, if (selected) colors.accentEmber else colors.borderElevated, shape)
            .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (number == null) PlayerAvatar(name, Modifier.size(30.dp))
        else Box(Modifier.clearAndSetSemantics {}) {
            TablePill(number.toString().padStart(2, '0'), colors.surfaceHigher, colors.accentEmber)
        }
        Text(name, Modifier.weight(1f), style = ParlorTheme.typography.labelLarge,
            color = if (selected) colors.textOnAccent else colors.textPrimary)
        if (selected) Icon(ParlorIcons.Check, null, Modifier.size(18.dp), colors.textOnAccent)
    }
}
