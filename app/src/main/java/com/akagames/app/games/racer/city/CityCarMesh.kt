package com.akagames.app.games.racer.city

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/** What each face of a car is made of; the renderer lights each one its own way. */
internal object CarMat {
    const val PAINT = 0
    const val ROOF = 1
    const val GLASS = 2
    const val TRIM = 3
    const val HEAD = 4
    const val TAIL = 5
    const val UNDER = 6
    const val SIGN = 7
    /** A picture of the car laid over the body: the light only darkens it. */
    const val SKIN = 8
    const val TYRE = 9
    const val RIM = 10
    const val GAP = 11
    const val SIDEWALL = 12
}

/** Where a wheel sits, in the car's own frame: [a] along the car (front is +), [b] across (right is +). */
internal class WheelSpot(val a: Float, val b: Float, val radius: Float, val width: Float, val steers: Boolean)

/**
 * A car body as faces of three or four corners in the car's own frame: a along the car (front is +),
 * b across it (right is +) and z up. Faces before [fixed] are drawn first, in order; the rest are
 * sorted far to near every frame.
 */
internal class CarMesh(
    val faces: Int,
    /** Corner positions, normals and texture coordinates, four per face. */
    val pa: FloatArray, val pb: FloatArray, val pz: FloatArray,
    val na: FloatArray, val nb: FloatArray, val nz: FloatArray,
    val tu: FloatArray, val tv: FloatArray,
    val corners: ByteArray,
    val mat: ByteArray,
    /** Face centre and normal, for culling and sorting. */
    val ca: FloatArray, val cb: FloatArray, val cz: FloatArray,
    val fa: FloatArray, val fb: FloatArray, val fz: FloatArray,
    /** Pulled towards the camera when sorting, for parts that sit on top of others. */
    val bias: FloatArray,
    /** For pictures: the average colour of each face, for phones that can only paint flat faces. */
    val flat: IntArray?,
    val fixed: Int,
    val wheels: List<WheelSpot>,
    /** Open wheels stand clear of the body, so their outer faces are drawn after it. */
    val openWheels: Boolean,
    val halfLength: Float,
    val halfWidth: Float,
    val height: Float,
)

/** Collects faces, then packs them into a [CarMesh]. */
internal class MeshBuilder {
    private class Face(val v: FloatArray, val count: Int, val mat: Int, val bias: Float, val flat: Int)

    private val fixedFaces = ArrayList<Face>()
    private val sorted = ArrayList<Face>()

    /** [v] holds a, b, z, na, nb, nz, u, v for each corner. */
    fun face(v: FloatArray, count: Int, mat: Int, fixed: Boolean = false, bias: Float = 0f, flat: Int = 0) {
        (if (fixed) fixedFaces else sorted).add(Face(v, count, mat, bias, flat))
    }

    /** A flat face with one normal. */
    fun flatFace(mat: Int, n: FloatArray, vararg p: Float, fixed: Boolean = false, bias: Float = 0f) {
        val count = p.size / 3
        val v = FloatArray(count * 8)
        for (k in 0 until count) {
            v[k * 8] = p[k * 3]; v[k * 8 + 1] = p[k * 3 + 1]; v[k * 8 + 2] = p[k * 3 + 2]
            v[k * 8 + 3] = n[0]; v[k * 8 + 4] = n[1]; v[k * 8 + 5] = n[2]
        }
        face(v, count, mat, fixed, bias)
    }

    /** A box without a bottom. */
    fun box(a0: Float, a1: Float, b0: Float, b1: Float, z0: Float, z1: Float, mat: Int, fixed: Boolean = false, bias: Float = 0f) {
        flatFace(mat, floatArrayOf(1f, 0f, 0f), a1, b1, z0, a1, b0, z0, a1, b0, z1, a1, b1, z1, fixed = fixed, bias = bias)
        flatFace(mat, floatArrayOf(-1f, 0f, 0f), a0, b0, z0, a0, b1, z0, a0, b1, z1, a0, b0, z1, fixed = fixed, bias = bias)
        flatFace(mat, floatArrayOf(0f, 1f, 0f), a0, b1, z0, a1, b1, z0, a1, b1, z1, a0, b1, z1, fixed = fixed, bias = bias)
        flatFace(mat, floatArrayOf(0f, -1f, 0f), a1, b0, z0, a0, b0, z0, a0, b0, z1, a1, b0, z1, fixed = fixed, bias = bias)
        flatFace(mat, floatArrayOf(0f, 0f, 1f), a0, b0, z1, a1, b0, z1, a1, b1, z1, a0, b1, z1, fixed = fixed, bias = bias)
    }

    fun build(wheels: List<WheelSpot>, open: Boolean, hl: Float, hw: Float, height: Float, withFlat: Boolean): CarMesh {
        val all = fixedFaces + sorted
        val n = all.size
        val pa = FloatArray(n * 4); val pb = FloatArray(n * 4); val pz = FloatArray(n * 4)
        val na = FloatArray(n * 4); val nb = FloatArray(n * 4); val nz = FloatArray(n * 4)
        val tu = FloatArray(n * 4); val tv = FloatArray(n * 4)
        val corners = ByteArray(n); val mat = ByteArray(n)
        val ca = FloatArray(n); val cb = FloatArray(n); val cz = FloatArray(n)
        val fa = FloatArray(n); val fb = FloatArray(n); val fz = FloatArray(n)
        val bias = FloatArray(n)
        val flat = if (withFlat) IntArray(n) else null
        all.forEachIndexed { f, face ->
            corners[f] = face.count.toByte()
            mat[f] = face.mat.toByte()
            bias[f] = face.bias
            flat?.set(f, face.flat)
            var sa = 0f; var sb = 0f; var sz = 0f
            var ma = 0f; var mb = 0f; var mz = 0f
            for (k in 0 until 4) {
                val src = min(k, face.count - 1) * 8
                val i = f * 4 + k
                pa[i] = face.v[src]; pb[i] = face.v[src + 1]; pz[i] = face.v[src + 2]
                na[i] = face.v[src + 3]; nb[i] = face.v[src + 4]; nz[i] = face.v[src + 5]
                tu[i] = face.v[src + 6]; tv[i] = face.v[src + 7]
                if (k < face.count) {
                    sa += pa[i]; sb += pb[i]; sz += pz[i]
                    ma += na[i]; mb += nb[i]; mz += nz[i]
                }
            }
            ca[f] = sa / face.count; cb[f] = sb / face.count; cz[f] = sz / face.count
            // The face's own normal from its diagonals, turned to agree with its corners'.
            val i0 = f * 4
            val i2 = f * 4 + 2
            val i1 = f * 4 + 1
            val i3 = f * 4 + if (face.count == 4) 3 else 0
            val d1a = pa[i2] - pa[i0]; val d1b = pb[i2] - pb[i0]; val d1z = pz[i2] - pz[i0]
            val d2a = pa[i3] - pa[i1]; val d2b = pb[i3] - pb[i1]; val d2z = pz[i3] - pz[i1]
            var ga = d1b * d2z - d1z * d2b
            var gb = d1z * d2a - d1a * d2z
            var gz = d1a * d2b - d1b * d2a
            val gl = sqrt(ga * ga + gb * gb + gz * gz)
            if (gl < 1e-6f) { ga = ma; gb = mb; gz = mz } else {
                if (ga * ma + gb * mb + gz * mz < 0f) { ga = -ga; gb = -gb; gz = -gz }
            }
            val l = sqrt(ga * ga + gb * gb + gz * gz).coerceAtLeast(1e-6f)
            fa[f] = ga / l; fb[f] = gb / l; fz[f] = gz / l
        }
        return CarMesh(n, pa, pb, pz, na, nb, nz, tu, tv, corners, mat, ca, cb, cz, fa, fb, fz, bias, flat, fixedFaces.size, wheels, open, hl, hw, height)
    }
}

/** The look of one kind of town car, all sizes as parts of its length where they say so. */
private class LoftShape(
    val belt: Float, val nose: Float, val tail: Float, val roof: Float, val sill: Float, val wheelR: Float,
    /** Windscreen base and top, roof end and rear window base: distances from the front, as parts of the length. */
    val wb: Float, val wt: Float, val rt: Float, val rb: Float,
    /** Front and rear axles from their ends, as parts of the length. */
    val fa: Float, val ra: Float,
    /** How much narrower the roof is than the body. */
    val inset: Float,
    val spoiler: Boolean = false, val bed: Boolean = false, val sign: Boolean = false,
)

internal object CarMeshes {
    /** 0 hatchback, 1 saloon, 2 pickup, 3 cab, 4 coupé, 5 van. */
    private val SHAPES = listOf(
        LoftShape(0.92f, 0.68f, 0.9f, 1.47f, 0.3f, 0.31f, 0.30f, 0.47f, 0.88f, 0.965f, 0.19f, 0.16f, 0.8f),
        LoftShape(0.9f, 0.64f, 0.92f, 1.43f, 0.3f, 0.33f, 0.32f, 0.49f, 0.72f, 0.845f, 0.2f, 0.19f, 0.79f),
        LoftShape(1.04f, 0.84f, 1.02f, 1.82f, 0.4f, 0.39f, 0.26f, 0.36f, 0.58f, 0.60f, 0.18f, 0.2f, 0.84f, bed = true),
        LoftShape(0.9f, 0.64f, 0.92f, 1.43f, 0.3f, 0.33f, 0.32f, 0.49f, 0.72f, 0.845f, 0.2f, 0.19f, 0.79f, sign = true),
        LoftShape(0.84f, 0.52f, 0.82f, 1.19f, 0.22f, 0.34f, 0.36f, 0.57f, 0.71f, 0.9f, 0.22f, 0.2f, 0.74f, spoiler = true),
        LoftShape(1.0f, 0.86f, 1.0f, 2.08f, 0.34f, 0.36f, 0.14f, 0.27f, 0.975f, 0.99f, 0.16f, 0.17f, 0.9f),
    )

    private val cache = HashMap<String, CarMesh>()

    /** A town car of [shape], [length] by [width]; [fine] adds detail for close up. */
    fun loft(shape: Int, length: Float, width: Float, fine: Boolean): CarMesh = synchronized(cache) {
        cache.getOrPut("$shape:$length:$width:$fine") { buildLoft(SHAPES[shape.coerceIn(0, SHAPES.size - 1)], length, width, fine) }
    }

    /** True for shapes whose roof is painted black. */
    fun blackRoof(shape: Int) = shape == 0 || shape == 4

    private fun buildLoft(s: LoftShape, length: Float, width: Float, fine: Boolean): CarMesh {
        val hl = length / 2
        val hw = width / 2
        fun fromFront(f: Float) = hl - f * length
        val aWb = fromFront(s.wb)
        val aWt = fromFront(s.wt)
        val aRt = fromFront(s.rt)
        val aRb = fromFront(s.rb)
        val axles = floatArrayOf(hl - s.fa * length, -hl + s.ra * length)
        val archR = s.wheelR + 0.07f

        val st = ArrayList<Float>()
        st += listOf(-hl, -hl + 0.16f, hl - 0.16f, hl, aWb, aWt, aRt, aRb)
        val archSteps = if (fine) floatArrayOf(-1.08f, -0.85f, -0.5f, 0f, 0.5f, 0.85f, 1.08f) else floatArrayOf(-1.05f, 0f, 1.05f)
        for (ax in axles) for (k in archSteps) st += ax + k * archR
        if (fine) st += listOf(-hl + 0.45f, hl - 0.5f, (aWb + hl) / 2, (aRt + aWt) / 2, (aRb - hl) / 2)
        st.sort()
        val stations = ArrayList<Float>()
        for (a in st) {
            if (a < -hl - 1e-4f || a > hl + 1e-4f) continue
            if (stations.isNotEmpty() && a - stations.last() < 0.05f) {
                if (a >= hl - 1e-4f) stations[stations.size - 1] = hl
                continue
            }
            stations += a
        }
        if (stations.last() < hl) stations += hl

        fun belt(a: Float): Float = when {
            a > aWb -> s.belt + (s.nose - s.belt) * ((a - aWb) / (hl - aWb)).coerceIn(0f, 1f).pow(1.6f)
            a < aRb -> { val t = ((aRb - a) / (aRb + hl)).coerceIn(0f, 1f); s.belt + (s.tail - s.belt) * t * t }
            else -> s.belt
        }
        fun glass(a: Float): Float = when {
            a >= aWb -> 0f
            a > aWt -> (aWb - a) / (aWb - aWt)
            a >= aRt -> 1f
            a > aRb -> (a - aRb) / (aRt - aRb)
            else -> 0f
        }
        fun halfWidth(a: Float): Float {
            val t = ((a - (hl - 0.8f)) / 0.8f).coerceIn(0f, 1f)
            val t2 = ((-hl + 0.6f - a) / 0.6f).coerceIn(0f, 1f)
            return hw * (1f - 0.09f * t * t - 0.05f * t2 * t2)
        }
        fun bottom(a: Float, b: Float): Float {
            var z = s.sill
            for (ax in axles) {
                val d = abs(a - ax)
                if (d < archR) z = max(z, s.wheelR + sqrt(archR * archR - d * d))
            }
            if (abs(a) > hl - 0.35f) z = max(z, s.sill + 0.06f)
            return min(z, b - 0.1f)
        }

        val n = stations.size
        val ring = 17
        val gx = Array(n) { FloatArray(ring) }
        val gy = Array(n) { FloatArray(ring) }
        val gz = Array(n) { FloatArray(ring) }
        val kb = FloatArray(9)
        val kz = FloatArray(9)
        for (i in 0 until n) {
            val a = stations[i]
            val end = i == 0 || i == n - 1
            val w = halfWidth(a) * if (end) 0.95f else 1f
            val bl = belt(a) - if (end) 0.04f else 0f
            val zb = bottom(a, bl)
            val g = glass(a)
            val rw = w * s.inset
            val span = bl - zb
            kb[0] = w - 0.1f; kz[0] = zb
            kb[1] = w - 0.01f; kz[1] = zb + min(0.09f, span * 0.25f)
            kb[2] = w; kz[2] = zb + span * 0.5f
            kb[3] = w - 0.02f; kz[3] = bl - min(0.09f, span * 0.2f)
            kb[4] = w - 0.07f; kz[4] = bl
            fun mix(k: Int, hb: Float, hz: Float, cb: Float, cz: Float) { kb[k] = hb + (cb - hb) * g; kz[k] = hz + (cz - hz) * g }
            mix(5, w - 0.13f, bl + 0.01f, w - 0.15f, bl + 0.01f)
            mix(6, w * 0.66f, bl + 0.035f, rw, s.roof - 0.07f)
            mix(7, w * 0.33f, bl + 0.05f, rw - 0.12f, s.roof - 0.005f)
            mix(8, 0f, bl + 0.055f, 0f, s.roof + 0.02f)
            for (j in 0 until ring) {
                val k = if (j <= 8) j else 16 - j
                val side = when { j < 8 -> -1f; j > 8 -> 1f; else -> 0f }
                gx[i][j] = a; gy[i][j] = side * kb[k]; gz[i][j] = kz[k]
            }
        }
        // Smooth normals across the skin, pointing out from the car's middle.
        val nxA = Array(n) { FloatArray(ring) }
        val nyA = Array(n) { FloatArray(ring) }
        val nzA = Array(n) { FloatArray(ring) }
        for (i in 0 until n) for (j in 0 until ring) {
            val i0 = max(0, i - 1); val i1 = min(n - 1, i + 1)
            val j0 = max(0, j - 1); val j1 = min(ring - 1, j + 1)
            val ta = gx[i1][j] - gx[i0][j]; val tb = gy[i1][j] - gy[i0][j]; val tz = gz[i1][j] - gz[i0][j]
            val ua = gx[i][j1] - gx[i][j0]; val ub = gy[i][j1] - gy[i][j0]; val uz = gz[i][j1] - gz[i][j0]
            var xa = tb * uz - tz * ub
            var xb = tz * ua - ta * uz
            var xz = ta * ub - tb * ua
            val refZ = gz[i][j] - s.belt * 0.6f
            if (xb * gy[i][j] + xz * refZ < 0f) { xa = -xa; xb = -xb; xz = -xz }
            val l = sqrt(xa * xa + xb * xb + xz * xz).coerceAtLeast(1e-6f)
            nxA[i][j] = xa / l; nyA[i][j] = xb / l; nzA[i][j] = xz / l
        }

        val mb = MeshBuilder()
        // Underneath: a dark tray, seen through the wheel arches.
        mb.box(-hl + 0.45f, hl - 0.45f, -hw + 0.26f, hw - 0.26f, 0.16f, s.sill + 0.3f, CarMat.UNDER, fixed = true)

        for (i in 0 until n - 1) {
            val g0 = glass(stations[i])
            val g1 = glass(stations[i + 1])
            val cabin = g0 > 0.99f && g1 > 0.99f
            val glassy = g0 > 0.01f || g1 > 0.01f
            for (j in 0 until ring - 1) {
                val seg = if (j < 8) j else 15 - j
                val mat = when (seg) {
                    0 -> CarMat.TRIM
                    1, 2 -> CarMat.PAINT
                    3 -> when (i) { 0 -> CarMat.TAIL; n - 2 -> CarMat.HEAD; else -> CarMat.PAINT }
                    4 -> CarMat.PAINT
                    5 -> if (cabin) CarMat.GLASS else if (glassy) CarMat.ROOF else CarMat.PAINT
                    else -> if (cabin) CarMat.ROOF else if (glassy) CarMat.GLASS else CarMat.PAINT
                }
                val v = FloatArray(32)
                var k = 0
                for ((ii, jj) in arrayOf(i to j, (i + 1) to j, (i + 1) to (j + 1), i to (j + 1))) {
                    v[k] = gx[ii][jj]; v[k + 1] = gy[ii][jj]; v[k + 2] = gz[ii][jj]
                    v[k + 3] = nxA[ii][jj]; v[k + 4] = nyA[ii][jj]; v[k + 5] = nzA[ii][jj]
                    k += 8
                }
                mb.face(v, 4, mat)
            }
        }
        // The ends: bands across, with a grille and a light bar.
        for ((i, front) in listOf(0 to false, (n - 1) to true)) {
            val nrm = floatArrayOf(if (front) 1f else -1f, 0f, 0f)
            for (k in 0 until 8) {
                val mat = when (k) {
                    0 -> CarMat.TRIM
                    1 -> if (front) CarMat.TRIM else CarMat.PAINT
                    3 -> if (front) CarMat.HEAD else CarMat.TAIL
                    else -> CarMat.PAINT
                }
                val l0 = k; val r0 = 16 - k; val l1 = k + 1; val r1 = 15 - k
                if (k < 7) {
                    mb.flatFace(mat, nrm, gx[i][l0], gy[i][l0], gz[i][l0], gx[i][r0], gy[i][r0], gz[i][r0], gx[i][r1], gy[i][r1], gz[i][r1], gx[i][l1], gy[i][l1], gz[i][l1])
                } else {
                    mb.flatFace(mat, nrm, gx[i][l0], gy[i][l0], gz[i][l0], gx[i][r0], gy[i][r0], gz[i][r0], gx[i][8], gy[i][8], gz[i][8])
                }
            }
        }
        if (s.spoiler) {
            val z = s.tail + 0.17f
            mb.box(-hl + 0.06f, -hl + 0.34f, -hw + 0.1f, hw - 0.1f, z, z + 0.05f, CarMat.TRIM, bias = 0.4f)
            for (side in floatArrayOf(-1f, 1f)) mb.box(-hl + 0.16f, -hl + 0.26f, side * 0.5f - 0.03f, side * 0.5f + 0.03f, s.tail - 0.02f, z, CarMat.TRIM, bias = 0.3f)
        }
        if (s.sign) {
            val mid = (aWt + aRt) / 2
            mb.box(mid - 0.2f, mid + 0.2f, -0.28f, 0.28f, s.roof + 0.02f, s.roof + 0.24f, CarMat.SIGN, bias = 0.3f)
        }
        if (s.bed) {
            val z = s.belt + 0.006f
            mb.flatFace(CarMat.TRIM, floatArrayOf(0f, 0f, 1f), -hl + 0.14f, -hw + 0.15f, z, aRb - 0.1f, -hw + 0.15f, z, aRb - 0.1f, hw - 0.15f, z, -hl + 0.14f, hw - 0.15f, z, bias = 0.5f)
        }
        val tw = 0.24f
        val wheels = axles.flatMapIndexed { idx, ax ->
            listOf(-1f, 1f).map { side -> WheelSpot(ax, side * (hw - tw / 2 - 0.04f), s.wheelR, tw, steers = idx == 0) }
        }
        return mb.build(wheels, open = true, hl = hl, hw = hw, height = s.roof, withFlat = false)
    }

    /**
     * A body raised from a top-down picture of a car: [alpha] is its outline (rows from the front,
     * columns from the left), and the height grows from the edge inwards, plus a cockpit bump.
     * Texture coordinates are in the picture's pixels, [bw] by [bh].
     */
    fun skin(alphaIn: FloatArray, aw: Int, ah: Int, colors: IntArray?, bw: Int, bh: Int, spec: SkinShape, fine: Boolean): CarMesh {
        val length = spec.length
        val width = length * bw / bh
        val hl = length / 2
        val hw = width / 2
        val wheels = ArrayList<WheelSpot>()
        for ((v, front) in listOf(spec.frontWheel to true, spec.rearWheel to false)) {
            for (side in floatArrayOf(-1f, 1f)) {
                wheels += WheelSpot(hl - v * length, side * spec.wheelB * hw, spec.wheelR, spec.wheelW, steers = front)
            }
        }
        // Open wheels are drawn as real wheels, so the picture's tyres are cut out of the outline.
        val alpha = alphaIn.copyOf()
        if (spec.openWheels) {
            for (r in 0 until ah) for (c in 0 until aw) {
                val a = hl - (r + 0.5f) / ah * length
                val b = -hw + (c + 0.5f) / aw * width
                if (wheels.any { abs(a - it.a) < it.radius + 0.06f && abs(b - it.b) < it.width / 2 + 0.07f }) alpha[r * aw + c] = 0f
            }
        }
        // Distance in metres from each inside cell to the outline.
        val cellA = length / ah
        val cellB = width / aw
        val big = 1e6f
        val dist = FloatArray(aw * ah) { if (alpha[it] > 0.5f) big else 0f }
        val diag = sqrt(cellA * cellA + cellB * cellB)
        for (r in 0 until ah) for (c in 0 until aw) {
            val i = r * aw + c
            if (dist[i] == 0f) continue
            var d = dist[i]
            d = min(d, if (r > 0) dist[i - aw] + cellA else cellA)
            d = min(d, if (c > 0) dist[i - 1] + cellB else cellB)
            d = min(d, if (r > 0 && c > 0) dist[i - aw - 1] + diag else diag)
            d = min(d, if (r > 0 && c < aw - 1) dist[i - aw + 1] + diag else diag)
            dist[i] = d
        }
        for (r in ah - 1 downTo 0) for (c in aw - 1 downTo 0) {
            val i = r * aw + c
            if (dist[i] == 0f) continue
            var d = dist[i]
            d = min(d, if (r < ah - 1) dist[i + aw] + cellA else cellA)
            d = min(d, if (c < aw - 1) dist[i + 1] + cellB else cellB)
            d = min(d, if (r < ah - 1 && c < aw - 1) dist[i + aw + 1] + diag else diag)
            d = min(d, if (r < ah - 1 && c > 0) dist[i + aw - 1] + diag else diag)
            dist[i] = d
        }
        fun sample(arr: FloatArray, u: Float, v: Float): Float {
            val x = (u * aw - 0.5f).coerceIn(0f, aw - 1f)
            val y = (v * ah - 0.5f).coerceIn(0f, ah - 1f)
            val x0 = x.toInt(); val y0 = y.toInt()
            val x1 = min(x0 + 1, aw - 1); val y1 = min(y0 + 1, ah - 1)
            val fx = x - x0; val fy = y - y0
            val top = arr[y0 * aw + x0] * (1 - fx) + arr[y0 * aw + x1] * fx
            val bot = arr[y1 * aw + x0] * (1 - fx) + arr[y1 * aw + x1] * fx
            return top * (1 - fy) + bot * fy
        }

        val rows = if (fine) 64 else 32
        val cols = if (fine) 32 else 16
        val stride = cols + 1
        val za = FloatArray((rows + 1) * stride)
        val inside = BooleanArray((rows + 1) * stride)
        val vu = FloatArray((rows + 1) * stride)
        val vv = FloatArray((rows + 1) * stride)
        val tu = FloatArray((rows + 1) * stride)
        val tv = FloatArray((rows + 1) * stride)
        val ac = hl - spec.canopyAt * length
        val la = spec.canopyLength * length
        val lb = spec.canopyWidth * width
        for (r in 0..rows) for (c in 0..cols) {
            val u = c.toFloat() / cols
            val v = r.toFloat() / rows
            val a = hl - v * length
            val b = -hw + u * width
            val i = r * stride + c
            vu[i] = u; vv[i] = v; tu[i] = u; tv[i] = v
            inside[i] = sample(alpha, u, v) > 0.5f
            var top = spec.body
            val e2 = ((a - ac) / la).let { it * it } + (b / lb).let { it * it }
            if (e2 < 1f) top += spec.canopy * sqrt(1f - e2)
            val nose = ((a - (hl - spec.noseLength)) / spec.noseLength).coerceIn(0f, 1f)
            top -= (top - spec.noseHeight).coerceAtLeast(0f) * nose * nose
            val tail = ((-hl + spec.tailLength - a) / spec.tailLength).coerceIn(0f, 1f)
            top -= (top - spec.tailHeight).coerceAtLeast(0f) * tail * tail
            val d = sample(dist, u, v).coerceAtMost(big)
            val t = (d / spec.edge).coerceIn(0f, 1f)
            val rise = if (spec.rounded) sqrt(1f - (1f - t) * (1f - t)) else t
            za[i] = if (inside[i]) spec.sill + (top - spec.sill) * rise else spec.sill
        }
        // Pull each corner just outside the car onto the outline, so the edge is clean, and take its
        // colour from just inside, so the edge is solid.
        for (r in 0..rows) for (c in 0..cols) {
            val i = r * stride + c
            if (inside[i]) continue
            var su = 0f; var sv = 0f; var iu = 0f; var iv = 0f; var n = 0
            for (dr in -1..1) for (dc in -1..1) {
                val rr = r + dr; val cc = c + dc
                if ((dr == 0 && dc == 0) || rr !in 0..rows || cc !in 0..cols) continue
                val j = rr * stride + cc
                if (!inside[j]) continue
                var lo = 0f; var hi = 1f
                repeat(8) {
                    val m = (lo + hi) / 2
                    if (sample(alpha, vu[i] + (vu[j] - vu[i]) * m, vv[i] + (vv[j] - vv[i]) * m) > 0.5f) hi = m else lo = m
                }
                su += vu[i] + (vu[j] - vu[i]) * hi; sv += vv[i] + (vv[j] - vv[i]) * hi
                iu += vu[j]; iv += vv[j]
                n++
            }
            if (n == 0) continue
            val eu = su / n; val ev = sv / n
            tu[i] = eu + (iu / n - eu) * 0.25f
            tv[i] = ev + (iv / n - ev) * 0.25f
            vu[i] = eu; vv[i] = ev
        }

        val mb = MeshBuilder()
        if (!spec.openWheels) {
            mb.box(-hl * 0.7f, hl * 0.7f, -hw + 0.5f, hw - 0.5f, 0.14f, spec.sill + 0.08f, CarMat.UNDER, fixed = true)
        }
        for (r in 0 until rows) for (c in 0 until cols) {
            val ids = intArrayOf(r * stride + c, (r + 1) * stride + c, (r + 1) * stride + c + 1, r * stride + c + 1)
            if (ids.none { inside[it] }) continue
            val vtx = FloatArray(32)
            var k = 0
            for (id in ids) {
                val rr = id / stride
                val cc = id % stride
                val zA0 = za[max(0, rr - 1) * stride + cc]; val zA1 = za[min(rows, rr + 1) * stride + cc]
                val zB0 = za[rr * stride + max(0, cc - 1)]; val zB1 = za[rr * stride + min(cols, cc + 1)]
                // Rows run towards the back, so a falls as the row grows.
                val dzda = (zA0 - zA1) / ((min(rows, rr + 1) - max(0, rr - 1)) * length / rows)
                val dzdb = (zB1 - zB0) / ((min(cols, cc + 1) - max(0, cc - 1)) * width / cols)
                val l = sqrt(dzda * dzda + dzdb * dzdb + 1f)
                vtx[k] = hl - vv[id] * length; vtx[k + 1] = -hw + vu[id] * width; vtx[k + 2] = za[id]
                vtx[k + 3] = -dzda / l; vtx[k + 4] = -dzdb / l; vtx[k + 5] = 1f / l
                vtx[k + 6] = tu[id] * bw
                vtx[k + 7] = tv[id] * bh
                k += 8
            }
            var flat = 0
            if (colors != null) {
                // The face's average colour, for phones that paint flat faces.
                val c0 = (c.toFloat() / cols * aw).toInt(); val c1 = max(c0 + 1, ((c + 1).toFloat() / cols * aw).toInt())
                val r0 = (r.toFloat() / rows * ah).toInt(); val r1 = max(r0 + 1, ((r + 1).toFloat() / rows * ah).toInt())
                var sr = 0; var sg = 0; var sbl = 0; var cnt = 0
                for (y in r0 until min(r1, ah)) for (x in c0 until min(c1, aw)) {
                    val col = colors[y * aw + x]
                    if (alpha[y * aw + x] > 0.25f) { sr += (col shr 16) and 0xFF; sg += (col shr 8) and 0xFF; sbl += col and 0xFF; cnt++ }
                }
                if (cnt > 0) flat = (0xFF shl 24) or ((sr / cnt) shl 16) or ((sg / cnt) shl 8) or (sbl / cnt)
            }
            mb.face(vtx, 4, CarMat.SKIN, flat = flat)
        }
        return mb.build(wheels, open = spec.openWheels, hl = hl, hw = hw, height = spec.body + spec.canopy, withFlat = colors != null)
    }
}

/** How to raise a picture into a body. Heights in metres; positions as parts of the length or width. */
internal class SkinShape(
    val length: Float,
    val sill: Float,
    val body: Float,
    /** How far in from the outline the body reaches its full height. */
    val edge: Float,
    val rounded: Boolean,
    val noseHeight: Float, val noseLength: Float,
    val tailHeight: Float, val tailLength: Float,
    val canopyAt: Float, val canopyLength: Float, val canopyWidth: Float, val canopy: Float,
    val frontWheel: Float, val rearWheel: Float,
    /** The wheel centres across, as a part of the half width. */
    val wheelB: Float,
    val wheelR: Float, val wheelW: Float,
    val openWheels: Boolean = false,
    /** Where the lights glow: front and back, as parts of the length; across, as parts of the half width. */
    val headAt: Float = 0.06f, val tailAt: Float = 0.97f, val lightB: Float = 0.62f,
    /** The driver's eye height, for the cockpit view. */
    val eye: Float = 1.1f,
)
