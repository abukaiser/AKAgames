package com.akagames.app.games.chess

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.akagames.app.theme.LocalReducedMotion
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin

/** One piece on its way between two positions: from null it appears, to null it goes. */
internal data class Slide(val code: Int, val from: Int?, val to: Int?)

/** What has to move to get from [a] to [b], whether that is one move, a castling, or moves taken back. */
internal fun slides(a: ChessPosition, b: ChessPosition): List<Slide> {
    val changed = (0..63).filter { a.at(it) != b.at(it) }
    val gone = changed.filter { a.at(it) != 0 }.map { a.at(it) to it }.toMutableList()
    val out = mutableListOf<Slide>()
    val new = changed.filter { b.at(it) != 0 }.toMutableList()
    fun pair(fits: (Int, Int) -> Boolean) {
        for (to in new.toList()) {
            val from = gone.filter { fits(it.first, b.at(to)) }.minByOrNull { (_, s) -> hypot((s % 8 - to % 8).toDouble(), (s / 8 - to / 8).toDouble()) } ?: continue
            gone -= from; new -= to
            out += Slide(b.at(to), from.second, to)
        }
    }
    pair { x, y -> x == y }
    // A pawn that has become something else, or is a pawn again.
    pair { x, y -> x * y > 0 && (abs(x) == 1 || abs(y) == 1) }
    return gone.map { Slide(it.first, it.second, null) } + new.map { Slide(b.at(it), null, it) } + out
}

/**
 * The board with its pieces: tap a piece and then a square, or drag. [player] is the side that may move
 * from here, or null when nobody may (the other's turn, or looking back). [onNo] explains a move that isn't allowed.
 */
@Composable
internal fun ChessBoard(
    position: ChessPosition,
    lastMove: ChessMove?,
    bottom: ChessSide,
    settings: ChessSettings,
    player: ChessSide?,
    modifier: Modifier = Modifier,
    hint: ChessMove? = null,
    onNo: (String) -> Unit = {},
    onPromote: (List<ChessMove>) -> Unit = {},
    onMove: (ChessMove) -> Unit = {},
) {
    val moving = settings.animate && !LocalReducedMotion.current
    val scope = rememberCoroutineScope()
    var shown by remember { mutableStateOf(position) }
    var sliding by remember { mutableStateOf(emptyList<Slide>()) }
    val progress = remember { Animatable(1f) }
    var selected by remember(position) { mutableStateOf<Int?>(null) }
    var dragged by remember(position) { mutableStateOf<Int?>(null) }
    var finger by remember { mutableStateOf(Offset.Zero) }
    /** The square a piece was just dropped on: it is there already and needn't slide. */
    var dropped by remember { mutableStateOf<Int?>(null) }
    var refused by remember { mutableStateOf<Int?>(null) }
    val shake = remember { Animatable(0f) }

    LaunchedEffect(position) {
        if (position == shown) return@LaunchedEffect
        val steps = slides(shown, position).filter { it.to == null || it.to != dropped }
        dropped = null
        if (moving) progress.snapTo(0f)
        sliding = steps
        shown = position
        if (moving) progress.animateTo(1f, tween(210, easing = FastOutSlowInEasing))
        sliding = emptyList()
    }

    val now by rememberUpdatedState(position)
    val who by rememberUpdatedState(player)
    fun attempt(from: Int, to: Int, byHand: Boolean) {
        val moves = now.movesFrom(from).filter { it.to == to }
        if (moves.isNotEmpty()) {
            dropped = if (byHand) to else null
            if (moves.size > 1) onPromote(moves) else onMove(moves[0])
            selected = null
            return
        }
        onNo(
            if (now.exposesKing(from, to)) (if (now.check != null) "Your king is in check" else "That would leave your king in check")
            else "The ${now.kind(from)?.label} can't go there",
        )
        refused = from
        scope.launch { shake.snapTo(1f); shake.animateTo(0f, tween(320)); refused = null }
    }
    fun tap(square: Int) {
        val side = who ?: return
        val from = selected
        when {
            now.side(square) == side -> selected = if (from == square) null else square
            from != null -> { attempt(from, square, byHand = false); selected = null }
        }
    }

    val pictures = rememberPieceImages(settings.pieces)
    val measure = rememberTextMeasurer()
    BoxWithConstraints(modifier.clip(RoundedCornerShape(6.dp)).background(settings.board.frame).border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(6.dp)).padding(5.dp).testTag("chess_board")) {
        val px = with(LocalDensity.current) { minOf(maxWidth, maxHeight).roundToPx() }
        val cell = px / 8f
        val board = rememberBoardPicture(settings.board, px)
        fun place(square: Int) = if (bottom == ChessSide.White) Offset((square % 8) * cell, (7 - square / 8) * cell) else Offset((7 - square % 8) * cell, (square / 8) * cell)
        val turned by rememberUpdatedState(bottom)
        fun squareAt(p: Offset): Int? {
            val c = (p.x / cell).toInt(); val r = (p.y / cell).toInt()
            if (p.x < 0 || p.y < 0 || c !in 0..7 || r !in 0..7) return null
            return if (turned == ChessSide.White) (7 - r) * 8 + c else r * 8 + 7 - c
        }
        val screen = LocalDensity.current
        val names = remember(px, settings.board) {
            fun style(on: Color) = TextStyle(color = on, fontWeight = FontWeight.Bold, fontSize = with(screen) { (cell * 0.2f).toSp() })
            listOf(style(settings.board.dark), style(settings.board.light)).map { s -> ("abcdefgh12345678").associateWith { measure.measure(it.toString(), s) } }
        }

        Canvas(
            Modifier.fillMaxSize().pointerInput(px) {
                val slop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val square = squareAt(down.position) ?: return@awaitEachGesture
                    val mine = who != null && now.side(square) == who
                    val again = selected == square
                    if (mine) selected = square
                    var ended = false
                    try {
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            finger = change.position
                            if (mine && dragged == null && (change.position - down.position).getDistance() > slop) dragged = square
                            change.consume()
                            if (change.changedToUpIgnoreConsumed()) { ended = true; break }
                        }
                    } finally {
                        val from = dragged
                        dragged = null
                        if (ended) {
                            val to = squareAt(finger)
                            if (from != null) { if (to != null && to != from) attempt(from, to, byHand = true) }
                            else if (mine) { if (again) selected = null }
                            else tap(square)
                        }
                    }
                }
            },
        ) {
            drawImage(board)
            fun wash(square: Int, colour: Color) = drawRect(colour, place(square), Size(cell, cell))
            if (settings.showLast && lastMove != null) for (s in listOf(lastMove.from, lastMove.to)) wash(s, Color(0x80F6C945))
            position.check?.let { k ->
                val c = place(k) + Offset(cell / 2, cell / 2)
                drawRect(Brush.radialGradient(listOf(Color(0xFFFF2A1F), Color(0xC0E02418), Color(0x20B01810)), c, cell * 0.72f), place(k), Size(cell, cell))
            }
            selected?.let { wash(it, Color(0x9966D9A0)) }
            hint?.let { h -> for (s in listOf(h.from, h.to)) drawRect(Color(0xFF38D39F), place(s) + Offset(cell * 0.04f, cell * 0.04f), Size(cell * 0.92f, cell * 0.92f), style = Stroke(cell * 0.08f)) }
            // The letters and numbers along the edges, in the other colour of their square.
            for (i in 0..7) {
                val white = bottom == ChessSide.White
                val rank = names[i % 2].getValue(if (white) '8' - i else '1' + i)
                drawText(rank, topLeft = Offset(cell * 0.05f, i * cell + cell * 0.01f))
                val file = names[(i + 1) % 2].getValue(if (white) 'a' + i else 'h' - i)
                drawText(file, topLeft = Offset((i + 1) * cell - file.size.width - cell * 0.05f, size.width - file.size.height - cell * 0.01f))
            }
            fun piece(code: Int, at: Offset, alpha: Float = 1f, scale: Float = 1f) {
                val w = cell * 0.98f * scale
                drawImage(
                    pictures[code], dstOffset = IntOffset((at.x + (cell - w) / 2).toInt(), (at.y + (cell - w) / 2 - cell * 0.02f).toInt()), dstSize = IntSize(w.toInt(), w.toInt()),
                    alpha = alpha, filterQuality = FilterQuality.Medium,
                )
            }
            val t = progress.value
            val busy = sliding.mapNotNullTo(HashSet()) { it.to }
            // From the far rank to the near one, so the taller pieces stand in front of those behind.
            for (row in 0..7) for (col in 0..7) {
                val square = if (bottom == ChessSide.White) (7 - row) * 8 + col else row * 8 + 7 - col
                val code = shown.at(square)
                if (code == 0 || square in busy) continue
                val at = place(square)
                if (square == dragged) piece(code, at, alpha = 0.3f)
                else piece(code, if (square == refused) at + Offset(sin(shake.value * 6 * PI.toFloat()) * cell * 0.09f * shake.value, 0f) else at)
            }
            for (s in sliding) {
                val from = s.from?.let(::place)
                val to = s.to?.let(::place)
                when {
                    from != null && to != null -> piece(s.code, Offset(from.x + (to.x - from.x) * t, from.y + (to.y - from.y) * t))
                    from != null -> piece(s.code, from, alpha = 1 - t)
                    to != null -> piece(s.code, to, alpha = t)
                }
            }
            if (settings.showMoves) selected?.let { from ->
                for (to in position.movesFrom(from).map { it.to }.distinct()) {
                    val c = place(to) + Offset(cell / 2, cell / 2)
                    if (position.at(to) == 0 && to != position.enPassant) { drawCircle(Color(0x66000000), cell * 0.17f, c); drawCircle(Color(0xFF5BE0A8), cell * 0.135f, c) }
                    else { drawCircle(Color(0x66000000), cell * 0.43f, c, style = Stroke(cell * 0.12f)); drawCircle(Color(0xFF5BE0A8), cell * 0.43f, c, style = Stroke(cell * 0.07f)) }
                }
            }
            hint?.let { arrow(place(it.from) + Offset(cell / 2, cell / 2), place(it.to) + Offset(cell / 2, cell / 2), cell) }
            dragged?.let { piece(position.at(it), finger - Offset(cell / 2, cell * 1.05f), scale = 1.45f) }
        }

        // The squares as TalkBack, a keyboard and the tests find them.
        val side = with(LocalDensity.current) { cell.toDp() }
        for (square in 0..63) {
            val kind = position.kind(square)
            Box(
                Modifier.offset { place(square).let { IntOffset(it.x.toInt(), it.y.toInt()) } }.size(side).testTag("chess_${squareName(square)}").semantics {
                    contentDescription = squareName(square) + (if (kind == null) "" else ", ${position.side(square)!!.label.lowercase()} ${kind.label}")
                    this.selected = selected == square
                    onClick { tap(square); true }
                },
            )
        }
    }
}

private fun DrawScope.arrow(from: Offset, to: Offset, cell: Float) {
    val d = to - from
    val length = d.getDistance()
    val u = d / length
    val side = Offset(-u.y, u.x)
    val neck = to - u * (cell * 0.38f)
    val colour = Color(0xD938D39F)
    drawLine(colour, from + u * (cell * 0.2f), neck, cell * 0.13f, StrokeCap.Round)
    drawPath(Path().apply {
        val tip = to - u * (cell * 0.06f)
        moveTo(tip.x, tip.y)
        val a = neck + side * (cell * 0.22f); lineTo(a.x, a.y)
        val b = neck - side * (cell * 0.22f); lineTo(b.x, b.y)
        close()
    }, colour)
}
