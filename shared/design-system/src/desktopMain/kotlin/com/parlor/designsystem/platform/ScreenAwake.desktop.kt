package com.parlor.designsystem.platform

import androidx.compose.runtime.Composable

/** Desktop is a deterministic test/development target, not a background-play implementation. */
@Composable
actual fun rememberScreenAwakeHost(): ScreenAwakeHost = DesktopScreenAwakeHost

private object DesktopScreenAwakeHost : ScreenAwakeHost {
    override fun prepare() = Unit
    override fun setEnabled(enabled: Boolean) = Unit
    override fun close() = Unit
}
