package com.akagames.app.games.spades

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp

/**
 * A head-and-shoulders portrait in a flat illustration style, on a light background tinted with the
 * team's colour so the face stands out. With no [face] it is a plain silhouette in [accent] (your seat).
 */
@Composable
fun PlayerPortrait(face: Face?, background: List<Color>, accent: Color, modifier: Modifier) {
    Canvas(modifier) {
        drawRect(Brush.verticalGradient(background))
        if (face == null) drawSilhouette(accent) else drawFace(face)
    }
}

internal fun DrawScope.drawSilhouette(tint: Color) {
    val w = size.width
    val h = size.height
    drawOval(tint, Offset(w * 0.17f, h * 0.7f), Size(w * 0.66f, h * 0.6f))
    drawCircle(tint, w * 0.2f, Offset(w * 0.5f, h * 0.42f))
}

internal fun DrawScope.drawFace(f: Face) {
    val w = size.width
    val h = size.height
    val cx = w * 0.5f
    val headTop = h * 0.2f
    val headW = w * 0.44f
    val headH = h * 0.5f
    val head = Rect(cx - headW / 2, headTop, cx + headW / 2, headTop + headH)
    val shade = lerp(f.skin, Color.Black, 0.18f)
    val light = lerp(f.skin, Color.White, 0.22f)
    val hairDark = lerp(f.hair, Color.Black, 0.3f)
    val hairBrush = Brush.verticalGradient(listOf(lerp(f.hair, Color.White, 0.12f), hairDark), head.top - h * 0.05f, head.bottom + h * 0.25f)

    // Hair that falls behind the head and shoulders.
    when (f.style) {
        HairStyle.Long -> drawRoundRect(hairBrush, Offset(head.left - w * 0.06f, head.top + h * 0.02f), Size(headW + w * 0.12f, h * 0.68f), CornerRadius(w * 0.2f))
        HairStyle.CurlyLong -> for (i in 0..6) {
            val t = i / 6f
            drawCircle(f.hair, w * 0.11f, Offset(head.left - w * 0.01f + t * (headW + w * 0.02f), head.top + h * (0.3f + 0.22f * (1 - kotlin.math.abs(t - 0.5f) * 2))))
            drawCircle(hairDark, w * 0.1f, Offset(head.left - w * 0.02f + t * (headW + w * 0.04f), head.top + h * 0.5f))
        }
        HairStyle.Bob -> drawRoundRect(hairBrush, Offset(head.left - w * 0.05f, head.top - h * 0.01f), Size(headW + w * 0.1f, headH * 0.92f), CornerRadius(w * 0.18f))
        HairStyle.Ponytail -> {
            // Tied at the back of the head and hanging down behind the neck, peeking out on one side.
            val tail = Path().apply {
                moveTo(head.right - headW * 0.25f, head.top + headH * 0.12f)
                quadraticTo(head.right + w * 0.12f, head.top + headH * 0.25f, head.right + w * 0.04f, head.bottom + h * 0.02f)
                quadraticTo(head.right - w * 0.02f, head.bottom - h * 0.06f, head.right - headW * 0.1f, head.top + headH * 0.4f)
                close()
            }
            drawPath(tail, hairBrush)
        }
        else -> Unit
    }

    // Shoulders and shirt, lit from above, with an open collar.
    val shirtTop = h * 0.76f
    drawOval(
        Brush.verticalGradient(listOf(lerp(f.shirt, Color.White, 0.18f), lerp(f.shirt, Color.Black, 0.35f)), shirtTop, h),
        Offset(w * 0.1f, shirtTop), Size(w * 0.8f, h * 0.62f),
    )
    drawRect(Brush.verticalGradient(listOf(lerp(f.skin, Color.Black, 0.3f), shade), head.bottom - h * 0.08f, shirtTop + h * 0.04f), Offset(cx - w * 0.08f, head.bottom - h * 0.08f), Size(w * 0.16f, h * 0.15f))
    val vNeck = Path().apply {
        moveTo(cx - w * 0.1f, shirtTop + h * 0.005f)
        lineTo(cx, shirtTop + h * 0.09f)
        lineTo(cx + w * 0.1f, shirtTop + h * 0.005f)
        close()
    }
    drawPath(vNeck, shade)
    drawLine(lerp(f.shirt, Color.Black, 0.3f), Offset(cx - w * 0.13f, shirtTop + h * 0.01f), Offset(cx, shirtTop + h * 0.1f), w * 0.018f, StrokeCap.Round)
    drawLine(lerp(f.shirt, Color.Black, 0.3f), Offset(cx + w * 0.13f, shirtTop + h * 0.01f), Offset(cx, shirtTop + h * 0.1f), w * 0.018f, StrokeCap.Round)

    // Ears, then the head, shaded round with a highlight on the brow and cheek.
    drawOval(shade, Offset(head.left - w * 0.035f, head.top + headH * 0.42f), Size(w * 0.08f, h * 0.11f))
    drawOval(shade, Offset(head.right - w * 0.045f, head.top + headH * 0.42f), Size(w * 0.08f, h * 0.11f))
    if (f.earrings) {
        drawCircle(Color(0xFFF2C94C), w * 0.018f, Offset(head.left - w * 0.002f, head.top + headH * 0.66f))
        drawCircle(Color(0xFFF2C94C), w * 0.018f, Offset(head.right + w * 0.002f, head.top + headH * 0.66f))
    }
    drawOval(
        Brush.radialGradient(listOf(light, f.skin, shade), Offset(cx - headW * 0.12f, head.top + headH * 0.38f), headW * 0.75f),
        head.topLeft, head.size,
    )
    if (f.older) {
        // Softer jaw and smile lines.
        drawArc(shade, 100f, 60f, false, Offset(cx - headW * 0.36f, head.top + headH * 0.5f), Size(headW * 0.3f, headH * 0.3f), style = Stroke(w * 0.008f, cap = StrokeCap.Round))
        drawArc(shade, 20f, 60f, false, Offset(cx + headW * 0.06f, head.top + headH * 0.5f), Size(headW * 0.3f, headH * 0.3f), style = Stroke(w * 0.008f, cap = StrokeCap.Round))
        drawLine(shade.copy(alpha = 0.6f), Offset(cx - headW * 0.15f, head.top + headH * 0.3f), Offset(cx + headW * 0.15f, head.top + headH * 0.3f), w * 0.006f, StrokeCap.Round)
    }

    // Beard, under the features.
    if (f.beard) {
        val beard = Path().apply {
            moveTo(head.left + headW * 0.04f, head.top + headH * 0.55f)
            quadraticTo(head.left + headW * 0.08f, head.bottom + h * 0.02f, cx, head.bottom + h * 0.015f)
            quadraticTo(head.right - headW * 0.08f, head.bottom + h * 0.02f, head.right - headW * 0.04f, head.top + headH * 0.55f)
            quadraticTo(cx + headW * 0.2f, head.top + headH * 0.74f, cx, head.top + headH * 0.72f)
            quadraticTo(cx - headW * 0.2f, head.top + headH * 0.74f, head.left + headW * 0.04f, head.top + headH * 0.55f)
            close()
        }
        drawPath(beard, hairBrush)
    }

    // Eyes: whites, coloured irises, pupils and a glint, under a lid line.
    val eyeY = head.top + headH * 0.5f
    val eyeDx = headW * 0.2f
    val ink = Color(0xFF1F2430)
    for (side in listOf(-1f, 1f)) {
        val ex = cx + side * eyeDx
        drawOval(Color(0xFFF8F5F0), Offset(ex - w * 0.045f, eyeY - h * 0.022f), Size(w * 0.09f, h * 0.044f))
        drawCircle(f.eyes, w * 0.022f, Offset(ex, eyeY))
        drawCircle(ink, w * 0.011f, Offset(ex, eyeY))
        drawCircle(Color.White.copy(alpha = 0.9f), w * 0.006f, Offset(ex + w * 0.008f, eyeY - w * 0.008f))
        drawArc(ink, 195f, 150f, false, Offset(ex - w * 0.048f, eyeY - h * 0.026f), Size(w * 0.096f, h * 0.05f), style = Stroke(w * 0.011f, cap = StrokeCap.Round))
    }
    val brow = lerp(f.hair, Color.Black, 0.25f)
    val browW = w * 0.02f
    drawLine(brow, Offset(cx - eyeDx - w * 0.05f, eyeY - h * 0.06f), Offset(cx - eyeDx + w * 0.045f, eyeY - h * 0.072f), browW, StrokeCap.Round)
    drawLine(brow, Offset(cx + eyeDx - w * 0.045f, eyeY - h * 0.072f), Offset(cx + eyeDx + w * 0.05f, eyeY - h * 0.06f), browW, StrokeCap.Round)

    // Nose: a shadow down one side and the nostrils.
    val noseShade = lerp(f.skin, Color.Black, 0.28f)
    drawLine(noseShade, Offset(cx + w * 0.012f, eyeY + h * 0.005f), Offset(cx + w * 0.022f, eyeY + h * 0.07f), w * 0.012f, StrokeCap.Round)
    drawArc(noseShade, 20f, 140f, false, Offset(cx - w * 0.035f, eyeY + h * 0.06f), Size(w * 0.07f, h * 0.035f), style = Stroke(w * 0.01f, cap = StrokeCap.Round))
    if (!f.beard) {
        drawCircle(Color(0xFFE11D48).copy(alpha = 0.13f), w * 0.045f, Offset(cx - eyeDx - w * 0.02f, eyeY + h * 0.085f))
        drawCircle(Color(0xFFE11D48).copy(alpha = 0.13f), w * 0.045f, Offset(cx + eyeDx + w * 0.02f, eyeY + h * 0.085f))
    }

    // Lips in a smile.
    val mouthY = head.top + headH * 0.78f
    val lip = lerp(f.skin, Color(0xFFB4323F), 0.55f)
    val smile = Path().apply {
        moveTo(cx - w * 0.07f, mouthY - h * 0.008f)
        quadraticTo(cx, mouthY + h * 0.045f, cx + w * 0.07f, mouthY - h * 0.008f)
        quadraticTo(cx, mouthY + h * 0.012f, cx - w * 0.07f, mouthY - h * 0.008f)
        close()
    }
    drawPath(smile, lip)
    drawLine(lerp(lip, Color.Black, 0.35f), Offset(cx - w * 0.066f, mouthY - h * 0.006f), Offset(cx + w * 0.066f, mouthY - h * 0.006f), w * 0.006f, StrokeCap.Round)
    if (f.moustache) {
        val m = Path().apply {
            moveTo(cx, mouthY - h * 0.035f)
            quadraticTo(cx - w * 0.06f, mouthY - h * 0.045f, cx - w * 0.095f, mouthY + h * 0.002f)
            quadraticTo(cx - w * 0.04f, mouthY - h * 0.012f, cx, mouthY - h * 0.015f)
            quadraticTo(cx + w * 0.04f, mouthY - h * 0.012f, cx + w * 0.095f, mouthY + h * 0.002f)
            quadraticTo(cx + w * 0.06f, mouthY - h * 0.045f, cx, mouthY - h * 0.035f)
            close()
        }
        drawPath(m, f.hair)
    }

    if (f.glasses) {
        val frame = Color(0xFF111827)
        val r = w * 0.068f
        drawCircle(Color(0xFFBFDBFE).copy(alpha = 0.18f), r, Offset(cx - eyeDx, eyeY))
        drawCircle(Color(0xFFBFDBFE).copy(alpha = 0.18f), r, Offset(cx + eyeDx, eyeY))
        drawCircle(frame, r, Offset(cx - eyeDx, eyeY), style = Stroke(w * 0.018f))
        drawCircle(frame, r, Offset(cx + eyeDx, eyeY), style = Stroke(w * 0.018f))
        drawLine(frame, Offset(cx - eyeDx + r, eyeY), Offset(cx + eyeDx - r, eyeY), w * 0.016f)
    }

    // Hair on top of the head.
    val top = head.top
    when (f.style) {
        HairStyle.Bald -> {
            // Short hair left only at the sides, above the ears.
            drawRoundRect(f.hair, Offset(head.left - w * 0.005f, top + headH * 0.26f), Size(w * 0.05f, headH * 0.22f), CornerRadius(w * 0.03f))
            drawRoundRect(f.hair, Offset(head.right - w * 0.045f, top + headH * 0.26f), Size(w * 0.05f, headH * 0.22f), CornerRadius(w * 0.03f))
        }
        HairStyle.Buzz -> drawArc(f.hair.copy(alpha = 0.85f), 180f, 180f, true, Offset(head.left, top - h * 0.005f), Size(headW, headH * 0.62f))
        HairStyle.Crew, HairStyle.Long, HairStyle.Ponytail, HairStyle.Bun -> {
            // Over the crown, down to the temples, with a curved hairline across the forehead.
            val crown = Path().apply {
                moveTo(head.left - w * 0.005f, top + headH * 0.42f)
                cubicTo(head.left - w * 0.02f, top - h * 0.05f, head.right + w * 0.02f, top - h * 0.05f, head.right + w * 0.005f, top + headH * 0.42f)
                quadraticTo(head.right - headW * 0.06f, top + headH * 0.22f, cx + headW * 0.12f, top + headH * 0.2f)
                quadraticTo(cx - headW * 0.2f, top + headH * 0.17f, head.left + headW * 0.08f, top + headH * 0.3f)
                quadraticTo(head.left + headW * 0.02f, top + headH * 0.34f, head.left - w * 0.005f, top + headH * 0.42f)
                close()
            }
            drawPath(crown, hairBrush)
            drawArc(Color.White.copy(alpha = 0.18f), 200f, 70f, false, Offset(head.left + headW * 0.1f, top - h * 0.01f), Size(headW * 0.7f, headH * 0.4f), style = Stroke(w * 0.012f, cap = StrokeCap.Round))
            if (f.style == HairStyle.Bun) drawCircle(f.hair, w * 0.11f, Offset(cx, top - h * 0.04f))
            if (f.style == HairStyle.Long || f.style == HairStyle.Ponytail) {
                // A side parting falling over the forehead.
                val fringe = Path().apply {
                    moveTo(cx - headW * 0.05f, top + h * 0.01f)
                    quadraticTo(head.left + headW * 0.05f, top + headH * 0.05f, head.left + headW * 0.02f, top + headH * 0.42f)
                    lineTo(head.left - w * 0.01f, top + headH * 0.3f)
                    quadraticTo(head.left, top, cx - headW * 0.05f, top + h * 0.01f)
                    close()
                }
                drawPath(fringe, hairBrush)
            }
        }
        HairStyle.SidePart -> {
            drawArc(f.hair, 175f, 190f, true, Offset(head.left - w * 0.01f, top - h * 0.035f), Size(headW + w * 0.02f, headH * 0.62f))
            val sweep = Path().apply {
                moveTo(head.left + headW * 0.3f, top + h * 0.01f)
                quadraticTo(head.right, top - h * 0.03f, head.right + w * 0.01f, top + headH * 0.3f)
                lineTo(head.right - headW * 0.08f, top + headH * 0.2f)
                quadraticTo(cx, top + headH * 0.1f, head.left + headW * 0.3f, top + h * 0.01f)
                close()
            }
            drawPath(sweep, lerp(f.hair, Color.White, 0.08f))
        }
        HairStyle.Curly, HairStyle.CurlyLong -> for (i in 0..6) {
            val t = i / 6f
            val a = Math.PI * (1.0 + t)
            drawCircle(
                f.hair,
                w * 0.085f,
                Offset(cx + (headW * 0.5f) * kotlin.math.cos(a).toFloat(), top + headH * 0.3f + (headH * 0.32f) * kotlin.math.sin(a).toFloat()),
            )
        }
        HairStyle.Bob -> {
            drawArc(f.hair, 175f, 190f, true, Offset(head.left - w * 0.02f, top - h * 0.03f), Size(headW + w * 0.04f, headH * 0.7f))
            drawRect(f.hair, Offset(head.left + headW * 0.12f, top + headH * 0.12f), Size(headW * 0.76f, headH * 0.14f))
        }
    }
}
