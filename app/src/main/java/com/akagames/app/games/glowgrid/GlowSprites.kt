package com.akagames.app.games.glowgrid

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.graphics.createBitmap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class GlowStyle(val key: String, val label: String) {
    Jewel("jewel", "JEWEL"), Neon("neon", "NEON");

    companion object {
        fun byKey(key: String?) = entries.firstOrNull { it.key == key } ?: Jewel
    }
}

internal val GlowColors = listOf(
    Color(0xFFFF4D6D), Color(0xFFFF9330), Color(0xFFFFCB2E), Color(0xFF34D671),
    Color(0xFF22CFEA), Color(0xFF4F86FF), Color(0xFFB266FF),
)

internal fun glowColor(color: Int) = GlowColors[color - 1]

/**
 * The seven blocks and the gem, painted once at the size they are shown. A frame then only copies
 * small pictures, which costs a phone next to nothing, however rich the blocks look.
 */
internal class GlowSprites(px: Int, style: GlowStyle) {
    val blocks: List<ImageBitmap> = GlowColors.map { c -> paint(px) { if (style == GlowStyle.Jewel) jewel(c) else neon(c) } }
    val gem: ImageBitmap = paint(px) { gem() }

    fun block(color: Int) = blocks[color - 1]

    private fun paint(px: Int, draw: DrawScope.() -> Unit): ImageBitmap {
        val image = createBitmap(px, px).asImageBitmap()
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(px.toFloat(), px.toFloat()), draw)
        return image
    }
}

/** A cut stone: four bevelled sides lit from the top left round a glossy face. */
private fun DrawScope.jewel(color: Color) {
    val s = size.width
    val gap = s * 0.03f
    val outer = s - 2 * gap
    val corner = CornerRadius(s * 0.17f)
    val bevel = s * 0.17f
    val a = gap
    val b = s - gap
    val shape = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(a, a, b, b, corner)) }
    clip(shape) {
        drawRect(color)
        fun side(shade: Color, p: Offset, q: Offset, r: Offset, t: Offset) =
            drawPath(Path().apply { moveTo(p.x, p.y); lineTo(q.x, q.y); lineTo(r.x, r.y); lineTo(t.x, t.y); close() }, shade)
        val i = a + bevel
        val j = b - bevel
        side(lerp(color, Color.White, 0.50f), Offset(a, a), Offset(b, a), Offset(j, i), Offset(i, i))
        side(lerp(color, Color.White, 0.20f), Offset(a, a), Offset(i, i), Offset(i, j), Offset(a, b))
        side(lerp(color, Color.Black, 0.22f), Offset(b, a), Offset(b, b), Offset(j, j), Offset(j, i))
        side(lerp(color, Color.Black, 0.40f), Offset(a, b), Offset(i, j), Offset(j, j), Offset(b, b))
    }
    val face = outer - 2 * bevel
    drawRoundRect(
        Brush.linearGradient(listOf(lerp(color, Color.White, 0.28f), color, lerp(color, Color.Black, 0.14f)), Offset(a, a), Offset(b, b)),
        Offset(a + bevel, a + bevel), Size(face, face), CornerRadius(s * 0.07f),
    )
    // The shine across the top of the face.
    drawRoundRect(
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.50f), Color.White.copy(alpha = 0.04f)), a + bevel, a + bevel + face * 0.5f),
        Offset(a + bevel * 1.25f, a + bevel * 1.2f), Size(face - bevel * 0.5f, face * 0.42f), CornerRadius(s * 0.07f),
    )
}

/** A dark tile lit from inside, with a bright tube of light round its edge. */
private fun DrawScope.neon(color: Color) {
    val s = size.width
    val gap = s * 0.05f
    val corner = CornerRadius(s * 0.2f)
    val box = Size(s - 2 * gap, s - 2 * gap)
    drawRoundRect(
        Brush.radialGradient(listOf(lerp(color, Color.Black, 0.25f), lerp(color, Color.Black, 0.72f)), center, s * 0.62f),
        Offset(gap, gap), box, corner,
    )
    fun tube(width: Float, c: Color) {
        val o = gap + s * 0.07f
        drawRoundRect(c, Offset(o, o), Size(s - 2 * o, s - 2 * o), CornerRadius(s * 0.14f), style = Stroke(width))
    }
    tube(s * 0.15f, color.copy(alpha = 0.35f))
    tube(s * 0.085f, color)
    tube(s * 0.03f, lerp(color, Color.White, 0.75f))
}

/** A white-gold star, told from the blocks by its shape and not only its colour. */
private fun DrawScope.gem() {
    val s = size.width
    val star = starPath(center, s * 0.31f, s * 0.145f)
    drawPath(starPath(center + Offset(0f, s * 0.03f), s * 0.33f, s * 0.16f), Color.Black.copy(alpha = 0.35f))
    drawPath(star, Brush.linearGradient(listOf(Color.White, Color(0xFFFFE27A), Color(0xFFFFB300)), Offset(s * 0.25f, s * 0.2f), Offset(s * 0.75f, s * 0.8f)))
    drawPath(star, Color(0xFF8A5200), style = Stroke(s * 0.025f))
}

internal fun starPath(center: Offset, outer: Float, inner: Float) = Path().apply {
    for (i in 0 until 10) {
        val r = if (i % 2 == 0) outer else inner
        val a = -PI / 2 + i * PI / 5
        val p = Offset(center.x + r * cos(a).toFloat(), center.y + r * sin(a).toFloat())
        if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
    }
    close()
}

private inline fun DrawScope.clip(path: Path, draw: DrawScope.() -> Unit) {
    drawContext.canvas.save()
    drawContext.canvas.clipPath(path)
    draw()
    drawContext.canvas.restore()
}
