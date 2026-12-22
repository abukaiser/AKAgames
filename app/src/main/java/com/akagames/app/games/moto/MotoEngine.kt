package com.akagames.app.games.moto

import com.akagames.app.sound.EngineLayout

/** Each bike's engine, for its sound. */
fun Bike.engine(): EngineLayout = when (this) {
    Bike.Rookie -> EngineLayout.Single
    Bike.Breeze -> EngineLayout.Scooter
    Bike.Dart -> EngineLayout.Thumper
    Bike.Nomad -> EngineLayout.VTwin
    Bike.Classic -> EngineLayout.Twin360
    Bike.Ranger -> EngineLayout.Twin270
    Bike.Raptor, Bike.Storm, Bike.Comet, Bike.Apex -> EngineLayout.Four
    Bike.Voyager -> EngineLayout.BigFour
    Bike.Pulse -> EngineLayout.Electric
}

/**
 * What the engine is doing as you ride: its revs, through six gears with a pause in the drive at
 * each change up and a blip of the throttle at each change down; a slipping clutch pulling away;
 * a scooter's CVT holding the revs while it speeds up; an electric motor turning with the wheel.
 * [load] is how hard it is working, 0..1. Pure Kotlin: [update] it every frame.
 */
class MotoGearbox(private val layout: EngineLayout, private val topKmh: Float, private val cvt: Boolean = false) {
    var gear = 1
        private set
    var rpm = layout.idle
        private set
    var load = 0f
        private set
    /** Standing still with the throttle shut: the dashboard shows N. */
    var neutral = true
        private set
    /** Seconds left of the pause in the drive while changing up, or of the blip while changing down. */
    private var cut = 0f
    private var blip = 0f

    /** The speed at the redline in each gear, as a share of the top speed. */
    private val ratios = floatArrayOf(0.3f, 0.46f, 0.6f, 0.73f, 0.86f, 1f)

    fun update(dt: Float, kmh: Float, throttle: Boolean, brake: Boolean) {
        val red = layout.redline
        val idle = layout.idle
        val v = (kmh / topKmh).coerceIn(0f, 1.1f)
        neutral = kmh < 1f && !throttle
        cut = (cut - dt).coerceAtLeast(0f)
        blip = (blip - dt).coerceAtLeast(0f)
        when {
            layout.electric -> {
                gear = 1
                rpm = v * red
                load = if (throttle) 1f else if (brake) 0.35f else 0.06f
                return
            }
            cvt -> {
                gear = 1
                // The belt keeps the engine near its best revs and changes the ratio instead.
                rpm = when {
                    kmh < 4f -> if (throttle) idle + (0.5f * red - idle) * (kmh / 4f + 0.5f).coerceAtMost(1f) else idle
                    throttle -> (0.62f + 0.25f * v) * red
                    else -> (0.25f + 0.2f * v) * red
                }
                load = if (throttle) 1f else if (kmh > 8f) 0.1f else 0.2f
                return
            }
        }
        if (kmh < 3f) gear = 1
        fun inGear(g: Int) = kmh / (topKmh * ratios[g - 1]) * red * 0.97f
        val shiftUp = if (throttle) 0.93f else 0.6f
        val shiftDown = if (throttle) 0.42f else 0.3f
        if (gear < ratios.size && inGear(gear) > red * shiftUp && inGear(gear + 1) > red * shiftDown) {
            gear++
            cut = if (throttle) 0.1f else 0.04f
        } else if (gear > 1 && inGear(gear) < red * shiftDown) {
            gear--
            blip = if (brake || !throttle) 0.12f else 0f
        }
        var r = inGear(gear)
        // Pulling away, the clutch slips and the engine runs above the wheels' revs.
        if (gear == 1 && throttle) r = maxOf(r, 0.38f * red)
        rpm = r.coerceIn(idle, red)
        load = when {
            cut > 0f -> 0f
            blip > 0f -> 0.7f
            throttle -> 1f
            kmh > 8f -> 0.08f
            else -> 0.2f
        }
    }
}
