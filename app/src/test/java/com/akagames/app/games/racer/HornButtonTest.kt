package com.akagames.app.games.racer

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w891dp-h411dp-land-xhdpi")
class HornButtonTest {
    @get:Rule val compose = createComposeRule()

    private class Counting : HornControl {
        var presses = 0
        var releases = 0
        override fun press() { presses++ }
        override fun release() { releases++ }
    }

    @Test
    fun theHornButtonIsBigAndSoundsWhileHeld() {
        val horn = Counting()
        compose.setContent { CompositionLocalProvider(LocalHorn provides horn) { HornButton() } }
        val bounds = compose.onNodeWithTag("horn").getUnclippedBoundsInRoot()
        assertEquals(HORN_TOUCH, bounds.right - bounds.left)
        assertEquals(HORN_TOUCH, bounds.bottom - bounds.top)
        assertEquals(72.dp, HORN_SIZE)

        // A thumb landing just inside the corner, off the round itself, still sounds it, until it lifts.
        compose.onNodeWithTag("horn").performTouchInput { down(Offset(6f, 6f)) }
        assertEquals(1, horn.presses)
        assertEquals(0, horn.releases)
        compose.onNodeWithTag("horn").performTouchInput { up() }
        assertEquals(1, horn.releases)
    }
}
