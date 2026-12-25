package com.akagames.app.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.akagames.app.AkaGamesApplication
import com.akagames.app.GameRegistry
import com.akagames.app.MainActivity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Settings > Games > Active Games: every game starts locked, and only the ones switched on can be played. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-port-xhdpi")
class ActiveGamesFlowTest {
    @get:Rule val compose = createEmptyComposeRule()
    private lateinit var scenario: ActivityScenario<MainActivity>

    private val container get() = ApplicationProvider.getApplicationContext<AkaGamesApplication>().container
    private fun active() = runBlocking { container.settings.settings.first().activeGames }

    @Before fun launch() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        compose.waitForTag("game_library")
    }

    @After fun close() = scenario.close()

    private fun openDetails(id: String) {
        compose.onNodeWithTag("game_library").performScrollToNode(hasTestTag("game_card_$id"))
        compose.onNodeWithTag("game_card_$id").performClick()
        compose.waitForTag("detail_play")
    }

    private fun closeDetails() {
        compose.onNodeWithContentDescription("Close").performClick()
        compose.waitUntil(WAIT_MS) { compose.onAllNodesWithTag("game_details").fetchSemanticsNodes().isEmpty() }
    }

    /** Opens Active Games, which always asks for the password first. */
    private fun openActiveGames() {
        compose.scrollSettingsTo("Active Games")
        compose.onNodeWithText("Active Games").performClick()
        compose.waitForTag("active_games_password")
        compose.onNodeWithTag("active_games_list").assertDoesNotExist()
    }

    private fun enter(password: String) {
        compose.onNodeWithTag("active_games_password").performTextInput(password)
        compose.onNodeWithTag("active_games_unlock").performClick()
    }

    private fun unlock() {
        enter("5220")
        compose.waitForTag("active_games_list")
    }

    private fun toggle(id: String) = compose.onNodeWithTag("active_game_$id").performScrollTo()

    @Test fun everyGameIsListedButLockedOnANewInstall() {
        assertEquals(emptySet<String>(), active())
        for (game in GameRegistry.all) {
            openDetails(game.id)
            compose.onNodeWithText(game.description).assertExists()
            compose.onNodeWithTag("detail_locked").assertExists()
            compose.onNodeWithTag("detail_play").assertIsNotEnabled()
            closeDetails()
        }
    }

    @Test fun carouselShowsTheDetailsOfALockedGameInsteadOfStartingIt() {
        // A game that was played before it was locked is offered first, as "Play again".
        runBlocking { container.records.markPlayed("memory") }
        compose.waitForTag("play_again_entry")
        compose.waitForText("Locked")
        compose.onNodeWithTag("play_again_entry").assertHasClickAction().performClick()
        compose.waitForTag("game_details")
        compose.onNodeWithTag("detail_play").assertIsNotEnabled()
        compose.onNodeWithTag("memory_board").assertDoesNotExist()
    }

    @Test fun passwordThenTogglesActivateOnlyTheChosenGames() {
        compose.openFromMenu("Games")
        openActiveGames()
        // A wrong password shows no switches.
        enter("1234")
        compose.onNodeWithText("Wrong password. Please try again.").assertExists()
        compose.onNodeWithTag("active_games_list").assertDoesNotExist()
        compose.onNodeWithText("Cancel").performClick()

        openActiveGames()
        unlock()
        GameRegistry.all.forEach { toggle(it.id).assertIsOff() }
        toggle("memory").performClick()
        toggle("carrom").performClick()
        // Nothing is active before Done.
        assertEquals(emptySet<String>(), active())
        compose.onNodeWithTag("active_games_done").performClick()
        compose.waitUntil(WAIT_MS) { active() == setOf("memory", "carrom") }
        compose.onNodeWithTag("active_games_list").assertDoesNotExist()

        // It is locked again: the password comes first, then the saved switches. Cancel changes nothing.
        openActiveGames()
        unlock()
        toggle("memory").assertIsOn()
        toggle("carrom").assertIsOn()
        toggle("spades").assertIsOff().performClick()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithTag("active_games_list").assertDoesNotExist()
        assertEquals(setOf("memory", "carrom"), active())

        // Switching one off leaves the other on.
        openActiveGames()
        unlock()
        toggle("carrom").performClick()
        compose.onNodeWithTag("active_games_done").performClick()
        compose.waitUntil(WAIT_MS) { active() == setOf("memory") }

        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitForTag("game_library")
        scenario.recreate()
        compose.waitForTag("game_library")
        openDetails("carrom")
        compose.onNodeWithTag("detail_play").assertIsNotEnabled()
        closeDetails()
        openDetails("memory")
        compose.onNodeWithTag("detail_locked").assertDoesNotExist()
        compose.onNodeWithTag("detail_play").assertIsEnabled().performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForTag("memory_board")
        compose.onNodeWithTag("memory_board").assertIsDisplayed()
    }

    @Test fun gamesPlayedBeforeTheLockExistedStayOpen() {
        val known = com.akagames.app.GameRegistry.all.map { it.id }.toSet()
        runBlocking {
            container.records.increment("carrom")
            container.records.markPlayed("memory")
            container.records.increment("a game that is gone")
            container.gamePrefs.set("chess", "level", "3")
            container.keepPlayedGamesOpen(known)
        }
        compose.waitUntil(WAIT_MS) { active() == setOf("carrom", "memory", "chess") }
        // From then on it is the player's own choice.
        runBlocking { container.records.increment("spades"); container.keepPlayedGamesOpen(known) }
        assertEquals(setOf("carrom", "memory", "chess"), active())
    }

    @Test fun recreatingTheScreenLocksActiveGamesAgain() {
        compose.openFromMenu("Games")
        openActiveGames()
        unlock()
        scenario.recreate()
        compose.waitForTag("settings_list")
        compose.onNodeWithTag("active_games_list").assertDoesNotExist()
    }
}
