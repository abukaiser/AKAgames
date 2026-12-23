package com.akagames.app.games.eggcatcher

import kotlin.random.Random

/** Points, misses, the friend who halves them, and the scores that clear them. */
object EggScoring {
    /** Three full misses, in halves. */
    const val MAX_HALF_MISSES = 6

    /** The coops hold their eggs this long after a miss. */
    const val BREATHER_SECONDS = 1.9f
    const val NOTICE_SECONDS = 1.6f

    const val FIRST_FRIEND_SECONDS = 9f
    private const val FRIEND_SLIDE_SECONDS = 0.35f

    /** Adds [caught] points one at a time, so no milestone is stepped over. */
    fun catchEggs(s: EggState, caught: Int): EggState {
        var next = s
        repeat(caught) { next = onePoint(next) }
        return next
    }

    private fun onePoint(s: EggState): EggState {
        val config = s.mode.config
        val score = s.score + 1
        val recovers = score % 1000 in config.recoveryAt && s.halfMisses > 0
        val eases = score % config.easeEvery == 0
        return s.copy(
            score = score,
            catchAge = 0f,
            halfMisses = if (recovers) 0 else s.halfMisses,
            recoveries = s.recoveries + if (recovers) 1 else 0,
            milestones = s.milestones + if (eases || recovers) 1 else 0,
            notice = if (recovers) EggNotice.Recovered else if (eases) EggNotice.Slower else s.notice,
            noticeAge = if (recovers || eases) 0f else s.noticeAge,
        )
    }

    /**
     * An egg got past the basket. It counts half while the friend is at the window. As in the classic
     * game, the ramps are then cleared for a moment, so one slip never turns into three.
     */
    fun missEgg(s: EggState, egg: Egg): EggState {
        val half = s.friendOut
        val total = (s.halfMisses + if (half) 1 else 2).coerceAtMost(MAX_HALF_MISSES)
        val over = total >= MAX_HALF_MISSES
        return s.copy(
            status = if (over) EggStatus.GameOver else s.status,
            halfMisses = total,
            misses = s.misses + 1,
            eggs = s.eggs.mapNotNull { if (it.id == egg.id) it.copy(half = half) else it.takeIf { e -> !e.live } },
            breather = BREATHER_SECONDS,
            spawnIn = EggSpawner.FIRST_EGG_SECONDS,
            restAfterNext = false,
            notice = if (half && !over) EggNotice.HalfMiss else null,
            noticeAge = 0f,
        )
    }

    /** The friend comes to the window for a while, then goes in for a while. */
    fun stepFriend(s: EggState, dt: Float, random: Random): EggState {
        val left = s.friendLeft - dt
        val turn = left <= 0f
        val out = if (turn) !s.friendOut else s.friendOut
        val towards = dt / FRIEND_SLIDE_SECONDS
        return s.copy(
            friendOut = out,
            friendLeft = if (!turn) left else if (out) 6f + random.nextFloat() * 5f else 8f + random.nextFloat() * 8f,
            friendShown = (s.friendShown + if (out) towards else -towards).coerceIn(0f, 1f),
        )
    }

    /** "0", "½", "1", "1½"… */
    fun missText(halfMisses: Int): String {
        val whole = halfMisses / 2
        return if (halfMisses % 2 == 0) "$whole" else if (whole == 0) "½" else "$whole½"
    }
}
