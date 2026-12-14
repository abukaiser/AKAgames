package com.akagames.app.games.moto

import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * Where things stand along the road: tunnels, bridges, the checkpoint gantry and what grows or
 * stands at each roadside slot. Both renderers, the classic one and the 3D one, ask this, so the
 * ride passes the same things whichever draws it.
 */
internal object MotoCourse {
    const val TUNNEL_EVERY = 1400f
    const val TUNNEL_LENGTH = 170f
    const val BRIDGE_EVERY = 900f
    /** A roadside slot every this many metres, on each side. */
    const val SLOT = 10f

    // What stands at a roadside slot.
    const val NOTHING = 0
    const val PINE = 10
    const val TREE = 11
    const val HOUSE = 12
    const val POLE = 13
    const val SNOWPINE = 14
    const val ROCK = 15
    const val CABIN = 16
    const val TOWER = 17
    const val LAMP = 18
    const val CACTUS = 19
    const val PALM = 20

    /** The guard rail's distance from the centre line. */
    const val RAIL = MotoSim.ROAD_HALF + MotoSim.SHOULDER + 0.4f

    fun hash(a: Int, b: Int): Int {
        var h = a * 374761393 + b * 668265263
        h = (h xor (h ushr 13)) * 1274126177
        return (h xor (h ushr 16)) and 0x7FFFFFFF
    }

    /** The start of the tunnel at [s], or null. Desert only, after the first kilometre. */
    fun tunnelAt(scene: MotoScene, s: Float): Float? {
        if (scene != MotoScene.Desert) return null
        val k = floor(s / TUNNEL_EVERY).toInt()
        for (j in k - 1..k) {
            if (j < 1 || hash(j, 41) % 3 == 0) continue
            val start = j * TUNNEL_EVERY + 300f
            if (s >= start && s <= start + TUNNEL_LENGTH) return start
        }
        return null
    }

    /** Calls [out] with the start of each tunnel that overlaps [s0]..[s1]. */
    inline fun tunnelsIn(scene: MotoScene, s0: Float, s1: Float, out: (Float) -> Unit) {
        if (scene != MotoScene.Desert) return
        val k0 = floor(s0 / TUNNEL_EVERY).toInt() - 1
        val k1 = floor(s1 / TUNNEL_EVERY).toInt()
        for (j in k0..k1) {
            if (j < 1 || hash(j, 41) % 3 == 0) continue
            val start = j * TUNNEL_EVERY + 300f
            if (start + TUNNEL_LENGTH >= s0 && start <= s1) out(start)
        }
    }

    /** Calls [out] with where each bridge over the road stands in [s0]..[s1]. Countryside and snow only. */
    inline fun bridgesIn(scene: MotoScene, s0: Float, s1: Float, out: (Float) -> Unit) {
        if (scene != MotoScene.Countryside && scene != MotoScene.Snow) return
        val k0 = floor(s0 / BRIDGE_EVERY).toInt()
        for (k in k0..floor(s1 / BRIDGE_EVERY).toInt()) {
            if (k < 1 || hash(k, 51) % 2 == 0) continue
            val bs = k * BRIDGE_EVERY + 200f
            if (bs in s0..s1) out(bs)
        }
    }

    /** True if roadside slot [k] is cleared for a tunnel starting at [tunnelFrom] (NaN for none). */
    fun clearedForTunnel(k: Int, tunnelFrom: Float): Boolean {
        val a = k * SLOT
        return tunnelFrom.isFinite() && a > tunnelFrom - 30f && a < tunnelFrom + TUNNEL_LENGTH + 5f
    }

    /** The hash that decides roadside slot [k] on [side] (-1 left, 1 right). */
    fun slotHash(scene: MotoScene, k: Int, side: Int) = hash(k, side + 5 + scene.ordinal * 7)

    /** What stands at roadside slot [k] on [side], given its [slotHash]. */
    fun slotKind(scene: MotoScene, k: Int, side: Int, hsh: Int) = roadsideKind(scene, hsh % 100, side, k * SLOT)

    /** Where along the road the thing at slot [k] stands. */
    fun slotS(k: Int, hsh: Int) = k * SLOT + (hsh shr 4) % 6

    /** How far from the centre line the thing at a slot stands, on [side]. */
    fun slotD(kind: Int, side: Int, hsh: Int): Float {
        val off = RAIL + 3f + (hsh shr 8) % 1600 / 100f
        return side * when (kind) {
            LAMP -> RAIL + 1.2f
            TOWER -> RAIL + 8f + (hsh shr 8) % 800 / 100f
            else -> off
        }
    }

    /** What stands at a roadside slot, from a number 0..99. [NOTHING] for nothing. */
    fun roadsideKind(scene: MotoScene, r: Int, side: Int, s: Float): Int = when (scene) {
        MotoScene.Countryside -> when {
            r < 22 -> PINE
            r < 44 -> TREE
            r < 50 -> HOUSE
            r < 56 && side > 0 -> POLE
            else -> NOTHING
        }
        MotoScene.Snow -> when {
            r < 40 -> SNOWPINE
            r < 50 -> ROCK
            r < 55 -> CABIN
            else -> NOTHING
        }
        MotoScene.City -> when {
            r < 55 -> TOWER
            r < 85 && ((s / 10f).toInt() % 3 == 0) -> LAMP
            else -> NOTHING
        }
        MotoScene.Desert -> when {
            r < 14 -> CACTUS
            r < 30 -> ROCK
            r < 34 -> PALM
            else -> NOTHING
        }
    }

    /**
     * The road's centre line from [from] to [to] metres along, as absolute world positions: the
     * road starts at the origin heading up +y and bends by [MotoSim.curvature]. Calls [out] with
     * (s, x, y, heading) every [step] metres. Used to keep the ground and the far hills fixed in
     * the world while the road turns.
     */
    inline fun walk(from: Float, to: Float, step: Float, x0: Float, y0: Float, h0: Float, out: (Float, Float, Float, Float) -> Unit) {
        var s = from
        var x = x0
        var y = y0
        var h = h0
        out(s, x, y, h)
        while (s < to) {
            val d = minOf(step, to - s)
            h += MotoSim.curvature(s + d / 2) * d
            x += sin(h) * d
            y += cos(h) * d
            s += d
            out(s, x, y, h)
        }
    }
}
