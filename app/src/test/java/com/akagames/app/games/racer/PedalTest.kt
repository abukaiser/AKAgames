package com.akagames.app.games.racer

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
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
class PedalTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun aPedalAnswersATouchJustOutsideItsEdgeAndHoldsUntilLetGo() {
        val presses = mutableListOf<Boolean>()
        compose.setContent { Pedal("GAS", "gas", "Gas", 84, 116, false, Color.Green) { presses += it } }
        val b = compose.onNodeWithTag("gas").getUnclippedBoundsInRoot()
        assertEquals(84.dp + PEDAL_REACH * 2, b.right - b.left)
        assertEquals(116.dp + PEDAL_REACH * 2, b.bottom - b.top)
        // A light touch in the margin outside the drawn pedal presses it at once...
        compose.onNodeWithTag("gas").performTouchInput { down(Offset(3f, 3f)) }
        assertEquals(listOf(true), presses)
        // ...and it stays pressed while the thumb slides about, until it lifts.
        compose.onNodeWithTag("gas").performTouchInput { moveBy(Offset(40f, 60f)) }
        assertEquals(listOf(true), presses)
        compose.onNodeWithTag("gas").performTouchInput { up() }
        assertEquals(listOf(true, false), presses)
    }
}
