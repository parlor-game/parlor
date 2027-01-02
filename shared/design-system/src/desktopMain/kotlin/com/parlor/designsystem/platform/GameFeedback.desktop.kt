package com.parlor.designsystem.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import java.awt.GraphicsEnvironment
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.Clip
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

@Composable
actual fun rememberGameFeedbackHost(clips: List<GameSoundClip>): GameFeedbackHost {
    val clipKey = remember(clips) { clips.map { Triple(it.id, it.durationMillis, it.haptic) } }
    return remember(clipKey) { DesktopGameFeedbackHost(clips) }
}

/** Optional desktop development audio. Headless tests never open an audio line; desktop has no haptics. */
private class DesktopGameFeedbackHost(
    clips: List<GameSoundClip>,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : GameFeedbackHost {
    private val clipList = clips.toList()
    private val lock = Any()
    private val audioDispatcher = ioDispatcher.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + audioDispatcher)
    private val releaseScope = CoroutineScope(SupervisorJob() + audioDispatcher)
    private val loadedClips = mutableMapOf<String, Clip>()
    private var activeClip: Clip? = null
    private var prepared = false
    private var closed = false
    private var foreground = false

    override fun prepare() {
        synchronized(lock) {
            if (prepared || closed || GraphicsEnvironment.isHeadless()) return
            prepared = true
        }
        scope.launch {
            for (soundClip in clipList) {
                if (isClosed()) return@launch
                loadClip(soundClip)
            }
        }
    }

    private suspend fun loadClip(soundClip: GameSoundClip) {
        if (isClosed()) return
        var clip: Clip? = null
        try {
            val bytes = soundClip.loadBytes()
            if (bytes.isEmpty() || isClosed()) return
            val loadedClip = AudioSystem.getClip()
            clip = loadedClip
            AudioSystem.getAudioInputStream(bytes.inputStream()).use { loadedClip.open(it) }
            val accepted = synchronized(lock) {
                if (closed) {
                    false
                } else {
                    loadedClips[soundClip.id] = loadedClip
                    true
                }
            }
            if (accepted) {
                clip = null
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
            // Audio devices/codecs are optional in desktop test/dev environments; never queue a retry.
        } finally {
            clip?.close()
        }
    }

    override fun play(clipId: String, haptic: GameHapticPattern, settings: GameFeedbackSettings) {
        val clip = synchronized(lock) {
            if (closed || !foreground || !settings.soundEnabled) return
            loadedClips[clipId] ?: return
        }
        scope.launch {
            if (isClosed()) return@launch
            activeClip?.stop()
            clip.framePosition = 0
            clip.start()
            activeClip = clip
        }
    }

    override fun setForeground(value: Boolean) {
        val shouldStop = synchronized(lock) {
            if (closed) return
            foreground = value
            !value
        }
        if (shouldStop) stopSound()
    }

    override fun stopSound() {
        if (isClosed()) return
        releaseScope.launch {
            activeClip?.stop()
            activeClip = null
        }
    }

    override fun close() {
        val clipsToClose = synchronized(lock) {
            if (closed) return
            closed = true
            foreground = false
            val snapshot = loadedClips.values.toList()
            loadedClips.clear()
            snapshot
        }
        scope.cancel()
        releaseScope.launch {
            activeClip?.stop()
            activeClip = null
            clipsToClose.forEach { clip ->
                clip.stop()
                clip.close()
            }
        }
    }

    private fun isClosed(): Boolean = synchronized(lock) { closed }
}
