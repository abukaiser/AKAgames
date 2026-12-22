package com.akagames.app.sound

import com.akagames.app.games.moto.Bike
import com.akagames.app.games.moto.MotoGearbox
import com.akagames.app.games.moto.engine
import com.akagames.app.games.racer.engine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt

class EngineVoiceTest {
    private fun rms(a: FloatArray) = sqrt(a.fold(0.0) { s, x -> s + x * x } / a.size).toFloat()

    @Test
    fun everyEngineSoundsWithinRangeAndLouderWhenWorking() {
        val cars = com.akagames.app.games.racer.RacerCar.entries.map { it.engine() } + com.akagames.app.games.racer.city.CityCar.entries.map { it.engine() }
        for (layout in (Bike.entries.map { it.engine() } + cars).distinct()) {
            val v = EngineVoice(layout, 22050)
            v.gain = 1f
            val buf = FloatArray(22050)
            v.rpm = layout.redline * 0.3f; v.load = 0.05f
            v.render(buf); v.render(buf)
            val easy = rms(buf)
            v.rpm = layout.redline * 0.7f; v.load = 1f
            v.render(buf); v.render(buf)
            val hard = rms(buf)
            assertTrue(layout.name, buf.all { !it.isNaN() && abs(it) <= 1f })
            assertTrue("${layout.name}: $easy $hard", hard > easy && hard > 0.05f)
            // Silent at no volume.
            v.gain = 0f
            repeat(3) { v.render(buf) }
            assertEquals(0f, rms(buf), 1e-3f)
        }
    }

    @Test
    fun theGearboxChangesUpThroughSixGearsAndBackDown() {
        val g = MotoGearbox(EngineLayout.Four, 250f)
        var kmh = 0f
        val seen = HashSet<Int>()
        while (kmh < 245f) {
            kmh += 0.4f
            g.update(1f / 60, kmh, throttle = true, brake = false)
            seen += g.gear
            assertTrue(g.rpm <= EngineLayout.Four.redline)
        }
        assertEquals((1..6).toSet(), seen)
        while (kmh > 5f) {
            kmh -= 0.5f
            g.update(1f / 60, kmh, throttle = false, brake = true)
        }
        assertEquals(1, g.gear)
        assertTrue(g.rpm >= EngineLayout.Four.idle)
    }

    /** Writes a ride on each bike to WAV files, to listen to: -Pmoto3d.out=<dir>. */
    @Test
    fun listen() {
        val dir = System.getProperty("moto3d.out") ?: return
        for (bike in Bike.entries) {
            val layout = bike.engine()
            val rate = 22050
            val v = EngineVoice(layout, rate)
            val g = MotoGearbox(layout, bike.topSpeed, cvt = bike == Bike.Breeze)
            val out = ArrayList<Float>()
            val buf = FloatArray(rate / 60)
            var kmh = 0f
            var t = 0f
            while (t < 14f) {
                val throttle = t in 1.5f..9f || t > 11.5f
                val brake = t in 9.6f..11f
                if (t > 1.5f) kmh = (kmh + (if (throttle) 30f * (1f - kmh / bike.topSpeed) else if (brake) -40f else -6f) / 60).coerceAtLeast(0f)
                g.update(1f / 60, kmh, throttle, brake)
                v.rpm = g.rpm; v.load = g.load; v.wind = kmh / 260f; v.gain = 0.9f
                v.render(buf)
                buf.forEach { out += it }
                t += 1f / 60
            }
            val f = File(dir, "${bike.name}.wav")
            f.outputStream().use { os ->
                val n = out.size
                val b = java.nio.ByteBuffer.allocate(44 + n * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                b.put("RIFF".toByteArray()).putInt(36 + n * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
                    .putInt(rate).putInt(rate * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(n * 2)
                out.forEach { b.putShort((it * 32000).toInt().toShort()) }
                os.write(b.array())
            }
        }
    }

    /** How bright a sound is: its average change from sample to sample against its average size. */
    private fun brightness(a: FloatArray): Float {
        var d = 0.0
        for (i in 1 until a.size) d += abs(a[i] - a[i - 1])
        return (d / a.fold(0.0) { s, x -> s + abs(x) }).toFloat()
    }

    @Test
    fun eachCarHasItsOwnEngineAndTheyDiffer() {
        val cars = com.akagames.app.games.racer.RacerCar.entries.map { it.engine() }
        assertEquals("every Highway Dash car its own engine", cars.size, cars.distinct().size)
        // At their redlines the racing V10 fires far faster than the V8, and the diesel slowest of all.
        fun firingHz(layout: EngineLayout) = layout.redline / 120f * layout.firing.size
        assertTrue(firingHz(EngineLayout.V10) > firingHz(EngineLayout.FlatSix) && firingHz(EngineLayout.FlatSix) > firingHz(EngineLayout.Diesel))
        // The three highway cars sound clearly different at the same share of their revs.
        val tone = cars.map { layout ->
            val v = EngineVoice(layout, 22050)
            v.gain = 1f; v.rpm = layout.redline * 0.6f; v.load = 1f
            val buf = FloatArray(22050)
            v.render(buf); v.render(buf)
            brightness(buf)
        }
        for (i in tone.indices) for (j in i + 1 until tone.size) assertTrue("$tone", abs(tone[i] - tone[j]) / maxOf(tone[i], tone[j]) > 0.05f)
        assertTrue(EngineLayout.Diesel.redline < EngineLayout.CarFour.redline)
        assertEquals(EngineLayout.Electric, com.akagames.app.games.racer.city.CityCar.Volt.engine())
    }
}
