package com.parlor.sdk.codec

import com.parlor.core.ids.GameId
import com.parlor.core.ids.SessionId
import com.parlor.core.versioning.SemVer
import com.parlor.engine.action.GameAction
import com.parlor.engine.snapshot.GameSnapshot
import com.parlor.engine.snapshot.SnapshotCodec
import com.parlor.engine.state.GameState
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Instant
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Canonical persisted payload for deterministic history-replay snapshots. */
@Serializable
data class ReplaySnapshotPayload<Config, A>(
    val schemaVersion: Int,
    val config: Config,
    val history: List<A>,
) {
    override fun toString(): String =
        "ReplaySnapshotPayload(schemaVersion=$schemaVersion, historySize=${history.size}, payload=<redacted>)"
}

/**
 * Deterministic history-replay [SnapshotCodec] for authority persistence.
 *
 * Persists only the schema version, initial configuration, and applied action
 * history. [decode] always replays untrusted bytes from scratch; [encode]
 * maintains a single-slot verified replay memo so incremental saves replay only
 * the newly appended tail actions and fall back to a full replay on any
 * mismatch, preserving identical fail-closed semantics and wire format.
 */
@OptIn(ExperimentalAtomicApi::class)
class ReplaySnapshotCodec<S : GameState, A : GameAction, Config>(
    private val schemaVersion: Int,
    configSerializer: KSerializer<Config>,
    actionSerializer: KSerializer<A>,
    private val extractConfig: (S) -> Config,
    private val extractHistory: (S) -> List<A>,
    private val createInitialState: (Config) -> S,
    private val applyAction: (S, A) -> S,
    private val validateConfig: (Config) -> Boolean = { true },
    private val validateState: (S) -> Boolean = { true },
    private val maxHistory: Int = DEFAULT_MAX_HISTORY,
    private val maxBytes: Int = SdkWireBounds.DEFAULT_AUTHORITY_SNAPSHOT_BYTES,
    json: Json = CanonicalJsonWireFormat.json,
) : SnapshotCodec<S> {
    private class VerifiedReplay<S, A, Config>(
        val config: Config,
        val history: List<A>,
        val state: S,
    )

    private val strictFormat: Json = CanonicalJsonWireFormat.resolveStrictFormat(json)
    private val payloadSerializer = ReplaySnapshotPayload.serializer(configSerializer, actionSerializer)
    private val lastVerified = AtomicReference<VerifiedReplay<S, A, Config>?>(null)

    init {
        require(schemaVersion > 0) { "Schema version must be positive" }
        require(maxHistory > 0) { "Maximum history length must be positive" }
        require(maxBytes > 0) { "Maximum snapshot size must be positive" }
    }

    override fun encode(state: S): ByteArray {
        val config = extractConfig(state)
        val history = extractHistory(state)
        val replayed = replayForEncode(config, history, state)
        require(replayed == state) { "Authority state does not match its deterministic replay proof" }
        val snapshotHistory = history.toList()
        lastVerified.store(VerifiedReplay(config = config, history = snapshotHistory, state = replayed))
        return CanonicalJsonWireFormat.encodeStrict(
            serializer = payloadSerializer,
            value = ReplaySnapshotPayload(
                schemaVersion = schemaVersion,
                config = config,
                history = snapshotHistory,
            ),
            maxBytes = maxBytes,
            strictFormat = strictFormat,
        )
    }

    override fun decode(payload: ByteArray): S {
        val decoded = CanonicalJsonWireFormat.decodeStrict(
            serializer = payloadSerializer,
            bytes = payload,
            maxBytes = maxBytes,
            strictFormat = strictFormat,
        )
        require(decoded.schemaVersion == schemaVersion) { "Unsupported snapshot schema version" }
        val replayed = replay(decoded.config, decoded.history)
        lastVerified.store(
            VerifiedReplay(
                config = decoded.config,
                history = decoded.history.toList(),
                state = replayed,
            ),
        )
        return replayed
    }

    /** Wraps the canonical replay payload in an engine [GameSnapshot] envelope. */
    fun encodeGameSnapshot(
        sessionId: SessionId,
        gameId: GameId,
        engineVersion: SemVer,
        createdAt: Instant,
        state: S,
        metadata: Map<String, String> = emptyMap(),
    ): GameSnapshot = GameSnapshot(
        sessionId = sessionId,
        gameId = gameId,
        engineVersion = engineVersion,
        createdAt = createdAt,
        phaseId = state.phase.id,
        payload = encode(state),
        metadata = metadata,
    )

    private fun replayForEncode(config: Config, history: List<A>, expectedState: S): S {
        require(validateConfig(config)) { "Invalid authority snapshot config" }
        require(history.size <= maxHistory) { "Authority snapshot history exceeds maximum length" }
        val cached = lastVerified.load()
        if (cached != null && cached.config == config && isPrefix(cached.history, history)) {
            val incremental = tryReplayTail(cached.state, history, cached.history.size)
            if (incremental != null && incremental == expectedState) {
                return incremental
            }
        }
        return replay(config, history)
    }

    private fun tryReplayTail(baseState: S, history: List<A>, startIndex: Int): S? {
        var current = baseState
        for (index in startIndex until history.size) {
            val next = applyAction(current, history[index])
            if (next == current) return null
            current = next
        }
        return if (validateState(current)) current else null
    }

    private fun isPrefix(prefix: List<A>, full: List<A>): Boolean {
        if (prefix === full) return true
        if (prefix.size > full.size) return false
        for (index in prefix.indices) {
            val expected = prefix[index]
            val actual = full[index]
            if (expected !== actual && expected != actual) return false
        }
        return true
    }

    private fun replay(config: Config, history: List<A>): S {
        require(validateConfig(config)) { "Invalid authority snapshot config" }
        require(history.size <= maxHistory) { "Authority snapshot history exceeds maximum length" }
        var current = createInitialState(config)
        for (action in history) {
            val next = applyAction(current, action)
            require(next != current) { "Invalid authority snapshot history entry" }
            current = next
        }
        require(validateState(current)) { "Invalid authority snapshot state" }
        return current
    }

    companion object {
        const val DEFAULT_MAX_HISTORY: Int = 8_192
    }
}
