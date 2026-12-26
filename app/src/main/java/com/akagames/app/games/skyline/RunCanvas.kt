package com.akagames.app.games.skyline

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import android.os.Build
import com.akagames.app.games.hd.SceneLook
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

/**
 * The light drawing, for phones without full 3D and for anyone who prefers it: the same [Shape]s,
 * turned, lit and sorted here and then drawn in one go as coloured triangles. Buffers are kept
 * from frame to frame, so drawing makes no garbage.
 */
internal class RunCanvas(look: RunnerLook) : Placer {
    private val layout = RunScene(look)
    private val eye = RunCamera()
    private var following: RunSim? = null
    private val plain = Paint()
    private val back = Paint()
    private val smooth = Paint(Paint.FILTER_BITMAP_FLAG)

    // Before API 29 a phone's own canvas can't draw triangles: they go through a small picture.
    private var small: Bitmap? = null
    private val whole = Rect()

    // The camera and the light, for this frame.
    private var w = 0f; private var h = 0f; private var focal = 1f
    private var cd = 1f; private var sd = 0f
    private var ex = 0f; private var ey = 0f; private var ez = 0f
    private var sunX = 0f; private var sunY = 0f; private var sunZ = 0f
    private var night = 0f
    /** What each colour is masked with: lets the ground show through a shadow. */
    private var shade = -1
    private val sun = FloatArray(3); private val sky = FloatArray(3); private val haze = FloatArray(3)
    private var far = FAR

    // The triangles of this frame: three corners of x, y each, and a colour for each corner.
    private var xy = FloatArray(6 * 6000)
    private var colour = IntArray(3 * 6000)
    private var keys = LongArray(6000)
    private var n = 0
    private var thing = 0
    private var outXy = FloatArray(6 * 6000)
    private var outColour = IntArray(3 * 6000)
    var drawn = 0
        private set

    // One shape's corners, moved and lit.
    private var cx = FloatArray(1024); private var cy = FloatArray(1024); private var cz = FloatArray(1024)
    private var cr = FloatArray(1024); private var cg = FloatArray(1024); private var cb = FloatArray(1024)
    private val px = FloatArray(4); private val py = FloatArray(4); private val pc = IntArray(4)
    private val near = Array(4) { FloatArray(6) }

    fun draw(canvas: Canvas, width: Float, height: Float, sim: RunSim, dt: Float) {
        if (width < 1f || height < 1f) return
        if (Build.VERSION.SDK_INT >= 29 || !canvas.isHardwareAccelerated) return paint(canvas, width, height, sim, dt)
        val bw = min(480f, width).toInt()
        val bh = (height * bw / width).toInt().coerceAtLeast(1)
        val b = small?.takeIf { it.width == bw && it.height == bh } ?: Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888).also { small = it }
        paint(Canvas(b), bw.toFloat(), bh.toFloat(), sim, dt)
        whole.set(0, 0, width.toInt(), height.toInt())
        canvas.drawBitmap(b, null, whole, smooth)
    }

    private fun paint(canvas: Canvas, width: Float, height: Float, sim: RunSim, dt: Float) {
        if (sim !== following) { following = sim; eye.reset(); layout.body.rest() }
        eye.follow(sim, dt)
        w = width; h = height
        focal = (h / 2) / tan(Math.toRadians(RunCamera.fov((w / h).toDouble()) / 2)).toFloat()
        ex = eye.x; ey = eye.y; ez = eye.z
        cd = cos(eye.down); sd = sin(eye.down)
        val look = RunSky.at(sim.atS) { a, b, t -> night = (if (a == RunSky.Night) 1f - t else 0f) + (if (b == RunSky.Night) t else 0f); SceneLook.blend(a.look, b.look, t) }
        light(look)

        // The sky, down to the haze at the horizon.
        val horizon = h / 2 - focal * tan(eye.down)
        back.shader = LinearGradient(0f, 0f, 0f, horizon.coerceAtLeast(1f), rgb(look.zenith, 1f - night * 0.25f), pack(haze[0], haze[1], haze[2]), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, back)

        n = 0; thing = 0
        layout.lay(sim, dt, far, light = true, this)
        java.util.Arrays.sort(keys, 0, n)
        if (outXy.size < xy.size) { outXy = FloatArray(xy.size); outColour = IntArray(colour.size) }
        for (k in 0 until n) {
            val i = (keys[k] and 0xFFFF).toInt()
            System.arraycopy(xy, i * 6, outXy, k * 6, 6)
            System.arraycopy(colour, i * 3, outColour, k * 3, 3)
        }
        drawn = n
        if (n > 0) canvas.drawVertices(Canvas.VertexMode.TRIANGLES, n * 6, outXy, 0, null, 0, outColour, 0, null, 0, 0, plain)
    }

    private fun light(look: SceneLook) {
        val el = Math.toRadians(look.sunHeight.toDouble()); val az = Math.toRadians(look.sunBearing.toDouble())
        sunX = (cos(el) * sin(az)).toFloat(); sunY = (cos(el) * cos(az)).toFloat(); sunZ = sin(el).toFloat()
        fun part(rgb: Int, k: Int) = (rgb shr (16 - 8 * k) and 255) / 255f
        for (k in 0..2) {
            sun[k] = part(look.sunColor, k) * (0.62f - 0.3f * night)
            sky[k] = (0.42f + 0.22f * (part(look.zenith, k) + part(look.horizon, k)) / 2) * (1f - 0.32f * night) + (if (k == 2) 0.08f * night else 0f)
            haze[k] = part(look.horizon, k)
        }
    }

    override fun put(shape: Shape, pose: Pose) {
        val m = pose.m
        // Out of sight altogether?
        val dx = m[3] - ex; val dy = m[7] - ey; val dz = m[11] - ez
        val away = dy * cd - dz * sd
        val reach = shape.reach
        if (away < -reach || away - reach > far) return
        if (dx - reach > (away + reach) * w / 2 / focal || dx + reach < -(away + reach) * w / 2 / focal) return
        val corners = shape.corners
        if (corners > cx.size) { cx = FloatArray(corners); cy = FloatArray(corners); cz = FloatArray(corners); cr = FloatArray(corners); cg = FloatArray(corners); cb = FloatArray(corners) }
        val v = shape.v
        for (i in 0 until corners) {
            val o = i * Shape.STRIDE
            val x = v[o]; val y = v[o + 1]; val z = v[o + 2]
            val gx = m[0] * x + m[1] * y + m[2] * z + m[3] - ex
            val gy = m[4] * x + m[5] * y + m[6] * z + m[7] - ey
            val gz = m[8] * x + m[9] * y + m[10] * z + m[11] - ez
            cx[i] = gx; cy[i] = gy * sd + gz * cd; cz[i] = gy * cd - gz * sd
            val a = v[o + 3]; val b = v[o + 4]; val c = v[o + 5]
            val nx = m[0] * a + m[1] * b + m[2] * c; val ny = m[4] * a + m[5] * b + m[6] * c; val nz = m[8] * a + m[9] * b + m[10] * c
            val lit = max(0f, nx * sunX + ny * sunY + nz * sunZ)
            val up = 0.86f + 0.14f * nz
            val fog = ((cz[i] - 25f) / (far * 1.05f - 25f)).coerceIn(0f, 1f).let { it * it }
            cr[i] = mix(v[o + 6] * (sky[0] * up + sun[0] * lit), haze[0], fog)
            cg[i] = mix(v[o + 7] * (sky[1] * up + sun[1] * lit), haze[1], fog)
            cb[i] = mix(v[o + 8] * (sky[2] * up + sun[2] * lit), haze[2], fog)
        }
        val layer = when (shape) { in GROUND -> 0L; in TOWERS -> 1L; in ROOFS -> 2L; in FLAT -> 3L; else -> 4L }
        val key = (layer shl 60) or (deep(away, 14) shl 46) or ((thing++ and 0xFFF).toLong() shl 34)
        // A body's later layers (hair, a cap, a backpack) lie on its earlier ones.
        val layered = shape in layout.body.shapes
        shade = if (layer == 3L) 0x66FFFFFF else -1
        for (p in shape.parts) {
            val glow = p.stuff == Stuff.Glow || (p.stuff == Stuff.Lamp && night > 0.5f)
            var t = p.from
            while (t < p.from + p.count) { triangle(shape.ix[t], shape.ix[t + 1], shape.ix[t + 2], v, glow, key, if (layered) 0.12f * shape.ix[t] / corners else 0f); t += 3 }
        }
    }

    /** How deep, for sorting: the furthest comes first. */
    private fun deep(z: Float, bits: Int): Long { val top = (1 shl bits) - 1; return (top - ((z + 40f) / 260f * top).toInt().coerceIn(0, top)).toLong() }

    private fun triangle(a: Int, b: Int, c: Int, v: FloatArray, glow: Boolean, key: Long, lift: Float) {
        // Facing away?
        val ux = cx[b] - cx[a]; val uy = cy[b] - cy[a]; val uz = cz[b] - cz[a]
        val wx = cx[c] - cx[a]; val wy = cy[c] - cy[a]; val wz = cz[c] - cz[a]
        // Turned into the camera's axes (right, up, away) the corners run the other way round.
        val facing = (uy * wz - uz * wy) * cx[a] + (uz * wx - ux * wz) * cy[a] + (ux * wy - uy * wx) * cz[a]
        if (facing <= 0f) return
        val full = n >= 0xFFFF
        if (full) return
        var count = 0
        if (cz[a] >= NEAR && cz[b] >= NEAR && cz[c] >= NEAR) {
            count = 3
            corner(0, a, v, glow); corner(1, b, v, glow); corner(2, c, v, glow)
        } else {
            // Cut off what is behind the camera.
            for (k in 0..2) {
                val i = if (k == 0) a else if (k == 1) b else c
                val j = if (k == 0) b else if (k == 1) c else a
                if (cz[i] >= NEAR) corner(count++, i, v, glow)
                if ((cz[i] >= NEAR) != (cz[j] >= NEAR)) {
                    val t = (NEAR - cz[i]) / (cz[j] - cz[i])
                    val q = near[count]
                    q[0] = mix(cx[i], cx[j], t); q[1] = mix(cy[i], cy[j], t); q[2] = NEAR
                    q[3] = mix(cr[i], cr[j], t); q[4] = mix(cg[i], cg[j], t); q[5] = mix(cb[i], cb[j], t)
                    px[count] = w / 2 + q[0] / NEAR * focal; py[count] = h / 2 - q[1] / NEAR * focal; pc[count] = pack(q[3], q[4], q[5])
                    count++
                }
            }
        }
        val depth = deep((cz[a] + cz[b] + cz[c]) / 3 - lift, 18)
        for (k in 2 until count) add(0, k - 1, k, key or (depth shl 16))
    }

    private fun corner(slot: Int, i: Int, v: FloatArray, glow: Boolean) {
        px[slot] = w / 2 + cx[i] / cz[i] * focal
        py[slot] = h / 2 - cy[i] / cz[i] * focal
        val o = i * Shape.STRIDE
        pc[slot] = if (glow) pack(v[o + 6], v[o + 7], v[o + 8]) else pack(cr[i], cg[i], cb[i]) and shade
    }

    private fun add(a: Int, b: Int, c: Int, key: Long) {
        if (n == keys.size) {
            val more = min(n * 2, 0xFFFF)
            if (more == n) return
            keys = keys.copyOf(more); xy = xy.copyOf(more * 6); colour = colour.copyOf(more * 3)
        }
        val o = n * 6
        xy[o] = px[a]; xy[o + 1] = py[a]; xy[o + 2] = px[b]; xy[o + 3] = py[b]; xy[o + 4] = px[c]; xy[o + 5] = py[c]
        colour[n * 3] = pc[a]; colour[n * 3 + 1] = pc[b]; colour[n * 3 + 2] = pc[c]
        keys[n] = key or n.toLong()
        n++
    }

    private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t
    private fun pack(r: Float, g: Float, b: Float) = (255 shl 24) or ((min(1f, r) * 255).toInt() shl 16) or ((min(1f, g) * 255).toInt() shl 8) or (min(1f, b) * 255).toInt()
    private fun rgb(c: Int, k: Float) = pack((c shr 16 and 255) / 255f * k, (c shr 8 and 255) / 255f * k, (c and 255) / 255f * k)

    companion object {
        const val FAR = 95f
        private const val NEAR = 0.3f
        private val GROUND = listOf(Thing.Street.shape)
        private val TOWERS = (Thing.towers + Thing.BalloonRed + Thing.BalloonTeal + Thing.Airship).map { it.shape }
        private val ROOFS = (Thing.roofs + Thing.Edge + Thing.BackEdge).map { it.shape }
        private val FLAT = listOf(Thing.Shade.shape)
    }
}

/** The character standing still, for the menu in the light drawing: made once, dot by dot, then kept as a picture. */
internal object RunnerPicture {
    /** The figure in the light of the menu, on nothing, [w] by [h]; its feet are near the bottom. Takes a moment, so not for the main thread. */
    fun make(look: RunnerLook, w: Int, h: Int): Bitmap {
        // Twice as fine and then made smaller, for smooth edges.
        val bw = w * 2; val bh = h * 2
        val dots = IntArray(bw * bh)
        val near = FloatArray(bw * bh) { Float.MAX_VALUE }
        val k = bh * 0.78f / 1.95f
        val floor = bh * 0.86f
        val p = FloatArray(9)
        val c = FloatArray(9)
        RunBody(look).stand(0.6f, { shape, pose ->
            val m = pose.m; val v = shape.v
            for (i in 0 until shape.ix.size / 3) {
                for (j in 0..2) {
                    val o = shape.ix[i * 3 + j] * Shape.STRIDE
                    fun row(r: Int, at: Int) = m[r] * v[o + at] + m[r + 1] * v[o + at + 1] + m[r + 2] * v[o + at + 2]
                    p[j * 3] = bw / 2f + (row(0, 0) + m[3]) * k
                    p[j * 3 + 1] = floor - (row(8, 0) + m[11]) * k
                    p[j * 3 + 2] = row(4, 0) + m[7]
                    val lit = 0.6f + 0.5f * max(0f, -0.35f * row(0, 3) - 0.7f * row(4, 3) + 0.62f * row(8, 3))
                    for (q in 0..2) c[j * 3 + q] = v[o + 6 + q] * lit
                }
                fill(p, c, dots, near, bw, bh)
            }
        }, 3.1416f + 0.3f)
        val fine = Bitmap.createBitmap(dots, bw, bh, Bitmap.Config.ARGB_8888)
        return Bitmap.createScaledBitmap(fine, w, h, true)
    }

    private fun fill(p: FloatArray, c: FloatArray, dots: IntArray, near: FloatArray, w: Int, h: Int) {
        val area = (p[3] - p[0]) * (p[7] - p[1]) - (p[4] - p[1]) * (p[6] - p[0])
        if (kotlin.math.abs(area) < 1e-4f) return
        val x0 = min(p[0], min(p[3], p[6])).toInt().coerceAtLeast(0); val x1 = max(p[0], max(p[3], p[6])).toInt().coerceAtMost(w - 1)
        val y0 = min(p[1], min(p[4], p[7])).toInt().coerceAtLeast(0); val y1 = max(p[1], max(p[4], p[7])).toInt().coerceAtMost(h - 1)
        for (y in y0..y1) for (x in x0..x1) {
            val fx = x + 0.5f; val fy = y + 0.5f
            val a = ((p[3] - fx) * (p[7] - fy) - (p[4] - fy) * (p[6] - fx)) / area
            val b = ((p[6] - fx) * (p[1] - fy) - (p[7] - fy) * (p[0] - fx)) / area
            val d = 1f - a - b
            if (a < 0f || b < 0f || d < 0f) continue
            val z = a * p[2] + b * p[5] + d * p[8]
            val at = y * w + x
            if (z >= near[at]) continue
            near[at] = z
            fun part(q: Int) = (min(1f, a * c[q] + b * c[3 + q] + d * c[6 + q]) * 255).toInt()
            dots[at] = (255 shl 24) or (part(0) shl 16) or (part(1) shl 8) or part(2)
        }
    }
}
