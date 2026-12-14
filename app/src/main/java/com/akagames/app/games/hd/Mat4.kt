package com.akagames.app.games.hd

import kotlin.math.cos
import kotlin.math.sin

/**
 * Small 4×4 matrix helpers, column-major as Filament wants them. Positions come in the game's
 * frame (x right, y ahead, z up); Filament's is x right, y up, z towards the viewer.
 */
internal object Mat4 {
    /**
     * A model placed at game point ([x], [y], [z]), heading [heading] (radians clockwise from
     * ahead), leaning [roll] radians to its right, pitched [pitch] radians nose up, scaled by [scale].
     */
    fun place(out: FloatArray, x: Float, y: Float, z: Float, heading: Float, roll: Float = 0f, pitch: Float = 0f, scale: Float = 1f) {
        // R = Ry(-heading) · Rz(-roll) · Rx(pitch)
        val cy = cos(-heading); val sy = sin(-heading)
        val cz = cos(-roll); val sz = sin(-roll)
        val cx = cos(pitch); val sx = sin(pitch)
        // Rz · Rx
        val a00 = cz; val a01 = -sz * cx; val a02 = sz * sx
        val a10 = sz; val a11 = cz * cx; val a12 = -cz * sx
        val a20 = 0f; val a21 = sx; val a22 = cx
        // Ry · (Rz · Rx)
        val r00 = cy * a00 + sy * a20; val r01 = cy * a01 + sy * a21; val r02 = cy * a02 + sy * a22
        val r10 = a10; val r11 = a11; val r12 = a12
        val r20 = -sy * a00 + cy * a20; val r21 = -sy * a01 + cy * a21; val r22 = -sy * a02 + cy * a22
        out[0] = r00 * scale; out[1] = r10 * scale; out[2] = r20 * scale; out[3] = 0f
        out[4] = r01 * scale; out[5] = r11 * scale; out[6] = r21 * scale; out[7] = 0f
        out[8] = r02 * scale; out[9] = r12 * scale; out[10] = r22 * scale; out[11] = 0f
        out[12] = x; out[13] = z; out[14] = -y; out[15] = 1f
    }

    /** A turn of [angle] radians about the up axis, as used for the far hills and the sky. */
    fun turnY(out: FloatArray, angle: Float) {
        val c = cos(angle); val s = sin(angle)
        out.fill(0f)
        out[0] = c; out[2] = -s
        out[5] = 1f
        out[8] = s; out[10] = c
        out[15] = 1f
    }

    /** out = a · b. [out] may not be [a] or [b]. */
    fun multiply(out: FloatArray, a: FloatArray, b: FloatArray) {
        for (c in 0 until 4) for (r in 0 until 4) {
            var sum = 0f
            for (k in 0 until 4) sum += a[k * 4 + r] * b[c * 4 + k]
            out[c * 4 + r] = sum
        }
    }

    /** The inverse of a rotation-and-translation matrix (no scale). */
    fun invertRigid(out: FloatArray, m: FloatArray) {
        // Transpose the rotation.
        out[0] = m[0]; out[1] = m[4]; out[2] = m[8]; out[3] = 0f
        out[4] = m[1]; out[5] = m[5]; out[6] = m[9]; out[7] = 0f
        out[8] = m[2]; out[9] = m[6]; out[10] = m[10]; out[11] = 0f
        val tx = m[12]; val ty = m[13]; val tz = m[14]
        out[12] = -(out[0] * tx + out[4] * ty + out[8] * tz)
        out[13] = -(out[1] * tx + out[5] * ty + out[9] * tz)
        out[14] = -(out[2] * tx + out[6] * ty + out[10] * tz)
        out[15] = 1f
    }

    /** A turn of [angle] radians about the model's own x axis (a wheel's axle). */
    fun spinX(out: FloatArray, angle: Float) {
        val c = cos(angle); val s = sin(angle)
        out.fill(0f)
        out[0] = 1f
        out[5] = c; out[6] = s
        out[9] = -s; out[10] = c
        out[15] = 1f
    }

    /** A turn of [angle] radians about the model's own z axis (a dial's needle, a steering wheel). */
    fun spinZ(out: FloatArray, angle: Float) {
        val c = cos(angle); val s = sin(angle)
        out.fill(0f)
        out[0] = c; out[1] = s
        out[4] = -s; out[5] = c
        out[10] = 1f
        out[15] = 1f
    }
}
