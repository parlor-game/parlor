package com.parlor.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.theme.ParlorTheme
import org.jetbrains.compose.resources.stringResource
import parlor.shared.design_system.generated.resources.Res
import parlor.shared.design_system.generated.resources.room_code_copied
import parlor.shared.design_system.generated.resources.room_code_copy

/** A Latin room identifier, readable as one code in either UI direction at full text scaling. */
@Composable
fun RoomCodeText(code: String, modifier: Modifier = Modifier) {
    Text(
        text = code,
        modifier = modifier.fillMaxWidth(),
        style = ParlorTheme.typography.timerMedium.copy(
            textDirection = TextDirection.Ltr,
            fontSize = if (LocalDensity.current.fontScale >= 1.3f) 22.sp else 28.sp,
            letterSpacing = 1.sp,
            lineHeight = 36.sp,
        ),
        color = ParlorTheme.colors.accentEmber,
        textAlign = TextAlign.Center,
    )
}

/** Copies the host's displayed invitation code to the platform text clipboard. */
@Composable
fun RoomCodeWithCopy(code: String, modifier: Modifier = Modifier, label: String? = null, compact: Boolean = false) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        if (maxWidth < (if (compact) 208.dp else 304.dp) || LocalDensity.current.fontScale >= 1.2f) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                label?.let { EyebrowLabel(it) }
                RoomCodeText(code)
                CopyRoomCodeButton(code, compact)
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
            ) {
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    label?.let { EyebrowLabel(it) }
                    RoomCodeText(code)
                }
                CopyRoomCodeButton(code, compact)
            }
        }
    }
}

@Suppress("DEPRECATION") // Compose 1.10 uses platform-specific ClipEntry constructors.
@Composable
private fun CopyRoomCodeButton(code: String, compact: Boolean) {
    val clipboard = LocalClipboardManager.current
    var copied by remember(code) { mutableStateOf(false) }
    val colors = ParlorTheme.colors
    val pill = RoundedCornerShape(ParlorTheme.radii.pill)
    val copy = {
        clipboard.setText(AnnotatedString(code))
        copied = true
    }
    val icon = if (copied) ParlorIcons.Check else ParlorIcons.Copy
    val label = stringResource(if (copied) Res.string.room_code_copied else Res.string.room_code_copy)
    if (compact) {
        ParlorIconButton(icon, label, copy, tint = colors.accentEmber)
        return
    }
    TextButton(modifier = Modifier.background(colors.surfaceInset, pill).border(1.dp, colors.borderGlow, pill), onClick = copy) {
        Icon(icon, null, Modifier.size(ParlorTheme.iconSize.s))
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = ParlorTheme.typography.labelMedium,
            color = ParlorTheme.colors.accentEmber,
        )
    }
}
