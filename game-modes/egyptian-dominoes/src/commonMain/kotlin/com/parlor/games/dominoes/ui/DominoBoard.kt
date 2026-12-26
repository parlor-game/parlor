package com.parlor.games.dominoes.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.games.dominoes.domain.DominoEnd
import com.parlor.games.dominoes.domain.DominoState
import com.parlor.games.dominoes.resources.Res
import com.parlor.games.dominoes.resources.dom_empty
import com.parlor.games.dominoes.resources.dom_mark_a
import com.parlor.games.dominoes.resources.dom_mark_b
import com.parlor.games.dominoes.resources.dom_table
import com.parlor.games.dominoes.resources.dom_tile
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

private class BoardOrigin(var value: Offset = Offset.Zero)

@Composable
internal fun DominoBoard(
    state: DominoState,
    motion: DominoMotion,
    drag: DominoDrag = remember { DominoDrag() },
    embeddedInFelt: Boolean = false,
    minBoardHeight: androidx.compose.ui.unit.Dp = 200.dp,
    modifier: Modifier = Modifier,
) {
    val layout = remember(state.public.chain) { dominoChainLayout(state.public.chain) }
    val density = LocalDensity.current
    val rail = Color(0xFFD9B76E)
    val title = stringResource(Res.string.dom_table)
    val duration = if (ParlorTheme.reducedMotion) 0 else 280
    val origin = remember(motion) { BoardOrigin() }
    val wellShape = RoundedCornerShape(ParlorTheme.radii.card)
    val frameModifier = if (embeddedInFelt) {
        modifier.fillMaxWidth()
    } else {
        modifier
            .fillMaxWidth()
            .clip(wellShape)
            .background(Brush.radialGradient(listOf(Color(0xFF1F6350), Color(0xFF08342C))))
            .border(2.dp, rail, wellShape)
    }
    Box(frameModifier.semantics { contentDescription = title }) {
        if (!embeddedInFelt) {
            Box(Modifier.matchParentSize().padding(6.dp).border(1.dp, rail.copy(alpha = 0.55f), wellShape))
        }
        BoxWithConstraints(
            if (embeddedInFelt) Modifier.fillMaxWidth() else Modifier.fillMaxWidth().padding(12.dp),
        ) {
            val labelStyle = ParlorTheme.typography.labelSmall
            val markerWidth = rememberTextMeasurer().measure(AnnotatedString("B · 6"), style = labelStyle).size.width +
                with(density) { 18.dp.toPx() }
            val scale = minOf(
                constraints.maxWidth / TABLE_WIDTH,
                (constraints.maxWidth - 2 * markerWidth).coerceAtLeast(1f) / (TABLE_WIDTH - 128f),
            )
            val inset = (constraints.maxWidth - TABLE_WIDTH * scale) / 2
            val minPx = with(density) { minBoardHeight.toPx() }
            val availableHeightPx = if (constraints.hasBoundedHeight) {
                maxOf(constraints.maxHeight.toFloat(), minPx)
            } else {
                minPx
            }
            val top = (availableHeightPx - layout.height * scale).coerceAtLeast(0f) / 2
            val height = with(density) { (layout.height * scale + top * 2).toDp() }
            val poses = layout.poses.mapValues { (_, pose) ->
                DominoFlightPose(Offset(inset + pose.x * scale, pose.y * scale + top), TILE_LONG * scale, pose.angle)
            }
            val updateGeometry = {
                motion.board = poses.mapValues { (_, pose) -> pose.copy(center = pose.center + origin.value) }
            }
            SideEffect { updateGeometry() }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(height)
                    .onGloballyPositioned {
                        origin.value = it.positionInRoot()
                        updateGeometry()
                    },
            ) {
                if (state.public.chain.isEmpty()) {
                    Box(Modifier.matchParentSize().onGloballyPositioned { drag.zones[DominoEnd.Right] = it.boundsInRoot() }
                        .border(3.dp, if (drag.target() != null) rail else Color.Transparent, wellShape))
                    Text(
                        text = stringResource(Res.string.dom_empty),
                        color = Color(0xFFF4E8CB),
                        style = ParlorTheme.typography.headingMedium,
                        modifier = Modifier.align(Alignment.Center).padding(horizontal = ParlorTheme.spacing.l),
                    )
                }
                // A physical chain is spatial, not a sentence: all peers see the same orientation in both locales.
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Box(Modifier.matchParentSize()) {
                        state.public.chain.forEach { placed ->
                            key(placed.tile.id) {
                                val pose = poses.getValue(placed.tile.id)
                                val position by animateOffsetAsState(pose.center, tween(duration))
                                val angle by animateFloatAsState(pose.angle, tween(duration))
                                val label = stringResource(Res.string.dom_tile, placed.left, placed.right)
                                DominoTileFace(
                                    left = placed.left,
                                    right = placed.right,
                                    modifier = Modifier
                                        .size(with(density) { pose.length.toDp() }, with(density) { (pose.length / 2).toDp() })
                                        .graphicsLayer {
                                            translationX = position.x - pose.length / 2
                                            translationY = position.y - pose.length / 4
                                            rotationZ = angle
                                            alpha = if (motion.hiddenBoardTile == placed.tile.id) 0f else 1f
                                        }
                                        .semantics { contentDescription = label },
                                )
                            }
                        }
                    }
                }
                state.public.chain.firstOrNull()?.let { first ->
                    val pose = poses.getValue(first.tile.id)
                    val edge = layout.poses.getValue(first.tile.id).width * scale / 2
                    EndMark(
                        "${stringResource(Res.string.dom_mark_a)} · ${first.left}",
                        pose.center - Offset(edge, 0f), -1, drag, DominoEnd.Left,
                    )
                }
                state.public.chain.lastOrNull()?.let { last ->
                    val pose = poses.getValue(last.tile.id)
                    val tile = layout.poses.getValue(last.tile.id)
                    val direction = layout.tailDirection
                    val edge = if (direction == 0) Offset(0f, tile.height * scale / 2)
                        else Offset(direction * tile.width * scale / 2, 0f)
                    EndMark(
                        "${stringResource(Res.string.dom_mark_b)} · ${last.right}",
                        pose.center + edge, direction, drag, DominoEnd.Right,
                    )
                }
            }
        }
    }
}

@Composable
private fun EndMark(label: String, edge: Offset, direction: Int, drag: DominoDrag, end: DominoEnd) {
    val hovered = drag.target() == end
    val pill = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .layout { measurable, constraints ->
                val pillSize = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                val gap = 2.dp.roundToPx()
                val x = when (direction) {
                    -1 -> edge.x.roundToInt() - pillSize.width - gap
                    1 -> edge.x.roundToInt() + gap
                    else -> edge.x.roundToInt() - pillSize.width / 2
                }
                val y = edge.y.roundToInt() + if (direction == 0) gap else -pillSize.height / 2
                layout(constraints.maxWidth, constraints.maxHeight) {
                    pillSize.place(
                        x.coerceIn(0, (constraints.maxWidth - pillSize.width).coerceAtLeast(0)),
                        y.coerceIn(0, (constraints.maxHeight - pillSize.height).coerceAtLeast(0)),
                    )
                }
            },
    ) {
        // Track the label itself, never the board-sized custom layout that positions it.
        Text(
            text = label,
            modifier = Modifier
                .onGloballyPositioned { drag.zones[end] = it.boundsInRoot() }
                .clip(pill)
                .background(if (hovered) Color(0xFFFFDB8F) else Color(0xB8061C16))
                .border(if (end in drag.legal) 2.dp else 1.dp, Color(0xFFD9B76E), pill)
                .padding(horizontal = 7.dp, vertical = 4.dp),
            color = if (hovered) Color(0xFF061C16) else Color(0xFFFFDB8F),
            style = ParlorTheme.typography.labelSmall,
        )
    }
}
