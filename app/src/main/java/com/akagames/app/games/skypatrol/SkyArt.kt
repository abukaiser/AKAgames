package com.akagames.app.games.skypatrol

import com.akagames.app.theme.Inter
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
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/*
 * The art of Sky Patrol, drawn with shapes so the app needs no image files. Planes are drawn in
 * field units around their centre and scaled by k (pixels per unit). Each plane is drawn twice:
 * first as a dark, offset shadow on the ground, then in colour.
 */

private val ShadowColor = Color(0xFF0B1220)

/** Draws [block] as one flat shadow, faded as a whole so overlapping parts don't darken. */
private val ShadowPaint = androidx.compose.ui.graphics.Paint().apply { alpha = 0.27f }

/** Only the square of [radius] pixels around ([cx], [cy]) is set aside, so a shadow costs little. */
private fun DrawScope.shadowLayer(cx: Float, cy: Float, radius: Float, block: DrawScope.() -> Unit) {
    drawContext.canvas.saveLayer(androidx.compose.ui.geometry.Rect(cx - radius, cy - radius, cx + radius, cy + radius), ShadowPaint)
    block()
    drawContext.canvas.restore()
}

/** Picks colours for one drawing pass: in the shadow pass everything is the shadow colour. */
private class Ink(val shadow: Boolean, val alpha: Float = 1f) {
    operator fun invoke(c: Color): Color = if (shadow) ShadowColor else c.copy(alpha = c.alpha * alpha)
    fun brush(colors: List<Color>, horizontal: Boolean = true, from: Float, to: Float): Brush =
        if (shadow) Brush.linearGradient(listOf(ShadowColor, ShadowColor))
        else if (horizontal) Brush.horizontalGradient(colors.map { invoke(it) }, startX = from, endX = to)
        else Brush.verticalGradient(colors.map { invoke(it) }, startY = from, endY = to)
}

private val Silver = Color(0xFFE2E8F0)
private val SilverMid = Color(0xFFA7B1BF)
private val SilverDark = Color(0xFF5F6B7A)
private val Outline = Color(0xFF263040)
private val Canopy = Color(0xFF38BDF8)
private val CanopyDark = Color(0xFF0C4A6E)
private val Flame = Color(0xFFFB923C)
private val FlameCore = Color(0xFFFEF08A)

/** A path in units of [u] pixels, from (x, y) pairs. */
private fun poly(u: Float, vararg pts: Float): Path = Path().apply {
    moveTo(pts[0] * u, pts[1] * u)
    var i = 2
    while (i < pts.size) { lineTo(pts[i] * u, pts[i + 1] * u); i += 2 }
    close()
}

/** A spinning propeller centred on (x, y): a blurred disc and two blades. */
private fun DrawScope.propeller(ink: Ink, u: Float, x: Float, y: Float, radius: Float, time: Float, seed: Float = 0f) {
    if (ink.shadow) return
    drawOval(ink(Color.White.copy(alpha = 0.28f)), Offset((x - radius) * u, (y - radius * 0.22f) * u), Size(radius * 2 * u, radius * 0.44f * u))
    val a = time * 40f + seed
    val reach = cos(a) * radius
    drawLine(ink(Color(0xFF1F2937)), Offset((x - reach) * u, y * u), Offset((x + reach) * u, y * u), 0.45f * u, StrokeCap.Round)
    drawCircle(ink(Color(0xFFDC2626)), radius = 0.55f * u, center = Offset(x * u, y * u))
}

private fun DrawScope.emblem(ink: Ink, u: Float, x: Float, y: Float, r: Float) {
    if (ink.shadow) return
    drawCircle(ink(Color(0xFF1E3A8A)), radius = r * u, center = Offset(x * u, y * u))
    drawCircle(ink(Color(0xFFFACC15)), radius = r * 0.62f * u, center = Offset(x * u, y * u))
    drawCircle(ink(Color(0xFFDC2626)), radius = r * 0.3f * u, center = Offset(x * u, y * u))
}

// ---------------------------------------------------------------- the player's planes (nose up)

/** The player's plane at [p], with its shadow; [time] spins the propellers and flickers the jets. */
fun DrawScope.drawPlane(plane: SkyPlane, p: Vec, k: Float, accent: Color, alpha: Float, time: Float = 0f, shadow: Boolean = true) {
    if (shadow) shadowLayer((p.x + 3f) * k, (p.y + 6f) * k, 13f * k) { translate((p.x + 3f) * k, (p.y + 6f) * k) { playerAirframe(plane, Ink(true), k * 0.85f, accent, time) } }
    translate(p.x * k, p.y * k) { playerAirframe(plane, Ink(false, alpha), k, accent, time) }
}

private fun DrawScope.playerAirframe(plane: SkyPlane, ink: Ink, u: Float, accent: Color, time: Float) {
    when (plane) {
        SkyPlane.Falcon -> {
            // A twin-boom propeller fighter: silver with orange trim and a centre pod.
            drawRoundRect(ink.brush(listOf(Silver, SilverMid), horizontal = false, from = -1.2f * u, to = 2.4f * u), Offset(-10f * u, -1.2f * u), Size(20f * u, 3.4f * u), CornerRadius(1.6f * u))
            drawRoundRect(ink(Outline), Offset(-10f * u, -1.2f * u), Size(20f * u, 3.4f * u), CornerRadius(1.6f * u), style = Stroke(0.3f * u))
            for (x in listOf(-10f, 8.6f)) drawRoundRect(ink(Color(0xFFF97316)), Offset(x * u, -1.1f * u), Size(1.4f * u, 3.2f * u), CornerRadius(0.7f * u))
            for (x in listOf(-4.6f, 4.6f)) {
                drawRoundRect(ink.brush(listOf(SilverDark, Silver, SilverDark), from = (x - 1.3f) * u, to = (x + 1.3f) * u), Offset((x - 1.3f) * u, -6.2f * u), Size(2.6f * u, 14f * u), CornerRadius(1.3f * u))
                drawRoundRect(ink(Outline), Offset((x - 1.3f) * u, -6.2f * u), Size(2.6f * u, 14f * u), CornerRadius(1.3f * u), style = Stroke(0.28f * u))
                drawRoundRect(ink(Color(0xFFF97316)), Offset((x - 1.3f) * u, -6.2f * u), Size(2.6f * u, 1.6f * u), CornerRadius(1.2f * u))
                drawRoundRect(ink(Canopy), Offset((x - 0.5f) * u, -3f * u), Size(1f * u, 2f * u), CornerRadius(0.5f * u))
                propeller(ink, u, x, -6.8f, 3.2f, time, seed = x)
            }
            drawRoundRect(ink(Color(0xFFF97316)), Offset(-5.8f * u, 6.6f * u), Size(11.6f * u, 1.5f * u), CornerRadius(0.7f * u))
            drawRoundRect(ink.brush(listOf(SilverMid, Silver, SilverMid), from = -1.8f * u, to = 1.8f * u), Offset(-1.8f * u, -5.4f * u), Size(3.6f * u, 8.4f * u), CornerRadius(1.8f * u))
            drawRoundRect(ink(Outline), Offset(-1.8f * u, -5.4f * u), Size(3.6f * u, 8.4f * u), CornerRadius(1.8f * u), style = Stroke(0.28f * u))
            drawOval(ink(Canopy), Offset(-1f * u, -4.4f * u), Size(2f * u, 3.6f * u))
            drawOval(ink(Color.White.copy(alpha = 0.6f)), Offset(-0.5f * u, -4f * u), Size(0.6f * u, 1.4f * u))
            drawCircle(ink(Color(0xFFDC2626)), radius = 0.7f * u, center = Offset(0f, -5.6f * u))
            emblem(ink, u, -7.2f, 0.5f, 1.1f)
            emblem(ink, u, 7.2f, 0.5f, 1.1f)
        }
        SkyPlane.Arrow -> {
            // A modern jet in grey, with blue afterburners and missiles under the wings.
            if (!ink.shadow) for (x in listOf(-1.2f, 1.2f)) {
                val f = 0.8f + 0.2f * abs(sin(time * 30f + x))
                drawOval(Color(0xFF60A5FA).copy(alpha = 0.55f * ink.alpha), Offset((x - 0.9f) * u, 7f * u), Size(1.8f * u, 4.6f * u * f))
                drawOval(Color(0xFFE0F2FE).copy(alpha = ink.alpha), Offset((x - 0.45f) * u, 7f * u), Size(0.9f * u, 2.4f * u * f))
            }
            val wings = poly(u, 0f, -4f, 9.5f, 3.6f, 9.5f, 5f, 2f, 4.4f, -2f, 4.4f, -9.5f, 5f, -9.5f, 3.6f)
            drawPath(wings, ink.brush(listOf(SilverDark, Silver, SilverDark), from = -9.5f * u, to = 9.5f * u))
            drawPath(wings, ink(Outline), style = Stroke(0.3f * u))
            for (x in listOf(-6f, 6f)) {
                drawRoundRect(ink(Color.White), Offset((x - 0.4f) * u, 0.6f * u), Size(0.8f * u, 4f * u), CornerRadius(0.4f * u))
                drawCircle(ink(Color(0xFFDC2626)), radius = 0.4f * u, center = Offset(x * u, 0.6f * u))
            }
            val tail = poly(u, -2f, 5f, -5.2f, 7.6f, -5.2f, 8.4f, 5.2f, 8.4f, 5.2f, 7.6f, 2f, 5f)
            drawPath(tail, ink(SilverMid))
            drawPath(tail, ink(Outline), style = Stroke(0.25f * u))
            val body = poly(u, 0f, -9.5f, 1.4f, -6f, 2.2f, 1f, 2.2f, 7.4f, -2.2f, 7.4f, -2.2f, 1f, -1.4f, -6f)
            drawPath(body, ink.brush(listOf(SilverDark, Silver, SilverMid, SilverDark), from = -2.2f * u, to = 2.2f * u))
            drawPath(body, ink(Outline), style = Stroke(0.3f * u))
            drawOval(ink(Canopy), Offset(-0.9f * u, -6f * u), Size(1.8f * u, 4.2f * u))
            drawOval(ink(Color.White.copy(alpha = 0.6f)), Offset(-0.4f * u, -5.5f * u), Size(0.5f * u, 1.6f * u))
            drawLine(ink(accent), Offset(-7.5f * u, 4.1f * u), Offset(-3f * u, 3f * u), 0.5f * u)
            drawLine(ink(accent), Offset(7.5f * u, 4.1f * u), Offset(3f * u, 3f * u), 0.5f * u)
        }
        SkyPlane.Hornet -> {
            // A single-propeller fighter: yellow wings with red stripes and a blue body.
            drawOval(ink.brush(listOf(Color(0xFFFDE047), Color(0xFFEAB308)), horizontal = false, from = -2f * u, to = 2.5f * u), Offset(-10f * u, -2f * u), Size(20f * u, 4.6f * u))
            drawOval(ink(Outline), Offset(-10f * u, -2f * u), Size(20f * u, 4.6f * u), style = Stroke(0.3f * u))
            for (x in listOf(-6.6f, 5.4f)) drawRect(ink(Color(0xFFDC2626)), Offset(x * u, -1.7f * u), Size(1.2f * u, 4f * u))
            drawOval(ink(Color(0xFFFDE047)), Offset(-4.6f * u, 5.4f * u), Size(9.2f * u, 2.4f * u))
            drawOval(ink(Outline), Offset(-4.6f * u, 5.4f * u), Size(9.2f * u, 2.4f * u), style = Stroke(0.25f * u))
            val body = poly(u, -1.9f, -5.4f, 1.9f, -5.4f, 2.1f, 1.5f, 0.9f, 8f, -0.9f, 8f, -2.1f, 1.5f)
            drawPath(body, ink.brush(listOf(Color(0xFF1E3A8A), Color(0xFF3B82F6), Color(0xFF1E3A8A)), from = -2.1f * u, to = 2.1f * u))
            drawPath(body, ink(Outline), style = Stroke(0.3f * u))
            drawRoundRect(ink(Color(0xFFDC2626)), Offset(-1.9f * u, -6.6f * u), Size(3.8f * u, 1.8f * u), CornerRadius(0.9f * u))
            drawOval(ink(Canopy), Offset(-0.9f * u, -2.4f * u), Size(1.8f * u, 3.2f * u))
            drawOval(ink(Color.White.copy(alpha = 0.6f)), Offset(-0.4f * u, -2f * u), Size(0.5f * u, 1.3f * u))
            drawLine(ink(Color(0xFFDC2626)), Offset(0f, 2.5f * u), Offset(0f, 7f * u), 0.6f * u)
            propeller(ink, u, 0f, -6.9f, 3.6f, time)
            emblem(ink, u, -3.8f, 0.3f, 1f)
            emblem(ink, u, 3.8f, 0.3f, 1f)
        }
    }
}

/**
 * A wingman, a smaller plane that matches the player's: small jets beside the Arrow, propeller
 * fighters beside the Falcon and Hornet. [boosted] adds a blue glow for double guns; a low
 * [alpha] makes them blink when they're badly worn.
 */
fun DrawScope.drawWingman(plane: SkyPlane, p: Vec, k: Float, time: Float, boosted: Boolean, alpha: Float = 1f) {
    shadowLayer((p.x + 2.5f) * k, (p.y + 5f) * k, 9f * k) { translate((p.x + 2.5f) * k, (p.y + 5f) * k) { wingmanAirframe(plane, Ink(true), k * 0.6f, time) } }
    if (boosted) drawCircle(Color(0xFF60A5FA).copy(alpha = 0.22f + 0.1f * sin(time * 9f)), radius = 7.5f * k, center = Offset(p.x * k, p.y * k))
    translate(p.x * k, p.y * k) { wingmanAirframe(plane, Ink(false, alpha), k * 0.7f, time) }
}

private fun DrawScope.wingmanAirframe(plane: SkyPlane, ink: Ink, u: Float, time: Float) {
    if (plane == SkyPlane.Arrow) {
        jetWingman(ink, u, time)
        return
    }
    // A propeller fighter: orange and silver beside the Falcon, red and yellow beside the Hornet.
    val (wing, trim) = if (plane == SkyPlane.Falcon) Silver to Color(0xFFF97316) else Color(0xFFFDE047) to Color(0xFFDC2626)
    val wings = poly(u, -8.5f, -1.4f, 8.5f, -1.4f, 7.8f, 1.8f, -7.8f, 1.8f)
    drawPath(wings, ink.brush(listOf(wing, if (plane == SkyPlane.Falcon) SilverMid else Color(0xFFEAB308)), horizontal = false, from = -1.4f * u, to = 1.8f * u))
    drawPath(wings, ink(Outline), style = Stroke(0.35f * u))
    for (x in listOf(-8.5f, 6.6f)) drawRect(ink(trim), Offset(x * u, -1.4f * u), Size(1.9f * u, 3.2f * u))
    drawRoundRect(ink(wing), Offset(-3.6f * u, 5f * u), Size(7.2f * u, 1.6f * u), CornerRadius(0.8f * u))
    drawRoundRect(ink(Outline), Offset(-3.6f * u, 5f * u), Size(7.2f * u, 1.6f * u), CornerRadius(0.8f * u), style = Stroke(0.3f * u))
    val body = poly(u, -1.6f, -5f, 1.6f, -5f, 1.8f, 2f, 0.8f, 7f, -0.8f, 7f, -1.8f, 2f)
    drawPath(body, ink.brush(listOf(SilverDark, Silver, SilverDark), from = -1.8f * u, to = 1.8f * u))
    drawPath(body, ink(Outline), style = Stroke(0.35f * u))
    drawRoundRect(ink(trim), Offset(-1.6f * u, -6f * u), Size(3.2f * u, 1.6f * u), CornerRadius(0.8f * u))
    drawOval(ink(Canopy), Offset(-0.8f * u, -2.4f * u), Size(1.6f * u, 3f * u))
    propeller(ink, u, 0f, -6.4f, 3.2f, time, seed = 1.3f)
}

/** A small red and white jet with a blue afterburner. */
private fun DrawScope.jetWingman(ink: Ink, u: Float, time: Float) {
    if (!ink.shadow) {
        val f = 0.8f + 0.2f * abs(sin(time * 30f))
        drawOval(Color(0xFF60A5FA).copy(alpha = 0.6f), Offset(-0.9f * u, 6.6f * u), Size(1.8f * u, 4.4f * u * f))
        drawOval(Color(0xFFE0F2FE), Offset(-0.45f * u, 6.6f * u), Size(0.9f * u, 2.4f * u * f))
    }
    val wings = poly(u, 0f, -3f, 8f, 3.6f, 8f, 5f, 1.6f, 4.4f, -1.6f, 4.4f, -8f, 5f, -8f, 3.6f)
    drawPath(wings, ink.brush(listOf(Color(0xFFB91C1C), Color(0xFFF1F5F9), Color(0xFFB91C1C)), from = -8f * u, to = 8f * u))
    drawPath(wings, ink(Outline), style = Stroke(0.35f * u))
    val tail = poly(u, -1.6f, 4.4f, -4.4f, 7f, 4.4f, 7f, 1.6f, 4.4f)
    drawPath(tail, ink(Color(0xFF1E40AF)))
    val body = poly(u, 0f, -9f, 1.6f, -5f, 1.9f, 6.8f, -1.9f, 6.8f, -1.6f, -5f)
    drawPath(body, ink.brush(listOf(SilverMid, Color.White, SilverMid), from = -1.9f * u, to = 1.9f * u))
    drawPath(body, ink(Outline), style = Stroke(0.35f * u))
    drawLine(ink(Color(0xFFDC2626)), Offset(0f, -2f * u), Offset(0f, 5.6f * u), 0.7f * u)
    drawOval(ink(Canopy), Offset(-0.8f * u, -5.6f * u), Size(1.6f * u, 3.6f * u))
}

// ---------------------------------------------------------------- enemy planes (nose down)

/** Enemy propeller planes, with their shadow and a health bar once damaged. */
fun DrawScope.drawEnemy(e: Enemy, k: Float, time: Float) {
    shadowLayer((e.pos.x + 3f) * k, (e.pos.y + 6f) * k, 14f * k) { translate((e.pos.x + 3f) * k, (e.pos.y + 6f) * k) { enemyAirframe(e, Ink(true), k * 0.85f, time) } }
    translate(e.pos.x * k, e.pos.y * k) {
        enemyAirframe(e, Ink(false), k, time)
        if (e.hp < e.maxHp) {
            val w = e.kind.radius * 1.5f * k
            val y = (e.kind.radius + 1.8f) * k
            drawRect(Color.Black.copy(alpha = 0.45f), Offset(-w / 2, y), Size(w, 0.9f * k))
            drawRect(Color(0xFFEF4444), Offset(-w / 2, y), Size(w * e.hp / e.maxHp, 0.9f * k))
        }
    }
}

private fun DrawScope.enemyAirframe(e: Enemy, ink: Ink, u: Float, time: Float) {
    val spin = time + e.id * 0.37f
    when (e.kind) {
        EnemyKind.Scout -> {
            // A light silver fighter with red wingtips.
            val wings = poly(u, -6.8f, -1f, 6.8f, -1f, 6.2f, 1.4f, -6.2f, 1.4f)
            drawPath(wings, ink.brush(listOf(Silver, SilverMid), horizontal = false, from = -1f * u, to = 1.4f * u))
            drawPath(wings, ink(Outline), style = Stroke(0.25f * u))
            for (x in listOf(-6.8f, 4.9f)) drawRect(ink(Color(0xFFDC2626)), Offset(x * u, -1f * u), Size(1.9f * u, 2.4f * u))
            drawRoundRect(ink(SilverMid), Offset(-3f * u, -5.4f * u), Size(6f * u, 1.3f * u), CornerRadius(0.6f * u))
            val body = poly(u, -1.3f, -5.6f, 1.3f, -5.6f, 1.5f, 3.6f, 0.9f, 5.2f, -0.9f, 5.2f, -1.5f, 3.6f)
            drawPath(body, ink.brush(listOf(SilverDark, Silver, SilverDark), from = -1.5f * u, to = 1.5f * u))
            drawPath(body, ink(Outline), style = Stroke(0.25f * u))
            drawOval(ink(CanopyDark), Offset(-0.7f * u, -0.6f * u), Size(1.4f * u, 2.4f * u))
            drawRoundRect(ink(Color(0xFFDC2626)), Offset(-1f * u, 4.4f * u), Size(2f * u, 1f * u), CornerRadius(0.5f * u))
            propeller(ink, u, 0f, 5.6f, 2.6f, spin)
        }
        EnemyKind.Fighter -> {
            // A green fighter with yellow leading edges and a red nose.
            val wings = poly(u, -7.6f, -1.6f, 7.6f, -1.6f, 7f, 1.6f, -7f, 1.6f)
            drawPath(wings, ink.brush(listOf(Color(0xFF4D7C0F), Color(0xFF365314)), horizontal = false, from = -1.6f * u, to = 1.6f * u))
            drawPath(wings, ink(Outline), style = Stroke(0.25f * u))
            drawLine(ink(Color(0xFFFACC15)), Offset(-7f * u, 1.3f * u), Offset(7f * u, 1.3f * u), 0.5f * u)
            drawRoundRect(ink(Color(0xFF3F6212)), Offset(-3.4f * u, -6.2f * u), Size(6.8f * u, 1.5f * u), CornerRadius(0.7f * u))
            val body = poly(u, -1.6f, -6.4f, 1.6f, -6.4f, 1.8f, 4f, 1f, 6f, -1f, 6f, -1.8f, 4f)
            drawPath(body, ink.brush(listOf(Color(0xFF365314), Color(0xFF65A30D), Color(0xFF365314)), from = -1.8f * u, to = 1.8f * u))
            drawPath(body, ink(Outline), style = Stroke(0.25f * u))
            drawOval(ink(CanopyDark), Offset(-0.8f * u, -0.8f * u), Size(1.6f * u, 2.8f * u))
            drawRoundRect(ink(Color(0xFFDC2626)), Offset(-1.2f * u, 5f * u), Size(2.4f * u, 1.2f * u), CornerRadius(0.6f * u))
            propeller(ink, u, 0f, 6.4f, 3f, spin)
        }
        EnemyKind.Bomber -> {
            // A twin-engine bomber in grey and orange, with a glass nose.
            val wings = poly(u, -11.5f, -2f, 11.5f, -2f, 10.5f, 1.8f, -10.5f, 1.8f)
            drawPath(wings, ink.brush(listOf(SilverMid, SilverDark), horizontal = false, from = -2f * u, to = 1.8f * u))
            drawPath(wings, ink(Outline), style = Stroke(0.3f * u))
            drawLine(ink(Color(0xFFF97316)), Offset(-10.5f * u, -1.7f * u), Offset(10.5f * u, -1.7f * u), 0.6f * u)
            drawRoundRect(ink(SilverDark), Offset(-4.6f * u, -8.4f * u), Size(9.2f * u, 1.8f * u), CornerRadius(0.8f * u))
            for (x in listOf(-4.8f, 4.8f)) {
                drawRoundRect(ink.brush(listOf(SilverDark, Silver, SilverDark), from = (x - 1.3f) * u, to = (x + 1.3f) * u), Offset((x - 1.3f) * u, -3.2f * u), Size(2.6f * u, 7.4f * u), CornerRadius(1.3f * u))
                drawRoundRect(ink(Color(0xFFEAB308)), Offset((x - 1.3f) * u, 3f * u), Size(2.6f * u, 1.3f * u), CornerRadius(0.6f * u))
                propeller(ink, u, x, 4.6f, 2.8f, spin, seed = x)
            }
            val body = poly(u, -2.2f, -8.8f, 2.2f, -8.8f, 2.4f, 5f, 1.4f, 8f, -1.4f, 8f, -2.4f, 5f)
            drawPath(body, ink.brush(listOf(SilverDark, Silver, SilverDark), from = -2.4f * u, to = 2.4f * u))
            drawPath(body, ink(Outline), style = Stroke(0.3f * u))
            drawRoundRect(ink(Canopy), Offset(-1.2f * u, 5f * u), Size(2.4f * u, 2.6f * u), CornerRadius(1.1f * u))
            for (i in 0..2) drawLine(ink(CanopyDark), Offset(-1.2f * u, (5.6f + i * 0.7f) * u), Offset(1.2f * u, (5.6f + i * 0.7f) * u), 0.15f * u)
            drawOval(ink(CanopyDark), Offset(-0.9f * u, -1.6f * u), Size(1.8f * u, 3f * u))
        }
    }
}

// ---------------------------------------------------------------- bosses (nose down)

private val BossPalettes = listOf(
    Color(0xFF6B7F3A) to Color(0xFF3F4A22), // olive
    Color(0xFFC08A4A) to Color(0xFF6B4423), // sand
    Color(0xFF4B5563) to Color(0xFF1F2937), // battleship grey
    Color(0xFF7C8B45) to Color(0xFF4A3B1F), // camouflage
    Color(0xFF3F4A6B) to Color(0xFF1A2036), // night
    Color(0xFF9CA3AF) to Color(0xFF4B5563), // arctic grey
    Color(0xFF57534E) to Color(0xFF1C1917), // volcanic
    Color(0xFF7E5AB3) to Color(0xFF3B2266), // star
)

/** The boss of each level, with turrets that turn towards [player]. */
fun DrawScope.drawBoss(boss: Boss, k: Float, time: Float, player: Vec) {
    val (main, deep) = BossPalettes[(boss.level - 1).mod(BossPalettes.size)]
    val flying = boss.type == BossType.Bomber || boss.type == BossType.Gunship
    if (flying) shadowLayer((boss.pos.x + 6f) * k, (boss.pos.y + 11f) * k, 26f * k) { translate((boss.pos.x + 6f) * k, (boss.pos.y + 11f) * k) { bossBody(boss, Ink(true), k * 0.85f, time, main, deep, 0f) } }
    val aim = atan2(player.x - boss.pos.x, player.y - boss.pos.y)
    translate(boss.pos.x * k, boss.pos.y * k) {
        bossBody(boss, Ink(false), k, time, if (boss.flash > 0f) Color(0xFFFFF1F2) else main, deep, aim)
        // Fires break out as it is damaged.
        if (boss.phase >= 2) {
            val spots = if (boss.phase == 2) listOf(-0.5f to -0.2f, 0.45f to 0.3f) else listOf(-0.5f to -0.2f, 0.45f to 0.3f, 0.1f to -0.55f, -0.3f to 0.5f)
            spots.forEachIndexed { i, (fx, fy) ->
                val c = Offset(fx * boss.type.halfW * k, fy * boss.type.halfH * k)
                val f = 0.7f + 0.3f * abs(sin(time * 17f + i * 2f))
                drawCircle(Color(0xFF111827).copy(alpha = 0.35f), radius = 3.2f * k, center = c + Offset(0f, -2.5f * k))
                drawCircle(Color(0xFFF97316).copy(alpha = 0.8f), radius = 2f * k * f, center = c)
                drawCircle(Color(0xFFFEF08A), radius = 0.9f * k * f, center = c)
            }
        }
    }
}

private fun DrawScope.turret(ink: Ink, u: Float, x: Float, y: Float, r: Float, angle: Float, deep: Color, barrels: Int = 2) {
    drawCircle(ink(deep), radius = r * u, center = Offset(x * u, y * u))
    drawCircle(ink(Color(0xFF9CA3AF)), radius = r * 0.72f * u, center = Offset(x * u, y * u))
    rotate(-angle * 180f / PI.toFloat(), Offset(x * u, y * u)) {
        for (i in 0 until barrels) {
            val bx = x + (i - (barrels - 1) / 2f) * r * 0.5f
            drawRoundRect(ink(Color(0xFF374151)), Offset((bx - 0.35f) * u, y * u), Size(0.7f * u, r * 1.9f * u), CornerRadius(0.3f * u))
        }
    }
    drawCircle(ink(Color(0xFF4B5563)), radius = r * 0.35f * u, center = Offset(x * u, y * u))
}

private fun DrawScope.bossBody(boss: Boss, ink: Ink, u: Float, time: Float, main: Color, deep: Color, aim: Float) {
    val core = 0.6f + 0.4f * abs(sin(time * 5f))
    when (boss.type) {
        BossType.Bomber -> {
            // A huge four-engine bomber with a glowing armoured core.
            val wings = poly(u, -21f, -3f, 21f, -3f, 19.5f, 2.6f, -19.5f, 2.6f)
            drawPath(wings, ink.brush(listOf(main, deep), horizontal = false, from = -3f * u, to = 2.6f * u))
            drawPath(wings, ink(Outline), style = Stroke(0.4f * u))
            for (x in listOf(-14f, -7.5f, 7.5f, 14f)) {
                drawRoundRect(ink.brush(listOf(deep, main, deep), from = (x - 1.6f) * u, to = (x + 1.6f) * u), Offset((x - 1.6f) * u, -4f * u), Size(3.2f * u, 8.5f * u), CornerRadius(1.6f * u))
                drawRoundRect(ink(Color(0xFFEAB308)), Offset((x - 1.6f) * u, 3.6f * u), Size(3.2f * u, 1.2f * u), CornerRadius(0.6f * u))
                propeller(ink, u, x, 5f, 3.2f, time, seed = x)
            }
            drawRoundRect(ink(deep), Offset(-7f * u, -12.5f * u), Size(14f * u, 2.4f * u), CornerRadius(1f * u))
            val body = poly(u, -3.4f, -13f, 3.4f, -13f, 3.8f, 7f, 2f, 12f, -2f, 12f, -3.8f, 7f)
            drawPath(body, ink.brush(listOf(deep, main, deep), from = -3.8f * u, to = 3.8f * u))
            drawPath(body, ink(Outline), style = Stroke(0.4f * u))
            drawRoundRect(ink(Canopy), Offset(-1.6f * u, 7.6f * u), Size(3.2f * u, 3.6f * u), CornerRadius(1.4f * u))
            if (!ink.shadow) {
                drawCircle(Color(0xFF7F1D1D), radius = 2.6f * u, center = Offset(0f, -1f * u))
                drawCircle(Color(0xFFF97316).copy(alpha = core), radius = 1.8f * u, center = Offset(0f, -1f * u))
                drawCircle(Color(0xFFFEF08A).copy(alpha = core), radius = 0.8f * u, center = Offset(0f, -1f * u))
            }
            for (x in listOf(-17f, 17f)) turret(ink, u, x, -0.2f, 1.3f, aim, deep, barrels = 1)
        }
        BossType.Gunship -> {
            // A swept-wing bomber in camouflage, with two big engines and gun turrets.
            val wings = poly(u, -3f, -6f, -19f, -9f, -19f, -6.5f, -3f, 4f, 3f, 4f, 19f, -6.5f, 19f, -9f, 3f, -6f)
            drawPath(wings, ink(main))
            if (!ink.shadow) for ((x, y, r) in listOf(Triple(-12f, -6.5f, 2.2f), Triple(-6f, -3f, 2f), Triple(9f, -5f, 2.4f), Triple(14.5f, -7.5f, 1.6f), Triple(5f, -1f, 1.6f))) {
                drawOval(deep, Offset((x - r) * u, (y - r * 0.6f) * u), Size(r * 2 * u, r * 1.2f * u))
            }
            drawPath(wings, ink(Outline), style = Stroke(0.4f * u))
            for (x in listOf(-7f, 7f)) {
                drawRoundRect(ink.brush(listOf(deep, Color(0xFF6B7280), deep), from = (x - 2f) * u, to = (x + 2f) * u), Offset((x - 2f) * u, -6f * u), Size(4f * u, 9f * u), CornerRadius(2f * u))
                drawRoundRect(ink(Color(0xFFEAB308)), Offset((x - 2f) * u, 2.4f * u), Size(4f * u, 1.4f * u), CornerRadius(0.7f * u))
                propeller(ink, u, x, 4.2f, 3.8f, time, seed = x)
            }
            val body = poly(u, -3f, -10.5f, 3f, -10.5f, 3.4f, 6f, 1.6f, 10.5f, -1.6f, 10.5f, -3.4f, 6f)
            drawPath(body, ink.brush(listOf(deep, main, deep), from = -3.4f * u, to = 3.4f * u))
            drawPath(body, ink(Outline), style = Stroke(0.4f * u))
            val tail = poly(u, -8f, -10.5f, 8f, -10.5f, 6f, -8.5f, -6f, -8.5f)
            drawPath(tail, ink(main))
            drawRoundRect(ink(Canopy), Offset(-1.4f * u, 6.4f * u), Size(2.8f * u, 3.6f * u), CornerRadius(1.3f * u))
            for (i in 0..3) drawLine(ink(CanopyDark), Offset(-1.4f * u, (6.9f + i * 0.8f) * u), Offset(1.4f * u, (6.9f + i * 0.8f) * u), 0.15f * u)
            turret(ink, u, 0f, -2f, 2.2f, aim, deep)
            for (x in listOf(-13f, 13f)) turret(ink, u, x, -6.5f, 1.3f, aim, deep, barrels = 1)
        }
        BossType.Fortress -> {
            // An armoured fortress on tracks, with a big twin cannon and side guns.
            for (x in listOf(-14.5f, 10.5f)) {
                drawRoundRect(ink(Color(0xFF1F2937)), Offset(x * u, -13f * u), Size(4f * u, 26f * u), CornerRadius(1f * u))
                val offset = (time * 6f) % 2f
                var y = -13f + offset
                while (y < 13f) {
                    drawLine(ink(Color(0xFF4B5563)), Offset(x * u, y * u), Offset((x + 4f) * u, y * u), 0.4f * u)
                    y += 2f
                }
            }
            drawRoundRect(ink.brush(listOf(main, deep), horizontal = false, from = -12f * u, to = 12f * u), Offset(-11f * u, -12f * u), Size(22f * u, 24f * u), CornerRadius(2f * u))
            drawRoundRect(ink(Outline), Offset(-11f * u, -12f * u), Size(22f * u, 24f * u), CornerRadius(2f * u), style = Stroke(0.45f * u))
            if (!ink.shadow) {
                for (y in listOf(-9f, 6.5f)) for (x in listOf(-8.5f, 4.5f)) {
                    drawRect(deep, Offset(x * u, y * u), Size(4f * u, 3f * u))
                    for (i in 0..2) drawLine(Color.Black.copy(alpha = 0.4f), Offset((x + 0.5f) * u, (y + 0.7f + i * 0.8f) * u), Offset((x + 3.5f) * u, (y + 0.7f + i * 0.8f) * u), 0.2f * u)
                }
                drawCircle(Color(0xFFF97316).copy(alpha = core), radius = 1f * u, center = Offset(-8f * u, 10.5f * u))
                drawCircle(Color(0xFFF97316).copy(alpha = core), radius = 1f * u, center = Offset(8f * u, 10.5f * u))
            }
            turret(ink, u, 0f, -1f, 5f, aim, deep)
            for (x in listOf(-7f, 7f)) turret(ink, u, x, 3f, 2.2f, aim, deep)
        }
        BossType.Battleship -> {
            // A battleship ploughing down the sea, bow first, with three gun turrets.
            if (!ink.shadow) {
                for (i in 0 until 5) {
                    val y = -22f - i * 2.6f + (time * 8f) % 2.6f
                    val spread = 7f + i * 1.6f
                    drawLine(Color.White.copy(alpha = 0.45f - i * 0.07f), Offset(-spread * u, y * u), Offset(spread * u, y * u), 0.6f * u)
                }
                drawLine(Color.White.copy(alpha = 0.5f), Offset(-3f * u, 22.5f * u), Offset(-10f * u, 12f * u), 0.7f * u)
                drawLine(Color.White.copy(alpha = 0.5f), Offset(3f * u, 22.5f * u), Offset(10f * u, 12f * u), 0.7f * u)
            }
            val hull = poly(u, -8.5f, -21f, 8.5f, -21f, 9f, 8f, 5f, 18f, 0f, 22.5f, -5f, 18f, -9f, 8f)
            drawPath(hull, ink.brush(listOf(deep, main, deep), from = -9f * u, to = 9f * u))
            drawPath(hull, ink(Outline), style = Stroke(0.45f * u))
            drawRoundRect(ink(Color(0xFF8B6B4A)), Offset(-6.5f * u, -19f * u), Size(13f * u, 33f * u), CornerRadius(2f * u))
            if (!ink.shadow) for (i in 0 until 12) drawLine(Color(0xFF6B4F35), Offset(-6.5f * u, (-18f + i * 2.8f) * u), Offset(6.5f * u, (-18f + i * 2.8f) * u), 0.15f * u)
            drawRoundRect(ink(main), Offset(-4.2f * u, -6f * u), Size(8.4f * u, 10f * u), CornerRadius(1f * u))
            drawRoundRect(ink(deep), Offset(-2.6f * u, -4.4f * u), Size(5.2f * u, 6.5f * u), CornerRadius(0.8f * u))
            drawCircle(ink(Color(0xFF374151)), radius = 1.4f * u, center = Offset(0f, -8.2f * u))
            turret(ink, u, 0f, 9.5f, 3f, aim, deep)
            turret(ink, u, 0f, 15f, 2.6f, aim, deep)
            turret(ink, u, 0f, -13.5f, 3f, aim, deep)
        }
    }
}

// ---------------------------------------------------------------- shots, missiles, effects

/** The player's shot: a glowing flame pointing the way it flies. */
fun DrawScope.drawPlayerShot(s: Shot, k: Float) {
    val angle = atan2(s.vel.x, -s.vel.y) * 180f / PI.toFloat()
    val c = Offset(s.pos.x * k, s.pos.y * k)
    rotate(angle, c) {
        drawOval(Color(0xFFF97316).copy(alpha = 0.35f), Offset(c.x - 1.3f * k, c.y - 2.6f * k), Size(2.6f * k, 5.8f * k))
        drawPath(
            Path().apply {
                moveTo(c.x, c.y - 2.8f * k)
                lineTo(c.x + 0.9f * k, c.y)
                lineTo(c.x, c.y + 2.4f * k)
                lineTo(c.x - 0.9f * k, c.y)
                close()
            },
            Color(0xFFFB923C),
        )
        drawOval(FlameCore, Offset(c.x - 0.45f * k, c.y - 2f * k), Size(0.9f * k, 2.8f * k))
    }
}

/** An enemy bullet: a red glowing orb. */
fun DrawScope.drawEnemyShot(s: Shot, k: Float) {
    val c = Offset(s.pos.x * k, s.pos.y * k)
    drawCircle(Color(0xFFEF4444).copy(alpha = 0.3f), radius = 2.2f * k, center = c)
    drawCircle(Color(0xFFDC2626), radius = 1.25f * k, center = c)
    drawCircle(Color(0xFFFECACA), radius = 0.55f * k, center = c)
}

/** A missile with its smoke trail; the player's are white, the enemy's dark with a red glow. */
fun DrawScope.drawMissile(m: Missile, k: Float, enemy: Boolean) {
    m.trail.forEachIndexed { i, p ->
        if (i % 2 == 1) return@forEachIndexed
        val t = (i + 1f) / (m.trail.size + 1f)
        drawCircle(Color.White.copy(alpha = 0.45f * t), radius = (1.6f - t * 0.9f) * k, center = Offset(p.x * k, p.y * k))
    }
    val c = Offset(m.pos.x * k, m.pos.y * k)
    val angle = atan2(m.vel.x, -m.vel.y) * 180f / PI.toFloat()
    rotate(angle, c) {
        drawOval(Flame, Offset(c.x - 0.6f * k, c.y + 1.6f * k), Size(1.2f * k, 2.2f * k))
        drawOval(FlameCore, Offset(c.x - 0.3f * k, c.y + 1.6f * k), Size(0.6f * k, 1.2f * k))
        if (enemy) drawCircle(Color(0xFFEF4444).copy(alpha = 0.3f), radius = 2.4f * k, center = c)
        drawRoundRect(if (enemy) Color(0xFF374151) else Color(0xFFF1F5F9), Offset(c.x - 0.55f * k, c.y - 2f * k), Size(1.1f * k, 3.8f * k), CornerRadius(0.5f * k))
        drawCircle(Color(0xFFDC2626), radius = 0.55f * k, center = Offset(c.x, c.y - 1.9f * k))
        drawLine(if (enemy) Color(0xFFDC2626) else Color(0xFF64748B), Offset(c.x - 1.1f * k, c.y + 1.6f * k), Offset(c.x + 1.1f * k, c.y + 1.6f * k), 0.45f * k)
    }
}

/** An explosion: a white flash, a ball of fire, flying sparks, then smoke. */
fun DrawScope.drawExplosion(x: Explosion, k: Float) {
    val t = (x.age / 0.5f).coerceIn(0f, 1f)
    val c = Offset(x.pos.x * k, x.pos.y * k)
    val r = x.size * k
    if (t < 0.25f) drawCircle(Color.White.copy(alpha = 1f - t * 4f), radius = r * (0.5f + t * 2f), center = c)
    drawCircle(Color(0xFF6B7280).copy(alpha = (t * 0.6f).coerceAtMost(0.4f) * (1f - t)), radius = r * (0.6f + t * 0.9f), center = c + Offset(0f, -r * 0.3f * t))
    drawCircle(Color(0xFFF97316).copy(alpha = (1f - t) * 0.9f), radius = r * (0.35f + t * 0.75f), center = c)
    drawCircle(Color(0xFFFDE047).copy(alpha = (1f - t)), radius = r * (0.2f + t * 0.45f), center = c)
    val seed = (x.pos.x * 13f + x.pos.y * 7f).toInt()
    for (i in 0 until 9) {
        val a = (i * 40f + (seed * 37 + i * 53) % 25) * PI.toFloat() / 180f
        val reach = r * (0.4f + t * (1.1f + (seed + i) % 3 * 0.25f))
        val tail = r * 0.25f * (1f - t)
        val dir = Offset(sin(a), cos(a))
        drawLine(Color(0xFFFDE68A).copy(alpha = 1f - t), c + dir * reach, c + dir * (reach - tail), 0.45f * k * (1f - t * 0.5f), StrokeCap.Round)
    }
}

/** Points floating up, like "+60". */
fun DrawScope.drawPopup(p: Popup, k: Float, measurer: TextMeasurer) {
    val t = p.age / 0.9f
    val big = p.points >= 100
    val style = TextStyle(
        fontFamily = Inter,
        color = Color.White.copy(alpha = 1f - t * t),
        fontSize = if (big) 15.sp else 11.sp,
        fontWeight = FontWeight.ExtraBold,
        textAlign = TextAlign.Center,
        shadow = androidx.compose.ui.graphics.Shadow(Color(0xFF7F1D1D).copy(alpha = 1f - t * t), Offset(1.5f, 1.5f), 2f),
    )
    val layout = measurer.measure("+${p.points}", style)
    drawText(layout, topLeft = Offset(p.pos.x * k - layout.size.width / 2f, (p.pos.y - 4f - t * 8f) * k - layout.size.height / 2f))
}

/** A power-up: a coin-like token with W (guns), M (missiles) or + (repair). */
fun DrawScope.drawPowerUp(p: PowerUp, k: Float, time: Float) {
    val c = Offset(p.pos.x * k, p.pos.y * k)
    val color = when (p.kind) {
        PowerKind.Weapon -> Color(0xFFFACC15)
        PowerKind.Repair -> Color(0xFF34D399)
        PowerKind.Missile -> Color(0xFFF87171)
        PowerKind.Wingmen -> Color(0xFF60A5FA)
    }
    val pulse = 1f + 0.12f * sin(time * 8f)
    drawCircle(color.copy(alpha = 0.3f), radius = 5f * k * pulse, center = c)
    drawCircle(color, radius = 3.6f * k, center = c)
    drawCircle(Color.White, radius = 3.6f * k, center = c, style = Stroke(0.5f * k))
    val ink = Color(0xFF0B1026)
    val w = 0.7f * k
    fun lines(vararg pts: Float) {
        var i = 0
        while (i + 3 < pts.size) {
            drawLine(ink, c + Offset(pts[i] * k, pts[i + 1] * k), c + Offset(pts[i + 2] * k, pts[i + 3] * k), w, StrokeCap.Round)
            i += 2
        }
    }
    when (p.kind) {
        PowerKind.Repair -> {
            drawLine(ink, c + Offset(-1.8f * k, 0f), c + Offset(1.8f * k, 0f), w)
            drawLine(ink, c + Offset(0f, -1.8f * k), c + Offset(0f, 1.8f * k), w)
        }
        PowerKind.Weapon -> lines(-2f, -1.6f, -1f, 1.6f, 0f, -0.6f, 1f, 1.6f, 2f, -1.6f)
        PowerKind.Missile -> lines(-1.8f, 1.6f, -1.8f, -1.6f, 0f, 0.6f, 1.8f, -1.6f, 1.8f, 1.6f)
        // Two little planes side by side.
        PowerKind.Wingmen -> for (x in listOf(-1.1f, 1.1f)) {
            lines(x, -1.8f, x, 1.6f)
            lines(x - 1f, 0f, x + 1f, 0f)
            lines(x - 0.5f, 1.4f, x + 0.5f, 1.4f)
        }
    }
}
