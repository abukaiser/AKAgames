package com.akagames.app.games.arrows

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Dp
import com.akagames.app.theme.LocalDarkTheme
import com.akagames.app.theme.LocalReducedMotion
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** The colours of the arrows. */
object ArrowsLook {
    /** Bright on the night board. */
    val Dark = listOf(
        Color(0xFFFF6B6B), Color(0xFFFFB547), Color(0xFFA3E635), Color(0xFF2DD4BF),
        Color(0xFF38BDF8), Color(0xFF818CF8), Color(0xFFC084FC), Color(0xFFF472B6),
    )

    /** Deeper, to stand out on the pale board. */
    val Light = listOf(
        Color(0xFFE5484D), Color(0xFFD97706), Color(0xFF65A30D), Color(0xFF0D9488),
        Color(0xFF0284C7), Color(0xFF4F46E5), Color(0xFF9333EA), Color(0xFFDB2777),
    )

    /** A colour (0 until [count]) for every arrow, by id, so that arrows lying side by side never share one. */
    fun colours(level: ArrowsLevel, count: Int = Dark.size): IntArray {
        val w = level.width
        val owner = IntArray(w * level.height) { -1 }
        level.arrows.forEach { a -> a.cells.forEach { owner[it] = a.id } }
        val out = IntArray((level.arrows.maxOfOrNull { it.id } ?: -1) + 1) { -1 }
        for (a in level.arrows) {
            val used = BooleanArray(count)
            for (c in a.cells) {
                val x = c % w
                val y = c / w
                for ((nx, ny) in listOf(x - 1 to y, x + 1 to y, x to y - 1, x to y + 1)) {
                    if (nx !in 0 until w || ny !in 0 until level.height) continue
                    val o = owner[ny * w + nx]
                    if (o >= 0 && o != a.id && out[o] >= 0) used[out[o]] = true
                }
            }
            val start = (a.id * 3) % count
            out[a.id] = (0 until count).map { (start + it) % count }.firstOrNull { !used[it] } ?: start
        }
        return out
    }
}

/** An arrow on its way: sliding off the board, or bumping and coming back. */
private class Moving(val arrow: Arrow, val track: List<Offset>, val bumped: Boolean, val color: Color, val run: Int) {
    val along = Animatable(0f)
}

/** Sparks where an arrow left the board. */
private class Burst(val at: Offset, val color: Color) {
    val t = Animatable(0f)
}

private class Confetto(val x: Float, val y: Float, val vx: Float, val vy: Float, val spin: Float, val color: Color, val size: Float, val wide: Boolean)

/** The arrow's squares, then on past its head in a straight line for [extra] squares, in squares from the top left. */
private fun track(a: Arrow, width: Int, heading: Heading, extra: Int): List<Offset> {
    val points = a.cells.map { Offset(it % width + 0.5f, it / width + 0.5f) }
    val head = points.last()
    return points + (1..extra).map { Offset(head.x + heading.dx * it, head.y + heading.dy * it) }
}

private fun pointAt(track: List<Offset>, t: Float): Offset {
    val i = floor(t).toInt().coerceIn(0, track.size - 2)
    val f = (t - i).coerceIn(0f, 1f)
    return track[i] + (track[i + 1] - track[i]) * f
}

/** The part of [track] from [from] to [to] squares along it. */
private fun slice(track: List<Offset>, from: Float, to: Float): List<Offset> {
    val out = arrayListOf(pointAt(track, from))
    for (i in ceil(from).toInt()..floor(to).toInt()) if (i > from && i < to && i < track.size) out += track[i]
    out += pointAt(track, to)
    return out
}

@Composable
internal fun ArrowsBoard(
    game: ArrowsState,
    ui: ArrowsUi,
    grid: Boolean,
    colourful: Boolean,
    accent: Color,
    width: Dp,
    height: Dp,
    onTap: (Int) -> Unit,
) {
    val level = game.level
    val reduced = LocalReducedMotion.current
    val dark = LocalDarkTheme.current
    val scope = rememberCoroutineScope()
    val ink = MaterialTheme.colorScheme.onSurface
    val bump = MaterialTheme.colorScheme.error
    val palette = if (dark) ArrowsLook.Dark else ArrowsLook.Light
    val colourIndex = remember(level) { ArrowsLook.colours(level) }
    fun colourOf(a: Arrow) = if (colourful) palette[colourIndex[a.id] % palette.size] else ink

    val moving = remember(level, ui.round) { mutableStateMapOf<Int, Moving>() }
    val bursts = remember(level, ui.round) { mutableStateListOf<Burst>() }
    // The arrows draw themselves in, one after another, when a level starts.
    val intro = remember(level, ui.round) { Animatable(if (reduced) 1f else 0f) }
    val order = remember(level) {
        level.arrows.sortedBy { it.head % level.width + it.head / level.width }.withIndex().associate { (i, a) -> a.id to i }
    }
    LaunchedEffect(level, ui.round) { if (!reduced) intro.animateTo(1f, tween(950, easing = LinearOutSlowInEasing)) }
    // The arrow in the way shakes when another bumps into it.
    var blocker by remember(level, ui.round) { mutableStateOf<Int?>(null) }
    var bumpDir by remember { mutableStateOf(Offset.Zero) }
    val shake = remember(level, ui.round) { Animatable(1f) }
    // The hinted arrow pulses, and its way out is dotted.
    val pulse = remember { Animatable(0f) }
    LaunchedEffect(ui.hint) {
        pulse.snapTo(0f)
        if (ui.hint != null && !reduced) repeat(4) {
            pulse.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
            pulse.animateTo(0f, tween(420, easing = FastOutSlowInEasing))
        }
    }
    // A gold star rises out of the cleared board.
    val party = remember(level, ui.round) { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(game.won, level, ui.round) {
        if (game.won && !reduced) party.animateTo(1f, tween(1400, easing = LinearOutSlowInEasing))
    }

    LaunchedEffect(ui.taps) {
        val t = ui.last ?: return@LaunchedEffect
        if (reduced) return@LaunchedEffect
        when (t) {
            is ArrowTap.Out -> {
                val heading = ArrowsRules.heading(t.arrow, level.width)
                val distance = t.run + t.arrow.length + 1
                val color = colourOf(t.arrow)
                val m = Moving(t.arrow, track(t.arrow, level.width, heading, distance + 1), bumped = false, color = color, run = t.run)
                moving[t.arrow.id] = m
                val head = Offset(t.arrow.head % level.width + 0.5f, t.arrow.head / level.width + 0.5f)
                val exit = head + Offset(heading.dx.toFloat(), heading.dy.toFloat()) * (t.run + 0.5f)
                scope.launch {
                    var sparked = false
                    m.along.animateTo(distance.toFloat(), tween((140 + 26 * distance).coerceAtMost(700), easing = FastOutLinearInEasing)) {
                        if (!sparked && value >= t.run + 0.5f) {
                            sparked = true
                            val b = Burst(exit, color)
                            bursts += b
                            scope.launch {
                                b.t.animateTo(1f, tween(520, easing = LinearOutSlowInEasing))
                                bursts -= b
                            }
                        }
                    }
                    moving.remove(t.arrow.id)
                }
            }
            is ArrowTap.Bumped -> {
                val heading = ArrowsRules.heading(t.arrow, level.width)
                val m = Moving(t.arrow, track(t.arrow, level.width, heading, t.run + 2), bumped = true, color = bump, run = t.run)
                moving[t.arrow.id] = m
                scope.launch {
                    m.along.animateTo(t.run + 0.35f, tween(90 + 30 * t.run, easing = FastOutSlowInEasing))
                    blocker = t.by
                    bumpDir = Offset(heading.dx.toFloat(), heading.dy.toFloat())
                    scope.launch {
                        shake.snapTo(0f)
                        shake.animateTo(1f, tween(520, easing = LinearEasing))
                    }
                    m.along.animateTo(0f, tween(240, easing = FastOutSlowInEasing))
                    moving.remove(t.arrow.id)
                }
            }
            is ArrowTap.Held -> {
                // A locked or frozen arrow just shudders where it is.
                val heading = ArrowsRules.heading(t.arrow, level.width)
                blocker = t.arrow.id
                bumpDir = Offset(heading.dx.toFloat(), heading.dy.toFloat())
                shake.snapTo(0f)
                shake.animateTo(1f, tween(420, easing = LinearEasing))
            }
            is ArrowTap.Missed -> Unit
        }
    }
    val text = rememberTextMeasurer()
    // Each lock and its key share a colour.
    val lockColour = remember(level) {
        level.locks.entries.sortedBy { it.key }.withIndex().flatMap { (i, e) -> listOf(e.key to i, e.value to i) }.toMap()
    }

    val free = remember(game) {
        val occupancy = ArrowsRules.occupancy(game)
        game.arrows.count { !game.held(it) && ArrowsRules.canLeave(game, it, occupancy) }
    }
    val held = game.arrows.count { game.held(it) }
    val description = "Arrow Out board, ${level.difficulty.label} level ${level.number}${if (level.shape != ArrowsShape.Square) ", shaped like ${level.shape.phrase}" else ""}. " +
        "${game.left} ${if (game.left == 1) "arrow" else "arrows"} left, $free can leave now${if (held > 0) ", $held locked or frozen" else ""}. ${game.hearts} hearts." +
        when {
            game.won -> " Cleared!"
            game.lost -> " Out of hearts."
            else -> ""
        }
    val density = LocalDensity.current
    val (cell, left, top) = with(density) { ArrowOutGame.fit(width.toPx(), height.toPx(), level) }
    val tapNow by rememberUpdatedState(onTap)
    val cardTop = if (dark) Color(0xFF1E2246) else Color(0xFFFFFFFF)
    val cardBottom = if (dark) Color(0xFF13162E) else Color(0xFFE9ECFA)
    val cardEdge = if (dark) Color.White.copy(alpha = 0.07f) else Color(0xFF1E1B4B).copy(alpha = 0.10f)
    val tile = if (dark) Color.White else Color(0xFF1E1B4B)
    val shadow = Color.Black.copy(alpha = if (dark) 0.40f else 0.16f)

    Canvas(
        Modifier
            .size(width, height)
            .clipToBounds()
            .testTag("arrows_board")
            .semantics { contentDescription = description }
            .pointerInput(level, cell, left, top) {
                detectTapGestures { o ->
                    val x = floor((o.x - left) / cell).toInt()
                    val y = floor((o.y - top) / cell).toInt()
                    if (x in 0 until level.width && y in 0 until level.height) tapNow(y * level.width + x)
                }
            },
    ) {
        fun px(p: Offset) = Offset(left + p.x * cell, top + p.y * cell)
        fun centre(c: Int) = px(Offset(c % level.width + 0.5f, c / level.width + 0.5f))

        // The board: a raised card, and a soft tile on every square of its shape.
        val pad = cell * 0.4f
        val cardOrigin = Offset(left - pad, top - pad)
        val cardSize = Size(cell * level.width + pad * 2, cell * level.height + pad * 2)
        val cardBrush = Brush.verticalGradient(listOf(cardTop, cardBottom), cardOrigin.y, cardOrigin.y + cardSize.height)
        if (level.shape == ArrowsShape.Square) {
            drawRoundRect(shadow, cardOrigin + Offset(0f, cell * 0.14f), cardSize, CornerRadius(cell * 0.55f))
            drawRoundRect(cardBrush, cardOrigin, cardSize, CornerRadius(cell * 0.55f))
            drawRoundRect(cardEdge, cardOrigin, cardSize, CornerRadius(cell * 0.55f), style = Stroke(width = (cell * 0.04f).coerceAtLeast(1f)))
        } else {
            // A picture: the raised board takes the picture's own outline, so a star or a house shows at a glance.
            val grow = cell * 0.3f
            val blob = Size(cell + grow * 2, cell + grow * 2)
            for (pass in 0..1) for (c in 0 until level.width * level.height) {
                if (!level.open[c]) continue
                val o = Offset(left + (c % level.width) * cell - grow, top + (c / level.width) * cell - grow)
                if (pass == 0) drawRoundRect(shadow, o + Offset(0f, cell * 0.14f), blob, CornerRadius(grow * 1.4f))
                else drawRoundRect(cardBrush, o, blob, CornerRadius(grow * 1.4f))
            }
        }
        val occupancy = ArrowsRules.occupancy(game)
        val inset = cell * 0.07f
        for (c in 0 until level.width * level.height) {
            if (!level.open[c]) continue
            val o = Offset(left + (c % level.width) * cell + inset, top + (c / level.width) * cell + inset)
            drawRoundRect(tile.copy(alpha = if (grid) 0.075f else 0.045f), o, Size(cell - inset * 2, cell - inset * 2), CornerRadius(cell * 0.22f))
            val empty = occupancy[c] < 0
            if (empty || grid) drawCircle(tile.copy(alpha = if (empty) 0.28f else 0.16f), radius = cell * 0.065f, center = centre(c))
        }

        for (c in level.walls) drawWall(Offset(left + (c % level.width) * cell, top + (c / level.width) * cell), cell, dark)

        val stroke = (cell * 0.17f).coerceAtLeast(2f)
        // The hinted arrow's clear way to the edge.
        val hinted = game.arrows.firstOrNull { it.id == ui.hint }
        val glow = if (reduced) 0.5f else pulse.value
        if (hinted != null) {
            for ((i, c) in ArrowsRules.ahead(hinted, level.width, level.height).withIndex()) {
                drawCircle(accent.copy(alpha = 0.35f + 0.45f * glow * (1f - i * 0.08f).coerceAtLeast(0.3f)), radius = cell * 0.1f, center = centre(c))
            }
        }

        for (a in game.arrows) {
            if (a.id in moving) continue
            val heading = ArrowsRules.heading(a, level.width)
            val full = a.cells.map { centre(it) }
            // Drawing in: from the tail to the head.
            val k = order[a.id] ?: 0
            val start = k.toFloat() / level.arrows.size.coerceAtLeast(1) * 0.55f
            val shown = ((intro.value - start) / 0.45f).coerceIn(0f, 1f)
            if (shown <= 0f) continue
            val points = if (shown >= 1f) full else slice(full, 0f, shown * (full.size - 1)).takeIf { it.size >= 2 } ?: continue
            var color = colourOf(a)
            var shift = Offset.Zero
            if (a.id == blocker && shake.value < 1f) {
                val s = shake.value
                shift = bumpDir * (sin(s * PI.toFloat() * 7f) * cell * 0.09f * (1f - s))
                color = lerp(color, bump, (1f - s) * 0.85f)
            }
            translate(shift.x, shift.y) {
                if (a.id == ui.hint) drawArrow(points, heading, accent.copy(alpha = 0.22f + 0.3f * glow), stroke * 2.8f, cell, gloss = false, shadow = null)
                drawArrow(points, heading, if (a.id == ui.hint) lerp(color, accent, 0.5f + 0.5f * glow) else color, stroke, cell, gloss = true, shadow = shadow, alpha = (shown * 3f).coerceAtMost(1f))
                if (shown >= 1f) {
                    val badge = centre(a.cells[(a.cells.size - 1) / 2])
                    val pair = PairColours[(lockColour[a.id] ?: 0) % PairColours.size]
                    val ice = game.iceLeft(a)
                    when {
                        ice > 0 -> {
                            for (c in a.cells) {
                                val o = Offset(left + (c % level.width) * cell + inset, top + (c / level.width) * cell + inset)
                                drawRoundRect(IceBlue.copy(alpha = 0.5f), o, Size(cell - inset * 2, cell - inset * 2), CornerRadius(cell * 0.22f))
                                drawRoundRect(Color.White.copy(alpha = 0.7f), o, Size(cell - inset * 2, cell - inset * 2), CornerRadius(cell * 0.22f), style = Stroke(width = cell * 0.04f))
                            }
                            drawBadge(badge, cell, IceDeep)
                            drawNumber(text, ice.toString(), badge, (cell * 0.42f).toSp(), Color.White)
                        }
                        game.locked(a) -> {
                            drawBadge(badge, cell, pair)
                            drawPadlock(badge, cell * 0.36f)
                        }
                        a.id in lockColour && level.locks.any { (l, k) -> k == a.id && l !in game.gone } -> {
                            drawBadge(badge, cell, pair)
                            drawKey(badge, cell * 0.36f)
                        }
                    }
                }
            }
        }
        for (m in moving.values) {
            val s = m.along.value
            val points = slice(m.track, s, s + m.arrow.length - 1).map(::px)
            val alpha = if (m.bumped) 1f else 1f - ((s - m.run - 0.5f) / m.arrow.length).coerceIn(0f, 1f)
            drawArrow(points, ArrowsRules.heading(m.arrow, level.width), m.color, stroke, cell, gloss = true, shadow = shadow, alpha = alpha)
        }
        for (b in bursts) {
            val t = b.t.value
            val c = px(b.at)
            drawCircle(b.color.copy(alpha = (1f - t) * 0.55f), radius = cell * (0.25f + 0.75f * t), center = c, style = Stroke(width = cell * 0.08f * (1f - t) + 1f))
            for (i in 0 until 10) {
                val angle = i * (2 * PI / 10).toFloat() + 0.3f
                val d = cell * (0.25f + 1.0f * t)
                drawCircle(
                    (if (i % 2 == 0) b.color else Color.White).copy(alpha = 1f - t),
                    radius = cell * 0.08f * (1f - t) + 0.5f,
                    center = c + Offset(cos(angle) * d, sin(angle) * d),
                )
            }
        }
        if (game.won) {
            val t = party.value
            val c = cardOrigin + Offset(cardSize.width / 2, cardSize.height / 2)
            val r = min(cardSize.width, cardSize.height) * 0.3f * (0.4f + 0.6f * t)
            // Soft rays turning behind it.
            rotate(t * 60f, c) {
                for (i in 0 until 12) {
                    val a = i * (2 * PI / 12).toFloat()
                    val ray = Path().apply {
                        moveTo(c.x, c.y)
                        lineTo(c.x + cos(a - 0.12f) * r * 2.2f, c.y + sin(a - 0.12f) * r * 2.2f)
                        lineTo(c.x + cos(a + 0.12f) * r * 2.2f, c.y + sin(a + 0.12f) * r * 2.2f)
                        close()
                    }
                    drawPath(ray, Brush.radialGradient(listOf(StarGold.copy(alpha = 0.35f * t), Color.Transparent), c, r * 2.2f))
                }
            }
            drawCircle(Brush.radialGradient(listOf(StarGold.copy(alpha = 0.45f * t), Color.Transparent), c, r * 1.4f), r * 1.4f, c)
            drawPath(star(c, r, r * 0.45f), StarGold.copy(alpha = t))
            drawPath(star(c, r, r * 0.45f), Color.White.copy(alpha = 0.5f * t), style = Stroke(width = r * 0.05f, join = StrokeJoin.Round))
        }
    }
}

internal val StarGold = Color(0xFFF5B700)

/** A five-pointed star around [c]. */
private fun star(c: Offset, outer: Float, inner: Float) = Path().apply {
    for (i in 0 until 10) {
        val a = (-PI / 2 + i * PI / 5).toFloat()
        val r = if (i % 2 == 0) outer else inner
        val p = Offset(c.x + cos(a) * r, c.y + sin(a) * r)
        if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
    }
    close()
}

/** Confetti over the whole screen for a cleared level. */
@Composable
internal fun ConfettiOverlay(key: Any) {
    if (LocalReducedMotion.current) return
    val party = remember(key) { Animatable(0f) }
    val confetti = remember(key) {
        val r = Random(key.hashCode())
        List(140) {
            Confetto(
                x = 0.5f + (r.nextFloat() - 0.5f) * 0.4f, y = 0.5f,
                vx = (r.nextFloat() - 0.5f) * 1.6f, vy = -(0.5f + r.nextFloat() * 1.0f),
                spin = (r.nextFloat() - 0.5f) * 1440f, color = ArrowsLook.Dark[r.nextInt(ArrowsLook.Dark.size)],
                size = 0.014f + r.nextFloat() * 0.014f, wide = r.nextBoolean(),
            )
        }
    }
    LaunchedEffect(key) { party.animateTo(1f, tween(2600, easing = LinearEasing)) }
    if (party.value >= 1f) return
    Canvas(Modifier.fillMaxSize()) {
        val tau = party.value * 1.8f
        val fade = 1f - ((party.value - 0.75f) / 0.25f).coerceIn(0f, 1f)
        for (p in confetti) {
            val x = (p.x + p.vx * 0.4f * tau) * size.width
            val y = (p.y + p.vy * 0.5f * tau + 0.45f * tau * tau) * size.height
            val w = p.size * size.width * (if (p.wide) 1.6f else 0.8f)
            val h = p.size * size.width * (if (p.wide) 0.7f else 1.4f)
            rotate(p.spin * party.value, Offset(x, y)) {
                drawRect(p.color.copy(alpha = fade), Offset(x - w / 2, y - h / 2), Size(w, h))
            }
        }
    }
}

/** A bent line through [points] with a shadow and a shine, and an arrowhead at the end pointing the way it is going. */
private fun DrawScope.drawArrow(
    points: List<Offset>,
    heading: Heading,
    color: Color,
    stroke: Float,
    cell: Float,
    gloss: Boolean,
    shadow: Color?,
    alpha: Float = 1f,
) {
    if (points.size < 2 || alpha <= 0f) return
    val last = points.last()
    val before = points[points.size - 2]
    val len = hypot(last.x - before.x, last.y - before.y)
    val dir = if (len > 0.01f) (last - before) / len else Offset(heading.dx.toFloat(), heading.dy.toFloat())
    val body = Path().apply {
        moveTo(points[0].x, points[0].y)
        for (p in points.drop(1)) lineTo(p.x, p.y)
    }
    val side = Offset(-dir.y, dir.x)
    val tip = last + dir * (cell * 0.34f)
    val back = last - dir * (cell * 0.05f)
    val wing = cell * 0.27f
    val head = Path().apply {
        moveTo(tip.x, tip.y)
        lineTo(back.x + side.x * wing, back.y + side.y * wing)
        lineTo(back.x - side.x * wing, back.y - side.y * wing)
        close()
    }
    fun paint(c: Color) {
        drawPath(body, c, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(head, c)
        drawPath(head, c, style = Stroke(width = stroke * 0.55f, join = StrokeJoin.Round))
    }
    if (shadow != null) translate(cell * 0.025f, cell * 0.07f) { paint(shadow.copy(alpha = shadow.alpha * alpha)) }
    paint(color.copy(alpha = color.alpha * alpha))
    if (gloss) {
        // A thin highlight along the top of the tube.
        translate(-stroke * 0.1f, -stroke * 0.16f) {
            drawPath(body, Color.White.copy(alpha = 0.32f * alpha), style = Stroke(width = stroke * 0.3f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

private val PairColours = listOf(Color(0xFFF5B301), Color(0xFFE5407A), Color(0xFF14B8A6), Color(0xFFF97316))
private val IceBlue = Color(0xFFB8E6FF)
private val IceDeep = Color(0xFF3BA7E0)

/** A square of stone. */
private fun DrawScope.drawWall(o: Offset, cell: Float, dark: Boolean) {
    val inset = cell * 0.05f
    val size = Size(cell - inset * 2, cell - inset * 2)
    val top = o + Offset(inset, inset)
    val stone = if (dark) Color(0xFF6B7088) else Color(0xFF8A8FA3)
    drawRoundRect(Color.Black.copy(alpha = 0.25f), top + Offset(0f, cell * 0.06f), size, CornerRadius(cell * 0.18f))
    drawRoundRect(Brush.verticalGradient(listOf(stone, lerp(stone, Color.Black, 0.35f)), top.y, top.y + size.height), top, size, CornerRadius(cell * 0.18f))
    // A few cracks between the bricks.
    val line = Color.Black.copy(alpha = 0.22f)
    val w = cell * 0.035f
    drawLine(line, top + Offset(0f, size.height * 0.5f), top + Offset(size.width, size.height * 0.5f), w)
    drawLine(line, top + Offset(size.width * 0.5f, 0f), top + Offset(size.width * 0.5f, size.height * 0.5f), w)
    drawLine(line, top + Offset(size.width * 0.25f, size.height * 0.5f), top + Offset(size.width * 0.25f, size.height), w)
    drawLine(line, top + Offset(size.width * 0.75f, size.height * 0.5f), top + Offset(size.width * 0.75f, size.height), w)
    drawRoundRect(Color.White.copy(alpha = 0.18f), top, size, CornerRadius(cell * 0.18f), style = Stroke(width = w))
}

/** A round badge for a lock, key or ice count. */
private fun DrawScope.drawBadge(c: Offset, cell: Float, colour: Color) {
    drawCircle(Color.Black.copy(alpha = 0.3f), cell * 0.33f, c + Offset(0f, cell * 0.04f))
    drawCircle(colour, cell * 0.33f, c)
    drawCircle(Color.White, cell * 0.33f, c, style = Stroke(width = cell * 0.05f))
}

private fun DrawScope.drawPadlock(c: Offset, r: Float) {
    val body = Size(r * 1.1f, r * 0.85f)
    val bodyTop = c + Offset(-body.width / 2, -body.height * 0.25f)
    drawArc(Color.White, 180f, 180f, false, c + Offset(-r * 0.36f, -r * 0.75f), Size(r * 0.72f, r * 0.9f), style = Stroke(width = r * 0.18f))
    drawRoundRect(Color.White, bodyTop, body, CornerRadius(r * 0.15f))
    drawCircle(Color.Black.copy(alpha = 0.45f), r * 0.11f, bodyTop + Offset(body.width / 2, body.height * 0.45f))
}

private fun DrawScope.drawKey(c: Offset, r: Float) {
    val ring = c + Offset(-r * 0.45f, 0f)
    drawCircle(Color.White, r * 0.32f, ring, style = Stroke(width = r * 0.18f))
    val w = r * 0.18f
    drawLine(Color.White, ring + Offset(r * 0.3f, 0f), c + Offset(r * 0.75f, 0f), w, StrokeCap.Round)
    drawLine(Color.White, c + Offset(r * 0.5f, 0f), c + Offset(r * 0.5f, r * 0.35f), w, StrokeCap.Round)
    drawLine(Color.White, c + Offset(r * 0.25f, 0f), c + Offset(r * 0.25f, r * 0.28f), w, StrokeCap.Round)
}

private fun DrawScope.drawNumber(text: TextMeasurer, s: String, c: Offset, size: TextUnit, colour: Color) {
    val layout = text.measure(s, TextStyle(color = colour, fontSize = size, fontWeight = FontWeight.Bold))
    drawText(layout, topLeft = c - Offset(layout.size.width / 2f, layout.size.height / 2f))
}
