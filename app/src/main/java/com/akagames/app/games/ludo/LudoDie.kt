package com.akagames.app.games.ludo

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * A solid die, turned in space and drawn face by face. It keeps its working numbers between frames, so
 * rolling it makes no garbage.
 */
internal class LudoDie {
    /** Each side: where it faces, then its own right and down. Opposite sides add up to seven. */
    private class Side(val value: Int, val n: FloatArray, val u: FloatArray, val v: FloatArray, val pips: List<Offset>)

    private val sides = listOf(
        side(1, 0f, 0f, 1f, 1f, 0f, 0f), side(6, 0f, 0f, -1f, -1f, 0f, 0f),
        side(3, 1f, 0f, 0f, 0f, 0f, -1f), side(4, -1f, 0f, 0f, 0f, 0f, 1f),
        side(2, 0f, -1f, 0f, 1f, 0f, 0f), side(5, 0f, 1f, 0f, 1f, 0f, 0f),
    )
    private val m = FloatArray(9)
    private val a = FloatArray(9)
    private val face = Matrix()

    /** Lands with [value] up as [t] goes from 0 to 1. [spin] makes one roll different from another. */
    fun DrawScope.draw(value: Int, t: Float, spin: Int, pip: Color) {
        val left = (1f - t).let { it * it }
        val s = size.minDimension
        val h = s * 0.255f
        // Two dying bounces.
        val lift = if (t >= 1f) 0f else abs(cos(t * PI.toFloat() * 2.5f)) * (1f - t) * s * 0.16f
        val sway = left * s * 0.1f * (if (spin % 2 == 0) 1 else -1)
        val centre = Offset(size.width / 2 + sway, size.height * 0.52f - lift)
        val r = h * (1.75f - lift / s)
        drawOval(
            Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent), Offset(size.width / 2 + sway, size.height * 0.79f), r),
            Offset(size.width / 2 + sway - r, size.height * 0.79f - r * 0.4f), Size(r * 2, r * 0.8f),
        )

        settle(value)
        turnZ(left * PI.toFloat() * (if (spin % 3 == 0) 2f else -1f))
        turnY(left * PI.toFloat() * (if (spin % 2 == 0) 4f else -4f))
        turnX(left * PI.toFloat() * (4f + spin % 3 * 2f))
        // Always seen a little from above and from the right.
        turnY(-0.42f)
        turnX(0.5f)

        for (f in sides) {
            val nz = z(f.n)
            if (nz <= 0.02f) continue
            val nx = x(f.n)
            val ny = y(f.n)
            // Lit from the top left, in front.
            val light = (nz * 0.62f - ny * 0.52f - nx * 0.3f).coerceIn(0f, 1f)
            val tone = lerp(Color(0xFFA7AEC4), Color.White, light)
            face.reset()
            face.values[0] = x(f.u) * h; face.values[1] = y(f.u) * h
            face.values[4] = x(f.v) * h; face.values[5] = y(f.v) * h
            face.values[12] = centre.x + nx * h; face.values[13] = centre.y + ny * h
            withTransform({ transform(face) }) {
                val all = Offset(-1f, -1f)
                drawRoundRect(lerp(tone, Color(0xFF6C7591), 0.45f), all, Size(2f, 2f), CornerRadius(0.2f))
                drawRoundRect(tone, all * 0.97f, Size(1.94f, 1.94f), CornerRadius(0.42f))
                val big = if (f.value == 1) 0.3f else 0.2f
                for (p in f.pips) {
                    drawCircle(lerp(pip, Color.Black, 0.45f), big, p)
                    drawCircle(pip, big * 0.84f, Offset(p.x + 0.015f, p.y + 0.03f))
                }
            }
        }
    }

    // The die's turning, as a 3 by 3 matrix with y down the screen and z towards the player.
    private fun x(p: FloatArray) = m[0] * p[0] + m[1] * p[1] + m[2] * p[2]
    private fun y(p: FloatArray) = m[3] * p[0] + m[4] * p[1] + m[5] * p[2]
    private fun z(p: FloatArray) = m[6] * p[0] + m[7] * p[1] + m[8] * p[2]

    /** Starts with [value] towards the player. */
    private fun settle(value: Int) {
        val f = sides.first { it.value == value }
        for (i in 0..2) { m[i] = f.u[i]; m[3 + i] = f.v[i]; m[6 + i] = f.n[i] }
    }

    private fun turnX(by: Float) = turn(1, 2, by)
    private fun turnY(by: Float) = turn(2, 0, by)
    private fun turnZ(by: Float) = turn(0, 1, by)

    private fun turn(i: Int, j: Int, by: Float) {
        val c = cos(by)
        val s = sin(by)
        m.copyInto(a)
        for (k in 0..2) {
            m[i * 3 + k] = c * a[i * 3 + k] - s * a[j * 3 + k]
            m[j * 3 + k] = s * a[i * 3 + k] + c * a[j * 3 + k]
        }
    }

    private companion object {
        fun side(value: Int, nx: Float, ny: Float, nz: Float, ux: Float, uy: Float, uz: Float): Side {
            // Down = facing × right, so that the numbers are never mirrored.
            val v = floatArrayOf(ny * uz - nz * uy, nz * ux - nx * uz, nx * uy - ny * ux)
            val d = 0.5f
            val pips = buildList {
                if (value % 2 == 1) add(Offset.Zero)
                if (value >= 2) { add(Offset(-d, -d)); add(Offset(d, d)) }
                if (value >= 4) { add(Offset(d, -d)); add(Offset(-d, d)) }
                if (value == 6) { add(Offset(-d, 0f)); add(Offset(d, 0f)) }
            }
            return Side(value, floatArrayOf(nx, ny, nz), floatArrayOf(ux, uy, uz), v, pips)
        }
    }
}
