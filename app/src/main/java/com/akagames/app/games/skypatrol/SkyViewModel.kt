package com.akagames.app.games.skypatrol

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

data class SkyUiState(val game: SkyState, val newBest: Boolean = false)

class SkyViewModel(
    private val records: GameRecordStore,
    private val random: Random,
) : ViewModel() {
    private var difficulty = SkyDifficulty.Normal
    private var height = SkyRules.HEIGHT

    private val _state = MutableStateFlow(SkyUiState(SkyRules.newGame()))
    val state: StateFlow<SkyUiState> = _state.asStateFlow()

    /** The single game loop. Cancelled on pause, restart, game over and when the screen is left. */
    private var loop: Job? = null

    /** Exposed for tests. */
    val isLoopRunning: Boolean get() = loop?.isActive == true

    init {
        viewModelScope.launch { records.markPlayed(SkyPatrolGame.ID) }
    }

    fun start() {
        val before = _state.value.game.status
        if (before != SkyStatus.Ready && before != SkyStatus.Paused) return
        _state.update { it.copy(game = SkyRules.start(it.game)) }
        startLoop()
    }

    fun pause() {
        if (_state.value.game.status != SkyStatus.Running) return
        loop?.cancel()
        loop = null
        _state.update { it.copy(game = SkyRules.pause(it.game)) }
    }

    /** A drag on the sky, already converted to field units. */
    fun moveBy(dx: Float, dy: Float) {
        _state.update { it.copy(game = SkyRules.moveBy(it.game, dx, dy)) }
    }

    /** Sets off a special bomb, if one is left. */
    fun bomb() {
        _state.update { it.copy(game = SkyRules.bomb(it.game)) }
    }

    fun restart() {
        loop?.cancel()
        loop = null
        _state.value = SkyUiState(SkyRules.newGame(difficulty, height, random.nextInt()))
    }

    /**
     * Sets the difficulty and field height for new rounds. A round that hasn't started yet is set up
     * again at once; a round in progress keeps its own until the next one.
     */
    fun configure(difficulty: SkyDifficulty, height: Float) {
        this.difficulty = difficulty
        this.height = height
        val game = _state.value.game
        if (game.status == SkyStatus.Ready && (game.difficulty != difficulty || game.height != height.coerceIn(SkyRules.HEIGHT, SkyRules.MAX_HEIGHT))) {
            _state.value = SkyUiState(SkyRules.newGame(difficulty, height, game.terrainSeed))
        }
    }

    private fun startLoop() {
        loop?.cancel()
        loop = viewModelScope.launch {
            while (isActive) {
                delay(FRAME_MS)
                val next = SkyRules.step(_state.value.game, random)
                _state.update { it.copy(game = next) }
                if (next.isOver) {
                    onRoundEnded(next)
                    break
                }
            }
        }
    }

    private suspend fun onRoundEnded(final: SkyState) {
        if (final.score <= 0) return
        val best = records.submitResult(SkyPatrolGame.recordId(final.difficulty), final.score, ScoreDirection.HigherIsBetter)
        _state.update { if (it.game === final) it.copy(newBest = best) else it }
    }

    companion object {
        /** One fixed step of [SkyRules.STEP] per frame. */
        const val FRAME_MS = 16L
    }
}
