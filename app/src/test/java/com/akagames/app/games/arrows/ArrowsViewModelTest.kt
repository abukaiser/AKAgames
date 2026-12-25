package com.akagames.app.games.arrows

import com.akagames.app.FakeRecordStore
import com.akagames.app.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

/** Levels are made away from the screen, and the next one ahead of time. */
@OptIn(ExperimentalCoroutinesApi::class)
class ArrowsViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    @Test fun `levels are made off the screen's thread, and the last one asked for opens`() = runTest(main.dispatcher) {
        val maker = StandardTestDispatcher(testScheduler, "maker")
        val vm = ArrowsViewModel(FakeRecordStore(), maker)
        vm.open(ArrowsDifficulty.Easy, 2)
        assertNull("not made while the screen waits", vm.state.value.game)
        vm.open(ArrowsDifficulty.Easy, 9) // already opening one
        runCurrent()
        assertEquals(ArrowsRules.start(ArrowsDifficulty.Easy, 2), vm.state.value.game)
        vm.play(ArrowsDifficulty.Easy, 5)
        vm.play(ArrowsDifficulty.Normal, 1)
        runCurrent()
        assertEquals(ArrowsRules.start(ArrowsDifficulty.Normal, 1), vm.state.value.game)
        // The next level is ready before it is asked for, and tapping Next twice opens it once.
        val round = vm.state.value.round
        vm.play(ArrowsDifficulty.Normal, 2)
        vm.play(ArrowsDifficulty.Normal, 2)
        runCurrent()
        assertEquals(ArrowsRules.start(ArrowsDifficulty.Normal, 2), vm.state.value.game)
        vm.retry()
        runCurrent()
        assertEquals(2, vm.state.value.game!!.level.number)
        assertEquals(round + 2, vm.state.value.round)
    }
}
