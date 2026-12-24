package com.parlor.games.whodunit

import com.parlor.sdk.local.LocalSessionStartRequest

/** Single-device play modes evaluated by [WhodunitPlayModePolicy]. */
enum class WhodunitLocalMode {
    PassAndPlay,
    Solo,
}

/**
 * Shipping entry policy for Whodunit's single-device flow.
 *
 * Whodunit needs several independently controlled players and private hand-off
 * screens. A single-person Solo session therefore is not a supported product
 * mode. Keep this rule outside Compose so callers cannot bypass it by invoking
 * the game flow directly.
 */
object WhodunitPlayModePolicy {
    internal const val LEGACY_PASS_AND_PLAY_TAG: String = "PassAndPlay"

    fun supportsLocalEntry(mode: WhodunitLocalMode): Boolean =
        mode == WhodunitLocalMode.PassAndPlay

    fun supportsLocalPlayModeTag(playModeTag: String?): Boolean =
        playModeTag == null ||
            playModeTag == LocalSessionStartRequest.PASS_AND_PLAY_TAG ||
            playModeTag == LEGACY_PASS_AND_PLAY_TAG
}
