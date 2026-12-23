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
import kotlin.math.abs
import kotlin.math.sin

/**
 * The farmyard, drawn in units of a fixed [WIDTH] × [HEIGHT] field so it keeps its proportions on any
 * screen; the caller scales it. All artwork is original and made here from simple shapes.
 */
object EggField {
    const val WIDTH = 180f
    const val HEIGHT = 120f
    const val GROUND = 110f

    /** Where an egg rests on its ramp at [progress] 0..1. */
    fun rampPoint(lane: Lane, progress: Float): Offset {
        val y0 = if (lane.upper) 38.5f else 71.5f
        return side(lane, Offset(23f + 28f * progress, y0 + 12.5f * progress))
    }

    /** The middle of the basket's opening in each catching position. */
    fun basket(lane: Lane): Offset = side(lane, Offset(57f, if (lane.upper) 57f else 90f))

    /** Where a missed egg lands. */
    fun splat(lane: Lane): Offset = side(lane, Offset(if (lane.upper) 58f else 52f, GROUND))

    /** Mirrors a point on the left for the coops on the right. */
    private fun side(lane: Lane, p: Offset) = if (lane.left) p else Offset(WIDTH - p.x, p.y)
}

private val Ink = Color(0xFF2B2A33)
private val Outline = Stroke(1f, cap = StrokeCap.Round, join = StrokeJoin.Round)
private val LcdTop = Color(0xFFDDE5CC)
private val LcdBottom = Color(0xFFC3CFB0)
private val Wood = Color(0xFFC98B4B)
private val WoodDark = Color(0xFF8F5A2B)
private val Roof = Color(0xFFC8402F)
private val RoofDark = Color(0xFF93291D)
private val Grass = Color(0xFF5FA548)
private val GrassDark = Color(0xFF3F8136)
private val Fur = Color(0xFFA9683A)
private val FurLight = Color(0xFFE8C08F)
private val Denim = Color(0xFF3B6FB5)
private val DenimDark = Color(0xFF274F87)
private val Straw = Color(0xFFF2C84B)
private val StrawDark = Color(0xFFBF8E1F)
private val KittenFur = Color(0xFFF39A3D)
private val Scarf = Color(0xFF2FA084)
private val Cream = Color(0xFFFFF8E7)
private val Shell = Color(0xFFFFFDF5)
private val Yolk = Color(0xFFFFB81F)
private val Chick = Color(0xFFFFD83A)
private val Beak = Color(0xFFF08A1D)

private fun path(block: Path.() -> Unit) = Path().apply(block)

private fun DrawScope.shape(p: Path, fill: Color, line: Color = Ink) {
    drawPath(p, fill)
    drawPath(p, line, style = Outline)
}

private fun DrawScope.blob(center: Offset, rx: Float, ry: Float, fill: Color, line: Color? = Ink) {
    val at = Offset(center.x - rx, center.y - ry)
    drawOval(fill, at, Size(rx * 2, ry * 2))
    if (line != null) drawOval(line, at, Size(rx * 2, ry * 2), style = Outline)
}

private inline fun DrawScope.mirrored(mirror: Boolean, crossinline block: DrawScope.() -> Unit) {
    if (mirror) scale(-1f, 1f, Offset(EggField.WIDTH / 2, 0f)) { block() } else block()
}

// ---------------------------------------------------------------- Scenery

private val upperRoof = path { moveTo(-4f, 19f); lineTo(10f, 7f); lineTo(29f, 19f); lineTo(26f, 22f); lineTo(-4f, 22f); close() }
private val lowerRoof = path { moveTo(-4f, 53f); lineTo(27f, 53f); lineTo(24f, 57f); lineTo(-4f, 57f); close() }
private val houseWall = path { moveTo(46f, 13f); lineTo(70f, 13f); lineTo(70f, 34f); lineTo(46f, 34f); close() }
private val houseRoof = path { moveTo(42f, 13.5f); lineTo(58f, 3f); lineTo(74f, 13.5f); close() }
private val tuft = path {
    moveTo(-7f, 0f); lineTo(-6f, -4f); lineTo(-3.5f, -1.2f); lineTo(-2f, -6f); lineTo(0f, -1.4f)
    lineTo(2.4f, -5.4f); lineTo(3.6f, -1.2f); lineTo(6.4f, -3.6f); lineTo(7f, 0f); close()
}

/** Everything that stands still: sky, coops, ramps, the friend's house and the ground. */
fun DrawScope.drawFarm() {
    drawRect(Brush.verticalGradient(listOf(LcdTop, LcdBottom), 0f, EggField.HEIGHT), size = Size(EggField.WIDTH, EggField.HEIGHT))
    // Far hills and a cloud, as faint as an unlit screen segment.
    blob(Offset(62f, 118f), 46f, 22f, Color(0x145B7A4A), null)
    blob(Offset(128f, 120f), 52f, 28f, Color(0x145B7A4A), null)
    blob(Offset(100f, 44f), 11f, 3.6f, Color(0x2EFFFFFF), null)
    blob(Offset(106f, 41.5f), 6f, 3.4f, Color(0x2EFFFFFF), null)

    // The steps an egg passes on each ramp.
    for (lane in Lane.entries) for (i in 0 until EggMovement.RAMP_STEPS) {
        blob(EggField.rampPoint(lane, i / (EggMovement.RAMP_STEPS - 1f)) + Offset(0f, 0.4f), 2.5f, 3f, Color(0x142B2A33), null)
    }

    // The friend's house, with its window dark inside.
    shape(houseWall, Color(0xFFF1DEB9))
    drawLine(Color(0x33905A2B), Offset(47f, 20f), Offset(50f, 20f), 0.6f)
    drawLine(Color(0x33905A2B), Offset(66f, 30f), Offset(69f, 30f), 0.6f)
    shape(houseRoof, Color(0xFF4E7FA8))
    drawRect(Color(0xFF3C3A4A), Offset(51f, 16f), Size(14f, 13f))
    drawRect(Ink, Offset(51f, 16f), Size(14f, 13f), style = Outline)

    for (right in listOf(false, true)) mirrored(right) {
        coop(upperRoof, 22f, 40f)
        coop(lowerRoof, 57f, 73f)
        ramp(0f)
        ramp(33f)
    }

    // The ground.
    drawRect(Grass, Offset(0f, EggField.GROUND), Size(EggField.WIDTH, EggField.HEIGHT - EggField.GROUND))
    drawLine(GrassDark, Offset(0f, EggField.GROUND), Offset(EggField.WIDTH, EggField.GROUND), 0.9f)
    for ((x, y) in listOf(8f to 113f, 30f to 118f, 76f to 113f, 92f to 118f, 106f to 113f, 146f to 118f, 172f to 113f)) {
        translate(x, y) { drawPath(tuft, GrassDark) }
    }
    for (right in listOf(false, true)) mirrored(right) {
        blob(Offset(4f, 107f), 8f, 6f, GrassDark)
        blob(Offset(13f, 109f), 7f, 4.6f, Grass)
        blob(Offset(12f, 107.4f), 0.9f, 0.9f, Color(0xFFFFE27A), null)
        blob(Offset(5f, 104.4f), 0.9f, 0.9f, Color(0xFFF7A8B8), null)
    }
}

private fun DrawScope.coop(roof: Path, top: Float, floor: Float) {
    drawRect(Color(0xFF6E4524), Offset(-2f, top), Size(24f, floor - top + 2f))
    for (i in 0..2) drawLine(Color(0x552B2A33), Offset(2f + i * 7f, top), Offset(2f + i * 7f, floor), 0.6f)
    // Straw bedding, then the floor the ramp hangs from.
    drawRect(Straw, Offset(-2f, floor - 2.6f), Size(24f, 3f))
    for (i in 0..5) drawLine(StrawDark, Offset(1f + i * 3.6f, floor - 2.4f), Offset(2.6f + i * 3.6f, floor + 0.4f), 0.5f)
    drawRect(Wood, Offset(-2f, floor), Size(25f, 3.2f))
    drawRect(Ink, Offset(-2f, floor), Size(25f, 3.2f), style = Outline)
    shape(roof, Roof)
    drawLine(RoofDark, Offset(0f, top - 1.6f), Offset(24f, top - 1.6f), 0.9f)
}

private fun DrawScope.ramp(down: Float) {
    // The posts stop at the ground; the upper one's stops at the lower ramp's coop.
    val foot = if (down == 0f) 55f else EggField.GROUND
    drawRect(WoodDark, Offset(18f, 44f + down), Size(2.4f, foot - 44f - down))
    drawLine(WoodDark, Offset(20f, 53f + down), Offset(36f, 49.5f + down), 1.6f)
    val board = path { moveTo(20f, 40.6f + down); lineTo(52.5f, 55f + down); lineTo(51.6f, 57.4f + down); lineTo(20f, 43.6f + down); close() }
    shape(board, Wood)
}

// ---------------------------------------------------------------- Hens

/** The hen in [lane]'s coop: [laying] 0..1 pushes an egg out; [resting] hens sleep. */
fun DrawScope.drawHen(lane: Lane, laying: Float, resting: Boolean, time: Float) = mirrored(!lane.left) {
    val down = if (lane.upper) 0f else 33f
    val push = sin(laying * PI.toFloat())
    val breath = sin(time * 2.2f + lane.ordinal * 1.7f) * 0.25f
    translate(0f, down - push * 2f) {
        // Tail, body and wing.
        shape(path { moveTo(4f, 31f); quadraticTo(-3f, 27f, 1f, 22.6f); quadraticTo(5f, 26f, 9f, 28f); close() }, Color(0xFFE6E0D4))
        blob(Offset(9.6f, 33.6f - breath * 0.5f), 7.4f, 5.6f + breath, Cream)
        drawArc(Ink, 10f, 150f, false, Offset(5f, 29.5f), Size(8f, 6.5f), style = Outline)
        val headY = if (resting) 29.6f else 26.6f
        // Comb, head, beak, wattle.
        for (i in 0..2) blob(Offset(13f + i * 1.9f, headY - 4f + abs(i - 1) * 0.5f), 1.3f, 1.6f, Roof, null)
        blob(Offset(15f, headY), 3.8f, 3.8f, Cream)
        shape(path { moveTo(18.2f, headY - 1f); lineTo(22f, headY + 0.6f + push); lineTo(18.2f, headY + 1.6f); close() }, Beak)
        blob(Offset(17.6f, headY + 3f), 1f, 1.5f, Roof, null)
        if (resting) {
            drawArc(Ink, 10f, 160f, false, Offset(14.6f, headY - 1.6f), Size(2.6f, 1.8f), style = Outline)
        } else {
            blob(Offset(16f, headY - 0.6f), 0.8f, 1f, Ink, null)
        }
    }
    if (resting) {
        // Little z's floating up, the right way round on both sides.
        for (i in 0..1) {
            val t = ((time * 0.35f + i * 0.5f) % 1f)
            val s = 1.6f + t * 1.2f
            val flip = if (lane.left) 1f else -1f
            val c = Offset(24f + t * 4f, 28f + down - t * 7f)
            drawPath(
                path { moveTo(c.x - s * flip, c.y - s); lineTo(c.x + s * flip, c.y - s); lineTo(c.x - s * flip, c.y + s); lineTo(c.x + s * flip, c.y + s) },
                Ink.copy(alpha = 0.7f * (1f - t)), style = Outline,
            )
        }
    }
}

// ---------------------------------------------------------------- Eggs

private val eggShape = path {
    moveTo(0f, -3.6f)
    cubicTo(1.9f, -3.6f, 2.8f, -0.8f, 2.8f, 0.7f)
    cubicTo(2.8f, 2.4f, 1.6f, 3.4f, 0f, 3.4f)
    cubicTo(-1.6f, 3.4f, -2.8f, 2.4f, -2.8f, 0.7f)
    cubicTo(-2.8f, -0.8f, -1.9f, -3.6f, 0f, -3.6f)
    close()
}
private val splash = path {
    moveTo(-9f, 1f); quadraticTo(-7f, -2.4f, -3.6f, -1.4f); quadraticTo(0f, -3.6f, 3.4f, -1.2f)
    quadraticTo(7.4f, -2.2f, 9f, 1f); quadraticTo(4f, 3f, 0f, 2.4f); quadraticTo(-5f, 3.2f, -9f, 1f); close()
}
private val shellHalf = path {
    moveTo(-2.8f, -0.4f); lineTo(-1.6f, -1.8f); lineTo(-0.5f, -0.4f); lineTo(0.7f, -1.9f); lineTo(1.7f, -0.5f); lineTo(2.8f, -1.2f)
    cubicTo(2.8f, 1.6f, 1.6f, 2.8f, 0f, 2.8f); cubicTo(-1.6f, 2.8f, -2.8f, 1.6f, -2.8f, -0.4f); close()
}

fun DrawScope.drawEgg(at: Offset, degrees: Float = 0f, size: Float = 1f, alpha: Float = 1f) {
    translate(at.x, at.y) {
        rotate(degrees, Offset.Zero) {
            scale(size, size, Offset.Zero) {
                drawPath(eggShape, Shell, alpha = alpha)
                drawOval(Color.White, Offset(-1.6f, -2f), Size(1.2f, 2f), alpha = alpha)
                drawPath(eggShape, Ink, alpha = alpha, style = Outline)
            }
        }
    }
}

/** An egg wherever it is in its life. [calm] leaves out the flying bits, for players who turned animations down. */
fun DrawScope.drawEggState(egg: Egg, calm: Boolean = false) {
    val way = if (egg.lane.left) 1f else -1f
    when (egg.phase) {
        EggPhase.Spawning -> drawEgg(EggField.rampPoint(egg.lane, 0f), size = 0.4f + 0.6f * (egg.age / EggMovement.SPAWN_SECONDS).coerceAtMost(1f))
        // It rolls one and a half times on the way down.
        EggPhase.Falling -> drawEgg(EggField.rampPoint(egg.lane, egg.progress), way * 540f * egg.progress)
        EggPhase.Caught -> {
            val t = (egg.age / EggMovement.CAUGHT_SECONDS).coerceIn(0f, 1f)
            val from = EggField.rampPoint(egg.lane, 1f)
            val to = EggField.basket(egg.lane) + Offset(0f, 1f)
            drawEgg(Offset(from.x + (to.x - from.x) * t, from.y + (to.y - from.y) * t - sin(t * PI.toFloat()) * 4f), way * 540f + way * 120f * t, alpha = 1f - (t - 0.8f).coerceAtLeast(0f) * 5f)
        }
        EggPhase.Missed -> {
            val t = (egg.age / EggMovement.DROP_SECONDS).coerceIn(0f, 1f)
            val from = EggField.rampPoint(egg.lane, 1f)
            val to = EggField.splat(egg.lane)
            drawEgg(Offset(from.x + (to.x - from.x) * t, from.y + (to.y - 3f - from.y) * t * t), way * (540f + 260f * t))
        }
        EggPhase.Broken -> drawBroken(egg, way, calm)
    }
}

private fun DrawScope.drawBroken(egg: Egg, way: Float, calm: Boolean) {
    val at = EggField.splat(egg.lane)
    val fade = ((EggMovement.BROKEN_SECONDS - egg.age) / 0.3f).coerceIn(0f, 1f)
    val spread = if (calm) 1f else (egg.age / 0.12f).coerceAtMost(1f)
    translate(at.x, at.y) {
        if (!egg.half) {
            scale(0.4f + 0.6f * spread, spread, Offset.Zero) {
                drawPath(splash, Color.White, alpha = fade)
                drawPath(splash, Ink, alpha = fade, style = Outline)
            }
            drawCircle(Yolk, 2.6f * spread, Offset(0.6f, -0.6f), alpha = fade)
            drawCircle(Color.White, 0.7f, Offset(-0.2f, -1.4f), alpha = fade * 0.9f)
        }
        for (s in listOf(-1f, 1f)) translate(s * (4f + 4.5f * spread), -1.6f) {
            rotate(s * 38f, Offset.Zero) {
                drawPath(shellHalf, Shell, alpha = fade)
                drawPath(shellHalf, Ink, alpha = fade, style = Outline)
            }
        }
        if (!calm && egg.age < 0.3f) {
            // A comic-book burst as it lands.
            val t = egg.age / 0.3f
            for (i in 0..6) rotate(-90f + (i - 3) * 27f, Offset.Zero) {
                drawLine(Ink, Offset(6f + 6f * t, 0f), Offset(9f + 9f * t, 0f), 1f, StrokeCap.Round, alpha = 1f - t)
            }
        }
    }
    // Under the friend's eye a chick hops out unhurt and runs home: only half a miss.
    if (egg.half) {
        val t = egg.age / EggMovement.BROKEN_SECONDS
        val hop = if (calm) 0f else abs(sin(egg.age * 14f)) * 2.6f
        drawChick(Offset(at.x - way * t * t * 46f, at.y - 4.4f - hop), facingLeft = egg.lane.left, alpha = fade)
    }
}

fun DrawScope.drawChick(at: Offset, facingLeft: Boolean, size: Float = 1f, alpha: Float = 1f) {
    translate(at.x, at.y) {
        scale(if (facingLeft) -size else size, size, Offset.Zero) {
            for (x in listOf(-1f, 1.4f)) drawLine(Beak, Offset(x, 3f), Offset(x + 0.4f, 5f), 0.8f, alpha = alpha)
            drawCircle(Chick, 3.6f, Offset(0f, 0.6f), alpha)
            drawCircle(Ink, 3.6f, Offset(0f, 0.6f), alpha, style = Outline)
            drawCircle(Chick, 2.7f, Offset(1.8f, -3.2f), alpha)
            drawCircle(Ink, 2.7f, Offset(1.8f, -3.2f), alpha, style = Outline)
            drawCircle(Ink, 0.6f, Offset(2.6f, -3.6f), alpha)
            drawPath(chickBeak, Beak, alpha)
            drawArc(Ink, 10f, 150f, false, Offset(-2.4f, -0.8f), Size(3f, 2.6f), alpha, Outline)
        }
    }
}

private val chickBeak = path { moveTo(4.2f, -3.8f); lineTo(6.6f, -2.8f); lineTo(4.2f, -2f); close() }

// ---------------------------------------------------------------- Characters

private val hatCrown = path { moveTo(-8f, -20f); quadraticTo(-7.4f, -30f, 0f, -30f); quadraticTo(7.4f, -30f, 8f, -20f); close() }
private val basketBody = path { moveTo(-8.4f, 0f); lineTo(8.4f, 0f); quadraticTo(7.6f, 9f, 3.6f, 9.4f); lineTo(-3.6f, 9.4f); quadraticTo(-7.6f, 9f, -8.4f, 0f); close() }

/** Where the bear holds the basket between two positions, for a quick glide instead of a jump. */
class BasketPose(val basket: Offset, val facing: Float) {
    companion object {
        fun at(lane: Lane) = BasketPose(EggField.basket(lane), if (lane.left) -1f else 1f)
        fun between(from: BasketPose, to: BasketPose, t: Float) = BasketPose(
            Offset(from.basket.x + (to.basket.x - from.basket.x) * t, from.basket.y + (to.basket.y - from.basket.y) * t),
            from.facing + (to.facing - from.facing) * t,
        )
    }
}

/**
 * Bruno the bear cub, in dungarees and a straw hat, reaching his basket out to [pose].
 * [bounce] 0..1 dips the basket as an egg lands in it; [sad] is his face when the round is lost.
 */
fun DrawScope.drawBear(pose: BasketPose, bounce: Float = 0f, eggsInside: Int = 0, sad: Boolean = false, time: Float = 0f) {
    val f = pose.facing
    val body = Offset(EggField.WIDTH / 2 + f * 3f, 82f)
    val basket = pose.basket + Offset(0f, bounce * 2.2f)
    drawOval(Color(0x33203018), Offset(body.x - 17f, EggField.GROUND - 1.6f), Size(34f, 4.4f))
    // Legs and boots: the front foot steps towards the basket.
    for (s in listOf(-1f, 1f)) {
        val foot = Offset(body.x + s * 5f + f * (if (s * f > 0) 3.5f else 0f), EggField.GROUND - 3f)
        drawLine(Ink, Offset(body.x + s * 4.6f, body.y + 10f), foot, 9f, StrokeCap.Round)
        drawLine(DenimDark, Offset(body.x + s * 4.6f, body.y + 10f), foot, 7f, StrokeCap.Round)
        blob(foot + Offset(f * 1.6f, 1.2f), 6f, 3.2f, Color(0xFF7A4A2A))
    }
    // The far arm, behind the body.
    arm(Offset(body.x + f * 2f, body.y - 5f), basket + Offset(-f * 3f, -5.4f))
    // Body: shirt, then dungarees with a bib and a patch.
    blob(body, 12f, 14f, Color(0xFFF6E9D2))
    drawPath(path {
        moveTo(body.x - 12f, body.y + 1f); quadraticTo(body.x - 12f, body.y + 14f, body.x, body.y + 14.6f)
        quadraticTo(body.x + 12f, body.y + 14f, body.x + 12f, body.y + 1f); close()
    }, Denim)
    drawRoundRect(Denim, Offset(body.x - 6.4f + f * 2f, body.y - 7f), Size(12.8f, 10f), CornerRadius(1.6f))
    drawRoundRect(DenimDark, Offset(body.x - 3f + f * 2f, body.y - 3.4f), Size(6f, 4.6f), CornerRadius(1f), style = Outline)
    for (s in listOf(-1f, 1f)) {
        drawLine(Denim, Offset(body.x + s * 5f + f * 2f, body.y - 6f), Offset(body.x + s * 7f, body.y - 11.4f), 2.2f)
        drawCircle(Straw, 0.9f, Offset(body.x + s * 5f + f * 2f, body.y - 5.4f))
    }
    drawOval(Ink, Offset(body.x - 12f, body.y - 14f), Size(24f, 28f), style = Outline)

    // Head: ears, face, muzzle, hat.
    translate(body.x + f * 2.4f, body.y - 8f + sin(time * 2.4f) * 0.4f) {
        for (s in listOf(-1f, 1f)) {
            blob(Offset(s * 9.4f, -19.4f), 4f, 4f, Fur)
            blob(Offset(s * 9.4f, -19.2f), 1.9f, 1.9f, FurLight, null)
        }
        blob(Offset(0f, -12f), 12f, 10.6f, Fur)
        blob(Offset(f * 4.6f, -8.4f), 6.2f, 4.8f, FurLight)
        blob(Offset(f * 6.4f, -11.2f), 2f, 1.4f, Ink, null)
        for (s in listOf(-1f, 1f)) {
            val eye = Offset(f * 3.4f + s * 4.2f, -14.6f)
            blob(eye, 1.9f, 2.4f, Color.White)
            blob(eye + Offset(f * 0.6f, if (sad) 0.9f else 0.2f), 1f, 1.3f, Ink, null)
            if (sad) drawLine(Ink, eye + Offset(-s * 2f, -4.2f), eye + Offset(s * 2f, -2.8f), 1f, StrokeCap.Round)
        }
        if (sad) drawArc(Ink, 200f, 140f, false, Offset(f * 4.6f - 2.6f, -7f), Size(5.2f, 3.6f), style = Outline)
        else drawArc(Ink, 20f, 140f, false, Offset(f * 4.6f - 3f, -10.4f), Size(6f, 4.4f), style = Outline)
        blob(Offset(0f, -20.4f), 15f, 3.2f, Straw)
        shape(hatCrown, Straw)
        drawLine(Roof, Offset(-7.6f, -21.8f), Offset(7.6f, -21.8f), 2.4f)
        drawLine(StrawDark, Offset(-4f, -27f), Offset(4f, -27f), 0.6f)
    }

    // The basket, then the near arm holding its handle.
    drawBasket(basket, eggsInside)
    arm(Offset(body.x + f * 6f, body.y - 3f), basket + Offset(f * 1.5f, -6.4f))
}

private fun DrawScope.arm(from: Offset, to: Offset) {
    drawLine(Ink, from, to, 6.2f, StrokeCap.Round)
    drawLine(Color(0xFFF6E9D2), from, to, 4.4f, StrokeCap.Round)
    val hand = from + (to - from) * 0.97f
    blob(hand, 3f, 3f, Fur)
}

fun DrawScope.drawBasket(at: Offset, eggsInside: Int = 0) {
    translate(at.x, at.y) {
        drawArc(WoodDark, 180f, 180f, false, Offset(-7f, -8f), Size(14f, 16f), style = Stroke(1.8f))
        blob(Offset.Zero, 8.4f, 2.2f, Color(0xFF5B3A1C))
        for (i in 0 until eggsInside.coerceAtMost(3)) drawEgg(Offset(-4f + i * 4f, -0.8f + (i % 2) * 0.4f), -14f + i * 14f, 0.8f)
        shape(basketBody, Straw)
        for (y in listOf(2.6f, 5.4f)) drawLine(StrawDark, Offset(-7.6f + y * 0.2f, y), Offset(7.6f - y * 0.2f, y), 0.8f)
        for (i in -2..2) drawLine(StrawDark, Offset(i * 3f, 0.8f), Offset(i * 2.2f, 8.6f), 0.7f)
        drawRoundRect(StrawDark, Offset(-9f, -1f), Size(18f, 2.4f), CornerRadius(1.2f))
        drawRoundRect(Ink, Offset(-9f, -1f), Size(18f, 2.4f), CornerRadius(1.2f), style = Outline)
    }
}

/** Tilly the kitten at the window of her house, [shown] 0..1 of the way out and waving. */
fun DrawScope.drawFriend(shown: Float, time: Float) {
    if (shown <= 0f) {
        shutters(0f)
        return
    }
    drawContext.canvas.save()
    // Only what is in the window frame, or leaning over the sill, can be seen.
    drawContext.canvas.clipRect(Rect(44f, 8f, 78f, 29f))
    translate(58f, 24f + (1f - shown) * 17f) {
        for (s in listOf(-1f, 1f)) shape(path { moveTo(s * 5.6f, -5f); lineTo(s * 5f, -11.4f); lineTo(s * 1.2f, -7.8f); close() }, KittenFur)
        blob(Offset(0f, 7f), 5.4f, 5f, KittenFur)
        blob(Offset(0f, -2.6f), 6.4f, 5.6f, KittenFur)
        for (i in -1..1) drawLine(Color(0xFFC96F1C), Offset(i * 1.8f, -8f), Offset(i * 1.5f, -6f), 0.8f, StrokeCap.Round)
        blob(Offset(0f, -0.6f), 3f, 2.2f, Cream, null)
        for (s in listOf(-1f, 1f)) {
            blob(Offset(s * 2.7f, -3.6f), 1f, 1.4f, Ink, null)
            blob(Offset(s * 2.4f, -4.1f), 0.35f, 0.4f, Color.White, null)
            drawLine(Ink, Offset(s * 3.4f, -0.8f), Offset(s * 7.6f, -1.4f), 0.4f)
            drawLine(Ink, Offset(s * 3.4f, 0f), Offset(s * 7.4f, 0.6f), 0.4f)
        }
        drawPath(path { moveTo(-0.9f, -1.8f); lineTo(0.9f, -1.8f); lineTo(0f, -0.8f); close() }, Color(0xFFE2607A))
        drawArc(Ink, 20f, 140f, false, Offset(-1.6f, -1.4f), Size(3.2f, 2.2f), style = Stroke(0.7f, cap = StrokeCap.Round))
        drawRoundRect(Scarf, Offset(-5f, 2.2f), Size(10f, 2.6f), CornerRadius(1.3f))
    }
    drawContext.canvas.restore()
    shutters(shown)
    // The waving paw comes over the sill once she is out.
    if (shown > 0.6f) {
        val wave = sin(time * 7f) * 16f
        rotate(24f + wave, Offset(64f, 27f)) {
            drawLine(Ink, Offset(64f, 27f), Offset(64f, 19f), 4.4f, StrokeCap.Round)
            drawLine(KittenFur, Offset(64f, 27f), Offset(64f, 19f), 2.8f, StrokeCap.Round)
        }
    }
    drawRoundRect(Wood, Offset(49f, 28f), Size(18f, 2.6f), CornerRadius(0.6f))
    drawRoundRect(Ink, Offset(49f, 28f), Size(18f, 2.6f), CornerRadius(0.6f), style = Outline)
}

/** Closed over the window at 0, folded back beside it at 1. */
private fun DrawScope.shutters(open: Float) {
    val w = 7f * (1f - open) + 1.8f * open
    for (s in listOf(-1f, 1f)) {
        val x = if (s < 0) 51f - w * open else 65f - w * (1f - open)
        drawRect(Scarf, Offset(x, 16f), Size(w, 13f))
        drawRect(Ink, Offset(x, 16f), Size(w, 13f), style = Outline)
        if (open < 0.4f) for (i in 0..2) drawLine(Color(0x66203018), Offset(x + 1.4f, 19f + i * 3.4f), Offset(x + w - 1.4f, 19f + i * 3.4f), 0.7f)
    }
    if (open < 1f) {
        drawRoundRect(Wood, Offset(49f, 28f), Size(18f, 2.6f), CornerRadius(0.6f))
        drawRoundRect(Ink, Offset(49f, 28f), Size(18f, 2.6f), CornerRadius(0.6f), style = Outline)
    }
}

// ---------------------------------------------------------------- Score and misses

/** Which of the seven bars (top, upper left, upper right, middle, lower left, lower right, bottom) each digit lights. */
private val DIGITS = arrayOf("1110111", "0010010", "1011101", "1011011", "0111010", "1101011", "1101111", "1010010", "1111111", "1111011")

/** [value] in slanted seven-bar digits, right-aligned at [right], with the unlit bars faintly showing. */
fun DrawScope.drawLcdNumber(value: Int, right: Float, top: Float, height: Float, places: Int) {
    val text = value.toString()
    val w = height * 0.5f
    val step = w + height * 0.24f
    val bar = height * 0.13f
    for (i in 0 until maxOf(places, text.length)) {
        val lit = text.getOrNull(text.length - 1 - i)?.let { DIGITS[it - '0'] }
        val x = right - w - i * step
        fun at(px: Float, py: Float) = Offset(x + px * w + (1f - py) * height * 0.09f, top + py * height)
        fun bar(on: Boolean, a: Offset, b: Offset) = drawLine(if (on) Ink else Color(0x0F2B2A33), a + (b - a) * 0.12f, b + (a - b) * 0.12f, bar)
        fun on(k: Int) = lit != null && lit[k] == '1'
        bar(on(0), at(0f, 0f), at(1f, 0f))
        bar(on(1), at(0f, 0f), at(0f, 0.5f))
        bar(on(2), at(1f, 0f), at(1f, 0.5f))
        bar(on(3), at(0f, 0.5f), at(1f, 0.5f))
        bar(on(4), at(0f, 0.5f), at(0f, 1f))
        bar(on(5), at(1f, 0.5f), at(1f, 1f))
        bar(on(6), at(0f, 1f), at(1f, 1f))
    }
}

/**
 * Three places for misses, filled from the left with broken eggs. A half miss is half an egg, and it
 * blinks unless [steady].
 */
fun DrawScope.drawMisses(halfMisses: Int, center: Offset, time: Float, steady: Boolean) {
    for (i in 0 until 3) {
        val filled = (halfMisses - i * 2).coerceIn(0, 2)
        translate(center.x + (i - 1) * 10f, center.y) {
            scale(1.15f, 1.15f, Offset.Zero) {
                drawPath(eggShape, Color(0x142B2A33))
                val shown = filled == 2 || filled == 1 && (steady || (time * 2.5f) % 1f < 0.65f)
                if (shown) {
                    drawContext.canvas.save()
                    if (filled == 1) drawContext.canvas.clipRect(Rect(-4f, -5f, 0f, 5f))
                    drawPath(eggShape, Roof)
                    drawContext.canvas.restore()
                    drawPath(eggShape, Ink, style = Outline)
                    drawPath(crack, if (filled == 2) Color.White else Ink, style = Stroke(0.8f, join = StrokeJoin.Round))
                }
            }
        }
    }
}

private val crack = path { moveTo(0.4f, -3.4f); lineTo(-0.8f, -1.4f); lineTo(0.8f, 0f); lineTo(-0.6f, 1.6f); lineTo(0.2f, 3.2f) }
