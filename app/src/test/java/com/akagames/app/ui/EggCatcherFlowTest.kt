package com.akagames.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.akagames.app.AkaGamesApplication
import com.akagames.app.MainActivity
import com.akagames.app.data.ThemeMode
import com.akagames.app.games.eggcatcher.Lane
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.random.Random

/** Egg Catcher through its screens: the menu, a round with buttons, taps and keys, pausing, game over, and small and large screens. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-port-xhdpi")
class EggCatcherFlowTest {
    @get:Rule val compose = createEmptyComposeRule()
    private var scenario: ActivityScenario<MainActivity>? = null
    private val container get() = ApplicationProvider.getApplicationContext<AkaGamesApplication>().container

    @After fun close() { scenario?.close() }

    private fun open(theme: ThemeMode = ThemeMode.Dark, fontScale: Float = 1f) {
        RuntimeEnvironment.setFontScale(fontScale)
        container.random = Random(4)
        runBlocking { container.settings.setThemeMode(theme) }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        compose.waitForTag("game_library")
        compose.openGameFromLibrary("eggcatcher", grid = true)
        compose.waitForTag("egg_menu")
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        scenario!!.onActivity { a ->
            val view = a.window.decorView
            val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
            File("build/screenshots").apply { mkdirs() }.resolve("$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun screen() = compose.onNodeWithTag("egg_screen").description()
    private fun score() = Regex("Score (\\d+)").find(screen())!!.groupValues[1].toInt()
    private fun shown(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    /** Moves the basket to the oldest egg until [points] are scored. */
    private fun catchEggs(points: Int, move: (Lane) -> Unit) {
        var steps = 0
        while (score() < points) {
            check(steps++ < 900) { "stuck: ${screen()}" }
            val next = Regex("Eggs: ([a-z ]+)").find(screen())?.groupValues?.get(1)
            val lane = Lane.entries.firstOrNull { it.label.lowercase() == next }
            if (lane != null && !screen().contains("basket ${lane.label.lowercase()}")) move(lane)
            compose.advance(100)
        }
    }

    private fun button(lane: Lane) { compose.onNodeWithTag("egg_button_${lane.name}").performClick() }

    @Test fun aRoundFromTheMenuToGameOverAndBack() {
        open()
        shot("egg_menu")
        compose.onNodeWithTag("egg_play_B").performClick()
        compose.waitForTag("egg_ready")
        shot("egg_ready")
        compose.advance(2_000)

        // Every button puts the basket in its own position at once.
        for (lane in Lane.entries.reversed()) {
            button(lane)
            compose.waitForIdle()
            assertTrue(screen(), screen().contains("basket ${lane.label.lowercase()}"))
        }
        catchEggs(4, ::button)
        // A tap on a quarter of the screen does the same, and so do the keys.
        for ((lane, x, y) in listOf(Triple(Lane.UpperLeft, 0.2f, 0.3f), Triple(Lane.LowerRight, 0.8f, 0.8f), Triple(Lane.UpperRight, 0.8f, 0.3f), Triple(Lane.LowerLeft, 0.2f, 0.8f))) {
            compose.onNodeWithTag("egg_screen").performTouchInput { click(Offset(width * x, height * y)) }
            compose.waitForIdle()
            assertTrue(screen(), screen().contains("basket ${lane.label.lowercase()}"))
        }
        for ((key, lane) in listOf(Key.Q to Lane.UpperLeft, Key.L to Lane.LowerRight, Key.P to Lane.UpperRight, Key.A to Lane.LowerLeft)) {
            compose.onNodeWithTag("egg_play").performKeyInput { pressKey(key) }
            compose.waitForIdle()
            assertTrue(screen(), screen().contains("basket ${lane.label.lowercase()}"))
        }
        shot("egg_playing")

        // Pause: nothing moves, and the buttons do nothing.
        compose.onNodeWithContentDescription("Pause").performClick()
        compose.waitForTag("egg_paused")
        shot("egg_paused")
        val paused = screen()
        compose.onNodeWithTag("egg_button_UpperRight").performSemanticsAction(SemanticsActions.OnClick)
        compose.advance(3_000)
        assertEquals(paused, screen())
        compose.onNodeWithTag("egg_resume").performClick()
        compose.advance(300)

        // Leaving the app pauses too, and it stays paused on return.
        scenario!!.moveToState(Lifecycle.State.CREATED)
        scenario!!.moveToState(Lifecycle.State.RESUMED)
        compose.waitForTag("egg_paused")
        // Restart asks first, then starts the same game from nothing.
        compose.onNodeWithTag("egg_restart").performClick()
        compose.onNodeWithText("Restart this round?").assertIsDisplayed()
        compose.onNodeWithText("Keep playing").performClick()
        compose.onNodeWithTag("egg_restart").performClick()
        compose.onAllNodesWithTag("egg_paused").fetchSemanticsNodes()
        compose.onNode(androidx.compose.ui.test.hasText("Restart") and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.isDialog())).performClick()
        compose.waitForTag("egg_ready")
        assertEquals(0, score())
        assertTrue(screen().contains("Game B"))

        // Catch a few, then stand still until the third miss.
        catchEggs(3, ::button)
        val before = score()
        var waited = 0
        var broken = false
        while (!shown("egg_game_over") && waited < 90_000) {
            compose.advance(200); waited += 200
            if (!broken && screen().contains("½ of 3") || screen().contains(" 1 of 3")) { if (!broken) shot("egg_miss"); broken = true }
        }
        assertTrue("no game over: ${screen()}", shown("egg_game_over"))
        compose.advance(400)
        val final = score()
        assertTrue(final >= before)
        compose.waitForText("★ NEW HIGH SCORE ★")
        shot("egg_game_over")
        val over = screen()
        compose.onNodeWithTag("egg_button_UpperRight").performSemanticsAction(SemanticsActions.OnClick)
        compose.advance(1_000)
        assertEquals(over, screen())
        compose.waitUntil(WAIT_MS) { compose.waitForIdle(); runBlocking { container.records.bests.first() }["eggcatcher_b"] == final }

        // Play again, then out through the menu to the library, which shows the best.
        compose.onNodeWithTag("egg_again").performClick()
        compose.waitForTag("egg_ready")
        assertEquals(0, score())
        compose.onNodeWithContentDescription("Back to menu").performClick()
        compose.onNodeWithText("Leave").performClick()
        compose.waitForTag("egg_menu")
        compose.onNodeWithTag("egg_high_scores").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(final.toString()).assertExists()
        compose.onNodeWithContentDescription("Back to games").performClick()
        compose.waitForTag("game_library")
        assertEquals("eggcatcher", runBlocking { container.records.recentGameId.first() })
        compose.waitForText("Best: Game B $final", substring = true)
    }

    @Test fun helpAndSoundSettings() {
        open(ThemeMode.Light)
        shot("egg_menu_light")
        compose.onNodeWithTag("egg_help").performScrollTo().performClick()
        compose.waitForTag("egg_help_page")
        for (lane in Lane.entries) compose.onNodeWithText("${lane.ordinal + 1}. ${lane.label}").assertExists()
        shot("egg_help")
        compose.onNodeWithContentDescription("Back to menu").performClick()
        compose.onNodeWithTag("egg_settings").performScrollTo().performClick()
        compose.waitForTag("game_settings")
        compose.onNodeWithContentDescription("Sounds: OFF").performClick()
        compose.waitUntil(WAIT_MS) { compose.waitForIdle(); runBlocking { container.gamePrefs.prefs("eggcatcher").first() }["sound"] == "off" }
        compose.onNodeWithTag("settings_done").performScrollTo().performClick()
        // The same switch is on the game's top line.
        compose.onNodeWithTag("egg_play_A").performScrollTo().performClick()
        compose.waitForTag("egg_screen")
        compose.onNodeWithContentDescription("Turn sound on").performClick()
        compose.waitUntil(WAIT_MS) { compose.waitForIdle(); runBlocking { container.gamePrefs.prefs("eggcatcher").first() }["sound"] == "on" }
        compose.onNodeWithContentDescription("Turn sound off").assertIsDisplayed()
        compose.advance(4_000)
        shot("egg_playing_light")
    }

    /** The screen keeps its shape, and it and every button fit without overlapping. */
    private fun checkRound(name: String) {
        compose.onNodeWithTag("egg_play_A").performScrollTo().performClick()
        compose.waitForTag("egg_screen")
        compose.advance(5_000)
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        val screen = compose.onNodeWithTag("egg_screen").assertIsDisplayed().getUnclippedBoundsInRoot()
        shot("egg_$name")
        assertEquals("$name shape", 1.6f, (screen.width - 10.dp) / (screen.height - 10.dp), 0.03f)
        assertTrue("$name screen too small: $screen", screen.width >= 240.dp)
        val buttons = Lane.entries.map { compose.onNodeWithTag("egg_button_${it.name}").assertIsDisplayed().getUnclippedBoundsInRoot() }
        for (b in buttons + screen) assertTrue("$name: $b off screen", b.left >= root.left && b.right <= root.right && b.top >= root.top && b.bottom <= root.bottom)
        for (b in buttons) {
            assertTrue("$name: small button $b", b.width >= 84.dp && b.height >= 84.dp)
            assertTrue("$name: $b over the screen $screen", b.right <= screen.left || b.left >= screen.right || b.top >= screen.bottom)
        }
        // Left buttons on the left, upper above lower.
        assertTrue(buttons[0].right <= buttons[2].left && buttons[0].bottom <= buttons[1].top && buttons[2].bottom <= buttons[3].top)
        compose.onNodeWithContentDescription("Pause").performClick()
        compose.waitForTag("egg_paused")
        compose.advance(400)
        shot("egg_${name}_paused")
        for (tag in listOf("egg_resume", "egg_restart", "egg_main_menu")) {
            val b = compose.onNodeWithTag(tag).performScrollTo().assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue("$name: $tag off screen", b.left >= root.left && b.right <= root.right)
        }
    }

    @Test @Config(sdk = [35], qualifiers = "w320dp-h568dp-port-xhdpi")
    fun smallPhoneWithLargeText() { open(fontScale = 2f); shot("egg_menu_small"); checkRound("small") }

    @Test @Config(sdk = [35], qualifiers = "w800dp-h1280dp-port-mdpi")
    fun tablet() { open(); checkRound("tablet") }

    @Test @Config(sdk = [35], qualifiers = "w640dp-h320dp-land-xhdpi")
    fun sidewaysOnASmallPhone() {
        runBlocking { container.gamePrefs.set("eggcatcher", "hold", "Sideways") }
        open()
        shot("egg_menu_sideways")
        checkRound("sideways")
    }

    @Test @Config(sdk = [35], qualifiers = "w914dp-h411dp-land-xhdpi")
    fun sidewaysOnALongPhone() { open(); checkRound("sideways_long") }
}
