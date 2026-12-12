package com.akagames.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.akagames.app.AkaGamesApplication
import com.akagames.app.GameRegistry
import com.akagames.app.MainActivity
import com.akagames.app.data.LibraryLayout
import com.akagames.app.data.ScoreDirection
import com.akagames.app.data.ThemeMode
import com.akagames.app.games.numberslide.SlideSolver
import com.akagames.app.games.sudoku.SudokuRules
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import com.akagames.app.BuildConfig
import androidx.compose.ui.test.performScrollTo
import org.junit.After
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onAllNodesWithText
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-port-xhdpi")
class AppFlowTest {
    @get:Rule val compose = createEmptyComposeRule()
    private lateinit var scenario: ActivityScenario<MainActivity>

    private val container get() = ApplicationProvider.getApplicationContext<AkaGamesApplication>().container

    @Before fun launch() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        compose.waitForTag("game_library")
    }

    @After fun close() = scenario.close()

    private fun backToLibraryViaHeader() {
        compose.onNodeWithContentDescription("Back to games").performClick()
        compose.waitForTag("game_library")
    }

    @Test fun everyGameLaunchesFromGridAndListAndReturns() {
        compose.onNodeWithText("Games").assertIsDisplayed()
        for (grid in listOf(true, false)) {
            if (!grid) {
                compose.onNodeWithTag("layout_toggle").performClick()
                compose.waitForTag("game_row_${GameRegistry.all.first().id}")
            }
            for (game in GameRegistry.all) {
                compose.onNodeWithText(game.description).assertExists()
                compose.openGameFromLibrary(game.id, grid)
                compose.onNodeWithContentDescription("Restart").assertIsDisplayed()
                compose.onNodeWithContentDescription("How to play").assertIsDisplayed()
                compose.onNodeWithText(game.title).assertIsDisplayed()
                backToLibraryViaHeader()
            }
        }
        // The most recent game offers a one-tap "Play again" entry, once the visit has been saved.
        val last = GameRegistry.all.last().id
        compose.waitUntil(5_000) { runBlocking { container.records.recentGameId.first() } == last }
        compose.waitForIdle()
        compose.onNodeWithTag("play_again_entry").assertIsDisplayed().performClick()
        compose.onNodeWithText(GameRegistry.all.last().title).assertIsDisplayed()
    }

    @Test fun layoutPreferenceSurvivesRecreation() {
        compose.onNodeWithTag("layout_toggle").performClick()
        compose.waitForTag("game_row_snake")
        compose.waitUntil(5_000) { runBlocking { container.settings.settings.first().libraryLayout == LibraryLayout.List } }
        scenario.recreate()
        compose.waitForTag("game_row_snake")
        assertTrue(compose.onAllNodesWithTag("game_card_snake").fetchSemanticsNodes().isEmpty())
    }

    @Test fun ticTacToeTwoPlayerWinPlayAgainAndRestartConfirm() {
        compose.openGameFromLibrary("tictactoe", grid = true)
        compose.onNodeWithText("Two Players").performClick()
        listOf(0, 3, 1, 4, 2).forEach { compose.onNodeWithTag("ttt_cell_$it").performClick() }
        compose.onNodeWithText("X wins!").assertIsDisplayed()
        assertTrue(compose.onNodeWithTag("ttt_cell_1").description().contains("winning line"))
        compose.onNodeWithTag("ttt_cell_5").performClick() // board is locked
        assertTrue(compose.onNodeWithTag("ttt_cell_5").description().endsWith("empty"))

        compose.onNodeWithText("Play again").performClick()
        assertTrue(compose.onNodeWithTag("ttt_cell_0").description().endsWith("empty"))

        // An active round asks before restarting.
        compose.onNodeWithTag("ttt_cell_8").performClick()
        compose.onNodeWithContentDescription("Restart").performClick()
        compose.onNodeWithText("Restart this round?").assertIsDisplayed()
        compose.onNodeWithText("Keep playing").performClick()
        assertTrue(compose.onNodeWithTag("ttt_cell_8").description().endsWith("X"))
        compose.onNodeWithContentDescription("Restart").performClick()
        compose.onNodeWithText("Restart").performClick()
        assertTrue(compose.onNodeWithTag("ttt_cell_8").description().endsWith("empty"))

        // Draw: X O X / X O O / O X X
        listOf(0, 1, 2, 4, 3, 5, 7, 6, 8).forEach { compose.onNodeWithTag("ttt_cell_$it").performClick() }
        compose.onNodeWithText("It's a draw").assertIsDisplayed()
        compose.onNodeWithText("Back to games").performClick()
        compose.waitForTag("game_library")
    }

    @Test fun ticTacToeComputerRepliesAndLeavingMidRoundAsksFirst() {
        compose.openGameFromLibrary("tictactoe", grid = true)
        compose.onNodeWithTag("ttt_cell_4").performClick()
        compose.waitForText("Computer is thinking…")
        compose.onNodeWithTag("ttt_cell_0").performClick() // ignored while the computer moves
        compose.advance(600)
        val marks = (0..8).map { compose.onNodeWithTag("ttt_cell_$it").description() }
        assertEquals(1, marks.count { it.endsWith(", X") })
        assertEquals(1, marks.count { it.endsWith(", O") })

        compose.onNodeWithTag("ttt_cell_${(0..8).first { marks[it].endsWith("empty") }}").performClick()
        compose.onNodeWithContentDescription("Back to games").performClick()
        compose.onNodeWithText("Leave this round?").assertIsDisplayed()
        compose.onNodeWithText("Leave").performClick()
        compose.waitForTag("game_library")
        compose.advance(1_000) // a pending computer move must not crash or resurface
        compose.onNodeWithTag("game_library").assertIsDisplayed()
    }

    @Test fun memoryMatchCanBeFinishedAndRecordsBest() {
        compose.openGameFromLibrary("memory", grid = true)
        fun desc(i: Int) = compose.onNodeWithTag("memory_card_$i").description()
        fun symbolOf(d: String) = d.substringAfter(", ").removeSuffix(", matched")
        fun flip(i: Int): String {
            compose.onNodeWithTag("memory_card_$i").performClick()
            return symbolOf(desc(i))
        }
        val known = mutableMapOf<Int, String>()
        var attempts = 0
        while ((0 until 16).any { !desc(it).endsWith("matched") }) {
            check(attempts++ < 40) { "memory round did not finish" }
            val a = (0 until 16).first { !desc(it).endsWith("matched") }
            val s = flip(a).also { known[a] = it }
            val partner = known.entries.firstOrNull { it.key != a && it.value == s && !desc(it.key).endsWith("matched") }?.key
            if (partner != null) {
                flip(partner)
                continue
            }
            val c = (0 until 16).first { it != a && it !in known && !desc(it).endsWith("matched") }
            known[c] = flip(c)
            if (known[c] != s) compose.advance(1_000) // wait for the mismatch to turn back over
        }
        compose.waitForText("You finished in", substring = true)
        compose.onNodeWithText("Back to games").performClick()
        compose.waitForTag("game_library")
        compose.waitForText("Best:", substring = true)
    }

    @Test fun numberSlideSolvesRecordsBestAndSurvivesBackgrounding() {
        compose.openGameFromLibrary("numberslide", grid = false.not())
        fun board(): List<Int> {
            val tiles = MutableList(9) { 0 }
            for (n in 1..8) {
                val d = compose.onNodeWithTag("slide_tile_$n").description()
                val row = Regex("row (\\d)").find(d)!!.groupValues[1].toInt() - 1
                val col = Regex("column (\\d)").find(d)!!.groupValues[1].toInt() - 1
                tiles[row * 3 + col] = n
            }
            return tiles
        }
        val path = SlideSolver.solve(board())!!
        assertTrue(path.isNotEmpty())
        // Make one move, background the app, and check the round is preserved.
        compose.onNodeWithTag("slide_tile_${board()[path.first()]}").performClick()
        scenario.moveToState(Lifecycle.State.CREATED)
        scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()
        for (index in path.drop(1)) {
            compose.onNodeWithTag("slide_tile_${board()[index]}").performClick()
        }
        compose.waitForText("You finished in ${path.size} move", substring = true)
        compose.onNodeWithText("Back to games").performClick()
        compose.waitForTag("game_library")
        val expected = if (path.size == 1) "Best: 1 move" else "Best: ${path.size} moves"
        compose.waitForText(expected)
        // Personal best is still shown after the activity is recreated.
        scenario.recreate()
        compose.waitForTag("game_library")
        compose.waitForText(expected)
    }

    @Test fun snakeStartsPausesInBackgroundAndEnds() {
        compose.openGameFromLibrary("snake", grid = true)
        compose.onNodeWithText("Ready?").assertIsDisplayed()
        compose.onNodeWithText("Start").performClick()
        compose.advance(250)
        compose.onNodeWithText("Pause").assertIsDisplayed()

        // Backgrounding pauses, and the game stays paused on return.
        scenario.moveToState(Lifecycle.State.CREATED)
        scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()
        compose.onNodeWithText("Resume").assertIsDisplayed()
        val before = compose.onNodeWithTag("snake_board").description()
        compose.advance(2_000)
        assertEquals(before, compose.onNodeWithTag("snake_board").description())

        // Rapid restarts leave a single idle round.
        repeat(4) {
            compose.onNodeWithContentDescription("Restart").performClick()
            if (compose.hasText("Restart this round?")) compose.onNodeWithText("Restart").performClick()
            compose.onNodeWithText("Start").performClick()
            compose.advance(60)
        }
        compose.onNodeWithContentDescription("Restart").performClick()
        compose.onNodeWithText("Restart").performClick()
        compose.advance(2_000)
        compose.onNodeWithText("Ready?").assertIsDisplayed()

        // Let the snake run into the right wall.
        compose.onNodeWithText("Start").performClick()
        var waited = 0
        while (!compose.hasText("Game over", substring = true) && !compose.hasText("Board cleared!") && waited < 10_000) {
            compose.advance(200); waited += 200
        }
        assertTrue(compose.hasText("Game over", substring = true))
        compose.onNodeWithText("Back to games").performClick()
        compose.waitForTag("game_library")
    }

    @Test fun snakeTurnsWithDirectionPad() {
        compose.openGameFromLibrary("snake", grid = true)
        compose.onNodeWithText("Start").performClick()
        compose.onNodeWithContentDescription("Turn up").performClick()
        compose.advance(250)
        assertTrue(compose.onNodeWithTag("snake_board").description().contains("heading up"))
        compose.onNodeWithContentDescription("Turn down").performClick() // reversal ignored
        compose.advance(250)
        assertTrue(compose.onNodeWithTag("snake_board").description().contains("heading up"))
    }

    @Test fun sudokuRoundIsPlayedToTheEnd() {
        compose.openGameFromLibrary("sudoku", grid = true)
        compose.onNodeWithTag("sudoku_board").assertIsDisplayed()
        // Read the puzzle from the cells' descriptions and solve it.
        val grid = IntArray(81) { i ->
            val d = compose.onNodeWithTag("sudoku_cell_$i").description()
            d.substringAfter(", ").substringAfter(", ").substringBefore(",").toIntOrNull() ?: 0
        }
        val solution = SudokuRules.solve(grid)!!
        val empty = grid.indices.filter { grid[it] == 0 }

        // A wrong number counts a mistake and is marked.
        val first = empty.first()
        compose.onNodeWithTag("sudoku_cell_$first").performClick()
        compose.onNodeWithTag("sudoku_digit_${solution[first] % 9 + 1}").performClick()
        compose.onNodeWithText("1/3").assertIsDisplayed()
        assertTrue(compose.onNodeWithTag("sudoku_cell_$first").description().endsWith("wrong"))
        compose.onNodeWithText("Erase").performClick()

        for (i in empty) {
            compose.onNodeWithTag("sudoku_cell_$i").performClick()
            compose.onNodeWithTag("sudoku_digit_${solution[i]}").performClick()
        }
        compose.waitForText("Easy puzzle in", substring = true)
        compose.waitForText("New best!") // the first solved puzzle is always a record
        compose.onNodeWithText("1 mistake", substring = true).assertExists()
        compose.waitUntil(5_000) { runBlocking { container.records.bests.first().containsKey("sudoku_easy") } }
        compose.onNodeWithText("Back to games").performClick()
        compose.waitForTag("game_library")
        compose.waitForText("Best: Easy", substring = true)
    }

    @Test fun skyPatrolFliesPausesAndResumes() {
        compose.openGameFromLibrary("skypatrol", grid = true)
        compose.onNodeWithTag("sky_board").assertIsDisplayed()
        assertTrue(compose.onNodeWithTag("sky_board").description().contains("Press Start"))
        compose.onNodeWithText("Start").performClick()
        compose.advance(3_000)
        // Dragging moves the plane; it keeps firing and the round runs.
        compose.onNodeWithTag("sky_board").performTouchInput { swipeLeft(startX = centerX, endX = centerX - width / 4f) }
        compose.advance(500)
        compose.onNodeWithText("Pause").performClick()
        assertTrue(compose.onNodeWithTag("sky_board").description().contains("Paused"))
        compose.onNodeWithText("Resume").assertIsDisplayed()
        // Back asks before leaving a round in progress.
        compose.onNodeWithContentDescription("Back to games").performClick()
        compose.onNodeWithText("Leave this round?").assertIsDisplayed()
        compose.onNodeWithText("Leave").performClick()
        compose.waitForTag("game_library")
    }

    @Test fun spadesBidAndPlayAWholeHand() {
        compose.openGameFromLibrary("spades", grid = true)
        compose.onNodeWithTag("spades_table").assertIsDisplayed()
        // The computer players bid until it's your turn.
        compose.advance(3_000, stepMs = 100)
        compose.waitForTag("spades_bid_confirm")
        compose.onNodeWithText("Select your bid").assertIsDisplayed()
        compose.onNodeWithText("Suggested:", substring = true).assertIsDisplayed()
        // Pick a number in the grid, then confirm it.
        compose.onNodeWithTag("spades_bid_3").performClick()
        compose.onNodeWithTag("spades_bid_confirm").assertTextContains("Bid 3", substring = true).performClick()
        compose.advance(3_000, stepMs = 100)
        assertTrue(compose.onNodeWithTag("spades_table").description().contains("You: bid 3"))
        // Play whatever is playable until the hand is scored.
        var guard = 0
        while (compose.onAllNodesWithTag("spades_next").fetchSemanticsNodes().isEmpty()) {
            check(guard++ < 200) { "hand never ended" }
            val playable = compose.onAllNodes(hasContentDescription(", playable", substring = true)).fetchSemanticsNodes()
            if (playable.isNotEmpty()) {
                // Cards overlap in the fan, so use the card's own click action rather than a tap at its centre.
                compose.onAllNodes(hasContentDescription(", playable", substring = true))[0].performSemanticsAction(SemanticsActions.OnClick)
            }
            compose.advance(1_000, stepMs = 100)
        }
        // The score sheet: each team's tricks, points for the hand and new total.
        compose.onNodeWithText("Hand 1").assertIsDisplayed()
        compose.onNodeWithTag("spades_result_0").assertIsDisplayed()
        compose.onNodeWithTag("spades_result_1").assertIsDisplayed()
        compose.onNodeWithText("The first team to 300 points wins").assertIsDisplayed()
        compose.onNodeWithTag("spades_next").performClick()
        compose.advance(3_000, stepMs = 100)
        compose.onNodeWithTag("spades_next").assertDoesNotExist()
        // Leaving mid-game asks first.
        compose.onNodeWithContentDescription("Back to games").performClick()
        compose.onNodeWithText("Leave this round?").assertIsDisplayed()
        compose.onNodeWithText("Leave").performClick()
        compose.waitForTag("game_library")
    }

    @Test fun skyPatrolSettingsChangeLevelPlaneAndFullScreen() {
        compose.openGameFromLibrary("skypatrol", grid = true)
        compose.onNodeWithContentDescription("Game settings").performClick()
        compose.waitForTag("game_settings")
        compose.onNodeWithContentDescription("Difficulty: Hard").performClick()
        compose.onNodeWithTag("sky_plane_Hornet").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Full screen: ON").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Sounds: OFF").performScrollTo().performClick()
        compose.onNodeWithTag("settings_done").performScrollTo().performClick()
        compose.waitForTag("sky_hud")
        compose.onNodeWithTag("game_settings").assertDoesNotExist()
        // Options are saved in the background; wait for the last one to land.
        compose.waitUntil(5_000) { runBlocking { container.gamePrefs.prefs("skypatrol").first() }["sound"] == "off" }
        val saved = runBlocking { container.gamePrefs.prefs("skypatrol").first() }
        assertEquals("Hard", saved["difficulty"])
        assertEquals("Hornet", saved["plane"])
        assertEquals("on", saved["fullscreen"])
        assertEquals("off", saved["sound"])
        // The one-line bar starts the round, and the settings stay reachable from it.
        compose.onNodeWithTag("sky_primary").performClick()
        compose.advance(1_000)
        assertFalse(compose.onNodeWithTag("sky_board").description().contains("Press Start"))
        compose.onNodeWithContentDescription("Game settings").performClick()
        compose.waitForTag("game_settings")
        assertTrue(compose.onNodeWithTag("sky_board").description().contains("Paused"))
        compose.onNodeWithContentDescription("Full screen: OFF").performScrollTo().performClick()
        compose.onNodeWithTag("settings_done").performScrollTo().performClick()
        compose.onNodeWithTag("sky_hud").assertDoesNotExist()
        compose.onNodeWithContentDescription("Back to games").performClick()
        compose.onNodeWithText("Leave").performClick()
        compose.waitForTag("game_library")
    }

    @Test fun spadesSettingsChangeTargetSpeedAndHint() {
        compose.openGameFromLibrary("spades", grid = true)
        compose.advance(3_000, stepMs = 100)
        compose.waitForTag("spades_bid_confirm")
        compose.onNodeWithContentDescription("Game settings").performClick()
        compose.waitForTag("game_settings")
        compose.onNodeWithContentDescription("Play to: 500").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Game speed: Quick").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Suggested bid: HIDE").performScrollTo().performClick()
        compose.onNodeWithTag("settings_done").performScrollTo().performClick()
        compose.advance(3_000, stepMs = 100)
        compose.waitForTag("spades_bid_confirm")
        assertTrue(compose.onNodeWithTag("spades_table").description().contains("500"))
        compose.onNodeWithText("Suggested:", substring = true).assertDoesNotExist()
        // Options are saved in the background; wait for the last one to land.
        compose.waitUntil(5_000) { runBlocking { container.gamePrefs.prefs("spades").first() }["bidhint"] == "off" }
        val saved = runBlocking { container.gamePrefs.prefs("spades").first() }
        assertEquals("500", saved["target"])
        assertEquals("Quick", saved["speed"])
        assertEquals("off", saved["bidhint"])
        compose.onNodeWithContentDescription("Back to games").performClick()
        compose.waitForIdle()
        if (compose.onAllNodesWithText("Leave").fetchSemanticsNodes().isNotEmpty()) compose.onNodeWithText("Leave").performClick()
        compose.waitForTag("game_library")
    }

    @Test fun howToPlayShowsGameRules() {
        compose.openGameFromLibrary("numberslide", grid = true)
        compose.onNodeWithContentDescription("How to play").performClick()
        compose.onNodeWithText("Tap a tile next to the empty space to slide it into the gap.").assertIsDisplayed()
        compose.onNodeWithText("Got it").performClick()
    }

    @Test fun settingsThemeAndResetRecordsKeepsPreferences() {
        runBlocking { container.records.submitResult("snake", 7, ScoreDirection.HigherIsBetter) }
        compose.waitForText("Best score: 7")
        compose.onNodeWithTag("layout_toggle").performClick()
        compose.waitForTag("game_row_snake")

        compose.openFromMenu("Settings")
        compose.waitForText("Theme")
        compose.onNodeWithText("Version ${BuildConfig.VERSION_NAME}", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Dark").performClick()
        compose.waitUntil(5_000) { runBlocking { container.settings.settings.first().themeMode == ThemeMode.Dark } }

        // Personal bests are listed per game.
        compose.scrollSettingsTo("Best score: 7")
        compose.onNodeWithText("Best score: 7").assertIsDisplayed()

        compose.scrollSettingsTo("Reset game records")
        compose.onNodeWithText("Reset game records").performClick()
        compose.onNodeWithText("Reset game records?").assertIsDisplayed()
        compose.onNodeWithText("Reset").performClick()
        compose.waitForText("Game records cleared.")
        val settings = runBlocking { container.settings.settings.first() }
        assertEquals(ThemeMode.Dark, settings.themeMode)
        assertEquals(LibraryLayout.List, settings.libraryLayout)

        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitForTag("game_row_snake")
        compose.waitUntil(5_000) { !compose.hasText("Best score", substring = true) }
        assertFalse(compose.hasText("Best score", substring = true))
        compose.onNodeWithTag("game_library").performScrollToNode(hasContentDescription("More options"))
    }

    @Test fun menuOpensSettingsSectionsAndAbout() {
        compose.openFromMenu("Updates")
        compose.waitForText("Check for updates")
        compose.onNodeWithText("Check for updates").assertIsDisplayed()
        compose.onNodeWithText("Version history").assertIsDisplayed().performClick()
        compose.waitForText("Version ${BuildConfig.VERSION_NAME} (this version)")
        compose.onNodeWithText("Close").performClick()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitForTag("game_library")

        compose.openFromMenu("About")
        compose.waitForText("About the developer")
        compose.onNodeWithText("Developed by: Abu Kaiser").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Send an e-mail").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitForTag("game_library")
    }

    @Test fun gameOptionsAreSavedAndConfirmLeaveCanBeTurnedOff() {
        compose.openFromMenu("Games")
        compose.waitForText("Confirm before leaving a round")
        compose.onNodeWithText("Vibration").performClick()
        compose.onNodeWithText("Confirm before leaving a round").performClick()
        compose.scrollSettingsTo("Reduce animations")
        compose.onNodeWithText("Reduce animations").performClick()
        compose.waitUntil(5_000) {
            runBlocking { container.settings.settings.first().let { !it.haptics && !it.confirmLeave && it.reduceMotion } }
        }
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitForTag("game_library")

        // With confirmation off, Back leaves a round in progress straight away.
        compose.openGameFromLibrary("memory", grid = true)
        compose.onNodeWithTag("memory_card_0").performClick()
        compose.onNodeWithContentDescription("Back to games").performClick()
        compose.waitForTag("game_library")
        assertFalse(compose.hasText("Leave this round?"))
    }
}
