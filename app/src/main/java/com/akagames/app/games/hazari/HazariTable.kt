package com.akagames.app.games.hazari

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

/**
 * How long things take at the table. [arrangeMillis] is a computer player's thinking time before
 * UP (each seat a little different, so they don't all finish together), [playMillis] before it
 * plays a group, and [collectMillis] how long a finished round stays on the table.
 */
data class HazariTiming(val arrangeMillis: Long = 2_200, val playMillis: Long = 900, val collectMillis: Long = 2_000) {
    companion object {
        /** Extra time after the arrangement timer runs out, for a phone's own UP to arrive first. */
        const val GRACE_MS = 2_500L
    }
}

/**
 * Runs a match: keeps the true [HazariState], accepts moves, lets computer seats arrange and play
 * after a thinking pause, collects finished rounds, and enforces the arrangement timer. It is used
 * both for a game against the computer and by the host of a table with friends, where a friend who
 * drops out is played for until they return ([autoArrange] / [autoPlay] say which seats are played
 * by the computer right now).
 *
 * Computer players only ever get [HazariKnowledge.of] their own seat. [onChange] gets every new state.
 * All calls are made on the scope's thread; the arrangement search runs on [compute].
 */
class HazariTable(
    private val scope: CoroutineScope,
    private val random: Random,
    private val autoArrange: (seat: Int) -> Boolean,
    private val autoPlay: (seat: Int) -> Boolean,
    private val level: (seat: Int) -> HazariLevel,
    private val onChange: (HazariState) -> Unit,
    var timing: HazariTiming = HazariTiming(),
    private val compute: CoroutineDispatcher = Dispatchers.Default,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    var state: HazariState? = null
        private set

    private var driver: Job? = null
    private val arranging = arrayOfNulls<Job>(4)
    private var deadline: Job? = null
    private var deadlineDeal = -1
    private var lastTick = 0L

    private fun set(next: HazariState) {
        val now = clock()
        // Count time spent at the table, but not long pauses (the app in the background, say).
        val added = (now - lastTick).coerceIn(0, 60_000)
        lastTick = now
        val withTime = if (next.phase == HazariPhase.MatchOver && state?.phase == HazariPhase.MatchOver) next else next.copy(elapsedMs = next.elapsedMs + added)
        state = withTime
        onChange(withTime)
    }

    /** Starts (or carries on with) [game]. */
    fun start(game: HazariState) {
        stopJobs()
        lastTick = clock()
        state = game
        onChange(game)
        drive()
    }

    fun stop() {
        stopJobs()
        state = null
    }

    private fun stopJobs() {
        driver?.cancel()
        arranging.forEachIndexed { i, j -> j?.cancel(); arranging[i] = null }
        deadline?.cancel()
        deadlineDeal = -1
    }

    /** [seat] presses UP. False if the arrangement isn't allowed. */
    fun lock(seat: Int, arrangement: HazariArrangement): Boolean {
        val g = state ?: return false
        val next = HazariRules.lock(g, seat, arrangement)
        if (next === g) return false
        set(next)
        drive()
        return true
    }

    /** [seat] plays its group for this round. False if it isn't their turn. */
    fun play(seat: Int): Boolean {
        val g = state ?: return false
        val next = HazariRules.play(g, seat)
        if (next === g) return false
        set(next)
        drive()
        return true
    }

    /** Deals the next hand once a deal is over. */
    fun nextDeal(): Boolean {
        val g = state ?: return false
        val next = HazariRules.nextDeal(g, random)
        if (next === g) return false
        stopJobs()
        set(next)
        drive()
        return true
    }

    /** Re-checks who is to move, e.g. after a friend dropped out or came back. */
    fun drive() {
        driver?.cancel()
        val g = state ?: return
        if (g.phase == HazariPhase.Arranging) scheduleArranging(g)
        driver = scope.launch {
            while (true) {
                val s = state ?: break
                when {
                    s.phase == HazariPhase.Playing && s.roundWinner != null -> {
                        delay(timing.collectMillis)
                        set(HazariRules.collect(state!!))
                    }
                    s.phase == HazariPhase.Playing && s.turn >= 0 && autoPlay(s.turn) -> {
                        delay(timing.playMillis)
                        val now = state!!
                        if (HazariRules.canPlay(now, now.turn)) set(HazariRules.play(now, now.turn))
                    }
                    else -> break
                }
            }
            state?.let { if (it.phase == HazariPhase.Arranging) scheduleArranging(it) }
        }
    }

    /** Computer seats arrange after a pause; with a timer, anyone still arranging is given the suggested groups when it runs out. */
    private fun scheduleArranging(g: HazariState) {
        for (seat in 0..3) {
            val busy = arranging[seat]?.isActive == true
            if (g.locked[seat] || !autoArrange(seat)) {
                if (busy) { arranging[seat]?.cancel(); arranging[seat] = null }
                continue
            }
            if (busy) continue
            val knowledge = HazariKnowledge.of(g, seat)
            val seed = random.nextLong()
            val wait = timing.arrangeMillis + seat * timing.arrangeMillis / 3 + random.nextLong(0, timing.arrangeMillis / 2 + 1)
            val deal = g.dealNumber
            arranging[seat] = scope.launch {
                val arrangement = withContext(compute) { HazariAi.arrange(knowledge, level(seat), Random(seed)) }
                delay(wait)
                if (state?.dealNumber == deal) lock(seat, arrangement)
            }
        }
        if (g.arrangeSeconds > 0 && deadlineDeal != g.dealNumber) {
            deadline?.cancel()
            deadlineDeal = g.dealNumber
            val deal = g.dealNumber
            deadline = scope.launch {
                delay(g.arrangeSeconds * 1_000L + HazariTiming.GRACE_MS)
                val now = state ?: return@launch
                if (now.dealNumber != deal || now.phase != HazariPhase.Arranging) return@launch
                for (seat in 0..3) {
                    val current = state ?: return@launch
                    if (current.locked[seat] || current.dealNumber != deal) continue
                    val hand = current.hands[seat]
                    val suggested = withContext(compute) { HazariAi.suggest(hand, current.deals, current.rules) }
                    lock(seat, suggested)
                }
            }
        }
    }
}
