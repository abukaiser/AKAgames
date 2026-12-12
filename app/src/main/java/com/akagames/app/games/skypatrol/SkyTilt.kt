package com.akagames.app.games.skypatrol

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import kotlin.math.abs
import kotlin.math.sign

/**
 * Tilt steering, in pure Kotlin so it can be tested. Gravity is measured in m/s² along the
 * phone's x axis (to the right) and y axis (to the top). The way the phone is held when a round
 * starts or resumes counts as level; tilting away from that moves the plane.
 */
object SkyTiltRules {
    /** Small wobbles of the hands are ignored. */
    const val DEAD_ZONE = 0.25f
    /** A tilt beyond this (about 25°) doesn't move the plane any faster. */
    const val MAX_TILT = 4f

    private fun shape(v: Float): Float {
        val a = abs(v)
        if (a < DEAD_ZONE) return 0f
        return sign(v) * (a - DEAD_ZONE).coerceAtMost(MAX_TILT)
    }

    /**
     * How far to move the plane, in field units, over [dt] seconds. Tilting the right edge down
     * flies right; tilting the top edge away from you flies up the screen.
     */
    fun move(gx: Float, gy: Float, levelX: Float, levelY: Float, speed: TiltSpeed, dt: Float): Pair<Float, Float> {
        val k = speed.unitsPerTilt * dt
        return shape(levelX - gx) * k to shape(gy - levelY) * k
    }
}

/** True when the phone has a motion sensor to steer with. */
@Composable
fun rememberHasTiltSensor(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        (context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager)?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null
    }
}

/**
 * While [active], reads the motion sensor and flies the plane through [onMove]. Each time it
 * becomes active (Start, Resume) the current way of holding the phone is taken as level.
 */
@Composable
fun TiltSteering(active: Boolean, speed: TiltSpeed, onMove: (Float, Float) -> Unit) {
    val context = LocalContext.current
    val move by rememberUpdatedState(onMove)
    val currentSpeed by rememberUpdatedState(speed)
    DisposableEffect(active, context) {
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (!active || manager == null || sensor == null) return@DisposableEffect onDispose { }
        val listener = object : SensorEventListener {
            var gx = 0f
            var gy = 0f
            var levelX = Float.NaN
            var levelY = 0f
            var last = 0L

            override fun onSensorChanged(event: SensorEvent) {
                // Smooth out the jitter of the sensor.
                if (levelX.isNaN()) {
                    gx = event.values[0]; gy = event.values[1]
                    levelX = gx; levelY = gy
                    last = event.timestamp
                    return
                }
                gx += (event.values[0] - gx) * 0.55f
                gy += (event.values[1] - gy) * 0.55f
                val dt = ((event.timestamp - last) / 1e9f).coerceIn(0f, 0.05f)
                last = event.timestamp
                val (dx, dy) = SkyTiltRules.move(gx, gy, levelX, levelY, currentSpeed, dt)
                if (dx != 0f || dy != 0f) move(dx, dy)
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        onDispose { manager.unregisterListener(listener) }
    }
}
