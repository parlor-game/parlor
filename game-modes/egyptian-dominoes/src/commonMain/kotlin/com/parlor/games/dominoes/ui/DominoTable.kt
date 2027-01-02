package com.parlor.games.dominoes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.parlor.core.ids.PlayerId
import com.parlor.designsystem.backdrop.TablePrint
import com.parlor.designsystem.backdrop.tableScene
import com.parlor.designsystem.components.CatalogArtworkBadge
import com.parlor.designsystem.components.InPlaceBackHandler
import com.parlor.designsystem.components.ParlorCard
import com.parlor.designsystem.components.QuickStartSteps
import com.parlor.designsystem.components.TablePill
import com.parlor.designsystem.icons.ParlorArtwork
import com.parlor.designsystem.localization.asBidiArgument
import com.parlor.designsystem.theme.ForceDarkStatusBar
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.games.dominoes.domain.DominoAction
import com.parlor.games.dominoes.domain.DominoCompetition
import com.parlor.games.dominoes.domain.DominoPhase
import com.parlor.games.dominoes.domain.DominoRules
import com.parlor.games.dominoes.domain.DominoScoring
import com.parlor.games.dominoes.domain.DominoState
import com.parlor.games.dominoes.resources.Res
import com.parlor.games.dominoes.resources.dom_close_help
import com.parlor.games.dominoes.resources.dom_full_rules
import com.parlor.games.dominoes.resources.dom_help
import com.parlor.games.dominoes.resources.dom_hide_details
import com.parlor.games.dominoes.resources.dom_leave
import com.parlor.games.dominoes.resources.dom_quick_start
import com.parlor.games.dominoes.resources.dom_round
import com.parlor.games.dominoes.resources.dom_rules
import com.parlor.games.dominoes.resources.dom_step_one
import com.parlor.games.dominoes.resources.dom_step_three
import com.parlor.games.dominoes.resources.dom_step_two
import com.parlor.games.dominoes.resources.dom_target
import com.parlor.games.dominoes.resources.dom_team_summary
import com.parlor.games.dominoes.resources.dom_title
import com.parlor.games.dominoes.resources.dom_turn_other
import com.parlor.games.dominoes.resources.dom_turn_you
import com.parlor.games.dominoes.resources.dom_your_team
import org.jetbrains.compose.resources.stringResource

private val FeltTableBrush = Brush.radialGradient(
    listOf(Color(0xFF105464), Color(0xFF0D354A), Color(0xFF101E37)),
)

@Composable
fun DominoTable(
    state: DominoState,
    self: PlayerId,
    isHost: Boolean,
    enabled: Boolean,
    privacyEpoch: Long,
    onAction: (DominoAction) -> Unit,
    onLeave: () -> Unit,
    modifier: Modifier = Modifier,
    isPartyMatch: Boolean = false,
) {
    var help by remember(state.public.token, privacyEpoch) { mutableStateOf(false) }
    var visible by remember(state.public.token, privacyEpoch) { mutableStateOf(false) }
    var fullRules by remember(state.public.token, privacyEpoch, help) { mutableStateOf(false) }
    InPlaceBackHandler(help || visible) { if (help) help = false else visible = false }
    val motion = rememberDominoMotion(state, self, privacyEpoch, visible && !help)
    val drag = remember(state.public.token, self, privacyEpoch) { DominoDrag() }
    val spacing = ParlorTheme.spacing
    val compactText = LocalDensity.current.fontScale >= 1.5f

    BoxWithConstraints(modifier.fillMaxSize().onGloballyPositioned { motion.rootOrigin = it.positionInRoot() }) {
        val fullScreenFelt = state.phase == DominoPhase.Playing && !help && !compactText && maxHeight >= FullFeltMinHeight
        if (fullScreenFelt) {
            DominoFullScreenFeltTable(
                state = state,
                self = self,
                enabled = enabled,
                visible = visible,
                motion = motion,
                drag = drag,
                onVisibility = { visible = it },
                onAction = onAction,
                onLeave = onLeave,
                onOpenHelp = { help = true },
            )
        } else {
            DominoFrame(Modifier.fillMaxSize(), "${state.phase.id}:${state.public.token}:$help") {
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(spacing.xs),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    DominoTopAction(
                        text = stringResource(Res.string.dom_leave),
                        onClick = onLeave,
                    )
                    DominoTopAction(
                        text = stringResource(if (help) Res.string.dom_close_help else Res.string.dom_help),
                        accented = help,
                        onClick = { help = !help },
                    )
                }
                if (help) {
                    DominoHelpContent(compactText, fullRules) { fullRules = !fullRules }
                } else {
                    DominoStatusHeader(state, self)
                    if (state.phase == DominoPhase.RoundResult || state.phase == DominoPhase.MatchResult) {
                        DominoResults(state, isHost, enabled, onAction, onLeave, isPartyMatch)
                    }
                    DominoTeams(state, self)
                    DominoBoard(state, motion, drag)
                    if (state.phase == DominoPhase.Playing) {
                        if (DominoRules.usesDraw(state.public.settings, state.players.size)) {
                            DominoStock(state.public.stockCount, motion)
                        }
                        DominoHand(state, self, enabled, visible, motion, { visible = it }, onAction, drag)
                    }
                    // Expanded accessible seat cards must not push the board and current action away.
                    DominoOpponents(state, self, motion)
                }
            }
        }
        DominoDragOverlay(
            drag = drag,
            motion = motion,
            visible = visible,
            help = help,
            enabled = enabled,
            modifier = Modifier.align(AbsoluteAlignment.TopLeft),
        )
        if (!help) DominoFlightOverlay(motion, Modifier.align(AbsoluteAlignment.TopLeft))
    }
}

@Composable
private fun DominoDragOverlay(
    drag: DominoDrag,
    motion: DominoMotion,
    visible: Boolean,
    help: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val visualLiftPx = with(density) { DRAG_TILE_HEIGHT.toPx() / 2f }
    val hitPaddingPx = with(density) { DRAG_HIT_PADDING.toPx() }
    SideEffect {
        if (drag.visualLiftPx != visualLiftPx) drag.visualLiftPx = visualLiftPx
        if (drag.hitPaddingPx != hitPaddingPx) drag.hitPaddingPx = hitPaddingPx
    }
    val active = visible && !help && enabled && motion.flight == null
    if (!active) {
        LaunchedEffect(drag) {
            if (drag.tile != null) drag.clear()
        }
        return
    }
    val tile = drag.tile ?: return
    DominoTileFace(
        left = tile.low,
        right = tile.high,
        modifier = modifier
            .size(DRAG_TILE_WIDTH, DRAG_TILE_HEIGHT)
            .clearAndSetSemantics {}
            .graphicsLayer {
                val local = drag.finger - motion.rootOrigin
                translationX = local.x - size.width / 2f
                translationY = local.y - size.height
                scaleX = 1.1f
                scaleY = 1.1f
            },
        vertical = true,
    )
}

@Composable
private fun DominoFullScreenFeltTable(
    state: DominoState,
    self: PlayerId,
    enabled: Boolean,
    visible: Boolean,
    motion: DominoMotion,
    drag: DominoDrag,
    onVisibility: (Boolean) -> Unit,
    onAction: (DominoAction) -> Unit,
    onLeave: () -> Unit,
    onOpenHelp: () -> Unit,
) {
    ForceDarkStatusBar()
    val scroll = key("${state.phase.id}:${state.public.token}:felt") { rememberScrollState() }
    val railColor = Color(0xFFABC3E8)
    val opponents = remember(state.players, self) { orderedOpponents(state, self) }
    val isMyTurn = state.public.turn == self

    Box(Modifier.fillMaxSize().background(FeltTableBrush).tableScene(TablePrint.Felt, railColor)) {
        Box(
            Modifier
                .matchParentSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(6.dp)
                .border(1.dp, railColor.copy(alpha = 0.28f), RoundedCornerShape(22.dp)),
        )
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Top + WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal,
                    ),
                ),
        ) {
            val safeHeight = maxHeight
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scroll),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = safeHeight),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            DominoTopAction(text = stringResource(Res.string.dom_leave), onFelt = true, onClick = onLeave)
                            DominoTopAction(text = stringResource(Res.string.dom_help), onFelt = true, onClick = onOpenHelp)
                        }

                        DominoFeltScoreStrip(state, self)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            opponents.forEach { opponent ->
                                DominoFeltSeat(state, opponent, motion, Modifier.weight(1f))
                            }
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        val boardHeight = (safeHeight * if (visible) 0.36f else 0.42f).coerceAtLeast(176.dp)
                        DominoBoard(
                            state = state,
                            motion = motion,
                            drag = drag,
                            embeddedInFelt = true,
                            minBoardHeight = boardHeight,
                        )
                        if (DominoRules.usesDraw(state.public.settings, state.players.size)) {
                            DominoStock(state.public.stockCount, motion, onFelt = true)
                        }
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp)
                            .padding(bottom = 10.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (isMyTurn) Color(0xFFE5C698) else Color(0x99111831))
                                .border(
                                    1.dp,
                                    if (isMyTurn) Color(0xFFE5C698) else Color(0x44ABC3E8),
                                    CircleShape,
                                )
                                .padding(horizontal = 14.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (isMyTurn) Color(0xFF111831) else Color(0xFFA7BCE4)),
                            )
                            Text(
                                text = if (isMyTurn) {
                                    stringResource(Res.string.dom_turn_you)
                                } else {
                                    stringResource(Res.string.dom_turn_other, state.name(checkNotNull(state.public.turn)))
                                },
                                color = if (isMyTurn) Color(0xFF111831) else Color(0xFFF6F2E7),
                                style = ParlorTheme.typography.labelMedium,
                                modifier = Modifier.semantics {
                                    heading()
                                    liveRegion = LiveRegionMode.Polite
                                },
                            )
                        }

                        DominoHand(
                            state = state,
                            self = self,
                            enabled = enabled,
                            visible = visible,
                            motion = motion,
                            onVisibility = onVisibility,
                            onAction = onAction,
                            drag = drag,
                            dockedOnFelt = true,
                        )
                    }
                }
            }
        }
    }
}

private fun orderedOpponents(state: DominoState, self: PlayerId): List<PlayerId> {
    val index = state.players.indexOfFirst { it.id == self }
    if (index < 0) return state.players.filter { it.id != self }.map { it.id }
    val size = state.players.size
    return (1 until size).map { offset -> state.players[(index + offset) % size].id }
}

@Composable
private fun DominoFeltScoreStrip(state: DominoState, self: PlayerId) {
    val pill = RoundedCornerShape(16.dp)
    val teams = state.public.settings.competition == DominoCompetition.Teams
    val sides = remember(state.players, state.public.settings) {
        DominoScoring.sides(state.players, state.public.settings).entries.toList()
    }
    val selfSide = remember(sides, self) {
        sides.firstOrNull { self in it.value }?.key ?: self
    }
    Column(
        modifier = Modifier
            .fillMaxWidth().clip(pill)
            .background(Color(0xB8111831))
            .border(1.dp, Color(0x55ABC3E8), pill)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (teams && sides.size == 2) {
                val sideOne = sides[0].key
                val sideTwo = sides[1].key
                val scoreOne = state.public.scores.getValue(sideOne)
                val scoreTwo = state.public.scores.getValue(sideTwo)
                val nameOne = dominoSideName(state, sideOne)
                val nameTwo = dominoSideName(state, sideTwo)
                val selfOnOne = sideOne == selfSide
                val selfOnTwo = sideTwo == selfSide
                val summaryOne = stringResource(Res.string.dom_team_summary, nameOne, scoreOne)
                val summaryTwo = stringResource(Res.string.dom_team_summary, nameTwo, scoreTwo)
                val labelOne = if (selfOnOne) stringResource(Res.string.dom_your_team, summaryOne) else summaryOne
                val labelTwo = if (selfOnTwo) stringResource(Res.string.dom_your_team, summaryTwo) else summaryTwo
                DominoFeltTeamBadge(
                    name = nameOne,
                    score = scoreOne,
                    isSelf = selfOnOne,
                    accent = Color(0xFFE5C698),
                    accessibleDescription = labelOne,
                )
                Text(
                    text = "${stringResource(Res.string.dom_round, state.public.round)} · ${state.public.settings.target}",
                    color = Color(0xFFD6E5DF),
                    style = ParlorTheme.typography.labelSmall,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                DominoFeltTeamBadge(
                    name = nameTwo,
                    score = scoreTwo,
                    isSelf = selfOnTwo,
                    accent = Color(0xFFA7BCE4),
                    accessibleDescription = labelTwo,
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(Res.string.dom_round, state.public.round),
                        color = Color(0xFFE5C698),
                        style = ParlorTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Text(
                        text = "${stringResource(Res.string.dom_target)} · ${state.public.settings.target}",
                        color = Color(0xFFD6E5DF),
                        style = ParlorTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
            }
        }
        if (!teams && sides.isNotEmpty()) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                sides.forEach { (side, _) ->
                    val score = state.public.scores.getValue(side)
                    val isSelf = side == selfSide
                    Text(
                        text = "${dominoSideName(state, side)} $score",
                        color = if (isSelf) Color(0xFFE5C698) else Color(0xFFD6E5DF),
                        style = ParlorTheme.typography.labelSmall.copy(
                            fontWeight = if (isSelf) FontWeight.Bold else FontWeight.Normal,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun DominoFeltTeamBadge(
    name: String,
    score: Int,
    isSelf: Boolean,
    accent: Color,
    accessibleDescription: String,
) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .then(
                if (isSelf) {
                    Modifier
                        .background(accent.copy(alpha = 0.16f))
                        .border(1.5.dp, accent, CircleShape)
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                } else {
                    Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                },
            )
            .clearAndSetSemantics { contentDescription = accessibleDescription },
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(accent))
        Text(
            text = name,
            color = accent,
            style = ParlorTheme.typography.labelSmall,
            maxLines = 1,
        )
        Text(
            text = score.toString(),
            color = accent,
            style = ParlorTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
    }
}

@Composable
private fun DominoHelpContent(compactText: Boolean, fullRules: Boolean, onToggleRules: () -> Unit) {
    val spacing = ParlorTheme.spacing
    if (!compactText) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.m),
        ) {
            CatalogArtworkBadge(
                artwork = ParlorArtwork.Tiles,
                modifier = Modifier.size(56.dp),
            )
            DominoTitle(stringResource(Res.string.dom_title))
        }
    } else {
        DominoTitle(stringResource(Res.string.dom_title))
    }
    ParlorCard(Modifier.fillMaxWidth(), contentPadding = spacing.m) {
        QuickStartSteps(
            stringResource(Res.string.dom_quick_start),
            listOf(
                stringResource(Res.string.dom_step_one),
                stringResource(Res.string.dom_step_two),
                stringResource(Res.string.dom_step_three),
            ),
        )
    }
    DominoTopAction(
        text = stringResource(if (fullRules) Res.string.dom_hide_details else Res.string.dom_full_rules),
        accented = true,
        onClick = onToggleRules,
    )
    if (fullRules) {
        ParlorCard(Modifier.fillMaxWidth(), contentPadding = spacing.m) {
            DominoBody(stringResource(Res.string.dom_rules))
        }
    }
}

@Composable
private fun DominoStatusHeader(state: DominoState, self: PlayerId) {
    val colors = ParlorTheme.colors
    val spacing = ParlorTheme.spacing
    val isMyTurn = state.phase == DominoPhase.Playing && state.public.turn == self
    val shape = RoundedCornerShape(ParlorTheme.radii.card)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (isMyTurn) colors.surfaceHero else colors.surfaceElevated)
            .border(
                ParlorTheme.borders.hairline,
                if (isMyTurn) colors.accentEmber.copy(alpha = 0.45f) else colors.borderSubtle,
                shape,
            )
            .padding(horizontal = spacing.m, vertical = spacing.s),
        horizontalArrangement = Arrangement.spacedBy(spacing.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(spacing.xxs),
        ) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(spacing.s), verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                TablePill(stringResource(Res.string.dom_round, state.public.round), colors.surfaceHigher, colors.textPrimary)
                TablePill(
                    "${stringResource(Res.string.dom_target)} · ${state.public.settings.target}",
                    colors.surfaceHigher, colors.textSecondary,
                )
            }
            if (state.phase == DominoPhase.Playing) {
                Text(
                    text = if (isMyTurn) {
                        stringResource(Res.string.dom_turn_you)
                    } else {
                        stringResource(Res.string.dom_turn_other, state.name(checkNotNull(state.public.turn)))
                    },
                    color = if (isMyTurn) colors.textPrimary else colors.textSecondary,
                    style = ParlorTheme.typography.labelLarge,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
    }
}

internal fun DominoState.name(id: PlayerId): String = players.first { it.id == id }.displayName.asBidiArgument()

private val FullFeltMinHeight = 520.dp
private val DRAG_TILE_WIDTH = 44.dp
private val DRAG_TILE_HEIGHT = 88.dp
private val DRAG_HIT_PADDING = 20.dp
