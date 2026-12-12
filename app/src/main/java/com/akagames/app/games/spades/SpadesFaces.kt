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
    val shade = lerp(f.skin, Color.Black, 0.12f)

    // Hair that falls behind the head and shoulders.
    when (f.style) {
        HairStyle.Long -> drawRoundRect(f.hair, Offset(head.left - w * 0.06f, head.top + h * 0.02f), Size(headW + w * 0.12f, h * 0.68f), CornerRadius(w * 0.2f))
        HairStyle.CurlyLong -> for (i in 0..6) {
            val t = i / 6f
            drawCircle(f.hair, w * 0.11f, Offset(head.left - w * 0.01f + t * (headW + w * 0.02f), head.top + h * (0.3f + 0.22f * (1 - kotlin.math.abs(t - 0.5f) * 2))))
            drawCircle(f.hair, w * 0.1f, Offset(head.left - w * 0.02f + t * (headW + w * 0.04f), head.top + h * 0.5f))
        }
        HairStyle.Bob -> drawRoundRect(f.hair, Offset(head.left - w * 0.05f, head.top - h * 0.01f), Size(headW + w * 0.1f, headH * 0.92f), CornerRadius(w * 0.18f))
        HairStyle.Ponytail -> {
            // Tied at the back of the head and hanging down behind the neck, peeking out on one side.
            val tail = Path().apply {
                moveTo(head.right - headW * 0.25f, head.top + headH * 0.12f)
                quadraticTo(head.right + w * 0.12f, head.top + headH * 0.25f, head.right + w * 0.04f, head.bottom + h * 0.02f)
                quadraticTo(head.right - w * 0.02f, head.bottom - h * 0.06f, head.right - headW * 0.1f, head.top + headH * 0.4f)
                close()
            }
            drawPath(tail, f.hair)
        }
        else -> Unit
    }

    // Shoulders, shirt and neck.
    drawOval(f.shirt, Offset(w * 0.12f, h * 0.76f), Size(w * 0.76f, h * 0.6f))
    drawRect(shade, Offset(cx - w * 0.08f, head.bottom - h * 0.08f), Size(w * 0.16f, h * 0.14f))
    drawOval(lerp(f.shirt, Color.Black, 0.18f), Offset(cx - w * 0.11f, h * 0.76f), Size(w * 0.22f, h * 0.08f))
    drawOval(shade, Offset(cx - w * 0.09f, h * 0.755f), Size(w * 0.18f, h * 0.06f))

    // Ears, then the head.
    drawOval(shade, Offset(head.left - w * 0.035f, head.top + headH * 0.42f), Size(w * 0.08f, h * 0.11f))
    drawOval(shade, Offset(head.right - w * 0.045f, head.top + headH * 0.42f), Size(w * 0.08f, h * 0.11f))
    drawOval(f.skin, head.topLeft, head.size)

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
        drawPath(beard, f.hair)
    }

    // Eyes, eyebrows, nose and a smile.
    val eyeY = head.top + headH * 0.5f
    val eyeDx = headW * 0.2f
    val ink = Color(0xFF1F2430)
    drawCircle(ink, w * 0.028f, Offset(cx - eyeDx, eyeY))
    drawCircle(ink, w * 0.028f, Offset(cx + eyeDx, eyeY))
    drawCircle(Color.White.copy(alpha = 0.8f), w * 0.009f, Offset(cx - eyeDx + w * 0.009f, eyeY - w * 0.01f))
    drawCircle(Color.White.copy(alpha = 0.8f), w * 0.009f, Offset(cx + eyeDx + w * 0.009f, eyeY - w * 0.01f))
    val brow = lerp(f.hair, Color.Black, 0.2f)
    val browW = w * 0.018f
    drawLine(brow, Offset(cx - eyeDx - w * 0.045f, eyeY - h * 0.065f), Offset(cx - eyeDx + w * 0.04f, eyeY - h * 0.075f), browW, StrokeCap.Round)
    drawLine(brow, Offset(cx + eyeDx - w * 0.04f, eyeY - h * 0.075f), Offset(cx + eyeDx + w * 0.045f, eyeY - h * 0.065f), browW, StrokeCap.Round)
    drawLine(shade, Offset(cx, eyeY + h * 0.02f), Offset(cx - w * 0.015f, eyeY + h * 0.075f), w * 0.016f, StrokeCap.Round)
    if (!f.beard) {
        drawCircle(Color(0xFFE11D48).copy(alpha = 0.12f), w * 0.04f, Offset(cx - eyeDx - w * 0.02f, eyeY + h * 0.08f))
        drawCircle(Color(0xFFE11D48).copy(alpha = 0.12f), w * 0.04f, Offset(cx + eyeDx + w * 0.02f, eyeY + h * 0.08f))
    }
    val mouthY = head.top + headH * 0.76f
    drawArc(
        Color(0xFF7A2E2E),
        startAngle = 15f,
        sweepAngle = 150f,
        useCenter = false,
        topLeft = Offset(cx - w * 0.075f, mouthY - h * 0.05f),
        size = Size(w * 0.15f, h * 0.07f),
        style = Stroke(w * 0.02f, cap = StrokeCap.Round),
    )

    if (f.glasses) {
        val frame = Color(0xFF111827)
        val r = w * 0.065f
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
            drawPath(crown, f.hair)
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
                drawPath(fringe, f.hair)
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
