package com.parlor.games.lastlight.snapshot

import com.parlor.engine.snapshot.SnapshotCodec
import com.parlor.games.lastlight.domain.reducer.LastLightReducer
import com.parlor.games.lastlight.domain.state.LastLightState
import com.parlor.games.lastlight.domain.state.detached
import com.parlor.games.lastlight.protocol.LastLightWireFormat
import com.parlor.games.lastlight.random.LastLightRandom
import com.parlor.sdk.codec.SdkWireBounds
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Local encrypted authority persistence only. Peers use LastLightProjectionCodec instead. */
class LastLightSnapshotCodec(json: Json = Json) : SnapshotCodec<LastLightState> {
    private val wire = LastLightWireFormat(json)
    private val validator = LastLightCanonicalStateValidator(
        LastLightReducer(LastLightRandom::forRound, certifyCanonical = true),
    )

    override fun encode(state: LastLightState): ByteArray {
        if (!state.canonicalVerified) {
            validator.requireValid(state)
        }
        return wire.encode(
            CanonicalEnvelope.serializer(),
            CanonicalEnvelope(state = state),
            SdkWireBounds.MAX_PROTOCOL_SNAPSHOT_BYTES,
        )
    }

    override fun decode(payload: ByteArray): LastLightState {
        val envelope = wire.decode(
            CanonicalEnvelope.serializer(),
            payload,
            SdkWireBounds.MAX_PROTOCOL_SNAPSHOT_BYTES,
        )
        require(envelope.schemaVersion == LastLightWireFormat.SCHEMA_VERSION) { "Unsupported Last Light snapshot version" }
        validator.requireValid(envelope.state)
        return envelope.state.detached().also { it.canonicalVerified = true }
    }

    @Serializable
    private data class CanonicalEnvelope(
        val schemaVersion: Int = LastLightWireFormat.SCHEMA_VERSION,
        val state: LastLightState,
    )
}
