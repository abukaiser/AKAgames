package com.akagames.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.runtime.Recomposer
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.geometry.Offset
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.akagames.app.AkaGamesApplication
import com.akagames.app.MainActivity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Skyline Sprint by touch: the shop, a run to its end, carrying on, and leaving. Writes screenshots too. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-port-xhdpi")
class SkylineFlowTest {
    @get:Rule val compose = createEmptyComposeRule()
    private lateinit var scenario: ActivityScenario<MainActivity>
    private val container get() = ApplicationProvider.getApplicationContext<AkaGamesApplication>().container

    @Before fun launch() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        compose.waitForTag("game_library")
    }

    @After fun close() = scenario.close()

    private fun shot(name: String) {
        val dir = File("build/screenshots").apply { mkdirs() }
        scenario.onActivity { a ->
            val v = a.window.decorView
            val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            v.draw(Canvas(bmp))
            File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun open(vararg prefs: Pair<String, String>) {
        if (prefs.isNotEmpty()) runBlocking { container.gamePrefs.setAll("skyline", mapOf(*prefs)) }
        compose.openGameFromLibrary("skyline", grid = true)
        compose.waitForTag("skyline_home")
        compose.waitForIdle()
    }

    /** The run goes by the main thread's clock, the panels by the test's own. */
    private fun passTime(ms: Long) { compose.advance(ms); compose.mainClock.advanceTimeBy(ms) }

    private fun stored(key: String) = runBlocking { container.gamePrefs.prefs("skyline").first() }[key]

    @Test fun charactersAreBoughtWithCoins() {
        open("coins" to "350")
        compose.waitUntil(WAIT_MS) { runCatching { compose.onNodeWithContentDescription("350 coins").assertIsDisplayed() }.isSuccess }
        Thread.sleep(400); compose.waitForIdle()
        shot("skyline_home")
        compose.onNodeWithContentDescription("Next character").performClick()
        compose.waitForText("GET TARA")
        Thread.sleep(400); compose.waitForIdle()
        shot("skyline_buy")
        compose.onNodeWithTag("run_buy").performClick()
        compose.waitForTag("run_play")
        compose.waitUntil(WAIT_MS) { compose.waitForIdle(); stored("coins") == "50" }
        // The next one costs more than is left.
        compose.onNodeWithContentDescription("Next character").performClick()
        compose.waitForText("GET BOLT")
        compose.onNodeWithTag("run_buy").assertIsNotEnabled()
        compose.onNodeWithTag("run_missions").performScrollTo().assertIsDisplayed()
        Thread.sleep(400); compose.waitForIdle()
        shot("skyline_missions")
    }

    @Test fun aRunFromStartToEndAndOn() {
        open("coins" to "500")
        compose.waitUntil(WAIT_MS) { runCatching { compose.onNodeWithContentDescription("500 coins").assertIsDisplayed() }.isSuccess }
        compose.onNodeWithTag("run_play").performClick()
        compose.waitForText("Tap to run")
        compose.waitForIdle()
        shot("skyline_ready")
        compose.onNodeWithTag("run_field").performTouchInput { click(center) }
        compose.advance(1_200)
        compose.onNodeWithTag("run_field").performTouchInput { swipe(center, center + Offset(0f, -300f), 60) }
        compose.advance(250)
        shot("skyline_jump")
        compose.onNodeWithContentDescription("Pause").performClick()
        compose.waitForTag("run_paused")
        shot("skyline_paused")
        compose.onNodeWithTag("run_resume").performClick()
        // Left alone, the runner soon meets something.
        var n = 0
        while (n++ < 200 && !compose.hasText("RUN AGAIN")) passTime(500)
        shot("skyline_over")
        compose.onNodeWithText("Carry on for 100 coins").performClick()
        passTime(300)
        compose.onNodeWithTag("run_score").assertIsDisplayed()
        n = 0
        while (n++ < 200 && !compose.hasText("RUN AGAIN")) passTime(500)
        // Only once in a run.
        assertFalse(compose.hasText("Carry on", substring = true))
        compose.onNodeWithTag("run_menu").performClick()
        compose.waitForTag("skyline_home")
        compose.waitUntil(WAIT_MS) { compose.waitForIdle(); (stored("coins")?.toInt() ?: 0) >= 400 }
    }

    /** Compositions so far, anywhere on the screen. */
    private fun recomposed() = Recomposer.runningRecomposers.value.sumOf { it.changeCount }

    @Test fun aRunOnlyDrawsAndAWaitingGameRests() {
        open()
        compose.onNodeWithTag("run_play").performClick()
        compose.waitForText("Tap to run")
        passTime(2_000)
        val waiting = recomposed()
        passTime(2_000)
        assertEquals("waiting for the first tap", waiting, recomposed())
        compose.onNodeWithTag("run_field").performTouchInput { click(center) }
        passTime(300)
        val before = recomposed()
        val from = score()
        compose.advance(1_500, 16)
        val points = score() - from
        assertTrue("running: $points", points > 8)
        // One small text for each new score, and nothing else: about ninety frames were drawn.
        assertTrue("$points points, ${recomposed() - before} compositions", recomposed() - before <= points + 4)
        compose.onNodeWithContentDescription("Pause").performClick()
        compose.waitForTag("run_paused")
        passTime(500)
        val paused = recomposed()
        passTime(2_000)
        assertEquals("paused", paused, recomposed())
    }

    private fun score() = compose.onNodeWithTag("run_score").fetchSemanticsNode().config[SemanticsProperties.Text].first().text.toInt()

    @Test fun buttonsInsteadOfSwipesAndSettings() {
        open("controls" to "buttons")
        compose.onNodeWithTag("run_settings").performScrollTo().performClick()
        compose.waitForText("BUTTONS")
        shot("skyline_settings")
        compose.onNodeWithText("Done").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("run_play").performScrollTo().performClick()
        compose.waitForText("Tap to run")
        shot("skyline_buttons")
        compose.onNodeWithContentDescription("Jump").performTouchInput { click(center) }
        passTime(300)
        compose.onNodeWithContentDescription("Pause").assertIsDisplayed()
    }
}
