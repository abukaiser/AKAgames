package com.akagames.app.ui

import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.activity.compose.setContent
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.akagames.app.AkaGamesApplication
import com.akagames.app.MainActivity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The home screen's carousel and Back, saving on the way out of a game, and buttons that are held. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-port-xhdpi")
class HomeAndSaveTest {
    @get:Rule val compose = createEmptyComposeRule()
    private lateinit var scenario: ActivityScenario<MainActivity>
    private val container get() = ApplicationProvider.getApplicationContext<AkaGamesApplication>().container

    @Before fun launch() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        compose.waitForTag("game_library")
    }

    @After fun close() = scenario.close()

    private fun shown(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun back() = scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }

    @Test fun carouselTurnsToTheNextGameByItselfAndStopsSquarely() {
        val home = compose.onNodeWithTag("hero_racer").getUnclippedBoundsInRoot().left
        for (next in listOf("hero_moto", "hero_hazari", "hero_racer")) {
            compose.mainClock.advanceTimeBy(7_000)
            compose.waitForIdle()
            assertTrue("$next is there", shown(next))
            assertEquals(next, home.value, compose.onNodeWithTag(next).getUnclippedBoundsInRoot().left.value, 0.6f)
        }
    }

    @Test fun backClosesSearchThenGoesHomeBeforeLeavingTheApp() {
        compose.onNodeWithTag("nav_favorites").performClick()
        compose.waitForTag("no_favorites")
        compose.onNodeWithTag("search_toggle").performClick()
        compose.waitForTag("game_search")
        compose.onNodeWithTag("game_search").performTextInput("chess")
        back()
        compose.waitUntil(WAIT_MS) { !shown("game_search") }
        assertTrue("still on Favorites", shown("no_favorites"))
        back()
        compose.waitForTag("hero_carousel")
        assertEquals(Lifecycle.State.RESUMED, scenario.state)
    }

    @Test fun savingOnTheWayOutDoesNotAskToContinueAtOnce() {
        compose.openGameFromLibrary("numberslide", grid = true)
        val movable = (1..8).first { compose.onNodeWithTag("slide_tile_$it").description().endsWith("can move") }
        compose.onNodeWithTag("slide_tile_$movable").performClick()
        compose.onNodeWithContentDescription("Back to games").performClick()
        compose.waitForTag("save_game")
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("Save").performClick()
        // The save reaches the disk while the game's screen is still fading away.
        repeat(2) { compose.mainClock.advanceTimeByFrame() }
        runBlocking { withTimeout(WAIT_MS) { container.gamePrefs.prefs("numberslide").first { it["save"] != null } } }
        assertTrue("the game is still on screen", shown("slide_tile_$movable"))
        repeat(60) {
            Thread.sleep(5)
            shadowOf(Looper.getMainLooper()).idle()
            compose.mainClock.advanceTimeByFrame()
            assertTrue("asked to continue while leaving, frame $it", !shown("continue_saved_game"))
        }
        compose.mainClock.autoAdvance = true
        // And it is still there the next time.
        compose.openGameFromLibrary("numberslide", grid = true)
        compose.waitForTag("continue_saved_game")
    }

    @Test fun heldButtonsStayDownWhenTheThumbSlidesOff() {
        val heard = mutableListOf<Boolean>()
        scenario.onActivity { it.setContent { Box(Modifier.size(80.dp).testTag("held").pointerInput(Unit) { holdToPress { on -> heard += on } }) } }
        compose.onNodeWithTag("held").assertIsDisplayed().performTouchInput { down(center); moveBy(androidx.compose.ui.geometry.Offset(width * 3f, 0f)) }
        compose.waitForIdle()
        assertEquals(listOf(true), heard)
        compose.onNodeWithTag("held").performTouchInput { up() }
        compose.waitForIdle()
        assertEquals(listOf(true, false), heard)
    }
}
