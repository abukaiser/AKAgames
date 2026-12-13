package com.akagames.app.games.spades

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.akagames.app.theme.InterfaceStyle
import com.akagames.app.theme.carbonBrush
import com.akagames.app.theme.darkLook
import com.akagames.app.theme.styleFinish
import kotlin.math.sin
import kotlin.random.Random

/**
 * The picture behind the table: painted in code, the same every time for a given size. The app's
 * interface style is laid over it (Flat leaves it as painted).
 */
@Composable
internal fun TableBackdrop(background: TableBackground, modifier: Modifier) {
    val look = darkLook()
    Spacer(
        modifier.drawWithCache {
            val carbon = if (look.style == InterfaceStyle.Carbon) carbonBrush(this, Color(0xFF16181C), true, 4.dp) else null
            onDrawBehind {
                when (background) {
                    TableBackground.Night -> night()
                    TableBackground.Stone -> stone()
                    TableBackground.Wood -> wood()
                    TableBackground.Felt -> felt()
                }
                styleFinish(look, carbon)
                // A soft pool of light in the middle and darker edges.
                drawRect(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.07f), Color.Transparent), center, size.minDimension * 0.6f))
                drawRect(Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.38f)), center, size.maxDimension * 0.75f))
            }
        },
    )
}

private fun DrawScope.night() {
    drawRect(Brush.verticalGradient(listOf(Color(0xFF07122B), Color(0xFF123063), Color(0xFF1D4C8F), Color(0xFF173B73))))
    val r = Random(11)
    repeat(140) {
        val x = r.nextFloat() * size.width
        val y = r.nextFloat() * size.height
        val big = r.nextInt(9) == 0
        drawCircle(Color.White.copy(alpha = 0.25f + r.nextFloat() * 0.5f), if (big) 1.6f * density else 0.8f * density, Offset(x, y))
    }
    // Faint drifting clouds.
    for (i in 0..3) {
        val y = size.height * (0.18f + i * 0.22f)
        drawOval(Color.White.copy(alpha = 0.035f), Offset(-size.width * 0.2f + i * size.width * 0.25f, y), Size(size.width * 0.9f, size.height * 0.08f))
    }
    drawCircle(Brush.radialGradient(listOf(Color(0xFFFFF7D6).copy(alpha = 0.5f), Color.Transparent), Offset(size.width * 0.82f, size.height * 0.1f), size.minDimension * 0.18f), size.minDimension * 0.18f, Offset(size.width * 0.82f, size.height * 0.1f))
    drawCircle(Color(0xFFFFF4CF), size.minDimension * 0.035f, Offset(size.width * 0.82f, size.height * 0.1f))
}

private fun DrawScope.stone() {
    drawRect(Color(0xFF4B5058))
    val r = Random(5)
    val rowH = size.minDimension * 0.16f
    var y = 0f
    var row = 0
    val grout = Color(0xFF2E3136)
    while (y < size.height) {
        var x = if (row % 2 == 0) 0f else -rowH * 0.9f
        while (x < size.width) {
            val w = rowH * (1.4f + r.nextFloat() * 0.9f)
            val tone = lerp(Color(0xFF5F646C), Color(0xFF7A7F87), r.nextFloat())
            drawRoundRect(
                Brush.linearGradient(listOf(lerp(tone, Color.White, 0.08f), lerp(tone, Color.Black, 0.12f)), Offset(x, y), Offset(x + w, y + rowH)),
                Offset(x + 2f, y + 2f), Size(w - 4f, rowH - 4f),
                androidx.compose.ui.geometry.CornerRadius(rowH * 0.12f),
            )
            // Speckles in the stone.
            repeat(6) { drawCircle(Color.Black.copy(alpha = 0.08f), 1.2f * density, Offset(x + r.nextFloat() * w, y + r.nextFloat() * rowH)) }
            drawRoundRect(grout, Offset(x + 1f, y + 1f), Size(w - 2f, rowH - 2f), androidx.compose.ui.geometry.CornerRadius(rowH * 0.12f), style = Stroke(1.5f * density))
            x += w
        }
        y += rowH
        row++
    }
}

private fun DrawScope.wood() {
    val plank = size.minDimension * 0.2f
    val r = Random(3)
    var x = 0f
    while (x < size.width) {
        val tone = lerp(Color(0xFF6B3F22), Color(0xFF8A5631), r.nextFloat())
        drawRect(Brush.horizontalGradient(listOf(lerp(tone, Color.White, 0.06f), tone, lerp(tone, Color.Black, 0.15f)), x, x + plank), Offset(x, 0f), Size(plank, size.height))
        // Grain: long wavy lines down the plank.
        repeat(7) { i ->
            val gx = x + plank * (0.08f + i * 0.13f) + r.nextFloat() * 4f
            val phase = r.nextFloat() * 6f
            val p = Path().apply {
                moveTo(gx, 0f)
                var yy = 0f
                while (yy < size.height) {
                    yy += 12f * density
                    lineTo(gx + sin(yy / (60f * density) + phase) * 3f * density, yy)
                }
            }
            drawPath(p, Color.Black.copy(alpha = 0.1f), style = Stroke(1f * density))
        }
        // A knot now and then.
        if (r.nextInt(3) == 0) {
            val k = Offset(x + plank * (0.3f + r.nextFloat() * 0.4f), r.nextFloat() * size.height)
            drawOval(Color.Black.copy(alpha = 0.18f), k - Offset(plank * 0.08f, plank * 0.14f), Size(plank * 0.16f, plank * 0.28f), style = Stroke(1.5f * density))
            drawOval(Color.Black.copy(alpha = 0.2f), k - Offset(plank * 0.035f, plank * 0.06f), Size(plank * 0.07f, plank * 0.12f))
        }
        drawLine(Color.Black.copy(alpha = 0.45f), Offset(x, 0f), Offset(x, size.height), 2f * density)
        x += plank
    }
}

private fun DrawScope.felt() {
    drawRect(Brush.radialGradient(listOf(Color(0xFF1B7A50), Color(0xFF0B3D27)), center, size.maxDimension * 0.7f))
    val r = Random(2)
    repeat(400) {
        drawCircle(Color.Black.copy(alpha = 0.05f), 0.8f * density, Offset(r.nextFloat() * size.width, r.nextFloat() * size.height))
    }
}
