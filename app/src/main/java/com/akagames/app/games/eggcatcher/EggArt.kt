package com.akagames.app.games.eggcatcher

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The screen of an old LCD handheld, drawn in units of a fixed [WIDTH] × [HEIGHT] field so it keeps its
 * proportions on any phone; the caller scales it. As on those, the scenery is printed in a few flat
 * colours and everything that moves is black ink that jumps from place to place. All characters and
 * artwork are original and made here from simple shapes.
 */
object EggField {
    const val WIDTH = 160f
    const val HEIGHT = 100f

    /** How far the lower coops are below the upper ones. */
    const val STOREY = 24f

    /** Where an egg rests on its ramp at [progress] 0..1. */
    fun rampPoint(lane: Lane, progress: Float): Offset =
        side(lane, Offset(13.5f + 18f * progress, 32.2f + 10.6f * progress + if (lane.upper) 0f else STOREY))

    /** Which of the places on the ramp an egg is shown in: it steps down, as segments of a screen do. */
    fun rampStep(progress: Float): Int = (progress * EggMovement.RAMP_STEPS).toInt().coerceIn(0, EggMovement.RAMP_STEPS - 1)

    /** The middle of the basket's opening in each catching position. */
    fun basket(lane: Lane): Offset = side(lane, Offset(40f, if (lane.upper) 51f else 75f))

    /** Where a missed egg lands. */
    fun splat(lane: Lane): Offset = side(lane, Offset(40f, 94f))

    /** Mirrors a point on the left for the coops on the right. */
    private fun side(lane: Lane, p: Offset) = if (lane.left) p else Offset(WIDTH - p.x, p.y)
}

internal val Ink = Color(0xFF19191B)
internal val Paper = Color(0xFFB2B3B1)
private val PaperLow = Color(0xFFA5A6A4)
private val Roof = Color(0xFFB3161B)
private val Wood = Color(0xFFB9670F)
private val Leaf = Color(0xFF12912F)
private val Comb = Color(0xFFC4201F)
private val Pen = Stroke(1f, cap = StrokeCap.Round, join = StrokeJoin.Round)
private val FinePen = Stroke(0.7f, cap = StrokeCap.Round, join = StrokeJoin.Round)

private fun path(block: Path.() -> Unit) = Path().apply(block)

/** An outline in ink, blank inside. */
private fun DrawScope.outlined(p: Path, pen: Stroke = Pen) {
    drawPath(p, Paper)
    drawPath(p, Ink, style = pen)
}

private fun DrawScope.oval(center: Offset, rx: Float, ry: Float, color: Color) =
    drawOval(color, Offset(center.x - rx, center.y - ry), Size(rx * 2, ry * 2))

private fun DrawScope.outlinedOval(center: Offset, rx: Float, ry: Float, pen: Stroke = Pen) {
    oval(center, rx, ry, Paper)
    drawOval(Ink, Offset(center.x - rx, center.y - ry), Size(rx * 2, ry * 2), style = pen)
}

private inline fun DrawScope.mirrored(mirror: Boolean, crossinline block: DrawScope.() -> Unit) {
    if (mirror) scale(-1f, 1f, Offset(EggField.WIDTH / 2, 0f)) { block() } else block()
}

// ---------------------------------------------------------------- Printed scenery

private val floorAndRamp = path { moveTo(-2f, 35f); lineTo(15f, 35f); lineTo(33.2f, 45.8f); lineTo(33.2f, 48.8f); lineTo(14.2f, 38f); lineTo(-2f, 38f); close() }
private val gable = path { moveTo(-3f, 17.5f); lineTo(7f, 3.6f); lineTo(23.4f, 31.4f) }
private val straw = path {
    moveTo(1.5f, 35f); lineTo(2.6f, 33f); lineTo(3.6f, 34f); lineTo(4.4f, 32.8f); lineTo(5.6f, 34.2f); lineTo(7f, 32.8f); lineTo(8f, 34.2f)
    lineTo(9.6f, 32.8f); lineTo(10.2f, 34f); lineTo(12f, 32.8f); lineTo(12f, 35f); close()
}

/** A tussock [w] wide, its blades leaning out from the middle. */
private fun tussock(w: Float, h: Float, blades: Int) = path {
    moveTo(-w / 2, 0f)
    for (i in 0 until blades) {
        val t = (i + 0.5f) / blades * 2 - 1
        val tall = h * (1f - 0.55f * t * t) * (if (i % 2 == 0) 1f else 0.72f)
        lineTo(w / 2 * t * 1.12f, -tall)
        lineTo(w / 2 * ((i + 1f) / blades * 2 - 1) * 0.94f, -h * 0.12f)
    }
    lineTo(w / 2, 0f)
    for (i in 0 until blades) {
        val t = 1 - (i + 0.5f) / blades * 2
        lineTo(w / 2 * t, h * (if (i % 2 == 0) 0.5f else 0.2f))
    }
    close()
}

private val wideGrass = tussock(32f, 4.4f, 13)
private val grass = tussock(21f, 5f, 9)
private val smallGrass = tussock(13f, 4f, 7)

/** Everything that stands still. It throws a soft shadow, printed as it is on the glass above the ink. */
fun DrawScope.drawFarm() {
    drawRect(Brush.verticalGradient(listOf(Paper, PaperLow), 0f, EggField.HEIGHT), size = Size(EggField.WIDTH, EggField.HEIGHT))
    translate(1.1f, 1.5f) { printed(Color(0x24000000)) }
    printed(null)
}

/** The scenery in its own colours, or all in [shadow]. */
private fun DrawScope.printed(shadow: Color?) {
    val roof = shadow ?: Roof
    val wood = shadow ?: Wood
    val leaf = shadow ?: Leaf
    // The friend's house: a gable, and a slatted wall behind it with the window in its side.
    for (i in 0..6) drawRect(roof, Offset(12.6f + i * 0.35f, 8f + i * 1.75f), Size(7.2f - i * 0.35f, 1.25f))
    drawPath(gable, roof, style = Stroke(2.7f, join = StrokeJoin.Miter))
    if (shadow == null) drawPath(gable, Ink, style = Stroke(0.35f))
    // Leaves in the other corner.
    for ((x, y, r) in listOf(Triple(140f, 1f, 5.5f), Triple(147f, 2f, 6f), Triple(155f, 1f, 7f), Triple(143f, 10f, 4.6f), Triple(149f, 9f, 5.4f), Triple(157f, 8f, 6f))) {
        oval(Offset(x, y), r, r * 0.82f, leaf)
    }
    for (right in listOf(false, true)) mirrored(right) {
        for (down in listOf(0f, EggField.STOREY)) translate(0f, down) {
            drawPath(floorAndRamp, wood)
            drawRect(wood, Offset(19.8f, 40f), Size(1.9f, if (down == 0f) 14.4f else 15f))
            drawPath(straw, wood)
        }
        // Boards under the lower coop, with a bush in front.
        for (i in 0..2) drawRect(wood, Offset(-0.6f + i * 4.9f, 63.2f), Size(4f, 12f))
        drawPath(path { moveTo(14.1f, 63.4f); lineTo(18.4f, 66f); lineTo(18.4f, 75f); lineTo(14.1f, 75f); close() }, wood)
        for ((x, y, r) in listOf(Triple(2f, 76f, 5f), Triple(8f, 74.4f, 4.4f), Triple(13f, 76.4f, 4.2f), Triple(16f, 78f, 2.8f))) oval(Offset(x, y), r, r * 0.85f, leaf)
        translate(17f, 91.4f) { drawPath(wideGrass, leaf) }
    }
    for ((x, y) in listOf(61f to 87.4f, 97f to 87.4f)) translate(x, y) { drawPath(grass, leaf) }
    translate(79f, 87.6f) { drawPath(smallGrass, leaf) }
    for ((x, y) in listOf(70f to 95.4f, 92f to 95.4f)) translate(x, y) { drawPath(grass, leaf) }
}

// ---------------------------------------------------------------- Hens

private val henBody = path {
    moveTo(-2f, -9.5f); cubicTo(-1f, -14.4f, 3f, -14f, 2.8f, -10.4f); cubicTo(5f, -8.8f, 8f, -10f, 9.6f, -13.4f)
    cubicTo(11f, -17.4f, 16.4f, -16.6f, 16f, -13f); cubicTo(15.7f, -10f, 14.6f, -8.6f, 14.2f, -5.6f)
    cubicTo(13.2f, -1.4f, 9.4f, -0.4f, 5.4f, -0.4f); lineTo(-2f, -0.4f)
}
private val henUpright = path {
    moveTo(-2f, -11f); cubicTo(0f, -14.6f, 3.4f, -13f, 2.6f, -10.2f); cubicTo(4.6f, -9.4f, 5.6f, -11f, 5f, -13.6f)
    cubicTo(4.4f, -18f, 10.4f, -18.8f, 10.8f, -15.2f); cubicTo(11f, -12.6f, 14.6f, -10.4f, 14.4f, -6f)
    cubicTo(14.2f, -2f, 12f, -0.4f, 9f, -0.4f); lineTo(-2f, -0.4f)
}

/** The hen in [lane]'s coop: she dips while [laying] (0..1), and a [resting] hen has her eyes shut. */
fun DrawScope.drawHen(lane: Lane, laying: Float, resting: Boolean, time: Float) = mirrored(!lane.left) {
    // Upper left and lower right sit up; the other two lean out, so the four aren't all alike.
    val upright = lane == Lane.UpperLeft || lane == Lane.LowerRight
    val dip = if (laying > 0.2f && laying < 0.8f) 1f else 0f
    translate(0f, 34.4f + (if (lane.upper) 0f else EggField.STOREY) + dip) {
        val head = if (upright) Offset(8f, -15.4f) else Offset(13.4f, -13.6f)
        val body = if (upright) henUpright else henBody
        // Comb and wattle are printed in red, the rest is ink.
        for (i in 0..2) oval(head + Offset(-1.6f + i * 1.5f, -3f + (if (i == 2) 0.5f else 0f)), 1.1f, 1.3f, Comb)
        drawPath(body, Color(0xFFBCBDBB))
        drawPath(body, Ink, style = Pen)
        drawPath(path { moveTo(head.x + 2.3f, head.y - 1.2f); lineTo(head.x + 5.2f, head.y + 0.5f); lineTo(head.x + 2.3f, head.y + 1.4f); close() }, Ink)
        oval(head + Offset(2.7f, 2.9f), 0.8f, 1.3f, Comb)
        if (resting) drawArc(Ink, 10f, 160f, false, head + Offset(-0.9f, -1f), Size(2.4f, 1.6f), style = FinePen)
        else {
            drawOval(Ink, head + Offset(-0.7f, -1.4f), Size(2f, 2.5f), style = FinePen)
            oval(head + Offset(0.6f, -0.1f), 0.5f, 0.7f, Ink)
        }
        // Wing and tail feathers.
        for (i in 0..2) drawArc(Ink, 20f, 120f, false, Offset(1.6f - i * 0.4f, -9f + i * 1.9f), Size(8.4f - i * 1.6f, 5.4f), style = Stroke(0.9f - i * 0.1f, cap = StrokeCap.Round))
        drawArc(Ink, 200f, 100f, false, Offset(-2f, -12f), Size(3.6f, 5f), style = FinePen)
    }
    // Two z's take turns over a sleeping hen, the right way round on both sides.
    if (resting) {
        val i = (time * 1.2f).toInt() % 2
        val s = 1.3f + i * 0.4f
        val flip = if (lane.left) 1f else -1f
        val c = Offset(19.5f + i * 3.4f, (if (lane.upper) 24f else 24f + EggField.STOREY) - i * 3.4f)
        drawPath(path { moveTo(c.x - s * flip, c.y - s); lineTo(c.x + s * flip, c.y - s); lineTo(c.x - s * flip, c.y + s); lineTo(c.x + s * flip, c.y + s) }, Ink, style = FinePen)
    }
}

// ---------------------------------------------------------------- Eggs

private val eggShape = path {
    moveTo(0f, -2.7f); cubicTo(1.4f, -2.7f, 2.1f, -0.6f, 2.1f, 0.5f); cubicTo(2.1f, 1.8f, 1.2f, 2.5f, 0f, 2.5f)
    cubicTo(-1.2f, 2.5f, -2.1f, 1.8f, -2.1f, 0.5f); cubicTo(-2.1f, -0.6f, -1.4f, -2.7f, 0f, -2.7f); close()
}
private val shellHalf = path {
    moveTo(-2.6f, -0.6f); lineTo(-1.4f, -1.9f); lineTo(-0.4f, -0.5f); lineTo(0.7f, -1.9f); lineTo(1.6f, -0.6f); lineTo(2.6f, -1.4f)
    cubicTo(2.7f, 1.3f, 1.5f, 2.5f, 0f, 2.5f); cubicTo(-1.5f, 2.5f, -2.7f, 1.3f, -2.6f, -0.6f); close()
}
private val burst = path {
    for (i in 0 until 18) {
        val r = if (i % 2 == 0) 6.6f else 3.6f
        val a = i * PI.toFloat() / 9
        val x = cos(a) * r * 1.15f
        val y = sin(a) * r * 0.8f
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

fun DrawScope.drawEgg(at: Offset, degrees: Float = 0f) {
    translate(at.x, at.y) { rotate(degrees, Offset.Zero) { outlined(eggShape, Stroke(1.05f)) } }
}

/** An egg wherever it is in its life. It never glides: each place it is shown in is a segment of the screen. */
fun DrawScope.drawEggState(egg: Egg) {
    val way = if (egg.lane.left) 1f else -1f
    when (egg.phase) {
        EggPhase.Spawning -> if (egg.age > EggMovement.SPAWN_SECONDS / 2) drawEgg(EggField.rampPoint(egg.lane, 0f), way * 20f)
        EggPhase.Falling -> {
            val step = EggField.rampStep(egg.progress)
            drawEgg(EggField.rampPoint(egg.lane, step / (EggMovement.RAMP_STEPS - 1f)), way * (20f + 65f * step))
        }
        // One last segment as it drops into the basket.
        EggPhase.Caught -> if (egg.age < EggMovement.CAUGHT_SECONDS / 2) drawEgg(EggField.basket(egg.lane) + Offset(-way * 3f, -3.4f), way * 300f)
        EggPhase.Missed -> {
            val step = if (egg.age < EggMovement.DROP_SECONDS / 2) 0.35f else 0.8f
            val from = EggField.rampPoint(egg.lane, 1f)
            val to = EggField.splat(egg.lane)
            drawEgg(Offset(from.x + (to.x - from.x) * step, from.y + (to.y - from.y) * step), way * 330f)
        }
        EggPhase.Broken -> drawBroken(egg, way)
    }
}

private fun DrawScope.drawBroken(egg: Egg, way: Float) {
    val at = EggField.splat(egg.lane)
    if (egg.age < 0.3f) {
        translate(at.x, at.y - 1f) { outlined(burst); oval(Offset.Zero, 1.6f, 1.3f, Ink) }
        return
    }
    // Under the friend's eye a chick gets up and walks home, a step at a time; otherwise the shell just lies there.
    if (egg.half) {
        val step = ((egg.age - 0.3f) / 0.24f).toInt()
        val x = at.x - way * (2f + step * 7f)
        if (x > 3f && x < EggField.WIDTH - 3f) drawChick(Offset(x, at.y - 0.5f), facingLeft = way > 0, stride = step % 2 == 0)
    }
    translate(at.x, at.y + 0.6f) {
        for (s in listOf(-1f, 1f)) translate(s * 3f, 0f) { rotate(s * 28f, Offset.Zero) { outlined(shellHalf) } }
        if (!egg.half) oval(Offset(0f, 1.8f), 4.6f, 1.1f, Ink)
    }
}

/** A newly hatched chick, all ink, walking. */
fun DrawScope.drawChick(at: Offset, facingLeft: Boolean, stride: Boolean) {
    translate(at.x, at.y) {
        scale(if (facingLeft) -1f else 1f, 1f, Offset.Zero) {
            oval(Offset(-0.4f, 0f), 2.7f, 2.1f, Ink)
            oval(Offset(1.5f, -2.8f), 1.8f, 1.8f, Ink)
            drawPath(path { moveTo(2.8f, -3.6f); lineTo(4.9f, -2.7f); lineTo(2.8f, -2f); close() }, Ink)
            drawPath(path { moveTo(-2.6f, -0.6f); lineTo(-4.6f, -2f); lineTo(-2.4f, 0.8f); close() }, Ink)
            oval(Offset(1.9f, -3.2f), 0.45f, 0.5f, Paper)
            val s = if (stride) 1.5f else 0.4f
            drawLine(Ink, Offset(-0.4f, 1.6f), Offset(-0.4f - s, 3.6f), 0.7f)
            drawLine(Ink, Offset(0f, 1.6f), Offset(s, 3.6f), 0.7f)
        }
    }
}

// ---------------------------------------------------------------- Characters

private val basketBowl = path {
    moveTo(-7.4f, 0f); quadraticTo(0f, 1.8f, 7.4f, 0f); cubicTo(7.4f, 5.4f, 4.6f, 9f, 0f, 9f); cubicTo(-4.6f, 9f, -7.4f, 5.4f, -7.4f, 0f); close()
}

/** A basket in solid ink, with its weave left blank. [at] is the middle of its opening. */
fun DrawScope.drawBasket(at: Offset) {
    translate(at.x, at.y) {
        drawArc(Ink, 180f, 180f, false, Offset(-6.2f, -8f), Size(12.4f, 16f), style = Stroke(1.5f))
        drawPath(basketBowl, Ink)
        for (y in listOf(2.6f, 5.2f)) drawArc(Paper, 25f, 130f, false, Offset(-7.2f + y * 0.35f, y - 3.4f), Size(14.4f - y * 0.7f, 5f), style = Stroke(0.45f, cap = StrokeCap.Butt))
        for (x in listOf(-3.4f, 0f, 3.4f)) drawLine(Paper, Offset(x, 2f), Offset(x * 0.7f, 7.4f), 0.45f)
    }
}

private val dungarees = path {
    moveTo(-6.4f, -1f); quadraticTo(-8.2f, 5f, -6f, 9.4f); quadraticTo(0f, 12f, 6.6f, 9.4f); quadraticTo(8.4f, 4f, 6.8f, -1f)
    lineTo(5.6f, -1.4f); lineTo(5.2f, -6f); lineTo(-1.4f, -6f); lineTo(-2.4f, -1.4f); close()
}
private val headShape = path {
    // Round, with tufts of fur at the back of the cheek.
    moveTo(-6.4f, -5f); cubicTo(-8f, -2f, -8.4f, 0.6f, -7.6f, 2.4f); lineTo(-9.4f, 3.4f); lineTo(-7f, 4.4f); lineTo(-8f, 6.4f); lineTo(-5f, 6.2f)
    cubicTo(-2f, 8.8f, 3f, 8.6f, 6f, 6f); lineTo(7.4f, -5f); close()
}
private val muzzle = path { moveTo(3f, 0.6f); cubicTo(6f, -1.8f, 11.4f, -1.4f, 12f, 1.6f); cubicTo(12.4f, 4.4f, 9f, 6.4f, 5.6f, 6.4f); cubicTo(2f, 6.2f, 0.6f, 3f, 3f, 0.6f); close() }
private val hat = path { moveTo(-6.2f, -4.6f); cubicTo(-6.8f, -12.6f, 5.8f, -13.8f, 6.8f, -5.6f); close() }

/**
 * Bruno the bear cub, in dungarees, boots and a straw hat, with his basket in the position of [lane].
 * He is drawn whole in each of the four, on one leg as he lunges; [worried] is his face after a miss.
 */
fun DrawScope.drawBear(lane: Lane, worried: Boolean = false) = mirrored(lane.left) {
    val high = lane.upper
    val basket = EggField.basket(if (high) Lane.UpperRight else Lane.LowerRight)
    val body = if (high) Offset(94f, 70f) else Offset(95f, 71f)
    // The leg in the air, then the one he stands on.
    val hip = body + Offset(-3f, 8f)
    val knee = if (high) body + Offset(-10f, 11f) else body + Offset(-11f, 6f)
    drawPath(path { moveTo(hip.x, hip.y); lineTo(knee.x, knee.y) }, Ink, style = Stroke(5.4f, cap = StrokeCap.Round))
    translate(knee.x - 3.4f, knee.y - 1.2f) { rotate(if (high) 58f else 78f, Offset.Zero) { boot() } }
    drawLine(Ink, body + Offset(2.2f, 8f), Offset(body.x + 2.6f, 84f), 5.6f, StrokeCap.Round)
    translate(body.x + 3f, 86.4f) { boot() }

    // The far arm goes to the handle.
    if (high) arm(body + Offset(3f, -4f), body + Offset(14f, -10f), basket + Offset(-5.6f, -5f))
    else arm(body + Offset(3f, -4f), body + Offset(12f, -5.4f), basket + Offset(-4f, -7.4f))
    // Shirt, dungarees, bib buttons and a stub of a tail.
    oval(body + Offset(-8.2f, 5f), 2f, 1.8f, Ink)
    outlinedOval(body + Offset(0f, -2f), 7.2f, 7.4f)
    translate(body.x, body.y) {
        drawPath(dungarees, Ink)
        drawLine(Ink, Offset(-0.8f, -5.6f), Offset(-3f, -8.6f), 1.6f)
        drawLine(Ink, Offset(4.4f, -5.6f), Offset(3.4f, -8.8f), 1.6f)
        for (x in listOf(0f, 4f)) oval(Offset(x, -4.6f), 0.65f, 0.65f, Paper)
        drawRoundRect(Paper, Offset(0.2f, -2.4f), Size(3.8f, 3f), CornerRadius(0.6f), style = Stroke(0.5f))
        // A patch on the seat.
        drawRect(Paper, Offset(-5f, 3.6f), Size(3f, 3f), style = Stroke(0.5f))
    }
    drawBasket(basket)
    // The near arm holds it from below.
    if (high) arm(body + Offset(1f, -3f), body + Offset(12f, -3f), basket + Offset(-4.6f, 6.4f))
    else arm(body + Offset(1f, -3f), body + Offset(10f, 3f), basket + Offset(-5f, 6.6f))

    translate(body.x - 1f, body.y - 14f) { rotate(if (high) -12f else 4f, Offset.Zero) { head(worried) } }
}

private fun DrawScope.boot() {
    drawPath(path { moveTo(-3.2f, -3.2f); lineTo(2f, -3.2f); cubicTo(3f, -1.6f, 8f, -1.8f, 8f, 1.4f); lineTo(-3.4f, 1.4f); close() }, Paper)
    drawPath(path { moveTo(-3.2f, -3.2f); lineTo(2f, -3.2f); cubicTo(3f, -1.6f, 8f, -1.8f, 8f, 1.4f); lineTo(-3.4f, 1.4f); close() }, Ink, style = Pen)
    drawLine(Ink, Offset(-3.6f, 1.6f), Offset(8.2f, 1.6f), 1.5f)
    for (i in 0..1) drawLine(Ink, Offset(0.6f + i * 1.5f, -2f + i * 0.6f), Offset(2.2f + i * 1.5f, -2.9f + i * 0.8f), 0.6f)
}

/** A rolled sleeve and a dark paw with blank claws. */
private fun DrawScope.arm(shoulder: Offset, elbow: Offset, paw: Offset) {
    val whole = path { moveTo(shoulder.x, shoulder.y); quadraticTo(elbow.x, elbow.y, paw.x, paw.y) }
    drawPath(whole, Ink, style = Stroke(4.6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawPath(whole, Paper, style = Stroke(2.7f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    oval(paw, 2.9f, 2.7f, Ink)
    for (i in -1..1) drawLine(Paper, paw + Offset(0.9f, i * 1.1f), paw + Offset(2.1f, i * 1.2f), 0.45f, StrokeCap.Round)
}

private fun DrawScope.head(worried: Boolean) {
    // Ears poke out from under the brim.
    outlinedOval(Offset(-6.6f, -6.2f), 2.9f, 3f)
    oval(Offset(-6.7f, -5.8f), 1.3f, 1.5f, Ink)
    outlined(headShape)
    outlined(muzzle)
    oval(Offset(11f, -0.4f), 2.2f, 1.6f, Ink)
    oval(Offset(10.6f, -0.9f), 0.6f, 0.35f, Paper)
    oval(Offset(3.4f, -1.4f), 1.1f, 1.8f, Ink)
    oval(Offset(6.6f, -1.8f), 0.9f, 1.5f, Ink)
    oval(Offset(3.8f, -2.1f), 0.35f, 0.5f, Paper)
    if (worried) {
        drawArc(Ink, 200f, 130f, false, Offset(5.2f, 3.4f), Size(5f, 3.6f), style = Pen)
        drawLine(Ink, Offset(1.6f, -3f), Offset(3.8f, -4.2f), 0.8f, StrokeCap.Round)
    } else {
        // Mouth open: he is always in a hurry.
        drawPath(path { moveTo(5f, 3.2f); quadraticTo(8f, 4.4f, 10.6f, 2.8f); cubicTo(10f, 6f, 6f, 6.4f, 5f, 3.2f); close() }, Ink)
    }
    outlined(hat)
    drawPath(path { moveTo(-6.4f, -5f); cubicTo(-6.4f, -6f, -6.4f, -6.8f, -6.2f, -7.6f); quadraticTo(0f, -5.6f, 6.4f, -8.2f); lineTo(6.9f, -5.4f); close() }, Ink)
    for ((a, b) in listOf(Offset(-3f, -9.6f) to Offset(-1.8f, -11f), Offset(0.6f, -9.4f) to Offset(1.6f, -11f), Offset(3.6f, -9.4f) to Offset(4f, -10.4f))) drawLine(Ink, a, b, 0.5f, StrokeCap.Round)
    rotate(-4f, Offset.Zero) { outlinedOval(Offset(0.2f, -4.6f), 11.6f, 1.8f) }
}

/** Tilly the kitten: her shutter is open, and she leans out waving, whenever a miss counts half. */
fun DrawScope.drawFriend(out: Boolean, time: Float) {
    if (!out) return
    // The shutter swings out towards the player.
    val shutter = path { moveTo(21.4f, 12.6f); lineTo(26.6f, 9.6f); lineTo(26.6f, 27.4f); lineTo(21.4f, 23.8f); close() }
    drawPath(shutter, Ink, style = Pen)
    for (i in 1..3) drawLine(Ink, Offset(21.4f, 12.6f + i * 2.8f), Offset(26.6f, 9.6f + i * 4.4f), 0.9f)

    // Body in a striped jersey, over the sill.
    outlined(path { moveTo(25f, 16f); cubicTo(28f, 14f, 33f, 15f, 35f, 18f); cubicTo(36f, 22f, 34f, 27f, 30f, 27.6f); cubicTo(27f, 27.8f, 25f, 26.4f, 24.4f, 25f); close() })
    for (i in 0..2) drawLine(Ink, Offset(26f + i * 2.9f, 16.2f - i * 0.2f), Offset(25.6f + i * 2.8f, 26.2f + i * 0.4f), 1.1f)
    // Tail curling up behind.
    drawPath(path { moveTo(25f, 24f); cubicTo(20f, 27f, 19f, 31f, 22.6f, 31f) }, Ink, style = Stroke(1.6f, cap = StrokeCap.Round))
    // Arms: one on the sill, one waving between two places.
    val up = (time * 3f).toInt() % 2 == 0
    val paw = if (up) Offset(45.4f, 21f) else Offset(44f, 27f)
    val wave = path { moveTo(33.4f, 21f); quadraticTo(39f, 26f, paw.x, paw.y) }
    drawPath(wave, Ink, style = Stroke(3.6f, cap = StrokeCap.Round))
    drawPath(wave, Paper, style = Stroke(1.8f, cap = StrokeCap.Round))
    outlinedOval(paw, 2.1f, 2f)
    for (i in -1..1) drawLine(Ink, paw + Offset(0.6f, i * 0.9f), paw + Offset(1.7f, i * 1f), 0.45f)

    // Head: pointed ears, dark patches, whiskers.
    translate(38f, 12f) {
        for (s in listOf(-1f, 1f)) {
            outlined(path { moveTo(s * 6.6f, -1.6f); lineTo(s * 6.4f, -9.4f); lineTo(s * 1f, -5.6f); close() })
            drawPath(path { moveTo(s * 5.6f, -3.6f); lineTo(s * 5.6f, -7.4f); lineTo(s * 2.8f, -5.4f); close() }, Ink)
        }
        outlinedOval(Offset.Zero, 7.2f, 6.2f)
        for (i in -1..1) drawLine(Ink, Offset(i * 1.7f, -5.8f), Offset(i * 1.3f, -3.6f + (if (i == 0) 0.6f else 0f)), 0.9f, StrokeCap.Round)
        for (s in listOf(-1f, 1f)) {
            oval(Offset(1f + s * 2.7f, -1f), 1f, 1.7f, Ink)
            oval(Offset(1.3f + s * 2.7f, -1.6f), 0.35f, 0.5f, Paper)
            for (i in 0..1) drawLine(Ink, Offset(1f + s * 4f, 1.6f + i * 1.1f), Offset(1f + s * 8.6f, 1f + i * 2.2f), 0.45f)
        }
        drawPath(path { moveTo(0f, 1f); lineTo(2f, 1f); lineTo(1f, 2.1f); close() }, Ink)
        drawPath(path { moveTo(-1f, 2.8f); quadraticTo(1f, 3.6f, 3f, 2.8f); quadraticTo(1f, 6f, -1f, 2.8f); close() }, Ink)
    }
}

// ---------------------------------------------------------------- Score and misses

/** Which of the seven bars (top, upper left, upper right, middle, lower left, lower right, bottom) each digit lights. */
private val DIGITS = arrayOf("1110111", "0010010", "1011101", "1011011", "0111010", "1101011", "1101111", "1010010", "1111111", "1111011")

/** [value] in slanted seven-bar digits, right-aligned at [right]. */
fun DrawScope.drawLcdNumber(value: Int, right: Float, top: Float, height: Float) {
    val w = height * 0.5f
    val step = w + height * 0.3f
    val half = height * 0.074f
    value.toString().reversed().forEachIndexed { i, digit ->
        val lit = DIGITS[digit - '0']
        val x = right - w - i * step
        fun at(px: Float, py: Float) = Offset(x + px * w + (1f - py) * height * 0.09f, top + py * height)
        // Each bar is a long hexagon with a hair of space at the corners.
        fun bar(k: Int, a: Offset, b: Offset) {
            if (lit[k] != '1') return
            val d = (b - a) / (b - a).getDistance()
            val n = Offset(-d.y, d.x) * half
            val p = a + d * (half * 0.35f)
            val q = b - d * (half * 0.35f)
            drawPath(path {
                moveTo(p.x, p.y); lineTo(p.x + d.x * half + n.x, p.y + d.y * half + n.y); lineTo(q.x - d.x * half + n.x, q.y - d.y * half + n.y)
                lineTo(q.x, q.y); lineTo(q.x - d.x * half - n.x, q.y - d.y * half - n.y); lineTo(p.x + d.x * half - n.x, p.y + d.y * half - n.y); close()
            }, Ink)
        }
        bar(0, at(0f, 0f), at(1f, 0f))
        bar(1, at(0f, 0f), at(0f, 0.5f))
        bar(2, at(1f, 0f), at(1f, 0.5f))
        bar(3, at(0f, 0.5f), at(1f, 0.5f))
        bar(4, at(0f, 0.5f), at(0f, 1f))
        bar(5, at(1f, 0.5f), at(1f, 1f))
        bar(6, at(0f, 1f), at(1f, 1f))
    }
}

/**
 * Up to three misses, filled from the right: a chick stepping out of its shell for each. A half miss
 * blinks; when it can't ([steady]), only half of it is shown.
 */
fun DrawScope.drawMisses(halfMisses: Int, right: Offset, time: Float, steady: Boolean) {
    for (i in 0 until 3) {
        val filled = (halfMisses - i * 2).coerceIn(0, 2)
        if (filled == 0 || filled == 1 && !steady && (time * 2.5f) % 1f > 0.6f) continue
        translate(right.x - i * 12.6f, right.y) {
            if (filled == 1 && steady) {
                drawContext.canvas.save()
                drawContext.canvas.clipRect(Rect(-6f, -7f, 0f, 7f))
                missIcon()
                drawContext.canvas.restore()
            } else missIcon()
        }
    }
}

private fun DrawScope.missIcon() {
    for (s in listOf(-1f, 1f)) drawPath(path { moveTo(0f, 0.4f); lineTo(s * 5f, -2.6f); lineTo(s * 3.4f, 1.6f); close() }, Ink)
    oval(Offset(0f, 0f), 2.3f, 2.8f, Ink)
    oval(Offset(0.3f, -3.4f), 2f, 2f, Ink)
    drawPath(path { moveTo(1.8f, -4.4f); lineTo(4f, -3.5f); lineTo(1.8f, -2.6f); close() }, Ink)
    for (s in listOf(-1f, 1f)) translate(s * 2.7f, 2.8f) { rotate(s * 32f, Offset.Zero) { outlined(shellHalf, Stroke(0.9f, join = StrokeJoin.Round)) } }
}
