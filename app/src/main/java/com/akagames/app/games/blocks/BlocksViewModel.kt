package com.akagames.app.games.blocks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.akagames.app.data.GameRecordStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** [game] is null while the level picker is shown. [hint] marks a block and where to slide it. */
data class BlocksUiState(
    val game: BlocksState? = null,
    val pack: BlocksPack = BlocksPack.Beginner,
    val hint: Pair<Char, Int>? = null,
    val hintsUsed: Int = 0,
)

class BlocksViewModel(private val records: GameRecordStore) : ViewModel() {
    private val _state = MutableStateFlow(BlocksUiState())
    val state: StateFlow<BlocksUiState> = _state.asStateFlow()
    private var hintJob: Job? = null

    init {
        viewModelScope.launch { records.markPlayed(BlockEscapeGame.ID) }
    }

    fun choosePack(pack: BlocksPack) = _state.update { it.copy(pack = pack) }

    fun play(level: BlocksLevel) {
        hintJob?.cancel()
        _state.update { it.copy(game = BlocksRules.start(level), pack = level.pack, hint = null, hintsUsed = 0) }
    }

    fun showLevels() {
        hintJob?.cancel()
        _state.update { it.copy(game = null, hint = null) }
    }

    fun move(id: Char, position: Int) {
        val game = _state.value.game ?: return
        val next = BlocksRules.move(game, id, position) ?: return
        _state.update { it.copy(game = next, hint = null) }
    }

    fun undo() {
        val game = _state.value.game ?: return
        val next = BlocksRules.undo(game) ?: return
        _state.update { it.copy(game = next, hint = null) }
    }

    fun reset() {
        val game = _state.value.game ?: return
        hintJob?.cancel()
        _state.update { it.copy(game = BlocksRules.reset(game), hint = null) }
    }

    /** Works out the next move of a shortest solution, shows it for a few seconds. */
    fun hint() {
        val game = _state.value.game ?: return
        if (game.isSolved) return
        hintJob?.cancel()
        hintJob = viewModelScope.launch {
            val next = withContext(Dispatchers.Default) { BlocksRules.hint(game) } ?: return@launch
            if (_state.value.game !== game) return@launch
            _state.update { it.copy(hint = next, hintsUsed = it.hintsUsed + 1) }
            delay(HINT_MS)
            _state.update { if (it.hint == next) it.copy(hint = null) else it }
        }
    }

    /** The level after the current one in the same pack, or null at the end of the pack. */
    fun nextLevel(): BlocksLevel? {
        val level = _state.value.game?.level ?: return null
        return BlocksLevels.inPack(level.pack).getOrNull(level.number)
    }

    companion object {
        const val HINT_MS = 4_000L
    }
}
