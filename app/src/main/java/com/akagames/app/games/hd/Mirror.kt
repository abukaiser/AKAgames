package com.akagames.app.games.hd

import com.google.android.filament.Camera
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.Scene
import com.google.android.filament.View
import com.google.android.filament.Viewport
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * A mirror that works: the scene as seen in a flat piece of glass, drawn into the part of the
 * screen where that glass is.
 *
 * The glass is marked in a model by an empty node whose X and Y axes span half its width and height
 * and whose Z faces the viewer. Each frame [place] finds where the glass is on screen, puts a
 * camera at the viewer's eye reflected in it, looking out through the glass, and draws that view
 * flipped left to right, as a mirror shows it. Only what is on [LAYER_WORLD] is seen in it: put the
 * viewer's own car on [LAYER_OWN] so it doesn't fill the mirror.
 */
internal class Mirror(private val engine: Engine, scene: Scene, like: View) {
    private val entity = EntityManager.get().create()
    private val camera: Camera = engine.createCamera(entity)
    val view: View = engine.createView().apply {
        this.scene = scene
        this.camera = this@Mirror.camera
        colorGrading = like.colorGrading
        antiAliasing = View.AntiAliasing.NONE
        setShadowingEnabled(false)
        setFrontFaceWindingInverted(true) // flipped left to right, so the faces turn round too
        setVisibleLayers(LAYERS, LAYER_WORLD)
    }

    private val view4 = DoubleArray(16)
    private val proj4 = DoubleArray(16)
    private val model = DoubleArray(16)
    private val frustum = DoubleArray(16)
    private val sx = DoubleArray(4)
    private val sy = DoubleArray(4)

    /**
     * Places the mirror whose glass has the world transform [glass] (column-major), seen through
     * [main] on a [width] by [height] screen. Returns false if it is not in sight, when it should
     * not be drawn this frame. [eyeAbove] is how far the eye is above where the mirror is aimed
     * at, in metres: the reflection is taken from that lower point, as if the mirror were tipped up
     * for a rider sitting tall, so it still shows the road behind rather than the tarmac close by.
     */
    fun place(glass: FloatArray, main: Camera, width: Int, height: Int, eyeAbove: Float = 0f): Boolean {
        val cx = glass[12].toDouble(); val cy = glass[13].toDouble(); val cz = glass[14].toDouble()
        val ax = glass[0].toDouble(); val ay = glass[1].toDouble(); val az = glass[2].toDouble()
        val bx = glass[4].toDouble(); val by = glass[5].toDouble(); val bz = glass[6].toDouble()
        var nx = glass[8].toDouble(); var ny = glass[9].toDouble(); var nz = glass[10].toDouble()
        val nl = sqrt(nx * nx + ny * ny + nz * nz)
        if (nl < 1e-6) return false
        nx /= nl; ny /= nl; nz /= nl
        main.getModelMatrix(model)
        val ex = model[12]; val ey = model[13] - eyeAbove; val ez = model[14]
        // How far in front of the glass the eye is: behind it, the mirror is not seen.
        val d = (ex - cx) * nx + (ey - cy) * ny + (ez - cz) * nz
        if (d <= 0.01) return false

        // Where the glass's corners are on screen; the mirror is drawn in the rectangle inside them.
        main.getViewMatrix(view4)
        main.getProjectionMatrix(proj4)
        for (k in 0 until 4) {
            val su = if (k == 0 || k == 3) -1.0 else 1.0 // left, right, right, left
            val sv = if (k < 2) -1.0 else 1.0 // bottom, bottom, top, top
            val px = cx + ax * su + bx * sv
            val py = cy + ay * su + by * sv
            val pz = cz + az * su + bz * sv
            // Into the camera's frame, then onto the screen.
            val vx = view4[0] * px + view4[4] * py + view4[8] * pz + view4[12]
            val vy = view4[1] * px + view4[5] * py + view4[9] * pz + view4[13]
            val vz = view4[2] * px + view4[6] * py + view4[10] * pz + view4[14]
            val cxp = proj4[0] * vx + proj4[4] * vy + proj4[8] * vz + proj4[12]
            val cyp = proj4[1] * vx + proj4[5] * vy + proj4[9] * vz + proj4[13]
            val w = proj4[3] * vx + proj4[7] * vy + proj4[11] * vz + proj4[15]
            if (w <= 1e-4) return false
            sx[k] = (cxp / w * 0.5 + 0.5) * width
            sy[k] = (cyp / w * 0.5 + 0.5) * height
        }
        val left = max(sx[0], sx[3]).coerceIn(0.0, width.toDouble())
        val right = min(sx[1], sx[2]).coerceIn(0.0, width.toDouble())
        val bottom = max(sy[0], sy[1]).coerceIn(0.0, height.toDouble())
        val top = min(sy[2], sy[3]).coerceIn(0.0, height.toDouble())
        if (right - left < MIN_PIXELS || top - bottom < MIN_PIXELS) return false
        view.viewport = Viewport(left.toInt(), bottom.toInt(), (right - left).toInt(), (top - bottom).toInt())

        // The eye reflected in the glass, looking out through it (along the glass's facing).
        val rx = ex - 2 * d * nx; val ry = ey - 2 * d * ny; val rz = ez - 2 * d * nz
        var ux = bx; var uy = by; var uz = bz
        // Across: facing x up; then up again, square to both.
        var sxx = ny * uz - nz * uy; var syy = nz * ux - nx * uz; var szz = nx * uy - ny * ux
        val sl = sqrt(sxx * sxx + syy * syy + szz * szz)
        if (sl < 1e-6) return false
        sxx /= sl; syy /= sl; szz /= sl
        ux = syy * nz - szz * ny; uy = szz * nx - sxx * nz; uz = sxx * ny - syy * nx
        model.fill(0.0)
        model[0] = sxx; model[1] = syy; model[2] = szz
        model[4] = ux; model[5] = uy; model[6] = uz
        model[8] = -nx; model[9] = -ny; model[10] = -nz // a camera looks down its -Z
        model[12] = rx; model[13] = ry; model[14] = rz; model[15] = 1.0
        camera.setModelMatrix(model)

        // The frustum just through the glass, which lies at the near plane.
        var l = Double.MAX_VALUE; var r = -Double.MAX_VALUE; var b = Double.MAX_VALUE; var t = -Double.MAX_VALUE
        for (su in doubleArrayOf(-1.0, 1.0)) for (sv in doubleArrayOf(-1.0, 1.0)) {
            val qx = cx + ax * su + bx * sv - rx
            val qy = cy + ay * su + by * sv - ry
            val qz = cz + az * su + bz * sv - rz
            val x = qx * sxx + qy * syy + qz * szz
            val y = qx * ux + qy * uy + qz * uz
            l = min(l, x); r = max(r, x); b = min(b, y); t = max(t, y)
        }
        val near = d
        val far = FAR
        frustum.fill(0.0)
        // Flipped left to right, as a mirror is.
        frustum[0] = -2 * near / (r - l)
        frustum[5] = 2 * near / (t - b)
        frustum[8] = -(r + l) / (r - l)
        frustum[9] = (t + b) / (t - b)
        frustum[10] = -(far + near) / (far - near)
        frustum[11] = -1.0
        frustum[14] = -2 * far * near / (far - near)
        camera.setCustomProjection(frustum, near, far)
        camera.setExposure(main.aperture, main.shutterSpeed, main.sensitivity)
        return true
    }

    fun destroy() {
        engine.destroyView(view)
        engine.destroyCameraComponent(entity)
        EntityManager.get().destroy(entity)
    }

    companion object {
        /** The layers seen in the main view: the world, and the viewer's own car. */
        const val LAYER_WORLD = 0x1
        const val LAYER_OWN = 0x2
        const val LAYERS = LAYER_WORLD or LAYER_OWN
        private const val FAR = 1500.0
        private const val MIN_PIXELS = 6.0
    }
}
