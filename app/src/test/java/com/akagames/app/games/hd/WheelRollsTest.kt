package com.akagames.app.games.hd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Every car's wheels are their own parts, and they roll with the road. */
class WheelRollsTest {
    @Test fun `wheels roll with the distance, and stop with the car`() {
        val rolls = WheelRolls()
        assertEquals(0f, rolls.at(1, 100f, 0f, 0.3f), 0f)
        // A centimetre at a time, slow enough to be true: 3 cm on a 30 cm wheel is a tenth of a radian.
        var a = 0f
        for (k in 1..3) a = rolls.at(1, 100f + k * 0.01f, 0f, 0.3f)
        assertEquals(0.1f, a, 0.002f)
        assertEquals(a, rolls.at(1, 100.03f, 0f, 0.3f), 1e-4f)
        // An oncoming car's distance along the road falls, but its wheels still roll forwards.
        assertTrue(rolls.at(1, 100f, 0f, 0.3f) > a)
        // Reversing, they roll back.
        val b = rolls.by(2, 0.02f, 0.3f)
        assertTrue(rolls.by(2, -0.01f, 0.3f) < b)
    }

    @Test fun `at any speed the wheels are seen to turn forwards`() {
        var last = 0f
        for (kmh in 5..300 step 5) {
            val step = WheelRolls.visibleStep(kmh / 3.6f / 60f / 0.31f)
            // Faster is never slower, and never half the 36 degrees between the spokes of a ten-spoke wheel.
            assertTrue(step > 0f && step >= last)
            assertTrue(step < Math.toRadians(18.0))
            last = step
        }
    }

    @Test fun `a vehicle that has gone is forgotten`() {
        val rolls = WheelRolls()
        rolls.by(1, 0.05f, 0.3f)
        rolls.endFrame()
        assertTrue(rolls.by(1, 0f, 0.3f) > 0f)
        rolls.endFrame()
        rolls.endFrame()
        assertEquals(0f, rolls.by(1, 0f, 0.3f), 0f)
    }

    @Test fun `every car model has wheels that turn on their axles`() {
        val files = File("src/main/assets/moto3d").listFiles { f -> f.name.startsWith("car_") || f.name.startsWith("player_") }!!
        assertEquals(12, files.size)
        for (f in files) {
            val bytes = f.readBytes()
            val size = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt(12)
            val json = String(bytes, 20, size)
            val heights = Regex("\"name\":\"Axle\\d\",\"translation\":\\[([^]]*)]").findAll(json)
                .map { it.groupValues[1].split(",")[1].toFloat() }.toList()
            assertEquals(f.name, if (f.name == "car_lorry.glb") 3 else 2, heights.size)
            // The origin is on the axle, a wheel's radius above the road.
            assertTrue(f.name, heights.all { it in 0.3f..0.55f })
        }
    }
}
