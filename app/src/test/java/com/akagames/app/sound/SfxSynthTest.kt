package com.akagames.app.sound

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SfxSynthTest {
    @Test fun `every effect is short, audible and never clips`() {
        for (sfx in Sfx.entries) {
            val samples = SfxSynth.render(sfx)
            val seconds = samples.size.toFloat() / SfxSynth.RATE
            // Big blasts ring on for a while, but every one stays small for the sound pool.
            assertTrue("$sfx length $seconds s", seconds in 0.03f..3.2f)
            val peak = samples.maxOf { abs(it) }
            assertTrue("$sfx peak $peak", peak in 0.85f..0.9001f)
            assertTrue("$sfx gain", sfx.gain in 0.1f..1f)
        }
    }

    @Test fun `the engine is a one-second loop with no click where it joins`() {
        val e = SfxSynth.render(Sfx.Engine)
        assertEquals(SfxSynth.RATE, e.size)
        val biggestStep = (1 until e.size).maxOf { abs(e[it] - e[it - 1]) }
        assertTrue("seam ${abs(e[0] - e.last())} vs $biggestStep", abs(e[0] - e.last()) <= biggestStep)
    }

    @Test fun `effects are the same every time`() {
        assertTrue(SfxSynth.render(Sfx.Explode).contentEquals(SfxSynth.render(Sfx.Explode)))
    }

    @Test fun `wav files have a valid 16-bit mono header`() {
        val samples = SfxSynth.render(Sfx.Click)
        val wav = SfxSynth.wav(samples)
        fun int(at: Int) = (0..3).sumOf { (wav[at + it].toInt() and 0xFF) shl (8 * it) }
        fun short(at: Int) = (wav[at].toInt() and 0xFF) or ((wav[at + 1].toInt() and 0xFF) shl 8)
        assertEquals("RIFF", String(wav, 0, 4))
        assertEquals("WAVE", String(wav, 8, 4))
        assertEquals(1, short(20)) // PCM
        assertEquals(1, short(22)) // mono
        assertEquals(SfxSynth.RATE, int(24))
        assertEquals(16, short(34))
        assertEquals(samples.size * 2, int(40))
        assertEquals(44 + samples.size * 2, wav.size)
    }
}
