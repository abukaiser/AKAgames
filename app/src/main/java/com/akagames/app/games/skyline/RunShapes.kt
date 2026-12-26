package com.akagames.app.games.skyline

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/** What a surface is made of. [Lamp] shines only at night. */
internal enum class Stuff { Matte, Gloss, Metal, Gold, Glow, Lamp }

/**
 * A model: corners of x, y, z (x right, y ahead, z up), normal and colour (0..1, sRGB), and triangles
 * into them, sorted by what they are made of. Both the 3D and the light drawing use the same ones.
 */
internal class Shape(val v: FloatArray, val ix: IntArray, val parts: List<Part>) {
    class Part(val stuff: Stuff, val from: Int, val count: Int)

    val corners get() = v.size / STRIDE
    val low = FloatArray(3) { a -> (0 until corners).minOf { v[it * STRIDE + a] } }
    val high = FloatArray(3) { a -> (0 until corners).maxOf { v[it * STRIDE + a] } }
    /** A ball round the origin that holds it all. */
    val reach = (0 until corners).maxOf { i -> sqrt(v[i * STRIDE].pow(2) + v[i * STRIDE + 1].pow(2) + v[i * STRIDE + 2].pow(2)) }

    companion object {
        const val STRIDE = 9
    }
}

/** Builds a [Shape] from boxes and smooth lofted bodies. */
internal class Sculptor {
    private var v = FloatArray(1024)
    private var nv = 0
    private val tris = Stuff.entries.associateWith { ArrayList<Int>() }
    private var stuff = Stuff.Matte
    private var r = 1f
    private var g = 1f
    private var b = 1f

    /** The colour (0xRRGGBB) and stuff of what comes next. */
    fun paint(rgb: Int, stuff: Stuff = Stuff.Matte) {
        r = (rgb shr 16 and 255) / 255f; g = (rgb shr 8 and 255) / 255f; b = (rgb and 255) / 255f
        this.stuff = stuff
    }

    private fun corner(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float): Int {
        if ((nv + 1) * Shape.STRIDE > v.size) v = v.copyOf(v.size * 2)
        val o = nv * Shape.STRIDE
        v[o] = x; v[o + 1] = y; v[o + 2] = z; v[o + 3] = nx; v[o + 4] = ny; v[o + 5] = nz
        v[o + 6] = r; v[o + 7] = g; v[o + 8] = b
        return nv++
    }

    private fun tri(a: Int, b: Int, c: Int) = tris.getValue(stuff).run { add(a); add(b); add(c) }

    /** A flat face, its corners anticlockwise from outside: twelve numbers. */
    fun face(vararg p: Float) {
        val ax = p[3] - p[0]; val ay = p[4] - p[1]; val az = p[5] - p[2]
        // A triangle comes with its first corner again.
        val far = if (p[9] == p[0] && p[10] == p[1] && p[11] == p[2]) 6 else 9
        val bx = p[far] - p[0]; val by = p[far + 1] - p[1]; val bz = p[far + 2] - p[2]
        var nx = ay * bz - az * by; var ny = az * bx - ax * bz; var nz = ax * by - ay * bx
        val l = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-6f)
        nx /= l; ny /= l; nz /= l
        val c = IntArray(if (far == 6) 3 else 4) { corner(p[it * 3], p[it * 3 + 1], p[it * 3 + 2], nx, ny, nz) }
        tri(c[0], c[1], c[2]); if (far == 9) tri(c[0], c[2], c[3])
    }

    /** A thin sheet, seen from both sides: corners of x, y, z in order round it. Its two sides are a hair apart, so that the near one always wins. */
    fun sheet(vararg p: Float) {
        val n = p.size / 3
        fun one(a: Int, b: Int, c: Int, up: Float) = face(p[a * 3], p[a * 3 + 1], p[a * 3 + 2] + up, p[b * 3], p[b * 3 + 1], p[b * 3 + 2] + up, p[c * 3], p[c * 3 + 1], p[c * 3 + 2] + up, p[a * 3], p[a * 3 + 1], p[a * 3 + 2] + up)
        // Which way round is up?
        var area = 0f
        for (k in 0 until n) { val m = (k + 1) % n; area += p[k * 3] * p[m * 3 + 1] - p[m * 3] * p[k * 3 + 1] }
        val hair = if (area > 0f) 0.006f else -0.006f
        for (k in 1 until n - 1) { one(0, k, k + 1, hair); one(0, k + 1, k, -hair) }
    }

    /** A box between two corners; [bottom] only when it can be seen. */
    fun box(x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float, bottom: Boolean = false, ends: Boolean = true) {
        if (ends) {
            face(x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1)
            face(x1, y1, z0, x0, y1, z0, x0, y1, z1, x1, y1, z1)
        }
        face(x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1)
        face(x0, y1, z0, x0, y0, z0, x0, y0, z1, x0, y1, z1)
        face(x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1)
        if (bottom) face(x0, y1, z0, x1, y1, z0, x1, y0, z0, x0, y0, z0)
    }

    /**
     * A smooth body round the upright line, through [rings] of (height, half width, half depth, middle x,
     * middle y), lowest first. [square] of 2 is round; more is boxier. With [axis] 1 it lies along y instead
     * of standing along z, and with 0 along x.
     */
    fun loft(rings: List<FloatArray>, segs: Int = 12, square: Float = 2f, axis: Int = 2) {
        val n = rings.size
        val p = Array(n) { i ->
            val k = rings[i]
            Array(segs) { j ->
                val a = 2 * PI.toFloat() * j / segs
                val c = cos(a); val s = sin(a)
                val u = (k.getOrElse(3) { 0f }) + k[1] * sign(c) * abs(c).pow(2 / square)
                val w = (k.getOrElse(4) { 0f }) + k[2] * sign(s) * abs(s).pow(2 / square)
                floatArrayOf(u, w, k[0])
            }
        }
        // The same turn for all three, so the outside stays outside.
        fun turn(q: FloatArray) = when (axis) { 0 -> floatArrayOf(q[2], q[0], q[1]); 1 -> floatArrayOf(q[1], q[2], q[0]); else -> q }
        val at = Array(n) { i ->
            IntArray(segs) { j ->
                val e = p[i][(j + 1) % segs]; val w = p[i][(j + segs - 1) % segs]
                val up = p[minOf(i + 1, n - 1)][j]; val down = p[maxOf(i - 1, 0)][j]
                val ax = e[0] - w[0]; val ay = e[1] - w[1]; val az = e[2] - w[2]
                val bx = up[0] - down[0]; val by = up[1] - down[1]; val bz = up[2] - down[2]
                var nx = ay * bz - az * by; var ny = az * bx - ax * bz; var nz = ax * by - ay * bx
                var l = sqrt(nx * nx + ny * ny + nz * nz)
                if (l < 1e-7f) { nx = 0f; ny = 0f; nz = if (i * 2 < n) -1f else 1f; l = 1f }
                val q = turn(p[i][j]); val m = turn(floatArrayOf(nx / l, ny / l, nz / l))
                corner(q[0], q[1], q[2], m[0], m[1], m[2])
            }
        }
        for (i in 0 until n - 1) for (j in 0 until segs) {
            val k = (j + 1) % segs
            tri(at[i][j], at[i][k], at[i + 1][k]); tri(at[i][j], at[i + 1][k], at[i + 1][j])
        }
    }

    /** An egg of half sizes [rx], [ry], [rz] round a middle; [from]..[to] (-1..1) keeps only part of its height. */
    fun ball(x: Float, y: Float, z: Float, rx: Float, ry: Float = rx, rz: Float = rx, segs: Int = 12, rings: Int = 7, square: Float = 2f, from: Float = -1f, to: Float = 1f) {
        val a0 = kotlin.math.asin(from); val a1 = kotlin.math.asin(to)
        loft(List(rings) { i ->
            val a = a0 + (a1 - a0) * i / (rings - 1)
            val c = cos(a).coerceAtLeast(0.02f)
            floatArrayOf(z + sin(a) * rz, rx * c, ry * c, x, y)
        }, segs, square)
    }

    /** A limb hanging from the origin down to -[length], from [top] to [bottom] thick, with round ends. */
    fun limb(length: Float, top: Float, bottom: Float, segs: Int = 9) = loft(
        listOf(
            floatArrayOf(-length - bottom * 0.75f, bottom * 0.3f, bottom * 0.3f), floatArrayOf(-length - bottom * 0.3f, bottom * 0.85f, bottom * 0.85f),
            floatArrayOf(-length + bottom * 0.3f, bottom, bottom), floatArrayOf(-top * 0.3f, top, top),
            floatArrayOf(top * 0.35f, top * 0.85f, top * 0.85f), floatArrayOf(top * 0.75f, top * 0.3f, top * 0.3f),
        ), segs,
    )

    fun done(): Shape {
        val parts = ArrayList<Shape.Part>()
        val all = ArrayList<Int>()
        for ((s, t) in tris) if (t.isNotEmpty()) { parts += Shape.Part(s, all.size, t.size); all += t }
        return Shape(v.copyOf(nv * Shape.STRIDE), all.toIntArray(), parts)
    }
}

internal fun sculpt(make: Sculptor.() -> Unit) = Sculptor().apply(make).done()

/** The things on and round the roofs. The roofs' tops are at height 0. */
internal enum class Thing(val casts: Boolean = true, make: Sculptor.() -> Unit) {
    Vent(make = {
        paint(0xB9C4CE); box(-0.85f, 0f, 0f, 0.85f, 0.9f, 0.62f)
        paint(0xF2B632); box(-0.92f, -0.05f, 0.62f, 0.92f, 0.95f, 0.8f)
        paint(0x4A5663); for (k in 0..3) box(-0.7f, -0.03f, 0.12f + k * 0.12f, 0.7f, 0f, 0.18f + k * 0.12f)
    }),
    Pipes(make = {
        paint(0xE4572E, Stuff.Gloss)
        loft(listOf(floatArrayOf(-1.02f, 0.2f, 0.2f, 0.3f, 0.3f), floatArrayOf(1.02f, 0.2f, 0.2f, 0.3f, 0.3f)), 10, axis = 0)
        loft(listOf(floatArrayOf(-1.02f, 0.2f, 0.2f, 0.8f, 0.42f), floatArrayOf(1.02f, 0.2f, 0.2f, 0.8f, 0.42f)), 10, axis = 0)
        paint(0xF4F1EA); for (x in listOf(-0.8f, 0.6f)) box(x, 0.02f, 0f, x + 0.2f, 1.1f, 0.7f)
    }),
    Washing(make = {
        paint(0x54606E); box(-1.04f, 0f, 0f, -0.94f, 0.1f, 2.5f); box(0.94f, 0f, 0f, 1.04f, 0.1f, 2.5f)
        paint(0xE9EEF3); box(-1f, 0.03f, 2.36f, 1f, 0.07f, 2.4f, bottom = true)
        for ((k, c) in listOf(0xEF476F, 0xFFD166, 0x118AB2).withIndex()) {
            val x = -0.88f + k * 0.61f
            paint(c); box(x, 0.02f, 1.18f + k % 2 * 0.1f, x + 0.54f, 0.08f, 2.38f, bottom = true)
        }
    }),
    Drone(make = {
        paint(0x2F3A4A, Stuff.Gloss); ball(0f, 0.45f, 1.6f, 0.42f, 0.45f, 0.3f, square = 3f)
        paint(0xFF4D5A, Stuff.Gloss); ball(0f, 0.04f, 1.55f, 0.13f, 0.08f, 0.1f, 8, 5)
        paint(0xF2B632, Stuff.Gloss); for (x in listOf(-1, 1)) box(minOf(x * 0.3f, x * 0.78f), 0.4f, 1.66f, maxOf(x * 0.3f, x * 0.78f), 0.5f, 1.74f, bottom = true)
        paint(0xC7D2DD); for (x in listOf(-0.72f, 0.72f)) loft(listOf(floatArrayOf(1.78f, 0.34f, 0.34f, x, 0.45f), floatArrayOf(1.82f, 0.3f, 0.3f, x, 0.45f), floatArrayOf(1.83f, 0.02f, 0.02f, x, 0.45f)), 10)
    }),
    Tank(make = {
        paint(0x5B4636); for (x in listOf(-0.75f, 0.63f)) for (y in listOf(0.35f, 1.9f)) box(x, y, 0f, x + 0.12f, y + 0.12f, 0.8f)
        paint(0x3E7CB1, Stuff.Gloss)
        loft(listOf(floatArrayOf(0.7f, 0.98f, 1.1f, 0f, 1.2f), floatArrayOf(2.6f, 0.98f, 1.1f, 0f, 1.2f)), 16)
        paint(0xF4F1EA); for (z in listOf(1.05f, 2.05f)) loft(listOf(floatArrayOf(z, 1.01f, 1.13f, 0f, 1.2f), floatArrayOf(z + 0.16f, 1.01f, 1.13f, 0f, 1.2f)), 16)
        paint(0x2C5F8A); loft(listOf(floatArrayOf(2.6f, 1.03f, 1.15f, 0f, 1.2f), floatArrayOf(3.15f, 0.12f, 0.14f, 0f, 1.2f), floatArrayOf(3.2f, 0.02f, 0.02f, 0f, 1.2f)), 16)
        paint(0x4A3A2D); box(-1f, 0.1f, 0.6f, 1f, 2.3f, 0.72f, bottom = true)
    }),
    Stairs(make = {
        paint(0xD9704A); box(-1f, 0f, 0f, 1f, 7f, 2.7f)
        paint(0xF4F1EA); box(-1.1f, -0.1f, 2.7f, 1.1f, 7.1f, 3f, bottom = true)
        paint(0x3B4A5C); box(-0.55f, -0.04f, 0f, 0.55f, 0f, 2.1f)
        paint(0xFFD166, Stuff.Lamp); box(-0.35f, -0.06f, 1.3f, 0.35f, -0.04f, 1.8f)
        paint(0xB9563A); for (y in listOf(1.2f, 3.2f, 5.2f)) { box(-1.03f, y, 0.9f, -1f, y + 1f, 1.9f); box(1f, y, 0.9f, 1.03f, y + 1f, 1.9f) }
    }),
    Coin(casts = false, make = {
        paint(0xFFC21A, Stuff.Gold)
        loft(listOf(floatArrayOf(-0.05f, 0.02f, 0.02f), floatArrayOf(-0.05f, 0.24f, 0.24f), floatArrayOf(-0.03f, 0.3f, 0.3f), floatArrayOf(0.03f, 0.3f, 0.3f), floatArrayOf(0.05f, 0.24f, 0.24f), floatArrayOf(0.05f, 0.02f, 0.02f)), 14, axis = 1)
        paint(0xFFF0B0, Stuff.Gold); box(-0.05f, -0.062f, -0.14f, 0.05f, 0.062f, 0.14f, bottom = true)
    }),
    /** A coin far off, where its finer edge can't be seen: most of those in sight are. */
    CoinFar(casts = false, make = {
        paint(0xFFC21A, Stuff.Gold)
        loft(listOf(floatArrayOf(-0.04f, 0.02f, 0.02f), floatArrayOf(-0.04f, 0.29f, 0.29f), floatArrayOf(0.04f, 0.29f, 0.29f), floatArrayOf(0.04f, 0.02f, 0.02f)), 9, axis = 1)
    }),
    Magnet(casts = false, make = {
        paint(0xF0364B, Stuff.Gloss)
        // A horseshoe from short pieces.
        for (k in 0 until 7) {
            val a = PI.toFloat() * k / 6
            ball(cos(a) * 0.27f, 0f, 0.05f + sin(a) * 0.27f, 0.13f, 0.12f, 0.13f, 8, 5)
        }
        for (x in listOf(-0.27f, 0.27f)) loft(listOf(floatArrayOf(-0.2f, 0.12f, 0.12f, x), floatArrayOf(0.06f, 0.12f, 0.12f, x)), 8)
        paint(0xF2F5F8, Stuff.Gloss); for (x in listOf(-0.27f, 0.27f)) loft(listOf(floatArrayOf(-0.36f, 0.02f, 0.02f, x), floatArrayOf(-0.36f, 0.12f, 0.12f, x), floatArrayOf(-0.2f, 0.12f, 0.12f, x)), 8)
    }),
    Star(casts = false, make = {
        paint(0x2FD0C2, Stuff.Gloss)
        val p = List(10) { k -> val a = PI.toFloat() * (0.5f + k / 5f); val q = if (k % 2 == 0) 0.42f else 0.19f; cos(a) * q to sin(a) * q }
        for (k in p.indices) {
            val (ax, az) = p[k]; val (bx, bz) = p[(k + 1) % 10]
            face(0f, -0.14f, 0f, ax, 0f, az, bx, 0f, bz, bx, 0f, bz)
            face(0f, 0.14f, 0f, bx, 0f, bz, ax, 0f, az, ax, 0f, az)
        }
    }),
    Shield(casts = false, make = {
        paint(0x3D8BFF, Stuff.Gloss)
        loft(listOf(floatArrayOf(-0.42f, 0.03f, 0.05f), floatArrayOf(-0.2f, 0.25f, 0.09f), floatArrayOf(0.1f, 0.33f, 0.1f), floatArrayOf(0.34f, 0.33f, 0.08f), floatArrayOf(0.38f, 0.02f, 0.02f)), 12)
        paint(0xF4F8FF, Stuff.Gloss); box(-0.05f, -0.115f, -0.18f, 0.05f, 0.115f, 0.26f); box(-0.18f, -0.115f, 0.04f, 0.18f, 0.115f, 0.14f)
    }),
    /** A ring of light that power-ups float in. */
    Halo(casts = false, make = {
        paint(0xFFE39A, Stuff.Gold)
        for (k in 0 until 14) { val a = 2 * PI.toFloat() * k / 14; ball(cos(a) * 0.62f, 0f, sin(a) * 0.62f, 0.05f, segs = 5, rings = 4) }
    }),
    /** Two small white wings: the power-up that lets you fly. */
    Wings(casts = false, make = {
        paint(0xFFD23F, Stuff.Gloss); ball(0f, 0f, 0f, 0.15f, segs = 9, rings = 6)
        for (d in listOf(-1f, 1f)) {
            paint(0xFFFFFF); sheet(d * 0.12f, -0.03f, -0.12f, d * 0.3f, -0.03f, -0.22f, d * 0.56f, -0.03f, 0.1f, d * 0.6f, -0.03f, 0.38f, d * 0.3f, -0.03f, 0.24f, d * 0.12f, -0.03f, 0.1f)
        }
    }),
    WingLeft(casts = false, make = { angelWing(-1f) }),
    WingRight(casts = false, make = { angelWing(1f) }),
    /** It lies along the run and rolls across it, turning round its own middle. */
    Barrel(make = {
        paint(0xE23B3B, Stuff.Gloss)
        loft(listOf(floatArrayOf(0f, 0.02f, 0.02f), floatArrayOf(0f, 0.34f, 0.34f), floatArrayOf(0.45f, 0.4f, 0.4f), floatArrayOf(0.9f, 0.34f, 0.34f), floatArrayOf(0.9f, 0.02f, 0.02f)), 14, axis = 1)
        paint(0xFFF4E0); for (y in listOf(0.14f, 0.64f)) loft(listOf(floatArrayOf(y, 0.4f, 0.4f), floatArrayOf(y + 0.12f, 0.4f, 0.4f)), 14, axis = 1)
        box(-0.27f, -0.02f, -0.06f, 0.27f, 0f, 0.06f, bottom = true); box(-0.06f, -0.02f, -0.27f, 0.06f, 0f, 0.27f, bottom = true)
    }),

    // Birds: each a body, and wings that are turned at the shoulder. They face ahead.
    Gull(casts = false, make = { bird(0xFFFFFF, 0xFFFFFF, 0xF5A623, 0xD5DEE6) }),
    GullLeft(casts = false, make = { wing(-1f, 0xF4F8FB, 0x59636F) }),
    GullRight(casts = false, make = { wing(1f, 0xF4F8FB, 0x59636F) }),
    Dove(casts = false, make = { bird(0x8C99AB, 0x5F6E8C, 0xE8B0A0, 0x5A6678) }),
    DoveLeft(casts = false, make = { wing(-1f, 0xAEBAC9, 0x5A6678) }),
    DoveRight(casts = false, make = { wing(1f, 0xAEBAC9, 0x5A6678) }),
    /** A pigeon sitting. */
    Pigeon(casts = false, make = {
        paint(0x8C99AB); ball(0f, 0f, 0.13f, 0.09f, 0.16f, 0.1f, 8, 6)
        paint(0x5A6678); box(-0.045f, -0.3f, 0.09f, 0.045f, -0.1f, 0.13f, bottom = true)
        paint(0x5F6E8C); ball(0f, 0.12f, 0.27f, 0.06f, segs = 7, rings = 5)
        paint(0xE8B0A0); box(-0.015f, 0.17f, 0.25f, 0.015f, 0.22f, 0.275f, bottom = true)
        paint(0xD9604F); for (x in listOf(-0.05f, 0.03f)) box(x, 0f, 0f, x + 0.02f, 0.03f, 0.05f)
    }),
    Eagle(casts = false, make = { bird(0x7B4522, 0xFFF6E3, 0xFFB01F, 0xFFF6E3) }),
    EagleLeft(casts = false, make = { wing(-1f, 0xE08A35, 0x5A2F14, 2.1f) }),
    EagleRight(casts = false, make = { wing(1f, 0xE08A35, 0x5A2F14, 2.1f) }),
    Bat(casts = false, make = {
        paint(0x9A78DC); ball(0f, 0f, 0f, 0.1f, 0.17f, 0.1f, 8, 6); ball(0f, 0.17f, 0.05f, 0.095f, segs = 8, rings = 6)
        for (d in listOf(-1f, 1f)) { paint(0xA383DA); sheet(d * 0.02f, 0.17f, 0.12f, d * 0.09f, 0.17f, 0.11f, d * 0.08f, 0.17f, 0.25f) }
        paint(0xFFE45C, Stuff.Glow); for (x in listOf(-0.04f, 0.04f)) ball(x, 0.255f, 0.07f, 0.03f, segs = 6, rings = 4)
    }),
    BatLeft(casts = false, make = { batWing(-1f) }),
    BatRight(casts = false, make = { batWing(1f) }),

    BalloonRed(casts = false, make = { balloon(0xE8453C, 0xFFF1D6, 0xF7B733) }),
    BalloonTeal(casts = false, make = { balloon(0x17A398, 0xFFE08A, 0x6B4FBB) }),
    Airship(casts = false, make = {
        paint(0xF2F4F8, Stuff.Gloss)
        loft(listOf(floatArrayOf(-7f, 0.1f, 0.1f), floatArrayOf(-6f, 0.95f, 0.95f), floatArrayOf(-3f, 1.9f, 1.9f), floatArrayOf(0.5f, 2.15f, 2.15f), floatArrayOf(4f, 1.75f, 1.75f), floatArrayOf(6.2f, 0.85f, 0.85f), floatArrayOf(6.9f, 0.08f, 0.08f)), 16, axis = 1)
        paint(0xE8453C, Stuff.Gloss); loft(listOf(floatArrayOf(-1.2f, 2.1f, 2.1f), floatArrayOf(-0.4f, 2.17f, 2.17f), floatArrayOf(1.4f, 2.16f, 2.16f), floatArrayOf(2.2f, 2.05f, 2.05f)), 16, axis = 1)
        paint(0xE8453C); box(-0.08f, -7.4f, 0f, 0.08f, -5.2f, 2f); box(-0.08f, -7.4f, -2f, 0.08f, -5.2f, 0f, bottom = true)
        box(-2f, -7.4f, -0.08f, 2f, -5.2f, 0.08f, bottom = true)
        paint(0x34405A); box(-0.55f, -1.4f, -2.9f, 0.55f, 1.8f, -2f, bottom = true)
        paint(0xFFE0A0, Stuff.Lamp); for (k in 0..3) box(-0.58f, -1.1f + k * 0.7f, -2.6f, 0.58f, -0.65f + k * 0.7f, -2.25f)
    }),
    Spark(casts = false, make = { paint(0xFFD24A, Stuff.Gold); ball(0f, 0f, 0f, 0.045f, segs = 5, rings = 4) }),
    ShieldOrb(casts = false, make = { paint(0x5CB0FF, Stuff.Gloss); ball(0f, 0f, 0f, 0.09f, segs = 6, rings = 5) }),

    // Ten metres of roof in each style, and the end walls of a building.
    RoofA(casts = false, make = { roof(0xC9A27C, 0xB98F69, 0xF4E3CF, 0xA8694A) }),
    RoofB(casts = false, make = { roof(0x8FA3B0, 0x8195A3, 0xE8EEF2, 0x5C7488) }),
    RoofC(casts = false, make = { roof(0xB7BE8E, 0xA8B07E, 0xF3F0DC, 0x7F8A58) }),
    RoofD(casts = false, make = { roof(0xCF9AA0, 0xC28B92, 0xFBE9E7, 0x9A5A68) }),
    Edge(casts = false, make = {
        paint(0xF4C542); box(-3.3f, 0f, 0.002f, 3.3f, 0.35f, 0.02f, ends = false)
        // The low walls end in posts.
        paint(0xF3ECE2); for (x in listOf(-WIDTH, 3.25f)) box(x - 0.03f, -0.05f, -0.05f, x + 0.88f, 0.4f, 0.4f)
        // Darker the deeper it goes, so that a gap looks like one.
        for ((k, c) in listOf(0x56616F, 0x414B5A, 0x313A48, 0x242C39).withIndex()) {
            val z = -DEPTHS[k]; val low = -DEPTHS[k + 1]
            paint(c); face(-WIDTH, 0f, low, WIDTH, 0f, low, WIDTH, 0f, z, -WIDTH, 0f, z)
        }
        for (z in 1..7) { paint(if (z % 3 == 1) 0xD9B06A else 0x6F8CA3, if (z % 3 == 1) Stuff.Lamp else Stuff.Matte); for (x in -2..2) face(x * 1.6f - 0.45f, -0.02f, -z * 3f - 0.6f, x * 1.6f + 0.45f, -0.02f, -z * 3f - 0.6f, x * 1.6f + 0.45f, -0.02f, -z * 3f + 0.7f, x * 1.6f - 0.45f, -0.02f, -z * 3f + 0.7f) }
    }),
    BackEdge(casts = false, make = {
        // Warning stripes where the roof ends.
        for (k in 0 until 12) { paint(if (k % 2 == 0) 0xF4C542 else 0x2B303A); val x = -WIDTH + k * WIDTH / 6; box(x, -0.6f, 0.002f, x + WIDTH / 6, 0f, 0.03f, ends = false) }
    }),
    Chimney(make = { paint(0xA65A41); box(-0.35f, -0.35f, 0f, 0.35f, 0.35f, 1.3f); paint(0xEDE3D4); box(-0.42f, -0.42f, 1.3f, 0.42f, 0.42f, 1.45f, bottom = true) }),
    Plant(make = {
        paint(0xC4683F); loft(listOf(floatArrayOf(0f, 0.26f, 0.26f), floatArrayOf(0.5f, 0.36f, 0.36f), floatArrayOf(0.5f, 0.02f, 0.02f)), 9)
        paint(0x4CA64F); ball(0f, 0f, 0.85f, 0.46f, 0.46f, 0.42f, 9, 6); paint(0x67C05A); ball(0.18f, -0.12f, 1.12f, 0.28f, segs = 8, rings = 5)
    }),
    Dish(make = {
        paint(0x8A96A3); box(-0.05f, -0.05f, 0f, 0.05f, 0.05f, 0.9f)
        paint(0xEEF2F5); loft(listOf(floatArrayOf(-0.12f, 0.02f, 0.02f, 1.1f), floatArrayOf(-0.12f, 0.2f, 0.2f, 1.1f), floatArrayOf(0.02f, 0.5f, 0.5f, 1.1f), floatArrayOf(-0.04f, 0.3f, 0.3f, 1.1f), floatArrayOf(-0.08f, 0.02f, 0.02f, 1.1f)), 12, axis = 1)
    }),
    TowerA(casts = false, make = { tower(0xE8B27D, 0xF7E7D0, 5f, 7f, 38f, 0) }),
    TowerB(casts = false, make = { tower(0x6FA3C7, 0xE6F0F6, 6f, 6f, 50f, 1) }),
    TowerC(casts = false, make = { tower(0xD98282, 0xFBE3DE, 5f, 8f, 33f, 2) }),
    TowerD(casts = false, make = { tower(0x8E88C2, 0xEDEBFA, 6.5f, 6f, 58f, 3) }),
    TowerE(casts = false, make = { tower(0x7DB08F, 0xEEF7EC, 5.5f, 7f, 43f, 4) }),
    Street(casts = false, make = { paint(0x4C5866); face(-400f, -60f, 0f, 400f, -60f, 0f, 400f, 700f, 0f, -400f, 700f, 0f) }),
    /** The runner's shadow, for the light drawing. */
    Shade(casts = false, make = { paint(0x2A2F3A); loft(listOf(floatArrayOf(0.01f, 0.36f, 0.3f), floatArrayOf(0.015f, 0.001f, 0.001f)), 16) }),
    /** What the character stands on in the menu. */
    Stand(casts = false, make = {
        paint(0x2B2F5B, Stuff.Gloss); loft(listOf(floatArrayOf(-0.3f, 1.15f, 1.15f), floatArrayOf(-0.04f, 1.05f, 1.05f), floatArrayOf(0f, 1f, 1f), floatArrayOf(0f, 0.02f, 0.02f)), 32)
        paint(0xFFB52E, Stuff.Gold); loft(listOf(floatArrayOf(-0.1f, 1.1f, 1.1f), floatArrayOf(-0.07f, 1.09f, 1.09f)), 32)
    }),
    ;

    val shape: Shape by lazy { sculpt(make) }

    companion object {
        /** Half the width of a roof, and how far down its walls go. */
        const val WIDTH = 4.1f
        const val DEEP = 26f
        private val DEPTHS = floatArrayOf(0f, 1.2f, 3f, 6f, DEEP)

        val roofs = listOf(RoofA, RoofB, RoofC, RoofD)
        val towers = listOf(TowerA, TowerB, TowerC, TowerD, TowerE)
        val decor = listOf(Chimney, Plant, Dish)

        private fun Sculptor.bird(body: Int, head: Int, beak: Int, tail: Int) {
            paint(body); loft(listOf(floatArrayOf(-0.27f, 0.02f, 0.02f), floatArrayOf(-0.16f, 0.07f, 0.06f), floatArrayOf(0.02f, 0.1f, 0.09f), floatArrayOf(0.16f, 0.07f, 0.075f), floatArrayOf(0.22f, 0.03f, 0.03f)), 8, axis = 1)
            paint(head); ball(0f, 0.23f, 0.04f, 0.066f, 0.08f, 0.064f, 8, 6)
            paint(beak); loft(listOf(floatArrayOf(0.29f, 0.024f, 0.022f, 0f, 0.035f), floatArrayOf(0.38f, 0.004f, 0.004f, 0f, 0.015f)), 5, axis = 1)
            paint(tail); sheet(-0.04f, -0.2f, 0f, 0.04f, -0.2f, 0f, 0.12f, -0.45f, 0.01f, -0.12f, -0.45f, 0.01f)
        }

        /** A wing to the side [d], bent at the wrist, in [colour] with darker [tips]; [deep] makes it broader from front to back. */
        private fun Sculptor.wing(d: Float, colour: Int, tips: Int, deep: Float = 1f) {
            val y = { k: Float -> k * deep }
            paint(colour); sheet(0f, y(-0.1f), 0f, d * 0.36f, y(-0.13f), 0.05f, d * 0.36f, y(0.12f), 0.05f, 0f, y(0.1f), 0f)
            sheet(d * 0.36f, y(-0.13f), 0.05f, d * 0.6f, y(-0.14f), 0.03f, d * 0.6f, y(0.07f), 0.03f, d * 0.36f, y(0.12f), 0.05f)
            paint(tips); sheet(d * 0.6f, y(-0.14f), 0.03f, d * 0.88f, y(-0.17f), -0.02f, d * 0.6f, y(0.07f), 0.03f)
        }

        private fun Sculptor.batWing(d: Float) {
            paint(0xCDB4F6); sheet(0f, 0.16f, 0f, 0f, -0.2f, 0f, d * 0.22f, -0.1f, 0.03f, d * 0.4f, 0.3f, 0.06f)
            paint(0xB294EA); sheet(d * 0.4f, 0.3f, 0.06f, d * 0.22f, -0.1f, 0.03f, d * 0.34f, -0.34f, 0.02f, d * 0.5f, -0.1f, 0.03f)
            paint(0x9A7BDA); sheet(d * 0.4f, 0.3f, 0.06f, d * 0.5f, -0.1f, 0.03f, d * 0.74f, -0.26f, -0.03f)
        }

        /** The wings you fly with: three rows of feathers. */
        private fun Sculptor.angelWing(d: Float) {
            for ((k, c) in listOf(0xFFFFFF, 0xEAF4FF, 0xFFE39A).withIndex()) {
                paint(c, if (k == 2) Stuff.Gold else Stuff.Matte)
                val o = -0.02f * k
                val q = 1f - k * 0.2f
                sheet(d * 0.06f, o, 0f, d * 0.5f, o, -0.34f * q, d * 0.95f * q, o, -0.28f * q, d * 1.3f * q, o, 0.12f * q, d * 0.8f * q, o, 0.3f * q, d * 0.3f, o, 0.2f * q)
            }
        }

        private fun Sculptor.balloon(colour: Int, band: Int, trim: Int) {
            paint(colour)
            loft(listOf(floatArrayOf(0.2f, 0.45f, 0.45f), floatArrayOf(1.4f, 1.4f, 1.4f), floatArrayOf(2.7f, 2.2f, 2.2f)), 14)
            loft(listOf(floatArrayOf(4f, 2.35f, 2.35f), floatArrayOf(5.1f, 1.75f, 1.75f), floatArrayOf(5.8f, 0.8f, 0.8f), floatArrayOf(5.98f, 0.05f, 0.05f)), 14)
            paint(band); loft(listOf(floatArrayOf(2.7f, 2.2f, 2.2f), floatArrayOf(3.35f, 2.42f, 2.42f), floatArrayOf(4f, 2.35f, 2.35f)), 14)
            paint(trim); loft(listOf(floatArrayOf(0f, 0.5f, 0.5f), floatArrayOf(0.22f, 0.47f, 0.47f)), 14)
            paint(0x8A5A33); box(-0.4f, -0.4f, -1.7f, 0.4f, 0.4f, -1.05f, bottom = true)
            paint(0x5B4636); for (x in listOf(-0.38f, 0.34f)) for (y in listOf(-0.38f, 0.34f)) box(x, y, -1.05f, x + 0.04f, y + 0.04f, 0.02f)
            paint(0xFFC04A, Stuff.Lamp); ball(0f, 0f, -0.3f, 0.14f, 0.14f, 0.24f, 6, 5)
        }

        private fun Sculptor.roof(floor: Int, slab: Int, rim: Int, wall: Int) {
            val w = WIDTH
            // Slabs in two shades, so that the ground is seen to move.
            for (k in 0 until 4) for (l in 0 until 3) {
                paint(if ((k + l) % 2 == 0) floor else slab)
                val x0 = -3.3f + l * 2.2f
                face(x0, k * 2.5f, 0f, x0 + 2.2f, k * 2.5f, 0f, x0 + 2.2f, k * 2.5f + 2.5f, 0f, x0, k * 2.5f + 2.5f, 0f)
            }
            paint(rim)
            box(-w, 0f, 0f, -3.3f, 10f, 0.32f, ends = false); box(3.3f, 0f, 0f, w, 10f, 0.32f, ends = false)
            paint(wall)
            face(-w, 10f, -DEEP, -w, 0f, -DEEP, -w, 0f, 0f, -w, 10f, 0f); face(w, 0f, -DEEP, w, 10f, -DEEP, w, 10f, 0f, w, 0f, 0f)
        }

        /** A building beside the roofs, from [half] either side of its middle, in bands of windows, some lit at night. */
        private fun Sculptor.tower(wall: Int, trim: Int, half: Float, deep: Float, height: Float, seed: Int) {
            paint(wall); box(-half, -deep, 0f, half, deep, height)
            paint(trim); box(-half - 0.25f, -deep - 0.25f, height, half + 0.25f, deep + 0.25f, height + 0.8f)
            val rnd = kotlin.random.Random(seed)
            val step = 3.4f
            var z = height - 2.9f
            while (z > height - 30f && z > 2f) {
                for (side in 0..2) {
                    val run = if (side == 0) half else deep
                    val n = (run * 2 / 2.4f).toInt()
                    for (k in 0 until n) {
                        val a = -run + (k + 0.5f) * run * 2 / n
                        val lit = rnd.nextFloat() < 0.42f
                        paint(if (lit) 0xFFE0A0 else 0x5E86A6, if (lit) Stuff.Lamp else Stuff.Gloss)
                        val o = 0.04f
                        when (side) {
                            0 -> face(a - 0.75f, -deep - o, z, a + 0.75f, -deep - o, z, a + 0.75f, -deep - o, z + 1.8f, a - 0.75f, -deep - o, z + 1.8f)
                            1 -> face(half + o, a - 0.75f, z, half + o, a + 0.75f, z, half + o, a + 0.75f, z + 1.8f, half + o, a - 0.75f, z + 1.8f)
                            else -> face(-half - o, a + 0.75f, z, -half - o, a - 0.75f, z, -half - o, a - 0.75f, z + 1.8f, -half - o, a + 0.75f, z + 1.8f)
                        }
                    }
                }
                z -= step
            }
        }
    }
}
