package com.akagames.app.games.hazari

import com.akagames.app.games.spades.Seat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

@OptIn(ExperimentalCoroutinesApi::class)
class HazariHostTest {
    /** A host room whose messages to each phone (by key) are collected. */
    private class Harness(scope: TestScope, seed: Int = 1) {
        val sent = mutableMapOf<Int, MutableList<HazariMsg>>()
        val dropped = mutableListOf<Int>()
        val host = HazariHost(
            "Abu", scope, Random(seed),
            send = { k, m -> sent.getOrPut(k) { mutableListOf() } += m },
            drop = { dropped += it },
            timing = HazariTiming(arrangeMillis = 30, playMillis = 10, collectMillis = 20),
            compute = StandardTestDispatcher(scope.testScheduler),
        )

        fun last(key: Int) = sent[key]?.lastOrNull()
        fun table(key: Int) = sent[key]?.filterIsInstance<HazariMsg.Table>()?.lastOrNull()
        fun hello(key: Int, name: String, id: String = "id-$name", version: Int = HazariWire.PROTOCOL) =
            host.onMessage(key, HazariMsg.Hello(version, name, id))
    }

    @Test fun friendsWhoJoinTakeTheEmptySeats() = runTest {
        val h = Harness(this)
        h.hello(1, "Sam")
        h.hello(2, "Kim")
        assertEquals(1, (h.last(1) as HazariMsg.Lobby).yourSeat)
        assertEquals(2, (h.last(2) as HazariMsg.Lobby).yourSeat)
        val seats = h.host.seats()
        assertEquals(Seat.Friend("Abu"), seats[0])
        assertEquals(Seat.Friend("Sam"), seats[1])
        assertEquals(Seat.Friend("Kim"), seats[2])
        assertEquals(Seat.Empty, seats[3])
        assertEquals("Abu", (h.last(1) as HazariMsg.Lobby).hostName)

        // Leaving before the start frees the seat for someone else.
        h.host.onMessage(2, HazariMsg.Leave)
        assertEquals(Seat.Empty, h.host.seats()[2])
        h.hello(3, "Lee")
        assertEquals(2, (h.last(3) as HazariMsg.Lobby).yourSeat)
    }

    @Test fun phonesThatCantPlayAreTurnedAway() = runTest {
        val h = Harness(this)
        h.hello(1, "Old", version = HazariWire.PROTOCOL + 1)
        assertEquals(HazariMsg.Rejected(HazariMsg.Reason.Version), h.last(1))
        assertTrue(1 in h.dropped)
        h.hello(2, "Sneaky", id = HazariHost.HOST)
        assertEquals(HazariMsg.Rejected(HazariMsg.Reason.Bad), h.last(2))

        h.hello(3, "A"); h.hello(4, "B"); h.hello(5, "C")
        h.hello(6, "D")
        assertEquals(HazariMsg.Rejected(HazariMsg.Reason.Full), h.last(6))

        h.host.onMessage(5, HazariMsg.Leave)
        h.host.start()
        h.hello(7, "Late")
        assertEquals(HazariMsg.Rejected(HazariMsg.Reason.Started), h.last(7))
        h.host.close()
    }

    @Test fun eachPhoneGetsOnlyItsOwnCardsAndEmptySeatsGetTheComputer() = runTest {
        val h = Harness(this)
        h.hello(1, "Sam")
        h.host.start()
        runCurrent()
        val real = h.host.game!!
        val view = h.table(1)!!
        assertEquals(real.hands[1], view.game.hands[0])
        assertTrue((1..3).all { view.game.hands[it].isEmpty() })
        // Turned to Sam's seat: the host (seat 0) is on Sam's left (position 3).
        assertEquals(Seat.Friend("Sam"), view.seats[0])
        assertEquals(Seat.Friend("Abu"), view.seats[3])
        assertTrue(h.host.seats()[2] is Seat.Cpu && h.host.seats()[3] is Seat.Cpu)
        h.host.close()
        assertEquals(HazariMsg.Closed, h.last(1))
    }

    @Test fun friendsArrangeAndPlayOnlyTheirOwnSeatInTurn() = runTest {
        val h = Harness(this)
        h.hello(1, "Sam")
        h.host.start()
        runCurrent()
        val hand = h.host.game!!.hands[1]
        // A wrong arrangement is ignored.
        h.host.onMessage(1, HazariMsg.Lock(HazariArrangement(listOf(hand.take(4), hand.drop(4).take(3), hand.drop(7).take(3), hand.drop(10)))))
        assertFalse(h.host.game!!.locked[1])
        h.host.onMessage(1, HazariMsg.Lock(HazariAi.suggest(hand)))
        assertTrue(h.host.game!!.locked[1])
        assertTrue(h.table(1)!!.game.locked[0])
        h.host.lock(HazariAi.suggest(h.host.game!!.hands[0]))
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(HazariPhase.Playing, h.host.game!!.phase)

        // Play until it's Sam's turn; a PLAY from Sam before then is ignored.
        while (h.host.game!!.turn != 1) {
            val before = h.host.game!!
            h.host.onMessage(1, HazariMsg.Play)
            assertEquals(before.table, h.host.game!!.table)
            if (before.turn == 0) h.host.play()
            advanceTimeBy(50)
            runCurrent()
        }
        h.host.onMessage(1, HazariMsg.Play)
        assertTrue(h.host.game!!.table.any { it.seat == 1 })
        assertTrue(h.table(1)!!.game.table.any { it.seat == 0 })
        h.host.close()
    }

    @Test fun aFriendWhoDropsKeepsTheSeatWhileTheComputerPlaysIt() = runTest {
        val h = Harness(this)
        h.hello(1, "Sam")
        h.host.start()
        runCurrent()
        h.host.onGone(1)
        assertEquals(Seat.Friend("Sam", connected = false), h.host.seats()[1])
        // The computer arranges for Sam.
        advanceTimeBy(1_000)
        runCurrent()
        assertTrue(h.host.game!!.locked[1])

        // Sam comes back on a new connection and gets the table again.
        h.hello(9, "Sam")
        assertEquals(Seat.Friend("Sam", connected = true), h.host.seats()[1])
        val view = h.table(9)
        assertNotNull(view)
        assertEquals(h.host.game!!.hands[1], view!!.game.hands[0])
        h.host.close()
    }

    @Test fun aFriendWhoLeavesDuringAMatchIsReplacedByAComputerPlayer() = runTest {
        val h = Harness(this)
        h.hello(1, "Sam")
        h.hello(2, "Kim", id = "kim")
        h.host.start()
        runCurrent()
        val others = h.host.seats().filterIsInstance<Seat.Cpu>().map { it.id }
        h.host.onMessage(2, HazariMsg.Leave)

        // Kim's seat now belongs to a computer player who isn't already at the table.
        val seat = h.host.seats()[2]
        assertTrue("a computer took Kim's seat: $seat", seat is Seat.Cpu)
        assertFalse((seat as Seat.Cpu).id in others)
        assertEquals(seat, h.table(1)!!.seats[1]) // Sam sees it too (turned to Sam's seat)

        // It arranges and plays on, and Kim can't take the seat back.
        advanceTimeBy(1_000)
        runCurrent()
        assertTrue(h.host.game!!.locked[2])
        h.hello(7, "Kim", id = "kim")
        assertEquals(HazariMsg.Rejected(HazariMsg.Reason.Started), h.last(7))
        h.host.close()
    }

    @Test fun theHostCanGiveASeatToTheComputer() = runTest {
        val h = Harness(this)
        h.hello(1, "Sam")
        h.host.seatCpu(1)
        assertEquals(HazariMsg.Closed, h.last(1))
        assertTrue(1 in h.dropped)
        assertTrue(h.host.seats()[1] is Seat.Cpu)
        val first = (h.host.seats()[1] as Seat.Cpu).id
        h.host.seatCpu(1)
        assertTrue((h.host.seats()[1] as Seat.Cpu).id != first)
        // A friend joining now takes the next free seat, not the computer's.
        h.hello(2, "Kim")
        assertEquals(2, (h.last(2) as HazariMsg.Lobby).yourSeat)
        // With no empty seat left, a friend may still take the computer's.
        h.hello(3, "Lee")
        h.hello(4, "Sam")
        assertEquals(1, (h.last(4) as HazariMsg.Lobby).yourSeat)
        assertEquals(Seat.Friend("Sam"), h.host.seats()[1])
    }

    @Test fun aWholeMatchCanBePlayedWithARematch() = runTest {
        val h = Harness(this, seed = 4)
        h.host.target = 500
        h.hello(1, "Sam")
        h.host.start()
        h.host.onGone(1) // the computer plays for Sam from now on
        var steps = 0
        while (h.host.game!!.phase != HazariPhase.MatchOver && steps++ < 5_000) {
            val g = h.host.game!!
            when {
                g.phase == HazariPhase.Arranging && !g.locked[0] -> h.host.lock(HazariAi.greedy(g.hands[0]))
                HazariRules.canPlay(g, 0) -> h.host.play()
                g.phase == HazariPhase.DealOver -> h.host.nextDeal()
            }
            advanceTimeBy(100)
            runCurrent()
        }
        val end = h.host.game!!
        assertEquals(HazariPhase.MatchOver, end.phase)
        assertTrue(end.scores.max() >= 500)
        assertEquals(end.deals.size * HazariDeck.TOTAL_POINTS, end.scores.sum())
        // Sam never came back, so the seat is given up for the rematch.
        h.host.rematch()
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(1, h.host.game!!.dealNumber)
        assertTrue(h.host.seats()[1] is Seat.Cpu)
        assertEquals(List(4) { 0 }, h.host.game!!.scores)
        assertNull(h.host.game!!.lastDeal)
        h.host.close()
    }
}
