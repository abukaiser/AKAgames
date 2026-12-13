package com.akagames.app.games.spades

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.akagames.app.theme.Inter

internal val CardPaper = Color(0xFFFDFCF8)
private val CardEdge = Color(0xFFB9BEC7)
internal val CardBlack = Color(0xFF15181F)
internal val CardRed = Color(0xFFC8102E)
private val CourtGold = Color(0xFFE0A526)
private val CourtBlue = Color(0xFF274C9B)
private val CourtRed = Color(0xFFC8102E)
private val CourtSkin = Color(0xFFF6D7B8)
internal val WinGlow = Color(0xFFFFD54A)

/** Height to width of every card. */
internal const val CARD_RATIO = 1.42f

/** The corner radius of every card, like the app's boxes and popups. */
private val CARD_CORNER = 8.dp

/**
 * A playing card. Classic: the rank and suit in two corners, the number cards' pips in the usual
 * patterns, and an original double-ended picture on the jack, queen and king. Big index: a large
 * rank in the corner and one large pip. Suits are drawn as shapes, so they look the same everywhere.
 * [highlight] glows around the card that wins the trick; [dimmed] greys a card you can't play now.
 */
@Composable
internal fun CardFace(
    card: Card,
    modifier: Modifier,
    style: CardStyle = CardStyle.Classic,
    highlight: Boolean = false,
    dimmed: Boolean = false,
) {
    val measurer = rememberTextMeasurer()
    val ink = if (card.suit.red) CardRed else CardBlack
    Canvas(modifier.shadow(if (dimmed) 1.dp else 3.dp, RoundedCornerShape(CARD_CORNER), clip = false)) {
        val w = size.width
        val h = size.height
        val r = CornerRadius(CARD_CORNER.toPx())
        if (highlight) {
            // A soft golden glow outside the card.
            for (i in 3 downTo 1) {
                val g = i * 2.5f.dp.toPx()
                drawRoundRect(WinGlow.copy(alpha = 0.22f), Offset(-g, -g), Size(w + g * 2, h + g * 2), CornerRadius(r.x + g))
            }
        }
        drawRoundRect(CardPaper, cornerRadius = r)
        drawRoundRect(CardEdge, cornerRadius = r, style = Stroke(1.dp.toPx()))

        val big = style == CardStyle.BigIndex
        val ten = card.rank == 10
        val rankStyle = TextStyle(
            fontFamily = Inter,
            fontWeight = FontWeight.Bold,
            fontSize = (w * if (big) (if (ten) 0.3f else 0.38f) else (if (ten) 0.2f else 0.25f)).toSp(),
            letterSpacing = (if (ten) -0.08f else 0f).em,
            color = ink,
        )
        val label = measurer.measure(card.rankLabel, rankStyle)
        val indexCenter = w * if (big) 0.2f else 0.115f
        fun drawIndex() {
            val top = h * 0.025f
            drawText(label, topLeft = Offset(indexCenter - label.size.width / 2f, top))
            drawSuit(card.suit, Offset(indexCenter, top + label.size.height * 0.95f + w * (if (big) 0.1f else 0.065f)), w * (if (big) 0.2f else 0.13f), ink)
        }
        drawIndex()
        rotate(180f) { drawIndex() }

        when {
            big -> drawSuit(card.suit, Offset(w * 0.5f, h * 0.5f), w * 0.34f, ink)
            card.rank == 14 -> drawAce(card.suit, w, h, ink)
            card.rank >= 11 -> drawCourt(card, w, h, ink)
            else -> for ((x, y) in pipLayout(card.rank)) {
                val c = Offset(w * x, h * y)
                val s = w * 0.17f
                if (y > 0.5f) rotate(180f, c) { drawSuit(card.suit, c, s, ink) } else drawSuit(card.suit, c, s, ink)
            }
        }

        if (dimmed) drawRoundRect(Color(0xFF0B1220).copy(alpha = 0.42f), cornerRadius = r)
    }
}

/** Where the pips go on a 2–10, as fractions of the card's width and height. */
internal fun pipLayout(rank: Int): List<Pair<Float, Float>> {
    val l = 0.32f
    val m = 0.5f
    val rr = 0.68f
    val top = 0.2f
    val bottom = 0.8f
    val mid = 0.5f
    val q1 = top + (bottom - top) / 3
    val q2 = top + (bottom - top) * 2 / 3
    return when (rank) {
        2 -> listOf(m to top, m to bottom)
        3 -> listOf(m to top, m to mid, m to bottom)
        4 -> listOf(l to top, rr to top, l to bottom, rr to bottom)
        5 -> listOf(l to top, rr to top, m to mid, l to bottom, rr to bottom)
        6 -> listOf(l to top, rr to top, l to mid, rr to mid, l to bottom, rr to bottom)
        7 -> listOf(l to top, rr to top, m to (top + mid) / 2, l to mid, rr to mid, l to bottom, rr to bottom)
        8 -> listOf(l to top, rr to top, m to (top + mid) / 2, l to mid, rr to mid, m to (mid + bottom) / 2, l to bottom, rr to bottom)
        9 -> listOf(l to top, rr to top, l to q1, rr to q1, m to mid, l to q2, rr to q2, l to bottom, rr to bottom)
        10 -> listOf(l to top, rr to top, m to (top + q1) / 2, l to q1, rr to q1, l to q2, rr to q2, m to (q2 + bottom) / 2, l to bottom, rr to bottom)
        else -> emptyList()
    }
}

/** An ace: one large pip; the ace of spades gets a decorated one with a ring around it. */
private fun DrawScope.drawAce(suit: Suit, w: Float, h: Float, ink: Color) {
    val c = Offset(w * 0.5f, h * 0.5f)
    if (suit == Suit.Spades) {
        drawCircle(ink.copy(alpha = 0.08f), w * 0.36f, c)
        drawCircle(ink, w * 0.36f, c, style = Stroke(w * 0.012f))
        drawCircle(ink, w * 0.32f, c, style = Stroke(w * 0.006f))
        drawSuit(suit, c, w * 0.48f, ink)
        // A small white flourish inside the spade.
        drawCircle(CardPaper, w * 0.035f, Offset(c.x, c.y - w * 0.02f))
        drawLine(CardPaper, Offset(c.x, c.y - w * 0.1f), Offset(c.x, c.y + w * 0.06f), w * 0.012f, StrokeCap.Round)
    } else {
        drawSuit(suit, c, w * 0.42f, ink)
    }
}

/**
 * A jack, queen or king: an original double-ended figure in a gold-edged frame. The top half is
 * painted, then the same half turned upside down for the bottom, with a small pip in the frame.
 */
private fun DrawScope.drawCourt(card: Card, w: Float, h: Float, ink: Color) {
    val frame = Rect(w * 0.21f, h * 0.12f, w * 0.79f, h * 0.88f)
    drawRect(Color(0xFFFFF7E3), frame.topLeft, frame.size)
    val half = Rect(frame.left, frame.top, frame.right, frame.center.y)
    clipRect(frame.left, frame.top, frame.right, frame.bottom) {
        drawCourtHalf(card, half, ink)
        rotate(180f, frame.center) { drawCourtHalf(card, half, ink) }
    }
    drawLine(ink.copy(alpha = 0.5f), Offset(frame.left, frame.center.y + frame.height * 0.02f), Offset(frame.right, frame.center.y - frame.height * 0.02f), w * 0.008f)
    drawRect(CourtGold, frame.topLeft, frame.size, style = Stroke(w * 0.014f))
    drawRect(ink.copy(alpha = 0.7f), frame.topLeft, frame.size, style = Stroke(w * 0.005f))
}

private fun DrawScope.drawCourtHalf(card: Card, box: Rect, ink: Color) {
    fun x(f: Float) = box.left + box.width * f
    fun y(f: Float) = box.top + box.height * f
    val red = card.suit.red
    val robe = if (red) CourtRed else CourtBlue
    val trim = if (red) CourtBlue else CourtRed
    val hairColor = when (card.rank) { 13 -> Color(0xFFB8B8BE); 12 -> Color(0xFFE6B547); else -> Color(0xFF7A4A1E) }

    // Hair falling behind the shoulders (the queen's is long).
    if (card.rank == 12) {
        drawRoundRect(hairColor, Offset(x(0.27f), y(0.3f)), Size(box.width * 0.46f, box.height * 0.5f), CornerRadius(box.width * 0.14f))
    }

    // Robe and shoulders.
    val shoulders = Path().apply {
        moveTo(x(0.02f), y(1.02f))
        cubicTo(x(0.04f), y(0.75f), x(0.2f), y(0.66f), x(0.5f), y(0.66f))
        cubicTo(x(0.8f), y(0.66f), x(0.96f), y(0.75f), x(0.98f), y(1.02f))
        close()
    }
    drawPath(shoulders, robe)
    // A centre panel in the other colour with gold studs, and a gold collar.
    drawRect(trim, Offset(x(0.4f), y(0.7f)), Size(box.width * 0.2f, box.height * 0.32f))
    for (i in 0..2) drawCircle(CourtGold, box.width * 0.025f, Offset(x(0.5f), y(0.78f + i * 0.08f)))
    val collar = Path().apply {
        moveTo(x(0.22f), y(0.7f))
        quadraticTo(x(0.5f), y(0.86f), x(0.78f), y(0.7f))
        quadraticTo(x(0.5f), y(0.78f), x(0.22f), y(0.7f))
        close()
    }
    drawPath(collar, CourtGold)
    drawPath(shoulders, ink.copy(alpha = 0.55f), style = Stroke(box.width * 0.012f))
    // Shoulder trim bands.
    drawLine(CourtGold, Offset(x(0.12f), y(0.8f)), Offset(x(0.3f), y(0.72f)), box.width * 0.025f)
    drawLine(CourtGold, Offset(x(0.88f), y(0.8f)), Offset(x(0.7f), y(0.72f)), box.width * 0.025f)

    // Neck and face.
    drawRect(CourtSkin, Offset(x(0.44f), y(0.55f)), Size(box.width * 0.12f, box.height * 0.14f))
    val face = Rect(x(0.34f), y(0.26f), x(0.66f), y(0.62f))
    drawOval(CourtSkin, face.topLeft, face.size)
    drawOval(ink.copy(alpha = 0.55f), face.topLeft, face.size, style = Stroke(box.width * 0.01f))
    // Side hair for the jack and king.
    if (card.rank != 12) {
        drawOval(hairColor, Offset(x(0.3f), y(0.32f)), Size(box.width * 0.08f, box.height * 0.2f))
        drawOval(hairColor, Offset(x(0.62f), y(0.32f)), Size(box.width * 0.08f, box.height * 0.2f))
    } else {
        // The queen's fringe.
        drawArc(hairColor, 180f, 180f, true, Offset(x(0.33f), y(0.24f)), Size(box.width * 0.34f, box.height * 0.16f))
    }
    // Eyes, brows, nose and mouth.
    val eyeY = y(0.42f)
    drawCircle(ink, box.width * 0.018f, Offset(x(0.44f), eyeY))
    drawCircle(ink, box.width * 0.018f, Offset(x(0.56f), eyeY))
    drawLine(ink, Offset(x(0.41f), y(0.38f)), Offset(x(0.47f), y(0.375f)), box.width * 0.01f)
    drawLine(ink, Offset(x(0.53f), y(0.375f)), Offset(x(0.59f), y(0.38f)), box.width * 0.01f)
    drawLine(ink.copy(alpha = 0.6f), Offset(x(0.5f), y(0.43f)), Offset(x(0.485f), y(0.5f)), box.width * 0.01f)
    drawLine(CourtRed, Offset(x(0.46f), y(0.54f)), Offset(x(0.54f), y(0.54f)), box.width * 0.016f, StrokeCap.Round)

    when (card.rank) {
        13 -> {
            // The king: a full beard and a tall crown, with a sword over his shoulder.
            val beard = Path().apply {
                moveTo(x(0.35f), y(0.46f))
                quadraticTo(x(0.36f), y(0.7f), x(0.5f), y(0.74f))
                quadraticTo(x(0.64f), y(0.7f), x(0.65f), y(0.46f))
                quadraticTo(x(0.58f), y(0.58f), x(0.5f), y(0.57f))
                quadraticTo(x(0.42f), y(0.58f), x(0.35f), y(0.46f))
                close()
            }
            drawPath(beard, hairColor)
            drawLine(CourtRed, Offset(x(0.46f), y(0.55f)), Offset(x(0.54f), y(0.55f)), box.width * 0.014f, StrokeCap.Round)
            crown(box, 0.3f, 0.06f, 0.29f, 4, ink)
            drawLine(Color(0xFF9CA3AF), Offset(x(0.86f), y(0.98f)), Offset(x(0.78f), y(0.12f)), box.width * 0.03f)
            drawLine(CourtGold, Offset(x(0.74f), y(0.86f)), Offset(x(0.92f), y(0.84f)), box.width * 0.035f)
        }
        12 -> {
            // The queen: a small crown and a flower held up beside her.
            crown(box, 0.36f, 0.12f, 0.27f, 3, ink)
            drawLine(Color(0xFF3F7D3A), Offset(x(0.16f), y(0.98f)), Offset(x(0.16f), y(0.5f)), box.width * 0.022f)
            for (a in 0 until 5) {
                val ang = Math.toRadians(a * 72.0)
                drawCircle(trim, box.width * 0.045f, Offset(x(0.16f) + (box.width * 0.05f * kotlin.math.cos(ang)).toFloat(), y(0.45f) + (box.width * 0.05f * kotlin.math.sin(ang)).toFloat()))
            }
            drawCircle(CourtGold, box.width * 0.035f, Offset(x(0.16f), y(0.45f)))
            // Earrings.
            drawCircle(CourtGold, box.width * 0.02f, Offset(x(0.345f), y(0.5f)))
            drawCircle(CourtGold, box.width * 0.02f, Offset(x(0.655f), y(0.5f)))
        }
        else -> {
            // The jack: a feathered cap and a staff.
            val cap = Path().apply {
                moveTo(x(0.3f), y(0.34f))
                quadraticTo(x(0.34f), y(0.08f), x(0.56f), y(0.1f))
                quadraticTo(x(0.74f), y(0.14f), x(0.72f), y(0.34f))
                close()
            }
            drawPath(cap, trim)
            drawRect(CourtGold, Offset(x(0.3f), y(0.3f)), Size(box.width * 0.42f, box.height * 0.05f))
            val feather = Path().apply {
                moveTo(x(0.62f), y(0.14f))
                quadraticTo(x(0.86f), y(0.02f), x(0.94f), y(0.16f))
                quadraticTo(x(0.8f), y(0.12f), x(0.64f), y(0.2f))
                close()
            }
            drawPath(feather, CourtGold)
            drawLine(Color(0xFF7A4A1E), Offset(x(0.85f), y(1.0f)), Offset(x(0.85f), y(0.3f)), box.width * 0.025f)
            drawCircle(Color(0xFF9CA3AF), box.width * 0.045f, Offset(x(0.85f), y(0.28f)))
        }
    }
    // The suit in the frame's corner.
    drawSuit(card.suit, Offset(x(0.12f), y(0.12f)), box.width * 0.16f, ink)
}

/** A gold crown with [points] points and red jewels on its band. */
private fun DrawScope.crown(box: Rect, left: Float, top: Float, bottom: Float, points: Int, ink: Color) {
    fun x(f: Float) = box.left + box.width * f
    fun y(f: Float) = box.top + box.height * f
    val right = 1f - left
    val p = Path().apply {
        moveTo(x(left), y(bottom))
        val step = (right - left) / (points * 2)
        for (i in 0 until points * 2) {
            val px = left + step * (i + 1)
            lineTo(x(px), y(if (i % 2 == 0) top else (top + bottom) / 2 + 0.02f))
        }
        lineTo(x(right), y(bottom))
        close()
    }
    drawPath(p, CourtGold)
    drawPath(p, ink.copy(alpha = 0.5f), style = Stroke(box.width * 0.008f))
    for (i in 0 until points) {
        val px = left + (right - left) * (i + 0.5f) / points
        drawCircle(CourtRed, box.width * 0.022f, Offset(x(px), y(bottom - 0.04f)))
    }
}

/** The back of a card: a white edge around a lattice in the chosen colour, with a spade in the middle. */
@Composable
internal fun CardBack(color: CardBackColor, modifier: Modifier) {
    Canvas(modifier.shadow(2.dp, RoundedCornerShape(CARD_CORNER), clip = false)) { drawCardBack(color) }
}

internal fun DrawScope.drawCardBack(color: CardBackColor) {
    val (light, dark) = when (color) {
        CardBackColor.Blue -> Color(0xFF2F5FB3) to Color(0xFF173A7A)
        CardBackColor.Red -> Color(0xFFC0303F) to Color(0xFF7D1622)
        CardBackColor.Green -> Color(0xFF237A55) to Color(0xFF0F4A31)
    }
    val r = CornerRadius(CARD_CORNER.toPx())
    drawRoundRect(CardPaper, cornerRadius = r)
    drawRoundRect(CardEdge, cornerRadius = r, style = Stroke(1.dp.toPx()))
    val inset = size.minDimension * 0.08f
    val inner = Rect(inset, inset, size.width - inset, size.height - inset)
    drawRoundRect(Brush.radialGradient(listOf(light, dark), inner.center, inner.maxDimension * 0.7f), inner.topLeft, inner.size, CornerRadius(r.x * 0.6f))
    clipRect(inner.left, inner.top, inner.right, inner.bottom) {
        val step = size.minDimension * 0.16f
        val line = Color.White.copy(alpha = 0.22f)
        var x = -size.height
        while (x < size.width + size.height) {
            drawLine(line, Offset(x, 0f), Offset(x + size.height, size.height), strokeWidth = 1.dp.toPx())
            drawLine(line, Offset(x, size.height), Offset(x + size.height, 0f), strokeWidth = 1.dp.toPx())
            x += step
        }
    }
    drawRoundRect(Color.White.copy(alpha = 0.7f), inner.topLeft + Offset(inset * 0.4f, inset * 0.4f), Size(inner.width - inset * 0.8f, inner.height - inset * 0.8f), CornerRadius(r.x * 0.4f), style = Stroke(1.dp.toPx()))
    drawCircle(dark, size.minDimension * 0.2f, inner.center)
    drawCircle(Color.White.copy(alpha = 0.8f), size.minDimension * 0.2f, inner.center, style = Stroke(1.dp.toPx()))
    drawSuit(Suit.Spades, inner.center, size.minDimension * 0.24f, Color.White.copy(alpha = 0.9f))
}

/** Draws a suit symbol of the given height, centred on [c]. */
internal fun DrawScope.drawSuit(suit: Suit, c: Offset, size: Float, color: Color) {
    val s = size
    val x = c.x
    val y = c.y
    when (suit) {
        Suit.Diamonds -> {
            val p = Path().apply {
                moveTo(x, y - s / 2)
                quadraticTo(x + s * 0.16f, y - s * 0.16f, x + s * 0.38f, y)
                quadraticTo(x + s * 0.16f, y + s * 0.16f, x, y + s / 2)
                quadraticTo(x - s * 0.16f, y + s * 0.16f, x - s * 0.38f, y)
                quadraticTo(x - s * 0.16f, y - s * 0.16f, x, y - s / 2)
                close()
            }
            drawPath(p, color)
        }
        Suit.Hearts -> drawPath(heart(x, y, s, upsideDown = false), color)
        Suit.Spades -> {
            drawPath(heart(x, y - s * 0.08f, s * 0.84f, upsideDown = true), color)
            drawPath(stem(x, y, s), color)
        }
        Suit.Clubs -> {
            val r = s * 0.2f
            drawCircle(color, r, Offset(x, y - s * 0.24f))
            drawCircle(color, r, Offset(x - s * 0.22f, y + s * 0.04f))
            drawCircle(color, r, Offset(x + s * 0.22f, y + s * 0.04f))
            drawCircle(color, r * 0.6f, Offset(x, y - s * 0.02f))
            drawPath(stem(x, y, s), color)
        }
    }
}

/** A heart filling a box of height [s] centred on (x, y); upside down it is the body of a spade. */
private fun heart(x: Float, y: Float, s: Float, upsideDown: Boolean): Path {
    val k = if (upsideDown) -1f else 1f
    fun py(v: Float) = y + k * v
    return Path().apply {
        moveTo(x, py(s * 0.5f))
        cubicTo(x - s * 0.18f, py(s * 0.32f), x - s * 0.5f, py(s * 0.12f), x - s * 0.5f, py(-s * 0.16f))
        cubicTo(x - s * 0.5f, py(-s * 0.4f), x - s * 0.3f, py(-s * 0.5f), x - s * 0.22f, py(-s * 0.5f))
        cubicTo(x - s * 0.1f, py(-s * 0.5f), x - s * 0.02f, py(-s * 0.42f), x, py(-s * 0.32f))
        cubicTo(x + s * 0.02f, py(-s * 0.42f), x + s * 0.1f, py(-s * 0.5f), x + s * 0.22f, py(-s * 0.5f))
        cubicTo(x + s * 0.3f, py(-s * 0.5f), x + s * 0.5f, py(-s * 0.4f), x + s * 0.5f, py(-s * 0.16f))
        cubicTo(x + s * 0.5f, py(s * 0.12f), x + s * 0.18f, py(s * 0.32f), x, py(s * 0.5f))
        close()
    }
}

/** The flared stem under a spade or club. */
private fun stem(x: Float, y: Float, s: Float) = Path().apply {
    moveTo(x - s * 0.05f, y + s * 0.08f)
    quadraticTo(x - s * 0.06f, y + s * 0.4f, x - s * 0.22f, y + s * 0.5f)
    lineTo(x + s * 0.22f, y + s * 0.5f)
    quadraticTo(x + s * 0.06f, y + s * 0.4f, x + s * 0.05f, y + s * 0.08f)
    close()
}

