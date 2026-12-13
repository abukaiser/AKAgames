package com.akagames.app.games.moto

import com.akagames.app.games.racer.city.CarMat
import com.akagames.app.games.racer.city.CarMesh
import com.akagames.app.games.racer.city.MeshBuilder
import com.akagames.app.games.racer.city.WheelSpot
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 3D motorbikes with their riders, built from smooth tubes, in the same frame as the cars: a along
 * the bike (front is +), b across (right is +), z up. PAINT is the bike's colour and ROOF the
 * second colour, which the rider wears.
 */
internal object BikeMeshes {
    private val cache = HashMap<String, CarMesh>()

    fun of(style: BikeStyle, rider: Boolean = true): CarMesh = synchronized(cache) {
        cache.getOrPut("$style:$rider") { build(style, rider) }
    }

    /** One station of a tube: centre at a, b, z, with half sizes across and up. */
    private class St(val a: Float, val b: Float, val z: Float, val rb: Float, val rz: Float)

    private class Kit(val mb: MeshBuilder, val segs: Int) {
        /** A smooth tube through [st], closed at both ends. */
        fun tube(mat: Int, vararg st: St, bias: Float = 0f) {
            val n = segs
            for (i in 0 until st.size - 1) {
                val p = st[i]
                val q = st[i + 1]
                for (k in 0 until n) {
                    val v = FloatArray(32)
                    var o = 0
                    for ((s, kk) in arrayOf(p to k, q to k, q to k + 1, p to k + 1)) {
                        val t = kk * 2 * Math.PI.toFloat() / n
                        val c = cos(t)
                        val sn = sin(t)
                        v[o] = s.a; v[o + 1] = s.b + s.rb * c; v[o + 2] = s.z + s.rz * sn
                        var nb = c / s.rb.coerceAtLeast(0.01f)
                        var nz = sn / s.rz.coerceAtLeast(0.01f)
                        val l = sqrt(nb * nb + nz * nz).coerceAtLeast(1e-6f)
                        nb /= l; nz /= l
                        v[o + 3] = 0f; v[o + 4] = nb; v[o + 5] = nz
                        o += 8
                    }
                    mb.face(v, 4, mat, bias = bias)
                }
            }
            cap(mat, st.first(), -1f, bias)
            cap(mat, st.last(), 1f, bias)
        }

        private fun cap(mat: Int, s: St, dir: Float, bias: Float) {
            if (s.rb < 0.015f && s.rz < 0.015f) return
            val n = segs
            for (k in 0 until n) {
                val t0 = k * 2 * Math.PI.toFloat() / n
                val t1 = (k + 1) * 2 * Math.PI.toFloat() / n
                mb.flatFace(
                    mat, floatArrayOf(dir, 0f, 0f),
                    s.a, s.b, s.z,
                    s.a, s.b + s.rb * cos(t0), s.z + s.rz * sin(t0),
                    s.a, s.b + s.rb * cos(t1), s.z + s.rz * sin(t1),
                    bias = bias,
                )
            }
        }

        /** A round bar from one point to another. */
        fun bar(mat: Int, a0: Float, b0: Float, z0: Float, a1: Float, b1: Float, z1: Float, r: Float, bias: Float = 0f) {
            var ta = a1 - a0; var tb = b1 - b0; var tz = z1 - z0
            val tl = sqrt(ta * ta + tb * tb + tz * tz).coerceAtLeast(1e-5f)
            ta /= tl; tb /= tl; tz /= tl
            // Two directions square to the bar.
            var ua: Float; var ub: Float; var uz: Float
            if (kotlin.math.abs(tz) < 0.9f) { ua = -tb; ub = ta; uz = 0f } else { ua = 0f; ub = -tz; uz = tb }
            val ul = sqrt(ua * ua + ub * ub + uz * uz)
            ua /= ul; ub /= ul; uz /= ul
            val va = tb * uz - tz * ub
            val vb = tz * ua - ta * uz
            val vz = ta * ub - tb * ua
            val n = 6
            for (k in 0 until n) {
                val v = FloatArray(32)
                var o = 0
                for ((end, kk) in arrayOf(0 to k, 1 to k, 1 to k + 1, 0 to k + 1)) {
                    val t = kk * 2 * Math.PI.toFloat() / n
                    val c = cos(t); val sn = sin(t)
                    val na = ua * c + va * sn; val nb = ub * c + vb * sn; val nz = uz * c + vz * sn
                    val ba = if (end == 0) a0 else a1
                    val bb = if (end == 0) b0 else b1
                    val bz = if (end == 0) z0 else z1
                    v[o] = ba + na * r; v[o + 1] = bb + nb * r; v[o + 2] = bz + nz * r
                    v[o + 3] = na; v[o + 4] = nb; v[o + 5] = nz
                    o += 8
                }
                mb.face(v, 4, mat, bias = bias)
            }
        }

        /** The same bar on both sides of the bike. */
        fun pair(mat: Int, a0: Float, b0: Float, z0: Float, a1: Float, b1: Float, z1: Float, r: Float, bias: Float = 0f) {
            bar(mat, a0, -b0, z0, a1, -b1, z1, r, bias)
            bar(mat, a0, b0, z0, a1, b1, z1, r, bias)
        }
    }

    private fun build(style: BikeStyle, rider: Boolean): CarMesh {
        val mb = MeshBuilder()
        val k = Kit(mb, 10)
        val wheels: List<WheelSpot>
        val p = CarMat.PAINT
        when (style) {
            BikeStyle.Sport -> {
                wheels = listOf(WheelSpot(0.7f, 0f, 0.3f, 0.12f, true), WheelSpot(-0.7f, 0f, 0.31f, 0.18f, false))
                mb.box(-0.25f, 0.35f, -0.16f, 0.16f, 0.28f, 0.6f, CarMat.UNDER, fixed = true)
                // Front fairing, from the beak back to the knees.
                k.tube(p, St(1.0f, 0f, 0.8f, 0.05f, 0.05f), St(0.93f, 0f, 0.76f, 0.16f, 0.16f), St(0.78f, 0f, 0.7f, 0.26f, 0.27f), St(0.55f, 0f, 0.65f, 0.3f, 0.3f), St(0.28f, 0f, 0.6f, 0.28f, 0.27f), St(0.12f, 0f, 0.56f, 0.2f, 0.2f))
                k.tube(CarMat.HEAD, St(0.985f, 0f, 0.79f, 0.1f, 0.035f), St(0.955f, 0f, 0.78f, 0.15f, 0.045f), bias = 0.08f)
                k.tube(CarMat.GLASS, St(0.9f, 0f, 0.88f, 0.1f, 0.03f), St(0.76f, 0f, 0.99f, 0.16f, 0.035f), St(0.6f, 0f, 1.06f, 0.14f, 0.03f), bias = 0.05f)
                // Tank, seat and the tail.
                k.tube(p, St(0.44f, 0f, 0.9f, 0.13f, 0.06f), St(0.32f, 0f, 0.97f, 0.2f, 0.12f), St(0.08f, 0f, 0.98f, 0.22f, 0.13f), St(-0.1f, 0f, 0.9f, 0.16f, 0.08f))
                k.tube(CarMat.TRIM, St(-0.06f, 0f, 0.93f, 0.15f, 0.045f), St(-0.46f, 0f, 0.96f, 0.13f, 0.045f), bias = 0.03f)
                k.tube(p, St(-0.32f, 0f, 0.9f, 0.15f, 0.09f), St(-0.62f, 0f, 0.99f, 0.12f, 0.08f), St(-0.86f, 0f, 1.04f, 0.05f, 0.04f))
                k.tube(CarMat.TAIL, St(-0.8f, 0f, 1.0f, 0.07f, 0.03f), St(-0.87f, 0f, 1.03f, 0.04f, 0.02f), bias = 0.06f)
                k.pair(CarMat.RIM, 0.7f, 0.08f, 0.3f, 0.55f, 0.08f, 0.95f, 0.034f)
                k.pair(CarMat.TRIM, 0.55f, 0.08f, 0.93f, 0.5f, 0.31f, 0.92f, 0.022f)
                k.pair(CarMat.TRIM, 0f, 0.11f, 0.45f, -0.7f, 0.11f, 0.31f, 0.035f)
                k.tube(CarMat.RIM, St(-0.2f, 0.2f, 0.36f, 0.05f, 0.05f), St(-0.58f, 0.21f, 0.52f, 0.07f, 0.07f), St(-0.76f, 0.21f, 0.58f, 0.06f, 0.06f))
                if (rider) rider(k, hip = floatArrayOf(-0.3f, 1.02f), shoulder = floatArrayOf(0.2f, 1.3f), knee = floatArrayOf(0.18f, 0.86f), foot = floatArrayOf(-0.18f, 0.45f), grip = floatArrayOf(0.5f, 0.31f, 0.93f), tuck = true)
            }
            BikeStyle.Naked -> {
                wheels = listOf(WheelSpot(0.68f, 0f, 0.3f, 0.11f, true), WheelSpot(-0.68f, 0f, 0.3f, 0.16f, false))
                // A bare engine and frame.
                mb.box(-0.22f, 0.3f, -0.15f, 0.15f, 0.26f, 0.66f, CarMat.UNDER, fixed = true)
                mb.box(-0.05f, 0.25f, -0.17f, 0.17f, 0.5f, 0.68f, CarMat.RIM)
                k.pair(CarMat.TRIM, 0.52f, 0.07f, 0.98f, -0.05f, 0.12f, 0.62f, 0.03f)
                k.tube(p, St(0.5f, 0f, 0.92f, 0.12f, 0.07f), St(0.38f, 0f, 1.0f, 0.2f, 0.13f), St(0.1f, 0f, 1.0f, 0.22f, 0.14f), St(-0.08f, 0f, 0.92f, 0.15f, 0.08f))
                k.tube(CarMat.TRIM, St(-0.05f, 0f, 0.94f, 0.15f, 0.05f), St(-0.5f, 0f, 0.98f, 0.13f, 0.05f), bias = 0.03f)
                k.tube(p, St(-0.4f, 0f, 0.92f, 0.12f, 0.08f), St(-0.72f, 0f, 1.0f, 0.08f, 0.05f), St(-0.84f, 0f, 1.0f, 0.03f, 0.03f))
                k.tube(CarMat.TAIL, St(-0.8f, 0f, 0.98f, 0.06f, 0.03f), St(-0.86f, 0f, 0.99f, 0.04f, 0.02f), bias = 0.06f)
                // Round headlight and the fork.
                k.tube(CarMat.TRIM, St(0.66f, 0f, 0.98f, 0.07f, 0.07f), St(0.74f, 0f, 0.98f, 0.11f, 0.11f))
                k.tube(CarMat.HEAD, St(0.745f, 0f, 0.98f, 0.1f, 0.1f), St(0.765f, 0f, 0.98f, 0.085f, 0.085f), bias = 0.05f)
                k.pair(CarMat.RIM, 0.68f, 0.08f, 0.3f, 0.58f, 0.08f, 1.02f, 0.034f)
                k.pair(CarMat.TRIM, 0.58f, 0.04f, 1.08f, 0.5f, 0.36f, 1.07f, 0.022f)
                k.pair(CarMat.TRIM, 0f, 0.1f, 0.45f, -0.68f, 0.1f, 0.3f, 0.035f)
                k.tube(CarMat.RIM, St(-0.15f, 0.19f, 0.35f, 0.05f, 0.05f), St(-0.5f, 0.2f, 0.48f, 0.065f, 0.065f), St(-0.66f, 0.2f, 0.55f, 0.055f, 0.055f))
                if (rider) rider(k, hip = floatArrayOf(-0.3f, 1.04f), shoulder = floatArrayOf(-0.05f, 1.5f), knee = floatArrayOf(0.16f, 0.9f), foot = floatArrayOf(-0.14f, 0.45f), grip = floatArrayOf(0.5f, 0.36f, 1.07f), tuck = false)
            }
            BikeStyle.Cruiser -> {
                wheels = listOf(WheelSpot(0.86f, 0f, 0.33f, 0.12f, true), WheelSpot(-0.78f, 0f, 0.32f, 0.22f, false))
                mb.box(-0.3f, 0.35f, -0.17f, 0.17f, 0.24f, 0.62f, CarMat.UNDER, fixed = true)
                // Chrome engine covers, a teardrop tank and a long low seat.
                k.tube(CarMat.RIM, St(-0.1f, 0f, 0.5f, 0.2f, 0.14f), St(0.25f, 0f, 0.52f, 0.21f, 0.15f))
                k.tube(p, St(0.56f, 0f, 0.9f, 0.08f, 0.05f), St(0.42f, 0f, 0.95f, 0.18f, 0.11f), St(0.12f, 0f, 0.92f, 0.2f, 0.12f), St(-0.04f, 0f, 0.84f, 0.14f, 0.07f))
                k.tube(CarMat.ROOF, St(-0.02f, 0f, 0.8f, 0.18f, 0.05f), St(-0.42f, 0f, 0.78f, 0.2f, 0.06f), St(-0.62f, 0f, 0.86f, 0.14f, 0.06f), bias = 0.03f)
                // Deep fenders over both wheels.
                k.tube(p, St(-0.42f, 0f, 0.62f, 0.15f, 0.05f), St(-0.78f, 0f, 0.72f, 0.15f, 0.05f), St(-1.08f, 0f, 0.56f, 0.13f, 0.04f))
                k.tube(p, St(1.12f, 0f, 0.5f, 0.09f, 0.03f), St(0.9f, 0f, 0.7f, 0.09f, 0.04f), St(0.66f, 0f, 0.62f, 0.08f, 0.03f))
                k.tube(CarMat.TAIL, St(-1.02f, 0f, 0.64f, 0.06f, 0.025f), St(-1.08f, 0f, 0.62f, 0.04f, 0.02f), bias = 0.06f)
                // Raked chrome fork, a big lamp and wide high bars.
                k.pair(CarMat.RIM, 0.86f, 0.09f, 0.33f, 0.6f, 0.09f, 1.05f, 0.036f)
                k.tube(CarMat.RIM, St(0.66f, 0f, 1.0f, 0.08f, 0.08f), St(0.77f, 0f, 1.0f, 0.12f, 0.12f))
                k.tube(CarMat.HEAD, St(0.775f, 0f, 1.0f, 0.11f, 0.11f), St(0.795f, 0f, 1.0f, 0.095f, 0.095f), bias = 0.05f)
                k.pair(CarMat.RIM, 0.6f, 0.05f, 1.08f, 0.46f, 0.42f, 1.2f, 0.022f)
                k.pair(CarMat.TRIM, -0.1f, 0.12f, 0.42f, -0.78f, 0.12f, 0.32f, 0.035f)
                k.tube(CarMat.RIM, St(0.1f, 0.21f, 0.3f, 0.05f, 0.05f), St(-0.6f, 0.22f, 0.32f, 0.055f, 0.055f), St(-1.02f, 0.22f, 0.4f, 0.05f, 0.05f))
                k.tube(CarMat.RIM, St(0.0f, 0.24f, 0.42f, 0.045f, 0.045f), St(-0.6f, 0.25f, 0.44f, 0.05f, 0.05f), St(-0.98f, 0.25f, 0.5f, 0.045f, 0.045f))
                if (rider) rider(k, hip = floatArrayOf(-0.28f, 0.88f), shoulder = floatArrayOf(-0.33f, 1.4f), knee = floatArrayOf(0.3f, 0.82f), foot = floatArrayOf(0.5f, 0.38f), grip = floatArrayOf(0.46f, 0.42f, 1.2f), tuck = false)
            }
            BikeStyle.Scooter -> {
                wheels = listOf(WheelSpot(0.64f, 0f, 0.22f, 0.11f, true), WheelSpot(-0.6f, 0f, 0.22f, 0.12f, false))
                mb.box(-0.5f, 0.1f, -0.14f, 0.14f, 0.2f, 0.42f, CarMat.UNDER, fixed = true)
                // Rounded rear body, a flat floor and the leg shield.
                k.tube(p, St(0.06f, 0f, 0.5f, 0.16f, 0.12f), St(-0.2f, 0f, 0.6f, 0.22f, 0.2f), St(-0.55f, 0f, 0.62f, 0.22f, 0.21f), St(-0.82f, 0f, 0.62f, 0.12f, 0.12f))
                mb.box(0.05f, 0.46f, -0.17f, 0.17f, 0.28f, 0.34f, CarMat.TRIM)
                k.tube(p, St(0.42f, 0f, 0.28f, 0.2f, 0.06f), St(0.56f, 0f, 0.62f, 0.24f, 0.09f), St(0.58f, 0f, 0.95f, 0.17f, 0.08f), St(0.56f, 0f, 1.08f, 0.1f, 0.05f))
                k.tube(CarMat.ROOF, St(-0.05f, 0f, 0.84f, 0.15f, 0.05f), St(-0.6f, 0f, 0.86f, 0.15f, 0.05f), bias = 0.03f)
                k.tube(CarMat.TAIL, St(-0.82f, 0f, 0.66f, 0.07f, 0.04f), St(-0.86f, 0f, 0.66f, 0.05f, 0.03f), bias = 0.06f)
                k.tube(p, St(0.48f, 0f, 1.1f, 0.06f, 0.05f), St(0.6f, 0f, 1.12f, 0.12f, 0.07f), St(0.66f, 0f, 1.1f, 0.08f, 0.05f))
                k.tube(CarMat.HEAD, St(0.665f, 0f, 1.1f, 0.075f, 0.045f), St(0.68f, 0f, 1.1f, 0.06f, 0.035f), bias = 0.05f)
                k.pair(CarMat.TRIM, 0.56f, 0.05f, 1.12f, 0.48f, 0.33f, 1.1f, 0.022f)
                k.pair(CarMat.RIM, 0.64f, 0.07f, 0.22f, 0.58f, 0.07f, 0.6f, 0.03f)
                if (rider) rider(k, hip = floatArrayOf(-0.32f, 0.96f), shoulder = floatArrayOf(-0.24f, 1.46f), knee = floatArrayOf(0.2f, 0.78f), foot = floatArrayOf(0.25f, 0.36f), grip = floatArrayOf(0.48f, 0.33f, 1.1f), tuck = false)
            }
            BikeStyle.Trail -> {
                wheels = listOf(WheelSpot(0.74f, 0f, 0.34f, 0.08f, true), WheelSpot(-0.7f, 0f, 0.33f, 0.12f, false))
                // A slim engine, a narrow tank with shrouds and a long flat seat, all up high.
                mb.box(-0.2f, 0.3f, -0.13f, 0.13f, 0.3f, 0.62f, CarMat.UNDER, fixed = true)
                k.pair(CarMat.TRIM, 0.52f, 0.06f, 1.0f, -0.1f, 0.1f, 0.5f, 0.028f)
                k.tube(p, St(0.5f, 0f, 1.0f, 0.1f, 0.06f), St(0.36f, 0f, 1.05f, 0.2f, 0.12f), St(0.12f, 0f, 1.03f, 0.18f, 0.1f), St(0.0f, 0f, 0.98f, 0.12f, 0.06f))
                k.tube(CarMat.ROOF, St(0.1f, 0f, 1.05f, 0.12f, 0.04f), St(-0.62f, 0f, 1.08f, 0.1f, 0.04f), bias = 0.03f)
                k.tube(p, St(-0.3f, 0f, 0.99f, 0.13f, 0.06f), St(-0.7f, 0f, 1.07f, 0.08f, 0.04f), St(-0.9f, 0f, 1.12f, 0.03f, 0.02f))
                k.tube(CarMat.TAIL, St(-0.84f, 0f, 1.1f, 0.05f, 0.025f), St(-0.88f, 0f, 1.11f, 0.035f, 0.018f), bias = 0.06f)
                // A high front fender, the number board with a small lamp, and a long fork.
                k.tube(p, St(0.98f, 0f, 0.74f, 0.05f, 0.02f), St(0.8f, 0f, 0.78f, 0.08f, 0.025f), St(0.6f, 0f, 0.76f, 0.07f, 0.02f))
                mb.box(0.6f, 0.66f, -0.12f, 0.12f, 0.86f, 1.12f, p)
                k.tube(CarMat.HEAD, St(0.665f, 0f, 0.94f, 0.06f, 0.04f), St(0.68f, 0f, 0.94f, 0.045f, 0.03f), bias = 0.06f)
                k.pair(CarMat.RIM, 0.74f, 0.08f, 0.34f, 0.56f, 0.08f, 1.08f, 0.036f)
                k.pair(CarMat.TRIM, 0.56f, 0.04f, 1.15f, 0.5f, 0.42f, 1.17f, 0.022f)
                k.pair(p, 0.54f, 0.36f, 1.17f, 0.5f, 0.46f, 1.19f, 0.045f)
                k.pair(CarMat.TRIM, 0f, 0.1f, 0.48f, -0.7f, 0.1f, 0.33f, 0.032f)
                // An exhaust that sweeps up under the seat.
                k.tube(CarMat.RIM, St(-0.1f, 0.17f, 0.6f, 0.045f, 0.045f), St(-0.5f, 0.18f, 0.9f, 0.055f, 0.055f), St(-0.72f, 0.17f, 0.98f, 0.045f, 0.045f))
                if (rider) rider(k, hip = floatArrayOf(-0.24f, 1.12f), shoulder = floatArrayOf(0.0f, 1.6f), knee = floatArrayOf(0.22f, 0.96f), foot = floatArrayOf(-0.1f, 0.5f), grip = floatArrayOf(0.5f, 0.42f, 1.17f), tuck = false)
            }
            BikeStyle.Cafe -> {
                wheels = listOf(WheelSpot(0.72f, 0f, 0.31f, 0.1f, true), WheelSpot(-0.68f, 0f, 0.31f, 0.14f, false))
                // A finned engine, a long tank and a humped seat cowl.
                mb.box(-0.22f, 0.32f, -0.15f, 0.15f, 0.26f, 0.64f, CarMat.UNDER, fixed = true)
                mb.box(0.0f, 0.26f, -0.19f, 0.19f, 0.5f, 0.7f, CarMat.RIM)
                k.pair(CarMat.TRIM, 0.5f, 0.07f, 0.96f, -0.05f, 0.12f, 0.6f, 0.03f)
                k.tube(p, St(0.54f, 0f, 0.9f, 0.1f, 0.06f), St(0.4f, 0f, 0.98f, 0.19f, 0.12f), St(0.06f, 0f, 0.98f, 0.19f, 0.11f), St(-0.1f, 0f, 0.9f, 0.12f, 0.06f))
                k.tube(CarMat.ROOF, St(0.42f, 0f, 1.06f, 0.05f, 0.03f), St(0.02f, 0f, 1.06f, 0.05f, 0.03f), bias = 0.02f)
                k.tube(CarMat.TRIM, St(-0.08f, 0f, 0.92f, 0.14f, 0.045f), St(-0.4f, 0f, 0.94f, 0.13f, 0.045f), bias = 0.03f)
                k.tube(p, St(-0.38f, 0f, 0.94f, 0.14f, 0.07f), St(-0.52f, 0f, 1.03f, 0.13f, 0.1f), St(-0.68f, 0f, 1.0f, 0.09f, 0.07f), St(-0.76f, 0f, 0.96f, 0.03f, 0.03f))
                k.tube(CarMat.TAIL, St(-0.73f, 0f, 0.97f, 0.06f, 0.03f), St(-0.78f, 0f, 0.97f, 0.04f, 0.02f), bias = 0.06f)
                // Chrome round headlight, a short fork and low clip-on bars.
                k.tube(CarMat.RIM, St(0.64f, 0f, 0.94f, 0.07f, 0.07f), St(0.74f, 0f, 0.94f, 0.12f, 0.12f))
                k.tube(CarMat.HEAD, St(0.745f, 0f, 0.94f, 0.11f, 0.11f), St(0.765f, 0f, 0.94f, 0.095f, 0.095f), bias = 0.05f)
                k.pair(CarMat.RIM, 0.72f, 0.08f, 0.31f, 0.56f, 0.08f, 1.0f, 0.034f)
                k.pair(CarMat.TRIM, 0.56f, 0.07f, 0.98f, 0.46f, 0.33f, 0.94f, 0.022f)
                k.pair(CarMat.TRIM, 0f, 0.1f, 0.44f, -0.68f, 0.1f, 0.31f, 0.034f)
                // Twin megaphone exhausts.
                k.tube(CarMat.RIM, St(0.1f, 0.18f, 0.3f, 0.04f, 0.04f), St(-0.5f, 0.2f, 0.36f, 0.05f, 0.05f), St(-0.86f, 0.21f, 0.44f, 0.07f, 0.07f))
                k.tube(CarMat.RIM, St(0.1f, -0.18f, 0.3f, 0.04f, 0.04f), St(-0.5f, -0.2f, 0.36f, 0.05f, 0.05f), St(-0.86f, -0.21f, 0.44f, 0.07f, 0.07f))
                if (rider) rider(k, hip = floatArrayOf(-0.32f, 1.0f), shoulder = floatArrayOf(0.1f, 1.38f), knee = floatArrayOf(0.16f, 0.84f), foot = floatArrayOf(-0.2f, 0.45f), grip = floatArrayOf(0.46f, 0.33f, 0.94f), tuck = true)
            }
            BikeStyle.Adventure -> {
                wheels = listOf(WheelSpot(0.8f, 0f, 0.34f, 0.1f, true), WheelSpot(-0.72f, 0f, 0.33f, 0.15f, false))
                mb.box(-0.22f, 0.34f, -0.17f, 0.17f, 0.3f, 0.66f, CarMat.UNDER, fixed = true)
                // Crash bars round the engine.
                k.pair(CarMat.RIM, 0.42f, 0.22f, 0.46f, 0.34f, 0.26f, 0.86f, 0.022f)
                k.pair(CarMat.RIM, 0.42f, 0.22f, 0.46f, 0.02f, 0.22f, 0.42f, 0.022f)
                // A big tank, a beak over the front wheel, a nose with the lamp and a tall screen.
                k.tube(p, St(0.62f, 0f, 0.98f, 0.1f, 0.07f), St(0.46f, 0f, 1.06f, 0.22f, 0.15f), St(0.16f, 0f, 1.08f, 0.24f, 0.15f), St(-0.02f, 0f, 1.0f, 0.16f, 0.08f))
                k.tube(p, St(0.98f, 0f, 0.8f, 0.04f, 0.02f), St(0.82f, 0f, 0.84f, 0.1f, 0.04f), St(0.62f, 0f, 0.92f, 0.12f, 0.06f))
                k.tube(p, St(0.56f, 0f, 1.06f, 0.14f, 0.1f), St(0.72f, 0f, 1.06f, 0.12f, 0.07f), St(0.77f, 0f, 1.07f, 0.06f, 0.04f))
                k.tube(CarMat.HEAD, St(0.74f, 0f, 1.06f, 0.1f, 0.05f), St(0.765f, 0f, 1.06f, 0.08f, 0.04f), bias = 0.06f)
                k.tube(CarMat.GLASS, St(0.7f, 0f, 1.16f, 0.13f, 0.03f), St(0.6f, 0f, 1.36f, 0.16f, 0.03f), St(0.55f, 0f, 1.44f, 0.14f, 0.025f), bias = 0.05f)
                k.tube(CarMat.TRIM, St(0.0f, 0f, 1.08f, 0.16f, 0.05f), St(-0.5f, 0f, 1.13f, 0.14f, 0.05f), bias = 0.03f)
                k.tube(p, St(-0.4f, 0f, 1.06f, 0.14f, 0.07f), St(-0.84f, 0f, 1.14f, 0.08f, 0.04f))
                k.tube(CarMat.TAIL, St(-0.8f, 0f, 1.13f, 0.06f, 0.025f), St(-0.86f, 0f, 1.14f, 0.04f, 0.02f), bias = 0.06f)
                // Aluminium panniers.
                mb.box(-0.84f, -0.36f, 0.24f, 0.42f, 0.52f, 0.92f, CarMat.RIM)
                mb.box(-0.84f, -0.36f, -0.42f, -0.24f, 0.52f, 0.92f, CarMat.RIM)
                k.pair(CarMat.RIM, 0.8f, 0.09f, 0.34f, 0.58f, 0.09f, 1.1f, 0.036f)
                k.pair(CarMat.TRIM, 0.56f, 0.05f, 1.22f, 0.48f, 0.4f, 1.22f, 0.022f)
                k.pair(p, 0.52f, 0.34f, 1.22f, 0.48f, 0.44f, 1.22f, 0.05f)
                k.pair(CarMat.TRIM, 0f, 0.1f, 0.5f, -0.72f, 0.1f, 0.33f, 0.034f)
                k.tube(CarMat.RIM, St(-0.2f, 0.15f, 0.5f, 0.05f, 0.05f), St(-0.6f, 0.16f, 0.74f, 0.06f, 0.06f), St(-0.78f, 0.16f, 0.8f, 0.05f, 0.05f))
                if (rider) rider(k, hip = floatArrayOf(-0.26f, 1.15f), shoulder = floatArrayOf(-0.06f, 1.65f), knee = floatArrayOf(0.24f, 0.98f), foot = floatArrayOf(-0.06f, 0.52f), grip = floatArrayOf(0.48f, 0.4f, 1.22f), tuck = false)
            }
            BikeStyle.Touring -> {
                wheels = listOf(WheelSpot(0.86f, 0f, 0.32f, 0.12f, true), WheelSpot(-0.78f, 0f, 0.32f, 0.17f, false))
                mb.box(-0.3f, 0.4f, -0.2f, 0.2f, 0.24f, 0.6f, CarMat.UNDER, fixed = true)
                // Flat-twin cylinders poking out each side.
                k.bar(CarMat.RIM, 0.24f, -0.32f, 0.44f, 0.24f, 0.32f, 0.44f, 0.08f)
                // A full fairing with twin lamps and a tall screen.
                k.tube(p, St(1.0f, 0f, 0.82f, 0.06f, 0.06f), St(0.92f, 0f, 0.84f, 0.22f, 0.2f), St(0.74f, 0f, 0.86f, 0.34f, 0.3f), St(0.5f, 0f, 0.86f, 0.36f, 0.3f), St(0.28f, 0f, 0.8f, 0.3f, 0.24f), St(0.12f, 0f, 0.76f, 0.2f, 0.16f))
                k.tube(CarMat.HEAD, St(0.95f, 0f, 0.88f, 0.17f, 0.045f), St(0.975f, 0f, 0.88f, 0.13f, 0.035f), bias = 0.06f)
                k.tube(CarMat.GLASS, St(0.84f, 0f, 1.08f, 0.18f, 0.03f), St(0.7f, 0f, 1.3f, 0.22f, 0.03f), St(0.62f, 0f, 1.38f, 0.2f, 0.025f), bias = 0.05f)
                k.pair(p, 0.66f, 0.34f, 1.0f, 0.66f, 0.44f, 1.02f, 0.05f)
                k.tube(p, St(0.4f, 0f, 1.02f, 0.15f, 0.06f), St(0.24f, 0f, 1.06f, 0.2f, 0.1f), St(0.02f, 0f, 1.02f, 0.18f, 0.08f))
                // A stepped two-up seat, panniers and a top box.
                k.tube(CarMat.TRIM, St(0.0f, 0f, 1.0f, 0.2f, 0.06f), St(-0.36f, 0f, 1.02f, 0.2f, 0.06f), St(-0.44f, 0f, 1.1f, 0.18f, 0.06f), St(-0.66f, 0f, 1.12f, 0.17f, 0.06f), bias = 0.03f)
                mb.box(-1.0f, -0.42f, 0.22f, 0.42f, 0.46f, 0.88f, p)
                mb.box(-1.0f, -0.42f, -0.42f, -0.22f, 0.46f, 0.88f, p)
                mb.box(-1.02f, -0.6f, -0.16f, 0.16f, 0.98f, 1.06f, CarMat.TRIM)
                mb.box(-0.98f, -0.6f, -0.12f, 0.12f, 0.6f, 1.0f, CarMat.TRIM)
                mb.box(-1.06f, -0.7f, -0.24f, 0.24f, 1.06f, 1.36f, p)
                mb.box(-1.08f, -1.04f, -0.18f, 0.18f, 1.17f, 1.23f, CarMat.TAIL)
                mb.box(-1.02f, -0.98f, 0.26f, 0.4f, 0.74f, 0.8f, CarMat.TAIL)
                mb.box(-1.02f, -0.98f, -0.4f, -0.26f, 0.74f, 0.8f, CarMat.TAIL)
                k.pair(CarMat.RIM, 0.86f, 0.1f, 0.32f, 0.66f, 0.1f, 0.9f, 0.036f)
                k.pair(CarMat.TRIM, 0.46f, 0.08f, 1.1f, 0.38f, 0.38f, 1.12f, 0.022f)
                k.pair(CarMat.TRIM, -0.1f, 0.12f, 0.42f, -0.78f, 0.12f, 0.32f, 0.036f)
                k.tube(CarMat.RIM, St(0.1f, 0.24f, 0.3f, 0.045f, 0.045f), St(-0.6f, 0.26f, 0.34f, 0.055f, 0.055f), St(-1.0f, 0.26f, 0.38f, 0.06f, 0.06f))
                k.tube(CarMat.RIM, St(0.1f, -0.24f, 0.3f, 0.045f, 0.045f), St(-0.6f, -0.26f, 0.34f, 0.055f, 0.055f), St(-1.0f, -0.26f, 0.38f, 0.06f, 0.06f))
                if (rider) rider(k, hip = floatArrayOf(-0.3f, 1.08f), shoulder = floatArrayOf(-0.34f, 1.58f), knee = floatArrayOf(0.24f, 0.98f), foot = floatArrayOf(0.2f, 0.5f), grip = floatArrayOf(0.38f, 0.38f, 1.12f), tuck = false)
            }
        }
        val hl = 1.1f
        return mb.build(wheels, open = true, hl = hl, hw = 0.45f, height = 1.6f, withFlat = false)
    }

    /** A rider in a suit and helmet: points as (a, z), the grip as (a, b, z). */
    private fun rider(k: Kit, hip: FloatArray, shoulder: FloatArray, knee: FloatArray, foot: FloatArray, grip: FloatArray, tuck: Boolean) {
        val suit = CarMat.ROOF
        val hb = 0.15f
        // Legs.
        k.pair(suit, hip[0], hb, hip[1], knee[0], 0.25f, knee[1], 0.085f)
        k.pair(suit, knee[0], 0.25f, knee[1], foot[0], 0.2f, foot[1], 0.065f)
        k.pair(CarMat.TRIM, foot[0] - 0.02f, 0.2f, foot[1] - 0.02f, foot[0] + 0.14f, 0.2f, foot[1] - 0.05f, 0.05f)
        // Body from the hips to the shoulders.
        val ma = (hip[0] + shoulder[0]) / 2
        val mz = (hip[1] + shoulder[1]) / 2
        if (tuck) {
            k.tube(suit, St(hip[0] - 0.02f, 0f, hip[1], 0.17f, 0.12f), St(ma, 0f, mz + 0.04f, 0.19f, 0.13f), St(shoulder[0], 0f, shoulder[1], 0.19f, 0.12f), St(shoulder[0] + 0.06f, 0f, shoulder[1] - 0.02f, 0.12f, 0.08f))
        } else {
            // Upright: a column of rings.
            k.tube(suit, St(hip[0] - 0.12f, 0f, hip[1] + 0.02f, 0.16f, 0.05f), St(hip[0] - 0.1f, 0f, hip[1] + 0.06f, 0.17f, 0.11f))
            k.bar(suit, hip[0] - 0.08f, 0f, hip[1], shoulder[0], 0f, shoulder[1] - 0.04f, 0.16f)
            k.bar(suit, shoulder[0] - 0.02f, -0.12f, shoulder[1] - 0.04f, shoulder[0] - 0.02f, 0.12f, shoulder[1] - 0.04f, 0.09f)
        }
        // Arms to the grips, and gloves.
        val sb = 0.2f
        val ea = (shoulder[0] + grip[0]) / 2 + (if (tuck) 0.02f else -0.02f)
        val eb = (sb + grip[1]) / 2 + 0.06f
        val ez = (shoulder[1] + grip[2]) / 2 - (if (tuck) 0.06f else 0.08f)
        k.pair(suit, shoulder[0], sb, shoulder[1] - 0.02f, ea, eb, ez, 0.055f)
        k.pair(suit, ea, eb, ez, grip[0], grip[1] - 0.02f, grip[2] + 0.01f, 0.048f)
        k.pair(CarMat.TRIM, grip[0] - 0.02f, grip[1] - 0.04f, grip[2] + 0.01f, grip[0] + 0.04f, grip[1] + 0.02f, grip[2], 0.045f, bias = 0.02f)
        // Helmet with a dark visor.
        val ha = shoulder[0] + (if (tuck) 0.12f else 0.02f)
        val hz = shoulder[1] + (if (tuck) 0.12f else 0.17f)
        k.tube(CarMat.PAINT, St(ha - 0.15f, 0f, hz - 0.01f, 0.05f, 0.05f), St(ha - 0.11f, 0f, hz, 0.12f, 0.12f), St(ha, 0f, hz + 0.01f, 0.135f, 0.135f), St(ha + 0.1f, 0f, hz, 0.11f, 0.11f), St(ha + 0.14f, 0f, hz - 0.01f, 0.05f, 0.06f))
        k.tube(CarMat.GLASS, St(ha + 0.07f, 0f, hz + 0.01f, 0.1f, 0.045f), St(ha + 0.125f, 0f, hz + 0.005f, 0.075f, 0.035f), bias = 0.04f)
    }
}
