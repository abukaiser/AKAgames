package com.akagames.app.games.spades

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

@OptIn(ExperimentalCoroutinesApi::class)
class SpadesHostTableTest {
    /** A host table whose messages to each phone (by key) are collected. */
    private class Harness(scope: TestScope, seed: Int = 1) {
        val sent = mutableMapOf<Int, MutableList<SpadesMsg>>()
        val dropped = mutableListOf<Int>()
        val table = SpadesHostTable("Abu", scope, Random(seed), send = { k, m -> sent.getOrPut(k) { mutableListOf() } += m }, drop = { dropped += it }, thinkMillis = 10, trickMillis = 10)

        fun last(key: Int) = sent[key]?.lastOrNull()
        fun lastTable(key: Int) = sent[key]?.filterIsInstance<SpadesMsg.Table>()?.lastOrNull()
        fun hello(key: Int, name: String, id: String = "id-$name", version: Int = SpadesWire.PROTOCOL) =
            table.onMessage(key, SpadesMsg.Hello(version, name, id))
    }

    @Test fun `friends join, wait, and are seated by the host`() = runTest {
        val h = Harness(this)
        h.hello(1, "Sam")
        h.hello(2, "Kim")
        val lobby = h.last(1) as SpadesMsg.Lobby
        assertNull(lobby.yourSeat)
        assertEquals(listOf("Sam", "Kim"), lobby.waiting)
        assertEquals(listOf("id-Sam" to "Sam", "id-Kim" to "Kim"), h.table.view.value.waiting)

        h.table.seatFriend(2, "id-Sam")
        h.table.seatFriend(1, "id-Kim")
        h.table.seatCpu(3)
        val seats = h.table.seats()
        assertEquals(Seat.Friend("Abu"), seats[0])
        assertEquals(Seat.Friend("Kim"), seats[1])
        assertEquals(Seat.Friend("Sam"), seats[2])
        assertTrue(seats[3] is Seat.Cpu)
        assertEquals(2, (h.last(1) as SpadesMsg.Lobby).yourSeat)
        assertTrue(h.table.view.value.waiting.isEmpty())

        // Moving Sam frees the partner seat.
        h.table.seatFriend(3, "id-Sam")
        assertEquals(Seat.Empty, h.table.seats()[2])
        assertEquals(3, (h.last(1) as SpadesMsg.Lobby).yourSeat)
    }

    @Test fun `phones that can't play are turned away`() = runTest {
        val h = Harness(this)
        h.hello(1, "Old", version = SpadesWire.PROTOCOL - 1)
        assertTrue((h.last(1) as SpadesMsg.Rejected).reason.contains("Update"))
        assertEquals(listOf(1), h.dropped)

        h.hello(2, "Sam")
        h.table.seatFriend(2, "id-Sam")
        h.table.start()
        h.hello(3, "Late")
        assertTrue((h.last(3) as SpadesMsg.Rejected).reason.contains("started"))
    }

    @Test fun `each phone gets only its own cards, turned to its seat`() = runTest {
        val h = Harness(this)
        h.hello(1, "Sam")
        h.table.seatFriend(2, "id-Sam")
        h.table.start()
        val real = h.table.view.value.game!!
        val view = h.lastTable(1)!!
        assertEquals(real.hands[2], view.game.hands[0])
        assertTrue((1..3).all { view.game.hands[it].isEmpty() })
        assertEquals("Abu", (view.players[2] as Seat.Friend).name)
        assertEquals("Sam", (view.players[0] as Seat.Friend).name)
        // Empty seats got computer players.
        assertTrue(h.table.seats()[1] is Seat.Cpu && h.table.seats()[3] is Seat.Cpu)
    }

    @Test fun `moves out of turn or from the wrong phone are ignored`() = runTest {
        val h = Harness(this)
        h.hello(1, "Sam")
        h.hello(2, "Kim")
        h.table.seatFriend(2, "id-Sam")
        h.table.start()
        advanceUntilIdle()
        val g = h.table.view.value.game!!
        // Kim isn't seated; nobody can play during bidding.
        h.table.onMessage(2, SpadesMsg.Bid(3))
        h.table.onMessage(1, SpadesMsg.Play(g.hands[2].first()))
        if (g.turn != 2) h.table.onMessage(1, SpadesMsg.Bid(4))
        if (g.turn != 0) h.table.bid(4)
        assertEquals(g, h.table.view.value.game)
    }

    @Test fun `a whole game with two friends and a computer player`() = runTest {
        val h = Harness(this, seed = 7)
        h.hello(1, "Sam")
        h.hello(2, "Kim")
        h.table.seatFriend(2, "id-Sam")
        h.table.seatFriend(3, "id-Kim")
        h.table.start()
        var guard = 0
        while (h.table.view.value.game!!.phase != SpadesPhase.GameOver) {
            check(guard++ < 5_000)
            advanceUntilIdle()
            val g = h.table.view.value.game!!
            when {
                g.phase == SpadesPhase.HandOver -> h.table.nextHand()
                g.turn == 0 && g.phase == SpadesPhase.Bidding -> h.table.bid(SpadesAi.bid(g, 0))
                g.turn == 0 && g.phase == SpadesPhase.Playing -> h.table.play(SpadesAi.choose(g, 0))
                g.turn == 2 || g.turn == 3 -> {
                    // The friend answers from what their own phone shows.
                    val key = if (g.turn == 2) 1 else 2
                    val v = h.lastTable(key)!!.game
                    assertEquals(0, v.turn)
                    h.table.onMessage(key, if (v.phase == SpadesPhase.Bidding) SpadesMsg.Bid(SpadesAi.bid(v, 0)) else SpadesMsg.Play(SpadesAi.choose(v, 0)))
                }
            }
        }
        val end = h.table.view.value.game!!
        assertEquals(SpadesPhase.GameOver, h.lastTable(1)!!.game.phase)
        // Sam is the host's partner, Kim an opponent: they see the result from their own side.
        assertEquals(end.winner == 0, h.lastTable(1)!!.game.winner == 0)
        assertEquals(end.winner == 1, h.lastTable(2)!!.game.winner == 0)

        h.table.rematch()
        assertEquals(SpadesPhase.Bidding, h.table.view.value.game!!.phase)
        h.table.toLobby()
        assertNull(h.table.view.value.game)
        assertTrue(h.last(1) is SpadesMsg.Lobby)
        assertEquals(Seat.Friend("Sam"), h.table.seats()[2])
    }

    @Test fun `a computer plays for a friend who dropped out until they come back`() = runTest {
        val h = Harness(this, seed = 3)
        h.hello(1, "Sam")
        h.table.seatFriend(2, "id-Sam")
        h.table.start()
        h.table.onGone(1)
        assertEquals(Seat.Friend("Sam", connected = false), h.table.seats()[2])
        // With Sam away, the table only waits for the host.
        advanceUntilIdle()
        val g = h.table.view.value.game!!
        assertTrue(g.turn == 0 || g.phase != SpadesPhase.Bidding)
        if (g.phase == SpadesPhase.Bidding) {
            h.table.bid(3)
            advanceUntilIdle()
            assertNotNull(h.table.view.value.game!!.bids[2])
        }

        // Back on a new connection: same seat, own cards.
        h.hello(5, "Sam")
        assertEquals(Seat.Friend("Sam"), h.table.seats()[2])
        assertEquals(h.table.view.value.game!!.hands[2], h.lastTable(5)!!.game.hands[0])
    }

    @Test fun `a friend leaving the lobby frees the seat, and closing tells everyone`() = runTest {
        val h = Harness(this)
        h.hello(1, "Sam")
        h.hello(2, "Kim")
        h.table.seatFriend(2, "id-Sam")
        h.table.onMessage(1, SpadesMsg.Leave)
        assertEquals(Seat.Empty, h.table.seats()[2])
        h.table.close()
        assertTrue(h.last(2) is SpadesMsg.Closed)
        assertTrue(2 in h.dropped)
    }
}
