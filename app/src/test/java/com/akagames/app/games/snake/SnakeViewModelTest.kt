package com.akagames.app.games.snake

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
class SnakeViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private val tick = SnakeRules.START_TICK_MS

    @Test fun `nothing moves before Start`() = runTest(main.dispatcher) {
        val vm = SnakeViewModel(FakeRecordStore(), Random(1))
        val head = vm.state.value.game.head
        advanceTimeBy(tick * 5)
        assertEquals(head, vm.state.value.game.head)
        assertFalse(vm.isLoopRunning)
    }

    @Test fun `loop advances one cell per tick once started`() = runTest(main.dispatcher) {
        val vm = SnakeViewModel(FakeRecordStore(), Random(1))
        val head = vm.state.value.game.head
        vm.start()
        advanceTimeBy(tick + 1)
        assertEquals(head.x + 1, vm.state.value.game.head.x)
    }

    @Test fun `pause stops the loop and resume continues`() = runTest(main.dispatcher) {
        val vm = SnakeViewModel(FakeRecordStore(), Random(1))
        vm.start()
        advanceTimeBy(tick + 1)
        vm.pause()
        val paused = vm.state.value.game
        assertEquals(SnakeStatus.Paused, paused.status)
        advanceTimeBy(tick * 10)
        assertEquals(paused.head, vm.state.value.game.head)
        assertFalse(vm.isLoopRunning)
        vm.start()
        assertEquals(SnakeStatus.Running, vm.state.value.game.status)
        assertTrue(vm.isLoopRunning)
    }

    @Test fun `turns are ignored unless running`() = runTest(main.dispatcher) {
        val vm = SnakeViewModel(FakeRecordStore(), Random(1))
        vm.turn(Direction.Up)
        assertTrue(vm.state.value.game.pendingTurns.isEmpty())
    }

    @Test fun `rapid restarts leave exactly one fresh, idle round`() = runTest(main.dispatcher) {
        val vm = SnakeViewModel(FakeRecordStore(), Random(1))
        repeat(5) { vm.start(); advanceTimeBy(tick / 2); vm.restart() }
        val head = vm.state.value.game.head
        advanceTimeBy(tick * 10)
        assertEquals(SnakeStatus.Ready, vm.state.value.game.status)
        assertEquals(head, vm.state.value.game.head)
        assertFalse(vm.isLoopRunning)
    }

    @Test fun `leaving the screen cancels the loop`() = runTest(main.dispatcher) {
        val store = ViewModelStore()
        val vm = ViewModelProvider.create(store, viewModelFactory { initializer { SnakeViewModel(FakeRecordStore(), Random(1)) } })[SnakeViewModel::class]
        vm.start()
        advanceTimeBy(tick + 1)
        store.clear()
        runCurrent()
        val head = vm.state.value.game.head
        advanceTimeBy(tick * 10)
        assertEquals(head, vm.state.value.game.head)
        assertFalse(vm.isLoopRunning)
    }

    @Test fun `running into the wall ends the round and stops the loop`() = runTest(main.dispatcher) {
        val records = FakeRecordStore()
        val vm = SnakeViewModel(records, Random(1))
        vm.start()
        advanceUntilIdle()
        assertTrue(vm.state.value.game.isOver)
        assertFalse(vm.isLoopRunning)
        val score = vm.state.value.game.score
        assertEquals(if (score > 0) listOf(SnakeGame.ID to score) else emptyList<Pair<String, Int>>(), records.submissions)
    }
}
