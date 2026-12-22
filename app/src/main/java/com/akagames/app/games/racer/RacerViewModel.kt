package com.akagames.app.games.racer

import android.os.SystemClock
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.akagames.app.data.GameRecordStore
import com.akagames.app.data.ScoreDirection
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.random.Random

/**
 * [game] is the game itself; [shown] is what to draw this frame, a little way between the last two
 * steps (see [RacerRules.between]), or null to draw [game] as it is.
 */
data class RacerUiState(val game: RacerState, val newBest: Boolean = false, val shown: RacerState? = null) {
    val drawn: RacerState get() = shown ?: game
}

/**
 * Runs the game's steps to keep up with the screen's frames, and says what to draw on each frame.
 * The game moves in steps of [RacerRules.STEP], following the clock, not the frames: a slow frame
 * runs extra steps (at most [MAX_STEPS]), so the game never drops into slow motion on a busy phone.
 * Each frame is drawn the right way between the last two steps, so it moves on evenly at 60, 90
 * or 120 frames a second.
 */
internal class RacerFrames(start: RacerState) {
    private var last = -1L
    private var owed = 0f
    private var before = start

    /** The frame at [nanos]: steps [current] on with [step] as far as is due; the game, and what to draw. */
    fun frame(nanos: Long, current: RacerState, step: (RacerState) -> RacerState): Pair<RacerState, RacerState> {
        if (last >= 0L) owed = (owed + (nanos - last) / 1e9f).coerceAtMost(MAX_STEPS * RacerRules.STEP)
        last = nanos
        var next = current
        var steps = 0
        while (owed >= RacerRules.STEP && steps < MAX_STEPS) {
            before = next
            next = step(next)
            owed -= RacerRules.STEP
            steps++
            // The crash is shown from the moment it happens.
            if (next.isOver && !before.isOver) { owed = 0f; break }
        }
        return next to RacerRules.between(before, next, owed / RacerRules.STEP)
    }

    companion object {
        /** At most this many steps catch up in one frame. */
        const val MAX_STEPS = 6
    }
}

class RacerViewModel(
    private val records: GameRecordStore,
    private val random: Random,
) : ViewModel() {
    private var mode = RoadMode.OneWay

    private val _state = MutableStateFlow(RacerUiState(RacerRules.newGame(height = VIEW_FIELD_HEIGHT)))
    val state: StateFlow<RacerUiState> = _state.asStateFlow()

    /** The single game loop. Cancelled on pause, restart, crash and when the screen is left. */
    private var loop: Job? = null

    /** Exposed for tests. */
    val isLoopRunning: Boolean get() = loop?.isActive == true

    init {
        viewModelScope.launch { records.markPlayed(HighwayDashGame.ID) }
    }

    fun start() {
        val before = _state.value.game.status
        if (before != RacerStatus.Ready && before != RacerStatus.Paused) return
        _state.update { it.copy(game = RacerRules.start(it.game)) }
        startLoop()
    }

    fun pause() {
        if (_state.value.game.status != RacerStatus.Running) return
        loop?.cancel()
        loop = null
        _state.update { it.copy(game = RacerRules.pause(it.game), shown = null) }
    }

    fun steer(dx: Float) {
        _state.update { it.copy(game = RacerRules.steer(it.game, dx)) }
    }

    /** The horn: the vehicle in front moves aside if it can. */
    fun honk() {
        _state.update { it.copy(game = RacerRules.honk(it.game)) }
    }

    fun brake(on: Boolean) {
        _state.update { it.copy(game = RacerRules.brake(it.game, on)) }
    }

    fun gas(on: Boolean) {
        _state.update { it.copy(game = RacerRules.gas(it.game, on)) }
    }

    /** Held steering from the arrows: -1 left, 1 right, 0 to let go. */
    fun steering(amount: Float) {
        _state.update { it.copy(game = RacerRules.steering(it.game, amount)) }
    }

    fun restart() {
        loop?.cancel()
        loop = null
        _state.value = RacerUiState(RacerRules.newGame(mode, VIEW_FIELD_HEIGHT))
    }

    /** The road for new rounds. A round that hasn't started yet changes at once. */
    fun configure(mode: RoadMode) {
        this.mode = mode
        if (_state.value.game.status == RacerStatus.Ready && _state.value.game.mode != mode) {
            _state.value = RacerUiState(RacerRules.newGame(mode, VIEW_FIELD_HEIGHT))
        }
    }

    private fun startLoop() {
        loop?.cancel()
        loop = viewModelScope.launch(frameContext()) {
            // Wakes once for every frame the screen shows: see RacerFrames.
            val frames = RacerFrames(_state.value.game)
            var scored = false
            while (isActive) {
                val now = withFrameNanos { it }
                val (next, shown) = frames.frame(now, _state.value.game) { RacerRules.step(it, random) }
                _state.update { it.copy(game = next, shown = shown) }
                if (next.isOver) {
                    if (!scored) {
                        scored = true
                        onCrash(next)
                    }
                    // Let the crash play out, then stop.
                    if (next.crashAge >= 3f) break
                }
            }
        }
    }

    private suspend fun onCrash(final: RacerState) {
        if (final.score <= 0) return
        val best = records.submitResult(HighwayDashGame.recordId(final.mode), final.score, ScoreDirection.HigherIsBetter)
        _state.update { if (it.game.isOver) it.copy(newBest = best) else it }
    }

    companion object {
        /**
         * On a phone the loop wakes once per screen frame. Under Robolectric the display sends frames
         * back to back, so a plain 60 Hz clock is used there.
         */
        private fun frameContext() =
            if (android.os.Build.FINGERPRINT == "robolectric") kotlinx.coroutines.Dispatchers.Main + FallbackClock
            else AndroidUiDispatcher.Main

        private object FallbackClock : MonotonicFrameClock {
            override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
                delay(16)
                return onFrame(SystemClock.uptimeMillis() * 1_000_000L)
            }
        }
    }
}
