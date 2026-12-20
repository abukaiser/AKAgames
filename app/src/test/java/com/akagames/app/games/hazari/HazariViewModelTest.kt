package com.akagames.app.games.hazari

import com.akagames.app.FakeRecordStore
import com.akagames.app.MainDispatcherRule
import com.akagames.app.games.spades.SpadesPlayers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.random.Random

@OptIn(ExperimentalCoroutinesApi::class)
class HazariViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private class MemorySaver : HazariSaver {
        var values: Map<String, String>? = null
        var about: String? = null
        override fun save(values: Map<String, String>, about: String) { this.values = values; this.about = about }
        override fun clear() { values = null; about = null }
    }

    private val fast = HazariTiming(arrangeMillis = 30, playMillis = 10, collectMillis = 20)

    private fun model(records: FakeRecordStore = FakeRecordStore(), saver: HazariSaver? = null, seed: Int = 1) =
        HazariViewModel(records, Random(seed), saver, compute = main.dispatcher, saveDelayMillis = 10).also { it.setTiming(fast) }

    private fun TestScope.step(ms: Long = 100) {
        advanceTimeBy(ms)
        runCurrent()
    }

    private val you = SpadesPlayers.you("Mitu")

    @Test fun aMatchStartsWithYourCardsToArrange() = runTest(main.dispatcher) {
        val vm = model()
        vm.start(you, vm.pickOpponents(), HazariLevel.Easy, 500, 0)
        step()
        val ui = vm.ui.value
        val g = ui.game!!
        assertEquals(HazariPhase.Arranging, g.phase)
        assertEquals(13, ui.draft.hand.size)
        assertEquals(g.hands[0].toSet(), ui.draft.hand.toSet())
        assertEquals("Mitu", ui.name(0))
        assertEquals(4, ui.seats.size)
        assertTrue(ui.seats.drop(1).all { it.computer })
        assertFalse(ui.draft.valid)
        // UP does nothing until all 13 cards are placed in a legal order.
        vm.up()
        step()
        assertFalse(vm.game!!.locked[0])
        // The computer players lock their groups on their own.
        step(2_000)
        assertTrue((1..3).all { vm.game!!.locked[it] })
        assertEquals(HazariPhase.Arranging, vm.game!!.phase)
    }

    @Test fun tapToMoveUndoAndAutoArrange() = runTest(main.dispatcher) {
        val vm = model()
        vm.start(you, vm.pickOpponents(), HazariLevel.Easy, 1000, 0)
        step()
        val first = vm.ui.value.draft.tray.first()
        vm.tapCard(first)
        vm.tapZone(0)
        assertEquals(listOf(first), vm.ui.value.draft.groups[0])
        assertTrue(vm.ui.value.canUndo)
        vm.undo()
        assertTrue(vm.ui.value.draft.groups[0].isEmpty())
        assertFalse(vm.ui.value.canUndo)

        vm.autoArrange()
        step()
        val d = vm.ui.value.draft
        assertTrue(d.valid)
        assertEquals(HazariAi.suggest(vm.game!!.hands[0]), d.arrangement)
        vm.hint()
        step()
        assertTrue(vm.ui.value.hintMatches)
        vm.up()
        step()
        assertTrue(vm.game!!.locked[0])
    }

    @Test fun aWholeMatchIsPlayedSavedAndCounted() = runTest(main.dispatcher) {
        val records = FakeRecordStore()
        val saver = MemorySaver()
        val vm = model(records, saver, seed = 7)
        vm.autoPlayMine = true
        vm.autoArrangePreference = true
        vm.start(you, vm.pickOpponents(), HazariLevel.Medium, 500, 0)
        var steps = 0
        var sawSave = false
        while (vm.game!!.phase != HazariPhase.MatchOver && steps++ < 5_000) {
            val ui = vm.ui.value
            val g = ui.game
            if (g != null && g.phase == HazariPhase.Arranging && !g.locked[0] && ui.draft.valid) vm.up()
            if (g?.phase == HazariPhase.DealOver) vm.nextDeal()
            step()
            if (saver.values != null) sawSave = true
        }
        val end = vm.game!!
        assertEquals(HazariPhase.MatchOver, end.phase)
        assertTrue(sawSave)
        // The finished match isn't kept to resume.
        assertNull(saver.values)
        step()
        val won = HazariRules.YOU in end.winners
        assertEquals(if (won) 1 else null, records.bests[HazariGame.ID])
        assertEquals(HazariGame.ID, records.lastPlayed)
    }

    @Test fun aSavedMatchResumesWhereItWas() = runTest(main.dispatcher) {
        val saver = MemorySaver()
        val vm = model(saver = saver, seed = 3)
        val opponents = vm.pickOpponents()
        vm.start(you, opponents, HazariLevel.Expert, 1000, 90)
        step(2_000)
        // Half-built groups are kept too.
        val card = vm.ui.value.draft.tray.first()
        vm.tapCard(card)
        vm.tapZone(2)
        vm.flushSave()
        val values = saver.values!!
        assertTrue(saver.about!!.isNotBlank())
        val saved = vm.game!!

        val again = model(saver = MemorySaver(), seed = 99)
        assertTrue(again.resume(values, you))
        step()
        assertEquals(saved.hands, again.game!!.hands)
        assertEquals(saved.locked, again.game!!.locked)
        assertEquals(opponents.map { it.id }, again.ui.value.seats.drop(1).map { it.player.id })
        assertEquals(listOf(card), again.ui.value.draft.groups[2])
        assertNotNull(again.ui.value.timerEndsAt)

        assertFalse(model().resume(values + ("hand0" to "nonsense"), you))
        assertFalse(model().resume(emptyMap(), you))
    }

    @Test fun whenTimeRunsOutYourGroupsAreLockedForYou() = runTest(main.dispatcher) {
        val vm = model(seed = 5)
        vm.start(you, vm.pickOpponents(), HazariLevel.Easy, 1000, 60)
        step()
        assertFalse(vm.game!!.locked[0])
        step(61_000)
        val g = vm.game!!
        assertTrue(g.locked[0] || g.phase != HazariPhase.Arranging)
        assertTrue(HazariArrangements.isValid(g.hands[0] + g.history.flatMap { r -> r.plays.filter { it.seat == 0 }.flatMap { it.cards } } + g.table.filter { it.seat == 0 }.flatMap { it.cards }, g.arrangements[0]!!))
    }
}
