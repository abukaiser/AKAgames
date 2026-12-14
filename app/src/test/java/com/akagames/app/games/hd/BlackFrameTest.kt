package com.akagames.app.games.hd

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

/** The check that sends a phone whose 3D comes out black back to the classic drawing. */
class BlackFrameTest {
    private fun row(vararg rgba: Int): ByteBuffer {
        val b = ByteBuffer.allocateDirect(rgba.size)
        for (v in rgba) b.put(v.toByte())
        b.flip()
        return b
    }

    @Test
    fun aBlackRowIsBlack() {
        assertTrue(FilamentStage.isBlack(row(0, 0, 0, 255, 2, 3, 1, 255), 2))
    }

    @Test
    fun alphaDoesNotCount() {
        assertTrue(FilamentStage.isBlack(row(0, 0, 0, 0, 0, 0, 0, 200), 2))
    }

    @Test
    fun oneLitPixelIsEnough() {
        assertFalse(FilamentStage.isBlack(row(0, 0, 0, 255, 0, 40, 0, 255), 2))
        assertFalse(FilamentStage.isBlack(row(200, 180, 90, 255, 0, 0, 0, 255), 2))
    }
}
