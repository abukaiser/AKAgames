package com.akagames.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.akagames.app.MainActivity
import com.akagames.app.games.spades.SpadesConnection
import com.akagames.app.games.spades.Seat
import com.akagames.app.games.spades.SpadesMsg
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import com.akagames.app.games.spades.SpadesNet
import com.akagames.app.games.spades.SpadesWire
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/** Hosting a table in the app, with a friend's phone played by the test over a real connection. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-port-xhdpi")
class SpadesFriendsFlowTest {
    @get:Rule val compose = createEmptyComposeRule()
    private lateinit var scenario: ActivityScenario<MainActivity>
    private val friendThread = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val friendScope = CoroutineScope(SupervisorJob() + friendThread)

    @Before fun launch() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        compose.waitForTag("game_library")
    }

    @After fun close() {
        friendScope.cancel()
        scenario.close()
    }

    /** Lets the app's main thread and the network threads both run until [done]. */
    private fun until(what: String, done: () -> Boolean) {
        repeat(300) {
            if (done()) return
            compose.advance(50)
            Thread.sleep(10)
        }
        throw AssertionError("timed out waiting for $what")
    }

    private fun shows(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    private fun openFriends() {
        compose.openGameFromLibrary("spades", grid = true)
        compose.waitForTag("spades_lobby")
        compose.onNodeWithTag("spades_friends").performScrollTo().performClick()
        compose.waitForTag("spades_friends_choose")
    }

    @Test fun hostSeatsAFriendPlaysAndClosesTheTable() {
        openFriends()
        compose.onNodeWithText("HOST A TABLE").assertIsDisplayed()
        compose.onNodeWithTag("spades_host").performClick()
        compose.waitForTag("spades_host_lobby")
        compose.onNodeWithTag("spades_seat_0").assertIsDisplayed()

        // A friend's phone joins.
        val received = CopyOnWriteArrayList<SpadesMsg>()
        var link: SpadesConnection? = null
        until("the table to open") {
            link = runCatching {
                runBlocking { SpadesNet.connect("127.0.0.1", SpadesNet.PORT, friendScope, onMessage = { received += it }, onClosed = {}) }
            }.getOrNull()
            link != null
        }
        link!!.send(SpadesMsg.Hello(SpadesWire.PROTOCOL, "Sam", "phone-sam", "f:rosa"))
        until("Sam to appear") { shows("spades_waiting_list") }
        // The host's screen and Sam's phone are told separately, Sam's over the network.
        until("Sam's lobby") { received.any { it is SpadesMsg.Lobby && it.yourSeat == null } }

        // The host seats Sam as partner and starts.
        compose.onNodeWithTag("spades_seat_2_change").performScrollTo().performClick()
        compose.onNodeWithText("Seat Sam").performClick()
        until("Sam to be seated") { received.any { it is SpadesMsg.Lobby && it.yourSeat == 2 } }
        // Sam's picture goes round the table with Sam.
        assertEquals("f:rosa", ((received.last { it is SpadesMsg.Lobby } as SpadesMsg.Lobby).seats[2] as Seat.Friend).avatar)
        // The whole lobby fits on the screen, START and Rule settings included, without scrolling.
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        for (tag in listOf("spades_seat_1_change", "spades_seat_3_change", "spades_friends_picture", "spades_friends_start", "spades_friends_rules")) {
            val b = compose.onNodeWithTag(tag).getUnclippedBoundsInRoot()
            assertTrue("$tag off screen ($b)", b.bottom <= root.bottom && b.left >= root.left && b.right <= root.right)
        }
        compose.onNodeWithTag("spades_friends_start").performScrollTo().performClick()
        until("the table") { shows("spades_table") }
        until("Sam's cards") { received.any { it is SpadesMsg.Table } }
        val view = received.filterIsInstance<SpadesMsg.Table>().last()
        assertEquals(13, view.game.hands[0].size)
        assertTrue((1..3).all { view.game.hands[it].isEmpty() })
        // Friends have no Undo.
        compose.onNodeWithContentDescription("Undo").assertDoesNotExist()

        // Closing the table tells Sam and returns to the player selection.
        compose.onNodeWithContentDescription("Menu").performClick()
        compose.waitForTag("game_settings")
        compose.onNodeWithText("Close the table").performScrollTo().performClick()
        compose.onNodeWithText("Leave").performClick()
        until("the player selection") { shows("spades_lobby") }
        until("Sam to hear") { received.any { it is SpadesMsg.Closed } }
    }

    @Test fun howToPlayExplainsPlayingWithFriends() {
        compose.openGameFromLibrary("spades", grid = true)
        compose.waitForTag("spades_lobby")
        compose.onNodeWithContentDescription("How to play").performClick()
        compose.onNodeWithText("Host a table").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Tap HOST A TABLE. Your table's address appears at the top", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("If something goes wrong").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Got it").performClick()
        // The friends screens open the same guide.
        compose.onNodeWithTag("spades_friends").performScrollTo().performClick()
        compose.waitForTag("spades_friends_choose")
        compose.onNodeWithContentDescription("How to play").performClick()
        compose.onNodeWithText("Join a table").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("The rules of Spades").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Got it").performClick()
    }

    @Test fun joiningChecksTheAddress() {
        openFriends()
        compose.onNodeWithTag("spades_join").performClick()
        compose.waitForTag("spades_find")
        compose.onNodeWithText("Looking on this Wi-Fi…").assertIsDisplayed()
        compose.onNodeWithTag("spades_code_field").performTextInput("abu's table")
        compose.onNodeWithTag("spades_code_join").performScrollTo().performClick()
        compose.onNodeWithText("That doesn't look like an address", substring = true).assertIsDisplayed()
        // Back returns to host-or-join.
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitForTag("spades_friends_choose")
    }
}
