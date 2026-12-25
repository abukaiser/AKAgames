package com.akagames.app.games.ludo

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.akagames.app.data.GameRecordStore
import com.akagames.app.games.spades.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.random.Random

/** Ludo against the computer or on one phone. The game lives here, so it survives rotation and the app being put aside. */
class LudoViewModel(private val records: GameRecordStore, stats: LudoStatsStore, private val random: Random, onFinished: () -> Unit = {}) : ViewModel() {
    /** Its game's end is told to onFinished even with the app out of sight, so that the save can go. */
    val table = countedTable(viewModelScope, random, records, stats, onFinished = onFinished)

    init {
        viewModelScope.launch { records.markPlayed(LudoGame.ID) }
    }

    fun playComputer(settings: LudoSettings, you: Player) =
        table.start(settings.rules, LudoTable.computerSeats(you, settings.players, random), settings.colour, settings.level)

    fun playHere(settings: LudoSettings, you: Player) =
        table.start(settings.rules, LudoTable.phoneSeats(you, settings.players), first = 0, settings.level)

    override fun onCleared() = table.stop()
}

/**
 * A table whose games count for whoever holds this phone; games shared by people on one phone don't.
 * Yours counts as soon as your own tokens are home: with friends still playing, you may leave then.
 */
internal fun countedTable(
    scope: CoroutineScope,
    random: Random,
    records: GameRecordStore,
    stats: LudoStatsStore,
    link: LudoLink? = null,
    onFinished: () -> Unit = {},
): LudoTable {
    var counted = false
    fun count(ui: LudoUi, me: Int) {
        if (counted) return
        counted = true
        val won = ui.state.finished.firstOrNull() == me
        scope.launch {
            if (won) records.increment(LudoGame.ID)
            stats.update { it.afterGame(won) }
        }
    }
    return LudoTable(
        scope, random, link,
        onMove = { ui, move ->
            val me = ui.mySeat
            if (me != null) {
                if (move.home || move.captured.isNotEmpty()) scope.launch { stats.update { it.afterMove(me, move) } }
                // Moves with your own tokens still out belong to a new game.
                if (me in ui.state.finished) count(ui, me) else counted = false
            }
        },
        onOver = { ui ->
            ui.mySeat?.let { count(ui, it) }
            onFinished()
        },
    )
}
