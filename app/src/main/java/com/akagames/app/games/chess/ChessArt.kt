package com.akagames.app.games.chess

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.akagames.app.R

/** The board's colours: [light] and [dark] squares, the [frame] round them with its [ink], and the [room] behind. */
enum class BoardTheme(val label: String, val light: Color, val dark: Color, val frame: Color, val ink: Color, val room: List<Color>, val wood: Boolean = false) {
    Walnut("Walnut", Color(0xFFF2CF8B), Color(0xFF8A4B26), Color(0xFFDCAE5C), Color(0xFF3B1D0A), listOf(Color(0xFF7A3218), Color(0xFF4A1C0D), Color(0xFF220B05)), wood = true),
    Forest("Forest", Color(0xFFEFE9CF), Color(0xFF5E8650), Color(0xFF2F5133), Color(0xFFE9E3C4), listOf(Color(0xFF2B4636), Color(0xFF14251C), Color(0xFF09120D))),
    Ocean("Ocean", Color(0xFFE3EDF4), Color(0xFF5784A8), Color(0xFF234766), Color(0xFFDCE9F3), listOf(Color(0xFF24415E), Color(0xFF112236), Color(0xFF08111C))),
    Ebony("Ebony", Color(0xFFF6E3C8), Color(0xFF2B2320), Color(0xFF8C3F20), Color(0xFFFFE6C7), listOf(Color(0xFF14606C), Color(0xFF0A2C36), Color(0xFF041116)), wood = true),
    Slate("Slate", Color(0xFFDDE0E4), Color(0xFF7B8593), Color(0xFF3D4653), Color(0xFFE3E7EC), listOf(Color(0xFF3A4350), Color(0xFF1B2028), Color(0xFF0D1014))),
    Plum("Plum", Color(0xFFF1E4F0), Color(0xFF8F6A9E), Color(0xFF523463), Color(0xFFF1E4F0), listOf(Color(0xFF47305A), Color(0xFF211629), Color(0xFF100A14))),
}

/** How the pieces look. */
enum class PieceTheme(val label: String, private val white: IntArray, private val black: IntArray) {
    Classic(
        "Wood",
        intArrayOf(R.drawable.chess_classic_wp, R.drawable.chess_classic_wn, R.drawable.chess_classic_wb, R.drawable.chess_classic_wr, R.drawable.chess_classic_wq, R.drawable.chess_classic_wk),
        intArrayOf(R.drawable.chess_classic_bp, R.drawable.chess_classic_bn, R.drawable.chess_classic_bb, R.drawable.chess_classic_br, R.drawable.chess_classic_bq, R.drawable.chess_classic_bk),
    ),
    Marble(
        "Marble",
        intArrayOf(R.drawable.chess_marble_wp, R.drawable.chess_marble_wn, R.drawable.chess_marble_wb, R.drawable.chess_marble_wr, R.drawable.chess_marble_wq, R.drawable.chess_marble_wk),
        intArrayOf(R.drawable.chess_marble_bp, R.drawable.chess_marble_bn, R.drawable.chess_marble_bb, R.drawable.chess_marble_br, R.drawable.chess_marble_bq, R.drawable.chess_marble_bk),
    ),
    Silver(
        "Silver & navy",
        intArrayOf(R.drawable.chess_silver_wp, R.drawable.chess_silver_wn, R.drawable.chess_silver_wb, R.drawable.chess_silver_wr, R.drawable.chess_silver_wq, R.drawable.chess_silver_wk),
        intArrayOf(R.drawable.chess_silver_bp, R.drawable.chess_silver_bn, R.drawable.chess_silver_bb, R.drawable.chess_silver_br, R.drawable.chess_silver_bq, R.drawable.chess_silver_bk),
    ),
    Royal(
        "Gold & steel",
        intArrayOf(R.drawable.chess_royal_wp, R.drawable.chess_royal_wn, R.drawable.chess_royal_wb, R.drawable.chess_royal_wr, R.drawable.chess_royal_wq, R.drawable.chess_royal_wk),
        intArrayOf(R.drawable.chess_royal_bp, R.drawable.chess_royal_bn, R.drawable.chess_royal_bb, R.drawable.chess_royal_br, R.drawable.chess_royal_bq, R.drawable.chess_royal_bk),
    ),
    Flat(
        "Flat",
        intArrayOf(R.drawable.chess_flat_wp, R.drawable.chess_flat_wn, R.drawable.chess_flat_wb, R.drawable.chess_flat_wr, R.drawable.chess_flat_wq, R.drawable.chess_flat_wk),
        intArrayOf(R.drawable.chess_flat_bp, R.drawable.chess_flat_bn, R.drawable.chess_flat_bb, R.drawable.chess_flat_br, R.drawable.chess_flat_bq, R.drawable.chess_flat_bk),
    );

    /** Solid pieces stand up over the square behind them; flat ones stay inside their own. */
    val solid get() = this != Flat

    fun picture(kind: PieceKind, side: ChessSide) = (if (side == ChessSide.White) white else black)[kind.ordinal]
}

/** The twelve pieces of a set, ready to draw. */
internal class PieceImages(private val images: Map<Int, ImageBitmap>) {
    /** By the code [ChessPosition.at] gives. */
    operator fun get(code: Int) = images.getValue(code)

    /** The same outlines very small: drawn large again they are blurred, as shadows are. */
    private val shadows = images.mapValues { (_, image) -> image.asAndroidBitmap().let { Bitmap.createScaledBitmap(it, 32, 32 * it.height / it.width, true) }.asImageBitmap() }
    fun shadow(code: Int) = shadows.getValue(code)
}

@Composable
internal fun rememberPieceImages(theme: PieceTheme): PieceImages {
    val resources = LocalContext.current.resources
    return remember(theme) {
        val options = BitmapFactory.Options().apply { inScaled = false }
        PieceImages(buildMap {
            for (side in ChessSide.entries) for (kind in PieceKind.entries)
                put(if (side == ChessSide.White) kind.code else -kind.code, BitmapFactory.decodeResource(resources, theme.picture(kind, side), options).asImageBitmap())
        })
    }
}

/** Where the middle of a solid piece's foot is in its picture, down from the top, in widths (render_chess.py). */
internal const val PIVOT = 1.13f

/** How wide the frame is, in squares. */
internal const val FRAME = 0.36f

/**
 * The empty board with its frame as one picture, [px] wide, so it isn't drawn square by square in every frame.
 * The squares lie a little lower than the frame: light falls on it from the top left.
 */
@Composable
internal fun rememberBoardPicture(theme: BoardTheme, px: Int): ImageBitmap {
    val resources = LocalContext.current.resources
    val density = LocalDensity.current
    return remember(theme, px) {
        val grain = BitmapFactory.decodeResource(resources, R.drawable.chess_grain, BitmapFactory.Options().apply { inScaled = false }).asImageBitmap()
        val picture = ImageBitmap(px.coerceAtLeast(8), px.coerceAtLeast(8))
        CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(picture), Size(picture.width.toFloat(), picture.height.toFloat())) {
            val s = size.width / (8 + 2 * FRAME)
            val f = s * FRAME
            val w = size.width
            val round = CornerRadius(s * 0.14f)
            clipPath(Path().apply { addRoundRect(RoundRect(0f, 0f, w, w, round)) }) {
                // Four planks with mitred corners, each lit according to the way it faces.
                for ((side, shade) in listOf(Color.White.copy(alpha = 0.20f), Color.Black.copy(alpha = 0.10f), Color.Black.copy(alpha = 0.22f), Color.White.copy(alpha = 0.08f)).withIndex()) rotate(90f * side) {
                    clipPath(Path().apply { moveTo(0f, 0f); lineTo(w, 0f); lineTo(w - f - 1, f + 1); lineTo(f + 1, f + 1); close() }) {
                        drawRect(theme.frame, size = Size(w, f + 1))
                        drawImage(grain, IntOffset(0, side * 90), IntSize(512, 40), IntOffset.Zero, IntSize(w.toInt() + 1, f.toInt() + 2), alpha = if (theme.wood) 1f else 0.35f, blendMode = BlendMode.Multiply)
                        drawRect(shade, size = Size(w, f + 1))
                        // Rounded over: bright on the crown, darker towards both edges.
                        drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.White.copy(alpha = 0.22f), Color.Transparent, Color.Black.copy(alpha = 0.30f)), 0f, f), size = Size(w, f + 1))
                    }
                }
            }
            translate(f, f) {
                val all = s * 8
                for (row in 0..7) for (col in 0..7) {
                    val at = Offset(col * s, row * s)
                    val light = (row + col) % 2 == 0
                    drawRect(if (light) theme.light else theme.dark, at, Size(s + 1, s + 1))
                    // Every square is cut from another part of the plank.
                    if (theme.wood) drawImage(
                        grain, IntOffset((row * 97 + col * 151) % 352, (row * 131 + col * 67) % 352), IntSize(160, 160),
                        IntOffset(at.x.toInt(), at.y.toInt()), IntSize(s.toInt() + 1, s.toInt() + 1), alpha = if (light) 0.75f else 1f, blendMode = BlendMode.Multiply,
                    )
                    // Each is a tile of its own: a bright edge on top, a dark one below.
                    drawRect(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.14f), Color.Black.copy(alpha = 0.10f)), at, Offset(at.x + s, at.y + s)), at, Size(s + 1, s + 1))
                    val e = (s * 0.018f).coerceAtLeast(1f)
                    drawRect(Color.White.copy(alpha = 0.16f), at, Size(s, e))
                    drawRect(Color.Black.copy(alpha = 0.18f), Offset(at.x, at.y + s - e), Size(s, e))
                }
                // The light pools in the middle, and the frame throws its shadow in.
                drawRect(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.10f), Color.Transparent, Color.Black.copy(alpha = 0.20f)), Offset(all * 0.45f, all * 0.42f), all * 0.75f), size = Size(all, all))
                drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.50f), Color.Transparent), 0f, s * 0.16f), size = Size(all, s * 0.16f))
                drawRect(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.42f), Color.Transparent), 0f, s * 0.13f), size = Size(s * 0.13f, all))
                drawRect(Color.Black.copy(alpha = 0.55f), size = Size(all, all), style = Stroke((s * 0.035f).coerceAtLeast(1f)))
            }
        }
        picture
    }
}

/** The table the board lies on: polished wood for the wooden boards, plain cloth for the others. */
@Composable
internal fun Modifier.chessRoom(theme: BoardTheme): Modifier {
    val resources = LocalContext.current.resources
    val grain = remember { BitmapFactory.decodeResource(resources, R.drawable.chess_grain, BitmapFactory.Options().apply { inScaled = false }).asImageBitmap() }
    return drawBehind {
        drawRect(Brush.radialGradient(theme.room, Offset(size.width / 2, size.height * 0.42f), maxOf(size.width, size.height) * 0.75f))
        if (theme.wood) {
            // Wide boards side by side, with the grain running along them.
            val h = size.width.coerceAtMost(size.height) * 0.30f
            var y = 0f
            var i = 0
            while (y < size.height) {
                drawImage(grain, IntOffset(0, i * 110 % 330), IntSize(512, 180), IntOffset(0, y.toInt()), IntSize(size.width.toInt() + 1, h.toInt() + 1), alpha = 0.8f, blendMode = BlendMode.Multiply)
                drawRect(Color.Black.copy(alpha = 0.30f), Offset(0f, y), Size(size.width, h * 0.012f))
                y += h; i++
            }
        }
    }
}
