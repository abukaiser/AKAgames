package com.akagames.app.games.skypatrol

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSensor
import org.robolectric.shadows.SensorEventBuilder

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class SkyTiltTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun `tilting right and away flies right and up, and small wobbles are ignored`() {
        val (right, _) = SkyTiltRules.move(gx = -3f, gy = 5f, levelX = 0f, levelY = 5f, speed = TiltSpeed.Medium, dt = 1f)
        assertTrue(right > 0f)
        val (_, up) = SkyTiltRules.move(gx = 0f, gy = 3f, levelX = 0f, levelY = 5f, speed = TiltSpeed.Medium, dt = 1f)
        assertTrue(up < 0f)
        assertEquals(0f to 0f, SkyTiltRules.move(0.2f, 5.2f, 0f, 5f, TiltSpeed.Medium, 1f))
        // A steep tilt is capped, and a faster setting moves further.
        assertEquals(SkyTiltRules.move(-9f, 5f, 0f, 5f, TiltSpeed.Low, 1f), SkyTiltRules.move(-20f, 5f, 0f, 5f, TiltSpeed.Low, 1f))
        assertTrue(SkyTiltRules.move(-3f, 5f, 0f, 5f, TiltSpeed.High, 1f).first > SkyTiltRules.move(-3f, 5f, 0f, 5f, TiltSpeed.Low, 1f).first)
    }

    @Test fun `controls settings default to touch`() {
        assertEquals(SkyControls.Touch, SkySettings.from(emptyMap()).controls)
        val s = SkySettings.from(mapOf("controls" to "Tilt", "tiltspeed" to "High"))
        assertEquals(SkyControls.Tilt, s.controls)
        assertEquals(TiltSpeed.High, s.tiltSpeed)
    }

    @Test fun `the sensor steers only while active, from the way the phone was held`() {
        val manager = ApplicationProvider.getApplicationContext<Context>().getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensor = ShadowSensor.newInstance(Sensor.TYPE_ACCELEROMETER)
        shadowOf(manager).addSensor(sensor)
        var active by mutableStateOf(true)
        var moved = 0f to 0f
        compose.setContent { TiltSteering(active, TiltSpeed.Medium) { dx, dy -> moved = (moved.first + dx) to (moved.second + dy) } }
        compose.waitForIdle()
        fun send(x: Float, y: Float, t: Long) {
            val event = SensorEventBuilder.newBuilder().setSensor(sensor).setValues(floatArrayOf(x, y, 8f)).setTimestamp(t).build()
            shadowOf(manager).sendSensorEventToListeners(event)
        }
        // Held at an angle: that's level, so nothing moves.
        send(0f, 6f, 0L)
        send(0f, 6f, 20_000_000L)
        assertEquals(0f to 0f, moved)
        // Tilting the right edge down flies right.
        repeat(20) { send(-3f, 6f, 40_000_000L + it * 20_000_000L) }
        assertTrue("moved $moved", moved.first > 0.5f)
        // Inactive (paused): the listener is gone.
        active = false
        compose.waitForIdle()
        val before = moved
        repeat(5) { send(-3f, 6f, 1_000_000_000L + it * 20_000_000L) }
        assertEquals(before, moved)
    }
}
