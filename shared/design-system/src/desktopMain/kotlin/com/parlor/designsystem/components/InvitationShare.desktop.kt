package com.parlor.designsystem.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import java.awt.HeadlessException
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection

@Composable
internal actual fun rememberInvitationSharer(): (String) -> Unit = remember {
    { invite ->
        try {
            Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(invite), null)
        } catch (_: HeadlessException) {
            // Headless desktop sessions have no system clipboard.
        } catch (_: IllegalStateException) {
            // System clipboard can be transiently unavailable on desktop platforms.
        }
    }
}
