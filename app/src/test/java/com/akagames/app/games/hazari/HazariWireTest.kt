package com.akagames.app.games.hazari

import com.akagames.app.games.spades.Seat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Saving a match, the messages between phones, each phone's view, and room codes. */
class HazariWireTest {
    private fun lockAll(s0: HazariState): HazariState {
        var s = s0
        for (seat in 0..3) s = HazariRules.lock(s, seat, HazariAi.greedy(s.hands[seat]))
        return s
    }

    /** Plays [rounds] rounds of the current deal (everyone locked, each in turn). */
    private fun playRounds(s0: HazariState, rounds: Int): HazariState {
        var s = s0
        repeat(rounds) {
            repeat(4) { s = HazariRules.play(s, s.turn) }
            s = HazariRules.collect(s)
        }
        return s
    }

    /** A match some way in: one deal finished, the second deal half played. */
    private fun midMatch(seed: Int = 3): HazariState {
        var s = HazariRules.newMatch(Random(seed), arrangeSeconds = 90)
        s = playRounds(lockAll(s), 4)
        assertEquals(HazariPhase.DealOver, s.phase)
        s = HazariRules.nextDeal(s, Random(seed + 1))
        s = playRounds(lockAll(s), 2)
        s = HazariRules.play(s, s.turn)
        return s
    }

    // ----- Saving -----

    @Test fun savedMatchReadsBackTheSame() {
        for (seed in 1..20) {
            val s = midMatch(seed)
            val back = HazariSave.read(HazariSave.write(s))
            assertEquals(s, back)
        }
        val fresh = HazariRules.newMatch(Random(9), target = 500)
        assertEquals(fresh, HazariSave.read(HazariSave.write(fresh)))
        val partly = HazariRules.lock(fresh, 2, HazariAi.greedy(fresh.hands[2]))
        assertEquals(partly, HazariSave.read(HazariSave.write(partly)))
    }

    @Test fun brokenSavesAreRefused() {
        val values = HazariSave.write(midMatch())
        // A card twice.
        val hand0 = values.getValue("hand0").split(',')
        val dup = values + ("hand1" to (listOf(hand0.first()) + values.getValue("hand1").split(',').drop(1)).joinToString(","))
        assertNull(HazariSave.read(dup))
        // Scores that don't add up to the deals.
        assertNull(HazariSave.read(values + ("scores" to "999,0,0,0")))
        // Garbage.
        assertNull(HazariSave.read(values + ("phase" to "Nope")))
        assertNull(HazariSave.read(emptyMap()))
    }

    // ----- Each phone's view -----

    @Test fun eachPhoneSeesOnlyItsOwnCardsTurnedToItsSeat() {
        val real = HazariRules.lock(HazariRules.newMatch(Random(5), dealer = 1), 3, HazariAi.greedy(HazariRules.newMatch(Random(5), dealer = 1).hands[3]))
        for (seat in 0..3) {
            val v = HazariView.forSeat(real, seat)
            assertEquals(real.hands[seat], v.hands[0])
            assertTrue((1..3).all { v.hands[it].isEmpty() && v.arrangements[it] == null })
            assertEquals(HazariView.position(1, seat), v.dealer)
            // Seat 3's UP shows at its place around this phone's table, without its groups.
            assertTrue(v.locked[HazariView.position(3, seat)])
            assertEquals(1, v.locked.count { it })
        }
        val mid = midMatch()
        val v = HazariView.forSeat(mid, 2)
        assertEquals(mid.scores[2], v.scores[0])
        assertEquals(mid.scores[1], v.scores[3])
        assertEquals(HazariView.position(mid.turn, 2), v.turn)
        assertEquals(mid.table.map { HazariView.position(it.seat, 2) }, v.table.map { it.seat })
        assertTrue(v.arrangements.drop(1).all { it == null })
    }

    // ----- Messages -----

    @Test fun everyMessageSurvivesTheWire() {
        val arr = HazariAi.greedy(HazariRules.newMatch(Random(1)).hands[0])
        val seats = listOf(Seat.Friend("Abu Kaiser"), Seat.Friend("Rafi", connected = false), Seat.Cpu("rosa"), Seat.Empty)
        val msgs = listOf(
            HazariMsg.Hello(HazariWire.PROTOCOL, "Mitu & co", "id-1"),
            HazariMsg.Lock(arr),
            HazariMsg.Play,
            HazariMsg.Leave,
            HazariMsg.Rejected(HazariMsg.Reason.Full),
            HazariMsg.Lobby(seats, 1, 500, "Abu Kaiser"),
            HazariMsg.Lobby(seats, null, 1000, "Abu"),
            HazariMsg.Closed,
            HazariMsg.Ping,
        )
        for (m in msgs) {
            val line = HazariWire.encode(m)
            assertFalse(line.contains('\n'))
            assertEquals(m, HazariWire.decode(line))
        }
        val view = HazariView.forSeat(midMatch(), 1)
        val table = HazariWire.decode(HazariWire.encode(HazariMsg.Table(view, seats, "Abu"))) as HazariMsg.Table
        assertEquals(view, table.game)
        assertEquals(seats, table.seats)
        assertTrue(HazariWire.encode(HazariMsg.Table(view, seats, "Abu")).length < HazariWire.MAX_LINE)
    }

    @Test fun finishedDealsKeepEveryGroupPlayed() {
        val random = Random(5)
        var g = HazariRules.newMatch(random, target = 2000)
        while (g.phase != HazariPhase.MatchOver) {
            if (g.phase == HazariPhase.DealOver) g = HazariRules.nextDeal(g, random)
            for (seat in 0..3) g = HazariRules.lock(g, seat, HazariAi.greedy(g.hands[seat]))
            while (g.phase == HazariPhase.Playing) g = if (g.roundWinner != null) HazariRules.collect(g) else HazariRules.play(g, g.turn)
            assertEquals(g.history, g.deals.last().rounds)
        }
        for (d in g.deals) {
            assertEquals(HazariDeck.full().toSet(), d.rounds.flatMap { it.cards }.toSet())
            assertEquals(d.roundWinners, d.rounds.map { it.winner })
        }
        assertEquals(g, HazariSave.read(HazariSave.write(g)))

        // Another phone sees the same deals turned to its own seat, and a long match still fits in a message.
        val view = HazariView.forSeat(g, 1)
        assertEquals(g.deals[0].rounds[0].winner, HazariView.real(view.deals[0].rounds[0].winner, 1))
        assertEquals(view.deals[0].roundWinners, view.deals[0].rounds.map { it.winner })
        val line = HazariWire.encode(HazariMsg.Table(view, List(4) { Seat.Empty }, "Abu"))
        assertTrue("${line.length}", line.length < HazariWire.MAX_LINE / 2)
        assertEquals(view, (HazariWire.decode(line) as HazariMsg.Table).game)

        // A match saved before the groups were kept still opens, just without them.
        val saved = HazariSave.write(g)
        val old = saved + ("deals" to saved.getValue("deals").split('/').joinToString("/") { it.substringBeforeLast('#') })
        assertEquals(g.copy(deals = g.deals.map { it.copy(rounds = emptyList()) }), HazariSave.read(old))
    }

    @Test fun nonsenseLinesAreIgnored() {
        assertNull(HazariWire.decode(""))
        assertNull(HazariWire.decode("WHAT\tx=1"))
        assertNull(HazariWire.decode("LOCK\tgroups=S14"))
    }

    // ----- Room codes -----

    @Test fun roomCodesFindTheHostOnTheSameWifi() {
        assertEquals("00276", HazariNet.roomCode("192.168.1.20", HazariNet.PORT))
        assertEquals("11003:5000", HazariNet.roomCode("10.0.42.251", 5000))
        assertEquals("192.168.1.20" to HazariNet.PORT, HazariNet.parse("00276", "192.168.1.77"))
        assertEquals("192.168.1.20" to HazariNet.PORT, HazariNet.parse(" 276 ", "192.168.1.77"))
        assertEquals("10.0.42.251" to 5000, HazariNet.parse("11003:5000", "10.0.7.1"))
        assertEquals("192.168.43.1" to 47000, HazariNet.parse("192.168.43.1:47000", null))
        // A code needs this phone's own network to complete it.
        assertNull(HazariNet.parse("00276", null))
        assertNull(HazariNet.parse("hello", "192.168.1.2"))
        assertNull(HazariNet.parse("99999", "192.168.1.2"))
        assertNull(HazariNet.parse("300.1.1.1", null))
        assertNotNull(HazariNet.parse(HazariNet.roomCode("172.16.200.3", HazariNet.PORT)!!, "172.16.9.9"))
    }
}
