package com.parlor.games.lastlight.ui.feedback

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.parlor.designsystem.platform.GameFeedbackHost
import com.parlor.designsystem.platform.GameFeedbackSettings
import com.parlor.designsystem.platform.GameHapticPattern
import com.parlor.designsystem.platform.GameSoundClip
import com.parlor.designsystem.platform.LocalGameFeedbackHost
import com.parlor.designsystem.platform.rememberGameFeedbackHost
import com.parlor.games.lastlight.domain.model.GameView
import com.parlor.games.lastlight.resources.Res
import org.jetbrains.compose.resources.ExperimentalResourceApi

private val LastLightSoundClips: List<GameSoundClip> =
    LastLightFeedbackCue.entries.map(LastLightFeedbackCue::toSoundClip)

/**
 * Observes accepted recipient views. Gameplay drawing and card selection never emit feedback.
 * [interruptionEpoch] must change after an interruption even when foreground changes are conflated.
 */
@Composable
fun LastLightFeedbackEffect(
    sessionKey: Any,
    game: GameView?,
    connected: Boolean,
    foreground: Boolean,
    soundEnabled: Boolean = true,
    hapticsEnabled: Boolean = true,
    interruptionEpoch: Long = 0L,
    celebrateAnyWinner: Boolean = false,
) {
    val host: GameFeedbackHost = LocalGameFeedbackHost.current ?: rememberGameFeedbackHost(LastLightSoundClips)
    val scope = rememberCoroutineScope()
    val controller = remember(host, scope) { LastLightFeedbackController(host, scope) }
    val frame = game?.feedbackFrame(celebrateAnyWinner)
    val settings = GameFeedbackSettings(soundEnabled, hapticsEnabled)

    DisposableEffect(controller) {
        host.prepare()
        onDispose { controller.close() }
    }
    LaunchedEffect(controller, sessionKey, frame, connected, foreground, settings, interruptionEpoch) {
        controller.accept(sessionKey, frame, connected, foreground, settings, interruptionEpoch)
    }
}

internal enum class LastLightFeedbackCue(
    val fileName: String,
    val durationMillis: Long,
    val haptic: GameHapticPattern,
) {
    CLICK("ui_tap.wav", 70L, GameHapticPattern.Tap),
    CARD_PLAY("card_place.wav", 240L, GameHapticPattern.SoftImpact),
    CHALLENGE("challenge.wav", 480L, GameHapticPattern.Warning),
    ROUND_END("safe.wav", 640L, GameHapticPattern.Confirm),
    LIGHT_OUT("light_out.wav", 520L, GameHapticPattern.Emphasis),
    WIN("victory.wav", 1_280L, GameHapticPattern.Celebration),
    ;

    val resourcePath: String get() = "files/audio/$fileName"

    @OptIn(ExperimentalResourceApi::class)
    fun toSoundClip(): GameSoundClip = GameSoundClip(
        id = name,
        durationMillis = durationMillis,
        haptic = haptic,
        loadBytes = { Res.readBytes(resourcePath) },
    )
}
