package com.parlor.app.share

import androidx.compose.runtime.Composable
import com.parlor.app.shell.results.PlatformShareBridge

@Composable
internal expect fun rememberPlatformShareBridge(): PlatformShareBridge
