package com.akagames.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.runtime.Recomposer
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.akagames.app.AkaGamesApplication
import com.akagames.app.MainActivity
import com.akagames.app.data.SavedGame
import com.akagames.app.games.ludo.LudoLevel
import com.akagames.app.games.ludo.LudoMode
import com.akagames.app.games.ludo.LudoRules
import com.akagames.app.games.ludo.LudoSave
import com.akagames.app.games.ludo.LudoState
import com.akagames.app.games.ludo.LudoTable
import com.akagames.app.games.spades.SpadesPlayers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.random.Random

/** Ludo through its screens: the menu, games by touch from known places, saving, winning, friends' pages, small and wide screens. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-port-xhdpi")
class LudoFlowTest {
    @get:Rule val compose = createEmptyComposeRule()
    private lateinit var scenario: ActivityScenario<MainActivity>
    private val container get() = ApplicationProvider.getApplicationContext<AkaGamesApplication>().container

    @After fun close() = scenario.close()

    private fun open(prefs: Map<String, String> = emptyMap(), fontScale: Float = 1f) {
        RuntimeEnvironment.setFontScale(fontScale)
        scenario = ActivityScenario.launch(MainActivity::class.java)
        compose.waitForTag("game_library")
        if (prefs.isNotEmpty()) runBlocking { container.gamePrefs.setAll("ludo", prefs) }
        compose.openGameFromLibrary("ludo", grid = true)
        compose.waitForTag("ludo_home")
        compose.waitForIdle()
    }

    private val you = SpadesPlayers.you("Abu")

    /** Opens a saved game against the computer (or shared by people) and carries on with it. */
    private fun carryOn(state: LudoState, people: Boolean = false, prefs: Map<String, String> = emptyMap(), fontScale: Float = 1f) {
        val seats = if (people) LudoTable.phoneSeats(you, state.players) else LudoTable.computerSeats(you, state.players, Random(3))
        val save = LudoSave(state, seats, LudoLevel.Medium, 0)
        open(mapOf("name" to "Abu", SavedGame.KEY to SavedGame.write(save.write()), SavedGame.ABOUT to save.about()) + prefs, fontScale)
        tap("ludo_continue")
        compose.waitForTag("ludo_board")
        compose.waitForIdle()
    }

    private fun game(vararg tokens: List<Int>, die: Int? = null, mode: LudoMode = LudoMode.Classic) =
        LudoState(LudoRules(mode), LudoState.colours(tokens.size), tokens.toList(), die = die, step = 7)

    private val middle = arrayOf(listOf(14, 30, 52, -1), listOf(5, 5, 21, -1), listOf(8, 56, -1, -1), listOf(-1, 12, 33, 56))

    private fun tap(tag: String) {
        compose.waitForTag(tag)
        runCatching { compose.onNodeWithTag(tag).performScrollTo() }
        compose.onNodeWithTag(tag).performClick()
        compose.waitForIdle()
    }

    private fun shot(name: String) {
        val dir = File("build/screenshots").apply { mkdirs() }
        scenario.onActivity { a ->
            val v = a.window.decorView
            val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            v.draw(Canvas(bmp))
            File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun saved() = runBlocking { container.gamePrefs.prefs("ludo").first() }
    private fun turn() = compose.onNodeWithTag("ludo_turn").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
    private fun board() = compose.onNodeWithTag("ludo_board").description()

    @Test fun theFrontPageChoosesTheGame() {
        open()
        shot("ludo_home")
        compose.onNodeWithContentDescription("Players: 3").performClick()
        compose.onNodeWithContentDescription("Mode: Quick").performClick()
        compose.onNodeWithContentDescription("Your colour: Blue").performScrollTo().performClick()
        compose.waitUntil(WAIT_MS) { compose.waitForIdle(); saved().let { it["players"] == "3" && it["last_mode"] == "quick" && it["colour"] == "3" } }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Your colour: Blue").assertIsSelected()
        tap("ludo_play")
        compose.waitForTag("ludo_board")
        assertTrue(board(), board().contains("Blue, You: 0 home, 3 in the yard"))
        assertEquals(3, (0..3).count { compose.onAllNodesWithTag("ludo_player_$it").fetchSemanticsNodes().isNotEmpty() })
        compose.onNodeWithText("Your turn: tap the die").assertIsDisplayed()
        shot("ludo_start")
    }

    @Test fun rollingChoosingAndWalking() {
        carryOn(game(*middle))
        shot("ludo_play")
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("ludo_die").performClick()
        repeat(14) { compose.mainClock.advanceTimeByFrame() }
        shot("ludo_rolling")
        compose.mainClock.autoAdvance = true
        compose.waitUntil(WAIT_MS) { turn() != "Rolling…" }
    }

    @Test fun aTouchOnATokenMovesItAndSendsTheRivalBack() {
        // Four on from 14 stands green's lone token.
        carryOn(game(listOf(14, 30, 52, -1), listOf(5, -1, 21, -1), listOf(8, 56, -1, -1), listOf(-1, 12, 33, 56), die = 4))
        compose.onNodeWithText("Choose a token to move 4").assertIsDisplayed()
        compose.onNodeWithContentDescription("Move token 1, 42 steps from home").assertIsDisplayed()
        shot("ludo_choose")
        compose.mainClock.autoAdvance = false
        val at = compose.onNodeWithTag("ludo_token_0").fetchSemanticsNode().boundsInRoot.center
        val board = compose.onNodeWithTag("ludo_board").fetchSemanticsNode().boundsInRoot
        compose.onNodeWithTag("ludo_board").performTouchInput { click(at - board.topLeft) }
        repeat(18) { compose.mainClock.advanceTimeByFrame() }
        shot("ludo_walking")
        repeat(20) { compose.mainClock.advanceTimeByFrame() }
        shot("ludo_capture")
        compose.mainClock.autoAdvance = true
        compose.waitUntil(WAIT_MS) { board().contains(Regex("Green, \\w+: 0 home, 3 in the yard")) }
        compose.waitUntil(WAIT_MS) { compose.waitForIdle(); saved()["stats"]?.split(',')?.get(4) == "1" }
        compose.waitUntil(WAIT_MS) { turn() == "Your turn: tap the die" }
    }

    private fun recomposed() = Recomposer.runningRecomposers.value.sumOf { it.changeCount }
    private fun working() = Recomposer.runningRecomposers.value.any { it.hasPendingWork }

    @Test fun aGameWaitingForThePlayerDoesNoWorkAndAWalkOnlyDraws() {
        carryOn(game(*middle, die = 3))
        compose.waitForIdle()
        assertFalse("the rings have settled", working())
        val still = recomposed()
        compose.mainClock.advanceTimeBy(10_000)
        compose.waitForIdle()
        assertEquals("nor ten seconds later", still, recomposed())

        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("ludo_token_1").performSemanticsAction(SemanticsActions.OnClick)
        repeat(4) { compose.mainClock.advanceTimeByFrame() }
        val walking = recomposed()
        repeat(12) { compose.mainClock.advanceTimeByFrame() }
        assertEquals("walking only draws", walking, recomposed())
        compose.mainClock.autoAdvance = true
    }

    @Test fun theLastTokenHomeWins() {
        carryOn(game(listOf(55, 56, 56, 56), listOf(5, 5, 56, -1), die = 1).copy())
        // The only move there is goes by itself.
        compose.waitUntil(WAIT_MS) { compose.onAllNodesWithTag("ludo_result").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("You win!").assertIsDisplayed()
        shot("ludo_won")
        compose.waitUntil(WAIT_MS) { compose.waitForIdle(); runBlocking { container.records.bests.first() }["ludo"] == 1 }
        compose.waitUntil(WAIT_MS) { compose.waitForIdle(); saved()[SavedGame.KEY] == null }
        compose.onNodeWithText("Play again").performClick()
        compose.waitForIdle()
        assertTrue(board(), board().contains("Red, Abu: 0 home, 4 in the yard"))
    }

    @Test fun pausingSavingAndComingBack() {
        carryOn(game(*middle))
        compose.onNodeWithContentDescription("Pause").performClick()
        compose.waitForTag("ludo_paused")
        shot("ludo_paused")
        compose.onNodeWithText("Resume").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Pause").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Quit game").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Save").performClick()
        compose.waitForTag("ludo_home")
        compose.waitForTag("ludo_continue")
        compose.onNodeWithText("Classic, 4 players vs computer").assertIsDisplayed()
        // A new game asks first.
        tap("ludo_play")
        compose.onNodeWithText("Start a new game?").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        tap("ludo_continue")
        compose.waitForTag("ludo_board")
        assertTrue(board(), board().contains("Red, Abu: 0 home, 1 in the yard"))
    }

    @Test fun emojiFlyFromThePlayer() {
        carryOn(game(*middle))
        compose.onNodeWithContentDescription("Send an emoji").performClick()
        compose.waitForTag("ludo_emojis")
        shot("ludo_emojis")
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("ludo_emoji_3").performClick()
        repeat(20) { compose.mainClock.advanceTimeByFrame() }
        shot("ludo_emote")
        compose.onNodeWithContentDescription("Abu sends 🎉").assertIsDisplayed()
        compose.mainClock.autoAdvance = true
        compose.waitUntil(WAIT_MS) { runCatching { compose.onNodeWithContentDescription("Abu sends 🎉").assertDoesNotExist() }.isSuccess }
    }

    @Test fun peopleShareOnePhone() {
        carryOn(game(*middle), people = true)
        compose.onNodeWithText("Abu: tap the die").assertIsDisplayed()
        shot("ludo_shared")
    }

    @Test fun friendsPagesAndStatistics() {
        open(mapOf("name" to "Abu", "stats" to "12,5,2,3,31,24,29"))
        tap("ludo_friends")
        compose.waitForTag("ludo_friends_menu")
        shot("ludo_friends")
        tap("ludo_host")
        compose.waitForTag("ludo_host_lobby")
        shot("ludo_lobby")
        tap("ludo_friends_start")
        compose.waitForTag("ludo_board")
        // With friends the menu lies over a game that carries on.
        compose.onNodeWithContentDescription("Pause").performClick()
        compose.waitForTag("ludo_paused")
        compose.onNodeWithText("Close the room").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Stay").performClick()
        compose.onNodeWithText("Close the room").performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Close the room").onLast().performClick()
        compose.waitForTag("ludo_friends_menu")
        tap("ludo_join")
        compose.waitForTag("ludo_join_page")
        shot("ludo_join")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitForTag("ludo_friends_menu")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitForTag("ludo_home")
        tap("ludo_stats")
        compose.onNodeWithText("42%").assertIsDisplayed()
        shot("ludo_stats")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitForTag("ludo_home")
        tap("ludo_settings")
        shot("ludo_settings")
        compose.onNodeWithText("Two together are safe").assertExists()
    }

    private fun everythingFits(name: String) {
        shot(name)
        val screen = compose.onNodeWithTag("ludo_board").fetchSemanticsNode().root!!.semanticsOwner.rootSemanticsNode.boundsInRoot
        val parts = (0..3).map { "ludo_player_$it" } + listOf("ludo_board", "ludo_die")
        val boxes = parts.map { it to compose.onNodeWithTag(it).fetchSemanticsNode().let { n -> androidx.compose.ui.geometry.Rect(n.positionInRoot, androidx.compose.ui.geometry.Size(n.size.width.toFloat(), n.size.height.toFloat())) } }
        for (button in listOf("Pause", "Send an emoji")) compose.onNodeWithContentDescription(button).fetchSemanticsNode().let { n ->
            assertTrue("$name: $button is whole", n.boundsInRoot.width >= n.boundsInRoot.height - 1 && n.boundsInRoot.right <= screen.right)
        }
        for ((tag, b) in boxes) assertTrue("$name: $tag $b in $screen", b.left >= 0 && b.top >= 0 && b.right <= screen.right + 1 && b.bottom <= screen.bottom + 1)
        for ((a, ra) in boxes) for ((b, rb) in boxes) if (a < b) assertFalse("$name: $a over $b", ra.deflate(1f).overlaps(rb.deflate(1f)))
    }

    @Test @Config(qualifiers = "w320dp-h533dp-port-hdpi")
    fun aSmallPhoneWithLargeText() { carryOn(game(*middle, die = 3), fontScale = 2f); everythingFits("ludo_small") }

    @Test @Config(qualifiers = "w732dp-h360dp-land-xhdpi")
    fun aPhoneOnItsSide() { carryOn(game(*middle)); everythingFits("ludo_wide") }

    @Test @Config(qualifiers = "w800dp-h1280dp-port-hdpi")
    fun aTablet() { carryOn(game(*middle)); everythingFits("ludo_tablet") }
}
