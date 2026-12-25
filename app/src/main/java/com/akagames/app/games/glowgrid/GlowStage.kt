package com.akagames.app.games.glowgrid

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.akagames.app.theme.LocalReducedMotion
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Where everything is, in px: the board, and the tray's three places under it (or beside it on a wide screen). */
internal class GlowLayout(val board: Rect, val slots: List<Rect>) {
    val cell = board.width / GRID

    /** The size of [shape]'s squares in the tray: as big as its place allows, but clearly smaller than on the board. */
    fun trayCell(shape: GlowShape) =
        if (slots.isEmpty()) 0f else min(slots[0].width / (maxOf(shape.width, shape.height) + 0.4f), cell * 0.62f)

    fun square(i: Int) = Offset(board.left + (i % GRID) * cell, board.top + (i / GRID) * cell)

    companion object {
        fun of(w: Float, h: Float, gap: Float, most: Float, tray: Boolean): GlowLayout {
            if (!tray) {
                val side = minOf(w, h, most)
                return GlowLayout(Rect(Offset((w - side) / 2, (h - side) / 2), Size(side, side)), emptyList())
            }
            // The tray is a third of the board deep, so each place is a square.
            val upright = h >= w
            val side = if (upright) minOf(w, (h - gap) * 0.75f, most) else minOf(h, (w - gap) * 0.75f, most)
            val place = side / 3
            return if (upright) {
                val left = (w - side) / 2
                val top = (h - side - gap - place) / 2
                GlowLayout(Rect(Offset(left, top), Size(side, side)), List(3) { Rect(Offset(left + it * place, top + side + gap), Size(place, place)) })
            } else {
                val left = (w - side - gap - place) / 2
                val top = (h - side) / 2
                GlowLayout(Rect(Offset(left, top), Size(side, side)), List(3) { Rect(Offset(left + side + gap, top + it * place), Size(place, place)) })
            }
        }
    }
}

/** What the finger is doing. Only drawing reads it, so dragging redraws one layer and recomposes nothing. */
@Stable
private class Hand {
    /** The tray's place of the piece in hand, or -1. */
    var slot by mutableIntStateOf(-1)
    var finger by mutableStateOf(Offset.Zero)
    /** A piece tapped rather than dragged, waiting for a tap on the board; or -1. */
    var chosen by mutableIntStateOf(-1)
    /** Where the piece would land (its corner's square) and the lines it would burst, or -1 and 0. */
    var target by mutableIntStateOf(-1)
    var lines by mutableLongStateOf(0L)
}

/** The square for the corner of [shape]'s box nearest to [col], [row] where it fits, or -1 if none is within reach. */
internal fun snap(board: Long, shape: GlowShape, col: Float, row: Float): Int {
    var best = -1
    var nearest = 0.85f
    val c0 = kotlin.math.floor(col).toInt()
    val r0 = kotlin.math.floor(row).toInt()
    for (r in r0..r0 + 1) for (c in c0..c0 + 1) {
        val d = hypot(c - col, r - row)
        if (d < nearest && shape.fits(board, c, r)) {
            nearest = d
            best = r * GRID + c
        }
    }
    return best
}

/** The board, the tray, the piece in hand and everything that bursts, in layers that redraw separately. */
@Composable
internal fun GlowStage(
    ui: GlowUi,
    style: GlowStyle,
    accent: Color,
    onPick: () -> Unit,
    onPlay: (slot: Int, col: Int, row: Int) -> GlowMove?,
    modifier: Modifier = Modifier,
) {
    val game = ui.game
    val reduced = LocalReducedMotion.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    BoxWithConstraints(modifier.fillMaxSize()) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val layout = remember(w, h, game.over, density) {
            with(density) { GlowLayout.of(w, h, 14.dp.toPx(), 560.dp.toPx(), tray = !game.over) }
        }
        val sprites = remember(layout.cell.roundToInt(), style) { GlowSprites(layout.cell.roundToInt().coerceAtLeast(8), style) }
        val hand = remember(ui.round) { Hand() }
        val lift = remember(ui.round) { Animatable(0f) }
        val dealt = remember(game.seed, ui.round) { Animatable(if (reduced) 1f else 0f) }
        LaunchedEffect(dealt) { dealt.animateTo(1f, tween(420)) }
        val sweep by animateFloatAsState(if (game.stuck && !game.won) 1f else 0f, if (reduced) snap() else tween(800), label = "over")

        // The move being shown, and the seconds since it was played. The clock runs only while there is
        // something to show: with nothing moving, the game asks for no frames at all.
        var burst by remember(ui.round) { mutableStateOf<GlowMove?>(null) }
        val clock = remember(ui.round) { mutableFloatStateOf(0f) }
        LaunchedEffect(burst) {
            val move = burst ?: return@LaunchedEffect
            val lasts = if (move.lines > 0) BURST_SECONDS else POP_SECONDS
            val start = withFrameNanos { it }
            while (clock.floatValue < lasts) withFrameNanos { clock.floatValue = (it - start) / 1e9f }
            burst = null
        }

        // A move taken back takes its burst with it.
        LaunchedEffect(ui.undosLeft) { burst = null }

        // The touch handler outlives many moves: it must see the latest of these, not the first.
        val now by rememberUpdatedState(game)
        val playNow by rememberUpdatedState(onPlay)
        val pickNow by rememberUpdatedState(onPick)
        fun play(slot: Int, square: Int): Boolean {
            val move = playNow(slot, square % GRID, square / GRID) ?: return false
            clock.floatValue = 0f
            burst = move
            hand.chosen = -1
            return true
        }

        val above = with(density) { 60.dp.toPx() }
        fun aim() {
            val shape = now.tray.getOrNull(hand.slot)?.outline ?: return
            val left = hand.finger.x - shape.width * layout.cell / 2
            val top = hand.finger.y - above - shape.height * layout.cell
            val to = snap(now.board, shape, (left - layout.board.left) / layout.cell, (top - layout.board.top) / layout.cell)
            if (to != hand.target) {
                hand.target = to
                hand.lines = if (to < 0) 0L else GlowRules.preview(now.board, shape, to % GRID, to / GRID)
            }
        }

        val input = Modifier.pointerInput(layout, ui.round, reduced) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val slot = layout.slots.indexOfFirst { it.contains(down.position) }
                if (slot >= 0 && now.tray[slot] != null && !now.over) {
                    down.consume()
                    pickNow()
                    hand.slot = slot
                    hand.finger = down.position
                    val rising = scope.launch { if (reduced) lift.snapTo(1f) else lift.animateTo(1f, spring(0.75f, 900f)) }
                    var moved = false
                    var let = false
                    try {
                        aim()
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!moved && (change.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                            hand.finger = change.position
                            aim()
                            change.consume()
                            if (!change.pressed) {
                                let = true
                                break
                            }
                        }
                    } finally {
                        rising.cancel()
                        val to = hand.target
                        hand.target = -1
                        hand.lines = 0L
                        if (let && moved && to >= 0 && play(slot, to)) {
                            hand.slot = -1
                            scope.launch { lift.snapTo(0f) }
                        } else {
                            // Not there: it glides back to its place. A tap leaves it chosen instead.
                            if (let && !moved) hand.chosen = if (hand.chosen == slot) -1 else slot
                            scope.launch {
                                if (reduced) lift.snapTo(0f) else lift.animateTo(0f, tween(160))
                                if (lift.value == 0f) hand.slot = -1
                            }
                        }
                    }
                } else if (hand.chosen >= 0 && layout.board.contains(down.position)) {
                    val shape = now.tray.getOrNull(hand.chosen)?.outline ?: return@awaitEachGesture
                    val at = (down.position - layout.board.topLeft) / layout.cell
                    val to = snap(now.board, shape, at.x - shape.width / 2f, at.y - shape.height / 2f)
                    if (to >= 0) play(hand.chosen, to)
                }
            }
        }

        val heat = animateFloatAsState((game.streak.coerceAtMost(5)) / 5f, if (reduced) snap() else tween(350), label = "streak")
        Box(Modifier.fillMaxSize().then(input)) {
            // 1. The empty board: drawn once, and again only when the streak's glow changes.
            Box(
                Modifier.fillMaxSize().graphicsLayer {}.drawWithCache {
                    val b = layout.board
                    val pad = layout.cell * 0.1f
                    val panel = Brush.linearGradient(listOf(Color(0xFF232A63), Color(0xFF141838)), b.topLeft, b.bottomRight)
                    val place = Color(0xFF0B0E26).copy(alpha = 0.75f)
                    val edge = Brush.linearGradient(listOf(Color(0xFF7C8CFF), Color(0xFF3A2F86)), b.topLeft, b.bottomRight)
                    val corner = CornerRadius(layout.cell * 0.26f)
                    val round = CornerRadius(layout.cell * 0.16f)
                    onDrawBehind {
                        val glow = heat.value
                        if (glow > 0f) for (k in 1..3) {
                            drawRoundRect(accent.copy(alpha = 0.22f * glow), b.topLeft, b.size, corner, style = Stroke(pad * (1f + k * 1.1f)))
                        }
                        drawRoundRect(panel, b.topLeft, b.size, corner)
                        val in1 = layout.cell * 0.04f
                        for (i in 0 until GRID * GRID) {
                            drawRoundRect(place, layout.square(i) + Offset(in1, in1), Size(layout.cell - 2 * in1, layout.cell - 2 * in1), round)
                        }
                        drawRoundRect(edge, b.topLeft, b.size, corner, style = Stroke(pad * 0.5f))
                    }
                },
            )
            // 2. The blocks on it, with the shadow of the piece in hand.
            Box(
                Modifier.fillMaxSize().graphicsLayer {}.drawBehind {
                    val cell = layout.cell
                    val move = burst
                    val t = if (move != null && !reduced) clock.floatValue else 1f
                    val pop = if (move != null && t < POP_SECONDS) 1f + 0.16f * sin(Math.PI.toFloat() * t / POP_SECONDS) else 1f
                    for (i in 0 until GRID * GRID) {
                        val c = game.colors[i]
                        if (c == 0) continue
                        val scale = if (move != null && move.placed ushr i and 1L == 1L) pop else 1f
                        block(sprites.block(c), layout.square(i), cell, scale)
                        if (game.gems ushr i and 1L == 1L) block(sprites.gem, layout.square(i), cell, scale)
                        // The end: the lights go out from the bottom up.
                        if (sweep > 0f) {
                            val dark = ((sweep * (GRID + 2) - (GRID - 1 - i / GRID)) / 2f).coerceIn(0f, 1f)
                            if (dark > 0f) drawRoundRect(Color(0xFF10132E).copy(alpha = 0.62f * dark), layout.square(i), Size(cell, cell), CornerRadius(cell * 0.2f))
                        }
                    }
                    val to = hand.target
                    val piece = game.tray.getOrNull(hand.slot)
                    if (to >= 0 && piece != null) {
                        piece.outline.at(to % GRID, to / GRID).forEachSquare { block(sprites.block(piece.color), layout.square(it), cell, 1f, 0.45f) }
                        hand.lines.forEachSquare {
                            drawRoundRect(Color.White.copy(alpha = 0.34f), layout.square(it), Size(cell, cell), CornerRadius(cell * 0.17f))
                        }
                    }
                },
            )
            // 3. The tray.
            Box(
                Modifier.fillMaxSize().graphicsLayer {}.drawBehind {
                    for ((i, place) in layout.slots.withIndex()) {
                        val piece = game.tray[i] ?: continue
                        val chosen = hand.chosen == i
                        if (chosen) drawRoundRect(accent.copy(alpha = 0.9f), place.topLeft + Offset(4f, 4f), Size(place.width - 8f, place.height - 8f), CornerRadius(place.width * 0.14f), style = Stroke(layout.cell * 0.06f))
                        if (hand.slot == i) continue
                        val grow = (dealt.value * 1.6f - i * 0.3f).coerceIn(0f, 1f)
                        // Dimmed when there is no room for it now.
                        piece(piece, sprites, place.center, layout.trayCell(piece.outline) * grow, if (piece.outline.fitsSomewhere(game.board)) 1f else 0.35f)
                    }
                },
            )
            // 4. What bursts, only while something does.
            burst?.takeIf { it.lines > 0 }?.let { Burst(it, layout, sprites, clock::floatValue, reduced) }
            // 5. The piece in hand, over everything.
            Box(
                Modifier.fillMaxSize().graphicsLayer {}.drawBehind {
                    val piece = game.tray.getOrNull(hand.slot) ?: return@drawBehind
                    // The level may have just been won by this very piece, and its tray put away.
                    val slot = layout.slots.getOrNull(hand.slot) ?: return@drawBehind
                    val up = lift.value
                    val small = layout.trayCell(piece.outline)
                    val held = Offset(hand.finger.x, hand.finger.y - above - piece.outline.height * layout.cell / 2)
                    piece(piece, sprites, lerp(slot.center, held, up), small + (layout.cell - small) * up, 1f)
                },
            )
            Labels(game, layout, hand.chosen) { slot -> hand.chosen = if (hand.chosen == slot) -1 else slot }
        }
    }
}

/** Names the board and the tray for screen readers (and tests); draws nothing. */
@Composable
private fun Labels(game: GlowState, layout: GlowLayout, chosen: Int, onChoose: (Int) -> Unit) {
    val density = LocalDensity.current
    fun at(r: Rect): Modifier {
        val (w: Dp, h: Dp) = with(density) { r.width.toDp() to r.height.toDp() }
        return Modifier.offset { IntOffset(r.left.roundToInt(), r.top.roundToInt()) }.size(w, h)
    }
    Box(
        at(layout.board).testTag("glow_board").semantics {
            contentDescription = "Board, ${game.board.countOneBits()} of ${GRID * GRID} squares filled" +
                if (game.mode == GlowMode.Quest) ", ${game.gemsLeft} stars left" else ""
        },
    )
    layout.slots.forEachIndexed { i, place ->
        val piece = game.tray[i] ?: return@forEachIndexed
        Box(
            at(place).testTag("glow_piece_$i").semantics {
                contentDescription = "Piece ${i + 1}, ${piece.outline.name}"
                role = Role.Button
                selected = chosen == i
                onClick("Choose") { onChoose(i); true }
            },
        )
    }
}

private fun DrawScope.block(image: ImageBitmap, at: Offset, cell: Float, scale: Float, alpha: Float = 1f) {
    val s = cell * scale
    val o = (cell - s) / 2
    // Edges on whole pixels, so neighbours meet without a seam.
    val x = (at.x + o).roundToInt()
    val y = (at.y + o).roundToInt()
    val side = IntSize((at.x + o + s).roundToInt() - x, (at.y + o + s).roundToInt() - y)
    if (side.width > 0 && side.height > 0) drawImage(image, dstOffset = IntOffset(x, y), dstSize = side, alpha = alpha)
}

private fun DrawScope.piece(piece: GlowPiece, sprites: GlowSprites, center: Offset, cell: Float, alpha: Float) {
    val shape = piece.outline
    val corner = center - Offset(shape.width * cell / 2, shape.height * cell / 2)
    for ((c, r) in shape.squares) block(sprites.block(piece.color), corner + Offset(c * cell, r * cell), cell, 1f, alpha)
}

internal fun praise(move: GlowMove): String? = when {
    move.boardCleared -> "Board clear!"
    move.lines >= 4 -> "Unreal!"
    move.lines == 3 -> "Brilliant!"
    move.lines == 2 -> "Great!"
    else -> null
}

/**
 * The full lines bursting: beams of light along them, then every block flashing, shrinking and
 * breaking up in turn, outwards from the piece that did it. Everything is worked out from [clock],
 * the seconds since the move, so there is nothing to keep or update between frames.
 */
@Composable
private fun Burst(move: GlowMove, layout: GlowLayout, sprites: GlowSprites, clock: () -> Float, reduced: Boolean) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val texts = remember(move, layout) {
        with(density) {
            fun text(s: String, size: Float, c: Color) = measurer.measure(s, TextStyle(color = c, fontSize = size.toSp(), fontWeight = FontWeight.Black))
            listOfNotNull(
                praise(move)?.let { text(it, layout.cell * 0.92f, Color.White) },
                text("+${move.points}", layout.cell * 0.78f, Color(0xFFFFE27A)),
                if (move.state.streak > 1) text("Streak ×${move.state.streak}", layout.cell * 0.56f, Color(0xFF7DF3FF)) else null,
            )
        }
    }
    val from = remember(move) {
        var sum = Offset.Zero
        move.placed.forEachSquare { sum += Offset(it % GRID + 0.5f, it / GRID + 0.5f) }
        sum / move.placed.countOneBits().toFloat()
    }
    Box(
        Modifier.fillMaxSize().graphicsLayer {}.drawBehind {
            val t = clock()
            val cell = layout.cell
            if (!reduced) {
                beams(move, layout, t)
                move.burst.forEachSquare { i ->
                    val mid = Offset(i % GRID + 0.5f, i / GRID + 0.5f)
                    val u = (t - (mid - from).getDistance() * 0.026f) / 0.26f
                    val color = move.burstColors[i]
                    val at = layout.square(i)
                    if (u < 1f) {
                        val p = u.coerceAtLeast(0f)
                        val scale = if (p < 0.3f) 1f + p * 0.6f else 1.18f * (1f - (p - 0.3f) / 0.7f)
                        block(sprites.block(color), at, cell, scale)
                        if (p > 0f) {
                            val s = cell * scale * 0.94f
                            drawRoundRect(Color.White.copy(alpha = 0.85f * (1f - abs(p - 0.3f) / 0.7f).coerceIn(0f, 1f)), at + Offset((cell - s) / 2, (cell - s) / 2), Size(s, s), CornerRadius(s * 0.17f))
                        }
                    }
                    if (u > 0.2f) shards(i, layout, at + Offset(cell / 2, cell / 2), (u - 0.2f) * 0.26f, glowColor(color))
                    if (move.burstGems ushr i and 1L == 1L && t < 0.9f) {
                        block(sprites.gem, at - Offset(0f, cell * 1.6f * t), cell, 1f + 1.1f * t, 1f - t / 0.9f)
                    }
                }
            }
            words(texts, layout, from, t, reduced)
        },
    )
}

private fun DrawScope.beams(move: GlowMove, layout: GlowLayout, t: Float) {
    val u = t / 0.42f
    if (u >= 1f) return
    val b = layout.board
    val cell = layout.cell
    val thick = cell * (0.35f + 0.9f * u)
    val light = Color.White.copy(alpha = 0.75f * (1f - u))
    val none = Color.White.copy(alpha = 0f)
    for (r in move.rows) {
        val y = b.top + (r + 0.5f) * cell
        drawRect(Brush.verticalGradient(listOf(none, light, none), y - thick, y + thick), Offset(b.left, y - thick), Size(b.width, thick * 2))
    }
    for (c in move.columns) {
        val x = b.left + (c + 0.5f) * cell
        drawRect(Brush.horizontalGradient(listOf(none, light, none), x - thick, x + thick), Offset(x - thick, b.top), Size(thick * 2, b.height))
    }
}

/** Four splinters of one block, thrown out and falling. */
private fun DrawScope.shards(square: Int, layout: GlowLayout, from: Offset, age: Float, color: Color) {
    val life = 0.62f
    if (age >= life) return
    val cell = layout.cell
    val fade = 1f - age / life
    for (k in 0 until 4) {
        // A fixed scatter, different for every square and splinter.
        val n = (square * 31 + k * 17) * 2654435761L
        val a = (n ushr 8 and 0xFF) / 255f
        val b = (n ushr 16 and 0xFF) / 255f
        val x = from.x + (a - 0.5f) * 9f * cell * age
        val y = from.y + (-(1.2f + 2.6f * b) * age + 8.5f * age * age) * cell
        val s = cell * (0.12f + 0.12f * b) * (0.4f + 0.6f * fade)
        rotate(720f * (a - 0.5f) * age * 2f, Offset(x, y)) {
            drawRect(color, Offset(x - s / 2, y - s / 2), Size(s, s), alpha = fade)
        }
    }
}

private fun DrawScope.words(texts: List<TextLayoutResult>, layout: GlowLayout, from: Offset, t: Float, reduced: Boolean) {
    val b = layout.board
    val height = texts.sumOf { it.size.height }
    val fade = ((BURST_SECONDS - t) / 0.35f).coerceIn(0f, 1f) * (t / 0.1f).coerceIn(0f, 1f)
    val rise = if (reduced) 0f else layout.cell * 0.7f * t
    var y = (b.top + from.y * layout.cell - height / 2f).coerceIn(b.top + layout.cell, (b.bottom - height).coerceAtLeast(b.top + layout.cell)) - rise
    for (text in texts) {
        val x = (b.left + from.x * layout.cell - text.size.width / 2f).coerceIn(b.left, (b.right - text.size.width).coerceAtLeast(b.left))
        // A dark copy underneath keeps it readable over any colour.
        drawText(text, Color(0xFF0B0E26), Offset(x + 3f, y + 4f), alpha = 0.7f * fade)
        drawText(text, topLeft = Offset(x, y), alpha = fade)
        y += text.size.height
    }
}

private const val POP_SECONDS = 0.18f
private const val BURST_SECONDS = 1.25f
