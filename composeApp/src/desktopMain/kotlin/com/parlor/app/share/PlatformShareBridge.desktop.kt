package com.parlor.app.share

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.parlor.app.shell.results.PlatformShareBridge
import com.parlor.app.shell.results.PublicSharePayload
import com.parlor.app.shell.results.ShareResult
import java.awt.GraphicsEnvironment
import java.awt.HeadlessException
import java.awt.Toolkit
import java.awt.datatransfer.Clipboard
import java.awt.datatransfer.StringSelection

@Composable
internal actual fun rememberPlatformShareBridge(): PlatformShareBridge =
    remember { PlatformShareBridge { payload, _ -> copyPublicSummary(payload) } }

internal fun copyPublicSummary(
    payload: PublicSharePayload,
    clipboardProvider: () -> Clipboard = { Toolkit.getDefaultToolkit().systemClipboard },
    isHeadless: () -> Boolean = GraphicsEnvironment::isHeadless,
): ShareResult {
    if (isHeadless()) return ShareResult.Unavailable
    return try {
        clipboardProvider().setContents(StringSelection(payload.text), null)
        ShareResult.Copied
    } catch (_: HeadlessException) {
        ShareResult.Unavailable
    } catch (_: IllegalStateException) {
        ShareResult.Unavailable
    } catch (_: SecurityException) {
        ShareResult.Unavailable
    }
}
