package com.akagames.app.games.carrom

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** The board with its frame, in board units: what the board pictures show. */
private const val FULL = (CarromBoard.SIZE + CarromBoard.FRAME * 2).toFloat()

/** The pieces' pictures leave a hair of room around the disc. */
private const val PICTURE = 1.02f

internal val CarromGold = Color(0xFFFFD166)
internal val CarromRed = Color(0xFFFF6B5E)
internal val CarromGreen = Color(0xFF4ADE80)

/** The colour of a shot of this [power]: green, amber, red. */
internal fun powerColor(power: Float): Color =
    if (power < 0.5f) lerp(Color(0xFF4ADE80), Color(0xFFFBBF24), power * 2) else lerp(Color(0xFFFBBF24), Color(0xFFEF4444), power * 2 - 1)

/** The pieces' pictures, already scaled to the size they are drawn at so they stay crisp and cheap to draw. */
class PiecePictures(val white: ImageBitmap, val black: ImageBitmap, val queen: ImageBitmap, val striker: ImageBitmap) {
    fun of(piece: Int) = when (piece) {
        Pieces.STRIKER -> striker
        Pieces.QUEEN -> queen
        in Pieces.WHITE -> white
        else -> black
    }
}

/** Pictures for a board [side] pixels wide. */
@Composable
fun rememberPieces(coins: CoinLook, striker: StrikerLook, side: Int): PiecePictures {
    val resources = LocalContext.current.resources
    return remember(coins, striker, side) {
        val scale = side / FULL
        fun picture(id: Int, piece: Int) = scaled(resources, id, max(2, (Pieces.radius(piece) * 2 * PICTURE * scale).roundToInt()))
        PiecePictures(picture(coins.white, 1), picture(coins.black, 10), picture(coins.queen, Pieces.QUEEN), picture(striker.picture, Pieces.STRIKER))
    }
}

private fun scaled(resources: Resources, id: Int, size: Int): ImageBitmap {
    var b = BitmapFactory.decodeResource(resources, id, BitmapFactory.Options().apply { inScaled = false })
    // Halving first averages every pixel in; one big step down would skip most of them.
    while (b.width >= size * 2) b = Bitmap.createScaledBitmap(b, b.width / 2, b.height / 2, true)
    return Bitmap.createScaledBitmap(b, size, size, true).asImageBitmap()
}

/**
 * Where board positions are on the screen, for a board drawn [side] pixels wide and turned so that the
 * player on board side [quarters] has their base line at the bottom (between two sides while it turns).
 */
class BoardSpace(val side: Float, quarters: Float) {
    val scale = side / FULL
    private val c = cos(quarters * PI / 2).toFloat()
    private val s = sin(quarters * PI / 2).toFloat()

    fun at(x: Float, y: Float): Offset {
        val dx = x - CarromBoard.CENTRE.toFloat()
        val dy = y - CarromBoard.CENTRE.toFloat()
        return Offset(side / 2 + (dx * c - dy * s) * scale, side / 2 + (dx * s + dy * c) * scale)
    }

    /** A point as the player on side [from] sees it. */
    fun seen(x: Double, y: Double, from: Int): Offset {
        val (bx, by) = CarromBoard.turn(x, y, from)
        return at(bx.toFloat(), by.toFloat())
    }
}

/** The board, square, with whatever is drawn on it. [content] gets the board's side in pixels. */
@Composable
fun BoardBox(look: BoardLook, quarters: () -> Float, modifier: Modifier = Modifier, content: @Composable (side: Int) -> Unit) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = with(LocalDensity.current) { minOf(maxWidth, maxHeight).roundToPx() }
        Image(
            painterResource(look.picture), contentDescription = null, contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize().graphicsLayer { rotationZ = quarters() * 90f },
        )
        if (side > 0) Box(Modifier.fillMaxSize()) { content(side) }
    }
}

/** Everything lying or moving on the board. Reads [frame] only while drawing, so a moving shot rebuilds nothing. */
@Composable
fun PiecesLayer(frame: State<TableFrame>, pictures: PiecePictures, quarters: () -> Float, modifier: Modifier = Modifier) {
    Canvas(modifier.fillMaxSize()) { drawPieces(frame.value, pictures, BoardSpace(size.minDimension, quarters())) }
}

fun DrawScope.drawPieces(f: TableFrame, pictures: PiecePictures, space: BoardSpace) {
    // Going down: slides to the middle of the pocket, shrinking and darkening, with a ring where it fell.
    for (k in f.sinking) {
        val t = (k.age / CarromTable.SINK_SECONDS).coerceIn(0f, 1f)
        val px = CarromBoard.pocketX[k.pocket].toFloat()
        val py = CarromBoard.pocketY[k.pocket].toFloat()
        val slide = min(1f, t * 1.7f)
        val at = space.at(k.x.toFloat() + (px - k.x.toFloat()) * slide, k.y.toFloat() + (py - k.y.toFloat()) * slide)
        drawPiece(k.piece, at, pictures, space, zoom = 1f - 0.42f * t, alpha = 1f - t * t)
        val ring = if (k.piece == Pieces.STRIKER) CarromRed else if (k.piece == Pieces.QUEEN) Color(0xFFFF8FA3) else CarromGold
        drawCircle(ring.copy(alpha = (1f - t) * 0.85f), (CarromBoard.POCKET_R.toFloat() * (0.95f + t * 0.75f)) * space.scale, space.at(px, py), style = Stroke(4f * space.scale * (1.2f - t)))
    }
    for (i in f.on.indices) if (f.on[i] && i !in f.returning) drawShadow(i, space.at(f.x[i], f.y[i]), space)
    for (i in f.on.indices) if (f.on[i] && i !in f.returning) drawPiece(i, space.at(f.x[i], f.y[i]), pictures, space)
    // Put back by the referee: comes down onto the board.
    for ((i, age) in f.returning) {
        val t = (age / CarromTable.RETURN_SECONDS).coerceIn(0f, 1f)
        val at = space.at(f.x[i], f.y[i])
        drawShadow(i, at + Offset(0f, (1 - t) * 30f * space.scale), space, 0.3f + 0.7f * t)
        drawPiece(i, at - Offset(0f, (1 - t) * (1 - t) * 46f * space.scale), pictures, space, zoom = 1.45f - 0.45f * t, alpha = min(1f, t * 3))
    }
}

internal fun DrawScope.drawShadow(piece: Int, at: Offset, space: BoardSpace, strength: Float = 1f) {
    val r = Pieces.radius(piece).toFloat() * space.scale
    drawCircle(Color.Black.copy(alpha = 0.13f * strength), r * 1.16f, at + Offset(r * 0.1f, r * 0.2f))
    drawCircle(Color.Black.copy(alpha = 0.24f * strength), r * 1.03f, at + Offset(r * 0.07f, r * 0.14f))
}

internal fun DrawScope.drawPiece(piece: Int, at: Offset, pictures: PiecePictures, space: BoardSpace, zoom: Float = 1f, alpha: Float = 1f) {
    val picture = pictures.of(piece)
    withTransform({
        // Moved by parts of a pixel, not whole ones, or slow coins would creep in jerks.
        translate(at.x - picture.width / 2f, at.y - picture.height / 2f)
        if (zoom != 1f) scale(zoom, zoom, Offset(picture.width / 2f, picture.height / 2f))
    }) { drawImage(picture, alpha = alpha) }
}

/**
 * The striker on the base line and the shot being lined up. [from] is the board side of the player
 * whose turn it is; [own] when the person holding the phone is the one aiming; [beat] runs 0..1 for
 * the pulse that says "your turn".
 */
fun DrawScope.drawAim(aim: CarromAim, preview: AimPreview?, guide: AimGuide, from: Int, own: Boolean, pictures: PiecePictures, space: BoardSpace, beat: Float) {
    val u = space.scale
    val striker = space.seen(aim.x, CarromBoard.BASE_Y, from)
    val r = CarromBoard.STRIKER_R.toFloat() * u
    val power = aim.power.toFloat()
    val aiming = aim.pulling && power > 0f

    if (aiming) {
        // The pull, stretching out behind the striker.
        val pull = r + power * 118f * u
        val back = space.seen(aim.x - cos(aim.angle) * 100, CarromBoard.BASE_Y - sin(aim.angle) * 100, from) - striker
        val dir = back / back.getDistance()
        drawCircle(Color.White.copy(alpha = 0.10f), pull, striker)
        drawCircle(Color.White.copy(alpha = 0.4f), pull, striker, style = Stroke(1.6f * u))
        drawLine(powerColor(power).copy(alpha = 0.85f), striker, striker + dir * pull, strokeWidth = (7f + 7f * power) * u, cap = StrokeCap.Round)
        drawCircle(Color.White, 7f * u, striker + dir * pull)
    }
    if (aiming && preview != null) drawGuide(preview, guide, from, space)

    drawShadow(Pieces.STRIKER, striker, space)
    drawPiece(Pieces.STRIKER, striker, pictures, space, alpha = if (aim.blocked) 0.55f else 1f)
    when {
        aim.blocked -> {
            drawCircle(CarromRed, r * 1.12f, striker, style = Stroke(4f * u))
            val d = r * 0.5f
            drawLine(CarromRed, striker + Offset(-d, -d), striker + Offset(d, d), 5f * u, StrokeCap.Round)
            drawLine(CarromRed, striker + Offset(-d, d), striker + Offset(d, -d), 5f * u, StrokeCap.Round)
        }
        own && !aiming -> {
            drawCircle(CarromGold.copy(alpha = 0.9f - 0.6f * beat), r * (1.14f + 0.42f * beat), striker, style = Stroke(3.5f * u))
            drawCircle(CarromGold.copy(alpha = 0.8f), r * 1.12f, striker, style = Stroke(2.4f * u))
        }
        aiming -> drawArc(powerColor(power), -90f, 360f * power, false, striker - Offset(r * 1.2f, r * 1.2f), Size(r * 2.4f, r * 2.4f), style = Stroke(5f * u, cap = StrokeCap.Round))
    }
}

private fun DrawScope.drawGuide(p: AimPreview, guide: AimGuide, from: Int, space: BoardSpace) {
    val u = space.scale
    val short = guide == AimGuide.Short
    var room = if (short) 190f else Float.MAX_VALUE
    val dots = PathEffect.dashPathEffect(floatArrayOf(11f * u, 9f * u))
    fun line(a: Offset, b: Offset, color: Color, width: Float, effect: PathEffect? = null) {
        drawLine(Color.Black.copy(alpha = 0.35f), a + Offset(0f, 1.5f * u), b + Offset(0f, 1.5f * u), width + 2f * u, StrokeCap.Round, effect)
        drawLine(color, a, b, width, StrokeCap.Round, effect)
    }
    for ((a, b) in p.path.zipWithNext()) {
        val from2 = space.seen(a.first, a.second, from)
        val full = space.seen(b.first, b.second, from) - from2
        val length = full.getDistance() / u
        if (length < 1f) continue
        val part = min(1f, room / length)
        line(from2, from2 + full * part, Color.White, 3.4f * u, dots)
        room -= length
        if (room <= 0f) return
    }
    if (short || p.path.size < 2) return
    val end = p.path.last()
    val ghost = space.seen(end.first, end.second, from)
    drawCircle(Color.White.copy(alpha = 0.16f), CarromBoard.STRIKER_R.toFloat() * u, ghost)
    drawCircle(Color.White.copy(alpha = 0.9f), CarromBoard.STRIKER_R.toFloat() * u, ghost, style = Stroke(2.4f * u))
    if (p.hit < 0) return
    val gap = CarromBoard.STRIKER_R + CarromBoard.COIN_R
    val coinX = end.first + p.coinX * gap
    val coinY = end.second + p.coinY * gap
    val reach = CarromBoard.COIN_R + 26 + 105 * p.fullness
    line(space.seen(coinX, coinY, from), space.seen(coinX + p.coinX * reach, coinY + p.coinY * reach, from), CarromGold, 4.4f * u)
    val glance = 24 + 70 * (1 - p.fullness)
    line(ghost, space.seen(end.first + p.strikerX * glance, end.second + p.strikerY * glance, from), Color.White.copy(alpha = 0.75f), 2.6f * u)
}

/** A board with its coins set up, for menus and for choosing designs. */
@Composable
fun BoardPicture(board: BoardLook, coins: CoinLook, striker: StrikerLook, modifier: Modifier = Modifier, queen: Boolean = true) {
    val frame = remember(queen) {
        val w = CarromWorld.rack(queen, kotlin.random.Random(4))
        TableFrame(FloatArray(Pieces.COUNT) { w.x[it].toFloat() }, FloatArray(Pieces.COUNT) { w.y[it].toFloat() }, w.on.copyOf())
    }
    BoardBox(board, { 0f }, modifier) { side ->
        val pictures = rememberPieces(coins, striker, side)
        Canvas(Modifier.fillMaxSize()) {
            val space = BoardSpace(size.minDimension, 0f)
            drawPieces(frame, pictures, space)
            drawAim(CarromAim(), null, AimGuide.Full, 0, own = false, pictures = pictures, space = space, beat = 0f)
        }
    }
}
