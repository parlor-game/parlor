package com.parlor.games.lastlight.ui.flow.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.components.InPlaceBackHandler
import com.parlor.designsystem.components.parlorSafeContentPadding
import com.parlor.designsystem.platform.ScreenAwakeEffect
import com.parlor.designsystem.theme.ForceDarkStatusBar
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.designsystem.theme.ThemeMode
import com.parlor.designsystem.tokens.isLight
import com.parlor.games.lastlight.domain.model.CardId
import com.parlor.games.lastlight.domain.model.GamePhase
import com.parlor.games.lastlight.domain.model.GameView
import com.parlor.games.lastlight.ui.PendingAction
import com.parlor.games.lastlight.ui.feedback.LastLightFeedbackEffect
import com.parlor.games.lastlight.ui.game.GameplayScreen
import com.parlor.games.lastlight.ui.game.TableBackdrop
import com.parlor.games.lastlight.ui.theme.LastLightTheme

/** Common recipient-only table for local, host and peer sessions. */
@Composable
internal fun LastLightSessionTable(
    sessionId: String,
    view: GameView,
    isHost: Boolean,
    canSendAction: Boolean,
    pendingAction: PendingAction?,
    privateContentVisible: Boolean,
    canAdvanceRound: Boolean,
    canReturnToLobby: Boolean,
    onPlay: (List<CardId>) -> Unit,
    onChallenge: () -> Unit,
    onNextRound: () -> Unit,
    onReturnToLobby: () -> Unit,
    onRequestLeave: () -> Unit,
    privacyEpoch: Long = 0L,
    isForeground: Boolean = true,
    canToggleAwake: () -> Boolean = { isForeground },
    modifier: Modifier = Modifier,
    connected: Boolean = true,
    celebrateAnyWinner: Boolean = false,
    isPartyMatch: Boolean = false,
    cover: (@Composable () -> Unit)? = null,
) {
    var soundEnabled by rememberSaveable(sessionId) { mutableStateOf(true) }
    var hapticsEnabled by rememberSaveable(sessionId) { mutableStateOf(true) }
    var keepScreenAwake by rememberSaveable(sessionId) { mutableStateOf(false) }
    var optionsOpen by rememberSaveable(sessionId) { mutableStateOf(false) }
    InPlaceBackHandler(optionsOpen) { optionsOpen = false }
    ScreenAwakeEffect(
        sessionId = sessionId,
        enabled = keepScreenAwake && isForeground && connected && view.phase == GamePhase.PLAYING,
    )
    var observedEpoch by remember(sessionId) { mutableLongStateOf(privacyEpoch) }
    var interruptionEpoch by remember(sessionId) { mutableLongStateOf(0L) }
    val effectiveEpoch = interruptionEpoch + if (observedEpoch == privacyEpoch) 0L else 1L
    SideEffect {
        observedEpoch = privacyEpoch
        interruptionEpoch = effectiveEpoch
    }

    // This effect consumes accepted public transitions. It stays mounted across local
    // handoff and is deliberately outside the per-viewer private presentation key.
    LastLightFeedbackEffect(
        sessionKey = sessionId,
        game = view,
        connected = connected,
        foreground = isForeground,
        soundEnabled = soundEnabled,
        hapticsEnabled = hapticsEnabled,
        interruptionEpoch = effectiveEpoch,
        celebrateAnyWinner = celebrateAnyWinner,
    )
    val felt = cover == null && view.phase != GamePhase.FINISHED
    val forceDark = (felt || cover != null) && ParlorTheme.colors.isLight
    ForceDarkStatusBar(enabled = felt || cover != null)
    val themedContent: @Composable () -> Unit = {
        LastLightTheme {
            val tableContent: @Composable () -> Unit = {
                Box(Modifier.fillMaxSize()) {
                    val baseColumnModifier = if (cover != null) {
                        Modifier.fillMaxSize().windowInsetsPadding(
                            WindowInsets.systemBars.union(WindowInsets.displayCutout)
                                .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                        )
                    } else {
                        Modifier.fillMaxSize().parlorSafeContentPadding(0.dp)
                    }
                    Column(modifier = baseColumnModifier.coveredByModal(optionsOpen)) {
                        LastLightTableToolbar(
                            onRequestLeave = onRequestLeave,
                            onOptions = { optionsOpen = true },
                            enabled = isForeground && !optionsOpen,
                        )
                        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                            if (cover != null) {
                                cover()
                            } else {
                                key(sessionId, view.viewerId) {
                                    GameplayScreen(
                                        view = view,
                                        isHost = isHost,
                                        canSendAction = canSendAction && !optionsOpen,
                                        pendingAction = pendingAction,
                                        privateContentVisible = privateContentVisible && isForeground && !optionsOpen,
                                        canAdvanceRound = canAdvanceRound,
                                        canReturnToLobby = canReturnToLobby,
                                        onPlay = onPlay,
                                        onChallenge = onChallenge,
                                        onNextRound = onNextRound,
                                        onReturnToLobby = onReturnToLobby,
                                        privacyEpoch = effectiveEpoch,
                                        isPartyMatch = isPartyMatch,
                                        connected = canSendAction,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }
                    }
                    if (optionsOpen) {
                        BoxWithConstraints(Modifier.fillMaxSize()) {
                            LastLightTableOptions(
                                soundEnabled = soundEnabled,
                                hapticsEnabled = hapticsEnabled,
                                keepScreenAwake = keepScreenAwake,
                                onSoundChanged = { soundEnabled = it },
                                onHapticsChanged = { hapticsEnabled = it },
                                onKeepScreenAwakeChanged = { enabled ->
                                    if (canToggleAwake()) {
                                        keepScreenAwake = enabled
                                    }
                                },
                                onClose = { optionsOpen = false },
                                availableWidth = maxWidth,
                                availableHeight = maxHeight,
                            )
                        }
                    }
                }
            }
            if (cover != null) {
                LastLightCoverBackdrop(modifier.fillMaxSize(), content = tableContent)
            } else {
                TableBackdrop(modifier.fillMaxSize(), felt = felt) { tableContent() }
            }
        }
    }
    if (forceDark) {
        ParlorTheme(themeMode = ThemeMode.Dark, reducedMotion = ParlorTheme.reducedMotion, content = themedContent)
    } else {
        themedContent()
    }
}

private fun Modifier.coveredByModal(modalOpen: Boolean): Modifier =
    focusProperties { canFocus = !modalOpen }
        .then(if (modalOpen) Modifier.clearAndSetSemantics { } else Modifier)

@Composable
private fun LastLightCoverBackdrop(
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .background(ParlorTheme.colors.coverScreen)
            .testTag("game-table-backdrop"),
    ) {
        CompositionLocalProvider(
            LocalContentColor provides ParlorTheme.colors.coverScreenTextPrimary,
        ) {
            content()
        }
    }
}
