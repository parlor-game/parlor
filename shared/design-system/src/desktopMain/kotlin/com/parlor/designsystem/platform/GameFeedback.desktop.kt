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
    val clipKey = clips.map { Triple(it.id, it.durationMillis, it.haptic) }
    return remember(clipKey) { DesktopGameFeedbackHost(clips) }
}

/** Optional desktop development audio. Headless tests never open an audio line; desktop has no haptics. */
private class DesktopGameFeedbackHost(
    clips: List<GameSoundClip>,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : GameFeedbackHost {
    private val clipList = clips.toList()
    private val lock = Any()
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val loadedClips = mutableMapOf<String, Clip>()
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
                loadClip(soundClip)
            }
        }
    }

    private suspend fun loadClip(soundClip: GameSoundClip) {
        var clip: Clip? = null
        try {
            val bytes = soundClip.loadBytes()
            if (bytes.isEmpty()) return
            val loadedClip = AudioSystem.getClip()
            clip = loadedClip
            AudioSystem.getAudioInputStream(bytes.inputStream()).use { loadedClip.open(it) }
            synchronized(lock) {
                if (closed) loadedClip.close() else loadedClips[soundClip.id] = loadedClip
            }
            clip = null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
            // Audio devices/codecs are optional in desktop test/dev environments; never queue a retry.
        } finally {
            clip?.close()
        }
    }

    override fun play(clipId: String, haptic: GameHapticPattern, settings: GameFeedbackSettings) {
        synchronized(lock) {
            if (closed || !foreground || !settings.soundEnabled) return
            val clip = loadedClips[clipId] ?: return
            stopClips()
            clip.framePosition = 0
            clip.start()
        }
    }

    override fun setForeground(value: Boolean) {
        synchronized(lock) {
            if (closed) return
            foreground = value
            if (!value) stopClips()
        }
    }

    override fun stopSound() {
        synchronized(lock) { stopClips() }
    }

    override fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            foreground = false
            scope.cancel()
            stopClips()
            loadedClips.values.forEach(Clip::close)
            loadedClips.clear()
        }
    }

    private fun stopClips() {
        loadedClips.values.forEach(Clip::stop)
    }
}
