package com.parlor.sdk.codec

/** Shared payload byte ceilings for game commands, projections, and authority snapshots. */
object SdkWireBounds {
    const val MAX_PROTOCOL_COMMAND_BYTES: Int = 32_768
    const val MAX_PROTOCOL_SNAPSHOT_BYTES: Int = 262_144
    const val DEFAULT_GAME_COMMAND_BYTES: Int = 2_048
    const val DEFAULT_GAME_PROJECTION_BYTES: Int = 32_768
    const val DEFAULT_AUTHORITY_SNAPSHOT_BYTES: Int = 1_048_576
}
