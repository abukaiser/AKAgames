package com.akagames.app.games.hazari

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.times
import androidx.compose.ui.zIndex
import com.akagames.app.games.spades.CARD_RATIO
import com.akagames.app.games.spades.Card
import com.akagames.app.games.spades.CardStyle
import com.akagames.app.games.spades.Gold
import com.akagames.app.games.spades.PanelEdge
import com.akagames.app.games.spades.Portrait
import com.akagames.app.games.spades.RoundIconButton
import com.akagames.app.games.spades.tablePanel
import com.akagames.app.games.spades.tableSp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Tracks a card being dragged: where its drop zones and cards are on screen, and how far it has moved. */
@Stable
internal class DragState {
    var card by mutableStateOf<Card?>(null)
    var origin by mutableStateOf(Offset.Zero)
    var delta by mutableStateOf(Offset.Zero)
    // Plain maps: positions are written during layout and only read while dragging.
    val zones = HashMap<Int, Rect>()
    val cards = HashMap<Card, Rect>()
    var root = Offset.Zero

    fun begin(c: Card) {
        card = c
        origin = cards[c]?.topLeft ?: Offset.Zero
        delta = Offset.Zero
    }

    /** The zone under the dragged card's middle, and the card it was dropped on, if any. */
    fun target(): Pair<Int, Card?>? {
        val c = card ?: return null
        val rect = cards[c] ?: return null
        val point = rect.center + delta
        val zone = zones.entries.firstOrNull { it.value.contains(point) }?.key ?: return null
        val onto = cards.entries.firstOrNull { (other, r) -> other != c && r.contains(point) }?.key
        return zone to onto
    }
}

/**
 * Arranging your 13 cards: four group boxes (3, 3, 3 and 4 cards), the tray of unplaced cards, and
 * the tools. Cards move by tap-then-tap or by dragging. Each full group shows its combination; a
 * group stronger than the one before it is outlined in red and UP stays off until it's fixed.
 */
@Composable
internal fun ArrangeView(
    ui: HazariUiState,
    settings: HazariSettings,
    actions: HazariActions,
    text: HazariText,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val game = ui.game ?: return
    val draft = ui.draft
    val locked = game.locked[0]
    val drag = remember { DragState() }
    val problems = draft.problems
    val order = problems.filterIsInstance<ArrangementProblem.Order>()
    val badGroups = order.flatMap { listOf(it.stronger) }.toSet()
    val strengths = draft.strengths

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .testTag("hazari_arrange")
            .onGloballyPositioned { drag.root = it.boundsInRoot().topLeft },
    ) {
        val w = maxWidth
        val h = maxHeight
        // Room for: the top strip, the message, the tools, the tray and four group rows.
        val fixed = 56.dp + 40.dp + 58.dp + 34.dp + 4 * 22.dp + 26.dp
        val byHeight = (h - fixed) / 5f / CARD_RATIO
        val labelW = (w * 0.24f).coerceIn(76.dp, 104.dp)
        // A group's cards may overlap a little (a fifth of a card) so they can be bigger.
        val byWidth = (w - labelW - 22.dp) / 3.4f
        val cardW = minOf(byHeight, byWidth, 88.dp).coerceAtLeast(30.dp)
        val cardH = cardW * CARD_RATIO

        Column(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
            // Top strip: menu, the others' progress, the timer.
            Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundIconButton(Icons.Filled.Menu, text.menu, onMenu)
                Spacer(Modifier.width(6.dp))
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (seat in 1..3) OpponentChip(ui.seats.getOrNull(seat), game.locked[seat], text, Modifier.weight(1f), ui.withFriends)
                }
                ui.timerEndsAt?.let { Spacer(Modifier.width(6.dp)); TimerChip(it, text) }
            }

            Text(
                "${text.deal(game.dealNumber)} · ${text.target(game.target)} · ${text.arrangeTitle}",
                color = Color.White.copy(alpha = 0.75f),
                fontSize = tableSp(12.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp),
                textAlign = TextAlign.Center,
            )

            // The four groups.
            for (i in 0..3) {
                GroupRow(
                    index = i,
                    cards = draft.groups[i],
                    strength = strengths[i],
                    bad = i in badGroups,
                    hint = draft.hintGroup == i,
                    draft = draft,
                    cardW = cardW,
                    labelW = labelW,
                    style = settings.cardStyle,
                    text = text,
                    drag = drag,
                    enabled = !locked,
                    actions = actions,
                )
                Spacer(Modifier.height(4.dp))
            }

            // What to do next, or what's wrong.
            val message = when {
                locked -> text.waitingOthers
                order.isNotEmpty() -> text.stronger(order.first().stronger, order.first().weaker)
                ui.hintMatches -> text.hintNone
                draft.hintGroup >= 0 -> text.hintText(draft.hintGroup)
                draft.valid -> text.ready
                draft.tray.size == 13 -> text.tapHelp
                else -> text.placeAll
            }
            val messageColor = when {
                order.isNotEmpty() -> Color(0xFFFF8A8A)
                draft.valid || locked -> Color(0xFF9AE6B4)
                else -> Color.White.copy(alpha = 0.85f)
            }
            Text(
                message,
                color = messageColor,
                fontSize = tableSp(12.5.dp),
                lineHeight = tableSp(15.dp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().heightIn(min = 34.dp).padding(vertical = 2.dp).testTag("hazari_message")
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )

            // The tray: cards not placed yet.
            Tray(draft, cardW, cardH, settings.cardStyle, drag, !locked, text, actions, Modifier.weight(1f, fill = true))

            // Tools.
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val editable = !locked && !ui.thinking
                ToolButton(text.sortLabel(if (draft.sort == HazariSort.Rank) HazariSort.Suit else HazariSort.Rank), Icons.AutoMirrored.Filled.Sort, !locked, {
                    actions.sortBy(if (draft.sort == HazariSort.Rank) HazariSort.Suit else HazariSort.Rank)
                }, Modifier.weight(1.15f), tag = "hazari_sort")
                ToolButton(text.auto, Icons.Filled.AutoAwesome, editable, actions::autoArrange, Modifier.weight(1f), tag = "hazari_auto")
                if (settings.hints) ToolButton(text.hint, Icons.Filled.Lightbulb, editable, actions::hint, Modifier.weight(1f), tag = "hazari_hint")
                ToolButton(text.undo, Icons.AutoMirrored.Filled.Undo, editable && ui.canUndo, actions::undo, Modifier.weight(1f), tag = "hazari_undo")
                ToolButton(text.clear, Icons.Filled.RestartAlt, editable && draft.tray.size < 13, actions::clearDraft, Modifier.weight(1f), tag = "hazari_reset")
                BigButton(text.up, !locked && draft.valid, actions::up, Modifier.weight(1.5f).testTag("hazari_up"), gold = true)
            }
        }

        // The dragged card follows the finger, above everything.
        val dragged = drag.card
        if (dragged != null) {
            val density = LocalDensity.current
            val pos = drag.origin + drag.delta - drag.root
            Box(
                Modifier
                    .offset { IntOffset(pos.x.roundToInt(), pos.y.roundToInt()) }
                    .zIndex(10f)
                    .graphicsLayer { scaleX = 1.08f; scaleY = 1.08f; shadowElevation = with(density) { 12.dp.toPx() } },
            ) { HzCard(dragged, cardW, settings.cardStyle) }
        }
    }
}

@Composable
private fun OpponentChip(seat: HazariSeat?, ready: Boolean, text: HazariText, modifier: Modifier, friends: Boolean) {
    if (seat == null) return
    Row(
        modifier
            .heightIn(min = 44.dp)
            .tablePanel(RoundedCornerShape(8.dp), 1.dp, if (ready) HzGreen.copy(alpha = 0.7f) else PanelEdge)
            .padding(horizontal = 4.dp, vertical = 3.dp)
            .semantics(mergeDescendants = true) { stateDescription = if (ready) text.readyShort else text.arranging },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            Portrait(seat.player, 28.dp, ringWidth = 1.dp)
            if (friends) Box(Modifier.align(Alignment.BottomEnd).size(8.dp).clip(androidx.compose.foundation.shape.CircleShape).background(if (seat.connected) HzGreen else HzRed))
        }
        Spacer(Modifier.width(4.dp))
        Column(Modifier.weight(1f)) {
            Text(seat.player.name, color = Color.White, fontSize = tableSp(11.dp), lineHeight = tableSp(14.dp), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (ready) "✓ ${text.readyShort}" else text.arranging,
                color = if (ready) Color(0xFF9AE6B4) else Color.White.copy(alpha = 0.6f),
                fontSize = tableSp(10.dp),
                lineHeight = tableSp(13.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TimerChip(endsAt: Long, text: HazariText) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(endsAt) {
        while (true) {
            now = System.currentTimeMillis()
            if (now >= endsAt) break
            delay(250)
        }
    }
    val left = ((endsAt - now + 999) / 1000).coerceAtLeast(0)
    val urgent = left <= 10
    Box(
        Modifier
            .height(40.dp)
            .tablePanel(RoundedCornerShape(8.dp), 1.dp, if (urgent) HzRed else Gold.copy(alpha = 0.6f))
            .padding(horizontal = 8.dp)
            .semantics { contentDescription = "${text.timeLeft} $left" },
        contentAlignment = Alignment.Center,
    ) {
        Text("⏱ ${text.n(left)}", color = if (urgent) Color(0xFFFF8A8A) else Gold, fontWeight = FontWeight.Bold, fontSize = tableSp(14.dp))
    }
}

/** One group box: its name and combination on the left, its cards on the right. Tapping it moves the picked-up card here. */
@Composable
private fun GroupRow(
    index: Int,
    cards: List<Card>,
    strength: HazariStrength?,
    bad: Boolean,
    hint: Boolean,
    draft: HazariDraft,
    cardW: Dp,
    labelW: Dp,
    style: CardStyle,
    text: HazariText,
    drag: DragState,
    enabled: Boolean,
    actions: HazariActions,
) {
    val capacity = HazariArrangements.SIZES[index]
    val edge = when {
        bad -> HzRed
        hint -> Gold
        drag.card != null && drag.target()?.first == index -> Color.White
        strength != null -> comboColor(strength.combo).copy(alpha = 0.6f)
        else -> PanelEdge
    }
    val cardH = cardW * CARD_RATIO
    Row(
        Modifier
            .fillMaxWidth()
            .tablePanel(RoundedCornerShape(10.dp), if (bad || hint) 2.dp else 1.dp, edge)
            .clip(RoundedCornerShape(10.dp))
            .onGloballyPositioned { drag.zones[index] = it.boundsInRoot() }
            .clickable(enabled = enabled && draft.selected != null, role = Role.Button, interactionSource = remember { MutableInteractionSource() }, indication = null) {
                actions.tapZone(index)
            }
            .testTag("hazari_group_$index")
            .semantics {
                contentDescription = "${text.group(index)}, ${cards.size}/$capacity" + (strength?.let { ", ${comboLabel(it.combo)}" } ?: "") +
                    cards.joinToString(prefix = ": ") { it.spokenName }
            }
            .padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.width(labelW - 12.dp)) {
            Text(text.group(index), color = Color.White, fontWeight = FontWeight.Bold, fontSize = tableSp(13.dp), maxLines = 1)
            Text(
                "${text.n(cards.size)}/${text.n(capacity)}" + (if (draft.rules.freeOrder) "" else when (index) { 0 -> " · ${text.strongerArrow}"; 3 -> " · ${text.weakerArrow}"; else -> "" }),
                color = Color.White.copy(alpha = 0.55f),
                fontSize = tableSp(10.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            if (strength != null) ComboChip(strength, size = 10.dp)
            else Spacer(Modifier.height(16.dp))
        }
        BoxWithConstraints(Modifier.weight(1f).height(cardH + 8.dp), contentAlignment = Alignment.CenterStart) {
            // Four cards side by side, overlapping only when the row is too narrow.
            val step = minOf(cardW + 4.dp, (maxWidth - cardW) / 3)
            // Empty slots show where cards go.
            repeat(capacity) { i ->
                Box(Modifier.offset { IntOffset((step * i).roundToPx(), 0) }.size(cardW, cardH).clip(RoundedCornerShape(8.dp)).border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(8.dp)))
            }
            cards.forEachIndexed { i, card ->
                key(card) {
                    Box(Modifier.offset { IntOffset((step * i).roundToPx(), 0) }) {
                        DraftCard(card, draft, cardW, style, drag, enabled, actions, highlight = card in draft.hint)
                    }
                }
            }
        }
    }
}

/** The cards not placed yet, overlapping when there are many. Tapping the tray moves the picked-up card back. */
@Composable
private fun Tray(
    draft: HazariDraft,
    cardW: Dp,
    cardH: Dp,
    style: CardStyle,
    drag: DragState,
    enabled: Boolean,
    text: HazariText,
    actions: HazariActions,
    modifier: Modifier,
) {
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .heightIn(min = cardH + 26.dp)
            .tablePanel(RoundedCornerShape(10.dp), 1.dp, if (drag.card != null && drag.target()?.first == HazariDraft.TRAY) Color.White else PanelEdge)
            .clip(RoundedCornerShape(10.dp))
            .onGloballyPositioned { drag.zones[HazariDraft.TRAY] = it.boundsInRoot() }
            .clickable(enabled = enabled && draft.selected != null, role = Role.Button, interactionSource = remember { MutableInteractionSource() }, indication = null) {
                actions.tapZone(HazariDraft.TRAY)
            }
            .testTag("hazari_tray")
            .padding(horizontal = 6.dp, vertical = 4.dp),
    ) {
        Text(
            "${text.yourCards} (${text.n(draft.tray.size)})",
            color = Color.White.copy(alpha = 0.6f),
            fontSize = tableSp(10.dp),
            modifier = Modifier.align(Alignment.TopStart),
        )
        val n = draft.tray.size
        // A slightly bigger card in the tray when there's room.
        val trayW = minOf(cardW * 1.1f, (maxHeight - 18.dp) / CARD_RATIO).coerceAtLeast(cardW)
        val step = if (n > 1) minOf(trayW + 4.dp, (maxWidth - trayW) / (n - 1)) else 0.dp
        val total = if (n > 0) trayW + step * (n - 1) else 0.dp
        val start = ((maxWidth - total) / 2).coerceAtLeast(0.dp)
        Box(Modifier.fillMaxSize().padding(top = 14.dp)) {
            draft.tray.forEachIndexed { i, card ->
                key(card) {
                    val x by animateDpAsState(start + step * i, tween(200), label = "trayX")
                    Box(Modifier.offset { IntOffset(x.roundToPx(), 0) }.align(Alignment.CenterStart)) {
                        DraftCard(card, draft, trayW, style, drag, enabled, actions, highlight = card in draft.hint, dealIndex = i)
                    }
                }
            }
        }
    }
}

/** A card you can tap or drag; it lifts and glows gold when picked up. */
@Composable
private fun DraftCard(
    card: Card,
    draft: HazariDraft,
    width: Dp,
    style: CardStyle,
    drag: DragState,
    enabled: Boolean,
    actions: HazariActions,
    highlight: Boolean,
    dealIndex: Int = -1,
) {
    val selected = draft.selected == card
    val lift by animateDpAsState(if (selected) (-8).dp else 0.dp, tween(140), label = "lift")
    // Cards arrive one by one at the start of a deal.
    val appear = remember { Animatable(if (dealIndex >= 0) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (dealIndex >= 0) {
            delay(dealIndex * 45L)
            appear.animateTo(1f, tween(260))
        }
    }
    val dragging = drag.card == card
    Box(
        Modifier
            .offset { IntOffset(0, lift.roundToPx()) }
            .graphicsLayer {
                alpha = (if (dragging) 0.25f else 1f) * appear.value
                translationY = (1f - appear.value) * -60f
            }
            .onGloballyPositioned { drag.cards[card] = it.boundsInRoot() }
            .then(
                if (enabled) Modifier.pointerInput(card) {
                    detectDragGestures(
                        onDragStart = { drag.begin(card) },
                        onDrag = { change, amount -> change.consume(); drag.delta += amount },
                        onDragEnd = {
                            val target = drag.target()
                            drag.card = null
                            if (target != null) actions.drop(card, target.first, target.second)
                        },
                        onDragCancel = { drag.card = null },
                    )
                } else Modifier,
            )
            .clickable(enabled = enabled, role = Role.Button) { actions.tapCard(card) }
            .testTag("hazari_card_${card.suit.name}_${card.rank}")
            .semantics { contentDescription = card.spokenName + if (selected) ", picked up" else "" },
    ) {
        HzCard(card, width, style, highlight = highlight || selected)
        if (selected) Box(Modifier.matchParentSize().border(2.dp, Gold, RoundedCornerShape(8.dp)))
    }
}

