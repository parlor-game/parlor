package com.parlor.sdk.local

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import com.parlor.core.ids.PlayerId
import com.parlor.core.versioning.SemVer
import com.parlor.engine.action.GameAction
import com.parlor.engine.event.GameEvent
import com.parlor.engine.session.SessionConfig
import com.parlor.engine.snapshot.GameSnapshot
import com.parlor.engine.state.GameState
import com.parlor.sdk.host.SdkHostServices
import com.parlor.sdk.multiplayer.GameReadinessPolicy

/** Request emitted by [LocalGameFeature.Setup] to start a new local session. */
data class LocalSessionStartRequest<S : GameState>(
    val config: SessionConfig,
    val initialState: S,
    val playModeTag: String = PASS_AND_PLAY_TAG,
) {
    override fun toString(): String =
        "LocalSessionStartRequest(sessionId=${config.sessionId}, playModeTag=$playModeTag, initialState=<redacted>)"

    companion object {
        const val PASS_AND_PLAY_TAG: String = "pass_and_play"
        const val SOLO_TAG: String = "solo"
    }
}

/** Decoded snapshot paired with its engine envelope for recovery validation. */
data class RestoredSnapshotEnvelope<S : GameState>(
    val snapshot: GameSnapshot,
    val state: S,
) {
    override fun toString(): String =
        "RestoredSnapshotEnvelope(sessionId=${snapshot.sessionId}, gameId=${snapshot.gameId}, state=<redacted>)"
}

/** Outcome of validating a restored local snapshot before resuming gameplay. */
sealed interface SnapshotRecoveryValidation<S : GameState> {
    data class Valid<S : GameState>(
        val state: S,
        val config: SessionConfig,
    ) : SnapshotRecoveryValidation<S> {
        override fun toString(): String =
            "SnapshotRecoveryValidation.Valid(sessionId=${config.sessionId}, state=<redacted>)"
    }

    data class Incompatible<S : GameState>(
        val reason: String,
    ) : SnapshotRecoveryValidation<S>
}

/** Live local session state and callbacks passed to [LocalGameFeature.Table]. */
@Stable
data class LocalTableSession<S : GameState, A : GameAction>(
    val state: S,
    val hostState: S,
    val activeViewer: PlayerId?,
    val enabled: Boolean,
    val privacyEpoch: Long,
    val isForeground: Boolean,
    val sessionId: String,
    val snapshotWriteFailed: Boolean,
    val onRetrySnapshotWrite: () -> Unit,
    val onAction: (A) -> Unit,
    val onSetActiveViewer: (PlayerId?) -> Unit,
    val onLeave: () -> Unit,
    val host: SdkHostServices,
) {
    override fun toString(): String =
        "LocalTableSession(activeViewer=$activeViewer, enabled=$enabled, privacyEpoch=$privacyEpoch, " +
            "isForeground=$isForeground, sessionId=$sessionId, snapshotWriteFailed=$snapshotWriteFailed)"
}

/**
 * Local (pass-and-play or solo) gameplay contract owned by a game plugin.
 *
 * Snapshot storage, encryption, and session orchestration stay in the host
 * shell; the game supplies setup UI, table UI, and recovery validation.
 */
@Stable
interface LocalGameFeature<S : GameState, A : GameAction, E : GameEvent> {
    val snapshotEngineVersion: Int
    val snapshotEngineSemVer: SemVer get() = SemVer(snapshotEngineVersion, 0, 0)
    val readinessPolicy: GameReadinessPolicy<S, A>? get() = null

    fun snapshotMetadata(state: S, config: SessionConfig): Map<String, String> = emptyMap()

    suspend fun validateRestoredSnapshot(
        envelope: RestoredSnapshotEnvelope<S>,
        host: SdkHostServices,
    ): SnapshotRecoveryValidation<S>

    fun supportsLocalPlayMode(playModeTag: String?): Boolean = true

    fun isTerminal(state: S): Boolean = false

    @Composable
    fun Setup(
        host: SdkHostServices,
        onStart: (LocalSessionStartRequest<S>) -> Unit,
        onBack: () -> Unit,
        modifier: Modifier,
    )

    @Composable
    fun Table(session: LocalTableSession<S, A>, modifier: Modifier)
}
