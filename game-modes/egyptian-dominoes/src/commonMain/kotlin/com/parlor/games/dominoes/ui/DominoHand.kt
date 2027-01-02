package com.parlor.games.dominoes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.parlor.core.ids.PlayerId
import com.parlor.designsystem.components.EyebrowLabel
import com.parlor.designsystem.components.InPlaceBackHandler
import com.parlor.designsystem.components.libraryFocusOutline
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.games.dominoes.domain.DominoAction
import com.parlor.games.dominoes.domain.DominoEnd
import com.parlor.games.dominoes.domain.DominoRules
import com.parlor.games.dominoes.domain.DominoState
import com.parlor.games.dominoes.domain.DominoTile
import com.parlor.games.dominoes.resources.Res
import com.parlor.games.dominoes.resources.dom_drag_hint
import com.parlor.games.dominoes.resources.dom_draw
import com.parlor.games.dominoes.resources.dom_end_a
import com.parlor.games.dominoes.resources.dom_end_b
import com.parlor.games.dominoes.resources.dom_hand
import com.parlor.games.dominoes.resources.dom_hide
import com.parlor.games.dominoes.resources.dom_open_tile
import com.parlor.games.dominoes.resources.dom_opener
import com.parlor.games.dominoes.resources.dom_pass
import com.parlor.games.dominoes.resources.dom_pick
import com.parlor.games.dominoes.resources.dom_private
import com.parlor.games.dominoes.resources.dom_reveal
import com.parlor.games.dominoes.resources.dom_tile
import com.parlor.games.dominoes.resources.dom_tile_available
import com.parlor.games.dominoes.resources.dom_tile_blocked
import com.parlor.games.dominoes.resources.dom_tile_selected
import org.jetbrains.compose.resources.stringResource

private class TileOrigin(var value: Offset = Offset.Zero)

@Composable
internal fun DominoHand(
    state: DominoState,
    self: PlayerId,
    enabled: Boolean,
    visible: Boolean,
    motion: DominoMotion,
    onVisibility: (Boolean) -> Unit,
    onAction: (DominoAction) -> Unit,
    drag: DominoDrag = remember { DominoDrag() },
    dockedOnFelt: Boolean = false,
) {
    val own = state.privatePerPlayer[self] ?: return
    val canAct = enabled && motion.flight == null
    var selected by remember(state.public.token, state.public.move, visible, motion) { mutableStateOf<Int?>(null) }
    InPlaceBackHandler(selected != null) { selected = null }
    val scroll = rememberScrollState()
    val rackRequester = remember { BringIntoViewRequester() }
    val controlsRequester = remember { BringIntoViewRequester() }
    var previousHandSize by remember(state.public.token) { mutableStateOf(own.hand.size) }
    val haptic = LocalHapticFeedback.current
    val reducedMotion = ParlorTheme.reducedMotion
    val colors = ParlorTheme.colors
    val spacing = ParlorTheme.spacing
    val isMyTurn = state.public.turn == self
    val rackShape = if (dockedOnFelt) {
        RoundedCornerShape(18.dp)
    } else {
        RoundedCornerShape(ParlorTheme.radii.card)
    }
    val rackBackground = when {
        dockedOnFelt -> Color(0xCC111831)
        isMyTurn -> colors.surfaceInset
        else -> colors.surfaceElevated
    }
    val rackBorder = when {
        dockedOnFelt && isMyTurn -> Color(0xFFABC3E8)
        dockedOnFelt -> Color(0xFFABC3E8).copy(alpha = 0.42f)
        isMyTurn -> colors.accentEmber.copy(alpha = 0.45f)
        else -> colors.borderSubtle
    }

    LaunchedEffect(own.hand.size, visible) {
        val drew = own.hand.size > previousHandSize
        previousHandSize = own.hand.size
        if (visible) {
            withFrameNanos { }
            if (drew) {
                if (reducedMotion) scroll.scrollTo(scroll.maxValue) else scroll.animateScrollTo(scroll.maxValue)
            }
            // Revealing a hand must reveal the actual tiles, not just a header below the fold.
            rackRequester.bringIntoView()
        }
    }

    LaunchedEffect(selected, visible) {
        if (visible && selected != null) {
            withFrameNanos { }
            controlsRequester.bringIntoView()
        }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .clip(rackShape)
            .background(rackBackground)
            .border(
                width = if (dockedOnFelt && isMyTurn) 1.5.dp else ParlorTheme.borders.hairline,
                color = rackBorder,
                shape = rackShape,
            )
            .padding(horizontal = spacing.m, vertical = if (dockedOnFelt) 12.dp else spacing.m)
            .onGloballyPositioned {
                motion.rack = DominoFlightPose(
                    it.localToRoot(Offset(it.size.width / 2f, it.size.height / 2f)),
                    it.size.height * .55f,
                    90f,
                )
            },
        verticalArrangement = Arrangement.spacedBy(spacing.s),
    ) {
        DominoHandHeader(
            visible = visible,
            enabled = canAct,
            dockedOnFelt = dockedOnFelt,
            onVisibility = onVisibility,
        )
        when {
            DominoRules.canDraw(state, self) -> DominoButton(stringResource(Res.string.dom_draw), canAct) {
                onAction(DominoAction.Draw(self, state.public.token, state.public.move))
            }
            DominoRules.canPass(state, self) -> DominoButton(stringResource(Res.string.dom_pass), canAct) {
                onAction(DominoAction.Pass(self, state.public.token, state.public.move))
            }
        }
        if (!visible) {
            if (!dockedOnFelt) {
                DominoBody(stringResource(Res.string.dom_private))
            }
        } else {
            val slotShape = RoundedCornerShape(ParlorTheme.radii.subtle)
            Row(
                Modifier
                    .fillMaxWidth()
                    .bringIntoViewRequester(rackRequester)
                    .horizontalScroll(scroll)
                    .padding(vertical = spacing.xs),
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                own.hand.forEach { tile ->
                    key(tile.id) {
                        DominoTileSlot(
                            tile = tile,
                            state = state,
                            self = self,
                            isSelected = selected == tile.id,
                            isMyTurn = isMyTurn,
                            enabled = canAct,
                            slotShape = slotShape,
                            drag = drag,
                            motion = motion,
                            onSelect = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                selected = tile.id
                            },
                            onPlace = { end ->
                                onAction(DominoAction.Place(self, state.public.token, state.public.move, tile.id, end))
                            },
                        )
                    }
                }
            }
            Column(
                modifier = Modifier.fillMaxWidth().bringIntoViewRequester(controlsRequester),
                verticalArrangement = Arrangement.spacedBy(spacing.s),
            ) {
                DominoPlacementControls(
                    chosen = own.hand.firstOrNull { it.id == selected },
                    state = state,
                    self = self,
                    isMyTurn = isMyTurn,
                    enabled = canAct,
                    dockedOnFelt = dockedOnFelt,
                    onAction = onAction,
                )
            }
        }
    }
}

@Composable
private fun DominoHandHeader(
    visible: Boolean,
    enabled: Boolean,
    dockedOnFelt: Boolean,
    onVisibility: (Boolean) -> Unit,
) {
    if (dockedOnFelt) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(Res.string.dom_hand),
                    style = ParlorTheme.typography.labelSmall,
                    color = Color(0xFFABC3E8),
                )
                if (!visible) {
                    Text(
                        text = stringResource(Res.string.dom_private),
                        style = ParlorTheme.typography.bodySmall,
                        color = Color(0xFFD6E5DF),
                    )
                }
            }
            DominoTopAction(
                text = stringResource(if (visible) Res.string.dom_hide else Res.string.dom_reveal),
                icon = ParlorIcons.Eye,
                accented = !visible,
                enabled = enabled || visible,
                onFelt = true,
                onClick = { onVisibility(!visible) },
            )
        }
        return
    }
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.xs),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        EyebrowLabel(text = stringResource(Res.string.dom_hand))
        DominoTopAction(
            text = stringResource(if (visible) Res.string.dom_hide else Res.string.dom_reveal),
            icon = ParlorIcons.Eye,
            accented = !visible,
            enabled = enabled || visible,
            onFelt = false,
            onClick = { onVisibility(!visible) },
        )
    }
}

@Composable
private fun DominoTileSlot(
    tile: DominoTile,
    state: DominoState,
    self: PlayerId,
    isSelected: Boolean,
    isMyTurn: Boolean,
    enabled: Boolean,
    slotShape: RoundedCornerShape,
    drag: DominoDrag,
    motion: DominoMotion,
    onSelect: () -> Unit,
    onPlace: (DominoEnd) -> Unit,
) {
    val colors = ParlorTheme.colors
    val ends = DominoRules.playableEnds(state, self, tile)
    val playable = ends.isNotEmpty()
    val label = stringResource(Res.string.dom_tile, tile.low, tile.high)
    val status = stringResource(
        when {
            isSelected -> Res.string.dom_tile_selected
            playable -> Res.string.dom_tile_available
            else -> Res.string.dom_tile_blocked
        },
    )
    val slotBackground = when {
        isSelected -> colors.accentEmber.copy(alpha = 0.18f)
        playable -> colors.surfaceHigher.copy(alpha = 0.65f)
        else -> colors.surfaceInset.copy(alpha = 0.55f)
    }
    val slotBorder = when {
        isSelected -> colors.accentEmber
        playable -> colors.accentEmber.copy(alpha = 0.55f)
        else -> colors.borderSubtle.copy(alpha = 0.45f)
    }
    Box(
        Modifier
            .size(52.dp, 100.dp)
            .clip(slotShape)
            .background(slotBackground)
            .libraryFocusOutline(slotShape)
            .border(if (isSelected) 2.dp else 1.dp, slotBorder, slotShape)
            .tileDrag(drag, tile, ends, enabled, onPlace)
            .selectable(isSelected, enabled = enabled && playable, role = Role.RadioButton, onClick = onSelect)
            .semantics {
                contentDescription = label
                stateDescription = status
            },
        contentAlignment = Alignment.Center,
    ) {
        DominoTileFace(
            left = tile.low,
            right = tile.high,
            modifier = Modifier
                .size(42.dp, 84.dp)
                .onGloballyPositioned {
                    motion.hand[tile.id] = DominoFlightPose(
                        it.localToRoot(Offset(it.size.width / 2f, it.size.height / 2f)),
                        it.size.height.toFloat(),
                        90f,
                    )
                }
                .graphicsLayer {
                    translationY = if (playable) -4.dp.toPx() else 0f
                    alpha = when {
                        motion.hiddenHandTile == tile.id || drag.tile == tile -> 0f
                        !playable && isMyTurn -> 0.55f
                        else -> 1f
                    }
                },
            vertical = true,
        )
        if (isSelected) {
            Icon(
                imageVector = ParlorIcons.Check,
                contentDescription = null,
                tint = colors.textOnAccent,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(3.dp)
                    .size(16.dp)
                    .background(colors.accentEmber, CircleShape)
                    .padding(2.dp),
            )
        }
    }
}

@Composable
private fun DominoPlacementControls(
    chosen: DominoTile?,
    state: DominoState,
    self: PlayerId,
    isMyTurn: Boolean,
    enabled: Boolean,
    dockedOnFelt: Boolean,
    onAction: (DominoAction) -> Unit,
) {
    if (chosen != null) {
        val tileDescription = stringResource(Res.string.dom_tile, chosen.low, chosen.high)
        DominoRules.playableEnds(state, self, chosen).forEach { end ->
            val label = when {
                state.public.chain.isEmpty() -> stringResource(Res.string.dom_open_tile)
                end == DominoEnd.Left -> stringResource(Res.string.dom_end_a, state.public.chain.first().left)
                else -> stringResource(Res.string.dom_end_b, state.public.chain.last().right)
            }
            DominoButton(
                text = label,
                enabled = enabled,
                tile = "${chosen.low}–${chosen.high}",
                tileDescription = tileDescription,
            ) {
                onAction(DominoAction.Place(self, state.public.token, state.public.move, chosen.id, end))
            }
        }
    } else if (isMyTurn && DominoRules.hasMove(state, self)) {
        PlacementHint(state, self, dockedOnFelt)
    }
}

@Composable
private fun PlacementHint(state: DominoState, self: PlayerId, dockedOnFelt: Boolean) {
    val opening = state.privatePerPlayer[self]?.requiredOpening
    val hintColor = if (dockedOnFelt) Color(0xFFD6E5DF) else ParlorTheme.colors.textSecondary
    DominoBody(
        text = stringResource(if (opening != null) Res.string.dom_opener else Res.string.dom_pick),
        color = hintColor,
    )
    if (state.public.chain.isNotEmpty() && DominoRules.hasMove(state, self)) {
        DominoBody(
            text = stringResource(Res.string.dom_drag_hint),
            color = hintColor,
        )
    }
}

@Composable
private fun Modifier.tileDrag(
    drag: DominoDrag,
    tile: DominoTile,
    ends: Set<DominoEnd>,
    enabled: Boolean,
    onPlace: (DominoEnd) -> Unit,
): Modifier {
    if (!enabled || ends.isEmpty()) return this
    val origin = remember(tile.id) { TileOrigin() }
    val currentEnds by rememberUpdatedState(ends)
    val place by rememberUpdatedState(onPlace)
    LaunchedEffect(drag, tile.id, ends) {
        if (drag.tile?.id == tile.id) drag.legal = ends
    }
    DisposableEffect(drag, tile.id) {
        onDispose {
            if (drag.tile?.id == tile.id) drag.clear()
        }
    }
    return onGloballyPositioned { origin.value = it.positionInRoot() }.pointerInput(drag, tile.id) {
        // Leave horizontal swipes to the scrollable rack. After lift, track both axes.
        detectDragGestures(
            orientationLock = Orientation.Vertical,
            onDragStart = { _, change, _ ->
                val activeEnds = currentEnds
                if (activeEnds.isNotEmpty()) {
                    drag.tile = tile
                    drag.legal = activeEnds
                    drag.finger = origin.value + change.position
                }
            },
            onDragCancel = {
                if (drag.tile?.id == tile.id) drag.clear()
            },
            onDragEnd = {
                if (drag.tile?.id == tile.id) {
                    val end = drag.hoveredEnd
                    drag.clear()
                    if (end != null) place(end)
                }
            },
        ) { change, _ ->
            change.consume()
            if (drag.tile?.id == tile.id) {
                drag.finger = origin.value + change.position
            }
        }
    }
}

@Stable
internal class DominoDrag {
    var tile by mutableStateOf<DominoTile?>(null)
    var finger by mutableStateOf(Offset.Zero)
    var legal by mutableStateOf(emptySet<DominoEnd>())
    var visualLiftPx by mutableFloatStateOf(0f)
    var hitPaddingPx by mutableFloatStateOf(0f)
    val zones = mutableStateMapOf<DominoEnd, Rect>()

    val hoveredEnd: DominoEnd? by derivedStateOf {
        if (tile == null || legal.isEmpty()) return@derivedStateOf null
        val visualCenter = Offset(finger.x, finger.y - visualLiftPx)
        bestZoneMatch(finger, hitPaddingPx) ?: bestZoneMatch(visualCenter, hitPaddingPx)
    }

    fun target(): DominoEnd? = hoveredEnd

    fun clear() {
        tile = null
        legal = emptySet()
    }

    private fun bestZoneMatch(point: Offset, padding: Float): DominoEnd? {
        var bestEnd: DominoEnd? = null
        var bestDistanceSq = Float.POSITIVE_INFINITY
        for (end in legal) {
            val rect = zones[end] ?: continue
            if (rect.inflate(padding).contains(point)) {
                val dx = point.x - rect.center.x
                val dy = point.y - rect.center.y
                val distSq = dx * dx + dy * dy
                if (distSq < bestDistanceSq) {
                    bestDistanceSq = distSq
                    bestEnd = end
                }
            }
        }
        return bestEnd
    }
}
