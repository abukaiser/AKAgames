package com.akagames.app.games.eggcatcher

import kotlin.random.Random

/** The game's states and its fixed step. Pure Kotlin; the view model calls [step] to keep up with the clock. */
object EggRules {
    /** Seconds per step: fine enough to move smoothly on 120 Hz screens. */
    const val STEP = 1f / 120f
    const val READY_SECONDS = 1.6f

    /** How long the last broken egg is shown before the result. */
    const val OVER_SECONDS = 1.4f

    fun newGame(mode: EggMode) = EggState(mode = mode)

    /** Moves the basket. It is there at once; only the drawing takes a moment. Ignored unless a round is on. */
    fun move(s: EggState, lane: Lane): EggState =
        if (s.status != EggStatus.Playing && s.status != EggStatus.Ready || s.basket == lane) s
        else s.copy(basket = lane, basketFrom = s.basket, basketAge = 0f, moves = s.moves + 1)

    fun pause(s: EggState): EggState =
        if (s.status == EggStatus.Playing || s.status == EggStatus.Ready) s.copy(status = EggStatus.Paused) else s

    fun resume(s: EggState): EggState =
        if (s.status != EggStatus.Paused) s else s.copy(status = if (s.readyLeft > 0f) EggStatus.Ready else EggStatus.Playing)

    fun step(s: EggState, random: Random): EggState = when (s.status) {
        EggStatus.Paused -> s
        EggStatus.Ready -> {
            val left = s.readyLeft - STEP
            val counted = s.copy(readyLeft = left.coerceAtLeast(0f), basketAge = s.basketAge + STEP)
            if (left > 0f) counted else counted.copy(status = EggStatus.Playing)
        }
        EggStatus.GameOver -> {
            // Only the last egg's fall is still shown.
            val moved = EggMovement.step(s.eggs, s.basket, 1f, STEP)
            s.copy(eggs = moved.eggs, basketAge = s.basketAge + STEP, overAge = s.overAge + STEP)
        }
        EggStatus.Playing -> play(s, random)
    }

    private fun play(s: EggState, random: Random): EggState {
        val moved = EggMovement.step(s.eggs, s.basket, EggDifficulty.rollSeconds(s.mode.config, s.score), STEP)
        val noticeAge = s.noticeAge + STEP
        var next = s.copy(
            time = s.time + STEP,
            eggs = moved.eggs,
            rolls = s.rolls + moved.rolls,
            catchAge = s.catchAge + STEP,
            basketAge = s.basketAge + STEP,
            notice = s.notice.takeIf { noticeAge < EggScoring.NOTICE_SECONDS },
            noticeAge = noticeAge,
            breather = (s.breather - STEP).coerceAtLeast(0f),
        )
        if (moved.caught > 0) next = EggScoring.catchEggs(next, moved.caught)
        moved.missed?.let { next = EggScoring.missEgg(next, it) }
        if (next.isOver) return next
        next = EggScoring.stepFriend(next, STEP, random)
        return if (next.breather > 0f) next else EggSpawner.step(next, STEP, random)
    }
}
