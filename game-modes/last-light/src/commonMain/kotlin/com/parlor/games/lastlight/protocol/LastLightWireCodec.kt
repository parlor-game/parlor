package com.parlor.games.lastlight.protocol

import com.parlor.core.ids.PlayerId
import com.parlor.games.lastlight.domain.action.LastLightAction
import com.parlor.games.lastlight.domain.model.immutableMapSnapshot
import com.parlor.games.lastlight.domain.projection.LastLightProjectionPolicy
import com.parlor.games.lastlight.domain.state.LastLightState
import com.parlor.sdk.codec.GameWireCodec

/** Game-SDK wire codec combining Last Light's strict action and projection codecs. */
object LastLightWireCodec : GameWireCodec<LastLightState, LastLightAction> {
    override fun encodeAction(action: LastLightAction): ByteArray =
        LastLightActionCodec.encode(action)

    override fun decodeAction(bytes: ByteArray): LastLightAction =
        LastLightActionCodec.decode(bytes)

    override fun encodePublic(state: LastLightState): ByteArray =
        LastLightProjectionCodec.encodePublic(state)

    override fun encodePrivate(state: LastLightState, playerId: PlayerId): ByteArray {
        val projected = LastLightProjectionPolicy.toPlayer(state, playerId).state
        val ownPrivate = requireNotNull(projected.privatePerPlayer[playerId]) {
            "Missing Last Light private projection"
        }
        return LastLightProjectionCodec.encodePrivate(ownPrivate, playerId)
    }

    override fun decodePublic(bytes: ByteArray): LastLightState =
        LastLightProjectionCodec.decodePublic(bytes)

    override fun decodePlayer(
        publicState: LastLightState,
        privateBytes: ByteArray,
        playerId: PlayerId,
    ): LastLightState {
        require(LastLightProjectionPolicy.toPublic(publicState).state == publicState) {
            "Last Light public projection must be redacted"
        }
        val ownPrivate = LastLightProjectionCodec.decodePrivate(privateBytes, playerId)
        require(LastLightPeerSnapshotValidator.isValid(publicState, ownPrivate, playerId)) {
            "Invalid Last Light peer projection"
        }
        return publicState.copy(privatePerPlayer = mapOf(playerId to ownPrivate).immutableMapSnapshot())
    }
}
