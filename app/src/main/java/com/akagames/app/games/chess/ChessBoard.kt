package com.akagames.app.games.chess

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sign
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

/** The squares a move passes on its way, to draw a line through: a knight turns a corner, everything else goes straight. */
internal fun wayPoints(from: Int, to: Int, knight: Boolean): List<Int> {
    val dx = to % 8 - from % 8
    val dy = to / 8 - from / 8
    // Two along first, then one to the side.
    return if (knight) listOf(from, if (abs(dy) == 2) from + dy * 8 else from + dx, to) else listOf(from, to)
}

/** Where lines are drawn to: in each direction only the farthest square, since the line passes the others. */
internal fun lineEnds(from: Int, targets: List<Int>, knight: Boolean): List<Int> =
    if (knight) targets else targets.groupBy { (it % 8 - from % 8).sign to (it / 8 - from / 8).sign }.values.map { ray -> ray.maxBy { maxOf(abs(it % 8 - from % 8), abs(it / 8 - from / 8)) } }

/** How high a selected piece is held, in squares. */
private const val HELD = 0.24f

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
    /** Goes up whenever a hint is asked for, so that its arrow is drawn again. */
    hintNo: Int = 0,
    onNo: (String) -> Unit = {},
    onPromote: (List<ChessMove>) -> Unit = {},
    onMove: (ChessMove) -> Unit = {},
) {
    val moving = settings.animate && !LocalReducedMotion.current
    val scope = rememberCoroutineScope()
    var shown by remember { mutableStateOf(position) }
    var sliding by remember { mutableStateOf(emptyList<Slide>()) }
    val progress = remember { Animatable(1f) }
    // Kept for as long as the board is there, and emptied when the position changes: the touch handling below goes on
    // from move to move, so state made anew for each position would be out of its sight.
    var selected by remember { mutableStateOf<Int?>(null) }
    var dragged by remember { mutableStateOf<Int?>(null) }
    var finger by remember { mutableStateOf(Offset.Zero) }
    /** The square a piece was just dropped on: it is there already and needn't slide. */
    var dropped by remember { mutableStateOf<Int?>(null) }
    var refused by remember { mutableStateOf<Int?>(null) }
    val shake = remember { Animatable(0f) }
    /** The piece that is off the board, and how far: it comes up when picked and settles when let go. */
    var raised by remember { mutableStateOf<Int?>(null) }
    val lift = remember { Animatable(0f) }
    /** How high the moving piece was held when it set off. */
    var takeOff by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(selected) {
        val square = selected
        if (square != null) {
            raised = square
            if (moving) { lift.snapTo(0f); lift.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 420f)) } else lift.snapTo(1f)
        } else {
            if (moving) lift.animateTo(0f, tween(140)) else lift.snapTo(0f)
            raised = null
        }
    }

    LaunchedEffect(position) {
        if (position == shown) return@LaunchedEffect
        selected = null
        dragged = null
        val steps = slides(shown, position).filter { it.to == null || it.to != dropped }
        dropped = null
        takeOff = if (steps.any { it.from != null && it.from == raised && it.to != null }) lift.value else 0f
        if (moving) progress.snapTo(0f)
        sliding = steps
        shown = position
        val far = steps.maxOfOrNull { s -> if (s.from == null || s.to == null) 0 else maxOf(abs(s.from % 8 - s.to % 8), abs(s.from / 8 - s.to / 8)) } ?: 0
        if (moving) progress.animateTo(1f, tween(260 + 28 * far, easing = FastOutSlowInEasing))
        sliding = emptyList()
    }

    val now by rememberUpdatedState(position)
    val who by rememberUpdatedState(player)
    val look by rememberUpdatedState(settings)
    val refuse by rememberUpdatedState(onNo)
    val promote by rememberUpdatedState(onPromote)
    val play by rememberUpdatedState(onMove)
    fun attempt(from: Int, to: Int, byHand: Boolean) {
        val moves = now.movesFrom(from).filter { it.to == to }
        if (moves.isNotEmpty()) {
            dropped = if (byHand) to else null
            if (moves.size > 1) promote(moves) else play(moves[0])
            selected = null
            return
        }
        refuse(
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

    val pointing = remember { Animatable(1f) }
    LaunchedEffect(hint, hintNo) {
        if (hint == null || !moving) { pointing.snapTo(1f); return@LaunchedEffect }
        repeat(2) { pointing.snapTo(0f); pointing.animateTo(1f, tween(520, easing = FastOutSlowInEasing)); delay(120) }
    }

    val pictures = rememberPieceImages(settings.pieces)
    val measure = rememberTextMeasurer()
    BoxWithConstraints(modifier.shadow(14.dp, RoundedCornerShape(8.dp), clip = false).testTag("chess_board")) {
        val px = with(LocalDensity.current) { minOf(maxWidth, maxHeight).roundToPx() }
        val cell = px / (8 + 2 * FRAME)
        val edge = cell * FRAME
        val board = rememberBoardPicture(settings.board, px)
        fun place(square: Int) = if (bottom == ChessSide.White) Offset(edge + (square % 8) * cell, edge + (7 - square / 8) * cell) else Offset(edge + (7 - square % 8) * cell, edge + (square / 8) * cell)
        val turned by rememberUpdatedState(bottom)
        fun squareAt(p: Offset): Int? {
            val c = floor((p.x - edge) / cell).toInt(); val r = floor((p.y - edge) / cell).toInt()
            if (c !in 0..7 || r !in 0..7) return null
            return if (turned == ChessSide.White) (7 - r) * 8 + c else r * 8 + 7 - c
        }
        val screen = LocalDensity.current
        val names = remember(px, settings.board) {
            val style = TextStyle(color = settings.board.ink, fontWeight = FontWeight.ExtraBold, fontSize = with(screen) { (cell * 0.24f).toSp() })
            "ABCDEFGH12345678".associateWith { measure.measure(it.toString(), style) }
        }
        // Light from the top left: a soft patch under each piece, to the right of it.
        val shade = remember { Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.62f), Color.Black.copy(alpha = 0.40f), Color.Transparent), Offset.Zero, 1f) }
        /** With nothing picked yet, touching the head of a tall piece of yours picks it, though that lies over the next square. */
        fun pickAt(p: Offset): Int? {
            val square = squareAt(p) ?: return null
            if (!look.pieces.solid || selected != null || who == null || now.side(square) == who) return square
            val below = squareAt(p + Offset(0f, cell * 0.42f)) ?: return square
            return if (below != square && now.side(below) == who && now.kind(below) != PieceKind.Pawn) below else square
        }

        Canvas(
            Modifier.fillMaxSize().pointerInput(px) {
                val slop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val square = pickAt(down.position) ?: return@awaitEachGesture
                    val mine = who != null && now.side(square) == who
                    val again = selected == square
                    if (mine) selected = square
                    var ended = false
                    try {
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            finger = change.position
                            if (mine && dragged == null && now.side(square) == who && (change.position - down.position).getDistance() > slop) dragged = square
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
            selected?.let { s ->
                val c = place(s) + Offset(cell / 2, cell / 2)
                drawRect(Brush.radialGradient(listOf(Color(0x99FFF6DC), Color(0x59FFF0C4), Color(0x33FFF0C4)), c, cell * 0.72f), place(s), Size(cell, cell))
            }
            hint?.let { h -> for (s in listOf(h.from, h.to)) drawRect(Color(0xFF38D39F), place(s) + Offset(cell * 0.04f, cell * 0.04f), Size(cell * 0.92f, cell * 0.92f), style = Stroke(cell * 0.08f)) }
            // The letters and numbers on the frame.
            for (i in 0..7) {
                val white = bottom == ChessSide.White
                val mid = edge + (i + 0.5f) * cell
                val rank = names.getValue(if (white) '8' - i else '1' + i)
                for (x in listOf(edge / 2, size.width - edge / 2)) drawText(rank, topLeft = Offset(x - rank.size.width / 2f, mid - rank.size.height / 2f))
                val file = names.getValue(if (white) 'A' + i else 'H' - i)
                drawText(file, topLeft = Offset(mid - file.size.width / 2f, size.height - edge / 2 - file.size.height / 2f))
            }

            // Where the picked piece can go: soft lines like shadows on the board, growing out from under it.
            if (settings.showMoves) selected?.let { from ->
                val targets = position.movesFrom(from).map { it.to }.distinct()
                val knight = position.kind(from) == PieceKind.Knight
                val grown = lift.value.coerceIn(0f, 1f)
                val half = Offset(cell / 2, cell / 2)
                // All in one path, so they don't add up where they meet.
                val way = Path().apply {
                    for (end in lineEnds(from, targets, knight)) {
                        val points = wayPoints(from, end, knight).map { place(it) + half }
                        moveTo(points[0].x, points[0].y)
                        if (points.size == 3) {
                            // Round the knight's corner off.
                            val turn = points[1]
                            val a = points[0] + (turn - points[0]) * 0.78f; val b = turn + (points[2] - turn) * 0.45f
                            lineTo(a.x, a.y); quadraticTo(turn.x, turn.y, b.x, b.y); lineTo(points[2].x, points[2].y)
                        } else { val to = points[0] + (points[1] - points[0]) * grown; lineTo(to.x, to.y) }
                    }
                }
                for ((colour, wide) in LINES) drawPath(way, colour, alpha = grown, style = Stroke(cell * wide, cap = StrokeCap.Round, join = StrokeJoin.Round))
                for (to in targets) {
                    val at = place(to)
                    val c = at + half
                    if (position.at(to) == 0 && to != position.enPassant || position.at(to) == 0 && position.kind(from) != PieceKind.Pawn) {
                        drawCircle(Brush.radialGradient(listOf(Color(0x80000000), Color(0x73000000), Color(0x2EFFFFFF), Color.Transparent), c, cell * 0.21f), cell * 0.21f, c, alpha = grown)
                    } else {
                        // Something to take: its square turns a quiet red.
                        drawRect(Brush.radialGradient(listOf(Color(0x40C8321E), Color(0x8CB8281A)), c, cell * 0.75f), at, Size(cell, cell), alpha = grown)
                    }
                }
            }
            // The square a dragged piece would land on.
            dragged?.let { from -> squareAt(finger)?.takeIf { to -> to != from && position.movesFrom(from).any { it.to == to } }?.let { wash(it, Color(0x8CFFF2B0)) } }

            val solid = settings.pieces.solid
            /** A piece on the square whose corner is [at], [high] squares above the board. */
            fun piece(code: Int, at: Offset, high: Float = 0f, alpha: Float = 1f, tilt: Float = 0f) {
                val foot = at + Offset(cell / 2, cell * if (solid) 0.60f else 0.86f)
                // The higher it is, the farther off, wider and paler its shadow.
                translate(foot.x + cell * (0.10f + high * 0.45f), foot.y + cell * (0.03f + high * 0.20f)) {
                    scale(cell * (0.50f + high * 0.22f), cell * ((if (solid) 0.31f else 0.14f) + high * 0.14f), Offset.Zero) { drawCircle(shade, 1f, Offset.Zero, alpha = alpha * (1f - high * 0.55f).coerceIn(0.25f, 1f)) }
                }
                val image = pictures[code]
                val grow = 1f + high * 0.45f
                val w = cell * (if (solid) 1.03f else 0.98f) * grow
                val h = w * image.height / image.width
                // Its own outline, thrown across the board to the right and laid down flat.
                if (solid) withTransform({
                    translate(foot.x + cell * (0.02f + high * 0.75f), foot.y + cell * (0.05f + high * 0.10f))
                    transform(Matrix().apply { values[Matrix.ScaleY] = 0.50f; values[Matrix.SkewX] = -0.62f })
                }) {
                    drawImage(
                        pictures.shadow(code), dstOffset = IntOffset((-w / 2).roundToInt(), (-PIVOT * w).roundToInt()), dstSize = IntSize(w.roundToInt(), h.roundToInt()),
                        alpha = alpha * (0.46f - high * 0.30f).coerceAtLeast(0.15f), colorFilter = SHADOW, filterQuality = FilterQuality.Medium,
                    )
                }
                val top = foot.y - high * cell - (if (solid) PIVOT * w else 0.90f * w)
                rotate(tilt, Offset(foot.x, foot.y - high * cell)) {
                    drawImage(image, dstOffset = IntOffset((foot.x - w / 2).roundToInt(), top.roundToInt()), dstSize = IntSize(w.roundToInt(), h.roundToInt()), alpha = alpha, filterQuality = FilterQuality.Medium)
                }
            }
            val t = progress.value
            val busy = sliding.mapNotNullTo(HashSet()) { it.to }
            // From the far rank to the near one, so the nearer pieces stand in front of those behind; a moving piece goes between them.
            for (row in 0..7) {
                for (col in 0..7) {
                    val square = if (bottom == ChessSide.White) (7 - row) * 8 + col else row * 8 + 7 - col
                    val code = shown.at(square)
                    if (code == 0 || square in busy) continue
                    val at = place(square)
                    when (square) {
                        dragged -> piece(code, at, alpha = 0.3f)
                        refused -> piece(code, at + Offset(sin(shake.value * 6 * PI.toFloat()) * cell * 0.09f * shake.value, 0f), if (square == raised) lift.value * HELD else 0f)
                        raised -> piece(code, at, lift.value * HELD)
                        else -> piece(code, at)
                    }
                }
                for (s in sliding) {
                    val from = s.from?.let(::place)
                    val to = s.to?.let(::place)
                    val at = if (from != null && to != null) from + (to - from) * t else from ?: to!!
                    if (((at.y - edge) / cell).roundToInt() != row) continue
                    when {
                        from != null && to != null -> {
                            // Picked up, carried over and set down; a knight jumps higher.
                            val arc = sin(PI.toFloat() * t) * if (abs(s.code) == PieceKind.Knight.code) 0.62f else 0.30f
                            piece(s.code, at, maxOf(arc, takeOff * HELD * (1 - t)))
                        }
                        // Taken: it stands until it is reached, then topples over.
                        from != null -> { val k = ((t - 0.55f) / 0.45f).coerceIn(0f, 1f); piece(s.code, from + Offset(cell * 0.30f * k, 0f), alpha = 1 - k * k, tilt = 70f * k) }
                        else -> piece(s.code, at, alpha = t)
                    }
                }
            }
            hint?.let {
                val from = place(it.from) + Offset(cell / 2, cell / 2)
                arrow(from, from + (place(it.to) - place(it.from)) * (0.35f + 0.65f * pointing.value), cell)
            }
            // The square can be empty for a moment: a move taken back while its piece is being dragged.
            dragged?.takeIf { position.at(it) != 0 }?.let { piece(position.at(it), finger - Offset(cell / 2, cell * 0.60f), high = 0.62f) }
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

private val SHADOW = ColorFilter.tint(Color.Black)

/** One line, from its pale rim (which shows on black squares) to its darker middle: colour and width in squares. */
private val LINES = listOf(Color(0x24FFFFFF) to 0.17f, Color(0x2E000000) to 0.13f, Color(0x42000000) to 0.07f)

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
