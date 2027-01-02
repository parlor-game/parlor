// Adapted from PartyDeck Standard, commit df649e6c896203bdf93130f6497e229757d5da30.
package com.parlor.games.lastlight.ui.game

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.components.InPlaceBackHandler
import com.parlor.designsystem.localization.asBidiArgument
import com.parlor.games.lastlight.domain.model.CardId
import com.parlor.games.lastlight.domain.model.GamePhase
import com.parlor.games.lastlight.domain.model.GameView
import com.parlor.games.lastlight.resources.Res
import com.parlor.games.lastlight.resources.game_challenge_player
import com.parlor.games.lastlight.resources.game_claim_preview
import com.parlor.games.lastlight.resources.game_empty_hand_safe
import com.parlor.games.lastlight.resources.game_empty_hand_title
import com.parlor.games.lastlight.resources.game_forced_instruction
import com.parlor.games.lastlight.resources.game_forced_title
import com.parlor.games.lastlight.resources.game_last_play_pending
import com.parlor.games.lastlight.resources.game_play_cards
import com.parlor.games.lastlight.resources.game_select_to_play
import com.parlor.games.lastlight.resources.game_sending_challenge
import com.parlor.games.lastlight.resources.game_sending_play
import com.parlor.games.lastlight.resources.game_spectating_detail
import com.parlor.games.lastlight.resources.game_spectating_title
import com.parlor.games.lastlight.resources.game_unknown_spectator
import com.parlor.games.lastlight.resources.game_waiting_connection
import com.parlor.games.lastlight.resources.game_waiting_player
import com.parlor.games.lastlight.resources.game_wild_matches
import com.parlor.games.lastlight.ui.PendingAction
import com.parlor.games.lastlight.ui.theme.DeckButton
import com.parlor.games.lastlight.ui.theme.LastLightColors
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private val DockLedgeShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
private val DockLedgeBrush = Brush.verticalGradient(listOf(Color(0xFF30203E), Color(0xFF1A112B)))
private val ChallengeButtonShape = RoundedCornerShape(28.dp)

/**
 * A presentation of a recipient-specific view. No authority state, transport, RNG, or platform API
 * is accepted here. Insets, session errors, navigation, and authentication belong to the shell.
 */
@Composable
fun GameplayScreen(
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
    privacyEpoch: Long = 0,
    isPartyMatch: Boolean = false,
    connected: Boolean = canSendAction,
    modifier: Modifier = Modifier,
) {
    val largeText = LocalDensity.current.fontScale >= 1.3f
    var selectedIds by remember(view.viewerId, view.roundNumber) { mutableStateOf(emptySet<CardId>()) }
    // Reveal state never survives screen recreation, route changes, a new round, or a change of viewer.
    var handConcealed by remember(view.viewerId, view.roundNumber) { mutableStateOf(true) }
    var seenPrivacyEpoch by remember(view.viewerId) { mutableStateOf(privacyEpoch) }
    var limitReached by remember(view.viewerId, view.roundNumber) { mutableStateOf(false) }
    val privacyChanged = seenPrivacyEpoch != privacyEpoch
    val handShown = privateContentVisible && !privacyChanged && !handConcealed
    val availableIds = remember(view.yourHand) { view.yourHand.mapTo(mutableSetOf()) { it.id } }
    val safeSelection = remember(selectedIds, availableIds) { selectedIds.intersect(availableIds) }
    val selectionLimit = view.availableActions.maxPlayableCards.takeIf { it > 0 } ?: 3
    val actionEnabled = canSendAction && pendingAction == null
    val canSelect = canSelectCards(view, handShown, actionEnabled)
    InPlaceBackHandler(handShown) {
        handConcealed = true
        selectedIds = emptySet()
        limitReached = false
    }

    LaunchedEffect(privacyEpoch, privateContentVisible) {
        if (privacyChanged || !privateContentVisible) {
            handConcealed = true
            selectedIds = emptySet()
            limitReached = false
        }
        seenPrivacyEpoch = privacyEpoch
    }
    LaunchedEffect(view.yourHand, view.phase) {
        selectedIds = if (view.phase == GamePhase.PLAYING) selectedIds.intersect(availableIds) else emptySet()
        if (view.phase != GamePhase.PLAYING) handConcealed = true
        limitReached = false
    }

    val tableBody: @Composable (Modifier) -> Unit = { containerModifier ->
        BoxWithConstraints(
            modifier = containerModifier.fillMaxSize().testTag("game-table").semantics { isTraversalGroup = true },
            contentAlignment = Alignment.TopCenter,
        ) {
            val compactHeight = maxHeight < 660.dp && !largeText
            val split = maxWidth >= 720.dp && maxHeight >= 260.dp && !largeText
            val sectionWidth = if (split) maxWidth / 2 else maxWidth
            val barMaxWidth = (sectionWidth - 40.dp).coerceAtLeast(0.dp)
            when (view.phase) {
                GamePhase.ROUND_ENDED -> RoundResultScreen(
                    view = view,
                    isHost = isHost,
                    canSendAction = actionEnabled,
                    canAdvanceRound = canAdvanceRound,
                    pendingAction = pendingAction,
                    largeText = largeText,
                    onNextRound = onNextRound,
                    modifier = Modifier.widthIn(max = 620.dp),
                )
                GamePhase.FINISHED -> MatchResultScreen(
                    view = view,
                    isHost = isHost,
                    canSendAction = actionEnabled,
                    canReturnToLobby = canReturnToLobby,
                    pendingAction = pendingAction,
                    largeText = largeText,
                    onReturnToLobby = onReturnToLobby,
                    isPartyMatch = isPartyMatch,
                )
                GamePhase.PLAYING -> PlayingLayout(
                    view = view,
                    largeText = largeText,
                    availableWidth = maxWidth,
                    availableHeight = maxHeight,
                    hand = {
                        GameplayHandSlot(
                            view = view,
                            selectedIds = if (handShown) safeSelection else emptySet(),
                            selectionLimit = selectionLimit,
                            handShown = handShown,
                            canReveal = privateContentVisible && !privacyChanged,
                            canSelect = canSelect,
                            largeText = largeText,
                            compactHeight = compactHeight,
                            limitReached = limitReached,
                            availableWidth = sectionWidth,
                            availableIds = availableIds,
                            onSelectionChanged = { nextSelection, nextLimitReached ->
                                selectedIds = nextSelection
                                limitReached = nextLimitReached
                            },
                            onHide = {
                                handConcealed = true
                                selectedIds = emptySet()
                                limitReached = false
                            },
                            onShow = {
                                if (privateContentVisible && !privacyChanged) handConcealed = false
                            },
                        )
                    },
                    actions = {
                        GameActions(
                            view = view,
                            selectedIds = if (handShown) safeSelection else emptySet(),
                            canSendAction = actionEnabled,
                            connected = connected,
                            pendingAction = pendingAction,
                            largeText = largeText,
                            compact = compactHeight,
                            barMaxWidth = barMaxWidth,
                            onPlay = { onPlay(view.yourHand.filter { it.id in safeSelection }.map { it.id }) },
                            onChallenge = onChallenge,
                        )
                    },
                )
            }
        }
    }
    if (LocalTableBackdropPresent.current) {
        tableBody(modifier)
    } else {
        TableBackdrop(modifier.fillMaxSize(), felt = view.phase != GamePhase.FINISHED) {
            tableBody(Modifier)
        }
    }
}

private fun canSelectCards(view: GameView, handShown: Boolean, actionEnabled: Boolean): Boolean =
    handShown && actionEnabled && view.availableActions.canPlay

@Composable
private fun GameplayHandSlot(
    view: GameView,
    selectedIds: Set<CardId>,
    selectionLimit: Int,
    handShown: Boolean,
    canReveal: Boolean,
    canSelect: Boolean,
    largeText: Boolean,
    compactHeight: Boolean,
    limitReached: Boolean,
    availableWidth: Dp,
    availableIds: Set<CardId>,
    onSelectionChanged: (Set<CardId>, Boolean) -> Unit,
    onHide: () -> Unit,
    onShow: () -> Unit,
) {
    val viewer = view.players.firstOrNull { it.id == view.viewerId }
    when {
        viewer == null || viewer.eliminated -> SpectatorMessage(viewer == null)
        view.yourHand.isEmpty() -> EmptyHandMessage(view.latestClaim?.playerId == view.viewerId)
        view.forcedChallenge && view.availableActions.canChallenge -> Unit
        else -> PrivateHand(
            cards = view.yourHand,
            selectedIds = selectedIds,
            selectionLimit = selectionLimit,
            shown = handShown,
            canReveal = canReveal,
            canSelect = canSelect,
            largeText = largeText,
            compact = compactHeight,
            selectionLimitReached = handShown && limitReached,
            availableWidth = availableWidth,
            onToggle = { id ->
                if (canSelect && id in availableIds) {
                    when {
                        id in selectedIds -> onSelectionChanged(selectedIds - id, false)
                        selectedIds.size < selectionLimit -> onSelectionChanged(selectedIds + id, false)
                        else -> onSelectionChanged(selectedIds, true)
                    }
                }
            },
            onHide = onHide,
            onShow = onShow,
        )
    }
}

@Composable
private fun PlayingLayout(
    view: GameView,
    largeText: Boolean,
    availableWidth: Dp,
    availableHeight: Dp,
    hand: @Composable () -> Unit,
    actions: @Composable () -> Unit,
) {
    val split = availableWidth >= 720.dp && availableHeight >= 260.dp && !largeText
    val scrollEverything = largeText || availableHeight < 520.dp
    val compact = availableHeight < 660.dp
    val tableWidth = if (split) availableWidth / 2 else availableWidth
    when {
        split -> Row(Modifier.fillMaxSize().padding(vertical = 12.dp)) {
            PublicGameTable(
                view,
                largeText = false,
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                compact = compact,
                availableWidth = tableWidth,
            )
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                hand()
                actions()
            }
        }
        scrollEverything -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            if (largeText) {
                PublicGameTable(
                    view,
                    largeText = true,
                    modifier = Modifier.padding(top = 12.dp),
                    availableWidth = tableWidth,
                    primaryContent = {
                        hand()
                        actions()
                    },
                )
            } else {
                PublicGameTable(
                    view,
                    largeText = false,
                    modifier = Modifier.padding(top = 12.dp),
                    compact = true,
                    availableWidth = tableWidth,
                )
                Spacer(Modifier.height(24.dp))
                hand()
                actions()
            }
        }
        else -> Column(Modifier.fillMaxSize()) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val publicHeight = maxHeight
                PublicGameTable(
                    view,
                    largeText = false,
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                        .heightIn(min = publicHeight).padding(vertical = if (compact) 0.dp else 6.dp),
                    // Reserve space for the claim and help below two rows of public card fans.
                    compact = compact || publicHeight < 480.dp ||
                        (publicHeight < 580.dp && (view.players.size > 3 || (view.latestClaim == null && maxWidth < 392.dp))),
                    availableWidth = maxWidth,
                )
            }
            Column(
                Modifier.fillMaxWidth()
                    .background(DockLedgeBrush, DockLedgeShape)
                    .border(1.dp, Color(0x5CE2A66E), DockLedgeShape)
                    .padding(top = 12.dp),
            ) {
                hand()
                actions()
            }
        }
    }
}

@Composable
private fun GameActions(
    view: GameView,
    selectedIds: Set<CardId>,
    canSendAction: Boolean,
    connected: Boolean,
    pendingAction: PendingAction?,
    largeText: Boolean,
    compact: Boolean,
    barMaxWidth: Dp,
    onPlay: () -> Unit,
    onChallenge: () -> Unit,
) {
    val canPlay = view.availableActions.canPlay
    val canChallenge = view.availableActions.canChallenge && view.latestClaim != null
    val forced = view.forcedChallenge && canChallenge
    val claimantName = playerName(view, view.latestClaim?.playerId).asBidiArgument()
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = if (compact) 6.dp else 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        when {
            forced -> ForcedChallengeActions(
                claimantName = claimantName,
                canSendAction = canSendAction,
                pendingChallenge = pendingAction == PendingAction.CHALLENGE,
                onChallenge = onChallenge,
            )
            canPlay || canChallenge -> {
                if (!compact) Text(
                    text = if (selectedIds.isNotEmpty()) {
                        stringResource(Res.string.game_claim_preview, rankClaim(view.tableRank, selectedIds.size))
                    } else stringResource(Res.string.game_wild_matches),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selectedIds.isNotEmpty()) LastLightColors.Citron else Color(0xFFB59680),
                )
                PlayAndChallengeBar(
                    canPlay = canPlay,
                    canChallenge = canChallenge,
                    selectedCount = selectedIds.size,
                    maxPlayableCards = view.availableActions.maxPlayableCards,
                    claimantName = claimantName,
                    canSendAction = canSendAction,
                    pendingAction = pendingAction,
                    largeText = largeText,
                    barMaxWidth = barMaxWidth,
                    onPlay = onPlay,
                    onChallenge = onChallenge,
                )
            }
            else -> {
                val ownTurn = view.viewerId != null && view.turnPlayerId == view.viewerId
                Text(
                    text = if (!connected || ownTurn) stringResource(Res.string.game_waiting_connection)
                    else stringResource(Res.string.game_waiting_player, playerName(view, view.turnPlayerId).asBidiArgument()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = LastLightColors.Muted,
                )
            }
        }
    }
}

@Composable
private fun ForcedChallengeActions(
    claimantName: String,
    canSendAction: Boolean,
    pendingChallenge: Boolean,
    onChallenge: () -> Unit,
) {
    Text(
        stringResource(Res.string.game_forced_title),
        style = MaterialTheme.typography.headlineSmall,
        color = LastLightColors.Copper,
        modifier = Modifier.semantics { heading() },
    )
    Text(
        stringResource(Res.string.game_forced_instruction, claimantName),
        style = MaterialTheme.typography.bodyMedium,
        color = LastLightColors.Paper,
    )
    DeckButton(
        text = if (pendingChallenge) stringResource(Res.string.game_sending_challenge)
        else stringResource(Res.string.game_challenge_player, claimantName),
        onClick = onChallenge,
        enabled = canSendAction,
        challenge = true,
        modifier = Modifier.fillMaxWidth().testTag("game-challenge"),
    )
}

@Composable
private fun PlayAndChallengeBar(
    canPlay: Boolean,
    canChallenge: Boolean,
    selectedCount: Int,
    maxPlayableCards: Int,
    claimantName: String,
    canSendAction: Boolean,
    pendingAction: PendingAction?,
    largeText: Boolean,
    barMaxWidth: Dp,
    onPlay: () -> Unit,
    onChallenge: () -> Unit,
) {
    val stacked = largeText || barMaxWidth < 310.dp
    val play: @Composable (Modifier) -> Unit = { buttonModifier ->
        if (canPlay) {
            val label = when {
                pendingAction == PendingAction.PLAY_CARDS -> stringResource(Res.string.game_sending_play)
                selectedCount == 0 -> stringResource(Res.string.game_select_to_play)
                else -> pluralStringResource(Res.plurals.game_play_cards, selectedCount, selectedCount)
            }
            DeckButton(
                text = label,
                onClick = onPlay,
                enabled = canSendAction && selectedCount in 1..maxPlayableCards,
                modifier = buttonModifier.testTag("game-play"),
            )
        }
    }
    val challenge: @Composable (Modifier) -> Unit = { buttonModifier ->
        if (canChallenge) {
            ChallengeButton(
                text = if (pendingAction == PendingAction.CHALLENGE) stringResource(Res.string.game_sending_challenge)
                else stringResource(Res.string.game_challenge_player, claimantName),
                enabled = canSendAction,
                onClick = onChallenge,
                maxLabelLines = if (stacked) Int.MAX_VALUE else 2,
                modifier = buttonModifier,
            )
        }
    }
    if (stacked) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            play(Modifier.fillMaxWidth())
            challenge(Modifier.fillMaxWidth())
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            play(Modifier.weight(1f).fillMaxHeight())
            challenge(Modifier.weight(1f).fillMaxHeight())
        }
    }
}

@Composable
private fun ChallengeButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
    maxLabelLines: Int,
    modifier: Modifier = Modifier,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 56.dp).testTag("game-challenge"),
        shape = ChallengeButtonShape,
        border = BorderStroke(1.dp, if (enabled) Color(0xFFC97858) else LastLightColors.Divider),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = Color(0xFF8A254C),
            contentColor = Color(0xFFFFE7D2),
            disabledContentColor = LastLightColors.Muted,
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center,
            maxLines = maxLabelLines,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun EmptyHandMessage(latestClaimPending: Boolean) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(Res.string.game_empty_hand_title), style = MaterialTheme.typography.headlineSmall)
        Text(
            stringResource(if (latestClaimPending) Res.string.game_last_play_pending else Res.string.game_empty_hand_safe),
            style = MaterialTheme.typography.bodyMedium,
            color = LastLightColors.Muted,
        )
    }
}

@Composable
private fun SpectatorMessage(unknownViewer: Boolean) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(Res.string.game_spectating_title), style = MaterialTheme.typography.headlineSmall)
        Text(
            stringResource(if (unknownViewer) Res.string.game_unknown_spectator else Res.string.game_spectating_detail),
            style = MaterialTheme.typography.bodyMedium,
            color = LastLightColors.Muted,
        )
    }
}
