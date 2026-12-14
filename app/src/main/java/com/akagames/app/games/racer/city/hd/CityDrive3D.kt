package com.akagames.app.games.racer.city.hd

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import com.akagames.app.games.hd.FilamentSurface
import com.akagames.app.games.racer.city.CarSkins
import com.akagames.app.games.racer.city.CitySim
import com.akagames.app.games.racer.city.CityView

/**
 * A City Mission drawn in 3D by Filament. [sim] is read every frame. Calls [onFailed] if 3D cannot
 * be shown, so the classic drawing can take over.
 */
@Composable
internal fun CityDrive3D(
    sim: CitySim,
    view: CityView,
    skins: CarSkins,
    onFailed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val simNow by rememberUpdatedState(sim)
    val viewNow by rememberUpdatedState(view)
    FilamentSurface(
        key = sim.mission.number to sim.spec.car,
        create = { ctx -> CityDriveStage(ctx, { simNow }, { viewNow }, sim.mission.time, sim.spec.car, skins) },
        onFailed = onFailed,
        modifier = modifier,
    )
}
