package com.akagames.app.games.memory

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Eight original symbols with distinct silhouettes, so pairs never depend on colour alone. */
enum class MemorySymbol(val label: String, val color: Color) {
    Star("Star", Color(0xFFFBBF24)),
    Heart("Heart", Color(0xFFFB7185)),
    Moon("Moon", Color(0xFF93C5FD)),
    Bolt("Lightning bolt", Color(0xFFFDE047)),
    Diamond("Diamond", Color(0xFF22D3EE)),
    Ring("Ring", Color(0xFFA78BFA)),
    Triangle("Triangle", Color(0xFF4ADE80)),
    Plus("Plus", Color(0xFFF97316));

    companion object {
        fun of(index: Int): MemorySymbol = entries[index % entries.size]
    }
}

fun DrawScope.drawMemorySymbol(symbol: MemorySymbol, color: Color = symbol.color) {
    val w = size.width
    val h = size.height
    val c = Offset(w / 2, h / 2)
    val r = size.minDimension / 2
    when (symbol) {
        MemorySymbol.Star -> drawPath(starPath(c, r, r * 0.45f, 5), color)
        MemorySymbol.Heart -> drawPath(
            Path().apply {
                moveTo(w / 2, h * 0.9f)
                cubicTo(w * -0.1f, h * 0.45f, w * 0.2f, h * -0.05f, w / 2, h * 0.28f)
                cubicTo(w * 0.8f, h * -0.05f, w * 1.1f, h * 0.45f, w / 2, h * 0.9f)
                close()
            },
            color,
        )
        MemorySymbol.Moon -> {
            val outer = Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, r * 0.95f)) }
            val inner = Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(c.x + r * 0.42f, c.y - r * 0.25f), r * 0.8f)) }
            drawPath(Path().apply { op(outer, inner, androidx.compose.ui.graphics.PathOperation.Difference) }, color)
        }
        MemorySymbol.Bolt -> drawPath(
            Path().apply {
                moveTo(w * 0.58f, 0f); lineTo(w * 0.15f, h * 0.58f); lineTo(w * 0.47f, h * 0.58f)
                lineTo(w * 0.38f, h); lineTo(w * 0.86f, h * 0.38f); lineTo(w * 0.53f, h * 0.38f); close()
            },
            color,
        )
        MemorySymbol.Diamond -> drawPath(
            Path().apply { moveTo(w / 2, 0f); lineTo(w * 0.92f, h / 2); lineTo(w / 2, h); lineTo(w * 0.08f, h / 2); close() },
            color,
        )
        MemorySymbol.Ring -> {
            val stroke = r * 0.32f
            drawCircle(color, radius = r - stroke / 2, center = c, style = Stroke(stroke))
            drawCircle(color, radius = r * 0.16f, center = c)
        }
        MemorySymbol.Triangle -> drawPath(
            Path().apply { moveTo(w / 2, h * 0.05f); lineTo(w * 0.97f, h * 0.9f); lineTo(w * 0.03f, h * 0.9f); close() },
            color,
        )
        MemorySymbol.Plus -> {
            val t = r * 0.42f
            drawLine(color, Offset(c.x, h * 0.08f), Offset(c.x, h * 0.92f), t, StrokeCap.Round)
            drawLine(color, Offset(w * 0.08f, c.y), Offset(w * 0.92f, c.y), t, StrokeCap.Round)
        }
    }
}

private fun starPath(center: Offset, outer: Float, inner: Float, points: Int): Path = Path().apply {
    for (i in 0 until points * 2) {
        val radius = if (i % 2 == 0) outer else inner
        val angle = -PI / 2 + i * PI / points
        val x = center.x + (radius * cos(angle)).toFloat()
        val y = center.y + (radius * sin(angle)).toFloat() + outer * 0.08f
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

