package com.akagames.app.sound

/**
 * While the horn sounds, the engine drops back so the horn cuts through it, as it does in a real
 * car. The horn button sets [sounding]; each engine sound multiplies its volume by [engine].
 * (The live engine eases its volume, so the dip and the return are smooth.)
 */
object HornDuck {
    @Volatile var sounding = false

    /** What the engine's volume is multiplied by just now. */
    fun engine(): Float = if (sounding) ENGINE_UNDER_HORN else 1f

    const val ENGINE_UNDER_HORN = 0.35f
}
