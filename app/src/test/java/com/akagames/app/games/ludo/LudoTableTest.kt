package com.akagames.app.games.ludo

import com.akagames.app.FakeRecordStore
import com.akagames.app.games.spades.SpadesPlayers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** One table on one phone, on a clock the test turns. */
@OptIn(ExperimentalCoroutinesApi::class)
class LudoTableTest {
    private val you = SpadesPlayers.you("Abu")

    private fun TestScope.table(vararg dice: Int, seats: Int = 2, computer: Boolean = false, link: LudoLink? = null): LudoTable {
        val rolls = dice.iterator()
        return LudoTable(backgroundScope, Random(3), link).also { t ->
            t.dice = { if (rolls.hasNext()) rolls.next() else 1 }
            t.start(LudoRules(), if (computer) LudoTable.computerSeats(you, seats, Random(1)) else LudoTable.phoneSeats(you, seats), 0, LudoLevel.Medium)
            runCurrent()
        }
    }

    @Test fun aTurnIsRolledChosenAndWalked() = runTest {
        val t = table(6, 3, 5)
        assertTrue(t.ui.value.canRoll)
        assertFalse("nothing to move yet", t.move(0))
        assertTrue(t.roll())
        runCurrent()
        assertEquals(LudoPhase.Rolling, t.ui.value.phase)
        assertFalse("one roll at a time", t.roll())
        advanceTimeBy(t.pace.roll + 1)
        // Four tokens in the yard are one and the same move, so it goes by itself.
        advanceTimeBy(t.pace.hop + 1)
        assertEquals(LudoPhase.Moving, t.ui.value.phase)
        advanceTimeBy(t.pace.hop + 1)
        assertEquals(0, t.ui.value.state.tokens[0][0])
        assertTrue("a six rolls again", t.roll())
        advanceTimeBy(5_000)
        assertEquals("moved by itself", 3, t.ui.value.state.tokens[0][0])
        assertEquals("the other one's turn", 1, t.ui.value.state.turn)
        assertTrue(t.roll())
        advanceTimeBy(t.pace.roll + 1)
        assertEquals(LudoOutcome.NoMove, t.ui.value.outcome)
        assertEquals(LudoPhase.Showing, t.ui.value.phase)
        advanceTimeBy(5_000)
        assertEquals(0, t.ui.value.state.turn)
    }

    @Test fun nothingMovesByItselfWhenThatIsOff() = runTest {
        val t = table(6, 2)
        t.auto = false
        t.roll(); advanceTimeBy(60_000)
        assertTrue(t.ui.value.canMove)
        assertFalse(t.move(7))
        assertTrue(t.move(3)); advanceTimeBy(5_000)
        assertEquals(0, t.ui.value.state.tokens[0][3])
    }

    @Test fun theComputerPlaysItsTurnsAndWaitsWhilePaused() = runTest {
        val t = table(1, 6, 2, computer = true)
        t.roll(); advanceTimeBy(t.pace.roll + t.pace.note + 10)
        assertEquals(1, t.ui.value.state.turn)
        t.pause()
        val before = t.ui.value.state
        advanceTimeBy(60_000)
        assertEquals("paused", before, t.ui.value.state)
        t.resume(); advanceTimeBy(10_000)
        assertEquals(2, t.ui.value.state.tokens[1].max())
        assertTrue(t.ui.value.canRoll)
    }

    @Test fun aGameIsSavedAndCarriedOnExactly() = runTest {
        val t = table(6, 5, computer = true, seats = 4)
        assertNull("nothing played yet", t.snapshot())
        t.roll(); advanceTimeBy(5_000)
        val save = t.snapshot()!!
        val back = LudoSave.read(save.write(), you)
        assertEquals(save, back)
        assertEquals("Classic, 4 players vs computer", save.about())
        val other = table()
        other.restore(back!!); runCurrent()
        assertEquals(save.state, other.ui.value.state)
        assertTrue(other.ui.value.canRoll)
        assertNull(LudoSave.read(save.write() + ("seats" to "a,b"), you))
        assertNull(LudoSave.read(save.write() - "game", you))
    }

    @Test fun oncePeopleAreDoneTheGameEndsAndTheNextStarts() = runTest {
        val t = table(1, computer = true, seats = 4)
        val s = LudoState.new(LudoRules(), 4).copy(tokens = listOf(listOf(55, 56, 56, 56), listOf(3, -1, -1, -1), List(4) { -1 }, listOf(20, -1, -1, -1)), step = 9)
        t.restore(LudoSave(s, t.ui.value.seats, LudoLevel.Easy, 0)); runCurrent()
        t.roll(); advanceTimeBy(10_000)
        assertEquals("no watching three computers", LudoPhase.Over, t.ui.value.phase)
        assertEquals(listOf(0, 3, 1, 2), t.ui.value.state.ranking())
        assertNull(t.snapshot())
        t.rematch(); runCurrent()
        assertEquals(1, t.ui.value.state.turn)
        assertFalse(t.ui.value.state.isOver)
    }

    @Test fun winsAndCapturesAreCounted() = runTest {
        val records = FakeRecordStore()
        var stored: String? = null
        val t = countedTable(backgroundScope, Random(1), records, LudoStatsStore({ stored }, { stored = it }))
        val dice = listOf(4, 1).iterator()
        t.dice = { if (dice.hasNext()) dice.next() else 1 }
        val s = LudoState(LudoRules(LudoMode.Quick), listOf(0, 1), listOf(listOf(56, 55, 14, -1), listOf(5, -1, -1, -1)), step = 5)
        t.restore(LudoSave(s, LudoTable.computerSeats(you, 2, Random(1)), LudoLevel.Easy, 0)); runCurrent()
        t.roll(); advanceTimeBy(5_000)
        assertEquals("only that token could move 4", LudoState.YARD, t.ui.value.state.tokens[1][0])
        t.roll(); advanceTimeBy(1_000)
        assertTrue(t.move(1)); advanceTimeBy(5_000)
        assertEquals(LudoStats(played = 1, won = 1, streak = 1, bestStreak = 1, captures = 1, home = 1), LudoStats.parse(stored))
        assertEquals(1, records.bests["ludo"])
        // People sharing a phone don't count.
        t.start(LudoRules(LudoMode.Quick), LudoTable.phoneSeats(you, 2), 0, LudoLevel.Easy)
        t.restore(LudoSave(s, LudoTable.phoneSeats(you, 2), LudoLevel.Easy, 0)); runCurrent()
        t.roll(); advanceTimeBy(5_000); t.move(1); advanceTimeBy(5_000)
        assertEquals(1, LudoStats.parse(stored).played)
    }

    @Test fun yourGameCountsOnceYouAreHomeWhileFriendsPlayOn() = runTest {
        val records = FakeRecordStore()
        var stored: String? = null
        val t = countedTable(backgroundScope, Random(1), records, LudoStatsStore({ stored }, { stored = it }))
        t.dice = { 1 }
        val seats = LudoTable.computerSeats(you, 3, Random(1)).mapIndexed { i, s -> if (i == 0) s else s.copy(by = LudoBy.Away) }
        val s = LudoState.new(LudoRules(), 3).copy(tokens = listOf(listOf(55, 56, 56, 56), listOf(3, -1, -1, -1), listOf(4, -1, -1, -1)), turn = 0, step = 9)
        t.restore(LudoSave(s, seats, LudoLevel.Easy, 0)); runCurrent()
        t.roll(); advanceTimeBy(5_000)
        assertFalse("the friends play on", t.ui.value.state.isOver)
        assertEquals(1, LudoStats.parse(stored).played)
        assertEquals(1, records.bests["ludo"])
    }

    @Test fun aFriendWhoDroppedOutKeepsTheGameGoing() = runTest {
        val t = table(1, computer = true, seats = 3)
        val seats = t.ui.value.seats.mapIndexed { i, s -> if (i == 1) s.copy(connected = false) else s }
        val s = LudoState.new(LudoRules(), 3).copy(tokens = listOf(listOf(55, 56, 56, 56), listOf(3, -1, -1, -1), listOf(4, -1, -1, -1)), turn = 0, step = 9)
        t.restore(LudoSave(s, seats, LudoLevel.Easy, 0)); runCurrent()
        t.roll(); advanceTimeBy(3_000)
        assertFalse("they may be back", t.ui.value.state.isOver)
    }

    @Test fun aFriendWhoTakesTooLongIsPlayedFor() = runTest {
        val t = table(6, 1)
        t.turnMillis = 1_000
        t.start(LudoRules(), LudoTable.phoneSeats(you, 2), 0, LudoLevel.Easy)
        advanceTimeBy(6_000)
        assertTrue(t.ui.value.state.step >= 2)
    }

    @Test fun emojiShowAndCantBeSprayed() = runTest {
        val t = table(computer = true)
        val seen = mutableListOf<LudoEmote>()
        t.emotes.onEach { seen += it }.launchIn(backgroundScope)
        runCurrent()
        assertTrue(t.emote(LudoEmote.PARTY))
        assertFalse(t.emote(LudoEmote.PARTY))
        assertFalse(t.showEmote(LudoEmote(1, 99)))
        runCurrent()
        assertEquals(listOf(LudoEmote(0, LudoEmote.PARTY)), seen)
        assertNull("people sharing a phone have no use for them", table().ui.value.mySeat)
    }
}
