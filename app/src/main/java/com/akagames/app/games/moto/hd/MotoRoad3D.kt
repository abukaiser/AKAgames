package com.akagames.app.games.moto.hd

import com.akagames.app.games.hd.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.akagames.app.games.moto.MotoCourse
import com.akagames.app.games.moto.MotoScene
import com.akagames.app.games.moto.MotoSim
import com.akagames.app.games.moto.MotoStatus
import com.akagames.app.games.moto.MotoView
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * The ride drawn in 3D by Filament, with falling snow, speed lines and the red flash of a crash
 * drawn over it. [frame] ticks every frame; [sim] is read each frame. Calls [onFailed] if 3D
 * cannot be shown, so the classic renderer can take over.
 */
@Composable
internal fun MotoRoad3D(
    sim: MotoSim,
    simNow: () -> MotoSim?,
    view: MotoView,
    frame: State<Long>,
    onFailed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewNow by rememberUpdatedState(view)
    val simSource by rememberUpdatedState(simNow)
    Box(modifier) {
        FilamentSurface(
            key = sim.scene to sim.spec.bike,
            create = { ctx -> MotoRideStage(ctx, { simSource() }, { viewNow }, sim.scene, sim.spec.bike) },
            onFailed = onFailed,
            modifier = Modifier.fillMaxSize(),
        )
        val effects = remember { MotoEffects() }
        Canvas(Modifier.fillMaxSize()) {
            frame.value
            val s = simSource() ?: return@Canvas
            with(effects) { draw(s) }
        }
    }
}

/** Snow, speed lines and the crash flash, drawn over the 3D view. */
internal class MotoEffects {
    private var lastNanos = 0L
    private var clock = 0f

    fun DrawScope.draw(sim: MotoSim) {
        val now = System.nanoTime()
        val dt = if (lastNanos == 0L) 0f else ((now - lastNanos) / 1e9f).coerceIn(0f, 0.1f)
        lastNanos = now
        clock += dt
        val w = size.width
        val h = size.height
        if (sim.scene == MotoScene.Snow && MotoCourse.tunnelAt(sim.scene, sim.s) == null) snow(w, h, sim)
        speedLines(sim, w, h)
        if (sim.status == MotoStatus.Crashed) {
            val a = (0.45f - sim.crashAge * 0.3f).coerceIn(0f, 0.45f)
            if (a > 0f) drawRect(Color(0xFFB91C1C).copy(alpha = a))
        }
    }

    private fun DrawScope.snow(w: Float, h: Float, sim: MotoSim) {
        val rush = sim.speed * 0.02f
        for (i in 0 until 90) {
            val seedX = (MotoCourse.hash(i, 13) % 1000) / 1000f
            val seedY = (MotoCourse.hash(i, 17) % 1000) / 1000f
            val sp = 0.08f + (i % 5) * 0.03f
            val t = (seedY + clock * (sp + rush * 0.05f)) % 1f
            // Flakes stream outwards from the middle as you ride.
            val x = w / 2 + (seedX - 0.5f) * w * (1f + t * rush * 2f)
            val y = -h * 0.1f + t * h * 1.2f
            drawCircle(Color.White.copy(alpha = 0.75f), 1.2f + (i % 3) * 0.8f + t * 1.5f, Offset(x, y))
        }
    }

    private fun DrawScope.speedLines(sim: MotoSim, w: Float, h: Float) {
        val strength = ((sim.kmh - 150f) / 120f).coerceIn(0f, 1f)
        if (strength <= 0f || sim.status != MotoStatus.Running) return
        val c = Offset(w / 2, h * 0.45f)
        val reach = w * 0.75f
        for (i in 0 until 20) {
            val hs = MotoCourse.hash(i, 11)
            val ang = (hs % 360) * 0.01745f
            val dx = cos(ang)
            val dy = sin(ang)
            if (abs(dx) < 0.55f) continue
            val t = (clock * (1.7f + (hs shr 9) % 10 * 0.12f) + (hs shr 4) % 100 / 100f) % 1f
            val r0 = reach * (0.3f + t * 0.8f)
            val r1 = r0 + reach * (0.08f + t * 0.2f)
            drawLine(
                Color.White.copy(alpha = 0.3f * strength * t),
                Offset(c.x + dx * r0, c.y + dy * r0 * 0.6f),
                Offset(c.x + dx * r1, c.y + dy * r1 * 0.6f),
                strokeWidth = 1.5f + t * 3f,
            )
        }
    }
}
