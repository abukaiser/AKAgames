package com.akagames.app.games.spades

import com.akagames.app.FakeRecordStore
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
class SpadesFriendsViewModelTest {
    private val main = Executors.newSingleThreadExecutor().asCoroutineDispatcher()

    @Before fun setUp() = Dispatchers.setMain(main)
    @After fun tearDown() = Dispatchers.resetMain()

    private suspend fun until(done: () -> Boolean) = withTimeout(10_000) { while (!done()) delay(10) }

    @Test fun `host and friend meet, play and part`(): Unit = runBlocking(main) {
        val host = SpadesFriendsViewModel(FakeRecordStore(), Random(1), discovery = null)
        val friend = SpadesFriendsViewModel(FakeRecordStore(), Random(2), discovery = null)
        host.setSpeed(1, 1)
        host.open()
        assertEquals(FriendsStep.Choose, host.state.value.step)
        host.host("Abu", 200, SpadesHouseRules(), CpuStyle())
        assertEquals(FriendsStep.Hosting, host.state.value.step)
        until { host.hostPort != null }

        assertFalse(friend.join("not an address", "Sam", "phone-sam"))
        assertTrue(friend.join("127.0.0.1:${host.hostPort}", "Sam", "phone-sam"))
        until { friend.state.value.step == FriendsStep.Waiting }
        assertEquals("Abu", friend.state.value.hostName)
        assertEquals(200, friend.state.value.target)
        until { host.state.value.waiting.isNotEmpty() }

        host.seatFriend(2, host.state.value.waiting.single().first)
        until { friend.state.value.mySeat == 2 }
        host.start()
        until { friend.state.value.step == FriendsStep.Playing }
        val table = friend.state.value.table!!
        assertTrue(table.withFriends)
        assertFalse(table.canContinue)
        assertEquals("Sam", table.players[0].name)
        assertEquals("Abu", table.players[2].name)
        assertTrue(host.state.value.table!!.canContinue)

        // The friend can only move on their own turn, from their own hand.
        val g = friend.state.value.table!!.game
        if (g.turn == 0) {
            friend.bid(4)
            until { friend.state.value.table!!.game.bids[0] == 4 }
            until { host.state.value.table!!.game.bids[2] == 4 }
        }

        // The friend leaves: their seat stays, played by the computer.
        friend.close()
        assertEquals(FriendsStep.Off, friend.state.value.step)
        until { (host.state.value.seats[2] as? Seat.Friend)?.connected == false }
        host.close()
        assertEquals(FriendsStep.Off, host.state.value.step)
    }

    @Test fun `a table that can't be reached says so`(): Unit = runBlocking(main) {
        val friend = SpadesFriendsViewModel(FakeRecordStore(), Random(2), discovery = null)
        // Nothing listens on this port.
        friend.join("127.0.0.1:1", "Sam", "phone-sam")
        until { friend.state.value.step == FriendsStep.Ended }
        assertTrue(friend.state.value.message!!.contains("same Wi-Fi"))
        friend.back()
        assertEquals(FriendsStep.Choose, friend.state.value.step)
    }
}
