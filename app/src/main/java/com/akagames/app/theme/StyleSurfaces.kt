package com.akagames.app.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.roundToInt

/** The chosen [InterfaceStyle], for screens that draw their own panels. */
val LocalInterfaceStyle = staticCompositionLocalOf { InterfaceStyle.Flat }

/** Everything a styled panel or backdrop needs, read once from the theme. */
@Immutable
data class Look(val style: InterfaceStyle, val colors: ColorScheme, val dark: Boolean)

@Composable
fun currentLook(style: InterfaceStyle = LocalInterfaceStyle.current): Look =
    Look(style, MaterialTheme.colorScheme, LocalDarkTheme.current)

/** The screen behind everything: solid for Flat, glows for Aurora and Glass, a sheen for Metal, and so on. */
@Composable
fun StyleBackdrop(modifier: Modifier = Modifier, look: Look = currentLook()) {
    Box(modifier.styleBackdrop(look))
}

fun Modifier.styleBackdrop(look: Look): Modifier = drawWithCache {
    val c = look.colors
    val bg = c.background
    val w = size.width
    val h = size.height
    val big = max(w, h)
    val carbon = if (look.style == InterfaceStyle.Carbon) carbonBrush(this, bg, look.dark, 5.dp) else null
    onDrawBehind {
        drawRect(bg)
        when (look.style) {
            InterfaceStyle.Flat -> Unit
            InterfaceStyle.Metal -> {
                drawRect(
                    Brush.verticalGradient(
                        listOf(
                            lerp(bg, Color.White, if (look.dark) 0.07f else 0.5f),
                            bg,
                            lerp(bg, Color.Black, if (look.dark) 0.25f else 0.05f),
                        ),
                    ),
                )
            }
            InterfaceStyle.Glass -> {
                val a = if (look.dark) 0.45f else 0.32f
                glow(c.primary.copy(alpha = a), Offset(w * 0.15f, h * 0.18f), big * 0.55f)
                glow(c.secondary.copy(alpha = a), Offset(w * 0.9f, h * 0.55f), big * 0.55f)
                glow(c.primary.copy(alpha = a * 0.7f), Offset(w * 0.2f, h * 0.95f), big * 0.45f)
            }
            InterfaceStyle.Aurora -> {
                val a = if (look.dark) 0.36f else 0.22f
                glow(c.primary.copy(alpha = a), Offset(w * 0.15f, 0f), big * 0.75f)
                glow(c.secondary.copy(alpha = a), Offset(w * 0.95f, h * 0.3f), big * 0.7f)
                glow(Color(0xFF4ADE80).copy(alpha = a * 0.45f), Offset(w * 0.25f, h * 0.85f), big * 0.6f)
            }
            InterfaceStyle.Neon -> {
                val step = 28.dp.toPx()
                val line = c.primary.copy(alpha = if (look.dark) 0.07f else 0.09f)
                var x = 0f
                while (x < w) { drawLine(line, Offset(x, 0f), Offset(x, h), 1f); x += step }
                var y = 0f
                while (y < h) { drawLine(line, Offset(0f, y), Offset(w, y), 1f); y += step }
                glow(c.primary.copy(alpha = 0.18f), Offset(w * 0.5f, h * 1.05f), big * 0.6f)
            }
            InterfaceStyle.Carbon -> carbon?.let { drawRect(it) }
        }
    }
}

private fun DrawScope.glow(color: Color, center: Offset, radius: Float) {
    drawCircle(Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), center, radius), radius, center)
}

/**
 * A card or box in the chosen style. Use it in place of a background, with a transparent container on
 * Card or Surface so the style shows through.
 */
fun Modifier.stylePanel(look: Look, shape: Shape, base: Color = look.colors.surfaceContainer): Modifier = drawWithCache {
    val c = look.colors
    val dark = look.dark
    val outline = shape.createOutline(size, layoutDirection, this)
    val px1 = 1.dp.toPx()
    val carbon = if (look.style == InterfaceStyle.Carbon) carbonBrush(this, base, dark, 4.dp) else null
    onDrawBehind {
        when (look.style) {
            InterfaceStyle.Flat -> drawOutline(outline, base)
            InterfaceStyle.Metal -> {
                drawOutline(
                    outline,
                    Brush.verticalGradient(
                        listOf(
                            lerp(base, Color.White, if (dark) 0.10f else 0.6f),
                            base,
                            lerp(base, Color.Black, if (dark) 0.22f else 0.07f),
                        ),
                    ),
                )
                drawOutline(
                    outline,
                    Brush.verticalGradient(
                        if (dark) listOf(Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0.04f))
                        else listOf(Color.White, Color.Black.copy(alpha = 0.14f)),
                    ),
                    style = Stroke(px1 * 1.2f),
                )
            }
            InterfaceStyle.Glass -> {
                drawOutline(outline, if (dark) base.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.6f))
                drawOutline(
                    outline,
                    Brush.verticalGradient(listOf(Color.White.copy(alpha = if (dark) 0.10f else 0.5f), Color.Transparent)),
                )
                drawOutline(
                    outline,
                    if (dark) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.95f),
                    style = Stroke(px1),
                )
            }
            InterfaceStyle.Aurora -> {
                drawOutline(
                    outline,
                    Brush.linearGradient(
                        listOf(lerp(base, c.primary, 0.14f), base, lerp(base, c.secondary, 0.16f)),
                        Offset.Zero, Offset(size.width, size.height),
                    ),
                )
                drawOutline(
                    outline,
                    Brush.linearGradient(
                        listOf(c.primary.copy(alpha = 0.5f), c.secondary.copy(alpha = 0.4f)),
                        Offset.Zero, Offset(size.width, size.height),
                    ),
                    style = Stroke(px1),
                )
            }
            InterfaceStyle.Neon -> {
                val glow = c.primary
                drawOutline(outline, glow.copy(alpha = 0.10f), style = Stroke(px1 * 7))
                drawOutline(outline, glow.copy(alpha = 0.18f), style = Stroke(px1 * 4))
                drawOutline(outline, if (dark) lerp(base, Color.Black, 0.35f) else base)
                drawOutline(outline, glow.copy(alpha = 0.9f), style = Stroke(px1 * 1.5f))
            }
            InterfaceStyle.Carbon -> {
                drawOutline(outline, base)
                carbon?.let { drawOutline(outline, it) }
                drawOutline(
                    outline,
                    Brush.verticalGradient(listOf(Color.White.copy(alpha = if (dark) 0.07f else 0.4f), Color.Transparent)),
                )
                drawOutline(outline, Color.White.copy(alpha = if (dark) 0.08f else 0.6f), style = Stroke(px1))
            }
        }
    }
}

/** A carbon-fibre weave: a small repeated tile of light and dark strands in [base]'s tone. */
private fun carbonBrush(density: Density, base: Color, dark: Boolean, cell: Dp): ShaderBrush {
    val px = max(2, with(density) { cell.toPx() }.roundToInt())
    val tile = ImageBitmap(px * 2, px * 2)
    val canvas = Canvas(tile)
    val paint = Paint()
    val hi = lerp(base, Color.White, if (dark) 0.07f else 0.35f)
    val lo = lerp(base, Color.Black, if (dark) 0.35f else 0.10f)
    fun cell(x: Int, y: Int, vertical: Boolean) {
        val left = (x * px).toFloat()
        val top = (y * px).toFloat()
        paint.shader = if (vertical) {
            LinearGradientShader(Offset(left, top), Offset(left + px, top), listOf(lo, hi, lo))
        } else {
            LinearGradientShader(Offset(left, top), Offset(left, top + px), listOf(lo, hi, lo))
        }
        canvas.drawRect(left, top, left + px, top + px, paint)
    }
    cell(0, 0, vertical = false)
    cell(1, 0, vertical = true)
    cell(0, 1, vertical = true)
    cell(1, 1, vertical = false)
    return ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated))
}
