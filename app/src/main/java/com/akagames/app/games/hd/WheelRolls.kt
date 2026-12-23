package com.akagames.app.games.hd

import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.tanh

/**
 * How far round each vehicle's wheels have rolled, by the vehicle's number, from how far it has moved
 * since the last frame, not from the clock. So wheels stop with the car, when it waits, crashes or the game is paused.
 */
internal class WheelRolls {
    private class Roll(var x: Float, var y: Float) {
        var angle = 0f
        var seen = true
    }

    private val rolls = HashMap<Int, Roll>()

    /**
     * The angle, in radians, of the wheels of vehicle [id], now at ([x], [y]) (or [x] metres along
     * the road) on wheels of [radius]. [back] when it is reversing.
     */
    fun at(id: Int, x: Float, y: Float, radius: Float, back: Boolean = false): Float {
        val r = rolls.getOrPut(id) { Roll(x, y) }
        val metres = hypot(x - r.x, y - r.y)
        r.x = x
        r.y = y
        return by(id, if (back) -metres else metres, radius)
    }

    /** The same for a vehicle that has rolled [metres] forwards since the last frame. */
    fun by(id: Int, metres: Float, radius: Float): Float {
        val r = rolls.getOrPut(id) { Roll(0f, 0f) }
        r.angle = (r.angle + visibleStep(metres / radius)) % (2 * PI.toFloat())
        r.seen = true
        return r.angle
    }

    /** Forgets the vehicles not seen since the last call. Call once a frame, after them all. */
    fun endFrame() {
        val it = rolls.values.iterator()
        while (it.hasNext()) {
            val r = it.next()
            if (r.seen) r.seen = false else it.remove()
        }
    }

    companion object {
        /** Your own vehicle's number: traffic is numbered from 0. */
        const val OWN = -1

        /**
         * The most a wheel turns in one frame, in radians. The spokes repeat every 36 to 72 degrees, and
         * a wheel turning half of that or more between frames looks still or seems to roll backwards,
         * as in old films; at road speeds a true wheel turns further than that.
         */
        const val MAX_STEP = 0.28f

        /** A turn of [step] radians in one frame, true when slow and easing up to [MAX_STEP] when fast. */
        fun visibleStep(step: Float) = MAX_STEP * tanh(step / MAX_STEP)
    }
}
