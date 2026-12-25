package com.akagames.app.games.ludo

import com.akagames.app.sound.Sfx
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class LudoRulesTest {
    private val yard = List(4) { LudoState.YARD }

    private fun game(vararg tokens: List<Int>, rules: LudoRules = LudoRules(), turn: Int = 0) = LudoState(rules, LudoState.colours(tokens.size), tokens.toList(), turn)

    @Test fun aTokenLeavesTheYardOnlyWithASix() {
        val s = LudoState.new(LudoRules(), 4)
        for (v in 1..5) {
            val r = s.roll(v)
            assertEquals(LudoOutcome.NoMove, r.outcome)
            assertEquals(1, r.state.turn)
        }
        val six = s.roll(6)
        assertEquals(LudoOutcome.Choose, six.outcome)
        assertEquals(listOf(0, 1, 2, 3), six.state.movable())
        val m = six.state.move(2)
        assertEquals(0, m.state.tokens[0][2])
        assertEquals("one hop", 1, m.hops)
        assertTrue("a six rolls again", m.again)
        assertEquals(0, m.state.turn)
        assertEquals(LudoOutcome.Choose, LudoState.new(LudoRules(leaveOnOne = true), 2).roll(1).outcome)
    }

    @Test fun theTurnPassesAfterAnOrdinaryMoveAndSkipsThoseWhoFinished() {
        val s = game(listOf(3, -1, -1, -1), List(4) { LudoState.HOME }, yard).copy(finished = listOf(1))
        val m = s.roll(4).state.move(0)
        assertEquals(7, m.state.tokens[0][0])
        assertFalse(m.again)
        assertEquals("seat 1 has finished", 2, m.state.turn)
    }

    @Test fun landingOnARivalSendsItBackAndRollsAgain() {
        // Green's token 5 squares on from its start stands 18 on from red's.
        val s = game(listOf(14, -1, -1, -1), listOf(5, -1, -1, -1), yard)
        val m = s.roll(4).state.move(0)
        assertEquals(listOf(LudoToken(1, 0, 5)), m.captured)
        assertEquals(LudoState.YARD, m.state.tokens[1][0])
        assertTrue(m.again)
        assertEquals(0, m.state.turn)
        // Going past does nothing.
        assertTrue(s.roll(5).state.move(0).captured.isEmpty())
    }

    @Test fun nobodyIsSentBackFromASafeSquare() {
        // Green's star, 8 on from its start, is 21 on from red's.
        val s = game(listOf(17, -1, -1, -1), listOf(8, -1, -1, -1), yard)
        val m = s.roll(4).state.move(0)
        assertTrue(m.captured.isEmpty())
        assertEquals(8, m.state.tokens[1][0])
        assertEquals(1, m.state.turn)
        assertEquals("four starts and four stars", 8, LudoState.SAFE.size)
    }

    @Test fun twoTogetherAreSafeOnlyWithTheHouseRule() {
        val tokens = arrayOf(listOf(14, -1, -1, -1), listOf(5, 5, -1, -1))
        val plain = LudoState(LudoRules(), listOf(0, 1), tokens.toList())
        assertEquals("both go back", 2, plain.roll(4).state.move(0).captured.size)
        val house = plain.copy(rules = LudoRules(pairsSafe = true))
        assertEquals(LudoOutcome.NoMove, house.roll(4).outcome)
        assertEquals("passing them is fine", 19, house.roll(5).state.move(0).to)
    }

    @Test fun homeNeedsTheExactNumber() {
        val s = game(listOf(53, 56, 56, 40), yard)
        assertEquals(listOf(3), s.roll(4).state.movable())
        val m = s.roll(3).state.move(0)
        assertTrue(m.home)
        assertTrue("bringing one home rolls again", m.again)
        assertEquals(3, m.state.homeCount(0))
    }

    @Test fun threeSixesEndTheTurn() {
        var s = game(listOf(0, -1, -1, -1), yard)
        s = s.roll(6).state.move(0).state
        s = s.roll(6).state.move(0).state
        assertEquals(12, s.tokens[0][0])
        val third = s.roll(6)
        assertEquals(LudoOutcome.ThreeSixes, third.outcome)
        assertEquals(1, third.state.turn)
        assertEquals("nothing moved", 12, third.state.tokens[0][0])
        // A six that moves nobody still rolls again.
        val stuck = game(listOf(54, 56, 56, 56), yard).roll(6)
        assertEquals(LudoOutcome.RollAgain, stuck.outcome)
        assertEquals(0, stuck.state.turn)
        assertNull(stuck.state.die)
    }

    @Test fun theLastTokenHomeWinsAndTheOthersPlayForTheirPlaces() {
        val s = game(listOf(55, 56, 56, 56), listOf(9, 56, 56, -1), listOf(50, -1, -1, -1))
        val m = s.roll(1).state.move(0)
        assertTrue(m.finished)
        assertFalse("three were playing", m.state.isOver)
        assertEquals(1, m.state.turn)
        assertEquals("by tokens home, then by distance", listOf(0, 1, 2), m.state.ranking())
        assertTrue(game(listOf(55, 56, 56, 56), yard).roll(1).state.move(0).state.isOver)
        val quick = LudoRules(LudoMode.Quick)
        assertEquals(0, LudoState.new(quick, 2).tokens[1][0])
        assertTrue("two are enough in Quick", game(listOf(55, 56, 3, -1), yard, rules = quick).roll(1).state.move(0).state.isOver)
    }

    @Test fun theBoardIsOneLoopAndEveryColourWalksItsOwnWayHome() {
        val loop = (0 until LudoState.LOOP).map { LudoPlan.loop(it) }
        assertEquals(LudoState.LOOP, loop.toSet().size)
        for (i in loop.indices) {
            val d = loop[(i + 1) % loop.size] - loop[i]
            assertTrue("$i to the next is a neighbour", maxOf(abs(d.x), abs(d.y)) == 1f)
        }
        for (view in 0..3) for (colour in 0..3) {
            val q = LudoPlan.quarter(colour, view)
            for (place in 0 until LudoState.HOME - 1) {
                val d = LudoPlan.spot(q, place + 1, 0) - LudoPlan.spot(q, place, 0)
                assertTrue("$colour from $place", maxOf(abs(d.x), abs(d.y)) == 1f)
            }
        }
        // The same square of the loop is the same place on the board, whoever stands there.
        for (a in 0..3) for (b in 0..3) for (p in 0..LudoState.LAST) for (o in 0..LudoState.LAST)
            assertEquals(LudoState.square(a, p) == LudoState.square(b, o), LudoPlan.spot(a, p, 0) == LudoPlan.spot(b, o, 0))
    }

    /** Whole games with every rule on or off: always legal, always end, and are read back as written. */
    @Test fun wholeGamesPlayOut() {
        val random = Random(4)
        repeat(300) { n ->
            val rules = LudoRules(LudoMode.entries[n % 2], n % 3 == 0, n % 5 < 2)
            var s = LudoState.new(rules, 2 + n % 3, first = n % 4, starter = n % 2)
            var steps = 0
            while (!s.isOver) {
                assertEquals(s, LudoCodec.read(LudoCodec.write(s)))
                s = if (s.die == null) s.roll(random.nextInt(1, 7)).state else s.move(s.movable().random(random)).state
                for (t in s.tokens.flatten()) assertTrue(t in LudoState.YARD..LudoState.HOME)
                assertTrue("game $n ends", ++steps < 20_000)
            }
            assertEquals(s, LudoCodec.read(LudoCodec.write(s)))
            assertEquals(s.players, s.ranking().toSet().size)
            assertTrue(s.homeCount(s.ranking().first()) >= rules.mode.goal)
        }
    }

    @Test fun damagedGamesAreRefused() {
        val good = LudoCodec.write(LudoState.new(LudoRules(), 3))
        assertEquals(3, LudoCodec.read(good)?.players)
        for (bad in listOf(
            null, "", "classic", good.replace("classic", "other"), good.replace("0,1,2", "0,0,2"), good.replace("0,1,2", "0,1,9"),
            good.replaceFirst("-1", "57"), good.replaceFirst("-1", "x"), good.replaceFirst("|0|0|0|", "|7|0|0|"),
        )) assertNull(bad, LudoCodec.read(bad))
    }

    @Test fun betterComputersWinMoreAndNoneIsHelpedByTheDice() {
        val random = Random(8)
        fun wins(a: LudoLevel, b: LudoLevel, games: Int = 1_200) = (0 until games).count { n ->
            var s = LudoState.new(LudoRules(), 2, starter = n % 2)
            while (!s.isOver) s = if (s.die == null) s.roll(random.nextInt(1, 7)).state else s.move(LudoAi.choose(s, if (s.turn == 0) a else b, random)).state
            s.finished.first() == 0
        } * 100.0 / games
        val hard = wins(LudoLevel.Hard, LudoLevel.Easy)
        val medium = wins(LudoLevel.Medium, LudoLevel.Easy)
        println("Ludo: Hard beats Easy $hard%, Medium beats Easy $medium%")
        assertTrue("$hard", hard > 58)
        assertTrue("$medium", medium > 53)
    }

    @Test fun theComputerCapturesAndGetsOut() {
        val s = game(listOf(14, 30, -1, -1), listOf(5, -1, -1, -1), yard).roll(4).state
        assertEquals(0, LudoAi.choose(s, LudoLevel.Hard, Random(1)))
        assertTrue(LudoAi.choose(game(listOf(1, -1, -1, -1), yard).roll(6).state, LudoLevel.Hard, Random(1)) > 0)
    }

    @Test fun soundsAreMadeOnlyWhenLudoOpens() {
        assertEquals(Sfx.entries.filter { it.name.startsWith("Ludo") }, LudoGame.sounds)
        assertTrue(LudoGame.sounds.all { it.onDemand })
    }
}
