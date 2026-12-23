package com.akagames.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.akagames.app.MainActivity
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Hazari in the app: the home page, a game against the computer, resuming it, and the friends pages. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-port-xhdpi")
class HazariFlowTest {
    @get:Rule val compose = createEmptyComposeRule()
    private lateinit var scenario: ActivityScenario<MainActivity>

    @Before fun launch() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        compose.waitForTag("game_library")
        compose.openGameFromLibrary("hazari", grid = true)
        compose.waitForTag("hazari_home")
    }

    @After fun close() = scenario.close()

    private fun has(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    private fun until(what: String, ms: Long = 30_000, done: () -> Boolean) {
        var left = ms
        while (!done()) {
            check(left > 0) { "Timed out waiting for $what" }
            compose.advance(100)
            Thread.sleep(5)
            left -= 100
        }
    }

    @Test fun playAgainstTheComputerLeaveAndResume() {
        compose.onNodeWithTag("hazari_play_computer").performClick()
        compose.waitForTag("hazari_setup")
        compose.onNodeWithTag("hazari_level_Easy").performScrollTo().performClick()
        compose.onNodeWithTag("hazari_start").performScrollTo().performClick()
        until("the arrangement screen") { has("hazari_arrange") }

        // UP stays off until every card is placed legally; Auto fills in a legal arrangement.
        compose.onNodeWithTag("hazari_up").assertIsNotEnabled()
        compose.onNodeWithTag("hazari_auto").performClick()
        until("auto-arrange") { runCatching { compose.onNodeWithTag("hazari_up").assertIsEnabled() }.isSuccess }
        compose.onNodeWithTag("hazari_up").performClick()

        // Once everyone is ready the rounds begin; play your group when it's your turn.
        until("the first round") { has("hazari_play") }
        until("your turn") { runCatching { compose.onNodeWithTag("hazari_play").assertIsEnabled() }.isSuccess }
        compose.onNodeWithTag("hazari_play").performClick()

        // Tapping the round history shows every group played so far, with who led it.
        compose.onNodeWithTag("hazari_round_history").performClick()
        compose.waitForIdle()
        assertTrue("the played rounds open", has("hazari_played_rounds"))
        assertTrue(compose.hasText("Round 1", substring = false))
        assertTrue(compose.hasText("· led", substring = true))
        compose.onNodeWithTag("settings_done").performClick()
        compose.waitForIdle()

        // Play out the deal: the results show every round and the deal's 360 points.
        until("the deal's results", 120_000) {
            if (runCatching { compose.onNodeWithTag("hazari_play").assertIsEnabled() }.isSuccess) compose.onNodeWithTag("hazari_play").performClick()
            has("hazari_deal_summary")
        }
        assertTrue(compose.hasText("(360)", substring = true))
        compose.onNodeWithTag("hazari_review").performClick()
        compose.waitForIdle()
        assertTrue("the results open the played rounds", has("hazari_played_rounds"))
        compose.onNodeWithTag("settings_done").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("hazari_next_deal").performClick()
        until("the second deal") { has("hazari_arrange") }

        // While arranging the second deal, the menu shows every group of the first.
        compose.onNodeWithContentDescription("Menu").performClick()
        compose.onNodeWithText("Played rounds").performClick()
        compose.waitForIdle()
        assertTrue(has("hazari_deal_points"))
        assertTrue(compose.hasText("Round 4", substring = false))
        compose.onNodeWithTag("hazari_deal_now").performClick()
        compose.waitForIdle()
        assertTrue(compose.hasText("No groups played yet", substring = true))
        compose.onNodeWithTag("hazari_deal_1").performClick()
        compose.waitForIdle()
        assertTrue(compose.hasText("Round 4", substring = false))
        compose.onNodeWithTag("settings_done").performScrollTo().performClick()
        compose.waitForIdle()

        // Leave from the menu: the match is kept to resume.
        compose.onNodeWithContentDescription("Menu").performClick()
        compose.onNodeWithText("Leave").performClick()
        compose.onNodeWithTag("hazari_confirm").performClick()
        until("Hazari's home page") { has("hazari_home") }
        until("the saved match") { has("hazari_resume") }
        // Let the autosave settle, so nothing but Resume itself can bring the table back. It is
        // written on a background thread, so this also waits in real time for a slow machine.
        repeat(40) { compose.advance(50); Thread.sleep(50) }
        compose.onNodeWithTag("hazari_resume").performClick()
        compose.waitForIdle()
        assertTrue("Resume shows the table straight away", has("hazari_arrange"))
    }

    @Test fun friendsPagesOfferOnlyLocalPlay() {
        compose.onNodeWithTag("hazari_play_friends").performClick()
        compose.waitForTag("hazari_friends_menu")
        compose.onNodeWithTag("hazari_host").assertIsDisplayed()
        compose.onNodeWithTag("hazari_join").assertIsDisplayed()
        // It says plainly that internet play isn't available.
        assertTrue(compose.hasText("online game server", substring = true))

        compose.onNodeWithTag("hazari_join").performClick()
        compose.waitForTag("hazari_join_page")
        compose.onNodeWithTag("hazari_join_code").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitForTag("hazari_friends_menu")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitForTag("hazari_home")
    }

    @Test fun groupPriorityCanBeRearranged() {
        fun place(n: Int, label: String) = compose.onNodeWithTag("hazari_priority_$n").assertTextContains(label)
        compose.onNodeWithTag("hazari_settings").performClick()
        compose.waitForTag("hazari_priority")
        listOf("TROY", "COLOUR RUN", "RUN", "COLOUR", "PAIR", "INDI").forEachIndexed { i, label -> place(i + 1, label) }
        compose.onNodeWithTag("hazari_up_Troy").assertIsNotEnabled()
        compose.onNodeWithTag("hazari_down_Indi").assertIsNotEnabled()

        compose.onNodeWithTag("hazari_up_Pair").performScrollTo().performClick()
        until("Pair in fourth place") { runCatching { place(4, "PAIR") }.isSuccess }
        place(5, "COLOUR")

        compose.onNodeWithText("Back to the standard order").performScrollTo().performClick()
        until("the standard order") { runCatching { place(4, "COLOUR") }.isSuccess }
    }

    @Test fun rulesAndHowToPlayOpen() {
        compose.onNodeWithContentDescription("How to play").performClick()
        compose.waitForTag("hazari_text_sheet")
        assertTrue(compose.hasText("3 + 3 + 3 + 4", substring = true))
    }
}
