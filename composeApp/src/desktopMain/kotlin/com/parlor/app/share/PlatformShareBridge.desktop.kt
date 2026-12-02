package com.parlor.app.share

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.parlor.app.shell.results.PlatformShareBridge
import com.parlor.app.shell.results.PublicSharePayload
import com.parlor.app.shell.results.ShareResult
import java.awt.GraphicsEnvironment
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection

@Composable
internal actual fun rememberPlatformShareBridge(): PlatformShareBridge =
    remember { PlatformShareBridge { payload, _ -> copyPublicSummary(payload) } }

private fun copyPublicSummary(payload: PublicSharePayload): ShareResult {
    if (GraphicsEnvironment.isHeadless()) return ShareResult.Unavailable
    return try {
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(payload.text), null)
        ShareResult.Copied
    } catch (_: IllegalStateException) {
        ShareResult.Unavailable
    } catch (_: SecurityException) {
        ShareResult.Unavailable
    }
}
