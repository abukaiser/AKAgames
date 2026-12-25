package com.akagames.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.akagames.app.AkaGamesApplication
import com.akagames.app.MainActivity
import com.akagames.app.data.SavedGame
import com.akagames.app.data.ThemeMode
import com.akagames.app.games.carrom.BoardLook
import com.akagames.app.games.carrom.CarromBoard
import com.akagames.app.games.carrom.CarromCodec
import com.akagames.app.games.carrom.CarromLevel
import com.akagames.app.games.carrom.CarromMatch
import com.akagames.app.games.carrom.CarromMode
import com.akagames.app.games.carrom.CarromRules
import com.akagames.app.games.carrom.CarromStats
import com.akagames.app.games.carrom.CarromTable
import com.akagames.app.games.carrom.CarromWorld
import com.akagames.app.games.carrom.CoinLook
import com.akagames.app.games.carrom.StrikerLook
import com.akagames.app.games.spades.Player
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File
import kotlin.random.Random

/** Carrom through its screens: every page, matches played by touch, pausing, saving, winning, and small and large screens. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-port-xhdpi")
class CarromFlowTest {
    @get:Rule val compose = createEmptyComposeRule()
    private var scenario: ActivityScenario<MainActivity>? = null
    private val container get() = ApplicationProvider.getApplicationContext<AkaGamesApplication>().container

    @After fun close() { scenario?.close() }

    private fun open(prefs: Map<String, String> = emptyMap(), fontScale: Float = 1f, theme: ThemeMode = ThemeMode.Dark) {
        RuntimeEnvironment.setFontScale(fontScale)
        container.random = Random(4)
        runBlocking {
            container.settings.setThemeMode(theme)
            if (prefs.isNotEmpty()) container.gamePrefs.setAll("carrom", prefs)
        }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        compose.waitForTag("game_library")
        compose.openGameFromLibrary("carrom", grid = true)
        compose.waitForTag("carrom_home")
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        scenario!!.onActivity { a ->
            val view = a.window.decorView
            val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
            File("build/screenshots").apply { mkdirs() }.resolve("$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun shown(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun prefs() = runBlocking { container.gamePrefs.prefs("carrom").first() }
    private fun turn() = compose.onNodeWithTag("carrom_turn").fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)!!.joinToString()
    private fun tap(tag: String) { compose.waitForTag(tag); compose.onNodeWithTag(tag).performScrollTo().performClick(); compose.waitForIdle() }
    private fun until(what: String, seconds: Int = 40, done: () -> Boolean) {
        repeat(seconds * 10) { if (done()) return; compose.advance(100, 50); compose.mainClock.advanceTimeBy(100) }
        throw AssertionError("waited in vain: $what; ${if (shown("carrom_turn")) turn() else ""}")
    }

    private fun power() = compose.onNodeWithTag("carrom_power").fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)

    /** Pulls back on the board by ([dx], [dy]) of its width; [hold] sees the aim before the finger lifts. */
    private fun pull(dx: Float, dy: Float, hold: () -> Unit = {}) {
        val board = compose.onNodeWithTag("carrom_board")
        board.performTouchInput { down(center); moveBy(Offset(width * dx / 2, height * dy / 2)); moveBy(Offset(width * dx / 2, height * dy / 2)) }
        compose.waitForIdle()
        hold()
        board.performTouchInput { up() }
        compose.waitForIdle()
    }

    private val aiming = "Slide the striker"

    @Test fun everyPageOpensAndCloses() {
        open()
        compose.onNodeWithText("Carrom").assertIsDisplayed()
        shot("carrom_home")
        tap("carrom_computer"); compose.waitForTag("carrom_setup"); shot("carrom_setup_computer")
        for (mode in CarromMode.entries) compose.onNodeWithTag("carrom_start_${mode.id}").performScrollTo().assertIsDisplayed().assertHasClickAction()
        compose.onNodeWithContentDescription("Players: 4 players (2 v 2)").performClick()
        compose.waitUntil(WAIT_MS) { prefs()["players"] == "4" }
        compose.onNodeWithContentDescription("Back").performClick()
        tap("carrom_same_phone"); compose.waitForTag("carrom_setup"); shot("carrom_setup_phone")
        compose.onNodeWithContentDescription("Back").performClick()
        tap("carrom_designs"); compose.waitForTag("carrom_design_page"); shot("carrom_designs")
        compose.onNodeWithContentDescription("Strikers: Mandala, locked. Win 12 matches").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithContentDescription("Strikers: Waves").performScrollTo().performClick()
        compose.waitUntil(WAIT_MS) { prefs()["striker"] == "Ocean" }
        compose.onNodeWithContentDescription("Boards: Dark walnut").performScrollTo().performClick()
        compose.waitUntil(WAIT_MS) { prefs()["board"] == "Walnut" }
        shot("carrom_designs_boards")
        compose.onNodeWithContentDescription("Back").performClick()
        tap("carrom_stats"); compose.waitForTag("carrom_stats_page"); shot("carrom_stats")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithContentDescription("How to play").performClick()
        compose.waitForTag("carrom_tutorial")
        for (step in 1..10) {
            shot("carrom_lesson_$step")
            tap("carrom_lesson_next")
        }
        compose.waitForTag("carrom_home")
        shot("carrom_home_walnut")
        compose.onNodeWithContentDescription("Back to games").performClick()
        compose.waitForTag("game_library")
    }

    @Test fun aMatchAgainstTheComputerByTouch() {
        open()
        tap("carrom_play")
        compose.waitForTag("carrom_board")
        compose.advance(300)
        assertTrue(turn(), turn().startsWith(aiming))
        shot("carrom_play_start")
        // The slider moves the striker; TalkBack can too.
        val slider = compose.onNodeWithTag("carrom_slider")
        slider.performTouchInput { down(center); moveTo(Offset(width * 0.75f, centerY)); up() }
        compose.waitForIdle()
        fun place() = slider.fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)!!.substringBefore(' ').toInt()
        assertTrue("striker at ${place()}%", place() in 70..85)
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(0.5f) }
        compose.waitForIdle()
        assertEquals(50, place())
        // A pull shows the power; back to where it began cancels.
        val board = compose.onNodeWithTag("carrom_board")
        board.performTouchInput { down(center); moveBy(Offset(0f, height * 0.2f)) }
        compose.waitForIdle()
        assertTrue(power()!!, power()!!.substringBefore(' ').toInt() in 20..80)
        shot("carrom_aim")
        board.performTouchInput { moveBy(Offset(0f, -height * 0.2f)); up() }
        compose.waitForIdle()
        assertEquals("0 percent", power())
        assertTrue(turn().startsWith(aiming))
        // Now for real.
        pull(0.02f, 0.45f) { assertEquals("100 percent", power()); shot("carrom_aim_full") }
        assertEquals("Your shot…", turn())
        compose.advance(250); shot("carrom_break")
        until("the computer's turn or another of mine") { "aiming" in turn() || turn().startsWith(aiming) }
        compose.advance(500); shot("carrom_news")
        until("the computer to pull back") { "aiming" in turn() && power() != "0 percent" || turn().startsWith(aiming) }
        shot("carrom_computer_aims")
        // A few more turns, shooting whenever it is ours.
        var mine = 0
        until("three more shots", 200) {
            if (turn().startsWith(aiming) || turn().startsWith("Cover")) { pull(0.05f * (mine % 3 - 1), 0.25f); mine++ }
            mine >= 3 || shown("carrom_result")
        }
    }

    @Test fun pausingLeavingSavingAndCarryingOn() {
        open()
        tap("carrom_play")
        compose.waitForTag("carrom_board")
        pull(0f, 0.45f)
        compose.advance(200)
        // The app goes to the background in mid-shot, and comes back paused.
        scenario!!.moveToState(Lifecycle.State.CREATED)
        scenario!!.moveToState(Lifecycle.State.RESUMED)
        compose.waitForTag("carrom_paused")
        assertEquals("Your shot…", turn())
        shot("carrom_paused")
        compose.advance(5_000)
        assertEquals("nothing moves while paused", "Your shot…", turn())
        compose.waitUntil(WAIT_MS) { SavedGame.KEY in prefs() }
        // Turning the phone (or a new theme) keeps the match.
        scenario!!.recreate()
        compose.waitForTag("carrom_paused")
        compose.onNodeWithText("Settings").performClick()
        compose.waitForTag("game_settings")
        compose.onNodeWithTag("settings_done").performScrollTo().performClick()
        compose.onNodeWithText("How to play").performClick()
        compose.waitForTag("carrom_tutorial")
        compose.onNodeWithText("Skip").performScrollTo().performClick()
        compose.onNodeWithText("Resume").performClick()
        until("the shot to end") { turn() != "Your shot…" }
        compose.onNodeWithContentDescription("Pause").performClick()
        compose.waitForTag("carrom_paused")
        compose.onNodeWithText("Quit match").performClick()
        compose.waitForText("Save this game?")
        compose.onNodeWithText("Save").performClick()
        compose.waitForTag("carrom_home")
        compose.waitForTag("carrom_continue")
        shot("carrom_home_continue")
        // A new match asks first.
        tap("carrom_play")
        compose.waitForText("Start a new match?")
        compose.onNodeWithText("Cancel").performClick()
        tap("carrom_continue")
        compose.waitForTag("carrom_board")
        until("the match to carry on") { turn().startsWith(aiming) || "aiming" in turn() }
        compose.onNodeWithContentDescription("Pause").performClick()
        compose.onNodeWithText("Restart").performClick()
        compose.waitForText("Restart this round?")
        compose.onNode(androidx.compose.ui.test.hasText("Restart") and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.isDialog())).performClick()
        until("a fresh match") { turn().startsWith(aiming) }
        compose.onNodeWithContentDescription("Pause").performClick()
        compose.onNodeWithText("Quit match").performClick()
        compose.waitForText("Save this game?")
        compose.onNodeWithText("Don't save").performClick()
        compose.waitForTag("carrom_home")
        compose.waitUntil(WAIT_MS) { SavedGame.KEY !in prefs() }
    }

    /** A saved Disc Pool match, one easy coin from the end. */
    private fun nearlyWon(players: Int, computer: Boolean): Map<String, String> {
        val you = Player("You", null, 0, "you")
        val w = CarromWorld()
        w.put(1, 500.0, 190.0)
        w.put(10, 60.0, 400.0)
        val seats = if (computer) CarromTable.computerSeats(you, players, Random(3)) else CarromTable.phoneSeats(you, players)
        val s = CarromTable.Snapshot(CarromMatch(CarromRules(CarromMode.DiscPool), players, left = listOf(1, 1), shots = 20), w, seats, 0, CarromLevel.Easy)
        return mapOf(SavedGame.KEY to SavedGame.write(CarromCodec.save(s)), SavedGame.ABOUT to CarromCodec.about(s))
    }

    /** From the middle of the base line onto the side of that coin away from the top right pocket: a cut, so the striker stays out. */
    private fun winningShot() {
        val px = CarromBoard.pocketX[1] - 500.0; val py = CarromBoard.pocketY[1] - 190.0
        val gap = (CarromBoard.COIN_R + CarromBoard.STRIKER_R) / kotlin.math.hypot(px, py)
        val dx = 370.0 - (500.0 - px * gap); val dy = CarromBoard.BASE_Y - (190.0 - py * gap)
        val board = compose.onNodeWithTag("carrom_board").getUnclippedBoundsInRoot().width.value
        // As far as the game takes for half power.
        val far = (10 + 0.5f * (minOf(135f, board * 0.42f) - 10)) / board
        val d = kotlin.math.hypot(dx, dy)
        pull((dx / d * far).toFloat(), (dy / d * far).toFloat())
    }

    @Test fun winningShowsTheResultCountsItAndOffersAnother() {
        open(nearlyWon(2, computer = true))
        tap("carrom_continue")
        compose.waitForTag("carrom_board")
        winningShot()
        until("the result") { shown("carrom_result") }
        compose.advance(700)
        shot("carrom_win")
        compose.onNodeWithText("You win!").assertIsDisplayed()
        compose.waitUntil(WAIT_MS) { CarromStats.parse(prefs()["stats"]).won == 1 }
        compose.waitUntil(WAIT_MS) { SavedGame.KEY !in prefs() }
        assertEquals(1, runBlocking { container.records.bests.first() }["carrom"])
        compose.onNodeWithText("Play again").performClick()
        compose.waitForIdle()
        assertTrue(!shown("carrom_result"))
        until("the rival to break") { "aiming" in turn() || "shot" in turn() }
        compose.onNodeWithContentDescription("Pause").performClick()
        compose.onNodeWithText("Quit match").performClick()
        compose.waitForText("Save this game?")
        compose.onNodeWithText("Don't save").performClick()
        compose.waitForTag("carrom_home")
        // One win opens the first striker.
        tap("carrom_designs")
        compose.onNodeWithContentDescription("Strikers: Leaves").performScrollTo().performClick()
        compose.waitUntil(WAIT_MS) { prefs()["striker"] == "Leaf" }
    }

    @Test fun twoAndFourPeopleOnOnePhone() {
        open(mapOf("players" to "4", "name" to "Rima"))
        tap("carrom_same_phone")
        compose.onNodeWithTag("carrom_start_freestyle").performScrollTo().performClick()
        compose.waitForTag("carrom_board")
        compose.advance(300)
        shot("carrom_four")
        compose.onNodeWithTag("carrom_score").assertIsDisplayed()
        pull(0f, 0.03f + 0.1f)
        until("the next player") { compose.onNodeWithTag("carrom_board").description().contains(aiming) }
        compose.advance(1_200)
        shot("carrom_four_second")
        compose.onNodeWithContentDescription("Player 2, playing now", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Pause").performClick()
        compose.onNodeWithText("Quit match").performClick()
        compose.waitForText("Save this game?")
        compose.onNodeWithText("Don't save").performClick()
        compose.waitForTag("carrom_home")
        // Two people with the phone flat between them: the whole table turns round for the second.
        runBlocking { container.gamePrefs.setAll("carrom", mapOf("players" to "2", "seating" to "Facing")) }
        tap("carrom_same_phone")
        compose.onNodeWithTag("carrom_start_classic").performScrollTo().performClick()
        compose.waitForTag("carrom_board")
        pull(0f, 0.12f)
        until("the other side") { turn().startsWith(aiming) }
        compose.advance(1_200)
        shot("carrom_facing_second")
        // The second player pulls towards themselves, which is up the screen: the touches turn with the table.
        pull(0f, 0.2f) { assertTrue(power() != "0 percent") }
        assertTrue(turn(), "shot" in turn())
    }

    private fun dialogShot(name: String) {
        compose.waitForIdle()
        compose.runOnUiThread {
            val view = ShadowDialog.getLatestDialog().window!!.decorView
            val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
            File("build/screenshots").apply { mkdirs() }.resolve("$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun design(strip: String, what: String): SemanticsNodeInteraction {
        compose.onNodeWithTag("carrom_strip_$strip").performScrollTo().performScrollToNode(hasContentDescription("$strip: $what"))
        return compose.onNodeWithContentDescription("$strip: $what")
    }

    @Test fun designsAreChosenInSettingsInTheMiddleOfAMatch() {
        open(mapOf("stats" to CarromStats(played = 5, won = 5).format()))
        tap("carrom_play")
        compose.waitForTag("carrom_board")
        val before = turn()
        compose.onNodeWithContentDescription("Pause").performClick()
        compose.waitForTag("carrom_paused")
        compose.onNodeWithText("Settings").performClick()
        compose.waitForTag("game_settings")
        dialogShot("carrom_settings_designs")
        design("Board", "Midnight, locked. Win 10 matches").assertIsNotEnabled()
        design("Board", "Alpona").performClick()
        design("Striker", "Galaxy, locked. Win 15 matches").assertIsNotEnabled()
        design("Striker", "Shapla").performClick()
        design("Coins (guti)", "Blossom").performClick()
        compose.waitUntil(WAIT_MS) { prefs().let { it["board"] == "Alpona" && it["striker"] == "Shapla" && it["coins"] == "Rose" } }
        design("Board", "Alpona").assertIsSelected()
        dialogShot("carrom_settings_chosen")
        compose.onNodeWithTag("settings_done").performScrollTo().performClick()
        compose.onNodeWithText("Resume").performClick()
        compose.waitForIdle()
        assertEquals("the match goes on as it was", before, turn())
        shot("carrom_play_alpona")
    }

    /** Every board with every kind of coin and striker on it, to look at. */
    @Test fun everyDesignDrawsATable() {
        for ((i, board) in BoardLook.entries.withIndex()) {
            val coins = CoinLook.entries[i % CoinLook.entries.size]
            val striker = StrikerLook.entries[(i + 4) % StrikerLook.entries.size]
            open(mapOf("stats" to CarromStats(played = 20, won = 20).format(), "board" to board.name, "coins" to coins.name, "striker" to striker.name))
            tap("carrom_play")
            compose.waitForTag("carrom_board")
            shot("carrom_table_${board.name.lowercase()}")
            scenario?.close()
            scenario = null
            runBlocking { container.gamePrefs.remove("carrom", SavedGame.KEY, SavedGame.ABOUT) }
        }
    }

    @Test fun settingsSaveAndResetOnlyCarrom() {
        open(mapOf("stats" to CarromStats(played = 5, won = 4, lost = 1, coins = 40).format(), "name" to "Rima", "striker" to "Flame", "target" to "160"))
        runBlocking { container.gamePrefs.set("spades", "target", "300") }
        tap("carrom_stats")
        compose.onNodeWithText("80%").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        tap("carrom_settings")
        compose.waitForTag("game_settings")
        compose.onNodeWithContentDescription("Sounds: OFF").performClick()
        compose.onNodeWithContentDescription("Computer's skill: Hard").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Queen after a coin: ON").performScrollTo().performClick()
        compose.waitUntil(WAIT_MS) { prefs().let { it["sound"] == "off" && it["level"] == "Hard" && it["queen_later"] == "on" } }
        compose.onNodeWithText("Reset Carrom").performScrollTo().performClick()
        compose.waitForText("Reset Carrom?")
        compose.onNodeWithText("Reset").performClick()
        compose.waitUntil(WAIT_MS) { prefs().let { "stats" !in it && "level" !in it && "striker" !in it } }
        assertEquals("Rima", prefs()["name"])
        assertEquals("300", runBlocking { container.gamePrefs.prefs("spades").first() }["target"])
        assertNull(prefs()["target"])
    }

    @Test fun aRoomForFriendsOpensFillsAndStarts() {
        open(mapOf("players" to "4", "name" to "Rima"))
        tap("carrom_friends")
        compose.waitForTag("carrom_friends_menu")
        shot("carrom_friends_menu")
        tap("carrom_join")
        compose.waitForTag("carrom_join_page")
        compose.onNodeWithTag("carrom_code").performTextInput("hello")
        tap("carrom_join_code")
        compose.waitUntil(WAIT_MS) { compose.hasText("That isn't a room code", substring = true) || compose.hasText("isn't on a Wi-Fi", substring = true) }
        shot("carrom_join")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitForTag("carrom_friends_menu")
        tap("carrom_host")
        compose.waitForTag("carrom_host_lobby")
        compose.advance(500)
        shot("carrom_lobby")
        compose.onNodeWithTag("carrom_seat_0").assertIsDisplayed()
        tap("carrom_friends_start")
        compose.waitForTag("carrom_board")
        until("the host's turn") { turn().startsWith(aiming) }
        compose.onNodeWithContentDescription("Pause").performClick()
        compose.waitForTag("carrom_paused")
        shot("carrom_friends_menu_open")
        compose.onNodeWithText("Close the room").performClick()
        compose.waitForText("Close the room?")
        compose.onNode(androidx.compose.ui.test.hasText("Close the room") and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.isDialog())).performClick()
        compose.waitForTag("carrom_friends_menu")
    }

    private fun fits(name: String, minBoard: Int) {
        open(nearlyWon(4, computer = true))
        shot("carrom_home_$name")
        tap("carrom_continue")
        compose.waitForTag("carrom_board")
        compose.advance(300)
        shot("carrom_play_$name")
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        val board = compose.onNodeWithTag("carrom_board").getUnclippedBoundsInRoot()
        assertTrue("board ${board.width}", board.width.value >= minBoard && board.width == board.height)
        val slider = compose.onNodeWithTag("carrom_slider").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("slider under the board", slider.top >= board.bottom && slider.bottom <= root.bottom)
        assertTrue("slider ${slider.width}", slider.width.value >= 150)
        for (b in listOf("Pause", "Turn sound off")) compose.onNodeWithContentDescription(b).assertIsDisplayed()
        winningShot()
        until("the result") { shown("carrom_result") }
        compose.advance(600)
        shot("carrom_win_$name")
        compose.onNodeWithText("Back to Carrom's menu").performScrollTo().assertIsDisplayed()
    }

    @Test @Config(sdk = [35], qualifiers = "w320dp-h533dp-port-hdpi") fun fitsASmallPhone() = fits("small", 280)
    @Test @Config(sdk = [35], qualifiers = "w800dp-h1280dp-port-hdpi") fun fitsATablet() = fits("tablet", 700)
    @Test @Config(sdk = [35], qualifiers = "w360dp-h800dp-port-xhdpi") fun fitsWithVeryLargeText() {
        RuntimeEnvironment.setFontScale(2f)
        open(nearlyWon(2, computer = false), fontScale = 2f, theme = ThemeMode.Light)
        shot("carrom_home_bigtext")
        tap("carrom_continue")
        compose.waitForTag("carrom_board")
        compose.advance(300)
        shot("carrom_play_bigtext")
        val board = compose.onNodeWithTag("carrom_board").getUnclippedBoundsInRoot()
        assertTrue("board ${board.width}", board.width.value >= 300)
        compose.onNodeWithTag("carrom_slider").assertIsDisplayed()
        compose.onNodeWithTag("carrom_turn").assertTextContains(aiming, substring = true)
    }
}
