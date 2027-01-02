// Adapted from PartyDeck Standard, commit df649e6c896203bdf93130f6497e229757d5da30.
package com.parlor.games.lastlight.ui.game

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.games.lastlight.domain.model.Card
import com.parlor.games.lastlight.domain.model.CardId
import com.parlor.games.lastlight.resources.Res
import com.parlor.games.lastlight.resources.game_card_count
import com.parlor.games.lastlight.resources.game_card_description
import com.parlor.games.lastlight.resources.game_card_selected
import com.parlor.games.lastlight.resources.game_card_unselected
import com.parlor.games.lastlight.resources.game_deselect_card
import com.parlor.games.lastlight.resources.game_hand_hidden
import com.parlor.games.lastlight.resources.game_hand_hidden_detail
import com.parlor.games.lastlight.resources.game_hand_scroll
import com.parlor.games.lastlight.resources.game_hide_hand
import com.parlor.games.lastlight.resources.game_select_card
import com.parlor.games.lastlight.resources.game_selected_count
import com.parlor.games.lastlight.resources.game_selection_limit
import com.parlor.games.lastlight.resources.game_show_hand
import com.parlor.games.lastlight.resources.game_your_hand
import com.parlor.games.lastlight.ui.theme.DeckButton
import com.parlor.games.lastlight.ui.theme.LastLightColors
import com.parlor.games.lastlight.ui.theme.LocalReduceMotion
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private val PillShape = RoundedCornerShape(999.dp)
private val HandCardBorderShape = RoundedCornerShape(12.dp)
private val LargeCardShape = RoundedCornerShape(14.dp)
private val SleeveShape = RoundedCornerShape(18.dp)
private val EnabledSleeveBrush = Brush.horizontalGradient(listOf(Color(0xFF45233C), Color(0xFF331D38)))
private val DisabledSleeveBrush = Brush.horizontalGradient(listOf(Color(0xFF30203E), Color(0xFF291835)))

@Composable
internal fun PrivateHand(
    cards: List<Card>,
    selectedIds: Set<CardId>,
    selectionLimit: Int,
    shown: Boolean,
    canReveal: Boolean,
    canSelect: Boolean,
    largeText: Boolean,
    compact: Boolean,
    selectionLimitReached: Boolean,
    onToggle: (CardId) -> Unit,
    onHide: () -> Unit,
    onShow: () -> Unit,
    modifier: Modifier = Modifier,
    availableWidth: Dp? = null,
) {
    Column(modifier.testTag("game-hand")) {
        val countLabel = if (shown && canSelect) {
            stringResource(Res.string.game_selected_count, selectedIds.size, selectionLimit)
        } else {
            pluralStringResource(Res.plurals.game_card_count, cards.size, cards.size)
        }
        val hide: @Composable () -> Unit = {
            if (shown) {
                TextButton(
                    onClick = onHide,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("game-hide-hand"),
                    shape = PillShape,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(
                        stringResource(Res.string.game_hide_hand),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFFF3CFA6),
                    )
                }
            }
        }
        if (largeText) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                Text(
                    stringResource(Res.string.game_your_hand),
                    style = MaterialTheme.typography.titleSmall,
                    color = LastLightColors.Paper,
                )
                Text(
                    text = countLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = LastLightColors.Muted,
                )
                hide()
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        stringResource(Res.string.game_your_hand),
                        style = MaterialTheme.typography.titleSmall,
                        color = LastLightColors.Paper,
                    )
                    Text(
                        text = countLabel,
                        modifier = Modifier
                            .clip(PillShape)
                            .background(Color(0xFF371D44))
                            .border(1.dp, Color(0x4DFFA289), PillShape)
                            .padding(horizontal = 9.dp, vertical = 3.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFF3CFA6),
                    )
                }
                hide()
            }
        }

        if (!shown) {
            ConcealedHand(
                canReveal = canReveal,
                onShow = onShow,
                largeText = largeText,
                compact = compact,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = if (compact) 6.dp else 8.dp),
            )
        } else if (largeText) {
            Column(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                cards.forEachIndexed { index, card ->
                    key(card.id) {
                        LargeHandCard(
                            card = card,
                            index = index,
                            count = cards.size,
                            isSelected = card.id in selectedIds,
                            canSelect = canSelect,
                            onToggle = { onToggle(card.id) },
                        )
                    }
                }
            }
        } else if (availableWidth != null) {
            HandCardFanRow(
                cards = cards,
                selectedIds = selectedIds,
                canSelect = canSelect,
                maxWidth = availableWidth,
                onToggle = onToggle,
            )
        } else {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                HandCardFanRow(
                    cards = cards,
                    selectedIds = selectedIds,
                    canSelect = canSelect,
                    maxWidth = maxWidth,
                    onToggle = onToggle,
                )
            }
        }

        if (selectionLimitReached) {
            Text(
                text = pluralStringResource(
                    Res.plurals.game_selection_limit,
                    selectionLimit,
                    selectionLimit,
                ),
                color = LastLightColors.Citron,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
                    .heightIn(min = 48.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

@Composable
private fun HandCardFanRow(
    cards: List<Card>,
    selectedIds: Set<CardId>,
    canSelect: Boolean,
    maxWidth: Dp,
    onToggle: (CardId) -> Unit,
) {
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    val contentWidth = maxWidth - 40.dp
    val gapCount = (cards.size - 1).coerceAtLeast(0)
    val smallestRow = 64.dp * cards.size + 6.dp * gapCount
    val scrolls = smallestRow > contentWidth
    val gap = if (!scrolls && gapCount > 0) {
        ((contentWidth - 64.dp * cards.size) / gapCount).coerceIn(6.dp, 8.dp)
    } else 8.dp
    val cardWidth = 64.dp
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            cards.forEachIndexed { index, card ->
                key(card.id) {
                    HandCard(
                        card = card,
                        index = index,
                        count = cards.size,
                        isSelected = card.id in selectedIds,
                        canSelect = canSelect,
                        onToggle = { onToggle(card.id) },
                        modifier = Modifier
                            .width(cardWidth)
                            .height(cardWidth * 1.5f + 8.dp)
                            .rotate((index - gapCount / 2f) * 2f * direction),
                    )
                }
            }
        }
        if (scrolls) {
            Text(
                text = stringResource(Res.string.game_hand_scroll, cards.size),
                color = LastLightColors.Muted,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }
    }
}

@Composable
private fun ConcealedHand(
    canReveal: Boolean,
    onShow: () -> Unit,
    largeText: Boolean,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(Res.string.game_show_hand)
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    // Reserve phone space for everyone's public counts; private cards still require an explicit reveal.
    if (!largeText || compact) {
        val sleeveBrush = if (canReveal) EnabledSleeveBrush else DisabledSleeveBrush
        Surface(
            onClick = onShow,
            enabled = canReveal,
            shape = SleeveShape,
            color = Color.Transparent,
            border = BorderStroke(
                1.dp,
                if (canReveal) Color(0x88E5AA70) else Color(0x33FFA289),
            ),
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .testTag("game-reveal-hand"),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(sleeveBrush, SleeveShape)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!largeText) {
                    Box(Modifier.size(38.dp, 40.dp), contentAlignment = Alignment.Center) {
                        CardBack(Modifier.size(22.dp, 33.dp).rotate(-14f * direction))
                        CardBack(Modifier.size(22.dp, 33.dp).rotate(9f * direction))
                    }
                }
                Text(
                    text = label,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (canReveal) Color(0xFFFFF1E2) else LastLightColors.Muted,
                    textAlign = if (largeText) TextAlign.Center else TextAlign.Start,
                )
                if (!largeText) {
                    Icon(
                        imageVector = ParlorIcons.Eye,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = if (canReveal) Color(0xFFF3B374) else LastLightColors.Muted,
                    )
                }
            }
        }
        return
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = SleeveShape,
        color = Color(0xFF29183E),
        border = BorderStroke(1.dp, Color(0x4DFFA289)),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            DeckButton(
                text = label,
                onClick = onShow,
                enabled = canReveal,
                secondary = true,
                modifier = Modifier.fillMaxWidth().testTag("game-reveal-hand"),
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(width = 46.dp, height = 62.dp), contentAlignment = Alignment.Center) {
                    CardBack(Modifier.size(width = 36.dp, height = 54.dp).rotate(-9f * direction))
                    CardBack(Modifier.size(width = 36.dp, height = 54.dp).rotate(6f * direction))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(Res.string.game_hand_hidden),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        stringResource(Res.string.game_hand_hidden_detail),
                        style = MaterialTheme.typography.bodySmall,
                        color = LastLightColors.Muted,
                    )
                }
            }
        }
    }
}

@Composable
private fun cardSemantics(
    card: Card,
    index: Int,
    count: Int,
    isSelected: Boolean,
    canSelect: Boolean,
    onToggle: () -> Unit,
): Modifier {
    val description = stringResource(Res.string.game_card_description, rankName(card.rank), index + 1, count)
    val state = stringResource(if (isSelected) Res.string.game_card_selected else Res.string.game_card_unselected)
    val action = stringResource(if (isSelected) Res.string.game_deselect_card else Res.string.game_select_card)
    return Modifier
        .toggleable(value = isSelected, enabled = canSelect, role = Role.Checkbox) { onToggle() }
        .semantics {
            contentDescription = description
            stateDescription = state
            onClick(label = action, action = null)
        }
        .testTag("game-card-$index")
}

@Composable
private fun HandCard(
    card: Card,
    index: Int,
    count: Int,
    isSelected: Boolean,
    canSelect: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduceMotion = LocalReduceMotion.current
    val lift by animateFloatAsState(
        targetValue = if (isSelected && !reduceMotion) 1f else 0f,
        animationSpec = tween(if (reduceMotion) 0 else 140),
        label = "hand-card-selection",
    )
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier
            .onFocusChanged { focused = it.isFocused }
            .then(cardSemantics(card, index, count, isSelected, canSelect, onToggle))
            .border(
                2.dp,
                if (focused || isSelected) LastLightColors.Citron else LastLightColors.Transparent,
                HandCardBorderShape,
            )
            .padding(top = 8.dp),
    ) {
        CardFace(
            rank = card.rank,
            selected = isSelected,
            modifier = Modifier.matchParentSize().graphicsLayer {
                translationY = -6.dp.toPx() * lift
            },
        )
    }
}

@Composable
private fun LargeHandCard(
    card: Card,
    index: Int,
    count: Int,
    isSelected: Boolean,
    canSelect: Boolean,
    onToggle: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    Surface(
        modifier = Modifier.fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .then(cardSemantics(card, index, count, isSelected, canSelect, onToggle)),
        shape = LargeCardShape,
        color = LastLightColors.CardPaper,
        contentColor = LastLightColors.CardInk,
        border = BorderStroke(
            if (isSelected || focused) 3.dp else 1.dp,
            if (isSelected || focused) LastLightColors.Citron else LastLightColors.Outline,
        ),
    ) {
        Row(
            modifier = Modifier.padding(16.dp).clearAndSetSemantics { },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            RankSymbol(card.rank, Modifier.size(42.dp), tint = LastLightColors.CardInk)
            Text(rankName(card.rank), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            if (isSelected) SelectionMark(Modifier.size(24.dp)) else Spacer(Modifier.size(24.dp))
        }
    }
}
