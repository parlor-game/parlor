package com.parlor.sdk.codec

import com.parlor.core.ids.PlayerId
import com.parlor.engine.action.GameAction
import com.parlor.engine.state.GameState

/**
 * Game-owned wire codec for multiplayer commands and viewer-scoped projections.
 *
 * Implementations must serialize only the public slice in [encodePublic] and
 * only [playerId]'s private slice in [encodePrivate], never host-only state or
 * another player's private data.
 */
interface GameWireCodec<S : GameState, A : GameAction> {
    fun encodeAction(action: A): ByteArray
    fun decodeAction(bytes: ByteArray): A
    fun encodePublic(state: S): ByteArray
    fun encodePrivate(state: S, playerId: PlayerId): ByteArray
    fun decodePublic(bytes: ByteArray): S
    fun decodePlayer(publicState: S, privateBytes: ByteArray, playerId: PlayerId): S
}
