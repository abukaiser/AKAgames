package com.akagames.app.games.tilt

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import com.akagames.app.games.skypatrol.TiltSpeed
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sqrt
import android.view.Surface as ViewSurface

/**
 * Turns motion-sensor readings into a steady lean of a phone held sideways like a steering wheel:
 * how much gravity runs across the screen, compared with how the phone was held at the start.
 *
 * With the gravity sensor ([fused]), which already leaves out the hands' movements, readings are
 * only smoothed a little. With the bare accelerometer, every jolt of the hands looks like a tilt, so
 * readings are smoothed more and any taken while the phone is being shaken are left out.
 */
class TiltFilter(private val fused: Boolean) {
    /** Two smoothing stages, one after the other: smoother than one, for the same delay. */
    private var first = Float.NaN
    private var g = Float.NaN
    private var last = 0L
    private var started = 0L
    private var sum = 0f
    private var count = 0

    /** How the phone was held at the start, in m/s² across the screen; NaN until known. */
    var level = Float.NaN
        private set

    /**
     * Feeds one reading: gravity [across] the screen, the reading's whole [size] (both m/s²), at
     * [nanos]. Returns the lean from level in m/s²: positive with the screen's right edge lowered
     * (gravity across the screen falls as that edge goes down); 0 while the level is still being found.
     */
    fun feed(across: Float, size: Float, nanos: Long): Float {
        // Shaken: the reading is more the hands' movement than gravity.
        val shaken = !fused && abs(size - SensorManager.GRAVITY_EARTH) > SHAKEN
        if (g.isNaN()) {
            if (shaken) return 0f
            first = across
            g = across
            last = nanos
            started = nanos
        } else {
            val dt = ((nanos - last) / 1e9f).coerceIn(0f, 0.1f)
            last = nanos
            if (!shaken) {
                val k = 1f - exp(-dt / (if (fused) FUSED_SMOOTH else RAW_SMOOTH))
                first += (across - first) * k
                g += (first - g) * k
            }
        }
        if (level.isNaN()) {
            // The plain readings are averaged: the smoothed one would still carry the first reading's wobble.
            if (!shaken) {
                sum += across
                count++
            }
            if (nanos - started < LEVEL_NANOS || count == 0) return 0f
            level = sum / count
            first = level
            g = level
        }
        return level - g
    }

    companion object {
        /** Seconds of smoothing in each stage, for the gravity sensor and for the bare accelerometer. */
        const val FUSED_SMOOTH = 0.045f
        const val RAW_SMOOTH = 0.11f
        /** A reading this far from plain gravity, in m/s², is the phone being shaken. */
        const val SHAKEN = 2.2f
        /** The level is the average of the first 0.4 seconds. */
        const val LEVEL_NANOS = 400_000_000L
    }
}

object TiltRules {
    /** A lean smaller than this, in m/s² (about 3°), counts as straight ahead. */
    const val DEAD = 0.5f

    /** The lean, in m/s² across the screen, that gives full steering. */
    fun fullLean(speed: TiltSpeed) = when (speed) {
        TiltSpeed.Low -> 5.2f
        TiltSpeed.Medium -> 3.9f
        TiltSpeed.High -> 2.8f
    }

    /**
     * Steering, -1 to 1, for a [lean] from [TiltFilter.feed]: positive (right edge lowered) steers
     * right. Straight in a small dead zone, then gently at first and more the further you lean.
     */
    fun steer(lean: Float, speed: TiltSpeed): Float {
        val a = abs(lean)
        if (a < DEAD) return 0f
        val t = ((a - DEAD) / (fullLean(speed) - DEAD)).coerceIn(0f, 1f)
        return sign(lean) * t.pow(1.4f)
    }
}

/**
 * While [active], reads how the phone, held sideways, is leaned and passes the steering (-1 left
 * to 1 right) to [onSteer]; 0 when it stops. Each time it becomes active (Start, Resume) the way the
 * phone is held counts as straight ahead.
 */
@Composable
fun PhoneTilt(active: Boolean, speed: TiltSpeed, onSteer: (Float) -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val steer by rememberUpdatedState(onSteer)
    val currentSpeed by rememberUpdatedState(speed)
    DisposableEffect(active, context) {
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val gravity = manager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
        val sensor = gravity ?: manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (!active || manager == null || sensor == null) return@DisposableEffect onDispose { }
        val filter = TiltFilter(fused = gravity != null)
        val listener = object : SensorEventListener {
            /** Gravity along the screen's own x axis, whichever way the phone is turned. */
            fun across(e: SensorEvent) = when (view.display?.rotation) {
                ViewSurface.ROTATION_90 -> -e.values[1]
                ViewSurface.ROTATION_270 -> e.values[1]
                ViewSurface.ROTATION_180 -> -e.values[0]
                else -> e.values[0]
            }

            override fun onSensorChanged(event: SensorEvent) {
                val v = event.values
                val size = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
                steer(TiltRules.steer(filter.feed(across(event), size, event.timestamp), currentSpeed))
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        onDispose {
            manager.unregisterListener(listener)
            steer(0f)
        }
    }
}
