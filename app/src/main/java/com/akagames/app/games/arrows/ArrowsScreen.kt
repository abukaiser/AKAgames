package com.akagames.app.games.arrows

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedIconToggleButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.akagames.app.GameRegistry
import com.akagames.app.data.ScoreDirection
import com.akagames.app.sound.Sfx
import com.akagames.app.theme.LocalDarkTheme
import com.akagames.app.theme.LocalReducedMotion
import com.akagames.app.ui.ContinueSavedGame
import com.akagames.app.ui.GameSave
import com.akagames.app.ui.GameScaffold
import com.akagames.app.ui.GameSettingsDialog
import com.akagames.app.ui.LocalAppSettings
import com.akagames.app.ui.SettingChoiceRow
import com.akagames.app.ui.SettingSection
import com.akagames.app.ui.SoundPrefs
import com.akagames.app.ui.SoundSettingRows
import com.akagames.app.ui.StatChip
import com.akagames.app.ui.appContainer
import com.akagames.app.ui.gameViewModel
import com.akagames.app.ui.onAccentColor
import com.akagames.app.ui.rememberGamePrefs
import com.akagames.app.ui.rememberGameSound
import com.akagames.app.ui.rememberGameHaptics
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min

object ArrowOutGame {
    const val ID = "arrows"
    const val DIFFICULTY = "difficulty"
    const val GRID = "grid"

    /** The next level to play at [d], stored as the levels are cleared. */
    fun levelKey(d: ArrowsDifficulty) = "level_${d.name}"
    fun nextLevel(prefs: Map<String, String>?, d: ArrowsDifficulty) = prefs?.get(levelKey(d))?.toIntOrNull()?.coerceAtLeast(1) ?: 1
    fun difficulty(prefs: Map<String, String>?) = ArrowsDifficulty.entries.firstOrNull { it.name == prefs?.get(DIFFICULTY) } ?: ArrowsDifficulty.Normal

    /** Levels cleared at every difficulty together: the record on the home screen. */
    fun cleared(prefs: Map<String, String>?) = ArrowsDifficulty.entries.sumOf { nextLevel(prefs, it) - 1 }

    val rules = listOf(
        "Every arrow points the way it will go. Tap one to send it sliding off the board, its tail following its head.",
        "An arrow can only leave if nothing stands in a straight line ahead of its head, all the way to the edge.",
        "Tap one whose way is blocked and it bumps into the arrow in the way: you lose a heart. Lose all three and the level starts again.",
        "Clear every arrow to finish the level. Each one can always be cleared: free the arrows in the way first.",
        "Stuck? A hint lights up an arrow that can go now. You have three hints a level.",
        "Grid shows a dot on every square, to help you see which way is clear.",
        "Easy, Normal and Hard each have their own endless levels, growing bigger as you go, some in the shape of a heart, a diamond or a circle.",
    )

    /** Where the board's squares are in a [side] px square: their size, and the board's top left corner. */
    internal fun fit(side: Float, level: ArrowsLevel): Triple<Float, Float, Float> {
        val cell = min(side / level.width, side / level.height)
        return Triple(cell, (side - cell * level.width) / 2f, (side - cell * level.height) / 2f)
    }

    @Composable
    fun Screen(onExit: () -> Unit) {
        val vm = gameViewModel { ArrowsViewModel(it.records) }
        val ui by vm.state.collectAsStateWithLifecycle()
        val definition = GameRegistry.find(ID)!!
        val accent = definition.accent.resolve(LocalDarkTheme.current)
        val prefs by rememberGamePrefs(ID)
        val container = appContainer()
        val scope = rememberCoroutineScope()
        fun save(key: String, value: String) {
            scope.launch { container.gamePrefs.set(ID, key, value) }
        }
        val soundPrefs = SoundPrefs.from(prefs ?: emptyMap())
        val sound = rememberGameSound(soundPrefs.on, soundPrefs.volume)
        val difficulty = difficulty(prefs)
        val grid = prefs?.get(GRID) == "on"
        val haptics = rememberGameHaptics()
        var showSettings by rememberSaveable { mutableStateOf(false) }

        // The next level opens once the stored progress has loaded.
        LaunchedEffect(prefs != null) {
            if (prefs != null) vm.open(difficulty, nextLevel(prefs, difficulty))
        }
        val game = ui.game

        // A cleared level opens the next one; the levels cleared are the record.
        val prefsNow by rememberUpdatedState(prefs)
        LaunchedEffect(game?.won, game?.level?.number, game?.level?.difficulty) {
            val g = game ?: return@LaunchedEffect
            if (!g.won) return@LaunchedEffect
            sound.play(Sfx.LevelUp)
            val d = g.level.difficulty
            val next = g.level.number + 1
            if (nextLevel(prefsNow, d) < next) {
                container.gamePrefs.set(ID, levelKey(d), next.toString())
                val total = cleared(prefsNow) + (next - nextLevel(prefsNow, d))
                container.records.submitResult(ID, total, ScoreDirection.HigherIsBetter)
            }
        }
        // A whoosh for each arrow that leaves, a knock for each bump.
        LaunchedEffect(ui.taps) {
            when (val t = ui.last) {
                is ArrowTap.Out -> if (!t.state.won) sound.play(Sfx.Slide)
                is ArrowTap.Bumped -> {
                    sound.play(if (t.state.lost) Sfx.GameOver else Sfx.TrickLose)
                    haptics.tick()
                }
                else -> Unit
            }
        }

        ContinueSavedGame(ID) { vm.resume(it) }
        GameScaffold(
            title = definition.title,
            accent = accent,
            howToPlay = rules,
            roundActive = game != null && game.started && !game.over,
            result = null,
            onRestart = vm::retry,
            onExit = onExit,
            save = GameSave(ID, vm::snapshot),
            actions = {
                IconButton(onClick = { showSettings = true }) { Icon(Icons.Filled.Settings, contentDescription = "Game settings") }
            },
            hint = when {
                game == null || game.over -> null
                ui.hint != null -> "The glowing arrow can go now."
                else -> "Tap an arrow whose way out is clear."
            },
            stats = {
                if (game != null) {
                    StatChip(game.level.difficulty.label, game.level.number.toString(), accent, Modifier.semantics { contentDescription = "${game.level.difficulty.label} level ${game.level.number}" })
                    StatChip("Left", game.left.toString(), accent)
                    StatChip(
                        "Hearts",
                        "♥".repeat(game.hearts.coerceAtLeast(0)) + "♡".repeat((ArrowsRules.HEARTS - game.hearts).coerceAtLeast(0)),
                        Color(0xFFE5484D),
                        Modifier.semantics { stateDescription = "${game.hearts} of ${ArrowsRules.HEARTS} hearts left" },
                    )
                }
            },
            controls = {
                when {
                    game == null -> Unit
                    game.won -> Cleared(game, accent, onReplay = vm::retry, onNext = { vm.play(game.level.difficulty, game.level.number + 1) })
                    game.lost -> OutOfHearts(accent, onRetry = vm::retry)
                    else -> PlayButtons(game, grid, accent, onHint = vm::hint, onGrid = { save(GRID, if (grid) "off" else "on") })
                }
            },
        ) { side ->
            if (game != null) Board(game, ui, grid, accent, side, onTap = vm::tap)
        }

        if (showSettings) {
            var volume by remember { mutableFloatStateOf(soundPrefs.volume) }
            GameSettingsDialog(onDismiss = { showSettings = false }) {
                SettingSection("Puzzle")
                SettingChoiceRow(
                    "Difficulty",
                    ArrowsDifficulty.entries.map { it.label.uppercase() },
                    difficulty.ordinal,
                    { i ->
                        val d = ArrowsDifficulty.entries[i]
                        if (d != difficulty) {
                            save(DIFFICULTY, d.name)
                            vm.play(d, nextLevel(prefs, d))
                        }
                    },
                    note = "Each has its own levels; you carry on where you left off.",
                )
                SettingChoiceRow("Grid", listOf("ON", "OFF"), if (grid) 0 else 1, { save(GRID, if (it == 0) "on" else "off") })
                SettingSection("Sound")
                SoundSettingRows(
                    sound = soundPrefs.copy(volume = volume),
                    onSound = { on -> save("sound", if (on) "on" else "off") },
                    onVolume = { volume = it },
                    onPreview = { save("volume", volume.toString()); sound.preview(Sfx.Slide, volume) },
                    haptics = LocalAppSettings.current.haptics,
                    onHaptics = { on -> scope.launch { container.settings.setHaptics(on) } },
                )
            }
        }
    }
}

/** An arrow on its way: sliding off the board, or bumping and coming back. */
private class Moving(val arrow: Arrow, val heading: Heading, val track: List<Offset>, val bumped: Boolean) {
    val along = Animatable(0f)
}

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

/** The part of [track] an arrow of [length] squares covers when it has moved [s] squares along. */
private fun slice(track: List<Offset>, s: Float, length: Int): List<Offset> {
    val end = s + length - 1
    val out = arrayListOf(pointAt(track, s))
    for (i in ceil(s).toInt()..floor(end).toInt()) if (i > s && i < end && i < track.size) out += track[i]
    out += pointAt(track, end)
    return out
}

@Composable
private fun Board(game: ArrowsState, ui: ArrowsUi, grid: Boolean, accent: Color, side: Dp, onTap: (Int) -> Unit) {
    val level = game.level
    val reduced = LocalReducedMotion.current
    val moving = remember(level) { mutableStateMapOf<Int, Moving>() }
    val scope = rememberCoroutineScope()
    val ink = MaterialTheme.colorScheme.onSurface
    val dots = MaterialTheme.colorScheme.onSurfaceVariant
    val bump = MaterialTheme.colorScheme.error

    LaunchedEffect(ui.taps) {
        val t = ui.last ?: return@LaunchedEffect
        if (reduced) return@LaunchedEffect
        when (t) {
            is ArrowTap.Out -> {
                val heading = ArrowsRules.heading(t.arrow, level.width)
                val distance = t.run + t.arrow.length + 1
                val m = Moving(t.arrow, heading, track(t.arrow, level.width, heading, distance + 1), bumped = false)
                moving[t.arrow.id] = m
                scope.launch {
                    m.along.animateTo(distance.toFloat(), tween((110 + 24 * distance).coerceAtMost(650), easing = FastOutLinearInEasing))
                    moving.remove(t.arrow.id)
                }
            }
            is ArrowTap.Bumped -> {
                val heading = ArrowsRules.heading(t.arrow, level.width)
                val m = Moving(t.arrow, heading, track(t.arrow, level.width, heading, t.run + 2), bumped = true)
                moving[t.arrow.id] = m
                scope.launch {
                    m.along.animateTo(t.run + 0.35f, tween(80 + 30 * t.run, easing = FastOutSlowInEasing))
                    m.along.animateTo(0f, tween(220, easing = FastOutSlowInEasing))
                    moving.remove(t.arrow.id)
                }
            }
            is ArrowTap.Missed -> Unit
        }
    }

    val free = remember(game) {
        val occupancy = ArrowsRules.occupancy(game)
        game.arrows.count { ArrowsRules.canLeave(game, it, occupancy) }
    }
    val description = "Arrow Out board, ${level.difficulty.label} level ${level.number}${if (level.shape != ArrowsShape.Square) ", ${level.shape.label.lowercase()} shaped" else ""}. " +
        "${game.left} ${if (game.left == 1) "arrow" else "arrows"} left, $free can leave now. ${game.hearts} hearts." +
        when {
            game.won -> " Cleared!"
            game.lost -> " Out of hearts."
            else -> ""
        }
    val density = LocalDensity.current
    val (cell, left, top) = ArrowOutGame.fit(with(density) { side.toPx() }, level)
    val tapNow by rememberUpdatedState(onTap)
    Canvas(
            Modifier
                .size(side)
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
            val occupancy = ArrowsRules.occupancy(game)
            fun centre(c: Int) = Offset(left + (c % level.width + 0.5f) * cell, top + (c / level.width + 0.5f) * cell)
            // Dots: on the empty squares, or with the grid on, on every square.
            for (c in 0 until level.width * level.height) {
                if (!level.open[c]) continue
                val empty = occupancy[c] < 0
                if (empty || grid) drawCircle(dots.copy(alpha = if (empty) 0.55f else 0.22f), radius = cell * 0.07f, center = centre(c))
            }
            val stroke = (cell * 0.15f).coerceAtLeast(2f)
            fun toPx(p: Offset) = Offset(left + p.x * cell, top + p.y * cell)
            for (a in game.arrows) {
                if (a.id in moving) continue
                val heading = ArrowsRules.heading(a, level.width)
                val points = a.cells.map { centre(it) }
                if (a.id == ui.hint) drawArrow(points, heading, accent.copy(alpha = 0.35f), stroke * 3f, cell)
                drawArrow(points, heading, if (a.id == ui.hint) accent else ink, stroke, cell)
            }
            for (m in moving.values) {
                val points = slice(m.track, m.along.value, m.arrow.length).map(::toPx)
                drawArrow(points, m.heading, if (m.bumped) bump else ink, stroke, cell)
            }
    }
}

/** A bent line through [points], with an arrowhead at the end pointing [heading]. */
private fun DrawScope.drawArrow(points: List<Offset>, heading: Heading, color: Color, stroke: Float, cell: Float) {
    if (points.size < 2) return
    val path = Path().apply {
        moveTo(points[0].x, points[0].y)
        for (p in points.drop(1)) lineTo(p.x, p.y)
    }
    drawPath(path, color, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    val head = points.last()
    val dir = Offset(heading.dx.toFloat(), heading.dy.toFloat())
    val side = Offset(-dir.y, dir.x)
    val tip = head + dir * (cell * 0.32f)
    val back = head - dir * (cell * 0.06f)
    val wing = cell * 0.25f
    val arrowhead = Path().apply {
        moveTo(tip.x, tip.y)
        lineTo(back.x + side.x * wing, back.y + side.y * wing)
        lineTo(back.x - side.x * wing, back.y - side.y * wing)
        close()
    }
    drawPath(arrowhead, color)
    drawPath(arrowhead, color, style = Stroke(width = stroke * 0.6f, join = StrokeJoin.Round))
}

@Composable
private fun PlayButtons(game: ArrowsState, grid: Boolean, accent: Color, onHint: () -> Unit, onGrid: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Button(
            onClick = onHint,
            enabled = game.hintsLeft > 0,
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccentColor()),
            modifier = Modifier.heightIn(min = 48.dp).testTag("arrows_hint"),
        ) {
            Icon(Icons.Filled.Lightbulb, contentDescription = null)
            Spacer(Modifier.size(6.dp))
            Text("Hint (${game.hintsLeft})")
        }
        OutlinedIconToggleButton(
            checked = grid,
            onCheckedChange = { onGrid() },
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.size(48.dp).testTag("arrows_grid"),
        ) {
            Icon(Icons.Filled.GridOn, contentDescription = "Grid", tint = if (grid) accent else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Cleared(game: ArrowsState, accent: Color, onReplay: () -> Unit, onNext: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.semantics(mergeDescendants = true) {}) {
        Text("Level cleared!", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = accent)
        Text(
            "${game.level.difficulty.label} level ${game.level.number}, with ${game.hearts} ${if (game.hearts == 1) "heart" else "hearts"} to spare.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
    Spacer(Modifier.size(8.dp))
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
        OutlinedButton(onClick = onReplay, shape = RoundedCornerShape(8.dp), modifier = Modifier.heightIn(min = 48.dp)) {
            Icon(Icons.Filled.Replay, contentDescription = null)
            Spacer(Modifier.size(6.dp))
            Text("Replay")
        }
        Button(
            onClick = onNext,
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccentColor()),
            modifier = Modifier.heightIn(min = 48.dp).testTag("arrows_next"),
        ) {
            Text("Next level")
            Spacer(Modifier.size(6.dp))
            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null)
        }
    }
}

@Composable
private fun OutOfHearts(accent: Color, onRetry: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.semantics(mergeDescendants = true) {}) {
        Text("Out of hearts", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
        Text(
            "Look for an arrow with a clear way to the edge before you tap.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
    Spacer(Modifier.size(8.dp))
    Button(
        onClick = onRetry,
        shape = RoundedCornerShape(8.dp),
        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccentColor()),
        modifier = Modifier.heightIn(min = 48.dp).testTag("arrows_retry"),
    ) {
        Icon(Icons.Filled.Replay, contentDescription = null)
        Spacer(Modifier.size(6.dp))
        Text("Try again")
    }
}
