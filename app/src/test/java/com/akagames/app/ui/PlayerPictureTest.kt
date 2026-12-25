package com.akagames.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.ExifInterface
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import com.akagames.app.games.carrom.CarromMsg
import com.akagames.app.games.carrom.CarromRules
import com.akagames.app.games.carrom.CarromWire
import com.akagames.app.games.spades.AvatarDialog
import com.akagames.app.games.spades.Seat
import com.akagames.app.games.spades.SpadesAvatar
import com.akagames.app.games.spades.SpadesMsg
import com.akagames.app.games.spades.SpadesWire
import com.akagames.app.games.spades.photoAvatar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.random.Random

/** The photo a player picks from the phone's gallery, shown in every game played with friends. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-port-xhdpi")
class PlayerPictureTest {
    @get:Rule val tmp = TemporaryFolder()
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    /** A photo as a camera stores it: [w] by [h], the middle square red, green / blue, yellow. */
    private fun photo(w: Int, h: Int, orientation: Int? = null, noise: Boolean = false): Uri {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); val p = Paint()
        fun fill(color: Int, l: Int, t: Int, r: Int, bottom: Int) { p.color = color; c.drawRect(l.toFloat(), t.toFloat(), r.toFloat(), bottom.toFloat(), p) }
        fill(Color.RED, 0, 0, w / 2, h / 2); fill(Color.GREEN, w / 2, 0, w, h / 2)
        fill(Color.BLUE, 0, h / 2, w / 2, h); fill(Color.YELLOW, w / 2, h / 2, w, h)
        if (noise) { val r = Random(1); b.setPixels(IntArray(w * h) { r.nextInt() or (0xFF shl 24) }, 0, w, 0, 0, w, h) }
        val f = tmp.newFile("photo$w$h$orientation$noise.jpg")
        f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        if (orientation != null) ExifInterface(f.path).apply { setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString()); saveAttributes() }
        return Uri.fromFile(f)
    }

    /** The colours of the four quarters: top left, top right, bottom left, bottom right. */
    private fun quarters(avatar: String): String {
        assertEquals("the other phones take it", avatar, SpadesAvatar.clean(avatar))
        val bytes = SpadesAvatar.photoOf(avatar)!!
        val b = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        assertEquals(b.width, b.height)
        val q = b.width / 4
        return listOf(q to q, 3 * q to q, q to 3 * q, 3 * q to 3 * q).joinToString("") { (x, y) ->
            val c = b.getPixel(x, y)
            when (listOf(Color.red(c) > 128, Color.green(c) > 128, Color.blue(c) > 128)) {
                listOf(true, false, false) -> "R"; listOf(false, true, false) -> "G"
                listOf(false, false, true) -> "B"; listOf(true, true, false) -> "Y"; else -> "?"
            }
        }
    }

    @Test fun photosAreSquareSmallAndTheRightWayUp() {
        assertEquals("RGBY", quarters(photoAvatar(context, photo(1200, 900))!!))
        assertEquals("RGBY", quarters(photoAvatar(context, photo(80, 300))!!))
        for ((orientation, wanted) in mapOf(1 to "RGBY", 2 to "GRYB", 3 to "YBGR", 4 to "BYRG", 5 to "RBGY", 6 to "BRYG", 7 to "YGBR", 8 to "GYRB")) {
            assertEquals("orientation $orientation", wanted, quarters(photoAvatar(context, photo(1200, 900, orientation))!!))
        }
        // The busiest photo there can be still fits, a smaller one if need be.
        assertNotNull(photoAvatar(context, photo(700, 700, noise = true)))
    }

    @Test fun aFileThatIsNoPhotoIsRefused() {
        assertNull(photoAvatar(context, Uri.fromFile(tmp.newFile("empty.jpg"))))
        assertNull(photoAvatar(context, Uri.fromFile(tmp.newFile("text.jpg").apply { writeText("not a photo") })))
        assertNull(photoAvatar(context, Uri.fromFile(File(tmp.root, "gone.jpg"))))
    }

    @Test fun fourPhotosFitInAMessage() {
        val biggest = "p:" + "A".repeat(SpadesAvatar.MAX)
        val seats = List(4) { Seat.Friend("Player number $it", avatar = biggest) }
        val spades = SpadesWire.encode(SpadesMsg.Lobby(seats, 1, emptyList(), 500))
        assertEquals(seats, (SpadesWire.decode(spades) as SpadesMsg.Lobby).seats)
        val carrom = CarromWire.encode(CarromMsg.Lobby(seats, 1, CarromRules(), "Host"))
        assertEquals(seats, (CarromWire.decode(carrom) as CarromMsg.Lobby).seats)
    }

    @Test fun theDialogOpensTheGalleryAndSaysWhenAPhotoCantBeRead() {
        var answer: Uri? = null
        var opened = 0
        val picked = mutableListOf<String>()
        val gallery = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                    opened++
                    @Suppress("UNCHECKED_CAST") dispatchResult(requestCode, answer as O)
                }
            }
        }
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides gallery) { AvatarDialog("", { picked += it }, {}) }
        }
        fun failed() = compose.onAllNodesWithTag("spades_avatar_failed").fetchSemanticsNodes().isNotEmpty()
        fun choose() = compose.onNodeWithTag("spades_avatar_photo").performClick()
        // Coming back without a photo changes nothing.
        choose(); compose.waitForIdle()
        assertTrue(opened == 1 && picked.isEmpty() && !failed())
        answer = Uri.fromFile(tmp.newFile("broken.jpg"))
        choose(); compose.waitUntil(30_000) { compose.waitForIdle(); failed() }
        assertTrue(picked.isEmpty())
        answer = photo(1200, 900, 6)
        choose(); compose.waitUntil(30_000) { compose.waitForIdle(); picked.isNotEmpty() }
        assertEquals("BRYG", quarters(picked.single()))
        assertTrue(!failed())
    }
}
