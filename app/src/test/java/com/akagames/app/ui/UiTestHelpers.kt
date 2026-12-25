package com.akagames.app.ui

import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasContentDescription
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
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.isEnabled
import androidx.test.core.app.ApplicationProvider
import com.akagames.app.AkaGamesApplication
import com.akagames.app.GameRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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

fun ComposeTestRule.waitForTag(tag: String, timeoutMs: Long = WAIT_MS) =
    waitUntil(timeoutMs) { onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }

/**
 * How long the waits give up after, in real time. Generous: saving to disk runs on a background
 * thread, which on a busy build machine can take several seconds; a passing wait returns at once.
 *
 * A wait that only looks at what is saved must call waitForIdle() each time round: otherwise the
 * main thread never gets to run, and a save that goes by way of it never ends.
 */
const val WAIT_MS = 15_000L

fun ComposeTestRule.waitForText(text: String, substring: Boolean = false, timeoutMs: Long = WAIT_MS) =
    waitUntil(timeoutMs) { onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty() }

fun ComposeTestRule.hasText(text: String, substring: Boolean = false) =
    onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()

fun SemanticsNodeInteraction.description(): String =
    fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull().orEmpty()

/** Switches every game on, as Settings > Games > Active Games does. They all start locked. */
fun ComposeTestRule.activateAllGames() {
    val settings = ApplicationProvider.getApplicationContext<AkaGamesApplication>().container.settings
    val all = GameRegistry.all.map { it.id }.toSet()
    runBlocking { if (settings.settings.first().activeGames != all) settings.setActiveGames(all) }
}

/** Opens a game from the library, whichever layout is showing: its details sheet, then Play. Activates it first. */
fun ComposeTestRule.openGameFromLibrary(gameId: String, grid: Boolean) {
    activateAllGames()
    val tag = if (grid) "game_card_$gameId" else "game_row_$gameId"
    onNodeWithTag("game_library").performScrollToNode(hasTestTag(tag))
    onNodeWithTag(tag).performClick()
    waitUntil(WAIT_MS) { onAllNodes(hasTestTag("detail_play") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
    // On a short landscape screen the button can be below the fold of the sheet. The sheet is its own
    // window, where injected touches can be lost while it slides in, so the click is sent directly.
    onNodeWithTag("detail_play").performScrollTo().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
    waitForIdle()
}

/** Opens [label] ("Settings", "Appearance", "About", …) from the ⋮ menu on the home screen. */
fun ComposeTestRule.openFromMenu(label: String) {
    onNodeWithTag("game_library").performScrollToNode(hasContentDescription("More options"))
    onNodeWithContentDescription("More options").performClick()
    waitForText(label)
    // The home screen has a "Games" heading as well; the menu entry is the clickable one.
    onNode(androidx.compose.ui.test.hasText(label) and androidx.compose.ui.test.hasClickAction()).performClick()
    waitForIdle()
}

/** Scrolls the Settings list to the row with [text]. */
fun ComposeTestRule.scrollSettingsTo(text: String, substring: Boolean = false) {
    onNodeWithTag("settings_list").performScrollToNode(androidx.compose.ui.test.hasText(text, substring = substring))
    // A tall category is one list item, so also scroll within it to the row itself.
    onNodeWithText(text, substring = substring).performScrollTo()
}
