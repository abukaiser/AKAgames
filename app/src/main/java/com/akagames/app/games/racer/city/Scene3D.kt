package com.akagames.app.games.racer.city

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.lerp
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Which lamps a car has on. */
internal enum class Lights { Off, Normal, Brake, Reverse }

/**
 * The 3D engine shared by City Missions and Moto Rush: a camera that can face any way, polygons
 * clipped to the near plane, and smooth car meshes lit by the sun and the sky. A subclass draws its
 * own world with these and keeps one instance per screen, so the buffers are reused every frame.
 */
internal abstract class Scene3D(protected val skins: CarSkins?) {
    /** How far the camera sees, and where the haze starts. */
    protected var far = FAR
    protected var fogStart = FOG_START

    // ---- Camera ----
    protected var camX = 0f
    protected var camY = 0f
    protected var camZ = 0f
    protected var fx = 0f
    protected var fy = 1f
    protected var fz = 0f
    protected var rx = 1f
    protected var ry = 0f
    protected var ux = 0f
    protected var uy = 0f
    protected var uz = 1f
    protected var focal = 1f
    protected var cx = 0f
    protected var cy = 0f
    protected var tanHalf = 1f
    protected lateinit var pal: CityPalette
    // ---- Buffers ----
    protected val path = Path()
    protected val wx = FloatArray(16)
    protected val wy = FloatArray(16)
    protected val wz = FloatArray(16)
    protected val vx = FloatArray(24)
    protected val vy = FloatArray(24)
    protected val vz = FloatArray(24)
    protected val ox = FloatArray(24)
    protected val oy = FloatArray(24)
    protected val oz = FloatArray(24)
    // ---- Camera setup ----

    protected fun setCamera(x: Float, y: Float, z: Float, yaw: Float, pitch: Float, w: Float, h: Float, fov: Float, centerY: Float) {
        camX = x; camY = y; camZ = z
        val cp = cos(pitch)
        val sp = sin(pitch)
        fx = sin(yaw) * cp; fy = cos(yaw) * cp; fz = -sp
        rx = cos(yaw); ry = -sin(yaw)
        ux = sin(yaw) * sp; uy = cos(yaw) * sp; uz = cp
        tanHalf = kotlin.math.tan(fov / 2)
        focal = (w / 2) / tanHalf
        cx = w / 2
        cy = h * centerY
    }

    protected fun depth(x: Float, y: Float, z: Float) = (x - camX) * fx + (y - camY) * fy + (z - camZ) * fz

    /** True if a sphere at (x, y, z) of radius [r] could be on screen. */
    protected fun visible(x: Float, y: Float, z: Float, r: Float): Boolean {
        val dx = x - camX
        val dy = y - camY
        val dz = z - camZ
        val d = dx * fx + dy * fy + dz * fz
        if (d < -r || d - r > far) return false
        val lat = abs(dx * rx + dy * ry)
        return lat <= (max(d, 0f) * tanHalf) * 1.15f + r * 1.5f
    }

    /** Builds [path] from the first [n] points of wx/wy/wz, clipped at the near plane. False if nothing is left. */
    protected fun build(n: Int): Boolean {
        for (k in 0 until n) {
            val dx = wx[k] - camX
            val dy = wy[k] - camY
            val dz = wz[k] - camZ
            vx[k] = dx * rx + dy * ry
            vy[k] = dx * ux + dy * uy + dz * uz
            vz[k] = dx * fx + dy * fy + dz * fz
        }
        var m = 0
        var allIn = true
        for (k in 0 until n) if (vz[k] < NEAR) { allIn = false; break }
        if (allIn) {
            for (k in 0 until n) { ox[k] = vx[k]; oy[k] = vy[k]; oz[k] = vz[k] }
            m = n
        } else {
            for (k in 0 until n) {
                val j = (k + 1) % n
                val inK = vz[k] >= NEAR
                val inJ = vz[j] >= NEAR
                if (inK) { ox[m] = vx[k]; oy[m] = vy[k]; oz[m] = vz[k]; m++ }
                if (inK != inJ) {
                    val t = (NEAR - vz[k]) / (vz[j] - vz[k])
                    ox[m] = vx[k] + (vx[j] - vx[k]) * t
                    oy[m] = vy[k] + (vy[j] - vy[k]) * t
                    oz[m] = NEAR
                    m++
                }
            }
            if (m < 3) return false
        }
        path.reset()
        for (k in 0 until m) {
            val s = focal / oz[k]
            val px = cx + ox[k] * s
            val py = cy - oy[k] * s
            if (k == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        return true
    }

    protected fun DrawScope.fill(n: Int, color: Color) {
        if (build(n)) drawPath(path, color)
    }

    protected fun quad(x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float, x2: Float, y2: Float, z2: Float, x3: Float, y3: Float, z3: Float) {
        wx[0] = x0; wy[0] = y0; wz[0] = z0
        wx[1] = x1; wy[1] = y1; wz[1] = z1
        wx[2] = x2; wy[2] = y2; wz[2] = z2
        wx[3] = x3; wy[3] = y3; wz[3] = z3
    }

    /** A flat rectangle on the ground, axis-aligned. */
    protected fun DrawScope.groundRect(x0: Float, y0: Float, x1: Float, y1: Float, color: Color, z: Float = 0f) {
        val mx = (x0 + x1) / 2
        val my = (y0 + y1) / 2
        if (!visible(mx, my, z, hypot(x1 - x0, y1 - y0) / 2)) return
        quad(x0, y0, z, x1, y0, z, x1, y1, z, x0, y1, z)
        // Haze by the nearest edge, so a big area isn't fogged as if it were all far away.
        fill(4, hazed(color, hypot(camX.coerceIn(x0, x1) - camX, camY.coerceIn(y0, y1) - camY)))
    }

    /** A rotated rectangle on the ground: centre, heading, half length and half width. */
    protected fun DrawScope.groundBox(x: Float, y: Float, h: Float, hl: Float, hw: Float, color: Color, z: Float = 0.02f) {
        if (!visible(x, y, z, hl + hw)) return
        val f1 = sin(h); val f2 = cos(h)
        val r1 = cos(h); val r2 = -sin(h)
        quad(
            x - f1 * hl - r1 * hw, y - f2 * hl - r2 * hw, z,
            x - f1 * hl + r1 * hw, y - f2 * hl + r2 * hw, z,
            x + f1 * hl + r1 * hw, y + f2 * hl + r2 * hw, z,
            x + f1 * hl - r1 * hw, y + f2 * hl - r2 * hw, z,
        )
        fill(4, color)
    }

    protected fun fogAt(d: Float): Float {
        val t = ((d - fogStart) / (far - fogStart)).coerceIn(0f, 1f)
        return t * (2f - t) * 0.95f
    }

    protected fun hazed(c: Color, d: Float) = if (d <= fogStart) c else lerp(c, pal.haze.copy(alpha = c.alpha), fogAt(d))

    protected fun shaded(c: Color, k: Float, d: Float): Color {
        val l = k * pal.light
        return hazed(Color(c.red * l, c.green * l, c.blue * l, c.alpha), d)
    }

    protected fun DrawScope.drawSky(w: Float, h: Float) {
        // Where flat ground meets the sky, for this pitch.
        val horizon = cy - focal * (-fz) / sqrt(1f - fz * fz)
        drawRect(Brush.verticalGradient(0f to pal.skyTop, 1f to pal.skyLow, startY = horizon - h * 0.6f, endY = horizon), size = Size(w, max(0f, horizon + 2f)))
        if (pal.night) {
            // A few stars.
            for (k in 0 until 40) {
                val a = (k * 0.618034f) % 1f
                val b = (k * 0.381966f * 7f) % 1f
                val x = ((a * w * 3f - (atanYaw() / (2 * PI_F)) * w * 3f) % w + w) % w
                val y = horizon - 10f - b * h * 0.45f
                if (y > 0) drawCircle(Color.White.copy(alpha = 0.35f + 0.4f * ((k * 7) % 5) / 5f), radius = 1.2f + (k % 3) * 0.5f, center = Offset(x, y))
            }
        }
        // Distant haze band.
        drawRect(Brush.verticalGradient(0f to pal.haze.copy(alpha = 0f), 1f to pal.haze, startY = horizon - h * 0.08f, endY = horizon + 1f), topLeft = Offset(0f, horizon - h * 0.08f), size = Size(w, h * 0.08f + 2f))
        drawRect(hazed(pal.asphalt, far * 0.8f), topLeft = Offset(0f, horizon), size = Size(w, h - horizon + 1f))
    }

    protected fun atanYaw() = kotlin.math.atan2(fx, fy)
    protected fun project(x: Float, y: Float, z: Float): Offset? {
        val dx = x - camX
        val dy = y - camY
        val dz = z - camZ
        val d = dx * fx + dy * fy + dz * fz
        if (d < NEAR) return null
        val s = focal / d
        return Offset(cx + (dx * rx + dy * ry) * s, cy - (dx * ux + dy * uy + dz * uz) * s)
    }
    // ---- Cars as smooth meshes ----

    /** True when the canvas can draw coloured triangles; older phones with a GPU canvas paint flat faces instead. */
    protected var canTriangles = true
    protected var flatFaces = false
    protected var wheelSpin = 0f
    protected val plainPaint = android.graphics.Paint().apply { color = android.graphics.Color.WHITE }
    protected var sv = FloatArray(8192)
    protected var stx = FloatArray(8192)
    protected var sc = IntArray(8192)
    protected var si = ShortArray(12288)
    protected var nVert = 0
    protected var nIdx = 0
    protected var sortKeys = LongArray(2048)

    // The car being drawn: where it is and which way it faces, its colours and lights.
    protected var mx0 = 0f
    protected var my0 = 0f
    protected var mf1 = 0f
    protected var mf2 = 1f
    protected var mr1 = 1f
    protected var mr2 = 0f
    protected var paintR = 0f
    protected var paintG = 0f
    protected var paintB = 0f
    protected var roofR = 0f
    protected var roofG = 0f
    protected var roofB = 0f
    protected var carLights = Lights.Normal
    protected var carDist = 0f
    protected var skinFlat: IntArray? = null

    // One face in world space.
    protected val qx = FloatArray(4)
    protected val qy = FloatArray(4)
    protected val qz = FloatArray(4)
    protected val qnx = FloatArray(4)
    protected val qny = FloatArray(4)
    protected val qnz = FloatArray(4)
    protected val qu = FloatArray(4)
    protected val qv = FloatArray(4)

    /**
     * How far the vehicle being drawn leans to its right, in radians, about the line where it
     * touches the ground: a bike in a bend. 0 for cars.
     */
    protected var meshRoll = 0f

    /** Leans the face in qx.. by [meshRoll] about the vehicle's ground line. */
    private fun roll(count: Int) {
        val c = cos(meshRoll)
        val sn = sin(meshRoll)
        for (k in 0 until count) {
            val dx = qx[k] - mx0
            val dy = qy[k] - my0
            val a = dx * mf1 + dy * mf2
            val b = dx * mr1 + dy * mr2
            val b2 = b * c + qz[k] * sn
            qz[k] = -b * sn + qz[k] * c
            qx[k] = mx0 + mf1 * a + mr1 * b2
            qy[k] = my0 + mf2 * a + mr2 * b2
            val na = qnx[k] * mf1 + qny[k] * mf2
            val nb = qnx[k] * mr1 + qny[k] * mr2
            val nb2 = nb * c + qnz[k] * sn
            qnz[k] = -nb * sn + qnz[k] * c
            qnx[k] = mf1 * na + mr1 * nb2
            qny[k] = mf2 * na + mr2 * nb2
        }
    }

    /** For tests: paint flat faces as older phones do. */
    internal var forceFlatFaces = false

    protected fun DrawScope.prepareMeshes() {
        canTriangles = !forceFlatFaces && (android.os.Build.VERSION.SDK_INT >= 29 || !drawContext.canvas.nativeCanvas.isHardwareAccelerated)
    }

    /** One of your cars: its picture on a raised body if it has one, otherwise a town coupé in its colour. */
    protected fun DrawScope.drawPlayerCar(car: CityCar, x: Float, y: Float, h: Float, dist: Float, lights: Lights, wheelAngle: Float, spin: Float, damage: Float) {
        val skin = if (car.fromPicture) skins?.of(car) else null
        if (skin == null) {
            drawCar(x, y, h, car.length, car.width, Color(car.paint), dist, if (car.fromPicture) 4 else car.body, lights, wheelAngle, damage, spin)
            return
        }
        val m = if (dist < 40f) skin.fine else skin.coarse
        shadow(x, y, h, m.halfLength, m.halfWidth * 0.92f, dist)
        val k = if (damage > 40f) 1f - (damage - 40f) / 250f else 1f
        paintR = k; paintG = k; paintB = k
        carLights = lights
        carDist = dist
        drawMesh(m, x, y, h, wheelAngle, spin, skin)
        val sh = skin.shape
        glows(x, y, h, m.halfLength - sh.headAt * sh.length, m.halfLength - sh.tailAt * sh.length, m.halfWidth * sh.lightB, sh.sill + 0.3f, lights, dist)
    }

    /** A town car: a smooth body lit by the sun and the sky. */
    protected fun DrawScope.drawCar(
        x: Float, y: Float, h: Float, length: Float, width: Float, paint: Color, dist: Float,
        shape: Int, lights: Lights, wheelAngle: Float = 0f, damage: Float = 0f, spin: Float = 0f,
    ) {
        val m = CarMeshes.loft(shape, length, width, fine = dist < 32f)
        shadow(x, y, h, m.halfLength, m.halfWidth, dist)
        loftColours(paint, shape, damage)
        carLights = lights
        carDist = dist
        drawMesh(m, x, y, h, wheelAngle, spin, null)
        glows(x, y, h, m.halfLength, -m.halfLength, m.halfWidth - 0.3f, 0.75f, lights, dist)
    }

    protected fun loftColours(paint: Color, shape: Int, damage: Float) {
        val k = if (damage > 40f) 1f - (damage - 40f) / 300f else 1f
        paintR = paint.red * k; paintG = paint.green * k; paintB = paint.blue * k
        if (CarMeshes.blackRoof(shape)) { roofR = 0.06f; roofG = 0.065f; roofB = 0.075f } else { roofR = paintR; roofG = paintG; roofB = paintB }
    }

    /** The driver's eye height in [car]. */
    protected fun eyeHeight(car: CityCar): Float = when {
        car.fromPicture -> skins?.of(car)?.shape?.eye ?: 1.22f
        car.body == 5 -> 1.7f
        car.body == 2 -> 1.5f
        car.body == 4 -> 1.02f
        else -> 1.2f
    }

    protected fun DrawScope.drawMesh(
        m: CarMesh, x: Float, y: Float, h: Float, wheelAngle: Float, spin: Float, skin: CarSkin?,
        /** From the driver's seat: only the faces ahead of this point along the car. */
        frontOf: Float = Float.NaN,
    ) {
        mx0 = x; my0 = y
        mf1 = sin(h); mf2 = cos(h); mr1 = cos(h); mr2 = -sin(h)
        val radius = hypot(m.halfLength, m.halfWidth)
        val seat = !frontOf.isNaN()
        val near = !seat && depth(x, y, 0.7f) < radius + 1.2f
        // A canvas without triangles draws your car in a picture of its own first.
        offscreen = !canTriangles && skin != null && !near && beginOffscreen(m, x, y)
        // Close to the camera, or on a canvas without triangles: flat faces clipped at the near plane.
        flatFaces = near || (!canTriangles && !offscreen)
        skinFlat = if (skin != null) m.flat else null
        nVert = 0; nIdx = 0
        if (!seat) {
            for (f in 0 until m.fixed) meshFace(m, f)
            for (w in m.wheels) wheel(w, h, wheelAngle, spin, tread = true, face = !m.openWheels)
            flushMesh(null)
        }

        var n = 0
        for (f in m.fixed until m.faces) {
            if (seat && m.ca[f] < frontOf) continue
            val cxw = x + mf1 * m.ca[f] + mr1 * m.cb[f]
            val cyw = y + mf2 * m.ca[f] + mr2 * m.cb[f]
            val nxw = mf1 * m.fa[f] + mr1 * m.fb[f]
            val nyw = mf2 * m.fa[f] + mr2 * m.fb[f]
            if (meshRoll == 0f && (camX - cxw) * nxw + (camY - cyw) * nyw + (camZ - m.cz[f]) * m.fz[f] <= 0f) continue
            val d = (depth(cxw, cyw, m.cz[f]) - m.bias[f]).coerceAtLeast(0f) + 1f
            if (n == sortKeys.size) sortKeys = sortKeys.copyOf(n * 2)
            sortKeys[n++] = (java.lang.Float.floatToRawIntBits(d).toLong() shl 32) or f.toLong()
        }
        java.util.Arrays.sort(sortKeys, 0, n)
        for (k in n - 1 downTo 0) meshFace(m, (sortKeys[k] and 0xFFFFFFFFL).toInt())
        flushMesh(skin)

        if (m.openWheels && !seat) {
            for (w in m.wheels) wheel(w, h, wheelAngle, spin, tread = false, face = true)
            flushMesh(null)
        }
        if (offscreen) {
            offscreen = false
            val bmp = offBitmap ?: return
            drawIntoCanvas { c ->
                offSrc.set(0, 0, offW, offH)
                offDst.set(offX, offY, offX + offW, offY + offH)
                c.nativeCanvas.drawBitmap(bmp, offSrc, offDst, null)
            }
        }
    }

    protected var offscreen = false
    protected var offBitmap: android.graphics.Bitmap? = null
    protected val offCanvas = android.graphics.Canvas()
    protected val offSrc = android.graphics.Rect()
    protected val offDst = android.graphics.Rect()
    protected var offX = 0
    protected var offY = 0
    protected var offW = 0
    protected var offH = 0

    /** Sets up a cleared picture covering the car on screen. False if the car can't be framed. */
    protected fun DrawScope.beginOffscreen(m: CarMesh, x: Float, y: Float): Boolean {
        var x0 = Float.MAX_VALUE; var y0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
        for (k in 0 until 8) {
            val a = if (k and 1 == 0) -m.halfLength - 0.3f else m.halfLength + 0.3f
            val b = if (k and 2 == 0) -m.halfWidth - 0.3f else m.halfWidth + 0.3f
            val z = if (k and 4 == 0) 0f else m.height + 0.2f
            val p = project(x + mf1 * a + mr1 * b, y + mf2 * a + mr2 * b, z) ?: return false
            x0 = min(x0, p.x); y0 = min(y0, p.y); x1 = max(x1, p.x); y1 = max(y1, p.y)
        }
        offX = x0.toInt().coerceIn(0, size.width.toInt())
        offY = y0.toInt().coerceIn(0, size.height.toInt())
        offW = (x1.toInt() + 2).coerceIn(0, size.width.toInt()) - offX
        offH = (y1.toInt() + 2).coerceIn(0, size.height.toInt()) - offY
        if (offW <= 0 || offH <= 0) return false
        var bmp = offBitmap
        if (bmp == null || bmp.width < offW || bmp.height < offH) {
            bmp = android.graphics.Bitmap.createBitmap(max(offW, bmp?.width ?: 0), max(offH, bmp?.height ?: 0), android.graphics.Bitmap.Config.ARGB_8888)
            offBitmap = bmp
        }
        bmp.eraseColor(0)
        offCanvas.setBitmap(bmp)
        return true
    }

    /** Face [f] of [m], moved into the world. */
    protected fun DrawScope.meshFace(m: CarMesh, f: Int) {
        val count = m.corners[f].toInt()
        for (k in 0 until count) {
            val i = f * 4 + k
            qx[k] = mx0 + mf1 * m.pa[i] + mr1 * m.pb[i]
            qy[k] = my0 + mf2 * m.pa[i] + mr2 * m.pb[i]
            qz[k] = m.pz[i]
            qnx[k] = mf1 * m.na[i] + mr1 * m.nb[i]
            qny[k] = mf2 * m.na[i] + mr2 * m.nb[i]
            qnz[k] = m.nz[i]
            qu[k] = m.tu[i]; qv[k] = m.tv[i]
        }
        val mat = m.mat[f].toInt()
        if (flatFaces && mat == CarMat.SKIN) {
            val c = skinFlat?.get(f) ?: 0
            if (c == 0) return
            emitFlat(count, mat, c)
        } else emit(count, mat)
    }

    /** Adds the face in qx.. to the batch, or paints it straight away on a flat-face canvas. */
    protected fun DrawScope.emit(count: Int, mat: Int) {
        if (flatFaces) {
            emitFlat(count, mat, 0)
            return
        }
        if (meshRoll != 0f) roll(count)
        if (nVert + 4 > sc.size / 2) {
            sv = sv.copyOf(sv.size * 2); stx = stx.copyOf(stx.size * 2); sc = sc.copyOf(sc.size * 2)
        }
        if (nIdx + 6 > si.size) si = si.copyOf(si.size * 2)
        val base = nVert
        for (k in 0 until count) {
            val dx = qx[k] - camX
            val dy = qy[k] - camY
            val dz = qz[k] - camZ
            val vz = dx * fx + dy * fy + dz * fz
            if (vz < NEAR) { nVert = base; return }
            val s = focal / vz
            sv[nVert * 2] = cx + (dx * rx + dy * ry) * s
            sv[nVert * 2 + 1] = cy - (dx * ux + dy * uy + dz * uz) * s
            stx[nVert * 2] = qu[k]
            stx[nVert * 2 + 1] = qv[k]
            sc[nVert] = shade(mat, qnx[k], qny[k], qnz[k], qx[k], qy[k], qz[k])
            nVert++
        }
        si[nIdx++] = base.toShort(); si[nIdx++] = (base + 1).toShort(); si[nIdx++] = (base + 2).toShort()
        if (count == 4) { si[nIdx++] = base.toShort(); si[nIdx++] = (base + 2).toShort(); si[nIdx++] = (base + 3).toShort() }
    }

    /** Paints one face in a single colour, clipped at the near plane. */
    protected fun DrawScope.emitFlat(count: Int, mat: Int, skinColor: Int) {
        if (meshRoll != 0f) roll(count)
        var ax = 0f; var ay = 0f; var az = 0f; var nx = 0f; var ny = 0f; var nz = 0f
        for (k in 0 until count) {
            wx[k] = qx[k]; wy[k] = qy[k]; wz[k] = qz[k]
            ax += qx[k]; ay += qy[k]; az += qz[k]; nx += qnx[k]; ny += qny[k]; nz += qnz[k]
        }
        val l = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-6f)
        val lit = shade(mat, nx / l, ny / l, nz / l, ax / count, ay / count, az / count)
        val argb = if (mat == CarMat.SKIN) {
            val k = (lit and 0xFF) / 255f
            (0xFF shl 24) or (((skinColor shr 16 and 0xFF) * k).toInt() shl 16) or (((skinColor shr 8 and 0xFF) * k).toInt() shl 8) or ((skinColor and 0xFF) * k).toInt()
        } else lit
        if (build(count)) drawPath(path, Color(argb))
    }

    protected fun DrawScope.flushMesh(skin: CarSkin?) {
        if (nIdx > 0) {
            val verts = nVert * 2
            if (offscreen) {
                offCanvas.save()
                offCanvas.translate(-offX.toFloat(), -offY.toFloat())
                offCanvas.drawVertices(
                    android.graphics.Canvas.VertexMode.TRIANGLES, verts, sv, 0,
                    if (skin != null) stx else null, 0, sc, 0, si, 0, nIdx, skin?.paint ?: plainPaint,
                )
                offCanvas.restore()
            } else drawIntoCanvas { c ->
                c.nativeCanvas.drawVertices(
                    android.graphics.Canvas.VertexMode.TRIANGLES, verts, sv, 0,
                    if (skin != null) stx else null, 0, sc, 0, si, 0, nIdx, skin?.paint ?: plainPaint,
                )
            }
        }
        nVert = 0
        nIdx = 0
    }

    /** A wheel: the tread, then (when it faces the camera) the tyre wall and a five-spoke rim. */
    protected fun DrawScope.wheel(w: WheelSpot, h: Float, steer: Float, spin: Float, tread: Boolean, face: Boolean) {
        val wcx = mx0 + mf1 * w.a + mr1 * w.b
        val wcy = my0 + mf2 * w.a + mr2 * w.b
        val r = w.radius
        if (carDist > 70f) return
        val hh = h + if (w.steers) steer else 0f
        val fx1 = sin(hh); val fy1 = cos(hh)
        val ax1 = cos(hh); val ay1 = -sin(hh)
        val side = if (w.b >= 0f) 1f else -1f
        val half = w.width / 2
        val segs = if (flatFaces || carDist > 30f) 8 else 12
        if (tread) {
            for (k in 0 until segs) {
                val t0 = k * 2 * PI_F / segs
                val t1 = (k + 1) * 2 * PI_F / segs
                val tm = (t0 + t1) / 2
                val nx = fx1 * sin(tm); val ny = fy1 * sin(tm); val nz = cos(tm)
                if (meshRoll == 0f && (camX - wcx - nx * r) * nx + (camY - wcy - ny * r) * ny + (camZ - r - nz * r) * nz <= 0f) continue
                for (q in 0 until 4) {
                    val t = if (q == 0 || q == 3) t0 else t1
                    val s = if (q < 2) -half else half
                    qx[q] = wcx + fx1 * r * sin(t) + ax1 * s
                    qy[q] = wcy + fy1 * r * sin(t) + ay1 * s
                    qz[q] = r + r * cos(t)
                    qnx[q] = fx1 * sin(t); qny[q] = fy1 * sin(t); qnz[q] = cos(t)
                }
                emit(4, CarMat.TYRE)
            }
            // The inner wall, seen across the car.
            val ix = wcx - ax1 * side * half
            val iy = wcy - ay1 * side * half
            val inx = -ax1 * side
            val iny = -ay1 * side
            if ((camX - ix) * inx + (camY - iy) * iny > 0f) {
                for (k in 0 until segs) {
                    val t0 = k * 2 * PI_F / segs
                    val t1 = (k + 1) * 2 * PI_F / segs
                    qx[0] = ix; qy[0] = iy; qz[0] = r
                    qx[1] = ix + fx1 * r * sin(t0); qy[1] = iy + fy1 * r * sin(t0); qz[1] = r + r * cos(t0)
                    qx[2] = ix + fx1 * r * sin(t1); qy[2] = iy + fy1 * r * sin(t1); qz[2] = r + r * cos(t1)
                    for (q in 0 until 3) { qnx[q] = inx; qny[q] = iny; qnz[q] = 0f }
                    emit(3, CarMat.SIDEWALL)
                }
            }
        }
        if (!face) return
        val ox = wcx + ax1 * side * half
        val oy = wcy + ay1 * side * half
        val nx = ax1 * side
        val ny = ay1 * side
        if ((camX - ox) * nx + (camY - oy) * ny <= 0f) return
        val rim = r * 0.66f
        val lip = rim * 0.86f
        fun ring(r0: Float, r1: Float, inset: Float, mat: Int) {
            for (k in 0 until segs) {
                val t0 = k * 2 * PI_F / segs + spin
                val t1 = (k + 1) * 2 * PI_F / segs + spin
                for (q in 0 until 4) {
                    val t = if (q == 0 || q == 3) t0 else t1
                    val rr = if (q < 2) r0 else r1
                    qx[q] = ox + fx1 * rr * sin(t) - nx * inset
                    qy[q] = oy + fy1 * rr * sin(t) - ny * inset
                    qz[q] = r + rr * cos(t)
                    qnx[q] = nx; qny[q] = ny; qnz[q] = 0f
                }
                emit(4, mat)
            }
        }
        ring(r, rim, 0f, CarMat.SIDEWALL)
        ring(rim, lip, 0.01f, CarMat.RIM)
        val spokes = 10
        for (k in 0 until spokes) {
            val t0 = k * 2 * PI_F / spokes + spin
            val t1 = (k + 1) * 2 * PI_F / spokes + spin
            qx[0] = ox - nx * 0.04f; qy[0] = oy - ny * 0.04f; qz[0] = r
            qx[1] = ox + fx1 * lip * sin(t0) - nx * 0.02f; qy[1] = oy + fy1 * lip * sin(t0) - ny * 0.02f; qz[1] = r + lip * cos(t0)
            qx[2] = ox + fx1 * lip * sin(t1) - nx * 0.02f; qy[2] = oy + fy1 * lip * sin(t1) - ny * 0.02f; qz[2] = r + lip * cos(t1)
            for (q in 0 until 3) { qnx[q] = nx; qny[q] = ny; qnz[q] = 0f }
            emit(3, if (k % 2 == 0) CarMat.RIM else CarMat.GAP)
        }
    }

    /**
     * The colour of a car's surface at a point: sun and sky light, a mirror of the sky that grows at
     * glancing angles, and a sharp highlight. Pictures only take the shading, as a grey.
     */
    protected fun shade(mat: Int, nx: Float, ny: Float, nz: Float, px: Float, py: Float, pz: Float): Int {
        var vx = camX - px
        var vy = camY - py
        var vz = camZ - pz
        val vl = sqrt(vx * vx + vy * vy + vz * vz).coerceAtLeast(1e-4f)
        vx /= vl; vy /= vl; vz /= vl
        val ndv = (nx * vx + ny * vy + nz * vz).coerceIn(0f, 1f)
        val ndl = (nx * SUN_X + ny * SUN_Y + nz * SUN_Z).coerceAtLeast(0f)
        val light = pal.light
        if (mat == CarMat.SKIN) {
            val k = ((0.5f * nz.coerceAtLeast(0f) + 0.5f * ndl) / (0.5f + 0.5f * SUN_Z)).coerceIn(0.32f, 1f)
            val lv = (k * max(light, 0.62f) * paintR).coerceIn(0f, 1f)
            val g = (lv * 255f).toInt()
            return (0xFF shl 24) or (g shl 16) or (g shl 8) or g
        }
        // Half-way vector for the highlight.
        var hx = SUN_X + vx
        var hy = SUN_Y + vy
        var hz = SUN_Z + vz
        val hl = sqrt(hx * hx + hy * hy + hz * hz).coerceAtLeast(1e-4f)
        hx /= hl; hy /= hl; hz /= hl
        val ndh = (nx * hx + ny * hy + nz * hz).coerceAtLeast(0f)
        val h2 = ndh * ndh; val h4 = h2 * h2; val h8 = h4 * h4; val h16 = h8 * h8; val h32 = h16 * h16; val h64 = h32 * h32
        // What the surface mirrors: sky above the horizon, dark street below.
        val rz = 2f * ndv * nz - vz
        val er: Float; val eg: Float; val eb: Float
        if (rz > 0f) {
            val t = (rz * 1.4f).coerceAtMost(1f)
            er = pal.skyLow.red + (pal.skyTop.red - pal.skyLow.red) * t
            eg = pal.skyLow.green + (pal.skyTop.green - pal.skyLow.green) * t
            eb = pal.skyLow.blue + (pal.skyTop.blue - pal.skyLow.blue) * t
        } else {
            er = 0.16f * light; eg = 0.17f * light; eb = 0.19f * light
        }
        val g1 = 1f - ndv
        val g2 = g1 * g1
        var r: Float; var g: Float; var b: Float
        when (mat) {
            CarMat.PAINT, CarMat.ROOF -> {
                val br = if (mat == CarMat.PAINT) paintR else roofR
                val bg = if (mat == CarMat.PAINT) paintG else roofG
                val bb = if (mat == CarMat.PAINT) paintB else roofB
                val diff = (0.36f + 0.22f * nz + 0.62f * ndl) * light
                val fres = 0.05f + 0.6f * g2 * g2
                r = br * diff + (er - br * diff) * fres
                g = bg * diff + (eg - bg * diff) * fres
                b = bb * diff + (eb - bb * diff) * fres
                val spec = (h64 * 1.1f + h8 * 0.1f) * light
                r += spec; g += spec; b += spec
            }
            CarMat.GLASS -> {
                val fres = 0.22f + 0.65f * g2
                r = 0.04f + (er - 0.04f) * fres
                g = 0.055f + (eg - 0.055f) * fres
                b = 0.075f + (eb - 0.075f) * fres
                val spec = h64 * 1.4f * light
                r += spec; g += spec; b += spec
            }
            CarMat.TRIM -> {
                val d = (0.5f + 0.5f * ndl) * light
                val spec = h16 * 0.14f * light
                r = 0.085f * d + spec; g = 0.09f * d + spec; b = 0.1f * d + spec
            }
            CarMat.UNDER -> { r = 0.035f; g = 0.037f; b = 0.04f }
            CarMat.HEAD -> when (carLights) {
                Lights.Off -> { r = 0.55f * light + 0.1f; g = 0.58f * light + 0.1f; b = 0.62f * light + 0.1f }
                else -> { r = 0.93f; g = 0.96f; b = 1f }
            }
            CarMat.TAIL -> when (carLights) {
                Lights.Brake -> { r = 1f; g = 0.14f; b = 0.12f }
                Lights.Reverse -> { r = 0.95f; g = 0.93f; b = 0.9f }
                Lights.Off -> { r = 0.32f; g = 0.04f; b = 0.05f }
                else -> if (pal.night || light < 0.8f) { r = 0.8f; g = 0.08f; b = 0.08f } else { r = 0.55f; g = 0.05f; b = 0.06f }
            }
            CarMat.SIGN -> { r = 1f; g = 0.94f; b = 0.68f }
            CarMat.TYRE -> { val d = (0.45f + 0.55f * ndl) * light; r = 0.06f * d; g = 0.062f * d; b = 0.068f * d }
            CarMat.SIDEWALL -> { val d = (0.5f + 0.5f * ndl) * light; r = 0.1f * d; g = 0.1f * d; b = 0.11f * d }
            CarMat.RIM -> {
                val d = (0.4f + 0.6f * ndl) * light
                r = 0.7f * d + er * 0.3f + h32 * light
                g = 0.72f * d + eg * 0.3f + h32 * light
                b = 0.75f * d + eb * 0.3f + h32 * light
            }
            else -> { r = 0.05f; g = 0.05f; b = 0.055f }
        }
        if (carDist > fogStart && mat != CarMat.HEAD && mat != CarMat.TAIL) {
            val t = fogAt(carDist)
            r += (pal.haze.red - r) * t; g += (pal.haze.green - g) * t; b += (pal.haze.blue - b) * t
        }
        return (0xFF shl 24) or ((r.coerceIn(0f, 1f) * 255f).toInt() shl 16) or ((g.coerceIn(0f, 1f) * 255f).toInt() shl 8) or (b.coerceIn(0f, 1f) * 255f).toInt()
    }

    /** Soft glows round the head and tail lights: [aFront] and [aBack] along the car, [b] out to each side. */
    protected fun DrawScope.glows(x: Float, y: Float, h: Float, aFront: Float, aBack: Float, b: Float, z: Float, lights: Lights, dist: Float) {
        if (dist > 110f || lights == Lights.Off) return
        val dusk = pal.night || pal.light < 0.8f
        val f1 = sin(h); val f2 = cos(h)
        val r1 = cos(h); val r2 = -sin(h)
        val alongCam = (camX - x) * f1 + (camY - y) * f2
        val front = alongCam > 0
        if (front && !dusk) return
        if (!front && !dusk && lights != Lights.Brake) return
        val a = if (front) aFront else aBack
        val col = when {
            front -> Color(0xFFFFF6D5)
            lights == Lights.Brake -> Color(0xFFFF2A2A)
            lights == Lights.Reverse -> Color(0xFFF5F5F5)
            else -> Color(0xFFB71C1C)
        }
        for (side in floatArrayOf(-1f, 1f)) {
            val px = x + f1 * a + r1 * b * side
            val py = y + f2 * a + r2 * b * side
            val c = project(px, py, z) ?: continue
            val s = focal / max(depth(px, py, z), NEAR)
            val rad = max(2f, (if (front) 0.8f else 0.42f) * s)
            drawCircle(Brush.radialGradient(listOf(col.copy(alpha = if (pal.night) 0.5f else 0.34f), col.copy(alpha = 0f)), center = c, radius = rad), radius = rad, center = c)
        }
    }

    protected fun DrawScope.shadow(x: Float, y: Float, h: Float, hl: Float, hw: Float, dist: Float) {
        if (dist > 120f) return
        val a = if (pal.night) 0.13f else 0.1f
        groundBox(x + 0.12f, y - 0.1f, h, hl + 0.35f, hw + 0.3f, Color.Black.copy(alpha = a), 0.04f)
        groundBox(x + 0.1f, y - 0.08f, h, hl + 0.1f, hw + 0.08f, Color.Black.copy(alpha = a), 0.045f)
        groundBox(x + 0.08f, y - 0.06f, h, hl - 0.2f, hw - 0.15f, Color.Black.copy(alpha = a * 1.5f), 0.05f)
    }

    /** An oriented box from a0..a1 along the heading, b0..b1 across, z0..z1 up. */
    protected fun DrawScope.box(
        x: Float, y: Float, h: Float, a0: Float, a1: Float, b0: Float, b1: Float, z0: Float, z1: Float,
        color: Color, dist: Float, front: Float = 0f,
    ) {
        val f1 = sin(h); val f2 = cos(h)
        val r1 = cos(h); val r2 = -sin(h)
        fun px(a: Float, b: Float) = x + f1 * a + r1 * b
        fun py(a: Float, b: Float) = y + f2 * a + r2 * b
        val toCamX = camX - x
        val toCamY = camY - y
        // Front and back.
        val alongCam = toCamX * f1 + toCamY * f2
        val acrossCam = toCamX * r1 + toCamY * r2
        val k = shadeFor(f1, f2)
        if (alongCam > a1) {
            quad(px(a1, b0), py(a1, b0), z0, px(a1, b1), py(a1, b1), z0, px(a1 - front, b1), py(a1 - front, b1), z1, px(a1 - front, b0), py(a1 - front, b0), z1)
            fill(4, shaded(color, k, dist))
        } else if (alongCam < a0) {
            quad(px(a0, b0), py(a0, b0), z0, px(a0, b1), py(a0, b1), z0, px(a0, b1), py(a0, b1), z1, px(a0, b0), py(a0, b0), z1)
            fill(4, shaded(color, shadeFor(-f1, -f2), dist))
        }
        if (acrossCam > b1) {
            quad(px(a0, b1), py(a0, b1), z0, px(a1, b1), py(a1, b1), z0, px(a1 - front, b1), py(a1 - front, b1), z1, px(a0, b1), py(a0, b1), z1)
            fill(4, shaded(color, shadeFor(r1, r2), dist))
        } else if (acrossCam < b0) {
            quad(px(a0, b0), py(a0, b0), z0, px(a1, b0), py(a1, b0), z0, px(a1 - front, b0), py(a1 - front, b0), z1, px(a0, b0), py(a0, b0), z1)
            fill(4, shaded(color, shadeFor(-r1, -r2), dist))
        }
        if (camZ > z1) {
            quad(px(a0, b0), py(a0, b0), z1, px(a1 - front, b0), py(a1 - front, b0), z1, px(a1 - front, b1), py(a1 - front, b1), z1, px(a0, b1), py(a0, b1), z1)
            fill(4, shaded(color.lighter(0.06f), SHADE_ROOF, dist))
        }
    }

    protected fun DrawScope.sideBand(x: Float, y: Float, h: Float, a0: Float, a1: Float, hw: Float, z0: Float, z1: Float, color: Color, dist: Float) {
        val f1 = sin(h); val f2 = cos(h)
        val r1 = cos(h); val r2 = -sin(h)
        val acrossCam = (camX - x) * r1 + (camY - y) * r2
        val b = if (acrossCam > 0) hw + 0.02f else -hw - 0.02f
        quad(
            x + f1 * a0 + r1 * b, y + f2 * a0 + r2 * b, z0,
            x + f1 * a1 + r1 * b, y + f2 * a1 + r2 * b, z0,
            x + f1 * a1 + r1 * b, y + f2 * a1 + r2 * b, z1,
            x + f1 * a0 + r1 * b, y + f2 * a0 + r2 * b, z1,
        )
        fill(4, if (pal.night) hazed(color, dist) else shaded(color, 1f, dist))
    }

    /** Head and tail lights on whichever end faces the camera. */
    protected fun DrawScope.endLights(x: Float, y: Float, h: Float, hl: Float, hw: Float, z: Float, lights: Lights, dist: Float) {
        if (lights == Lights.Off && !pal.night) return
        if (dist > 110f) return
        val f1 = sin(h); val f2 = cos(h)
        val r1 = cos(h); val r2 = -sin(h)
        val alongCam = (camX - x) * f1 + (camY - y) * f2
        val front = alongCam > 0
        val a = if (front) hl + 0.02f else -hl - 0.02f
        val col = when {
            lights == Lights.Off -> return
            front -> Color(0xFFFFF6D5)
            lights == Lights.Brake -> Color(0xFFFF2A2A)
            lights == Lights.Reverse -> Color(0xFFF5F5F5)
            else -> Color(0xFF9A1B1B)
        }
        for (side in floatArrayOf(-1f, 1f)) {
            val b0 = side * (hw - 0.12f)
            val b1 = side * (hw - 0.48f)
            quad(
                x + f1 * a + r1 * b0, y + f2 * a + r2 * b0, z - 0.1f,
                x + f1 * a + r1 * b1, y + f2 * a + r2 * b1, z - 0.1f,
                x + f1 * a + r1 * b1, y + f2 * a + r2 * b1, z + 0.08f,
                x + f1 * a + r1 * b0, y + f2 * a + r2 * b0, z + 0.08f,
            )
            fill(4, col)
            val glowOn = pal.night || pal.light < 0.8f || lights == Lights.Brake
            if (glowOn) {
                val c = project(x + f1 * a + r1 * (b0 + b1) / 2, y + f2 * a + r2 * (b0 + b1) / 2, z) ?: continue
                val s = focal / max(depth(x, y, z), NEAR)
                val r = (if (front) 0.9f else 0.6f) * s
                drawCircle(Brush.radialGradient(listOf(col.copy(alpha = if (pal.night) 0.55f else 0.35f), col.copy(alpha = 0f)), center = c, radius = max(2f, r)), radius = max(2f, r), center = c)
            }
        }
    }

    protected fun shadeFor(nx: Float, ny: Float): Float {
        // Sun from the south-east.
        val d = nx * 0.45f - ny * 0.6f
        return (0.74f + d * 0.28f).coerceIn(0.6f, 1f)
    }

}
