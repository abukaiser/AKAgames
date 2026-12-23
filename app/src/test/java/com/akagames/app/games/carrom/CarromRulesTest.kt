package com.akagames.app.games.carrom

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class CarromRulesTest {
    private val S = Pieces.STRIKER
    private val Q = Pieces.QUEEN

    /** A match with the board to go with it; [off] have been pocketed already. */
    private class Table(rules: CarromRules, players: Int = 2, off: List<Int> = emptyList(), queen: QueenState = QueenState.OnBoard, turn: Int = 0) {
        val world = CarromWorld.rack(rules.mode.hasQueen, Random(1)).also { w -> off.forEach(w::remove) }
        var match = CarromReferee.newMatch(rules, players, turn).copy(left = listOf(world.count(Pieces.WHITE), world.count(Pieces.BLACK)), queen = queen)

        fun shot(vararg sunk: Int): CarromVerdict {
            sunk.forEach(world::remove)
            return CarromReferee.judge(match, world, sunk.toList()).also { match = it.match }
        }
    }

    private val classic = CarromRules(CarromMode.Classic)

    @Test fun `pocketing your own coin keeps the turn, a miss passes it`() {
        val t = Table(classic)
        val good = t.shot(1)
        assertTrue(good.again)
        assertEquals(listOf(CarromCall.Pocketed), good.calls)
        assertEquals(0, t.match.turn)
        assertEquals(1, t.match.score(0))
        val miss = t.shot()
        assertFalse(miss.again)
        assertEquals(1, t.match.turn)
        assertTrue(t.shot(10, 11).again)
        assertEquals(2, t.match.score(1))
        t.shot()
        assertEquals(0, t.match.turn)
    }

    @Test fun `a rival's coin counts for them and ends the turn`() {
        val t = Table(classic)
        val v = t.shot(12)
        assertEquals(CarromCall.WrongCoin, v.calls.first())
        assertEquals(1, t.match.turn)
        assertEquals(1, t.match.score(1))
        assertEquals(0, v.scored)
        // With one of your own as well, you go on.
        t.match = t.match.copy(turn = 0)
        assertTrue(t.shot(1, 13).again)
        // Strict colours cost a coin too.
        val strict = Table(classic.copy(strictColours = true), off = listOf(1, 2))
        assertEquals(1, strict.shot(12).returned.size)
        assertEquals(8, strict.match.left[0])
    }

    @Test fun `the queen has to be covered in the same turn`() {
        // Covered with the next shot.
        val t = Table(classic)
        val got = t.shot(Q)
        assertEquals(CarromCall.QueenPending, got.calls.first())
        assertTrue(got.again)
        assertEquals(CarromCall.QueenCovered, t.shot(3).calls.first())
        assertEquals(QueenState.CoveredBy0, t.match.queen)
        // Covered with the same shot.
        assertEquals(QueenState.CoveredBy0, Table(classic).shot(Q, 1).match.queen)
        // Not covered: back it goes.
        val missed = Table(classic)
        missed.shot(Q)
        val v = missed.shot()
        assertEquals(CarromCall.QueenReturned, v.calls.first())
        assertEquals(listOf(Q), v.returned)
        assertTrue(missed.world.on[Q])
        assertEquals(QueenState.OnBoard, missed.match.queen)
        assertEquals(1, missed.match.turn)
        // A rival's coin is no cover.
        val wrong = Table(classic)
        wrong.shot(Q)
        assertTrue(CarromCall.QueenReturned in wrong.shot(12).calls)
        // Nor is anything that goes down with the striker.
        val foul = Table(classic)
        foul.shot(Q)
        foul.shot(1, S)
        assertTrue(foul.world.on[Q])
        assertEquals(9, foul.match.left[0])
    }

    @Test fun `tournament rules hold the queen back until your first coin`() {
        val t = Table(classic.copy(queenAfterFirstCoin = true))
        val v = t.shot(Q)
        assertEquals(CarromCall.QueenTooEarly, v.calls.first())
        assertFalse(v.again)
        assertTrue(t.world.on[Q])
        assertEquals(CarromCall.QueenPending, Table(classic.copy(queenAfterFirstCoin = true), off = listOf(1)).shot(Q).calls.first())
    }

    @Test fun `pocketing the striker costs the turn, the shot's coins and one more`() {
        val t = Table(classic, off = listOf(1, 2))
        val v = t.shot(3, S)
        assertEquals(CarromCall.StrikerFoul, v.calls.first())
        assertFalse(v.again)
        assertEquals(1, t.match.turn)
        assertEquals(8, t.match.left[0])
        assertEquals(2, v.returned.size)
        assertEquals(0, v.scored)
        assertFalse("the striker is off the board", t.world.on[S])
    }

    @Test fun `a penalty with nothing to give back is paid later`() {
        val t = Table(classic)
        t.shot(S)
        assertEquals(listOf(1, 0), t.match.owed)
        t.shot()
        val v = t.shot(1)
        assertTrue(CarromCall.PaidDebt in v.calls)
        assertEquals(9, t.match.left[0])
        assertEquals(listOf(0, 0), t.match.owed)
        assertTrue(v.again)
        // Owing more than you have: only what there is comes back.
        val two = Table(classic.copy(foulCoins = 2), off = listOf(1))
        two.shot(S)
        assertEquals(listOf(1, 0), two.match.owed)
    }

    @Test fun `clearing your colour wins once the queen is covered`() {
        val t = Table(classic, off = (1..8).toList() + Q, queen = QueenState.CoveredBy1)
        val v = t.shot(9)
        assertEquals(CarromCall.Win, v.calls.first())
        assertTrue(t.match.isOver)
        assertEquals(0, t.match.winner)
        assertEquals("their nine coins; they had the Queen", 9, t.match.boardPoints())
        assertEquals(12, Table(classic, off = (1..8).toList() + Q, queen = QueenState.CoveredBy0).also { it.shot(9) }.match.boardPoints())
    }

    @Test fun `the last coin comes back while the queen is out`() {
        val t = Table(classic, off = (1..8).toList())
        val v = t.shot(9)
        assertEquals(CarromCall.QueenFirst, v.calls.first())
        assertEquals(1, t.match.left[0])
        assertEquals(1, t.match.turn)
        // The Queen and the last coin together win.
        assertEquals(0, Table(classic, off = (1..8).toList()).shot(Q, 9).match.winner)
        // Sinking the rival's last coin before the Queen is covered gives it back too.
        val other = Table(classic, off = (10..17).toList())
        other.shot(18)
        assertEquals(1, other.match.left[1])
        assertFalse(other.match.isOver)
    }

    @Test fun `sinking the rival's last coin loses, unless yours went with it`() {
        val covered = QueenState.CoveredBy0
        assertEquals(1, Table(classic, off = (10..17).toList() + Q, queen = covered).shot(18).match.winner)
        assertEquals(0, Table(classic, off = (1..8).toList() + (10..17) + Q, queen = covered).shot(18, 9).match.winner)
    }

    @Test fun `disc pool has no queen and ends at a cleared colour`() {
        val t = Table(CarromRules(CarromMode.DiscPool), off = (1..8).toList())
        assertFalse(t.world.on[Q])
        assertEquals(0, t.shot(9).match.winner)
        val foul = Table(CarromRules(CarromMode.DiscPool), off = (1..8).toList())
        foul.shot(9, S)
        assertNull(foul.match.winner)
        assertEquals(2, foul.match.left[0])
    }

    @Test fun `freestyle counts points, any colour, to the target`() {
        val t = Table(CarromRules(CarromMode.Freestyle))
        assertTrue(t.shot(1, 10).again)
        assertEquals(30, t.match.score(0))
        assertTrue(t.shot(Q).again)
        assertEquals(80, t.match.score(0))
        val foul = t.shot(2, 3, S)
        assertFalse(foul.again)
        assertEquals(70, t.match.score(0))
        assertEquals(setOf(2, 3), foul.returned.toSet())
        t.shot(S)
        assertEquals("never below nothing", 0, t.match.score(1))
        assertEquals(0, t.shot(2, 3, 11).match.winner)
        assertEquals(120, t.match.score(0))
        assertTrue(t.match.isOver)
    }

    @Test fun `freestyle with an empty board goes to the higher score or is drawn`() {
        val rules = CarromRules(CarromMode.Freestyle)
        fun last(points: List<Int>): CarromVerdict {
            val t = Table(rules, off = (1 until Pieces.COUNT).filter { it != 10 })
            t.match = t.match.copy(points = points)
            return t.shot(10)
        }
        assertEquals(1, last(listOf(20, 100)).match.winner)
        val draw = last(listOf(90, 100))
        assertNull(draw.match.winner)
        assertTrue(draw.match.isOver)
        assertEquals(CarromCall.Draw, draw.calls.first())
    }

    @Test fun `four players take turns round the board and partners share a colour`() {
        val t = Table(classic, players = 4)
        assertEquals(listOf(0, 1, 2, 3), (0..3).map { t.match.side(it) })
        assertEquals(listOf(0, 2), (0..1).map { Table(classic).match.side(it) })
        t.shot(); assertEquals(1, t.match.turn)
        assertTrue(t.shot(10).again)
        assertEquals("the pair's score", 1, t.match.score(1))
        t.shot(); assertEquals(2, t.match.turn)
        assertTrue(t.shot(1).again)
        t.shot(); assertEquals(3, t.match.turn)
        assertTrue(t.shot(11).again)
        assertEquals(2, t.match.score(1))
        t.shot(); assertEquals(0, t.match.turn)
    }

    @Test fun `the striker stays on the base line and off the coins`() {
        val w = CarromWorld()
        val c = CarromBoard.CENTRE
        assertTrue(CarromReferee.canPlace(w, 0, c))
        assertTrue(CarromReferee.canPlace(w, 0, c + CarromBoard.BASE_REACH))
        assertFalse(CarromReferee.canPlace(w, 0, c + CarromBoard.BASE_REACH + 1))
        w.put(1, c, CarromBoard.BASE_Y)
        assertFalse(CarromReferee.canPlace(w, 0, c + 20))
        assertTrue("the other side is free", CarromReferee.canPlace(w, 2, c + 20))
        assertEquals(CarromBoard.COIN_R + CarromBoard.STRIKER_R, CarromReferee.nearestPlace(w, 0, c + 20)!! - c, 1.0)
        val m = CarromReferee.newMatch(classic)
        assertFalse(CarromReferee.isLegal(m, w, CarromShot(c, 0.0, 0.5)))
        assertFalse(CarromReferee.isLegal(m, w, CarromShot(c + 100, Double.NaN, 0.5)))
        assertFalse(CarromReferee.isLegal(m, w, CarromShot(c + 100, 0.0, 1.5)))
        assertTrue(CarromReferee.isLegal(m, w, CarromShot(c + 100, 0.0, 0.5)))
        assertFalse(CarromReferee.isLegal(m.copy(isOver = true), w, CarromShot(c + 100, 0.0, 0.5)))
    }
}
