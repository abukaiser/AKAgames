package com.akagames.app.games.hd

import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntSize
import com.akagames.app.R
import com.akagames.app.games.moto.Bike
import com.akagames.app.games.racer.RacerCar
import com.akagames.app.games.racer.city.CityCar
import kotlin.math.roundToInt

/**
 * The small pictures of the cars and bikes in the garages' lists, drawn once in 3D off the phone
 * (`IconRenderCheck`, then `art/moto3d/icons.py`) on a clear background.
 */
internal object Pictures3D {
    @DrawableRes
    fun of(car: CityCar): Int = when (car) {
        CityCar.Gt -> R.drawable.car3d_city_gt
        CityCar.Compact -> R.drawable.car3d_city_compact
        CityCar.Courier -> R.drawable.car3d_city_courier
        CityCar.Sedan -> R.drawable.car3d_city_sedan
        CityCar.Ranger -> R.drawable.car3d_city_ranger
        CityCar.Volt -> R.drawable.car3d_city_volt
        CityCar.Taxi -> R.drawable.car3d_city_taxi
        CityCar.Coupe -> R.drawable.car3d_city_coupe
        CityCar.Phantom -> R.drawable.car3d_city_phantom
        CityCar.Formula -> R.drawable.car3d_city_formula
    }

    @DrawableRes
    fun of(car: RacerCar): Int = when (car) {
        RacerCar.Coupe -> R.drawable.car3d_highway_coupe
        RacerCar.Muscle -> R.drawable.car3d_highway_muscle
        RacerCar.Rally -> R.drawable.car3d_highway_rally
    }

    @DrawableRes
    fun of(bike: Bike): Int = when (bike) {
        Bike.Rookie -> R.drawable.bike3d_rookie
        Bike.Breeze -> R.drawable.bike3d_breeze
        Bike.Dart -> R.drawable.bike3d_dart
        Bike.Nomad -> R.drawable.bike3d_nomad
        Bike.Classic -> R.drawable.bike3d_classic
        Bike.Ranger -> R.drawable.bike3d_ranger
        Bike.Raptor -> R.drawable.bike3d_raptor
        Bike.Voyager -> R.drawable.bike3d_voyager
        Bike.Storm -> R.drawable.bike3d_storm
        Bike.Pulse -> R.drawable.bike3d_pulse
        Bike.Comet -> R.drawable.bike3d_comet
        Bike.Apex -> R.drawable.bike3d_apex
    }
}

/** Draws [image] as tall as the canvas, from its left edge. */
internal fun DrawScope.drawPictureAtStart(image: ImageBitmap) {
    val h = size.height
    val w = h * image.width / image.height
    drawImage(image, dstSize = IntSize(w.roundToInt(), h.roundToInt()))
}
