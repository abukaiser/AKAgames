package com.akagames.app.games.eggcatcher

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.akagames.app.FakeRecordStore
import com.akagames.app.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.random.Random

@OptIn(ExperimentalCoroutinesApi::class)
class EggViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private inline fun TestScope.withVm(records: FakeRecordStore = FakeRecordStore(), block: (EggViewModel, ViewModelStore) -> Unit) {
        val store = ViewModelStore()
        val clock = DelayFrames { currentTime }
        val vm = ViewModelProvider.create(store, viewModelFactory { initializer { EggViewModel(records, Random(1), clock) } })[EggViewModel::class]
        try {
            block(vm, store)
        } finally {
            store.clear()
        }
    }

    private val EggViewModel.game get() = state.value.game

    /** Follows the eggs until the score is [score]. */
    private fun TestScope.catchUntil(vm: EggViewModel, score: Int) {
        while (vm.game.score < score) {
            vm.game.eggs.filter { it.live }.maxByOrNull { it.progress }?.let { vm.move(it.lane) }
            advanceTimeBy(16)
        }
    }

    @Test fun `a round counts down, plays in real time, pauses and resumes`() = runTest(main.dispatcher) {
        withVm { vm, _ ->
            advanceTimeBy(1_000)
            assertFalse(vm.isLoopRunning)
            vm.play(EggMode.B)
            advanceTimeBy(1_000)
            assertEquals(EggStatus.Ready, vm.game.status)
            catchUntil(vm, 3)
            val t = vm.game.time
            advanceTimeBy(1_000)
            assertEquals(t + 1f, vm.game.time, 0.05f)
            vm.pause()
            assertFalse(vm.isLoopRunning)
            val paused = vm.game
            assertEquals(EggStatus.Paused, paused.status)
            vm.move(Lane.UpperRight)
            vm.move(Lane.UpperLeft)
            advanceTimeBy(5_000)
            assertEquals(paused, vm.game)
            vm.resume()
            advanceTimeBy(500)
            // The time spent paused is not caught up.
            assertEquals(paused.time + 0.5f, vm.game.time, 0.06f)
        }
    }

    @Test fun `restart begins the same mode from nothing`() = runTest(main.dispatcher) {
        withVm { vm, _ ->
            vm.play(EggMode.B)
            catchUntil(vm, 5)
            vm.restart()
            assertEquals(EggRules.newGame(EggMode.B), vm.game)
            advanceTimeBy(3_000)
            assertTrue(vm.isLoopRunning)
            assertEquals(EggStatus.Playing, vm.game.status)
        }
    }

    @Test fun `going to the menu or leaving the game stops the loop`() = runTest(main.dispatcher) {
        withVm { vm, store ->
            vm.play(EggMode.A)
            advanceTimeBy(4_000)
            vm.leave()
            assertFalse(vm.isLoopRunning)
            assertEquals(EggRules.newGame(EggMode.A), vm.game)
            vm.play(EggMode.A)
            advanceTimeBy(4_000)
            store.clear()
            runCurrent()
            val left = vm.game
            advanceTimeBy(4_000)
            assertEquals(left, vm.game)
            assertFalse(vm.isLoopRunning)
        }
    }

    @Test fun `game over stops the loop and each mode saves its own best`() = runTest(main.dispatcher) {
        val records = FakeRecordStore()
        withVm(records) { vm, _ ->
            for ((mode, id) in listOf(EggMode.A to "eggcatcher", EggMode.B to "eggcatcher_b")) {
                vm.play(mode)
                catchUntil(vm, 7)
                advanceTimeBy(120_000)
                runCurrent()
                assertTrue(vm.game.isOver)
                assertFalse(vm.isLoopRunning)
                assertTrue(vm.state.value.newBest)
                assertEquals(id to vm.game.score, records.submissions.last())
                // A lower score afterwards is not a new best.
                records.bests[id] = 999
                vm.restart()
                catchUntil(vm, 1)
                advanceTimeBy(120_000)
                runCurrent()
                assertTrue(vm.game.isOver)
                assertFalse(vm.state.value.newBest)
                assertEquals(999, records.bests[id])
            }
            assertEquals("eggcatcher", records.lastPlayed)
        }
    }

    @Test fun `leaving the app during the last egg's fall goes straight to the result`() = runTest(main.dispatcher) {
        withVm { vm, _ ->
            vm.play(EggMode.B)
            while (!vm.game.isOver) advanceTimeBy(16)
            vm.pause()
            assertFalse(vm.isLoopRunning)
            assertTrue(vm.game.isOver)
            assertTrue(vm.game.overAge >= EggRules.OVER_SECONDS)
        }
    }

    @Test fun `the best line names the modes`() {
        assertEquals(null, EggCatcherGame.bestSummary(emptyMap()))
        assertEquals("Best: Game A 120", EggCatcherGame.bestSummary(mapOf("eggcatcher" to 120)))
        assertEquals("Best: Game A 120 · Game B 80", EggCatcherGame.bestSummary(mapOf("eggcatcher" to 120, "eggcatcher_b" to 80)))
    }
}
