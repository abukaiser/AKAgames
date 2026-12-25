package com.akagames.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performScrollToIndex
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
import kotlinx.coroutines.flow.first
import com.akagames.app.theme.AppFont
import com.akagames.app.theme.ColorTheme
import com.akagames.app.theme.InterfaceStyle
import kotlinx.coroutines.runBlocking
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onRoot
import com.akagames.app.BuildConfig
import androidx.compose.ui.test.performScrollTo
import org.junit.After
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.click
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.onAllNodesWithText
import org.junit.runner.RunWith
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.performTextInput
import com.akagames.app.games.arrows.ArrowOutGame
import com.akagames.app.games.arrows.ArrowsDifficulty
import com.akagames.app.games.arrows.ArrowsRules
import com.akagames.app.games.blocks.BlocksLevels
import com.akagames.app.games.blocks.BlocksRules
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
        compose.onNodeWithText("All games").assertIsDisplayed()
        for (grid in listOf(true, false)) {
            if (!grid) {
                // The toggle is in the list's header, so go back to the top first.
                compose.onNodeWithTag("game_library").performScrollToIndex(0)
                compose.onNodeWithTag("layout_List").performClick()
                compose.waitForTag("game_row_${GameRegistry.all.first().id}")
            }
            for (game in GameRegistry.all) {
                compose.onNodeWithTag("game_library").performScrollToNode(hasTestTag(if (grid) "game_card_${game.id}" else "game_row_${game.id}"))
                compose.openGameFromLibrary(game.id, grid)
                // Spades opens on its player selection, Highway Dash, Moto Rush, Egg Catcher, Hazari, Carrom, Chess, Ludo and Skyline Sprint on their menus: nothing to restart yet.
                if (game.id !in setOf("spades", "racer", "moto", "eggcatcher", "hazari", "carrom", "chess", "ludo", "skyline")) compose.onNodeWithContentDescription("Restart").assertIsDisplayed()
                compose.onNodeWithContentDescription("How to play").assertIsDisplayed()
                compose.onNodeWithText(game.title, ignoreCase = true).assertIsDisplayed()
                backToLibraryViaHeader()
            }
        }
        // The most recent game offers a one-tap "Play again" entry, once the visit has been saved.
        val last = GameRegistry.all.last().id
        compose.waitUntil(5_000) { compose.waitForIdle(); runBlocking { container.records.recentGameId.first() } == last }
        compose.waitForIdle()
        compose.onNodeWithTag("game_library").performScrollToNode(hasTestTag("play_again_entry"))
        compose.onNodeWithTag("play_again_entry").assertIsDisplayed().performClick()
        compose.onNodeWithText(GameRegistry.all.last().title, ignoreCase = true).assertIsDisplayed()
    }

    @Test fun layoutPreferenceSurvivesRecreation() {
        compose.onNodeWithTag("layout_List").performClick()
        compose.waitForTag("game_row_tictactoe")
        compose.waitUntil(5_000) { compose.waitForIdle(); runBlocking { container.settings.settings.first().libraryLayout == LibraryLayout.List } }
        scenario.recreate()
        compose.waitForTag("game_row_tictactoe")
        assertTrue(compose.onAllNodesWithTag("game_card_tictactoe").fetchSemanticsNodes().isEmpty())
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
        compose.onNodeWithText("Save this game?").assertIsDisplayed()
        compose.onNodeWithText("Don't save").performClick()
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

    @Test fun highwayDashDrivesPausesBrakesAndCrashes() {
        compose.openGameFromLibrary("racer", grid = true)
        compose.waitForTag("racer_hub")
        compose.onNodeWithTag("racer_mode_highway").performClick()
        compose.waitForTag("racer_road")
        compose.onNodeWithTag("racer_road").assertIsDisplayed()
        compose.onNodeWithText("Start").performClick()
        compose.advance(1_000)
        compose.onNodeWithText("Pause").assertIsDisplayed()
        assertTrue(compose.onNodeWithTag("racer_road").description().contains("kilometres an hour"))

        // Backgrounding pauses, and the game stays paused on return.
        scenario.moveToState(Lifecycle.State.CREATED)
        scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()
        compose.onNodeWithText("Resume").assertIsDisplayed()
        val before = compose.onNodeWithTag("racer_road").description()
        compose.advance(2_000)
        assertEquals(before, compose.onNodeWithTag("racer_road").description())

        // Steering by dragging changes lane.
        compose.onNodeWithText("Resume").performClick()
        compose.onNodeWithTag("racer_road").performTouchInput { swipeLeft(startX = centerX, endX = centerX - width / 3f) }
        compose.advance(100)
        assertTrue(compose.onNodeWithTag("racer_road").description().contains("lane 2 of 4") || compose.onNodeWithTag("racer_road").description().contains("lane 1 of 4"))

        // Holding the brake doesn't stop the round; it carries on until the fifth knock ends it.
        compose.onNodeWithTag("racer_brake").performTouchInput { down(center); }
        compose.advance(500)
        compose.onNodeWithTag("racer_brake").performTouchInput { up() }
        var waited = 0
        while (!compose.hasText("Crashed", substring = true) && waited < 600_000) {
            compose.advance(500); waited += 500
        }
        assertTrue(
            "No crash after ${waited / 1000} s of driving: ${compose.onNodeWithTag("racer_road").description()}",
            compose.hasText("Crashed", substring = true),
        )
        compose.onNodeWithText("Menu").performClick()
        compose.waitForTag("racer_hub")
        backToLibraryViaHeader()
    }

    @Test fun cityMissionDrivesPausesAndOpensTheNext() {
        compose.openGameFromLibrary("racer", grid = true)
        compose.waitForTag("racer_hub")
        compose.onNodeWithTag("racer_mode_city").performClick()
        compose.waitForTag("city_missions")
        // Only the first mission is open.
        compose.onNodeWithTag("city_mission_2").assertIsNotEnabled()
        compose.onNodeWithTag("city_mission_1").performClick()
        compose.waitForTag("city_start")
        compose.onNodeWithTag("city_start").performClick()
        compose.onNodeWithTag("city_gas").performTouchInput { down(center) }
        compose.advance(2_000)
        compose.onNodeWithTag("city_gas").performTouchInput { up() }
        val moving = compose.onNodeWithTag("city_view").description()
        assertFalse(moving, moving.contains(", 0 kilometres an hour"))
        // Reverse is a tap on the lever.
        compose.onNodeWithTag("city_gear").performClick()
        compose.waitUntil(3_000) { compose.onNodeWithTag("city_view").description().contains("gear reverse") }
        compose.onNodeWithTag("city_gear").performClick()

        // Backgrounding pauses.
        scenario.moveToState(Lifecycle.State.CREATED)
        scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()
        compose.waitForText("Resume")
        assertTrue(compose.onNodeWithTag("city_view").description().contains("Paused"))

        // Winning is saved: stars, coins, and the next mission opens.
        runBlocking { container.gamePrefs.setAll("racer", mapOf("city_stars" to "1:2", "city_coins" to "150")) }
        compose.onNodeWithContentDescription("Back to missions").performClick()
        if (compose.onAllNodesWithText("Leave this round?").fetchSemanticsNodes().isNotEmpty()) compose.onNodeWithText("Leave").performClick()
        compose.waitForTag("city_missions")
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("city_mission_2") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitForTag("racer_hub")
        compose.onNodeWithContentDescription("150 coins").assertExists()
        backToLibraryViaHeader()
    }

    /** Holds the settings store's write lock for [ms], so the next writes wait, like on a slow phone. */
    @Suppress("UNCHECKED_CAST")
    private fun holdStorageBusy(ms: Long) {
        val field = container.gamePrefs.javaClass.getDeclaredField("dataStore").apply { isAccessible = true }
        val store = field.get(container.gamePrefs) as androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences>
        val started = java.util.concurrent.CountDownLatch(1)
        Thread {
            runBlocking { store.updateData { started.countDown(); Thread.sleep(ms); it } }
        }.start()
        started.await()
    }

    @Test fun blockEscapeLevelCanBeSolvedByDragging() {
        compose.openGameFromLibrary("blocks", grid = true)
        compose.onNodeWithTag("blocks_levels").assertIsDisplayed()
        compose.onNodeWithTag("blocks_level_Beginner_1").performClick()
        compose.waitForTag("blocks_board")
        val level = BlocksLevels.all.first()
        var blocks = BlocksRules.parse(level.layout)
        val boardWidth = compose.onNodeWithTag("blocks_board").fetchSemanticsNode().size.width
        val cell = boardWidth * 0.88f / BlocksRules.N
        val solution = BlocksRules.solve(blocks)!!
        for ((n, step) in solution.withIndex()) {
            val (id, to) = step
            // Before the winning move, keep storage busy for a moment (as on a slow phone), so
            // the level is still being saved when Next is tapped.
            if (n == solution.lastIndex) holdStorageBusy(1_500)
            val b = blocks.first { it.id == id }
            val d = (to - b.position) * cell
            compose.onNodeWithTag("block_$id").performTouchInput {
                down(center)
                repeat(10) { moveBy(if (b.horizontal) Offset(d / 10, 0f) else Offset(0f, d / 10)) }
                up()
            }
            compose.waitForIdle()
            blocks = blocks.map { if (it.id == id) it.movedTo(to) else it }
        }
        assertTrue(compose.onNodeWithTag("blocks_board").description().contains("Solved"))
        // Straight on to the next level, without waiting: the solved level is still saved.
        compose.waitForTag("blocks_next")
        compose.onNodeWithTag("blocks_next").performClick()
        compose.advance(500)
        assertTrue(compose.onNodeWithTag("blocks_board").description().contains("Beginner level 2"))
        // The solved count is recorded as the best, and the level keeps its stars.
        compose.waitUntil(15_000) { compose.waitForIdle(); runBlocking { container.records.bests.first() }["blocks"] == 1 }
        compose.waitUntil(5_000) { compose.waitForIdle(); runBlocking { container.gamePrefs.prefs("blocks").first() }.keys.any { it.startsWith("stars") } }
    }

    @Test fun arrowOutBoardSizeSettingGrowsTheBoard() {
        compose.openGameFromLibrary("arrows", grid = true)
        compose.waitForTag("arrows_board")
        fun board() = compose.onNodeWithTag("arrows_board").fetchSemanticsNode().size
        fun use(size: String) {
            runBlocking { container.gamePrefs.set("arrows", "board", size) }
            compose.advance(300)
        }
        val screen = compose.onRoot().fetchSemanticsNode().size.width
        // Big, the default, spans more of the screen than the square Normal board.
        val big = board()
        use("normal")
        val normal = board()
        assertEquals(normal.width, normal.height)
        assertTrue("${big.width} > ${normal.width}", big.width > normal.width)
        // Full goes edge to edge, with the slim line of stats instead of the chips.
        use("full")
        compose.waitForTag("arrows_slim_stats")
        assertEquals(screen, board().width)
        assertTrue(compose.onAllNodesWithText("LEFT").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithContentDescription("Normal level 1").fetchSemanticsNodes().isNotEmpty())
        use("big")
        assertEquals(big, board())
    }

    @Test fun arrowOutLevelIsClearedByTappingArrowsInTurn() {
        compose.openGameFromLibrary("arrows", grid = true)
        compose.waitForTag("arrows_board")
        assertTrue(compose.onNodeWithTag("arrows_board").description().contains("Normal level 1"))
        var game = ArrowsRules.start(ArrowsDifficulty.Normal, 1)
        val size = compose.onNodeWithTag("arrows_board").fetchSemanticsNode().size
        val (cell, left, top) = ArrowOutGame.fit(size.width.toFloat(), size.height.toFloat(), game.level)
        fun tapCell(c: Int) {
            val x = left + (c % game.level.width + 0.5f) * cell
            val y = top + (c / game.level.width + 0.5f) * cell
            compose.onNodeWithTag("arrows_board").performTouchInput { click(Offset(x, y)) }
            compose.advance(250)
        }
        // A blocked arrow bumps and costs a heart.
        val blocked = game.arrows.first { !ArrowsRules.canLeave(game, it) }
        tapCell(blocked.cells.first())
        game = ArrowsRules.tap(game, blocked.cells.first()).state
        assertTrue(compose.onNodeWithTag("arrows_board").description().contains("2 hearts"))
        // Then every arrow, each as its way comes clear.
        while (!game.won) {
            val a = ArrowsRules.free(game)!!
            // Before the last arrow, keep storage busy (as on a slow phone), so the level is still
            // being saved when Next is tapped.
            if (game.arrows.size == 1) holdStorageBusy(1_500)
            tapCell(a.cells.first())
            game = ArrowsRules.tap(game, a.cells.first()).state
        }
        compose.advance(800)
        assertTrue(compose.onNodeWithTag("arrows_board").description().contains("Cleared"))
        compose.waitForTag("arrows_next")
        compose.onNodeWithTag("arrows_next").performClick()
        compose.advance(500)
        assertTrue(compose.onNodeWithTag("arrows_board").description().contains("Normal level 2"))
        // Moving on at once still saves the cleared level and the record.
        compose.waitUntil(15_000) { compose.waitForIdle(); runBlocking { container.records.bests.first() }["arrows"] == 1 }
        // Level 1 is in the list with its stars (two: one bump), and can be played again.
        compose.onNodeWithTag("arrows_levels").performClick()
        compose.waitForTag("arrows_level_1")
        compose.onNodeWithContentDescription("Level 1, 2 of 3 stars").assertExists()
        compose.onNodeWithContentDescription("Level 2, next to play").assertExists()
        compose.onNodeWithContentDescription("Level 4, locked").assertExists()
        compose.onNodeWithTag("arrows_level_1").performClick()
        compose.advance(500)
        assertTrue(compose.onNodeWithTag("arrows_board").description().contains("Normal level 1"))
        compose.onNodeWithTag("arrows_levels").performClick()
        compose.waitForTag("arrows_level_2")
        compose.onNodeWithTag("arrows_level_2").performClick()
        compose.advance(500)
        // Leaving and coming back opens the next level to play.
        backToLibraryViaHeader()
        compose.openGameFromLibrary("arrows", grid = true)
        compose.waitForTag("arrows_board")
        assertTrue(compose.onNodeWithTag("arrows_board").description().contains("Normal level 2"))
    }

    @Test fun homeFiltersByCategoryAndSearch() {
        compose.waitForTag("game_library")
        compose.onNodeWithTag("category_Arcade").performClick()
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithTag("game_card_racer").fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodesWithTag("game_card_spades").fetchSemanticsNodes().isEmpty())
        compose.onNodeWithTag("category_All").performClick()
        compose.onNodeWithTag("search_toggle").performClick()
        compose.onNodeWithTag("game_search").performTextInput("backgammon")
        compose.waitForTag("no_games")
        compose.onNodeWithText("Show all games").performClick()
        compose.onNodeWithTag("game_search").performTextInput("block")
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithTag("game_card_blocks").fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodesWithTag("game_card_memory").fetchSemanticsNodes().isEmpty())
    }

    @Test fun favoritesAreMarkedSavedAndListedInTheirTab() {
        compose.onNodeWithTag("nav_favorites").performClick()
        compose.waitForTag("no_favorites")
        compose.onNodeWithTag("nav_home").performClick()
        // Spades is the second card game, so its tile is near the top once that category is picked.
        compose.onNodeWithTag("category_CardsAndBoard").performClick()
        compose.onNodeWithTag("game_library").performScrollToNode(hasTestTag("favorite_spades"))
        compose.onNodeWithTag("favorite_spades").performClick()
        // The heart fills in only once the favorite has been saved.
        compose.waitUntil(5_000) { compose.onAllNodesWithContentDescription("Remove Spades from favorites").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(setOf("spades"), runBlocking { container.settings.settings.first().favorites })
        compose.onNodeWithTag("game_library").performScrollToIndex(0)
        compose.onNodeWithTag("nav_favorites").performClick()
        compose.waitForTag("game_card_spades")
        assertTrue(compose.onAllNodesWithTag("game_card_racer").fetchSemanticsNodes().isEmpty())
        // Banners are the third layout; the heart there takes the game off the list again.
        compose.onNodeWithTag("layout_Banner").performClick()
        compose.waitForTag("game_banner_spades")
        compose.onNodeWithTag("favorite_spades").performClick()
        compose.waitForTag("no_favorites")
    }

    @Test fun tappingAGameShowsItsDetailsSheet() {
        runBlocking { container.records.submitResult("memory", 12, ScoreDirection.LowerIsBetter) }
        compose.onNodeWithTag("game_library").performScrollToNode(hasTestTag("game_card_memory"))
        compose.onNodeWithTag("game_card_memory").performClick()
        compose.waitForTag("game_details")
        compose.advance(1_000)
        compose.onNodeWithText(GameRegistry.find("memory")!!.description).assertIsDisplayed()
        compose.onNode(hasText("Best: 12 moves") and hasAnyAncestor(hasTestTag("game_details"))).assertExists()
        // Favorite from the sheet; it is saved and the sheet says so.
        compose.onNodeWithTag("detail_favorite").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        // The button changes only once the favorite has been saved.
        compose.waitForText("Saved")
        assertEquals(setOf("memory"), runBlocking { container.settings.settings.first().favorites })
        // Close leaves the library as it was; Play opens the game.
        compose.onNodeWithContentDescription("Close").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("game_details").fetchSemanticsNodes().isEmpty() }
        compose.openGameFromLibrary("memory", grid = true)
        compose.waitForTag("memory_board")
        backToLibraryViaHeader()
    }

    @Test fun statsTabListsRecordsAndAvatarOpensIt() {
        compose.onNodeWithTag("nav_stats").performClick()
        compose.waitForTag("no_stats")
        runBlocking { container.records.submitResult("racer", 42, ScoreDirection.HigherIsBetter) }
        compose.waitForTag("stat_racer")
        compose.onNodeWithText("1 game with progress").assertIsDisplayed()
        compose.onNodeWithTag("stat_racer").performClick()
        compose.waitForTag("game_details")
        compose.onNodeWithContentDescription("Close").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("game_details").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithTag("nav_home").performClick()
        compose.waitForTag("hero_carousel")
        compose.onNodeWithContentDescription("My stats").performClick()
        compose.waitForTag("stat_racer")
        // The ⋮ menu is still in the top bar.
        compose.onNodeWithContentDescription("More options").assertIsDisplayed()
    }

    @Test fun searchReplacesTheTopBarAndSearchesEveryGame() {
        compose.onNodeWithTag("category_Puzzle").performClick()
        compose.onNodeWithTag("search_toggle").performClick()
        compose.waitForTag("game_search")
        compose.onNodeWithText("Search results").assertIsDisplayed()
        assertTrue(compose.onAllNodesWithTag("hero_carousel").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithTag("category_chips").fetchSemanticsNodes().isEmpty())
        compose.onNodeWithContentDescription("More options").assertIsDisplayed()
        // The Puzzle filter no longer applies: an arcade game is found.
        compose.onNodeWithTag("game_search").performTextInput("sky")
        compose.waitForTag("game_card_skypatrol")
        compose.onNodeWithTag("search_close").performClick()
        compose.waitForTag("hero_carousel")
        compose.onNodeWithText("All games").assertIsDisplayed()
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
        // The player selection comes first: partner, opponents and you, then PLAY.
        compose.waitForTag("spades_lobby")
        compose.onNodeWithText("PLAYER SELECTION").assertIsDisplayed()
        compose.onNodeWithText("Dev").assertIsDisplayed()
        compose.onNodeWithTag("spades_play").performScrollTo().performClick()
        compose.waitForTag("spades_table")
        // The computer players bid until it's your turn.
        compose.advance(3_000, stepMs = 100)
        compose.waitForTag("spades_bid_confirm")
        compose.onNodeWithText("Enter your bid!").assertIsDisplayed()
        compose.onNodeWithText("Suggested:", substring = true).assertIsDisplayed()
        // Pick a number in the grid, then accept it.
        compose.onNodeWithTag("spades_bid_3").performClick()
        compose.onNodeWithTag("spades_bid_confirm").assertTextContains("ACCEPT").performClick()
        compose.advance(3_000, stepMs = 100)
        assertTrue(compose.onNodeWithTag("spades_table").description().contains("You: bid 3"))
        // Undo takes the bid back; bid again.
        compose.onNodeWithContentDescription("Undo").performClick()
        compose.advance(500)
        compose.waitForTag("spades_bid_confirm")
        assertTrue(compose.onNodeWithTag("spades_table").description().contains("You: no bid yet"))
        compose.onNodeWithTag("spades_bid_3").performClick()
        compose.onNodeWithTag("spades_bid_confirm").performClick()
        compose.advance(3_000, stepMs = 100)
        // Play whatever is playable until the hand is scored.
        var guard = 0
        while (compose.onAllNodesWithTag("spades_next").fetchSemanticsNodes().isEmpty()) {
            check(guard++ < 200) { "hand never ended" }
            val playable = compose.onAllNodes(hasContentDescription(", playable", substring = true)).fetchSemanticsNodes()
            if (playable.isNotEmpty()) {
                // Cards overlap, so use the card's own click action rather than a tap at its centre.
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
        // Leaving mid-game, from the Menu, asks first.
        compose.onNodeWithContentDescription("Menu").performClick()
        compose.waitForTag("game_settings")
        compose.onNodeWithText("Back to games").performScrollTo().performClick()
        compose.onNodeWithText("Save this game?").assertIsDisplayed()
        compose.onNodeWithText("Save").performClick()
        compose.waitForTag("game_library")
        compose.waitUntil(5_000) { compose.waitForIdle(); runBlocking { container.gamePrefs.prefs("spades").first() }["save"] != null }

        // Opening Spades again offers the saved game, and carries on at the same table and score.
        compose.openGameFromLibrary("spades", grid = true)
        compose.waitForTag("continue_saved_game")
        compose.onNodeWithText("Continue").performClick()
        compose.waitUntil(5_000) { compose.waitForIdle(); runBlocking { container.gamePrefs.prefs("spades").first() }["save"] == null }
        compose.advance(3_000, stepMs = 100)
        compose.onNodeWithContentDescription("Menu").assertIsDisplayed()
        compose.onNodeWithContentDescription("Menu").performClick()
        compose.waitForTag("game_settings")
        compose.onNodeWithText("Back to games").performScrollTo().performClick()
        compose.onNodeWithText("Don't save").performClick()
        compose.waitForTag("game_library")
    }

    @Test fun aRoundIsKeptWhileTheAppIsOutOfSight() {
        fun saved() = runBlocking { container.gamePrefs.prefs("numberslide").first() }["save"]
        compose.openGameFromLibrary("numberslide", grid = true)
        val movable = (1..8).first { compose.onNodeWithTag("slide_tile_$it").description().endsWith("can move") }
        compose.onNodeWithTag("slide_tile_$movable").performClick()
        compose.waitForIdle()
        scenario.moveToState(Lifecycle.State.CREATED)
        compose.waitUntil(5_000) { saved() != null }
        // Back again it simply goes on, turned round as well.
        scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()
        compose.onNodeWithTag("continue_saved_game").assertDoesNotExist()
        scenario.recreate()
        compose.waitForTag("slide_tile_$movable")
        compose.onNodeWithTag("continue_saved_game").assertDoesNotExist()
        // Left without saving, nothing of it stays behind.
        compose.onNodeWithContentDescription("Back to games").performClick()
        compose.onNodeWithText("Don't save").performClick()
        compose.waitForTag("game_library")
        compose.waitUntil(5_000) { compose.waitForIdle(); saved() == null }
    }

    @Test fun savedGameIsOfferedOnceAndNewGameStartsAfresh() {
        compose.openGameFromLibrary("numberslide", grid = true)
        fun tiles() = (1..8).map { compose.onNodeWithTag("slide_tile_$it").description() }
        // Back mid-puzzle: Keep playing stays, Save leaves and keeps the puzzle.
        val movable = (1..8).first { tiles()[it - 1].endsWith("can move") }
        compose.onNodeWithTag("slide_tile_$movable").performClick()
        val moved = tiles()
        compose.onNodeWithContentDescription("Back to games").performClick()
        compose.onNodeWithText("Keep playing").performClick()
        compose.onNodeWithTag("slide_tile_$movable").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back to games").performClick()
        compose.onNodeWithText("Save").performClick()
        compose.waitForTag("game_library")
        compose.waitUntil(5_000) { compose.waitForIdle(); runBlocking { container.gamePrefs.prefs("numberslide").first() }["save"] != null }

        compose.openGameFromLibrary("numberslide", grid = true)
        compose.waitForTag("continue_saved_game")
        compose.onNodeWithText("1 move in", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Continue").performClick()
        assertEquals(moved, tiles())

        // Saved again, then New game: a fresh puzzle, and the save is gone.
        compose.onNodeWithContentDescription("Back to games").performClick()
        compose.onNodeWithText("Save").performClick()
        compose.waitForTag("game_library")
        compose.waitUntil(5_000) { compose.waitForIdle(); runBlocking { container.gamePrefs.prefs("numberslide").first() }["save"] != null }
        compose.openGameFromLibrary("numberslide", grid = true)
        compose.waitForTag("continue_saved_game")
        compose.onNodeWithText("New game").performClick()
        compose.waitUntil(5_000) { compose.waitForIdle(); runBlocking { container.gamePrefs.prefs("numberslide").first() }["save"] == null }
        compose.onNodeWithContentDescription("Back to games").performClick()
        compose.waitForTag("game_library")
        compose.openGameFromLibrary("numberslide", grid = true)
        compose.waitForIdle()
        compose.onNodeWithTag("continue_saved_game").assertDoesNotExist()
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
        compose.waitUntil(5_000) { compose.waitForIdle(); runBlocking { container.gamePrefs.prefs("skypatrol").first() }["sound"] == "off" }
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
        // The option is saved in the background before the screen leaves full screen.
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("sky_hud").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithContentDescription("Back to games").performClick()
        compose.onNodeWithText("Leave").performClick()
        compose.waitForTag("game_library")
    }

    @Test fun spadesLobbyRulesAndSettings() {
        compose.openGameFromLibrary("spades", grid = true)
        compose.waitForTag("spades_lobby")
        // Rule settings: the target and the nil bonus.
        compose.onNodeWithTag("spades_rules").performScrollTo().performClick()
        compose.waitForTag("game_settings")
        compose.onNodeWithContentDescription("Play to: 500").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Nil bonus: 200").performScrollTo().performClick()
        compose.onNodeWithTag("settings_done").performScrollTo().performClick()
        // Change the partner: the next character who isn't seated.
        compose.onNodeWithTag("spades_change_north").performScrollTo().performClick()
        compose.waitForText("Victor")
        // Settings: speed, the suggested bid, the background and pro mode.
        compose.onNodeWithContentDescription("Game settings").performScrollTo().performClick()
        compose.waitForTag("game_settings")
        compose.onNodeWithContentDescription("Background: WOOD").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Pro mode: ON").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Game speed: Quick").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Suggested bid: HIDE").performScrollTo().performClick()
        compose.onNodeWithTag("settings_done").performScrollTo().performClick()
        // Options are saved in the background; wait for the last one to land.
        compose.waitUntil(5_000) { compose.waitForIdle(); runBlocking { container.gamePrefs.prefs("spades").first() }["bidhint"] == "off" }
        val saved = runBlocking { container.gamePrefs.prefs("spades").first() }
        assertEquals("500", saved["target"])
        assertEquals("200", saved["nilbonus"])
        assertEquals("victor", saved["north"])
        assertEquals("Wood", saved["background"])
        assertEquals("on", saved["pro"])
        assertEquals("Quick", saved["speed"])
        // Play: the table uses the new target and partner, without the suggestion.
        compose.onNodeWithTag("spades_play").performScrollTo().performClick()
        compose.advance(3_000, stepMs = 100)
        compose.waitForTag("spades_bid_confirm")
        val table = compose.onNodeWithTag("spades_table").description()
        assertTrue(table, table.contains("playing to 500") && table.contains("Victor (your partner)"))
        compose.onNodeWithText("Suggested:", substring = true).assertDoesNotExist()
        compose.onNodeWithText("(First to 500 pts)", substring = true).assertIsDisplayed()
        // The Menu leads back to the player selection, and Stats lists the cast.
        compose.onNodeWithContentDescription("Menu").performClick()
        compose.waitForTag("game_settings")
        compose.onNodeWithText("Stats").performScrollTo().performClick()
        compose.waitForTag("spades_stats_table")
        compose.onNodeWithText("Beat you").assertIsDisplayed()
        compose.onNodeWithTag("settings_done").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Menu").performClick()
        compose.waitForTag("game_settings")
        compose.onNodeWithText("Player selection").performScrollTo().performClick()
        compose.waitForTag("spades_lobby")
        compose.onNodeWithContentDescription("Back to games").performClick()
        compose.waitForTag("game_library")
    }

    @Test fun howToPlayShowsGameRules() {
        compose.openGameFromLibrary("numberslide", grid = true)
        compose.onNodeWithContentDescription("How to play").performClick()
        compose.onNodeWithText("Tap a tile next to the empty space to slide it into the gap.").assertIsDisplayed()
        compose.onNodeWithText("Got it").performClick()
    }

    @Test fun settingsThemeAndResetRecordsKeepsPreferences() {
        runBlocking { container.records.submitResult("racer", 7, ScoreDirection.HigherIsBetter) }
        compose.onNodeWithTag("game_library").performScrollToNode(hasTestTag("game_card_racer"))
        compose.waitForText("Best score: 7")
        compose.onNodeWithTag("game_library").performScrollToIndex(0)
        compose.onNodeWithTag("layout_List").performClick()
        compose.waitForTag("game_row_tictactoe")

        compose.openFromMenu("Settings")
        compose.waitForText("Light or dark")
        compose.onNodeWithText("Version ${BuildConfig.VERSION_NAME}", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Dark mode").performClick()
        compose.waitUntil(5_000) { compose.waitForIdle(); runBlocking { container.settings.settings.first().themeMode == ThemeMode.Dark } }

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
        compose.waitForTag("game_row_tictactoe")
        compose.waitUntil(5_000) { !compose.hasText("Best score", substring = true) }
        assertFalse(compose.hasText("Best score", substring = true))
        compose.onNodeWithTag("game_library").performScrollToNode(hasContentDescription("More options"))
    }

    @Test fun appearanceStyleColorsFontAndSizeAreSaved() {
        compose.openFromMenu("Settings")
        compose.waitForText("Interface style")
        compose.onNodeWithTag("about_card").assertIsDisplayed()
        compose.scrollSettingsTo("Aurora")
        compose.onNodeWithTag("style_Aurora").performClick()
        compose.waitForText("Aurora: glowing color gradients like the northern lights")
        compose.scrollSettingsTo("Black (AMOLED)")
        compose.onNodeWithTag("color_Emerald").performClick()
        compose.scrollSettingsTo("Handwriting")
        compose.onNodeWithText("Monospace").performClick()
        // The new font changes the line heights, so find the size chips afterwards.
        compose.waitForIdle()
        compose.scrollSettingsTo("130%")
        compose.onNodeWithText("130%").performScrollTo().performClick()
        compose.waitUntil(5_000) {
            runBlocking {
                container.settings.settings.first().let {
                    it.interfaceStyle == InterfaceStyle.Aurora && it.colorTheme == ColorTheme.Emerald &&
                        it.font == AppFont.Monospace && it.fontSize == 130
                }
            }
        }
        compose.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("text_preview"))
        compose.onNodeWithTag("text_preview").performScrollTo()
        compose.onNodeWithText("Sample game title").assertIsDisplayed()

        // The library still works in the new look.
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitForTag("game_library")
        compose.openGameFromLibrary("memory", grid = true)
        compose.onNodeWithContentDescription("Back to games").performClick()
        compose.waitForTag("game_library")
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
        compose.onNodeWithText("Reduce animations").performScrollTo().performClick()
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
