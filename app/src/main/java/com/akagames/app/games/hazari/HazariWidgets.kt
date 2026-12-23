package com.akagames.app.games.hazari

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.akagames.app.games.spades.CARD_RATIO
import com.akagames.app.games.spades.Card
import com.akagames.app.games.spades.CardBack
import com.akagames.app.games.spades.CardBackColor
import com.akagames.app.games.spades.CardFace
import com.akagames.app.games.spades.CardStyle
import com.akagames.app.games.spades.Gold
import com.akagames.app.games.spades.PanelEdge
import com.akagames.app.games.spades.Portrait
import com.akagames.app.games.spades.tablePanel
import com.akagames.app.games.spades.tableSp
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

internal val HzRed = Color(0xFFE5484D)
internal val HzGreen = Color(0xFF34C46A)

/** The label players use for each combination. */
fun comboLabel(c: HazariCombo) = when (c) {
    HazariCombo.Troy -> "TROY"
    HazariCombo.ColourRun -> "COLOUR RUN"
    HazariCombo.Run -> "RUN"
    HazariCombo.Colour -> "COLOUR"
    HazariCombo.Pair -> "PAIR"
    HazariCombo.Indi -> "INDI"
}

internal fun comboColor(c: HazariCombo) = when (c) {
    HazariCombo.Troy -> Color(0xFFF2C94C)
    HazariCombo.ColourRun -> Color(0xFFC084FC)
    HazariCombo.Run -> Color(0xFF60A5FA)
    HazariCombo.Colour -> Color(0xFF2DD4BF)
    HazariCombo.Pair -> Color(0xFF4ADE80)
    HazariCombo.Indi -> Color(0xFFCBD5E1)
}

/** A small coloured chip naming a group's combination. */
@Composable
internal fun ComboChip(strength: HazariStrength, modifier: Modifier = Modifier, size: Dp = 11.dp) = ComboChip(strength.combo, modifier, size)

@Composable
internal fun ComboChip(combo: HazariCombo, modifier: Modifier = Modifier, size: Dp = 11.dp) {
    val color = comboColor(combo)
    Box(
        modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.18f))
            .border(1.dp, color.copy(alpha = 0.8f), RoundedCornerShape(50))
            .padding(horizontal = 7.dp, vertical = 1.dp),
    ) {
        Text(comboLabel(combo), color = color, fontWeight = FontWeight.Bold, fontSize = tableSp(size), letterSpacing = 0.6.sp, maxLines = 1)
    }
}

/** A card face, sized by width. */
@Composable
internal fun HzCard(card: Card, width: Dp, style: CardStyle, modifier: Modifier = Modifier, highlight: Boolean = false, dimmed: Boolean = false) {
    CardFace(card, modifier.size(width, width * CARD_RATIO), style = style, highlight = highlight, dimmed = dimmed)
}

/**
 * A card that turns over: the back shows until [faceUp], then it flips (or shows at once when not [animate]).
 */
@Composable
internal fun FlipCard(card: Card, faceUp: Boolean, width: Dp, style: CardStyle, back: CardBackColor, animate: Boolean, modifier: Modifier = Modifier, highlight: Boolean = false, flipMillis: Int = 420) {
    val turn by animateFloatAsState(if (faceUp) 180f else 0f, if (animate) tween(flipMillis) else tween(0), label = "flip")
    val showFace = turn >= 90f
    Box(
        modifier
            .size(width, width * CARD_RATIO)
            .graphicsLayer {
                rotationY = if (showFace) turn - 180f else turn
                cameraDistance = 12f * density
            },
    ) {
        if (showFace) CardFace(card, Modifier.fillMaxSize(), style = style, highlight = highlight)
        else CardBack(back, Modifier.fillMaxSize())
    }
}

/** A dark rounded button with an optional icon, for the arrangement tools. */
@Composable
internal fun ToolButton(label: String, icon: ImageVector?, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, tag: String? = null) {
    Column(
        modifier
            .heightIn(min = 48.dp)
            .tablePanel(RoundedCornerShape(10.dp), 1.dp, PanelEdge)
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        val tint = Color.White.copy(alpha = if (enabled) 0.95f else 0.35f)
        if (icon != null) Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Text(label, color = tint, fontSize = tableSp(11.dp), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The big gold-on-green confirm button (UP, PLAY, Next deal). */
@Composable
internal fun BigButton(text: String, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, gold: Boolean = false) {
    val colors = when {
        !enabled -> listOf(Color(0xFF4B5563), Color(0xFF374151))
        gold -> listOf(Color(0xFFF6D365), Color(0xFFD4A017))
        else -> listOf(Color(0xFF34C46A), Color(0xFF16843F))
    }
    Box(
        modifier
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Brush.verticalGradient(colors))
            .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = if (gold && enabled) Color(0xFF2B1D00) else Color.White.copy(alpha = if (enabled) 1f else 0.55f),
            fontWeight = FontWeight.ExtraBold,
            fontSize = tableSp(20.dp),
            letterSpacing = 2.sp,
            maxLines = 1,
        )
    }
}

/**
 * A player at the table: portrait (gold ring on their turn), name, total score, cards left, and
 * the dealer and connection marks.
 */
@Composable
internal fun SeatBadge(
    seat: HazariSeat,
    score: Int,
    cardsLeft: Int,
    dealer: Boolean,
    active: Boolean,
    status: String?,
    face: Dp,
    text: HazariText,
    modifier: Modifier = Modifier,
    showConnection: Boolean = false,
    leading: Boolean = false,
) {
    val ring = if (active) Gold else Color.White.copy(alpha = 0.55f)
    Column(
        modifier
            .width(face + 34.dp)
            .tablePanel(RoundedCornerShape(10.dp), if (active) 2.dp else 1.dp, if (active) Gold else PanelEdge)
            .padding(horizontal = 4.dp, vertical = 5.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "${seat.player.name}, ${text.score} ${score}" + (if (dealer) ", ${text.dealer}" else "") + (status?.let { ", $it" } ?: "")
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            Portrait(seat.player, face, ring, if (active) 3.dp else 2.dp)
            if (dealer) {
                Box(
                    Modifier.align(Alignment.TopStart).size(18.dp).clip(CircleShape).background(Color.White).border(1.dp, Gold, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Text("D", color = Color(0xFF111827), fontWeight = FontWeight.ExtraBold, fontSize = 10.sp) }
            }
            if (showConnection) {
                Box(
                    Modifier.align(Alignment.BottomEnd).size(12.dp).clip(CircleShape)
                        .background(if (seat.connected) HzGreen else HzRed).border(1.5.dp, Color.White, CircleShape),
                )
            }
            if (leading) Text("♛", color = Gold, fontSize = 14.sp, modifier = Modifier.align(Alignment.TopEnd))
        }
        Text(seat.player.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = tableSp(12.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(text.n(score), color = Gold, fontWeight = FontWeight.ExtraBold, fontSize = tableSp(14.dp), maxLines = 1)
        Text(status ?: text.cardsLeft(cardsLeft), color = Color.White.copy(alpha = 0.7f), fontSize = tableSp(10.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A thin bar showing progress towards the target. */
@Composable
internal fun ProgressBar(fraction: Float, color: Color, modifier: Modifier) {
    Box(modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.12f))) {
        Box(Modifier.fillMaxSize().graphicsLayer { scaleX = fraction.coerceIn(0f, 1f); transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f) }.background(color))
    }
}

/** Light falling confetti for the winner; nothing when animations are off. */
@Composable
internal fun Confetti(enabled: Boolean, modifier: Modifier) {
    if (!enabled) return
    val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) { t.animateTo(1f, tween(3_200, easing = LinearEasing)) }
    val pieces = remember {
        val r = Random(7)
        List(70) { floatArrayOf(r.nextFloat(), r.nextFloat() * 0.4f, 0.5f + r.nextFloat(), r.nextFloat() * 6.28f, r.nextInt(5).toFloat()) }
    }
    val colors = listOf(Gold, HzRed, Color(0xFF60A5FA), HzGreen, Color(0xFFC084FC))
    Canvas(modifier) {
        val p = t.value
        if (p >= 1f) return@Canvas
        for (piece in pieces) {
            val y = (piece[1] - 0.4f + p * piece[2] * 1.4f) * size.height
            if (y < -20f || y > size.height) continue
            val x = (piece[0] + 0.04f * sin(piece[3] + p * 12f)) * size.width
            val a = piece[3] + p * 9f
            val w = 9f * density
            drawRect(
                colors[piece[4].toInt()].copy(alpha = (1f - p).coerceIn(0f, 1f)),
                topLeft = Offset(x, y),
                size = Size(w * (0.4f + 0.6f * cos(a).let { if (it < 0) -it else it }), w * 0.55f),
            )
        }
    }
}

/** A dark panel with a gold title, used for the scoreboard and results over the table. */
@Composable
internal fun HzPanel(title: String?, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier
            .widthIn(max = 460.dp)
            .tablePanel(RoundedCornerShape(14.dp), 1.dp, Gold.copy(alpha = 0.5f))
            .padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (title != null) {
            Text(title, color = Gold, fontWeight = FontWeight.ExtraBold, fontSize = tableSp(18.dp), maxLines = 2)
            Spacer(Modifier.size(8.dp))
        }
        content()
    }
}

/** A row of [Row] content spaced evenly; a small helper for score tables. */
@Composable
internal fun ScoreRow(cells: List<String>, weights: List<Float>, bold: Boolean, color: Color = Color.White, highlight: Boolean = false) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (highlight) Modifier.background(Gold.copy(alpha = 0.14f), RoundedCornerShape(6.dp)) else Modifier)
            .padding(vertical = 4.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        cells.forEachIndexed { i, c ->
            Text(
                c,
                color = color,
                fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
                fontSize = tableSp(13.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(weights[i]),
                textAlign = if (i == 0) androidx.compose.ui.text.style.TextAlign.Start else androidx.compose.ui.text.style.TextAlign.End,
            )
        }
    }
}

/** Stops taps reaching what lies under an overlay, without merging the overlay's contents for screen readers (as clickable would). */
internal fun Modifier.blockTouches(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) awaitPointerEvent().changes.forEach { it.consume() }
    }
}
