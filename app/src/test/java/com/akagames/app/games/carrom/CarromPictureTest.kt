package com.akagames.app.games.carrom

import android.graphics.Bitmap
import android.view.View
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.PI
import kotlin.math.hypot

/** What is drawn on the board: the coins where the game has them, from every side, and the tutorial's examples. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-port-xhdpi")
class CarromPictureTest {
    @get:Rule val compose = createComposeRule()

    private fun save(name: String, b: Bitmap) {
        File("build/screenshots").apply { mkdirs() }.resolve("$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private lateinit var view: View

    /** The square of [side] dp in the top left corner. */
    private fun picture(side: Int): Bitmap {
        compose.waitForIdle()
        val whole = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(android.graphics.Canvas(it)) }
        val px = (side * view.resources.displayMetrics.density).toInt()
        return Bitmap.createBitmap(whole, 0, 0, px, px)
    }

    @Test fun theTutorialsExamples() {
        var step by mutableStateOf(0)
        var time by mutableStateOf(0f)
        compose.setContent {
            view = LocalView.current
            Box(Modifier.size(300.dp)) {
                BoardBox(BoardLook.Classic, { 0f }, Modifier.fillMaxSize()) { side ->
                    val pictures = rememberPieces(CoinLook.Classic, StrikerLook.Ivory, side)
                    val players = androidx.compose.runtime.remember { CarromLessons.all.map { DemoPlayer(it.demo) } }
                    Canvas(Modifier.fillMaxSize()) { players[step].draw(this, time, pictures, BoardSpace(size.minDimension, 0f)) }
                }
            }
        }
        for (i in CarromLessons.all.indices) for ((k, t) in listOf(1.9f, 2.75f, 4.9f).withIndex()) {
            step = i; time = t
            compose.waitForIdle()
            save("carrom_demo_${i + 1}_$k", picture(300))
        }
    }

    @Test fun everyCoinIsDrawnWhereItLiesFromAllFourSides() {
        val w = CarromWorld.rack(true, kotlin.random.Random(4))
        val frame = TableFrame(FloatArray(Pieces.COUNT) { w.x[it].toFloat() }, FloatArray(Pieces.COUNT) { w.y[it].toFloat() }, w.on.copyOf())
        assertTrue((1..19).all { w.on[it] })
        assertTrue("Queen in the middle", hypot(w.x[Pieces.QUEEN] - 370, w.y[Pieces.QUEEN] - 370) < 1)
        assertTrue("all in the circle", (1..19).all { hypot(w.x[it] - 370, w.y[it] - 370) + CarromBoard.COIN_R <= CarromBoard.CENTRE_R + 1 })
        var side by mutableStateOf(0)
        compose.setContent {
            view = LocalView.current
            Box(Modifier.size(370.dp)) {
                BoardBox(BoardLook.Classic, { side.toFloat() }, Modifier.fillMaxSize()) { px ->
                    val pictures = rememberPieces(CoinLook.Classic, StrikerLook.Ivory, px)
                    Canvas(Modifier.fillMaxSize()) {
                        val space = BoardSpace(size.minDimension, side.toFloat())
                        drawPieces(frame, pictures, space)
                        drawAim(CarromAim(angle = -PI / 2 + 0.2, power = 0.6, pulling = true), aimPreview(w.seenFrom(side), 370.0, CarromBoard.BASE_Y, -PI / 2 + 0.2), AimGuide.Full, side, false, pictures, space, 0f)
                    }
                }
            }
        }
        for (s in 0..3) {
            side = s
            compose.waitForIdle()
            val b = picture(370)
            val space = BoardSpace(b.width.toFloat(), s.toFloat())
            for (i in 1..19) {
                val at = space.at(frame.x[i], frame.y[i])
                val r = Pieces.radius(i).toFloat() * space.scale
                // Somewhere between the rings and the middle, averaged.
                var red = 0; var green = 0; var blue = 0; var n = 0
                for (dx in -3..3) for (dy in -3..3) { val c = b.getPixel((at.x + dx * r / 5).toInt(), (at.y + dy * r / 5).toInt()); red += c shr 16 and 255; green += c shr 8 and 255; blue += c and 255; n++ }
                red /= n; green /= n; blue /= n
                val seen = if (red > green * 2) "queen" else if (red + green + blue > 420) "white" else "black"
                val is_ = when (i) { Pieces.QUEEN -> "queen"; in Pieces.WHITE -> "white"; else -> "black" }
                assertTrue("side $s piece $i: $red $green $blue", seen == is_)
            }
            save("carrom_side_$s", b)
        }
    }
}
