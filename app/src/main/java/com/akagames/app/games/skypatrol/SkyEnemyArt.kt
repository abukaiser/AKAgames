package com.akagames.app.games.skypatrol

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.abs
import kotlin.math.sin

private val MetalLight = Color(0xFFE5E7EB)
private val MetalMid = Color(0xFFA3A9B3)
private val MetalDark = Color(0xFF5B6370)
private val MetalEdge = Color(0xFF2F3540)
private val Glass = Color(0xFF111827)

/** How each enemy kind is built: size, wing span, engines and the colour of its markings. */
private class Airframe(val scale: Float, val span: Float, val engines: List<Float>, val marking: Color)

private val Scout = Airframe(scale = 0.78f, span = 6f, engines = listOf(0f), marking = Color(0xFFF97316))
private val Fighter = Airframe(scale = 1f, span = 7.4f, engines = listOf(-1.8f, 1.8f), marking = Color(0xFFDC2626))
private val Bomber = Airframe(scale = 1.45f, span = 7.8f, engines = listOf(-4.4f, -1.8f, 1.8f, 4.4f), marking = Color(0xFF65A30D))

/**
 * Enemy planes are grey metal gunships flying down the screen, nose first: a rounded fuselage
 * with a dark cockpit, swept wings, and glowing engines at the back. Scouts are small with one
 * engine, fighters have two, bombers are big with four; a coloured band tells them apart.
 */
fun DrawScope.drawEnemy(e: Enemy, k: Float) {
    val frame = when (e.kind) {
        EnemyKind.Scout -> Scout
        EnemyKind.Fighter -> Fighter
        EnemyKind.Bomber -> Bomber
    }
    val u = k * frame.scale
    fun p(x: Float, y: Float) = Offset(x * u, y * u)
    val flicker = 0.75f + 0.25f * abs(sin(e.age * 23f + e.id))
    translate(e.pos.x * k, e.pos.y * k) {
        // Engine flames, behind the plane (it flies down, so they trail upwards).
        for (x in frame.engines) {
            val y = if (abs(x) > 3f) -4.4f else -6.6f
            drawCircle(Color(0xFFF97316).copy(alpha = 0.55f), radius = 1.5f * u * flicker, center = p(x, y - 0.9f))
            drawCircle(Color(0xFFFDE047), radius = 0.85f * u * flicker, center = p(x, y - 0.5f))
        }

        // Swept wings with a metal sheen, darker at the tips.
        for (side in listOf(-1f, 1f)) {
            val wing = Path().apply {
                moveTo(side * 1.5f * u, 2.2f * u)
                lineTo(side * frame.span * u, -1.6f * u)
                lineTo(side * frame.span * u, -3.2f * u)
                lineTo(side * 1.5f * u, -2.4f * u)
                close()
            }
            val tip = side * frame.span * u
            drawPath(wing, Brush.horizontalGradient(listOf(MetalLight, MetalDark), startX = side * 1.5f * u, endX = tip))
            drawPath(wing, MetalEdge, style = Stroke(0.3f * u))
            // A panel line and the marking near each tip.
            drawLine(MetalEdge.copy(alpha = 0.6f), p(side * 3.2f, 0.4f), p(side * 3.2f, -2.8f), 0.2f * u)
            drawRect(frame.marking, Offset(minOf(tip, side * (frame.span - 1.1f) * u), -3.0f * u), Size(1.1f * u, 1.2f * u))
        }

        // Engine pods.
        for (x in frame.engines) {
            if (x == 0f) continue
            val top = if (abs(x) > 3f) -4.2f else -6.4f
            val length = if (abs(x) > 3f) 4.2f else 5.6f
            drawRoundRect(
                Brush.horizontalGradient(listOf(MetalDark, MetalLight, MetalDark), startX = (x - 0.85f) * u, endX = (x + 0.85f) * u),
                topLeft = p(x - 0.85f, top),
                size = Size(1.7f * u, length * u),
                cornerRadius = CornerRadius(0.8f * u),
            )
            drawRoundRect(MetalEdge, p(x - 0.85f, top), Size(1.7f * u, length * u), CornerRadius(0.8f * u), style = Stroke(0.25f * u))
        }

        // Fuselage: a rounded body that narrows to the nose, shaded like a metal tube.
        val body = Path().apply {
            moveTo(-1.6f * u, -5.6f * u)
            lineTo(1.6f * u, -5.6f * u)
            lineTo(1.8f * u, 2.6f * u)
            lineTo(0.7f * u, 6.2f * u)
            lineTo(-0.7f * u, 6.2f * u)
            lineTo(-1.8f * u, 2.6f * u)
            close()
        }
        drawPath(body, Brush.horizontalGradient(listOf(MetalDark, MetalLight, MetalMid, MetalDark), startX = -1.8f * u, endX = 1.8f * u))
        drawPath(body, MetalEdge, style = Stroke(0.3f * u))
        // Tail fins at the back.
        for (side in listOf(-1f, 1f)) {
            val fin = Path().apply {
                moveTo(side * 1.4f * u, -4.4f * u)
                lineTo(side * 3.1f * u, -6.1f * u)
                lineTo(side * 1.4f * u, -5.9f * u)
                close()
            }
            drawPath(fin, MetalMid)
            drawPath(fin, MetalEdge, style = Stroke(0.25f * u))
        }
        // The kind's coloured band, the cockpit with a glint, and a warm light on the nose.
        drawRect(frame.marking, p(-1.7f, -3.2f), Size(3.4f * u, 0.9f * u))
        drawOval(Glass, p(-0.85f, 0.2f), Size(1.7f * u, 3.2f * u))
        drawOval(Color.White.copy(alpha = 0.55f), p(-0.45f, 0.6f), Size(0.5f * u, 1.1f * u))
        drawCircle(Color(0xFFFACC15), radius = 0.45f * u, center = p(0f, 5.9f))

        // A health bar while a bomber is damaged.
        if (e.kind == EnemyKind.Bomber && e.hp < e.kind.hp) {
            val w = 12f * k
            drawRect(Color.Black.copy(alpha = 0.35f), Offset(-w / 2, -11f * k), Size(w, 1.2f * k))
            drawRect(Color(0xFF4ADE80), Offset(-w / 2, -11f * k), Size(w * e.hp / e.kind.hp, 1.2f * k))
        }
    }
}
