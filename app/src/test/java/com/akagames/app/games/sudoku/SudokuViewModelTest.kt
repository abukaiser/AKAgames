package com.akagames.app.games.sudoku

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.akagames.app.FakeRecordStore
import com.akagames.app.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.random.Random

@OptIn(ExperimentalCoroutinesApi::class)
class SudokuViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    /** Creates the view model in a store that is cleared afterwards, so its clock never outlives the test. */
    private inline fun withVm(records: FakeRecordStore, seed: Int, block: (SudokuViewModel) -> Unit) {
        val store = ViewModelStore()
        val vm = ViewModelProvider.create(
            store,
            viewModelFactory { initializer { SudokuViewModel(records, Random(seed)) } },
        )[SudokuViewModel::class]
        try {
            block(vm)
        } finally {
            store.clear()
        }
    }

    @Test fun `clock runs, pauses and resumes on the next move`() = runTest(main.dispatcher) {
        withVm(FakeRecordStore(), 1) { vm ->
            advanceTimeBy(3_500)
            assertEquals(3, vm.state.value.seconds)
            vm.pause()
            assertFalse(vm.isClockRunning)
            advanceTimeBy(5_000)
            assertEquals(3, vm.state.value.seconds)
            vm.onCellTapped(0)
            advanceTimeBy(2_500)
            assertEquals(5, vm.state.value.seconds)
            vm.restart()
            assertEquals(0, vm.state.value.seconds)
            vm.restart(SudokuDifficulty.Hard)
            assertEquals(SudokuDifficulty.Hard, vm.state.value.game.difficulty)
        }
    }

    @Test fun `solving stops the clock and saves the time for that difficulty`() = runTest(main.dispatcher) {
        val records = FakeRecordStore()
        withVm(records, 2) { vm ->
            advanceTimeBy(10_500)
            val game = vm.state.value.game
            for (i in 0 until 81) if (game.givens[i] == 0) {
                vm.onCellTapped(i)
                vm.onDigit(game.solution[i])
            }
            runCurrent()
            assertTrue(vm.state.value.game.isSolved)
            assertEquals(listOf("sudoku_easy" to 10), records.submissions)
            assertTrue(vm.state.value.newBest)
            assertEquals("sudoku", records.lastPlayed)
            assertFalse(vm.isClockRunning)
            advanceTimeBy(5_000)
            assertEquals(10, vm.state.value.seconds)
        }
    }

    @Test fun `three mistakes stop the clock`() = runTest(main.dispatcher) {
        withVm(FakeRecordStore(), 4) { vm ->
            val game = vm.state.value.game
            val i = game.givens.indexOfFirst { it == 0 }
            vm.onCellTapped(i)
            (1..9).filter { it != game.solution[i] }.take(3).forEach { d -> vm.onErase(); vm.onDigit(d) }
            assertTrue(vm.state.value.game.isLost)
            assertFalse(vm.isClockRunning)
            vm.resume()
            assertFalse(vm.isClockRunning)
        }
    }
}
