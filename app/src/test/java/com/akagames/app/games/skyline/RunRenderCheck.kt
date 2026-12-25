package com.akagames.app.games.skyline

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.akagames.app.games.hd.RenderCheckKit
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Draws the run and the menu's character into pictures, off the phone, with Filament built for this
 * computer; see [RenderCheckKit] for how to run it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class RunRenderCheck {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    /** Plays seed [seed] to [metres], and on until [until] is so. */
    private fun sim(seed: Int, metres: Float, until: (RunSim) -> Boolean): RunSim {
        val sim = RunSim(seed)
        val player = AutoRunner(sim)
        player.run(metres)
        var n = 0
        while (!until(sim) && n++ < 20_000 && sim.status == RunStatus.Running) { player.think(); sim.advance(1 / 60f) }
        return sim
    }

    @Test fun run() {
        assumeTrue(RenderCheckKit.jni != null)
        RenderCheckKit.load()
        val shots = listOf(
            Triple("run_start", RunnerLook.Rafi) { _: Int -> sim(4, 8f) { true } },
            Triple("run_jump", RunnerLook.Tara) { _: Int -> sim(9, 260f) { it.z > 1.3f && it.tally.coins > 0 } },
            Triple("run_slide", RunnerLook.Shade) { _: Int -> sim(12, 700f) { it.sliding > 0.3f } },
            Triple("run_sunset", RunnerLook.Nova) { _: Int -> sim(3, 900f) { true } },
            Triple("run_night", RunnerLook.Bolt) { _: Int -> sim(8, 1500f) { true } },
            Triple("run_gap", RunnerLook.Bao) { _: Int -> sim(6, 420f) { r -> r.z > 1f && !r.course.roofAt(r.s) } },
            Triple("run_crash", RunnerLook.Rafi) { _: Int -> RunSim(2).apply { start(); while (status == RunStatus.Running) advance(1 / 60f); repeat(40) { advance(1 / 60f) } } },
        )
        for ((name, look, make) in shots) {
            if (!RenderCheckKit.wanted(name)) continue
            val sim = make(0)
            val stage = RunStage(context, { sim }, look)
            RenderCheckKit.save(name, W, H, stage.renderOffscreen(W, H, 10) { sim.advance(1 / 240f) })
            stage.destroy()
        }
    }

    /** The picture on the game's page. */
    @Test fun banner() {
        assumeTrue(RenderCheckKit.jni != null)
        if (!RenderCheckKit.wanted("banner")) return
        RenderCheckKit.load()
        for (seed in listOf(6, 9, 15, 21)) {
            val sim = sim(seed, 330f + seed * 9) { it.z > 0.9f && it.course.coins.count { c -> c.s - it.s in 2f..22f } > 5 }
            val stage = RunStage(context, { sim }, RunnerLook.Rafi)
            RenderCheckKit.save("banner_$seed", BW, BH, stage.renderOffscreen(BW, BH, 10) { sim.advance(1 / 240f) })
            stage.destroy()
        }
    }

    @Test fun characters() {
        assumeTrue(RenderCheckKit.jni != null)
        if (!RenderCheckKit.wanted("characters")) return
        RenderCheckKit.load()
        var look = RunnerLook.Rafi
        val stage = RunnerStage(context) { look }
        for (r in RunnerLook.entries) {
            look = r
            RenderCheckKit.save("runner_${r.name.lowercase()}", 360, 480, stage.renderOffscreen(360, 480, 12))
        }
        stage.destroy()
    }

    private companion object {
        const val BW = 1110
        const val BH = 552
        const val W = 412
        const val H = 892
    }
}
