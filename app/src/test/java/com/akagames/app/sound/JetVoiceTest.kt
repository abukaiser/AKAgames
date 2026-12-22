package com.akagames.app.sound

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

class JetVoiceTest {
    private fun run(thrust: Float, seconds: Float = 1f): FloatArray {
        val v = JetVoice(22050)
        v.thrust = thrust
        v.gain = 0.8f
        // Let it settle first.
        val warm = FloatArray(22050 * 2)
        v.render(warm)
        val out = FloatArray((22050 * seconds).toInt())
        v.render(out)
        return out
    }

    private fun rms(x: FloatArray) = sqrt(x.fold(0.0) { a, v -> a + v * v } / x.size).toFloat()

    /** How bright: the share of the signal's change from sample to sample. */
    private fun brightness(x: FloatArray): Float {
        var d = 0.0
        for (i in 1 until x.size) d += abs(x[i] - x[i - 1])
        return (d / x.fold(0.0) { a, v -> a + abs(v) }).toFloat()
    }

    @Test fun `the jet roars, within bounds, louder and brighter at full thrust`() {
        val cruise = run(0.5f)
        val full = run(1f)
        assertTrue(cruise.all { it in -1f..1f } && full.all { it in -1f..1f })
        assertTrue("cruise rms ${rms(cruise)}", rms(cruise) > 0.05f)
        assertTrue("full ${rms(full)} vs cruise ${rms(cruise)}", rms(full) > rms(cruise))
        assertTrue("brightness ${brightness(full)} vs ${brightness(cruise)}", brightness(full) > brightness(cruise))
    }

    @Test fun `silent at zero gain`() {
        val v = JetVoice(22050)
        v.gain = 0f
        val out = FloatArray(4096)
        v.render(out)
        assertTrue(out.all { it == 0f })
    }
}
