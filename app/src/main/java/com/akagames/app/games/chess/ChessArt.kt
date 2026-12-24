package com.akagames.app.games.chess

import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.akagames.app.R

/** The board's colours: [light] and [dark] squares, the [frame] round them, and the [room] behind. */
enum class BoardTheme(val label: String, val light: Color, val dark: Color, val frame: Color, val room: List<Color>, val wood: Boolean = false) {
    Walnut("Walnut", Color(0xFFF0D3A4), Color(0xFF9A5F33), Color(0xFF4B2712), listOf(Color(0xFF4A3423), Color(0xFF231710), Color(0xFF110B07)), wood = true),
    Forest("Forest", Color(0xFFEFE9CF), Color(0xFF5E8650), Color(0xFF28422A), listOf(Color(0xFF2B4636), Color(0xFF14251C), Color(0xFF09120D))),
    Ocean("Ocean", Color(0xFFE3EDF4), Color(0xFF5784A8), Color(0xFF1F3C57), listOf(Color(0xFF24415E), Color(0xFF112236), Color(0xFF08111C))),
    Ebony("Ebony", Color(0xFFDDBE92), Color(0xFF4E342A), Color(0xFF1E120D), listOf(Color(0xFF39322E), Color(0xFF1A1614), Color(0xFF0C0A09)), wood = true),
    Slate("Slate", Color(0xFFDDE0E4), Color(0xFF7B8593), Color(0xFF343B46), listOf(Color(0xFF3A4350), Color(0xFF1B2028), Color(0xFF0D1014))),
    Plum("Plum", Color(0xFFF1E4F0), Color(0xFF8F6A9E), Color(0xFF452C52), listOf(Color(0xFF47305A), Color(0xFF211629), Color(0xFF100A14))),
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

    fun picture(kind: PieceKind, side: ChessSide) = (if (side == ChessSide.White) white else black)[kind.ordinal]
}

/** The twelve pieces of a set, ready to draw. */
internal class PieceImages(private val images: Map<Int, ImageBitmap>) {
    /** By the code [ChessPosition.at] gives. */
    operator fun get(code: Int) = images.getValue(code)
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

/** The empty board as one picture, [px] wide, so it isn't drawn square by square in every frame. */
@Composable
internal fun rememberBoardPicture(theme: BoardTheme, px: Int): ImageBitmap {
    val resources = LocalContext.current.resources
    val density = LocalDensity.current
    return remember(theme, px) {
        val grain = if (theme.wood) BitmapFactory.decodeResource(resources, R.drawable.chess_grain, BitmapFactory.Options().apply { inScaled = false }).asImageBitmap() else null
        val picture = ImageBitmap(px.coerceAtLeast(8), px.coerceAtLeast(8))
        CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(picture), Size(picture.width.toFloat(), picture.height.toFloat())) {
            val s = size.width / 8
            for (row in 0..7) for (col in 0..7) {
                val at = Offset(col * s, row * s)
                val light = (row + col) % 2 == 0
                drawRect(if (light) theme.light else theme.dark, at, Size(s + 1, s + 1))
                // Every square is cut from another part of the plank.
                if (grain != null) drawImage(
                    grain, IntOffset((row * 97 + col * 151) % 352, (row * 131 + col * 67) % 352), IntSize(160, 160),
                    IntOffset(at.x.toInt(), at.y.toInt()), IntSize(s.toInt() + 1, s.toInt() + 1), alpha = if (light) 0.75f else 1f, blendMode = BlendMode.Multiply,
                )
                drawRect(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.10f), Color.Black.copy(alpha = 0.07f)), at, Offset(at.x + s, at.y + s)), at, Size(s + 1, s + 1))
            }
        }
        picture
    }
}
