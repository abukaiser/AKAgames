package com.akagames.app.games.eggcatcher

/** Moves the eggs along their ramps and decides which are caught. */
object EggMovement {
    /** Laying, before the egg rolls. */
    const val SPAWN_SECONDS = 0.35f

    /** How long an egg at the end of its ramp can still be caught, so a last-moment tap counts. */
    const val GRACE_SECONDS = 0.12f
    const val CAUGHT_SECONDS = 0.22f
    const val DROP_SECONDS = 0.38f
    const val BROKEN_SECONDS = 1.5f

    /** The ramp is heard and marked in this many steps, like the segments of an old handheld's screen. */
    const val RAMP_STEPS = 5

    /** What happened to the eggs in one step. */
    class Result(val eggs: List<Egg>, val caught: Int, val missed: Egg?, val rolls: Int)

    /** True when the basket is where [egg] comes off its ramp, at the moment it does. */
    fun catches(egg: Egg, basket: Lane): Boolean =
        egg.phase == EggPhase.Falling && egg.progress >= 1f && egg.lane == basket

    fun step(eggs: List<Egg>, basket: Lane, rollSeconds: Float, dt: Float): Result {
        var caught = 0
        var missed: Egg? = null
        var rolls = 0
        val next = ArrayList<Egg>(eggs.size)
        for (egg in eggs) {
            val age = egg.age + dt
            when (egg.phase) {
                EggPhase.Spawning -> next += if (age < SPAWN_SECONDS) egg.copy(age = age) else egg.copy(phase = EggPhase.Falling, age = 0f)
                EggPhase.Falling -> {
                    val progress = (egg.progress + dt / rollSeconds).coerceAtMost(1f)
                    if ((progress * RAMP_STEPS).toInt() > (egg.progress * RAMP_STEPS).toInt()) rolls++
                    // The grace period is counted from the end of the ramp.
                    val moved = egg.copy(progress = progress, age = if (egg.progress >= 1f) age else 0f)
                    next += when {
                        catches(moved, basket) -> { caught++; moved.copy(phase = EggPhase.Caught, age = 0f) }
                        moved.progress >= 1f && moved.age >= GRACE_SECONDS && missed == null -> moved.copy(phase = EggPhase.Missed, age = 0f).also { missed = it }
                        else -> moved
                    }
                }
                EggPhase.Caught -> if (age < CAUGHT_SECONDS) next += egg.copy(age = age)
                EggPhase.Missed -> next += if (age < DROP_SECONDS) egg.copy(age = age) else egg.copy(phase = EggPhase.Broken, age = 0f)
                EggPhase.Broken -> if (age < BROKEN_SECONDS) next += egg.copy(age = age)
            }
        }
        return Result(next, caught, missed, rolls)
    }
}
