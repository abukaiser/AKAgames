package com.akagames.app.games.racer

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private val Trim = Color(0xFF17181C)
private val TrimLight = Color(0xFF2A2C32)
private val Leather = Color(0xFF1B1C20)
private val Skin = Color(0xFFC98E68)
private val SkinShade = Color(0xFFA9714F)
private val Sleeve = Color(0xFF2B3442)

/**
 * The inside of your car, over the road: the bonnet, the dashboard with two dials, the steering
 * wheel in your hands (turning as you steer), the pillars and the mirrors.
 */
internal fun DrawScope.drawCockpit(f: Frame) {
    val w = size.width
    val h = size.height
    val state = f.state
    val cam = f.cam
    val paint = f.car.paint()

    // The bonnet, in your car's paint, seen over the dashboard.
    val cx = (state.playerX - RacerRules.CENTER_LINE) * LAT
    val zA = 0.95f
    val zB = 2.3f
    val bonnet = Path().apply {
        moveTo(cam.sx(cx - 0.95f, zA), cam.sy(0.9f, zA))
        lineTo(cam.sx(cx - 0.8f, zB), cam.sy(0.86f, zB))
        quadraticTo(cam.sx(cx, zB + 0.15f), cam.sy(0.9f, zB + 0.15f), cam.sx(cx + 0.8f, zB), cam.sy(0.86f, zB))
        lineTo(cam.sx(cx + 0.95f, zA), cam.sy(0.9f, zA))
        close()
    }
    val top = cam.sy(0.86f, zB)
    drawPath(bonnet, Brush.verticalGradient(listOf(paint.lighter(0.18f), paint, paint.darker(0.6f)), startY = top, endY = h * 0.8f))
    drawLine(Color.White.copy(alpha = 0.18f), Offset(cam.sx(cx, zB), top + 2f), Offset(cam.sx(cx, zA), cam.sy(0.9f, zA)), strokeWidth = 2f)

    // Dashboard across the bottom, higher in the middle.
    val dashTop = h * 0.72f
    val dash = Path().apply {
        moveTo(0f, dashTop + h * 0.03f)
        cubicTo(w * 0.25f, dashTop - h * 0.02f, w * 0.75f, dashTop - h * 0.02f, w, dashTop + h * 0.03f)
        lineTo(w, h)
        lineTo(0f, h)
        close()
    }
    drawPath(dash, Brush.verticalGradient(listOf(TrimLight, Trim, Color(0xFF0C0D10)), startY = dashTop - h * 0.02f, endY = h))
    drawPath(Path().apply {
        moveTo(0f, dashTop + h * 0.03f)
        cubicTo(w * 0.25f, dashTop - h * 0.02f, w * 0.75f, dashTop - h * 0.02f, w, dashTop + h * 0.03f)
    }, Color.White.copy(alpha = 0.08f), style = Stroke(2f))
    // Air vents.
    for (vx in listOf(w * 0.08f, w * 0.86f)) {
        drawRoundRect(Color(0xFF0B0C0E), Offset(vx, dashTop + h * 0.07f), Size(w * 0.06f, h * 0.05f), CornerRadius(h * 0.012f))
        for (k in 1..3) drawLine(TrimLight, Offset(vx + 3f, dashTop + h * (0.07f + k * 0.0125f)), Offset(vx + w * 0.06f - 3f, dashTop + h * (0.07f + k * 0.0125f)), 1.5f)
    }

    // The instrument hood with a speedometer and a rev counter.
    val wheelC = Offset(w * 0.5f, h * 1.04f)
    val wheelR = min(h * 0.4f, w * 0.2f)
    val r = min(h * 0.085f, w * 0.05f)
    val hoodW = r * 5.6f
    drawRoundRect(Color(0xFF0E0F12), Offset(wheelC.x - hoodW / 2, dashTop - r * 1.25f), Size(hoodW, r * 3.2f), CornerRadius(r * 0.9f))
    val gy = dashTop + r * 0.35f
    drawDial(Offset(wheelC.x - r * 1.35f, gy), r, state.speed / 280f, "km/h")
    val rpm = if (state.speed <= 1f) 0.1f else 0.25f + ((state.speed % 55f) / 55f) * 0.6f + (if (state.gas) 0.1f else 0f)
    drawDial(Offset(wheelC.x + r * 1.35f, gy), r, rpm, "rpm")

    // Steering wheel and hands, turning with the car.
    val turn = state.lean * 65f + (if (state.isOver) 0f else state.steering * 10f)
    rotate(turn, wheelC) { drawWheel(wheelC, wheelR) }

    // Pillars, roof lining and mirrors frame the windscreen.
    drawPath(Path().apply {
        moveTo(0f, 0f); lineTo(w * 0.13f, 0f); lineTo(w * 0.03f, h * 0.7f); lineTo(0f, h * 0.72f); close()
    }, Brush.horizontalGradient(listOf(Trim, TrimLight), startX = 0f, endX = w * 0.13f))
    drawPath(Path().apply {
        moveTo(w, 0f); lineTo(w * 0.87f, 0f); lineTo(w * 0.97f, h * 0.7f); lineTo(w, h * 0.72f); close()
    }, Brush.horizontalGradient(listOf(TrimLight, Trim), startX = w * 0.87f, endX = w))
    drawPath(Path().apply {
        moveTo(0f, 0f); lineTo(w, 0f); lineTo(w, h * 0.05f)
        quadraticTo(w * 0.5f, h * 0.11f, 0f, h * 0.05f); close()
    }, Brush.verticalGradient(listOf(Color(0xFF26282D), Trim), startY = 0f, endY = h * 0.1f))
    // Rear-view mirror.
    val mw = w * 0.2f
    val mh = h * 0.085f
    drawRect(Trim, Offset(w * 0.5f - 3f, h * 0.06f), Size(6f, h * 0.04f))
    drawRoundRect(Trim, Offset(w * 0.5f - mw / 2 - 4f, h * 0.095f - 4f), Size(mw + 8f, mh + 8f), CornerRadius(mh * 0.45f))
    drawRoundRect(
        Brush.verticalGradient(listOf(lighten(f.palette.skyTop), f.palette.asphalt.lighter(0.25f)), startY = h * 0.095f, endY = h * 0.095f + mh),
        Offset(w * 0.5f - mw / 2, h * 0.095f), Size(mw, mh), CornerRadius(mh * 0.4f),
    )
    // Side mirrors in the car's paint.
    for (left in listOf(true, false)) {
        val sw = w * 0.085f
        val sh = h * 0.11f
        val x = if (left) w * 0.015f else w * 0.985f - sw
        val y = h * 0.5f
        drawRoundRect(paint.darker(0.8f), Offset(x - 3f, y - 3f), Size(sw + 6f, sh + 6f), CornerRadius(sh * 0.35f))
        drawRoundRect(
            Brush.verticalGradient(listOf(lighten(f.palette.skyLow), f.palette.ground.darker(0.8f)), startY = y, endY = y + sh),
            Offset(x, y), Size(sw, sh), CornerRadius(sh * 0.3f),
        )
    }
    // A faint reflection on the glass.
    drawPath(Path().apply {
        moveTo(w * 0.55f, h * 0.06f); lineTo(w * 0.68f, h * 0.06f); lineTo(w * 0.42f, h * 0.68f); lineTo(w * 0.3f, h * 0.68f); close()
    }, Color.White.copy(alpha = 0.035f))
}

private fun lighten(c: Color) = c.lighter(0.25f)

/** A round dial with ticks and a needle; [value] is 0..1 of its sweep. */
private fun DrawScope.drawDial(c: Offset, r: Float, value: Float, unit: String) {
    drawCircle(Color(0xFF07080A), r * 1.08f, c)
    drawCircle(Brush.radialGradient(listOf(Color(0xFF1C2230), Color(0xFF0D1016)), c, r), r, c)
    val start = 135f
    val sweep = 270f
    for (i in 0..12) {
        val a = ((start + sweep * i / 12f) * PI / 180f).toFloat()
        val inner = if (i % 2 == 0) 0.74f else 0.82f
        val red = i >= 10
        drawLine(
            if (red) Color(0xFFE5484D) else Color(0xFFE6E9EE),
            Offset(c.x + cos(a) * r * inner, c.y + sin(a) * r * inner),
            Offset(c.x + cos(a) * r * 0.92f, c.y + sin(a) * r * 0.92f),
            strokeWidth = if (i % 2 == 0) r * 0.05f else r * 0.03f,
        )
    }
    val a = ((start + sweep * value.coerceIn(0f, 1f)) * PI / 180f).toFloat()
    drawLine(Color(0xFFFF5A36), c, Offset(c.x + cos(a) * r * 0.8f, c.y + sin(a) * r * 0.8f), strokeWidth = r * 0.07f, cap = StrokeCap.Round)
    drawCircle(Color(0xFF2B2F38), r * 0.12f, c)
    drawCircle(Color(0x33FFFFFF), r, c, style = Stroke(r * 0.04f))
    if (unit.isNotEmpty()) drawRect(Color(0x22FFFFFF), Offset(c.x - r * 0.25f, c.y + r * 0.45f), Size(r * 0.5f, r * 0.08f))
}

/** The wheel at [c] with radius [r], three spokes, and two hands on the rim. */
private fun DrawScope.drawWheel(c: Offset, r: Float) {
    val rim = r * 0.13f
    // Spokes and the boss.
    for (deg in listOf(180f, 0f, 90f)) {
        val a = (deg * PI / 180f).toFloat()
        val end = Offset(c.x + cos(a) * r, c.y + sin(a) * r)
        drawLine(Leather, c, end, strokeWidth = r * (if (deg == 90f) 0.22f else 0.17f))
    }
    drawCircle(Brush.radialGradient(listOf(Color(0xFF34363D), Leather), c, r * 0.32f), r * 0.3f, c)
    drawCircle(Color(0xFF4A4D55), r * 0.1f, c)
    // The rim, with a highlight on top and a marker at twelve o'clock.
    drawCircle(Leather, r, c, style = Stroke(rim))
    drawArc(Color(0x33FFFFFF), 200f, 140f, false, Offset(c.x - r + rim * 0.2f, c.y - r + rim * 0.2f), Size((r - rim * 0.2f) * 2, (r - rim * 0.2f) * 2), style = Stroke(rim * 0.25f))
    drawArc(Color(0xFFD5A24A), 266f, 8f, false, Offset(c.x - r, c.y - r), Size(r * 2, r * 2), style = Stroke(rim))
    // Hands at ten to two, with sleeves running off the bottom of the screen.
    for (side in listOf(-1f, 1f)) {
        val a = ((if (side < 0) 212f else 328f) * PI / 180f).toFloat()
        val hand = Offset(c.x + cos(a) * r, c.y + sin(a) * r)
        val elbow = Offset(c.x + side * r * 1.55f, c.y + r * 0.35f)
        drawLine(Sleeve, hand, elbow, strokeWidth = r * 0.3f, cap = StrokeCap.Round)
        drawLine(Color(0xFF39455A), Offset(hand.x + (elbow.x - hand.x) * 0.15f, hand.y + (elbow.y - hand.y) * 0.15f), Offset(hand.x + (elbow.x - hand.x) * 0.22f, hand.y + (elbow.y - hand.y) * 0.22f), strokeWidth = r * 0.32f)
        translate(hand.x, hand.y) {
            rotate((a * 180f / PI).toFloat() + 90f, Offset.Zero) {
                // A fist round the rim: palm, then fingers wrapped over it, then the thumb.
                drawRoundRect(SkinShade, Offset(-r * 0.15f, -r * 0.1f), Size(r * 0.3f, r * 0.26f), CornerRadius(r * 0.1f))
                drawRoundRect(Skin, Offset(-r * 0.14f, -r * 0.15f), Size(r * 0.28f, r * 0.2f), CornerRadius(r * 0.09f))
                for (k in 0 until 3) drawLine(SkinShade, Offset(-r * 0.07f + k * r * 0.07f, -r * 0.13f), Offset(-r * 0.07f + k * r * 0.07f, -r * 0.03f), strokeWidth = r * 0.012f)
                drawRoundRect(Skin, Offset(-side * r * 0.03f - r * 0.05f, -r * 0.2f), Size(r * 0.1f, r * 0.12f), CornerRadius(r * 0.05f))
            }
        }
    }
}

/** After a crash: a cracked windscreen inside the car, smoke outside it, and a white flash. */
internal fun DrawScope.drawCrashEffects(f: Frame) {
    val age = f.state.crashAge
    val w = size.width
    val h = size.height
    if (f.view == RacerView.Cockpit) {
        val c = Offset(w * 0.42f, h * 0.33f)
        val a = (age * 4f).coerceAtMost(1f) * 0.8f
        val crack = Color.White.copy(alpha = a)
        for (i in 0 until 11) {
            val ang = (i * 0.61f + 0.3f) * 1.0f
            var p = c
            var len = h * 0.06f
            var dir = ang
            for (s in 0 until 4) {
                dir += ((i * 7 + s * 3) % 5 - 2) * 0.12f
                val q = Offset(p.x + cos(dir) * len, p.y + sin(dir) * len)
                drawLine(crack, p, q, strokeWidth = 1.6f)
                p = q
                len *= 1.25f
            }
        }
        for (ring in 1..3) drawCircle(crack.copy(alpha = a * 0.6f), h * 0.035f * ring, c, style = Stroke(1.2f))
    } else {
        val cam = f.cam
        val cx = (f.state.playerX - RacerRules.CENTER_LINE) * LAT
        for (i in 0 until 6) {
            val t = (age * 0.8f + i * 0.17f) % 1f
            val p = Offset(cam.sx(cx + (i - 2.5f) * 0.3f, 1.5f), cam.sy(1.2f + t * 3f, 1.5f))
            drawCircle(Color(0xFF5B5F66).copy(alpha = (1f - t) * 0.55f), (0.6f + t * 1.4f) * cam.scale(2.5f), p)
        }
    }
    val flash = (1f - age / 0.35f).coerceIn(0f, 1f)
    if (flash > 0f) drawRect(Color.White.copy(alpha = flash * 0.7f))
    drawRect(Color(0xFFB91C1C).copy(alpha = (0.25f - age * 0.08f).coerceIn(0f, 0.25f)))
}

/** A preview of a car for the settings: seen from behind on a little patch of road. */
internal fun DrawScope.drawCarPreview(car: RacerCar) {
    val cam = Camera3D(size.width, size.height, 0f, 1.6f, -5.2f, size.height * 0.2f, size.width * 0.75f)
    drawRect(Color(0xFF3C4048), Offset(0f, size.height * 0.62f), Size(size.width, size.height * 0.38f))
    val frame = Frame(
        RacerRules.newGame(), cam, RoadShape(0f, cam.z), RoadScene.Country.palette.copy(haze = Color(0xFF3A3F47)), RacerView.Chase, car,
    )
    drawCarBody(frame, 0f, 1.9f, -2.3f, 2.3f, car.paint(), front = false, fade = 1f, blink = 0, braking = false, style = car)
}
