package com.akagames.app.games.spades

import com.akagames.app.FakeRecordStore
import com.akagames.app.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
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
        val firstTable = vm.state.value.players
        vm.restart(500)
        advanceUntilIdle()
        assertEquals(500, vm.state.value.game.target)
        assertEquals(1, vm.state.value.game.handNumber)
        // A new game seats new players; you stay "You".
        assertEquals("You", vm.state.value.name(0))
        assertTrue(vm.state.value.players != firstTable)
    }

    @Test fun `the target applies at once before you bid, and otherwise from the next game`() = runTest(main.dispatcher) {
        val vm = SpadesViewModel(FakeRecordStore(), Random(5))
        advanceUntilIdle()
        val deal = vm.state.value.deal
        vm.setTarget(200)
        advanceUntilIdle()
        assertEquals(200, vm.state.value.game.target)
        assertEquals(deal + 1, vm.state.value.deal)
        vm.bid(SpadesAi.bid(vm.state.value.game, SpadesRules.YOU))
        advanceUntilIdle()
        vm.setTarget(500)
        assertEquals(200, vm.state.value.game.target)
        vm.restart()
        advanceUntilIdle()
        assertEquals(500, vm.state.value.game.target)
    }

    @Test fun `game speed sets how long the other seats think`() = runTest(main.dispatcher) {
        val vm = SpadesViewModel(FakeRecordStore(), Random(1))
        vm.setSpeed(SpadesSpeed.Quick.thinkMillis, SpadesSpeed.Quick.trickMillis)
        assertEquals(SpadesSpeed.Quick.thinkMillis, vm.thinkMillis)
        assertEquals(SpadesSpeed.Quick.trickMillis, vm.trickMillis)
        advanceUntilIdle()
        assertEquals(SpadesRules.YOU, vm.state.value.game.turn)
    }

    @Test fun `sounds follow the table`() {
        val g = SpadesRules.newGame(Random(2))
        val ui = SpadesUiState(g)
        // A new deal only shuffles.
        assertEquals(listOf(com.akagames.app.sound.Sfx.Deal), spadesSounds(ui, ui.copy(deal = 1)))
        // A bid; then your turn comes round.
        val bid = SpadesRules.bid(g, g.turn, 3)
        val sounds = spadesSounds(ui, ui.copy(game = bid))
        assertTrue(com.akagames.app.sound.Sfx.Bid in sounds)
        assertEquals(bid.turn == SpadesRules.YOU, com.akagames.app.sound.Sfx.YourTurn in sounds)
    }

    @Test fun `settings fall back to defaults`() {
        assertEquals(SpadesSettings(), SpadesSettings.from(emptyMap()))
        val s = SpadesSettings.from(mapOf("speed" to "Quick", "target" to "500", "bidhint" to "off"))
        assertEquals(SpadesSpeed.Quick, s.speed)
        assertEquals(500, s.target)
        assertEquals(false, s.bidHint)
        assertEquals(SpadesRules.DEFAULT_TARGET, SpadesSettings.from(mapOf("target" to "250")).target)
    }
}
