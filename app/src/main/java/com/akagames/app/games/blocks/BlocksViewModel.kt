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

    /** The level in progress, to save when you leave; null if there is none. */
    fun snapshot(): Pair<Map<String, String>, String>? {
        val ui = _state.value
        val g = ui.game ?: return null
        if (g.moves == 0 || g.isSolved) return null
        val values = mapOf(
            "level" to g.level.index.toString(),
            "blocks" to BlocksRules.encode(g.blocks),
            "moves" to g.moves.toString(),
            "history" to g.history.joinToString(",") { BlocksRules.encode(it) },
            "hints" to ui.hintsUsed.toString(),
        )
        return values to "${g.level.pack.label} level ${g.level.number}, ${g.moves} ${if (g.moves == 1) "move" else "moves"} in"
    }

    /** Carries on with a saved level; false if [v] is not one. */
    fun resume(v: Map<String, String>): Boolean {
        val level = v["level"]?.toIntOrNull()?.let { BlocksLevels.all.getOrNull(it) } ?: return false
        val start = BlocksRules.parse(level.layout)
        fun same(blocks: List<Block>) = blocks.map { Triple(it.id, it.length, it.horizontal) } == start.map { Triple(it.id, it.length, it.horizontal) }
        val blocks = v["blocks"]?.takeIf { it.length == Block.N * Block.N }?.let { runCatching { BlocksRules.parse(it) }.getOrNull() } ?: return false
        val history = v["history"]?.let { h ->
            if (h.isEmpty()) emptyList() else h.split(',').map { runCatching { BlocksRules.parse(it) }.getOrNull() ?: return false }
        } ?: return false
        if (!same(blocks) || history.any { !same(it) }) return false
        val moves = v["moves"]?.toIntOrNull() ?: return false
        hintJob?.cancel()
        _state.update {
            it.copy(game = BlocksState(level, blocks, moves, history), pack = level.pack, hint = null, hintsUsed = v["hints"]?.toIntOrNull() ?: 0)
        }
        return true
    }

    /** The level after the current one: the next in its pack, or the first of the next pack; null after the last. */
    fun nextLevel(): BlocksLevel? {
        val level = _state.value.game?.level ?: return null
        return BlocksLevels.inPack(level.pack).getOrNull(level.number)
            ?: BlocksPack.entries.getOrNull(level.pack.ordinal + 1)?.let { BlocksLevels.inPack(it).firstOrNull() }
    }

    companion object {
        const val HINT_MS = 4_000L
    }
}
