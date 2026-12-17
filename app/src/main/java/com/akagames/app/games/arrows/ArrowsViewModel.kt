package com.akagames.app.games.arrows

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.akagames.app.data.GameRecordStore
import com.akagames.app.data.SavedGame
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * [game] is null until the level to play is known. [hint] is the arrow a hint is showing. [last]
 * is the latest tap that moved an arrow, numbered by [taps], so the board can animate each one.
 */
data class ArrowsUi(
    val game: ArrowsState? = null,
    val hint: Int? = null,
    val last: ArrowTap? = null,
    val taps: Int = 0,
    /** Counts the levels started, so a level played again draws itself in again. */
    val round: Int = 0,
)

class ArrowsViewModel(private val records: GameRecordStore) : ViewModel() {
    private val _state = MutableStateFlow(ArrowsUi())
    val state: StateFlow<ArrowsUi> = _state.asStateFlow()
    private var hintJob: Job? = null

    init {
        viewModelScope.launch { records.markPlayed(ArrowOutGame.ID) }
    }

    /** Starts level [number] of [difficulty] afresh. */
    fun play(difficulty: ArrowsDifficulty, number: Int) {
        hintJob?.cancel()
        _state.update { ArrowsUi(ArrowsRules.start(difficulty, number.coerceAtLeast(1)), taps = it.taps, round = it.round + 1) }
    }

    /** Opens the level to play, unless one is already open. */
    fun open(difficulty: ArrowsDifficulty, number: Int) {
        if (_state.value.game == null) play(difficulty, number)
    }

    /** Starts the current level again. */
    fun retry() {
        val g = _state.value.game ?: return
        play(g.level.difficulty, g.level.number)
    }

    fun tap(cell: Int) {
        val g = _state.value.game ?: return
        val result = ArrowsRules.tap(g, cell)
        if (result is ArrowTap.Missed) return
        _state.update {
            val keepHint = it.hint?.takeIf { h -> result !is ArrowTap.Out || result.arrow.id != h }
            it.copy(game = result.state, last = result, taps = it.taps + 1, hint = keepHint)
        }
    }

    /** Shows an arrow that can leave now, for a few seconds. */
    fun hint() {
        val g = _state.value.game ?: return
        val (arrow, next) = ArrowsRules.hint(g) ?: return
        hintJob?.cancel()
        _state.update { it.copy(game = next, hint = arrow.id) }
        hintJob = viewModelScope.launch {
            delay(HINT_MS)
            _state.update { if (it.hint == arrow.id) it.copy(hint = null) else it }
        }
    }

    /** The level in progress, to save when you leave; null if there is none. */
    fun snapshot(): Pair<Map<String, String>, String>? {
        val g = _state.value.game ?: return null
        if (!g.started || g.over) return null
        val values = mapOf(
            "difficulty" to g.level.difficulty.key,
            "level" to g.level.number.toString(),
            "maker" to MAKER.toString(),
            "gone" to SavedGame.ints(g.gone.sorted()),
            "hearts" to g.hearts.toString(),
            "hints" to g.hintsLeft.toString(),
        )
        return values to "${g.level.difficulty.label} level ${g.level.number}, ${g.left} ${if (g.left == 1) "arrow" else "arrows"} left"
    }

    /** Carries on with a saved level; false if [v] is not one. */
    fun resume(v: Map<String, String>): Boolean {
        val d = ArrowsDifficulty.byKey(v["difficulty"]) ?: return false
        val number = v["level"]?.toIntOrNull()?.takeIf { it >= 1 } ?: return false
        // Saved before the levels were made the way they are now: the same level, afresh.
        if (v["maker"]?.toIntOrNull() != MAKER) {
            play(d, number)
            return true
        }
        val gone = SavedGame.ints(v["gone"])?.toSet() ?: return false
        val hearts = v["hearts"]?.toIntOrNull()?.takeIf { it in 1..d.hearts } ?: return false
        val hints = v["hints"]?.toIntOrNull()?.takeIf { it in 0..d.hints } ?: return false
        val start = ArrowsRules.start(d, number)
        if (gone.any { id -> start.level.arrows.none { it.id == id } }) return false
        hintJob?.cancel()
        _state.update { ArrowsUi(start.copy(gone = gone, hearts = hearts, hintsLeft = hints), taps = it.taps, round = it.round + 1) }
        return true
    }

    companion object {
        const val HINT_MS = 4_000L

        /** Which way of making levels a save comes from; 2 is the harder levels of 1.1.39, 3 the tighter Hard of 1.1.45, 4 the walls, locks and ice of 1.1.46. */
        const val MAKER = 4
    }
}
