package com.parlor.designsystem.platform

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.SoundPool
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewTreeObserver
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import com.parlor.core.security.ParlorHashes
import java.io.File
import java.io.IOException
import java.lang.ref.WeakReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
actual fun rememberGameFeedbackHost(clips: List<GameSoundClip>): GameFeedbackHost {
    val context = LocalContext.current.applicationContext
    val view = LocalView.current
    val clipKey = remember(clips) { clips.map { Triple(it.id, it.durationMillis, it.haptic) } }
    val host = remember(context, clipKey) { AndroidGameFeedbackHost(context, clips) }
    DisposableEffect(host, view) {
        host.attachView(view)
        val observer = view.viewTreeObserver
        val focusListener = ViewTreeObserver.OnWindowFocusChangeListener { focused ->
            if (!focused) host.stopSound()
        }
        val attachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) = Unit
            override fun onViewDetachedFromWindow(view: View) = host.stopSound()
        }
        observer.addOnWindowFocusChangeListener(focusListener)
        view.addOnAttachStateChangeListener(attachListener)
        onDispose {
            val targetObserver = observer.takeIf { it.isAlive } ?: view.viewTreeObserver.takeIf { it.isAlive }
            targetObserver?.removeOnWindowFocusChangeListener(focusListener)
            view.removeOnAttachStateChangeListener(attachListener)
            host.detachView(view)
        }
    }
    return host
}

/** Native playback and haptics stay on main; SoundPool construction, loading, pruning, and release run on IO. */
private class AndroidGameFeedbackHost(
    context: Context,
    clips: List<GameSoundClip>,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : GameFeedbackHost {
    private val applicationContext = context.applicationContext
    private val clipList = clips.toList()
    private val clipMap = clipList.associateBy(GameSoundClip::id)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val soundPoolDispatcher = ioDispatcher.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val releaseScope = CoroutineScope(SupervisorJob() + soundPoolDispatcher)
    private val audioManager = applicationContext.getSystemService(AudioManager::class.java)
    private val audioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()
    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(audioAttributes)
        .setOnAudioFocusChangeListener({ change -> if (change < 0) stopSound() }, mainHandler)
        .build()
    private var viewReference = WeakReference<View>(null)
    private var soundPool: SoundPool? = null
    private val sampleIds = mutableMapOf<String, Int>()
    private val loadedSamples = mutableSetOf<Int>()
    private val streams = ArrayDeque<Int>(MAX_STREAMS)
    private var prepared = false
    private var preparing = false
    @Volatile
    private var closed = false
    private var foreground = false
    private var hasAudioFocus = false
    private var focusEndsAt = 0L
    private val finishPlayback = Runnable { stopSound() }

    fun attachView(view: View) {
        if (!closed) viewReference = WeakReference(view)
    }

    fun detachView(view: View) {
        if (viewReference.get() === view) {
            stopSound()
            viewReference.clear()
        }
    }

    override fun prepare() {
        if (prepared || preparing || closed) return
        preparing = true
        scope.launch {
            val pool = buildSoundPool() ?: return@launch
            if (closed) {
                preparing = false
                releasePoolAsync(pool)
                return@launch
            }
            preparing = false
            prepared = true
            soundPool = pool
            pool.setOnLoadCompleteListener { completedPool, sampleId, status ->
                mainHandler.post {
                    if (!closed && soundPool === completedPool && status == 0) loadedSamples.add(sampleId)
                }
            }
            loadAllClips(pool)
        }
    }

    @Suppress("RedundantSuspendModifier") // withContext is a real suspension point; KMP Detekt false-positive.
    private suspend fun buildSoundPool(): SoundPool? = try {
        withContext(soundPoolDispatcher) {
            if (closed) return@withContext null
            val pool = SoundPool.Builder().setMaxStreams(MAX_STREAMS).setAudioAttributes(audioAttributes).build()
            if (closed) {
                pool.release()
                null
            } else {
                pool
            }
        }
    } catch (cancelled: CancellationException) {
        preparing = false
        throw cancelled
    } catch (@Suppress("TooGenericExceptionCaught") failure: RuntimeException) {
        // Optional native audio may be unavailable transiently; leave prepared false so a later retry can recover.
        preparing = false
        Log.w(TAG, "Game sound effects are unavailable", failure)
        null
    }

    private suspend fun loadAllClips(pool: SoundPool) {
        val activeFileNames = mutableSetOf<String>()
        var allClipsProcessed = true
        for (clip in clipList) {
            when (val result = loadClip(pool, clip)) {
                is LoadClipResult.Cached -> activeFileNames.add(result.fileName)
                LoadClipResult.Empty -> Unit
                LoadClipResult.Failed -> allClipsProcessed = false
                LoadClipResult.Aborted -> return
            }
        }
        if (allClipsProcessed && !closed) {
            withContext(soundPoolDispatcher) { pruneAudioCache(activeFileNames) }
        }
    }

    private suspend fun loadClip(pool: SoundPool, clip: GameSoundClip): LoadClipResult {
        return try {
            val loaded = withContext(soundPoolDispatcher) {
                if (closed) return@withContext null
                val file = writeClipToCache(clip) ?: return@withContext null
                if (closed) return@withContext null
                val sampleId = pool.load(file.absolutePath, 1)
                file.name to sampleId
            }
            if (closed) return LoadClipResult.Aborted
            if (loaded == null) return LoadClipResult.Empty
            val (fileName, sampleId) = loaded
            if (sampleId != 0) sampleIds[clip.id] = sampleId
            LoadClipResult.Cached(fileName)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
            // Resource/decoder failure disables only this optional clip; cancellation remains observable.
            Log.w(TAG, "A game sound effect could not be prepared", failure)
            LoadClipResult.Failed
        }
    }

    private suspend fun writeClipToCache(clip: GameSoundClip): File? {
        val bytes = clip.loadBytes()
        if (bytes.isEmpty()) return null
        val directory = File(applicationContext.cacheDir, AUDIO_CACHE_DIR)
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Audio cache unavailable")
        val target = File(directory, "${ParlorHashes.sha256Hex(bytes)}$AUDIO_CACHE_SUFFIX")
        if (!target.isFile || target.length() != bytes.size.toLong()) {
            val temp = File.createTempFile(TEMP_CLIP_PREFIX, TEMP_CLIP_SUFFIX, directory)
            var committed = false
            try {
                temp.writeBytes(bytes)
                committed = temp.renameTo(target)
                if (!committed && (!target.isFile || target.length() != bytes.size.toLong())) {
                    throw IOException("Failed to commit cached audio clip")
                }
            } finally {
                if (!committed) temp.delete()
            }
        }
        return target
    }

    private fun pruneAudioCache(activeFileNames: Set<String>) {
        val directory = File(applicationContext.cacheDir, AUDIO_CACHE_DIR)
        val entries = directory.listFiles() ?: return
        for (entry in entries) {
            if (!entry.isFile) continue
            val name = entry.name
            val managed = name.endsWith(AUDIO_CACHE_SUFFIX) || name.endsWith(TEMP_CLIP_SUFFIX)
            if (managed && name !in activeFileNames) {
                entry.delete()
            }
        }
    }

    override fun play(clipId: String, haptic: GameHapticPattern, settings: GameFeedbackSettings) {
        if (closed || !foreground) return
        val view = viewReference.get()?.takeIf { it.isAttachedToWindow && it.hasWindowFocus() } ?: return
        if (settings.hapticsEnabled) view.performHapticFeedback(haptic.hapticConstant())
        if (settings.soundEnabled) {
            try {
                playSound(clipId)
            } catch (_: SecurityException) {
                // Focus can be refused when Android changes top-app ownership between the checks above.
                stopSound()
            }
        }
    }

    override fun setForeground(value: Boolean) {
        if (closed) return
        foreground = value
        if (!value) stopSound()
    }

    override fun stopSound() {
        mainHandler.removeCallbacks(finishPlayback)
        streams.forEach { soundPool?.stop(it) }
        streams.clear()
        focusEndsAt = 0L
        if (hasAudioFocus) {
            hasAudioFocus = false
            audioManager?.abandonAudioFocusRequest(focusRequest)
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        foreground = false
        scope.cancel()
        stopSound()
        viewReference.clear()
        val poolToRelease = soundPool
        soundPool = null
        sampleIds.clear()
        loadedSamples.clear()
        if (poolToRelease != null) {
            releasePoolAsync(poolToRelease)
        }
    }

    private fun releasePoolAsync(pool: SoundPool) {
        pool.setOnLoadCompleteListener(null)
        releaseScope.launch {
            pool.release()
        }
    }

    private sealed interface LoadClipResult {
        data class Cached(val fileName: String) : LoadClipResult
        data object Empty : LoadClipResult
        data object Failed : LoadClipResult
        data object Aborted : LoadClipResult
    }

    private fun playSound(clipId: String) {
        val pool = soundPool
        val clip = clipMap[clipId]
        val sampleId = sampleIds[clipId]
        if (pool != null && clip != null && sampleId != null && loadedSamples.contains(sampleId)) {
            playLoadedSample(pool, clip, sampleId)
        }
    }

    private fun playLoadedSample(pool: SoundPool, clip: GameSoundClip, sampleId: Int) {
        if (!hasAudioFocus) {
            hasAudioFocus = audioManager?.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
        if (!hasAudioFocus) return
        val stream = pool.play(sampleId, 1f, 1f, 1, 0, 1f)
        if (stream == 0) {
            if (streams.isEmpty()) stopSound()
            return
        }
        if (streams.size == MAX_STREAMS) pool.stop(streams.removeFirst())
        streams.addLast(stream)
        focusEndsAt = maxOf(focusEndsAt, SystemClock.uptimeMillis() + clip.durationMillis + AUDIO_TAIL_MILLIS)
        mainHandler.removeCallbacks(finishPlayback)
        mainHandler.postAtTime(finishPlayback, focusEndsAt)
    }

    private fun GameHapticPattern.hapticConstant(): Int = when (this) {
        GameHapticPattern.Tap -> HapticFeedbackConstants.CLOCK_TICK
        GameHapticPattern.SoftImpact -> HapticFeedbackConstants.CONTEXT_CLICK
        GameHapticPattern.Emphasis, GameHapticPattern.Warning -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.REJECT
            } else {
                HapticFeedbackConstants.LONG_PRESS
            }
        }
        GameHapticPattern.Confirm, GameHapticPattern.Celebration -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.CONFIRM
            } else {
                HapticFeedbackConstants.CONTEXT_CLICK
            }
        }
    }

    private companion object {
        const val TAG = "ParlorGameFeedback"
        const val AUDIO_CACHE_DIR = "parlor_game_audio"
        const val AUDIO_CACHE_SUFFIX = ".wav"
        const val TEMP_CLIP_PREFIX = "clip_"
        const val TEMP_CLIP_SUFFIX = ".wav.tmp"
        const val MAX_STREAMS = 4
        const val AUDIO_TAIL_MILLIS = 40L
    }
}
