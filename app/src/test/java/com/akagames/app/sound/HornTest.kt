package com.akagames.app.sound

import com.akagames.app.games.moto.Bike
import com.akagames.app.games.racer.RacerCar
import com.akagames.app.games.racer.city.CityCar
import com.akagames.app.games.racer.held
import com.akagames.app.games.racer.horn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class HornTest {
    private val horns = listOf(Sfx.Horn, Sfx.HornHigh, Sfx.HornDeep, Sfx.HornBike, Sfx.HornScooter)

    @Test
    fun everyVehicleHasAHorn() {
        val used = (RacerCar.entries.map { it.horn() } + CityCar.entries.map { it.horn() } + Bike.entries.map { it.horn() }).toSet()
        assertEquals(horns.toSet(), used)
        // Highway Dash's three cars each sound different.
        assertEquals(3, RacerCar.entries.map { it.horn() }.toSet().size)
        assertNotEquals(Bike.Breeze.horn(), Bike.Raptor.horn())
    }

    @Test
    fun hornsAreLoudAndDifferInPitch() {
        // Zero crossings a second, a rough measure of the pitch heard.
        fun crossings(x: FloatArray): Float {
            var n = 0
            for (i in 1 until x.size) if ((x[i - 1] < 0f) != (x[i] < 0f)) n++
            return n.toFloat() / x.size * SfxSynth.RATE
        }
        val pitch = horns.associateWith { h ->
            val x = SfxSynth.render(h)
            assertTrue("$h is silent", x.maxOf { abs(it) } > 0.5f)
            crossings(x)
        }
        assertTrue(pitch.getValue(Sfx.HornDeep) < pitch.getValue(Sfx.Horn))
        assertTrue(pitch.getValue(Sfx.Horn) < pitch.getValue(Sfx.HornHigh))
        assertTrue(pitch.getValue(Sfx.HornBike) < pitch.getValue(Sfx.HornScooter))
    }

    @Test
    fun heldHornsLoopWithoutAClick() {
        val held = horns.map { it.held() }
        assertEquals(5, held.toSet().size)
        for (h in held) {
            val x = SfxSynth.render(h)
            assertTrue("$h is silent", x.maxOf { abs(it) } > 0.5f)
            // The jump from the last sample back to the first is no bigger than the wave's own steps.
            val biggestStep = (1 until x.size).maxOf { abs(x[it] - x[it - 1]) }
            assertTrue("$h clicks at the join", abs(x[0] - x[x.size - 1]) <= biggestStep * 1.05f)
        }
    }

    @Test
    fun hornsPlayAtFullVolumeAndTheEngineDropsUnderThem() {
        for (h in horns + horns.map { it.held() }) assertEquals("$h", 1f, h.gain, 0f)
        assertEquals(1f, HornDuck.engine(), 0f)
        HornDuck.sounding = true
        try {
            assertTrue(HornDuck.engine() < 0.5f)
        } finally {
            HornDuck.sounding = false
        }
    }

    @Test
    fun carHornsCarryOnAPhoneSpeakerAsWellAsTheBikes() {
        // A phone's small speaker plays little below about 700 Hz: what's left above it is what is heard.
        fun heard(sfx: Sfx): Float {
            var x = SfxSynth.render(sfx)
            repeat(2) {
                var low = 0f
                val k = 1f - kotlin.math.exp(-2f * Math.PI.toFloat() * 700f / SfxSynth.RATE)
                x = FloatArray(x.size) { i -> low += (x[i] - low) * k; x[i] - low }
            }
            return kotlin.math.sqrt(x.map { it * it }.average().toFloat())
        }
        val bike = heard(Sfx.HornBikeHold)
        for (h in listOf(Sfx.HornHold, Sfx.HornHighHold, Sfx.HornDeepHold, Sfx.Horn, Sfx.HornHigh, Sfx.HornDeep)) {
            assertTrue("$h ${heard(h)} vs bike $bike", heard(h) >= bike)
        }
        // And the engine under it drops further in a car than on a bike.
        HornDuck.sounding = true
        try {
            assertTrue(HornDuck.carEngine() < HornDuck.engine())
        } finally {
            HornDuck.sounding = false
        }
    }
}
