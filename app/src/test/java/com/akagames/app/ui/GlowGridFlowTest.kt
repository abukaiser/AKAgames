package com.akagames.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.runtime.Recomposer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.akagames.app.AkaGamesApplication
import com.akagames.app.MainActivity
import com.akagames.app.data.SavedGame
import com.akagames.app.games.glowgrid.GlowShapes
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

/** Glow Grid played by touch, from saved rounds so that every piece is known. Writes screenshots too. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-port-xhdpi")
class GlowGridFlowTest {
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

    private fun shape(name: String) = GlowShapes.all.indexOfFirst { it.name == name }

    /** Opens the game on a saved round with [rows] of colours and these [pieces]. */
    private fun open(mode: String, rows: List<String>, gems: Long, pieces: List<String>, streak: Int = 0) {
        val tray = pieces.mapIndexed { i, p -> listOf(shape(p), 2 + i * 2) } + List(3 - pieces.size) { listOf(-1, 0) }
        val values = mapOf(
            "mode" to mode, "$mode.colors" to rows.joinToString("").replace('.', '0'), "$mode.gems" to gems.toString(),
            "$mode.tray" to SavedGame.ints(tray.flatten()), "$mode.seed" to "11", "$mode.numbers" to SavedGame.ints(listOf(if (mode == "quest") 3 else 0, 120, streak, 0, 9, 3)),
        )
        runBlocking { SavedGame.save(container.gamePrefs, "glowgrid", values, "test") }
        compose.openGameFromLibrary("glowgrid", grid = true)
        compose.waitForTag("continue_saved_game")
        compose.onNodeWithText("Continue").performClick()
        compose.waitForTag("glow_board")
        compose.waitForIdle()
    }

    private fun filled() = Regex("""(\d+) of 64""").find(compose.onNodeWithTag("glow_board").description())!!.groupValues[1].toInt()

    /** Drags the piece in [slot] so that its box's corner lands on [col], [row], and lets go there if [drop]. */
    private fun drag(slot: Int, name: String, col: Int, row: Int, drop: Boolean = true) {
        val s = GlowShapes.all[shape(name)]
        val board = compose.onNodeWithTag("glow_board").fetchSemanticsNode().boundsInRoot
        val from = compose.onNodeWithTag("glow_piece_$slot").fetchSemanticsNode().boundsInRoot.center
        val cell = board.width / 8
        // The piece floats 60 dp above the finger.
        val to = Offset(board.left + (col + s.width / 2f) * cell, board.top + (row + s.height) * cell + with(compose.density) { 60.dp.toPx() })
        compose.onRoot().performTouchInput {
            down(from)
            for (i in 1..8) moveTo(from + (to - from) * (i / 8f))
            if (drop) up()
        }
    }

    private val rows = listOf("........", "..5555..", "33....66", "1111....", "77.44...", "77.44.22", "3333.222", ".6666...")

    @Test fun draggingAPieceFillsARowAndItBursts() {
        open("classic", rows, 0L, listOf("bar of 4", "T piece", "big square"), streak = 2)
        shot("glowgrid_play")
        val before = filled()
        drag(0, "bar of 4", 4, 3, drop = false)
        compose.waitForIdle()
        shot("glowgrid_drag")
        assertEquals("nothing happens until it is let go", before, filled())
        compose.mainClock.autoAdvance = false
        compose.onRoot().performTouchInput { up() }
        repeat(12) { compose.mainClock.advanceTimeByFrame() }
        shot("glowgrid_burst")
        repeat(14) { compose.mainClock.advanceTimeByFrame() }
        shot("glowgrid_burst_late")
        compose.mainClock.autoAdvance = true
        // Settles completely: a game with nothing moving asks for no more frames.
        compose.waitForIdle()
        assertEquals(before - 4, filled())
        // 120 + 4 squares + 10 for the line × a streak of 3.
        compose.onNode(hasText("154") and hasAnyAncestor(hasTestTag("glow_score"))).assertIsDisplayed()

        compose.onNodeWithTag("glow_undo").performClick()
        compose.waitForIdle()
        assertEquals(before, filled())
        compose.onNodeWithTag("glow_undo").assertIsNotEnabled()
    }

    @Test fun aPieceDroppedWhereItDoesNotFitGoesBack() {
        open("classic", rows, 0L, listOf("bar of 4", "T piece"))
        val before = filled()
        drag(0, "bar of 4", 0, 3)
        compose.waitForIdle()
        assertEquals(before, filled())
        compose.onNodeWithTag("glow_piece_0").assertIsDisplayed()
    }

    @Test fun tappingAPieceAndThenTheBoardPlaysIt() {
        open("classic", rows, 0L, listOf("bar of 3", "square"))
        val before = filled()
        compose.onNodeWithTag("glow_piece_0").performTouchInput { click() }
        compose.waitForIdle()
        compose.onNodeWithTag("glow_board").performTouchInput { click(Offset(width * 1.5f / 8, height * 0.5f / 8)) }
        compose.waitForIdle()
        assertEquals(before + 3, filled())
    }

    @Test fun burstingTheLastStarClearsTheQuestLevel() {
        open("quest", rows, 1L shl 24, listOf("bar of 4", "square"))
        shot("glowgrid_quest")
        drag(0, "bar of 4", 4, 3)
        compose.waitUntil(WAIT_MS) { runCatching { compose.onNodeWithText("Next level").assertIsDisplayed() }.isSuccess }
        compose.waitForIdle()
        shot("glowgrid_won")
        compose.onNodeWithText("Level 3 cleared!").assertIsDisplayed()
        compose.onNodeWithText("Next level").performClick()
        compose.waitForIdle()
        shot("glowgrid_next")
        compose.onNodeWithTag("glow_mode_classic").performClick()
        compose.waitForIdle()
        assertEquals(0, filled())
    }

    @Test fun theRoundEndsWhenNothingFits() {
        // One hole takes the single square, after which the big square has no room.
        val full = List(8) { r -> String(CharArray(8) { c -> if ((r + c) % 2 == 0) '1' + (r + c) % 7 else '.' }) }
        open("classic", full, 0L, listOf("single square", "big square"))
        drag(0, "single square", 1, 0)
        compose.waitUntil(WAIT_MS) { runCatching { compose.onNodeWithText("Play again").assertIsDisplayed() }.isSuccess }
        compose.waitForIdle()
        shot("glowgrid_over")
        // Known only once the score has been saved, a moment after the end.
        compose.waitUntil(WAIT_MS) { runCatching { compose.onNodeWithText("New best: 121!").assertIsDisplayed() }.isSuccess }
        compose.onNodeWithText("Play again").performClick()
        compose.waitForIdle()
        assertEquals(0, filled())
    }

    /** Every screen's compositions so far: how often anything at all was recomposed. */
    private fun recomposed() = Recomposer.runningRecomposers.value.sumOf { it.changeCount }
    private fun working() = Recomposer.runningRecomposers.value.any { it.hasPendingWork }

    @Test fun draggingRecomposesNothingAndAnIdleGameDoesNoWork() {
        open("classic", rows, 0L, listOf("bar of 4", "T piece"))
        // On a busy computer the opening may still be settling; after that there must be nothing to do.
        compose.waitUntil(WAIT_MS) { compose.waitForIdle(); !working() }
        val still = recomposed()
        compose.mainClock.advanceTimeBy(10_000)
        compose.waitForIdle()
        assertEquals("nor ten seconds later", still, recomposed())

        val from = compose.onNodeWithTag("glow_piece_0").fetchSemanticsNode().boundsInRoot.center
        compose.onRoot().performTouchInput { down(from); moveBy(Offset(0f, -100f)) }
        compose.waitForIdle()
        val lifted = recomposed()
        repeat(60) { i ->
            compose.onRoot().performTouchInput { moveBy(Offset(if (i % 20 < 10) 12f else -12f, -8f)) }
            compose.waitForIdle()
        }
        assertEquals("dragging only draws", lifted, recomposed())
        compose.onRoot().performTouchInput { cancel() }
    }

    @Test fun leavingAFinishedRoundKeepsTheOtherModesRound() {
        open("quest", rows, 1L shl 24, listOf("bar of 4", "square"))
        compose.onNodeWithTag("glow_mode_classic").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("glow_piece_0").performTouchInput { click() }
        compose.waitForIdle()
        compose.onNodeWithTag("glow_board").performTouchInput { click(center) }
        compose.waitForIdle()
        assertTrue(filled() > 0)
        compose.onNodeWithTag("glow_mode_quest").performClick()
        compose.waitForIdle()
        drag(0, "bar of 4", 4, 3)
        compose.waitUntil(WAIT_MS) { runCatching { compose.onNodeWithText("Next level").assertIsDisplayed() }.isSuccess }
        compose.onNodeWithText("Back to games").performClick()
        compose.waitForTag("game_library")
        compose.waitUntil(WAIT_MS) { compose.waitForIdle(); runBlocking { container.gamePrefs.prefs("glowgrid").first() }["save"]?.contains("mode=classic") == true }
    }

    @Test fun theNeonLookAndSettings() {
        runBlocking { container.gamePrefs.set("glowgrid", "style", "neon") }
        open("classic", rows, 1L shl 24, listOf("bar of 4", "T piece", "big square"))
        shot("glowgrid_neon")
        compose.onNodeWithContentDescription("Game settings").performClick()
        compose.waitForIdle()
        shot("glowgrid_settings")
        compose.onNodeWithText("JEWEL").assertIsDisplayed()
        assertTrue(filled() > 0)
    }
}
