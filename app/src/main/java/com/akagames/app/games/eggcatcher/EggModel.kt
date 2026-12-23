package com.akagames.app.games.eggcatcher

/** The four coops, their ramps and the catching position at the end of each. */
enum class Lane(val label: String, val left: Boolean, val upper: Boolean) {
    UpperLeft("Upper left", left = true, upper = true),
    LowerLeft("Lower left", left = true, upper = false),
    UpperRight("Upper right", left = false, upper = true),
    LowerRight("Lower right", left = false, upper = false),
}

/** Ready counts down to the first egg; Paused remembers nothing else, since the state simply stops being stepped. */
enum class EggStatus { Ready, Playing, Paused, GameOver }

enum class EggPhase {
    /** Being laid: still at the hen, not yet rolling. */
    Spawning,

    /** Rolling down its ramp and, for a moment, teetering at the end of it: it can be caught. */
    Falling,

    /** In the basket; shown dropping in, then gone. */
    Caught,

    /** Past the basket and on its way to the ground. */
    Missed,

    /** Splashed on the ground; shown for a while, then gone. */
    Broken,
}

/**
 * One egg. [progress] runs from 0 at the hen to 1 at the end of the ramp; [age] is the time in seconds
 * spent in the current [phase]. [half] marks a missed egg that only counts half.
 */
data class Egg(
    val id: Int,
    val lane: Lane,
    val phase: EggPhase = EggPhase.Spawning,
    val progress: Float = 0f,
    val age: Float = 0f,
    val half: Boolean = false,
) {
    /** Still in play: it will be caught or missed. */
    val live: Boolean get() = phase == EggPhase.Spawning || phase == EggPhase.Falling
}

/** A short message on the screen when something changes for the player. */
enum class EggNotice(val text: String) {
    Slower("A LITTLE SLOWER"),
    Recovered("MISSES CLEARED!"),
    HalfMiss("HALF A MISS"),
}

/**
 * Everything about a round. Pure data: [EggRules] turns one state into the next.
 * The counters at the end only ever go up during a round, so sounds and effects can compare two states.
 */
data class EggState(
    val mode: EggMode = EggMode.A,
    val status: EggStatus = EggStatus.Ready,
    /** Seconds until the first egg may be laid, while [EggStatus.Ready]. */
    val readyLeft: Float = EggRules.READY_SECONDS,
    val time: Float = 0f,
    val score: Int = 0,
    /** Misses so far, counted in halves so that they add up exactly. */
    val halfMisses: Int = 0,
    val basket: Lane = Lane.LowerLeft,
    /** Where the basket was before, and the seconds since it moved, for drawing its glide. */
    val basketFrom: Lane = Lane.LowerLeft,
    val basketAge: Float = 1f,
    val eggs: List<Egg> = emptyList(),
    val nextEggId: Int = 1,
    /** Seconds until the next egg is laid. */
    val spawnIn: Float = EggSpawner.FIRST_EGG_SECONDS,
    val lastLane: Lane? = null,
    /** True when the last egg was the first of a quick pair, so a longer rest follows the second. */
    val restAfterNext: Boolean = false,
    /** After a miss the coops hold their eggs until this has run out. */
    val breather: Float = 0f,
    /** The friend at the window: while [friendOut], a miss counts half. */
    val friendOut: Boolean = false,
    /** Seconds until the friend comes out or goes in. */
    val friendLeft: Float = EggScoring.FIRST_FRIEND_SECONDS,
    /** How far out of the window the friend is, 0..1, for drawing. */
    val friendShown: Float = 0f,
    val notice: EggNotice? = null,
    val noticeAge: Float = 0f,
    /** Seconds since the last catch and since game over, for drawing. */
    val catchAge: Float = 99f,
    val overAge: Float = 0f,
    val moves: Int = 0,
    val laid: Int = 0,
    val rolls: Int = 0,
    val misses: Int = 0,
    val milestones: Int = 0,
    val recoveries: Int = 0,
) {
    val isOver: Boolean get() = status == EggStatus.GameOver

    /** A round that would be lost by leaving. */
    val isActive: Boolean get() = !isOver && (status == EggStatus.Playing || status == EggStatus.Paused)
}
