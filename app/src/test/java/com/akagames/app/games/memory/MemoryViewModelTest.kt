package com.akagames.app.games.memory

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
class MemoryViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    @Test fun `mismatch is hidden after the delay`() = runTest(main.dispatcher) {
        val vm = MemoryViewModel(FakeRecordStore(), Random(1))
        val cards = vm.state.value.game.cards
        val other = cards.indices.first { cards[it].symbol != cards[0].symbol }
        vm.onCardTapped(0)
        vm.onCardTapped(other)
        assertTrue(vm.state.value.game.locked)
        advanceTimeBy(MemoryViewModel.MISMATCH_DELAY_MS - 10)
        assertTrue(vm.state.value.game.cards[0].faceUp)
        advanceTimeBy(20)
        assertFalse(vm.state.value.game.locked)
        assertFalse(vm.state.value.game.cards[0].faceUp)
    }

    @Test fun `restart during the mismatch delay leaves the new board untouched`() = runTest(main.dispatcher) {
        val vm = MemoryViewModel(FakeRecordStore(), Random(1))
        val cards = vm.state.value.game.cards
        vm.onCardTapped(0)
        vm.onCardTapped(cards.indices.first { cards[it].symbol != cards[0].symbol })
        vm.restart()
        vm.onCardTapped(5)
        advanceUntilIdle()
        assertTrue("first card of the new round stays face up", vm.state.value.game.cards[5].faceUp)
        assertEquals(0, vm.state.value.game.moves)
    }

    @Test fun `completed round is submitted as a lower-is-better record`() = runTest(main.dispatcher) {
        val store = FakeRecordStore()
        val vm = MemoryViewModel(store, Random(9))
        while (!vm.state.value.game.isComplete) {
            val g = vm.state.value.game
            val a = g.cards.indices.first { !g.cards[it].matched }
            val b = g.cards.indices.first { it != a && g.cards[it].symbol == g.cards[a].symbol }
            vm.onCardTapped(a); vm.onCardTapped(b)
        }
        advanceUntilIdle()
        assertEquals(listOf(MemoryMatchGame.ID to 8), store.submissions)
        assertTrue(vm.state.value.newBest)
        assertEquals(MemoryMatchGame.ID, store.lastPlayed)
    }
}
