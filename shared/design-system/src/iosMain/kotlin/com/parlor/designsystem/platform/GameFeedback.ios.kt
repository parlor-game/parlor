@file:OptIn(
    kotlinx.cinterop.BetaInteropApi::class,
    kotlinx.cinterop.ExperimentalForeignApi::class,
)

package com.parlor.designsystem.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import platform.AVFAudio.AVAudioPlayer
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryAmbient
import platform.AVFAudio.AVAudioSessionInterruptionNotification
import platform.AVFAudio.AVAudioSessionInterruptionTypeBegan
import platform.AVFAudio.AVAudioSessionInterruptionTypeKey
import platform.AVFAudio.AVAudioSessionRouteChangeNotification
import platform.AVFAudio.AVAudioSessionRouteChangeReasonKey
import platform.AVFAudio.AVAudioSessionRouteChangeReasonOldDeviceUnavailable
import platform.AVFAudio.AVAudioSessionSetActiveOptionNotifyOthersOnDeactivation
import platform.AVFAudio.setActive
import platform.Foundation.NSData
import platform.Foundation.NSLog
import platform.Foundation.NSNotification
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSNumber
import platform.Foundation.NSOperationQueue
import platform.Foundation.create
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIApplicationState.UIApplicationStateActive
import platform.UIKit.UIApplicationWillResignActiveNotification
import platform.UIKit.UIImpactFeedbackGenerator
import platform.UIKit.UIImpactFeedbackStyle.UIImpactFeedbackStyleLight
import platform.UIKit.UIImpactFeedbackStyle.UIImpactFeedbackStyleMedium
import platform.UIKit.UINotificationFeedbackGenerator
import platform.UIKit.UINotificationFeedbackType.UINotificationFeedbackTypeSuccess
import platform.UIKit.UINotificationFeedbackType.UINotificationFeedbackTypeWarning
import platform.UIKit.UISelectionFeedbackGenerator

@Composable
actual fun rememberGameFeedbackHost(clips: List<GameSoundClip>): GameFeedbackHost {
    val clipKey = clips.map { Triple(it.id, it.durationMillis, it.haptic) }
    return remember(clipKey) { IosGameFeedbackHost(clips) }
}

/** Bundled samples decode off-main. Playback, UIKit feedback and notification handling are main-thread only. */
private class IosGameFeedbackHost(
    clips: List<GameSoundClip>,
    private val preloadDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : GameFeedbackHost {
    private val clipList = clips.toList()
    private val clipMap = clipList.associateBy(GameSoundClip::id)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val session = AVAudioSession.sharedInstance()
    private val selection = UISelectionFeedbackGenerator()
    private val lightImpact = UIImpactFeedbackGenerator(style = UIImpactFeedbackStyleLight)
    private val mediumImpact = UIImpactFeedbackGenerator(style = UIImpactFeedbackStyleMedium)
    private val notification = UINotificationFeedbackGenerator()
    private val players = mutableMapOf<String, AVAudioPlayer>()
    private val removeObservers = mutableListOf<() -> Unit>()
    private var prepared = false
    private var foreground = false
    private var closed = false
    private var interrupted = false
    private var audioActive = false
    private var categoryConfigured = false
    private var audioTail: Job? = null

    override fun prepare() {
        if (prepared || closed) return
        prepared = true
        observe(UIApplicationWillResignActiveNotification) { stopSound() }
        observe(UIApplicationDidBecomeActiveNotification) {
            // Returning to active clears any stale interruption latch without auto-resuming stopped sound.
            interrupted = false
        }
        observe(AVAudioSessionInterruptionNotification) { notice ->
            val type = (notice?.userInfo?.get(AVAudioSessionInterruptionTypeKey) as? NSNumber)?.unsignedLongLongValue
            interrupted = type == null || type == AVAudioSessionInterruptionTypeBegan
            if (interrupted) stopSound()
            // Ending an interruption never resumes a finished or interrupted cue.
        }
        observe(AVAudioSessionRouteChangeNotification) { notice ->
            val reason = (notice?.userInfo?.get(AVAudioSessionRouteChangeReasonKey) as? NSNumber)?.unsignedLongLongValue
            if (reason == AVAudioSessionRouteChangeReasonOldDeviceUnavailable) stopSound()
        }
        preload()
    }

    override fun play(clipId: String, haptic: GameHapticPattern, settings: GameFeedbackSettings) {
        val active = UIApplication.sharedApplication.applicationState == UIApplicationStateActive
        if (closed || !foreground || !active) return
        if (settings.hapticsEnabled) playHaptic(haptic)
        if (settings.soundEnabled && !interrupted) playSound(clipId)
    }

    override fun setForeground(value: Boolean) {
        if (closed) return
        foreground = value
        if (!value) {
            stopSound()
        } else if (UIApplication.sharedApplication.applicationState == UIApplicationStateActive) {
            interrupted = false
        }
    }

    override fun stopSound() {
        audioTail?.cancel()
        audioTail = null
        stopPlayers()
        if (audioActive) {
            audioActive = false
            session.setActive(
                false,
                withOptions = AVAudioSessionSetActiveOptionNotifyOthersOnDeactivation,
                error = null,
            )
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        foreground = false
        scope.cancel()
        removeObservers.forEach { it() }
        removeObservers.clear()
        stopSound()
        players.clear()
    }

    private fun preload() {
        scope.launch {
            for (clip in clipList) {
                if (!loadClip(clip)) return@launch
            }
        }
    }

    private suspend fun loadClip(clip: GameSoundClip): Boolean {
        return try {
            val player = withContext(preloadDispatcher) { decodePlayer(clip) }
            if (closed) {
                player?.stop()
                return false
            }
            if (player != null) {
                players[clip.id] = player
            }
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
            // An optional bundled decoder/resource failure must not terminate the game; preserve cancellation above.
            NSLog("A game sound effect could not be prepared.")
            true
        }
    }

    private suspend fun decodePlayer(clip: GameSoundClip): AVAudioPlayer? {
        val bytes = clip.loadBytes()
        if (bytes.isEmpty()) return null
        return AVAudioPlayer(data = bytes.toNSData(), error = null).apply { numberOfLoops = 0 }
    }

    private fun playSound(clipId: String) {
        val clip = clipMap[clipId] ?: return
        val player = players[clipId] ?: return
        if (!categoryConfigured) {
            // Ambient effects respect the silent switch and mix with the user's existing audio.
            categoryConfigured = session.setCategory(AVAudioSessionCategoryAmbient, error = null)
        }
        if (!categoryConfigured) return
        if (!audioActive) audioActive = session.setActive(true, error = null)
        if (!audioActive) return
        audioTail?.cancel()
        stopPlayers()
        player.currentTime = 0.0
        if (!player.prepareToPlay() || !player.play()) {
            stopSound()
            return
        }
        // One audible cue at a time; release the session after the known bundled duration.
        audioTail = scope.launch {
            delay(clip.durationMillis + AUDIO_TAIL_MILLIS)
            stopSound()
        }
    }

    private fun playHaptic(haptic: GameHapticPattern) {
        when (haptic) {
            GameHapticPattern.Tap -> selection.selectionChanged()
            GameHapticPattern.SoftImpact -> lightImpact.impactOccurred()
            GameHapticPattern.Emphasis -> mediumImpact.impactOccurred()
            GameHapticPattern.Warning -> notification.notificationOccurred(UINotificationFeedbackTypeWarning)
            GameHapticPattern.Confirm, GameHapticPattern.Celebration -> {
                notification.notificationOccurred(UINotificationFeedbackTypeSuccess)
            }
        }
    }

    private fun stopPlayers() {
        players.values.forEach {
            it.stop()
            it.currentTime = 0.0
        }
    }

    private fun observe(name: String?, action: (NSNotification?) -> Unit) {
        // A nil notification name would subscribe to every notification.
        if (name == null) return
        val center = NSNotificationCenter.defaultCenter
        val observer = center.addObserverForName(
            name = name,
            `object` = null,
            queue = NSOperationQueue.mainQueue,
        ) { notice ->
            if (!closed) action(notice)
        }
        removeObservers += { center.removeObserver(observer) }
    }

    private companion object {
        const val AUDIO_TAIL_MILLIS = 40L
    }
}

private fun ByteArray.toNSData(): NSData {
    if (isEmpty()) return NSData.create(bytes = null, length = 0u)
    return usePinned { pinned ->
        NSData.create(bytes = pinned.addressOf(0), length = size.toULong())
    }
}
