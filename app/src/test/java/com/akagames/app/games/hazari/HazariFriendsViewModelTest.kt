package com.akagames.app.games.hazari

import com.akagames.app.FakeRecordStore
import com.akagames.app.games.spades.Seat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.Executors
import kotlin.random.Random

/** Two view models, a host and a friend, talking over the loopback network. */
@OptIn(ExperimentalCoroutinesApi::class)
class HazariFriendsViewModelTest {
    private val main = Executors.newSingleThreadExecutor().asCoroutineDispatcher()

    @Before fun setUp() = Dispatchers.setMain(main)
    @After fun tearDown() = Dispatchers.resetMain()

    private suspend fun until(done: () -> Boolean) = withTimeout(15_000) { while (!done()) delay(10) }

    private val fast = HazariTiming(arrangeMillis = 20, playMillis = 5, collectMillis = 10)

    private fun phone(seed: Int, address: String? = "192.168.1.30") =
        HazariFriendsViewModel(FakeRecordStore(), Random(seed), discovery = null, localAddress = { address }).also { it.setTiming(fast) }

    @Test fun hostAndFriendMeetPlayAndPart(): Unit = runBlocking(main) {
        val host = phone(1)
        val friend = phone(2)
        try {
            host.open()
            assertEquals(FriendsStep.Menu, host.friends.value.step)
            host.host("Abu", "", 500, HazariLevel.Easy, 0)
            assertEquals(FriendsStep.Hosting, host.friends.value.step)
            until { host.hostPort != null && host.friends.value.roomCode != null }
            assertTrue(host.friends.value.roomCode!!.startsWith("00286"))

            assertFalse(friend.join("not a code", "Sam", "", "phone-sam"))
            assertEquals(FriendsProblem.BadCode, friend.friends.value.problem)
            assertTrue(friend.join("127.0.0.1:${host.hostPort}", "Sam", "", "phone-sam"))
            until { friend.friends.value.step == FriendsStep.Waiting }
            assertEquals("Abu", friend.friends.value.hostName)
            assertEquals(500, friend.friends.value.target)
            assertEquals(1, friend.friends.value.mySeat)
            until { host.friends.value.seats[1] == Seat.Friend("Sam") }

            host.startGame()
            until { friend.friends.value.step == FriendsStep.Playing && friend.ui.value.game != null }
            val fui = friend.ui.value
            assertTrue(fui.withFriends)
            assertFalse(fui.canDeal)
            assertTrue(host.ui.value.canDeal)
            assertEquals("Sam", fui.name(0))
            assertEquals("Abu", fui.name(3))
            assertTrue(fui.seats[1].computer && fui.seats[2].computer)
            // The friend sees only their own cards.
            assertTrue((1..3).all { fui.game!!.hands[it].isEmpty() })
            assertEquals(13, fui.draft.hand.size)

            // Both press UP with the suggested groups; then play starts.
            friend.autoArrange()
            until { friend.ui.value.draft.valid }
            friend.up()
            host.autoArrange()
            until { host.ui.value.draft.valid }
            host.up()
            until { host.ui.value.game?.phase == HazariPhase.Playing && friend.ui.value.game?.phase == HazariPhase.Playing }

            // Play a round: each presses PLAY on their own turn.
            until {
                val h = host.ui.value.game!!
                val f = friend.ui.value.game!!
                if (HazariRules.canPlay(h, 0)) host.play()
                if (HazariRules.canPlay(f, 0)) friend.play()
                h.round >= 1 || h.phase != HazariPhase.Playing
            }
            assertEquals(1, host.ui.value.game!!.history.size)

            // The friend leaves: their seat stays, played by the computer.
            friend.close()
            assertEquals(FriendsStep.Off, friend.friends.value.step)
            until { (host.friends.value.seats[1] as? Seat.Friend)?.connected == false }
            host.close()
            assertEquals(FriendsStep.Off, host.friends.value.step)
        } finally {
            host.close()
            friend.close()
        }
    }

    @Test fun aRoomThatCantBeReachedSaysSo(): Unit = runBlocking(main) {
        val friend = phone(2)
        friend.join("127.0.0.1:1", "Sam", "", "phone-sam")
        until { friend.friends.value.step == FriendsStep.Ended }
        assertEquals(FriendsProblem.CantReach, friend.friends.value.problem)
        friend.back()
        assertEquals(FriendsStep.Menu, friend.friends.value.step)
    }

    @Test fun aRoomCodeNeedsAWifiNetwork(): Unit = runBlocking(main) {
        val friend = phone(2, address = null)
        assertFalse(friend.join("00276", "Sam", "", "phone-sam"))
        assertEquals(FriendsProblem.NoNetwork, friend.friends.value.problem)
    }

    @Test fun theHostClosingTheRoomEndsItForFriends(): Unit = runBlocking(main) {
        val host = phone(1)
        val friend = phone(2)
        try {
            host.host("Abu", "", 1000, HazariLevel.Medium, 0)
            until { host.hostPort != null }
            friend.join("127.0.0.1:${host.hostPort}", "Sam", "", "phone-sam")
            until { friend.friends.value.step == FriendsStep.Waiting }
            host.close()
            until { friend.friends.value.step == FriendsStep.Ended }
            assertEquals(FriendsProblem.Closed, friend.friends.value.problem)
        } finally {
            host.close()
            friend.close()
        }
    }
}
