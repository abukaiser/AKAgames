package com.akagames.app.games.eggcatcher

import kotlin.math.exp

/**
 * Every number that sets how hard a mode is. Change a mode here, or add one, without touching the game logic.
 *
 * Speeds run from a "start" value towards a "fastest" value as the pace (see [EggDifficulty.pace]) goes
 * from 0 to 1. All times are in seconds.
 */
data class EggModeConfig(
    /** Three coops, the resting one chosen by the misses (see [EggSpawner.restingLane]), or all four. */
    val threeCoops: Boolean,
    /** Time an egg takes to roll down its ramp. */
    val rollStart: Float,
    val rollFastest: Float,
    /** Average time between two eggs. */
    val layStart: Float,
    val layFastest: Float,
    /** Two eggs never arrive closer together than this, so there is always time to move the basket between them. */
    val minGap: Float,
    /** How quickly the pace grows with the score. */
    val growth: Float,
    /** Chance of a quick pair of eggs, at the start and at full pace. */
    val pairsStart: Float,
    val pairsFull: Float,
    /** Chance that the next egg comes from a coop on the other side, at the start and at full pace. */
    val crossStart: Float,
    val crossFull: Float,
    /** Scores, within each thousand, at which all misses are cleared. */
    val recoveryAt: List<Int> = listOf(200, 500),
    /** Every this many points the game eases off a little before speeding up again. */
    val easeEvery: Int = 100,
    /** How much of each stretch's speeding up is given back when it ends, 0..1. */
    val easeBy: Float = 0.45f,
)

/** The two games. [id] is stored with records and settings: never change it after release. */
enum class EggMode(val id: String, val label: String, val blurb: String, val config: EggModeConfig) {
    A(
        "a", "Game A", "Three coops, a gentle start",
        EggModeConfig(
            threeCoops = true,
            rollStart = 4.6f, rollFastest = 2.6f,
            layStart = 2.3f, layFastest = 0.8f,
            minGap = 0.62f, growth = 0.42f,
            pairsStart = 0f, pairsFull = 0.3f,
            crossStart = 0.35f, crossFull = 0.6f,
        ),
    ),
    B(
        "b", "Game B", "All four coops, faster and busier",
        EggModeConfig(
            threeCoops = false,
            rollStart = 3.8f, rollFastest = 2.1f,
            layStart = 1.7f, layFastest = 0.6f,
            minGap = 0.46f, growth = 0.6f,
            pairsStart = 0.1f, pairsFull = 0.45f,
            crossStart = 0.5f, crossFull = 0.72f,
        ),
    ),
}

/** Turns a mode's numbers and the score into the speeds of the moment. */
object EggDifficulty {
    /**
     * How far the game has sped up, from 0 at the start towards (never reaching) 1. It climbs with every
     * egg and drops back a little at each [EggModeConfig.easeEvery] points, but each stretch
     * still starts faster than the one before.
     */
    fun pace(config: EggModeConfig, score: Int): Float {
        val stretch = score / config.easeEvery
        val within = (score % config.easeEvery) / config.easeEvery.toFloat()
        val climbed = stretch * (1f - config.easeBy) + within
        return 1f - exp(-climbed * config.growth)
    }

    fun rollSeconds(config: EggModeConfig, score: Int) = between(config.rollStart, config.rollFastest, pace(config, score))

    fun laySeconds(config: EggModeConfig, score: Int) = between(config.layStart, config.layFastest, pace(config, score))

    fun pairChance(config: EggModeConfig, score: Int) = between(config.pairsStart, config.pairsFull, pace(config, score))

    fun crossChance(config: EggModeConfig, score: Int) = between(config.crossStart, config.crossFull, pace(config, score))

    private fun between(from: Float, to: Float, t: Float) = from + (to - from) * t
}
