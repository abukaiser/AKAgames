package com.akagames.app.games.racer.city

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.akagames.app.R

/** One of your cars: its top-down picture, laid over a body raised from the picture's outline. */
internal class CarSkin(val car: CityCar, val bitmap: Bitmap, val shape: SkinShape, val fine: CarMesh, val coarse: CarMesh) {
    val paint = Paint().apply {
        shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        isFilterBitmap = true
        isAntiAlias = true
    }
}

/** Loads each car's picture once, the first time it is drawn. */
internal class CarSkins(private val context: Context) {
    private val loaded = HashMap<CityCar, CarSkin?>()

    fun of(car: CityCar): CarSkin? = synchronized(loaded) { loaded.getOrPut(car) { load(car) } }

    private fun load(car: CityCar): CarSkin? = runCatching {
        val (res, shape) = SHAPES[car] ?: return@runCatching null
        val bitmap = BitmapFactory.decodeResource(context.resources, res, BitmapFactory.Options().apply { inScaled = false })
            ?: return@runCatching null
        // A small copy for the outline and the flat colours.
        val ah = 128
        val aw = (ah * bitmap.width / bitmap.height).coerceAtLeast(8)
        val small = Bitmap.createScaledBitmap(bitmap, aw, ah, true)
        val colors = IntArray(aw * ah)
        small.getPixels(colors, 0, aw, 0, 0, aw, ah)
        if (small !== bitmap) small.recycle()
        val alpha = FloatArray(aw * ah) { ((colors[it] ushr 24) and 0xFF) / 255f }
        CarSkin(
            car, bitmap, shape,
            CarMeshes.skin(alpha, aw, ah, colors, bitmap.width, bitmap.height, shape, fine = true),
            CarMeshes.skin(alpha, aw, ah, colors, bitmap.width, bitmap.height, shape, fine = false),
        )
    }.getOrNull()

    companion object {
        @Volatile private var shared: CarSkins? = null

        fun get(context: Context): CarSkins = shared ?: synchronized(this) {
            shared ?: CarSkins(context.applicationContext).also { shared = it }
        }

        private val SHAPES = mapOf(
            CityCar.Gt to (R.drawable.city_car_gt to SkinShape(
                length = 4.4f, sill = 0.26f, body = 0.9f, edge = 0.45f, rounded = true,
                noseHeight = 0.6f, noseLength = 1.0f, tailHeight = 0.82f, tailLength = 0.4f,
                canopyAt = 0.545f, canopyLength = 0.25f, canopyWidth = 0.33f, canopy = 0.38f,
                frontWheel = 0.25f, rearWheel = 0.74f, wheelB = 0.85f, wheelR = 0.35f, wheelW = 0.3f, eye = 1.16f,
            )),
            CityCar.Volt to (R.drawable.city_car_volt to SkinShape(
                length = 4.5f, sill = 0.24f, body = 0.82f, edge = 0.45f, rounded = true,
                noseHeight = 0.5f, noseLength = 1.1f, tailHeight = 0.78f, tailLength = 0.35f,
                canopyAt = 0.48f, canopyLength = 0.28f, canopyWidth = 0.22f, canopy = 0.4f,
                frontWheel = 0.24f, rearWheel = 0.756f, wheelB = 0.845f, wheelR = 0.36f, wheelW = 0.32f, eye = 1.1f,
            )),
            CityCar.Phantom to (R.drawable.city_car_phantom to SkinShape(
                length = 4.6f, sill = 0.22f, body = 0.8f, edge = 0.4f, rounded = true,
                noseHeight = 0.45f, noseLength = 1.2f, tailHeight = 0.75f, tailLength = 0.3f,
                canopyAt = 0.424f, canopyLength = 0.17f, canopyWidth = 0.17f, canopy = 0.38f,
                frontWheel = 0.21f, rearWheel = 0.75f, wheelB = 0.85f, wheelR = 0.36f, wheelW = 0.32f, eye = 1.06f,
            )),
            CityCar.Formula to (R.drawable.city_car_formula to SkinShape(
                length = 4.8f, sill = 0.1f, body = 0.58f, edge = 0.42f, rounded = false,
                noseHeight = 0.3f, noseLength = 1.4f, tailHeight = 0.58f, tailLength = 0.1f,
                canopyAt = 0.5f, canopyLength = 0.1f, canopyWidth = 0.1f, canopy = 0.2f,
                frontWheel = 0.245f, rearWheel = 0.777f, wheelB = 0.77f, wheelR = 0.36f, wheelW = 0.44f,
                openWheels = true, headAt = 0.02f, tailAt = 0.99f, lightB = 0.1f, eye = 0.95f,
            )),
        )
    }
}

@Composable
internal fun rememberCarSkins(): CarSkins {
    val context = LocalContext.current
    return remember(context) { CarSkins.get(context) }
}
