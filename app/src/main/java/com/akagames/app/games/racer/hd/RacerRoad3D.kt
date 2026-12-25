package com.akagames.app.games.racer.hd

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.akagames.app.games.hd.FilamentSurface
import com.akagames.app.games.racer.RacerCar
import com.akagames.app.games.racer.RacerState
import com.akagames.app.games.racer.RacerView
import com.akagames.app.games.racer.buildFrame
import com.akagames.app.games.racer.drawCrashEffects
import com.akagames.app.games.racer.drawKnock
import com.akagames.app.games.racer.drawSpeedStreaks

/**
 * The run drawn in 3D by Filament, with the speed streaks and the crash (a cracked windscreen
 * from the driver's seat, a red flash from behind) drawn over it. Calls [onFailed] if 3D cannot
 * be shown, so the classic drawing can take over.
 */
@Composable
internal fun RacerRoad3D(
    /** What to draw over the road, read while drawing. */
    drawn: () -> RacerState,
    /** The game as it is right now, read by the 3D view on each of its frames. */
    live: () -> RacerState,
    view: RacerView,
    car: RacerCar,
    onFailed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val liveNow by rememberUpdatedState(live)
    val viewNow by rememberUpdatedState(view)
    Box(modifier) {
        FilamentSurface(
            key = car,
            create = { ctx -> RacerRideStage(ctx, { liveNow() }, { viewNow }, car) },
            onFailed = onFailed,
            modifier = Modifier.fillMaxSize(),
        )
        Canvas(Modifier.fillMaxSize()) {
            val game = drawn()
            val frame = buildFrame(game, view, car, size.width, size.height, 0f)
            drawSpeedStreaks(frame)
            if (game.isOver) {
                if (view == RacerView.Cockpit) {
                    drawCrashEffects(frame)
                } else {
                    val a = (0.45f - game.crashAge * 0.3f).coerceIn(0f, 0.45f)
                    if (a > 0f) drawRect(Color(0xFFB91C1C).copy(alpha = a))
                }
            } else {
                drawKnock(game)
            }
        }
    }
}
