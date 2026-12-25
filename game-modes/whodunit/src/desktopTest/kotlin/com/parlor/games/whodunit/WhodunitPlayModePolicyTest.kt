package com.parlor.games.whodunit

import assertk.assertThat
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import com.parlor.sdk.local.LocalSessionStartRequest
import kotlin.test.Test

class WhodunitPlayModePolicyTest {
    @Test
    fun only_pass_and_play_can_enter_the_local_game_flow() {
        assertThat(
            WhodunitPlayModePolicy.supportsLocalEntry(WhodunitLocalMode.PassAndPlay),
        ).isTrue()
        assertThat(
            WhodunitPlayModePolicy.supportsLocalEntry(WhodunitLocalMode.Solo),
        ).isFalse()
        assertThat(
            WhodunitPlayModePolicy.supportsLocalPlayModeTag(LocalSessionStartRequest.PASS_AND_PLAY_TAG),
        ).isTrue()
        assertThat(
            WhodunitPlayModePolicy.supportsLocalPlayModeTag(WhodunitPlayModePolicy.LEGACY_PASS_AND_PLAY_TAG),
        ).isTrue()
        assertThat(
            WhodunitPlayModePolicy.supportsLocalPlayModeTag(null),
        ).isTrue()
        assertThat(
            WhodunitPlayModePolicy.supportsLocalPlayModeTag("Solo"),
        ).isFalse()
        assertThat(
            WhodunitPlayModePolicy.supportsLocalPlayModeTag("solo"),
        ).isFalse()
    }
}
