package com.akagames.app.games.spades

import com.akagames.app.FakeRecordStore
import com.akagames.app.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.random.Random

@OptIn(ExperimentalCoroutinesApi::class)
class SpadesViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    @Test fun `computer seats act until it is your turn`() = runTest(main.dispatcher) {
        val vm = SpadesViewModel(FakeRecordStore(), Random(1))
        advanceUntilIdle()
        val s = vm.state.value.game
        assertFalse(vm.isBusy)
        assertEquals(SpadesPhase.Bidding, s.phase)
        assertEquals(SpadesRules.YOU, s.turn)
        // Everyone before you has bid.
        var seat = SpadesRules.next(s.dealer)
        while (seat != SpadesRules.YOU) { assertTrue(s.bids[seat] != null); seat = SpadesRules.next(seat) }
        // Illegal input is ignored.
        vm.play(s.hands[0].first())
        assertEquals(s, vm.state.value.game)
    }

    @Test fun `a whole game can be played through the view model`() = runTest(main.dispatcher) {
        val records = FakeRecordStore()
        var won = false
        for (seed in 1..6) {
            val vm = SpadesViewModel(records, Random(seed))
            var guard = 0
            while (vm.state.value.game.phase != SpadesPhase.GameOver) {
                check(guard++ < 2_000)
                advanceUntilIdle()
                val g = vm.state.value.game
                when {
                    g.phase == SpadesPhase.HandOver -> vm.nextHand()
                    g.phase == SpadesPhase.Bidding && g.turn == SpadesRules.YOU -> vm.bid(SpadesAi.bid(g, SpadesRules.YOU))
                    g.phase == SpadesPhase.Playing && g.turn == SpadesRules.YOU -> vm.play(SpadesAi.choose(g, SpadesRules.YOU))
                }
            }
            advanceUntilIdle()
            if (vm.state.value.game.winner == 0) {
                won = true
                assertTrue(vm.state.value.wins != null)
            }
        }
        assertTrue("you won at least one of six games", won)
        assertTrue((records.bests["spades"] ?: 0) >= 1)
        assertEquals("spades", records.lastPlayed)
    }

    @Test fun `restart deals a new game to the chosen target`() = runTest(main.dispatcher) {
        val vm = SpadesViewModel(FakeRecordStore(), Random(3))
        advanceUntilIdle()
        vm.restart(500)
        advanceUntilIdle()
        assertEquals(500, vm.state.value.game.target)
        assertEquals(1, vm.state.value.game.handNumber)
    }
}
