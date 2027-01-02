package com.parlor.designsystem.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf

@Immutable
data class GameFeedbackSettings(
    val soundEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
) {
    val enabled: Boolean get() = soundEnabled || hapticsEnabled
}

enum class GameHapticPattern {
    Tap,
    SoftImpact,
    Emphasis,
    Confirm,
    Warning,
    Celebration,
}

data class GameSoundClip(
    val id: String,
    val durationMillis: Long,
    val haptic: GameHapticPattern,
    val loadBytes: suspend () -> ByteArray,
)

/** Main-thread, bounded native effects. Unavailable or unprepared samples are dropped, never queued. */
interface GameFeedbackHost {
    fun prepare()
    fun play(clipId: String, haptic: GameHapticPattern, settings: GameFeedbackSettings)
    fun setForeground(value: Boolean)
    fun stopSound()
    fun close()
}

/** Allows deterministic presentation tests to observe feedback without opening audio devices. */
val LocalGameFeedbackHost = staticCompositionLocalOf<GameFeedbackHost?> { null }

@Composable
expect fun rememberGameFeedbackHost(clips: List<GameSoundClip>): GameFeedbackHost
