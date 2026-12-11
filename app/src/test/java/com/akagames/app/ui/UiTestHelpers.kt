package com.akagames.app.ui

import android.os.Looper
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import org.robolectric.Shadows.shadowOf
import java.time.Duration

/** Advances the main looper (coroutine delays, game ticks) and lets Compose settle. */
fun ComposeTestRule.advance(ms: Long, stepMs: Long = 50) {
    var left = ms
    while (left > 0) {
        val step = minOf(stepMs, left)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(step))
        waitForIdle()
        left -= step
    }
}

fun ComposeTestRule.waitForTag(tag: String, timeoutMs: Long = 5_000) =
    waitUntil(timeoutMs) { onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }

fun ComposeTestRule.waitForText(text: String, substring: Boolean = false, timeoutMs: Long = 5_000) =
    waitUntil(timeoutMs) { onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty() }

fun ComposeTestRule.hasText(text: String, substring: Boolean = false) =
    onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()

fun SemanticsNodeInteraction.description(): String =
    fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull().orEmpty()

/** Opens a game from the library, whichever layout is showing. */
fun ComposeTestRule.openGameFromLibrary(gameId: String, grid: Boolean) {
    val tag = if (grid) "game_card_$gameId" else "game_row_$gameId"
    onNodeWithTag("game_library").performScrollToNode(hasTestTag(tag))
    onNodeWithTag(tag).performClick()
    waitForIdle()
}
