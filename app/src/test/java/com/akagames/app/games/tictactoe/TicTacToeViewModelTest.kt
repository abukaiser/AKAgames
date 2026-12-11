package com.akagames.app.games.tictactoe

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.akagames.app.FakeRecordStore
import com.akagames.app.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.random.Random

@OptIn(ExperimentalCoroutinesApi::class)
class TicTacToeViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private fun vm() = TicTacToeViewModel(FakeRecordStore(), Random(3))

    @Test fun `computer replies after a delay and blocks input meanwhile`() = runTest(main.dispatcher) {
        val vm = vm()
        vm.onCellTapped(4)
        assertTrue(vm.state.value.computerThinking)
        vm.onCellTapped(0) // ignored: computer's turn
        assertEquals(1, vm.state.value.board.moveCount)
        advanceTimeBy(TicTacToeViewModel.COMPUTER_DELAY_MS + 1)
        assertFalse(vm.state.value.computerThinking)
        assertEquals(2, vm.state.value.board.moveCount)
        assertEquals(Mark.X, vm.state.value.board.toMove)
    }

    @Test fun `restart cancels a pending computer move`() = runTest(main.dispatcher) {
        val vm = vm()
        vm.onCellTapped(4)
        vm.restart()
        advanceUntilIdle()
        assertEquals(0, vm.state.value.board.moveCount)
        assertFalse(vm.state.value.computerThinking)
    }

    @Test fun `leaving the screen cancels a pending computer move`() = runTest(main.dispatcher) {
        val store = ViewModelStore()
        val vm = ViewModelProvider.create(store, viewModelFactory { initializer { vm() } })[TicTacToeViewModel::class]
        vm.onCellTapped(4)
        store.clear()
        advanceUntilIdle()
        assertEquals(1, vm.state.value.board.moveCount)
    }

    @Test fun `two player mode alternates without a computer`() = runTest(main.dispatcher) {
        val vm = vm()
        vm.setMode(TicTacToeMode.TwoPlayers)
        listOf(0, 3, 1, 4, 2).forEach(vm::onCellTapped)
        runCurrent()
        assertEquals(Mark.X, vm.state.value.board.winner)
        assertFalse(vm.state.value.roundActive)
    }

    @Test fun `mode can only change before the first move or after the round`() = runTest(main.dispatcher) {
        val vm = vm()
        vm.setMode(TicTacToeMode.TwoPlayers)
        vm.onCellTapped(0)
        vm.setMode(TicTacToeMode.VsComputer)
        assertEquals(TicTacToeMode.TwoPlayers, vm.state.value.mode)
    }
}
