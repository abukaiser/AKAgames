package com.akagames.app.games.ludo

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.graphics.createBitmap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** The room behind the board. */
internal val LudoRoomColors = listOf(Color(0xFF3B3A8F), Color(0xFF1E1B52), Color(0xFF0D0B2A))

internal val LudoColours = listOf(Color(0xFFEF3E4A), Color(0xFF1FAF5A), Color(0xFFFFC21A), Color(0xFF2E7BF6))
internal val LudoColourNames = listOf("Red", "Green", "Yellow", "Blue")

private fun Color.lighter(by: Float) = lerp(this, Color.White, by)
private fun Color.darker(by: Float) = lerp(this, Color.Black, by)

/**
 * Where everything on the board is, in squares (it is 15 by 15), seen with one colour at the bottom
 * left. Quarters go clockwise from there, as the colours do.
 */
internal object LudoPlan {
    const val SIZE = 15f

    fun quarter(colour: Int, view: Int) = Math.floorMod(colour - view, 4)

    /** Turns a point of the bottom left quarter's to the same place of [quarter]. */
    fun turn(p: Offset, quarter: Int): Offset {
        var q = p
        repeat(quarter) { q = Offset(SIZE - q.y, q.x) }
        return q
    }

    /** The first quarter of the way round, from the bottom left colour's start; the rest is the same, turned. */
    private val side = listOf(
        6 to 13, 6 to 12, 6 to 11, 6 to 10, 6 to 9, 5 to 8, 4 to 8, 3 to 8, 2 to 8, 1 to 8, 0 to 8, 0 to 7, 0 to 6,
    ).map { (x, y) -> Offset(x + 0.5f, y + 0.5f) }

    /** The middle of a square of the loop, counted from the bottom left colour's start. */
    fun loop(index: Int): Offset = turn(side[index % 13], index / 13)

    private val yard = listOf(Offset(2f, 11f), Offset(4f, 11f), Offset(2f, 13f), Offset(4f, 13f))
    private val finish = listOf(Offset(7.5f, 8.62f), Offset(6.95f, 8.74f), Offset(8.05f, 8.74f), Offset(7.5f, 8.2f))

    /** The middle of where a token stands. [nth] is its number in the yard, or among those home. */
    fun spot(quarter: Int, place: Int, nth: Int): Offset = when {
        place == LudoState.YARD -> turn(yard[nth], quarter)
        place <= LudoState.LAST -> loop((quarter * 13 + place) % LudoState.LOOP)
        place < LudoState.HOME -> turn(Offset(7.5f, 13.5f - (place - LudoState.LAST - 1)), quarter)
        else -> turn(finish[nth], quarter)
    }
}

/** A token standing still: where its foot is, in squares, and how large it is drawn. */
internal class LudoStand(val seat: Int, val token: Int, val colour: Int, val at: Offset, val scale: Float)

/** Everyone's tokens except [moving], those sharing a square side by side, the ones at the back first. */
internal fun stands(state: LudoState, view: Int, moving: Set<Pair<Int, Int>> = emptySet()): List<LudoStand> {
    class One(val seat: Int, val token: Int, val at: Offset)
    val all = state.colours.indices.flatMap { seat ->
        var home = 0
        state.tokens[seat].mapIndexedNotNull { i, place ->
            val nth = if (place == LudoState.HOME) home++ else i
            if (seat to i in moving) null else One(seat, i, LudoPlan.spot(LudoPlan.quarter(state.colours[seat], view), place, nth))
        }
    }
    return all.groupBy { (it.at.x * 10).roundToInt() to (it.at.y * 10).roundToInt() }.values.flatMap { here ->
        val n = here.size
        here.mapIndexed { i, one ->
            val shift = when (n) {
                1 -> Offset.Zero
                2 -> Offset(if (i == 0) -0.2f else 0.2f, 0f)
                else -> (2 * PI * i / n - PI / 2).let { a -> Offset(cos(a).toFloat() * 0.25f, sin(a).toFloat() * 0.2f) }
            }
            val home = state.tokens[one.seat][one.token] == LudoState.HOME
            LudoStand(one.seat, one.token, state.colours[one.seat], one.at + shift, if (home) 0.66f else when (n) { 1 -> 1f; 2 -> 0.84f; 3 -> 0.72f; else -> 0.62f })
        }
    }.sortedBy { it.at.y }
}

/** The board and the tokens, painted once at the size they are shown; a frame then only copies them. */
internal class LudoPictures(val px: Int, view: Int) {
    val margin = px * 0.024f
    val cell = (px - 2 * margin) / LudoPlan.SIZE
    val board: ImageBitmap = paint(px, px) { board(view, margin, cell) }
    private val tokens = LudoColours.map { c -> paint((cell * 1.3f).roundToInt().coerceAtLeast(1), (cell * 1.75f).roundToInt().coerceAtLeast(1)) { pawn(c) } }

    fun at(p: Offset) = Offset(margin + p.x * cell, margin + p.y * cell)

    /** Draws a token with its foot at [at] (in squares), [lift]ed off the board by so many squares. */
    fun DrawScope.token(colour: Int, at: Offset, scale: Float = 1f, lift: Float = 0f) {
        val image = tokens[colour]
        val w = image.width * scale
        val h = image.height * scale
        val foot = at(at)
        drawImage(
            image, dstOffset = IntOffset((foot.x - w / 2).roundToInt(), (foot.y - h * FOOT - lift * cell).roundToInt()),
            dstSize = IntSize(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1)),
        )
    }

    fun DrawScope.shadow(at: Offset, scale: Float) {
        val foot = at(at)
        val r = cell * 0.36f * scale
        drawOval(Color.Black.copy(alpha = 0.28f), Offset(foot.x - r, foot.y - r * 0.2f), Size(r * 2, r * 0.95f))
    }

    companion object {
        /** How far down its picture a token's place is. */
        const val FOOT = 0.72f

        fun paint(w: Int, h: Int, draw: DrawScope.() -> Unit): ImageBitmap {
            val image = createBitmap(w, h).asImageBitmap()
            CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(w.toFloat(), h.toFloat()), draw)
            return image
        }
    }
}

private fun star(at: Offset, r: Float) = Path().apply {
    for (i in 0 until 10) {
        val a = -PI / 2 + i * PI / 5
        val d = if (i % 2 == 0) r else r * 0.45f
        val x = at.x + (cos(a) * d).toFloat()
        val y = at.y + (sin(a) * d).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

private fun DrawScope.board(view: Int, margin: Float, cell: Float) {
    val s = size.width
    val middle = Offset(s / 2, s / 2)
    drawRoundRect(Brush.linearGradient(listOf(Color(0xFFFFE9B0), Color(0xFFD99A2B), Color(0xFFFFDF94), Color(0xFFB87416)), Offset.Zero, Offset(s, s)), cornerRadius = CornerRadius(cell * 0.75f))
    drawRoundRect(Color(0xFF5A3207), Offset(margin * 0.62f, margin * 0.62f), Size(s - margin * 1.24f, s - margin * 1.24f), CornerRadius(cell * 0.52f))
    drawRoundRect(Color(0xFFFBFCFF), Offset(margin, margin), Size(s - 2 * margin, s - 2 * margin), CornerRadius(cell * 0.42f))
    val line = Color(0xFFB9C1D3)
    val thin = Stroke((cell * 0.035f).coerceAtLeast(1f))

    fun square(p: Offset) = Offset(margin + (p.x - 0.5f) * cell, margin + (p.y - 0.5f) * cell)
    fun at(p: Offset) = Offset(margin + p.x * cell, margin + p.y * cell)
    val one = Size(cell, cell)
    for (q in 0..3) {
        val c = LudoColours[(view + q) % 4]
        rotate(90f * q, middle) {
            // The yard.
            val yard = Offset(margin, margin + 9 * cell)
            drawRoundRect(Brush.radialGradient(listOf(c.lighter(0.22f), c, c.darker(0.16f)), yard + Offset(2 * cell, 2 * cell), 6 * cell), yard, Size(6 * cell, 6 * cell), CornerRadius(cell * 0.42f))
            val inner = yard + Offset(0.85f * cell, 0.85f * cell)
            drawRoundRect(c.darker(0.32f), inner - Offset(0f, cell * 0.06f), Size(4.3f * cell, 4.36f * cell), CornerRadius(cell * 0.7f))
            drawRoundRect(Color.White, inner, Size(4.3f * cell, 4.3f * cell), CornerRadius(cell * 0.65f))
            for (i in 0..3) {
                val p = at(LudoPlan.spot(0, LudoState.YARD, i))
                drawCircle(c.darker(0.12f), cell * 0.62f, p)
                drawCircle(Brush.radialGradient(listOf(c.lighter(0.72f), c.lighter(0.42f)), p, cell * 0.54f), cell * 0.54f, p)
            }
            // This quarter of the way round, its start and its lane.
            for (i in 0..12) {
                val p = LudoPlan.loop(i)
                drawRect(if (i == 0) c else Color(0xFFFDFDFF), square(p), one)
                drawRect(line, square(p), one, style = thin)
                if (i == 0) drawPath(star(at(p), cell * 0.36f), Color.White.copy(alpha = 0.92f))
                if (i == 8) {
                    drawPath(star(at(p), cell * 0.38f), Color(0xFFD5DBE8))
                    drawPath(star(at(p), cell * 0.38f), Color(0xFF8E99B3), style = Stroke(cell * 0.05f))
                }
            }
            for (i in 1..5) {
                val p = LudoPlan.spot(0, LudoState.LAST + i, 0)
                drawRect(Brush.verticalGradient(listOf(c.lighter(0.12f), c), square(p).y, square(p).y + cell), square(p), one)
                drawRect(c.darker(0.2f), square(p), one, style = thin)
            }
            // The way into the lane.
            val foot = at(Offset(7.5f, 14.5f))
            drawPath(Path().apply {
                moveTo(foot.x, foot.y - cell * 0.32f)
                lineTo(foot.x + cell * 0.28f, foot.y + cell * 0.06f); lineTo(foot.x + cell * 0.1f, foot.y + cell * 0.06f)
                lineTo(foot.x + cell * 0.1f, foot.y + cell * 0.32f); lineTo(foot.x - cell * 0.1f, foot.y + cell * 0.32f)
                lineTo(foot.x - cell * 0.1f, foot.y + cell * 0.06f); lineTo(foot.x - cell * 0.28f, foot.y + cell * 0.06f)
                close()
            }, c)
            // Its side of home.
            val left = at(Offset(6f, 9f))
            drawPath(Path().apply { moveTo(left.x, left.y); lineTo(left.x + 3 * cell, left.y); lineTo(middle.x, middle.y); close() }, Brush.verticalGradient(listOf(c.lighter(0.3f), c), middle.y, left.y))
        }
    }
    for (q in 0..1) rotate(90f * q, middle) {
        drawLine(Color.White, Offset(middle.x - 1.5f * cell, middle.y - 1.5f * cell), Offset(middle.x + 1.5f * cell, middle.y + 1.5f * cell), cell * 0.07f)
    }
    drawRect(Color.White, Offset(middle.x - 1.5f * cell, middle.y - 1.5f * cell), Size(3 * cell, 3 * cell), style = Stroke(cell * 0.07f))
}

/** A turned, glossy pawn, lit from the top left. */
private fun DrawScope.pawn(colour: Color) {
    val u = size.width / 1.3f
    val x = size.width / 2
    val foot = size.height * LudoPictures.FOOT
    val dark = colour.darker(0.5f)
    drawOval(Color.Black.copy(alpha = 0.3f), Offset(x - 0.4f * u, foot - 0.02f * u), Size(0.86f * u, 0.36f * u))
    fun oval(cy: Float, rx: Float, ry: Float) = Rect(x - rx * u, cy - ry * u, x + rx * u, cy + ry * u)
    fun side(rx: Float) = Brush.horizontalGradient(listOf(colour.lighter(0.35f), colour, colour.darker(0.38f)), x - rx * u, x + rx * u)

    val base = foot + 0.1f * u
    drawOval(dark, oval(base + 0.045f * u, 0.37f, 0.16f).topLeft, oval(base, 0.37f, 0.16f).size)
    drawOval(side(0.37f), oval(base, 0.37f, 0.16f).topLeft, oval(base, 0.37f, 0.16f).size)
    val body = Path().apply {
        moveTo(x - 0.3f * u, base - 0.03f * u)
        cubicTo(x - 0.2f * u, base - 0.22f * u, x - 0.13f * u, base - 0.42f * u, x - 0.11f * u, base - 0.62f * u)
        lineTo(x + 0.11f * u, base - 0.62f * u)
        cubicTo(x + 0.13f * u, base - 0.42f * u, x + 0.2f * u, base - 0.22f * u, x + 0.3f * u, base - 0.03f * u)
        cubicTo(x + 0.2f * u, base + 0.08f * u, x - 0.2f * u, base + 0.08f * u, x - 0.3f * u, base - 0.03f * u)
        close()
    }
    drawPath(body, side(0.28f))
    drawPath(body, dark.copy(alpha = 0.55f), style = Stroke(0.025f * u))
    val neck = oval(base - 0.56f * u, 0.2f, 0.075f)
    drawOval(side(0.2f), neck.topLeft, neck.size)
    drawOval(dark.copy(alpha = 0.6f), neck.topLeft, neck.size, style = Stroke(0.022f * u))
    val head = Offset(x, base - 0.8f * u)
    val r = 0.265f * u
    drawCircle(Brush.radialGradient(listOf(colour.lighter(0.65f), colour, colour.darker(0.35f)), head - Offset(0.09f * u, 0.1f * u), r * 1.45f), r, head)
    drawCircle(dark.copy(alpha = 0.6f), r, head, style = Stroke(0.025f * u))
    drawOval(Color.White.copy(alpha = 0.8f), Offset(head.x - 0.16f * u, head.y - 0.18f * u), Size(0.13f * u, 0.09f * u))
}
