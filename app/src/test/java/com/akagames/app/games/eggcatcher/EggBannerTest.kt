package com.akagames.app.games.eggcatcher

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Draws the home banner with the game's own art into build/screenshots/egg_banner.png. To renew
 * res/drawable-nodpi/banner_eggcatcher.webp after the art changes, scale that to 555 x 274 and save it as WebP.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class EggBannerTest {
    @Test fun drawsTheBanner() {
        val bmp = Bitmap.createBitmap(555 * 3, 274 * 3, Bitmap.Config.ARGB_8888)
        // Bruno reaching for the upper right ramp, with room for the title on the left.
        val left = 33f
        val top = 29.6f
        val k = bmp.width / (EggField.WIDTH - left)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bmp.asImageBitmap()), Size(bmp.width.toFloat(), bmp.height.toFloat())) {
            scale(k, k, Offset.Zero) {
                translate(-left, -top) {
                    drawFarm()
                    for (lane in Lane.entries) drawHen(lane, 0f, resting = false, time = 0f)
                    drawBear(Lane.UpperRight)
                    drawEggState(Egg(1, Lane.UpperRight, EggPhase.Falling, 0.9f))
                    drawEggState(Egg(2, Lane.UpperRight, EggPhase.Falling, 0.3f))
                    drawEggState(Egg(3, Lane.LowerRight, EggPhase.Falling, 0.5f))
                }
            }
        }
        File("build/screenshots").apply { mkdirs() }.resolve("egg_banner.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val basket = EggField.basket(Lane.UpperRight) + Offset(1.7f, 1.6f)
        assertEquals("the basket is ink", Ink.toArgb(), bmp.getPixel(((basket.x - left) * k).toInt(), ((basket.y - top) * k).toInt()))
        assertTrue("the ink stays off the title's side", bmp.getPixel(200, 200) != Ink.toArgb())
    }
}
