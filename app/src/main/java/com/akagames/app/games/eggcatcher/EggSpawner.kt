package com.akagames.app.games.eggcatcher

import kotlin.random.Random

/** Decides when the next egg is laid and by which coop. */
object EggSpawner {
    const val FIRST_EGG_SECONDS = 0.4f

    /**
     * Game A's resting coop, which moves on as misses are made, as in the classic game: lower left with
     * no misses, lower right up to one, upper left up to two, then upper right. Null when all four lay.
     */
    fun restingLane(mode: EggMode, halfMisses: Int): Lane? = when {
        !mode.config.threeCoops -> null
        halfMisses == 0 -> Lane.LowerLeft
        halfMisses <= 2 -> Lane.LowerRight
        halfMisses <= 4 -> Lane.UpperLeft
        else -> Lane.UpperRight
    }

    fun activeLanes(mode: EggMode, halfMisses: Int): List<Lane> =
        Lane.entries - setOfNotNull(restingLane(mode, halfMisses))

    /** Counts down to the next egg and lays it when it is due. */
    fun step(s: EggState, dt: Float, random: Random): EggState {
        val left = s.spawnIn - dt
        if (left > 0f) return s.copy(spawnIn = left)
        val lane = pickLane(s, random)
        val config = s.mode.config
        // A quick pair is two eggs as close together as is fair, with a longer rest after them.
        val pair = !s.restAfterNext && random.nextFloat() < EggDifficulty.pairChance(config, s.score)
        val average = EggDifficulty.laySeconds(config, s.score)
        val wait = when {
            pair -> config.minGap
            s.restAfterNext -> average * 1.35f
            else -> average * (0.85f + random.nextFloat() * 0.3f)
        }
        return s.copy(
            eggs = s.eggs + Egg(s.nextEggId, lane),
            nextEggId = s.nextEggId + 1,
            lastLane = lane,
            laid = s.laid + 1,
            restAfterNext = pair,
            // What the countdown overshot by is taken off the next wait, so the rhythm doesn't drift.
            spawnIn = (wait + left).coerceAtLeast(config.minGap),
        )
    }

    private fun pickLane(s: EggState, random: Random): Lane {
        val lanes = activeLanes(s.mode, s.halfMisses)
        val last = s.lastLane ?: return lanes[random.nextInt(lanes.size)]
        val cross = random.nextFloat() < EggDifficulty.crossChance(s.mode.config, s.score)
        val side = lanes.filter { (it.left != last.left) == cross }.ifEmpty { lanes }
        return side[random.nextInt(side.size)]
    }
}
