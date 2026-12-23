package com.akagames.app.games.carrom

import android.os.Build
import android.os.SystemClock
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.akagames.app.data.GameRecordStore
import com.akagames.app.games.eggcatcher.DelayFrames
import com.akagames.app.games.spades.Player
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.coroutines.CoroutineContext
import kotlin.random.Random

/** Once per screen frame on a phone; Robolectric's display sends frames back to back, so a 60 Hz clock there. */
internal fun carromFrames(): CoroutineContext =
    if (Build.FINGERPRINT == "robolectric") Dispatchers.Main + DelayFrames { SystemClock.uptimeMillis() } else AndroidUiDispatcher.Main

/** Carrom against the computer or on one phone. The match lives here, so it survives rotation and the app being put aside. */
class CarromViewModel(
    private val records: GameRecordStore,
    private val stats: CarromStatsStore,
    private val random: Random,
    frames: CoroutineContext = carromFrames(),
    compute: CoroutineContext = Dispatchers.Default,
) : ViewModel() {
    val table = CarromTable(viewModelScope, random, frames, compute, onVerdict = ::count)
    val ui: StateFlow<CarromUi> get() = table.ui

    init {
        viewModelScope.launch { records.markPlayed(CarromGame.ID) }
    }

    fun start(rules: CarromRules, opponent: CarromOpponent, players: Int, level: CarromLevel, you: Player) {
        val seats = if (opponent == CarromOpponent.Computer) CarromTable.computerSeats(you, players, random) else CarromTable.phoneSeats(you, players)
        table.start(rules, seats, level)
    }

    private fun count(before: CarromMatch, seat: Int, sunk: List<Int>, verdict: CarromVerdict) {
        val me = table.ui.value.mySeat
        viewModelScope.launch { recordShot(records, stats, before, seat, me, sunk, verdict) }
    }

    override fun onCleared() = table.stop()
}

/** Adds a shot, and the match if it ended one, to the statistics. [me] is this phone's seat, or null when people share it. */
internal suspend fun recordShot(records: GameRecordStore, stats: CarromStatsStore, before: CarromMatch, seat: Int, me: Int?, sunk: List<Int>, verdict: CarromVerdict) {
    val team = me?.let(CarromMatch::teamOf)
    if (verdict.match.isOver && team != null && verdict.match.winner == team) records.increment(CarromGame.ID)
    stats.update { s ->
        val shot = if (seat == me) s.afterShot(before, sunk, verdict) else s
        if (verdict.match.isOver) shot.afterMatch(verdict.match, team) else shot
    }
}
