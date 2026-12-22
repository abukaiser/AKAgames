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
 * Bullets, missiles, explosions, points and power-up tokens, drawn with shapes. The aircraft and
 * vehicles are pictures (see SkySprites.kt).
 */

private val Flame = Color(0xFFFB923C)
private val FlameCore = Color(0xFFFEF08A)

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

/** A power-up: a coin-like token with W (guns), M (missiles), + (repair), two planes (wingmen) or a bomb. */
fun DrawScope.drawPowerUp(p: PowerUp, k: Float, time: Float) {
    val c = Offset(p.pos.x * k, p.pos.y * k)
    val color = when (p.kind) {
        PowerKind.Weapon -> Color(0xFFFACC15)
        PowerKind.Repair -> Color(0xFF34D399)
        PowerKind.Missile -> Color(0xFFF87171)
        PowerKind.Wingmen -> Color(0xFF60A5FA)
        PowerKind.Bomb -> Color(0xFFF97316)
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
        // A bomb with its fins.
        PowerKind.Bomb -> {
            drawOval(ink, Offset(c.x - 1.1f * k, c.y - 2f * k), Size(2.2f * k, 3.4f * k))
            lines(-1.2f, 2.2f, 1.2f, 2.2f)
            lines(0f, 1.2f, 0f, 2.2f)
        }
    }
}
