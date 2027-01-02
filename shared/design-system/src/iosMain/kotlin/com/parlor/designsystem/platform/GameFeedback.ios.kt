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
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
import platform.darwin.dispatch_async
import platform.darwin.dispatch_queue_create
import platform.darwin.dispatch_queue_t

@Composable
actual fun rememberGameFeedbackHost(clips: List<GameSoundClip>): GameFeedbackHost {
    val clipKey = remember(clips) { clips.map { Triple(it.id, it.durationMillis, it.haptic) } }
    return remember(clipKey) { IosGameFeedbackHost(clips) }
}

/**
 * UIKit feedback and notification observers stay on main; all AVAudioSession and AVAudioPlayer
 * operations run on a dedicated serial background queue to avoid main-thread XPC stalls.
 */
private class IosGameFeedbackHost(
    clips: List<GameSoundClip>,
    private val preloadDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : GameFeedbackHost {
    private val clipList = clips.toList()
    private val clipMap = clipList.associateBy(GameSoundClip::id)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val audioQueue: dispatch_queue_t = dispatch_queue_create(AUDIO_QUEUE_LABEL, null)
    private val session = AVAudioSession.sharedInstance()
    private val selection by lazy(LazyThreadSafetyMode.NONE) {
        UISelectionFeedbackGenerator().apply { prepare() }
    }
    private val lightImpact by lazy(LazyThreadSafetyMode.NONE) {
        UIImpactFeedbackGenerator(style = UIImpactFeedbackStyleLight).apply { prepare() }
    }
    private val mediumImpact by lazy(LazyThreadSafetyMode.NONE) {
        UIImpactFeedbackGenerator(style = UIImpactFeedbackStyleMedium).apply { prepare() }
    }
    private val notification by lazy(LazyThreadSafetyMode.NONE) {
        UINotificationFeedbackGenerator().apply { prepare() }
    }
    private val removeObservers = mutableListOf<() -> Unit>()
    private var prepared = false
    private var foreground = false
    private var closed = false
    private var interrupted = false

    // Accessed exclusively on audioQueue.
    private val audioPlayers = mutableMapOf<String, AVAudioPlayer>()
    private var activePlayer: AVAudioPlayer? = null
    private var categoryConfigured = false
    private var audioActive = false
    private var audioClosed = false
    private var audioSessionAllowed = false

    override fun prepare() {
        if (prepared || closed) return
        prepared = true
        observe(UIApplicationWillResignActiveNotification) { deactivateAudioSession() }
        observe(UIApplicationDidBecomeActiveNotification) {
            // Returning to active clears any stale interruption latch without auto-resuming stopped sound.
            interrupted = false
            if (foreground) {
                dispatch_async(audioQueue) {
                    if (!audioClosed) audioSessionAllowed = true
                }
            }
        }
        observe(AVAudioSessionInterruptionNotification) { notice ->
            val type = (notice?.userInfo?.get(AVAudioSessionInterruptionTypeKey) as? NSNumber)?.unsignedLongLongValue
            interrupted = type == null || type == AVAudioSessionInterruptionTypeBegan
            if (interrupted) {
                deactivateAudioSession()
            } else if (foreground) {
                dispatch_async(audioQueue) {
                    if (!audioClosed) audioSessionAllowed = true
                }
            }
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
        if (settings.soundEnabled && !interrupted && clipMap.containsKey(clipId)) {
            dispatch_async(audioQueue) { playSoundOnAudioQueue(clipId) }
        }
    }

    override fun setForeground(value: Boolean) {
        if (closed) return
        foreground = value
        if (!value) {
            deactivateAudioSession()
        } else {
            if (UIApplication.sharedApplication.applicationState == UIApplicationStateActive) {
                interrupted = false
            }
            dispatch_async(audioQueue) {
                if (!audioClosed) audioSessionAllowed = true
            }
        }
    }

    override fun stopSound() {
        dispatch_async(audioQueue) { stopActivePlayerOnAudioQueue() }
    }

    override fun close() {
        if (closed) return
        closed = true
        foreground = false
        scope.cancel()
        removeObservers.forEach { it() }
        removeObservers.clear()
        dispatch_async(audioQueue) {
            audioClosed = true
            audioSessionAllowed = false
            stopActivePlayerOnAudioQueue()
            audioPlayers.clear()
            deactivateSessionOnAudioQueue()
        }
    }

    private fun deactivateAudioSession() {
        dispatch_async(audioQueue) {
            audioSessionAllowed = false
            stopActivePlayerOnAudioQueue()
            deactivateSessionOnAudioQueue()
        }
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
                if (player != null) {
                    dispatch_async(audioQueue) { player.stop() }
                }
                return false
            }
            if (player != null) {
                dispatch_async(audioQueue) {
                    if (audioClosed) {
                        player.stop()
                    } else {
                        player.prepareToPlay()
                        audioPlayers[clip.id] = player
                    }
                }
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

    private fun playSoundOnAudioQueue(clipId: String) {
        if (audioClosed || !audioSessionAllowed) return
        val player = audioPlayers[clipId] ?: return
        if (!categoryConfigured) {
            // Ambient effects respect the silent switch and mix with the user's existing audio.
            categoryConfigured = session.setCategory(AVAudioSessionCategoryAmbient, error = null)
        }
        if (!categoryConfigured) return
        if (!audioActive) audioActive = session.setActive(true, error = null)
        if (!audioActive) return
        stopActivePlayerOnAudioQueue()
        player.currentTime = 0.0
        val started = player.play() || (player.prepareToPlay() && player.play())
        if (started) {
            activePlayer = player
        } else {
            stopActivePlayerOnAudioQueue()
        }
    }

    private fun stopActivePlayerOnAudioQueue() {
        val current = activePlayer ?: return
        activePlayer = null
        current.stop()
        current.currentTime = 0.0
    }

    private fun deactivateSessionOnAudioQueue() {
        if (audioActive && (session.setActive(false, error = null) || audioClosed)) {
            audioActive = false
        }
    }

    private fun playHaptic(haptic: GameHapticPattern) {
        when (haptic) {
            GameHapticPattern.Tap -> {
                selection.selectionChanged()
                selection.prepare()
            }
            GameHapticPattern.SoftImpact -> {
                lightImpact.impactOccurred()
                lightImpact.prepare()
            }
            GameHapticPattern.Emphasis -> {
                mediumImpact.impactOccurred()
                mediumImpact.prepare()
            }
            GameHapticPattern.Warning -> {
                notification.notificationOccurred(UINotificationFeedbackTypeWarning)
                notification.prepare()
            }
            GameHapticPattern.Confirm, GameHapticPattern.Celebration -> {
                notification.notificationOccurred(UINotificationFeedbackTypeSuccess)
                notification.prepare()
            }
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
        const val AUDIO_QUEUE_LABEL = "com.parlor.game.feedback.audio"
    }
}

private fun ByteArray.toNSData(): NSData {
    if (isEmpty()) return NSData.create(bytes = null, length = 0u)
    return usePinned { pinned ->
        NSData.create(bytes = pinned.addressOf(0), length = size.toULong())
    }
}
