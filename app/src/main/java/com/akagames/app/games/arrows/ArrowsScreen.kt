package com.akagames.app.games.arrows

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.OutlinedIconToggleButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.akagames.app.GameRegistry
import com.akagames.app.data.ScoreDirection
import com.akagames.app.sound.Sfx
import com.akagames.app.theme.LocalDarkTheme
import com.akagames.app.theme.LocalReducedMotion
import com.akagames.app.theme.currentLook
import com.akagames.app.theme.stylePanel
import com.akagames.app.ui.ContinueSavedGame
import com.akagames.app.ui.GamePanelColors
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
import com.akagames.app.ui.rememberGameHaptics
import com.akagames.app.ui.rememberGamePrefs
import com.akagames.app.ui.rememberGameSound
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

private val Gold = StarGold
private val HeartRed = Color(0xFFE5484D)

object ArrowOutGame {
    const val ID = "arrows"
    const val DIFFICULTY = "difficulty"
    const val GRID = "grid"
    const val COLOURS = "colours"
    const val BOARD = "board"

    /** How much of the screen the board takes. */
    enum class BoardSize(val key: String, val label: String) {
        /** A square, like the other games' boards. */
        Normal("normal", "NORMAL"),
        /** All the space between the scores and the buttons. */
        Big("big", "BIG"),
        /** Edge to edge under the title bar, with the level and hearts on one slim line. */
        Full("full", "FULL"),
    }
    fun boardSize(prefs: Map<String, String>?) = BoardSize.entries.firstOrNull { it.key == prefs?.get(BOARD) } ?: BoardSize.Big

    /** The next level to play at [d], stored as the levels are cleared. */
    fun levelKey(d: ArrowsDifficulty) = "level_${d.key}"
    fun nextLevel(prefs: Map<String, String>?, d: ArrowsDifficulty) = prefs?.get(levelKey(d))?.toIntOrNull()?.coerceAtLeast(1) ?: 1
    fun difficulty(prefs: Map<String, String>?) = ArrowsDifficulty.byKey(prefs?.get(DIFFICULTY)) ?: ArrowsDifficulty.Normal

    /** Levels cleared at every difficulty together: the record on the home screen. */
    fun cleared(prefs: Map<String, String>?) = ArrowsDifficulty.entries.sumOf { nextLevel(prefs, it) - 1 }

    /** Stars for clearing a level: three without a bump, one fewer for every heart lost. */
    fun starsFor(hearts: Int, d: ArrowsDifficulty) = (3 - (d.hearts - hearts)).coerceIn(1, 3)

    /** The best stars won on level [number] of [d]. */
    fun starsKey(d: ArrowsDifficulty, number: Int) = "stars_${d.key}_$number"
    fun stars(prefs: Map<String, String>?, d: ArrowsDifficulty, number: Int) = prefs?.get(starsKey(d, number))?.toIntOrNull()?.coerceIn(0, 3) ?: 0
    fun totalStars(prefs: Map<String, String>?, d: ArrowsDifficulty) = (1 until nextLevel(prefs, d)).sumOf { stars(prefs, d, it) }

    val rules = listOf(
        "Every arrow points the way it will go. Tap one to send it sliding off the board, its tail following its head.",
        "An arrow can only leave if nothing stands in a straight line ahead of its head, all the way to the edge.",
        "Tap one whose way is blocked and it bumps into the arrow in the way: you lose a heart. Lose all your hearts (three, or two on Hard) and the level starts again.",
        "Clear every arrow to finish the level. Each one can always be cleared: free the arrows in the way first.",
        "Clear a level without a bump for three stars; every heart lost costs a star.",
        "Stuck? A hint lights up an arrow that can go now and dots its way out. You have three hints a level, one on Hard.",
        "Hard adds three twists. Stone walls never move, and no arrow ever points into one.",
        "A locked arrow (padlock) can't move until the arrow with the matching key, in the same colour, has left the board.",
        "A frozen arrow (ice, with a number) thaws by one each time any arrow leaves; it can move once the number is gone. Tapping a locked or frozen arrow costs no heart.",
        "The grid button puts a dot on every square, to help you see which way is clear.",
        "Levels lists the levels you have cleared with their stars: play any of them again to win more.",
        "Settings › Board size makes the board Normal (a square), Big (all the space between the scores and the buttons) or Full (edge to edge, with the level and hearts on one slim line).",
        "Easy, Normal and Hard each have their own endless levels, growing bigger as you go. Every few levels the board is a picture: a heart, a star, a cat, a house, a fish, a dog, a bird, the map of Bangladesh, a diamond, a Christmas tree, a butterfly, a rabbit, a moon, a circle, a rocket, a turtle, a crown, an owl, a big arrow, a mushroom, a plus, a snowman, an hourglass or a ring.",
    )

    /**
     * Where the board's squares are in a [width] × [height] px area: their size, and the top left corner of the squares
     * (with room for the board's rim). The board takes the whole area, not just a square, so a board taller than it is
     * wide still spans the screen.
     */
    internal fun fit(width: Float, height: Float, level: ArrowsLevel): Triple<Float, Float, Float> {
        val cell = min(width / (level.width + 0.9f), height / (level.height + 0.9f))
        return Triple(cell, (width - cell * level.width) / 2f, (height - cell * level.height) / 2f)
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
        val colourful = prefs?.get(COLOURS) != "plain"
        val boardSize = boardSize(prefs)
        val full = boardSize == BoardSize.Full
        val haptics = rememberGameHaptics()
        var showSettings by rememberSaveable { mutableStateOf(false) }
        var showLevels by rememberSaveable { mutableStateOf(false) }

        // The next level opens once the stored progress has loaded.
        LaunchedEffect(prefs != null) {
            if (prefs != null) vm.open(difficulty, nextLevel(prefs, difficulty))
        }
        val game = ui.game

        // A cleared level keeps its best stars and opens the next one; the levels cleared are the record.
        // The saving runs in the app's background scope: this effect restarts as soon as the next
        // level opens, and a save it ran itself would be cancelled half-way.
        val prefsNow by rememberUpdatedState(prefs)
        LaunchedEffect(game?.won, game?.level?.number, game?.level?.difficulty, ui.round) {
            val g = game ?: return@LaunchedEffect
            if (!g.won) return@LaunchedEffect
            sound.play(if (g.hearts == g.level.difficulty.hearts) Sfx.GameWin else Sfx.LevelUp)
            val d = g.level.difficulty
            val n = g.level.number
            val earned = starsFor(g.hearts, d)
            val betterStars = earned > stars(prefsNow, d, n)
            val opensNext = nextLevel(prefsNow, d) < n + 1
            val total = cleared(prefsNow) + (n + 1 - nextLevel(prefsNow, d))
            container.background.launch {
                if (betterStars) container.gamePrefs.set(ID, starsKey(d, n), earned.toString())
                if (opensNext) {
                    container.gamePrefs.set(ID, levelKey(d), (n + 1).toString())
                    container.records.submitResult(ID, total, ScoreDirection.HigherIsBetter)
                }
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
                is ArrowTap.Held -> {
                    sound.play(Sfx.Click)
                    haptics.tick()
                }
                else -> Unit
            }
        }

        ContinueSavedGame(ID) { vm.resume(it) }
        Box(Modifier.fillMaxSize()) {
            GameScaffold(
                title = definition.title,
                accent = accent,
                howToPlay = rules,
                roundActive = game != null && game.started && !game.over,
                result = null,
                onRestart = vm::retry,
                onExit = onExit,
                save = GameSave(ID, auto = true, vm::snapshot),
                fullBleed = full,
                actions = {
                    IconButton(onClick = { showSettings = true }) { Icon(Icons.Filled.Settings, contentDescription = "Game settings") }
                },
                hint = when {
                    game == null || game.over -> null
                    ui.hint != null -> "The glowing arrow can go now."
                !game.started && game.level.shape != ArrowsShape.Square -> "${game.level.shape.phrase.replaceFirstChar { it.uppercase() }}! Tap an arrow whose way out is clear."
                    else -> "Tap an arrow whose way out is clear."
                },
                stats = {
                    if (game != null) {
                        StatChip(game.level.difficulty.label, game.level.number.toString(), accent, Modifier.semantics { contentDescription = "${game.level.difficulty.label} level ${game.level.number}" })
                        StatChip("Left", game.left.toString(), accent)
                        HeartsChip(game.hearts, game.level.difficulty.hearts)
                        ProgressStrip(game.level.arrows.size - game.left, game.level.arrows.size, accent)
                    }
                },
                controls = {
                    if (full) Spacer(Modifier.height(6.dp))
                    when {
                        game == null -> Unit
                        game.won -> Cleared(game, accent, onReplay = vm::retry, onNext = { vm.play(game.level.difficulty, game.level.number + 1) })
                        game.lost -> OutOfHearts(accent, onRetry = vm::retry)
                        else -> PlayButtons(
                            game, grid, accent,
                            onHint = vm::hint,
                            onGrid = { save(GRID, if (grid) "off" else "on") },
                            onLevels = { showLevels = true },
                        )
                    }
                    if (full) Spacer(Modifier.height(8.dp))
                },
            ) { side ->
                when {
                    game == null -> Unit
                    boardSize == BoardSize.Normal -> ArrowsBoard(game, ui, grid, colourful, accent, side, side, onTap = vm::tap)
                    // Big: the whole space between the buttons, a little into the side margins (only the board's rim
                    // reaches them), rather than a square: most boards are taller than they are wide.
                    boardSize == BoardSize.Big ->
                        BoxWithConstraints(Modifier.fillMaxSize().spreadSideways(BOARD_SPREAD), contentAlignment = Alignment.Center) {
                            ArrowsBoard(game, ui, grid, colourful, accent, minOf(maxWidth, 720.dp), minOf(maxHeight, 900.dp), onTap = vm::tap)
                        }
                    else -> Column(Modifier.fillMaxSize()) {
                        SlimStats(game, accent)
                        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            ArrowsBoard(game, ui, grid, colourful, accent, minOf(maxWidth, 900.dp), minOf(maxHeight, 1200.dp), onTap = vm::tap)
                        }
                    }
                }
            }
            if (game?.won == true) ConfettiOverlay(ui.round to game.level)
        }

        if (showLevels && game != null) {
            LevelPicker(
                prefs = prefs,
                start = game.level.difficulty,
                current = game.level,
                onPlay = { d, n ->
                    showLevels = false
                    if (d != difficulty) save(DIFFICULTY, d.key)
                    vm.play(d, n)
                },
                onDismiss = { showLevels = false },
            )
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
                            save(DIFFICULTY, d.key)
                            vm.play(d, nextLevel(prefs, d))
                        }
                    },
                    note = "Each has its own levels; you carry on where you left off.",
                )
                SettingChoiceRow("Arrows", listOf("COLOUR", "PLAIN"), if (colourful) 0 else 1, { save(COLOURS, if (it == 0) "colour" else "plain") })
                SettingChoiceRow("Grid", listOf("ON", "OFF"), if (grid) 0 else 1, { save(GRID, if (it == 0) "on" else "off") })
                SettingChoiceRow(
                    "Board size",
                    BoardSize.entries.map { it.label },
                    boardSize.ordinal,
                    { save(BOARD, BoardSize.entries[it].key) },
                    note = "Full fills the screen edge to edge, with the level and hearts on one slim line.",
                )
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

/** A heart, drawn to fit [w] × [h]. */
private fun heart(w: Float, h: Float) = Path().apply {
    moveTo(w / 2, h * 0.92f)
    cubicTo(w * 0.04f, h * 0.6f, w * 0.0f, h * 0.2f, w * 0.27f, h * 0.12f)
    cubicTo(w * 0.41f, h * 0.08f, w * 0.5f, h * 0.2f, w * 0.5f, h * 0.27f)
    cubicTo(w * 0.5f, h * 0.2f, w * 0.59f, h * 0.08f, w * 0.73f, h * 0.12f)
    cubicTo(w * 1.0f, h * 0.2f, w * 0.96f, h * 0.6f, w / 2, h * 0.92f)
    close()
}

/** The hearts left, each emptying with a little pop when it is lost. */
/** The level, arrows left and hearts on one slim line, with the progress under it: the stats for a full-screen board. */
@Composable
private fun SlimStats(game: ArrowsState, accent: Color) {
    val heart = with(LocalDensity.current) { 18.sp.toDp() }
    val outline = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("arrows_slim_stats")) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
            Text(
                "${game.level.difficulty.label} ${game.level.number}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = accent,
                modifier = Modifier.semantics { contentDescription = "${game.level.difficulty.label} level ${game.level.number}" },
            )
            Text(
                "  ·  ${game.left} left",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.semantics(mergeDescendants = true) { stateDescription = "${game.hearts} of ${game.level.difficulty.hearts} hearts left" },
            ) {
                repeat(game.level.difficulty.hearts) { i ->
                    Canvas(Modifier.size(heart)) {
                        val p = heart(size.width, size.height)
                        if (i < game.hearts) drawPath(p, HeartRed)
                        drawPath(p, if (i < game.hearts) HeartRed else outline, style = Stroke(width = size.width * 0.08f))
                    }
                }
            }
        }
        ProgressStrip(game.level.arrows.size - game.left, game.level.arrows.size, accent)
    }
}

@Composable
private fun HeartsChip(hearts: Int, max: Int) {
    val reduced = LocalReducedMotion.current
    val size = with(LocalDensity.current) { 24.sp.toDp() }
    val outline = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    Surface(
        modifier = Modifier
            .stylePanel(currentLook(), MaterialTheme.shapes.medium, accent = HeartRed)
            .semantics(mergeDescendants = true) { stateDescription = "$hearts of $max hearts left" },
        shape = MaterialTheme.shapes.medium,
        color = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("HEARTS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.padding(top = 2.dp)) {
                repeat(max) { i ->
                    val fill by animateFloatAsState(if (i < hearts) 1f else 0f, if (reduced) snap() else tween(480), label = "heart")
                    Canvas(Modifier.size(size).scale(1f + 0.4f * sin(PI.toFloat() * fill))) {
                        val p = heart(this.size.width, this.size.height)
                        drawPath(p, HeartRed.copy(alpha = fill))
                        drawPath(p, if (fill > 0.5f) HeartRed else outline, style = Stroke(width = this.size.width * 0.08f))
                    }
                }
            }
        }
    }
}

/** How much of the board is cleared, as a slim bar under the counts. */
@Composable
private fun ProgressStrip(done: Int, total: Int, accent: Color) {
    val reduced = LocalReducedMotion.current
    val fraction by animateFloatAsState(if (total == 0) 0f else done.toFloat() / total, if (reduced) snap() else tween(350), label = "progress")
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
            .semantics { contentDescription = "$done of $total arrows cleared" }
            .testTag("arrows_progress"),
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction)
                .clip(RoundedCornerShape(3.dp))
                .background(Brush.horizontalGradient(listOf(accent.copy(alpha = 0.7f), accent))),
        )
    }
}

@Composable
private fun PlayButtons(game: ArrowsState, grid: Boolean, accent: Color, onHint: () -> Unit, onGrid: () -> Unit, onLevels: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedIconButton(onClick = onLevels, shape = RoundedCornerShape(8.dp), modifier = Modifier.size(48.dp).testTag("arrows_levels")) {
            Icon(Icons.AutoMirrored.Filled.List, contentDescription = "Levels")
        }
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

/** Three stars that pop in one after another; the ones not won stay grey. */
@Composable
private fun StarRow(earned: Int, size: androidx.compose.ui.unit.Dp) {
    val reduced = LocalReducedMotion.current
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
        repeat(3) { i ->
            val pop = remember { Animatable(if (reduced) 1f else 0f) }
            LaunchedEffect(Unit) {
                if (!reduced) {
                    delay(180L * i + 150L)
                    pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
                }
            }
            Icon(
                Icons.Filled.Star,
                contentDescription = null,
                tint = if (i < earned) Gold else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f),
                modifier = Modifier.size(if (i == 1) size * 1.25f else size).scale(pop.value),
            )
        }
    }
}

@Composable
private fun Cleared(game: ArrowsState, accent: Color, onReplay: () -> Unit, onNext: () -> Unit) {
    val stars = ArrowOutGame.starsFor(game.hearts, game.level.difficulty)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = "Level cleared with $stars of 3 stars" },
    ) {
        StarRow(stars, 36.dp)
        Text(
            if (stars == 3) "Perfect!" else "Level cleared!",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = accent,
        )
        Text(
            when (stars) {
                3 -> "${game.level.difficulty.label} level ${game.level.number}, not a single bump."
                else -> "${game.level.difficulty.label} level ${game.level.number}. Clear it without a bump for 3 stars."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 16.dp),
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
            modifier = Modifier.padding(horizontal = 16.dp),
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

/** A small picture of a board [shape], square by square. */
@Composable
private fun MiniShape(shape: ArrowsShape, color: Color, modifier: Modifier = Modifier) {
    // The picture's own board, as Easy plays it, fitted into a small box.
    val (w, h, open) = remember(shape) { ArrowsRules.board(ArrowsDifficulty.Easy, ArrowsDifficulty.Easy.shapeEvery, shape) }
    val cell = 20f / maxOf(w, h)
    Canvas(modifier.size(width = (cell * w).dp, height = (cell * h).dp)) {
        val c = size.width / w
        for (i in open.indices) if (open[i]) {
            drawRect(color, androidx.compose.ui.geometry.Offset((i % w) * c, (i / w) * c), androidx.compose.ui.geometry.Size(c * 0.86f, c * 0.86f))
        }
    }
}

/** Every level cleared at a difficulty, with its stars, the next one to play, and a couple still locked. */
@Composable
private fun LevelPicker(
    prefs: Map<String, String>?,
    start: ArrowsDifficulty,
    current: ArrowsLevel,
    onPlay: (ArrowsDifficulty, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var shown by remember { mutableStateOf(start) }
    val next = ArrowOutGame.nextLevel(prefs, shown)
    GameSettingsDialog(onDismiss = onDismiss, title = "Levels") {
        SettingChoiceRow("Difficulty", ArrowsDifficulty.entries.map { it.label.uppercase() }, shown.ordinal, { shown = ArrowsDifficulty.entries[it] })
        val found = (1 until next).map { ArrowsRules.shapeOf(shown, it) }.filter { it != ArrowsShape.Square }.toSet().size
        Text(
            "${next - 1} cleared  ·  ★ ${ArrowOutGame.totalStars(prefs, shown)} of ${(next - 1) * 3}  ·  shapes $found of ${ArrowsRules.shapeCycle.size}",
            color = Color.White.copy(alpha = 0.75f),
            fontSize = 14.sp,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )
        // Only the levels in sight are built: after a few hundred, building them all held the game up.
        key(shown) {
            LazyVerticalGrid(
                GridCells.FixedSize(64.dp),
                Modifier.fillMaxWidth().heightIn(max = 400.dp).testTag("arrows_level_list"),
                state = rememberLazyGridState(initialFirstVisibleItemIndex = (next - 12).coerceAtLeast(0)),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
            items(next + 2, key = { it }) { index ->
                val n = index + 1
                val open = n <= next
                val stars = ArrowOutGame.stars(prefs, shown, n)
                val here = shown == current.difficulty && n == current.number
                val shape = ArrowsRules.shapeOf(shown, n)
                Surface(
                    onClick = { onPlay(shown, n) },
                    enabled = open,
                    shape = RoundedCornerShape(10.dp),
                    color = when {
                        n == next -> GamePanelColors.Gold.copy(alpha = 0.22f)
                        open -> Color.White.copy(alpha = 0.08f)
                        else -> Color.White.copy(alpha = 0.03f)
                    },
                    contentColor = Color.White,
                    border = BorderStroke(if (here) 2.dp else 1.dp, if (here) GamePanelColors.Gold else GamePanelColors.Edge),
                    modifier = Modifier
                        .width(64.dp)
                        .heightIn(min = 82.dp)
                        .testTag("arrows_level_$n")
                        .semantics {
                            role = Role.Button
                            val shaped = if (shape != ArrowsShape.Square) ", ${shape.phrase}" else ""
                            contentDescription = when {
                                !open -> "Level $n$shaped, locked"
                                n == next -> "Level $n$shaped, next to play"
                                else -> "Level $n$shaped, $stars of 3 stars"
                            }
                        },
                ) {
                    Column(Modifier.padding(vertical = 6.dp).heightIn(min = 70.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        if (open) {
                            Text(n.toString(), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = if (n == next) GamePanelColors.Gold else Color.White)
                            if (n < next) {
                                Text(
                                    "★".repeat(stars) + "☆".repeat(3 - stars),
                                    fontSize = 12.sp,
                                    color = Gold,
                                )
                            } else {
                                Text("PLAY", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = GamePanelColors.Gold)
                            }
                            if (shape != ArrowsShape.Square) MiniShape(shape, Color.White.copy(alpha = 0.6f), Modifier.padding(top = 3.dp))
                        } else {
                            Icon(Icons.Filled.Lock, contentDescription = null, tint = Color.White.copy(alpha = 0.35f), modifier = Modifier.size(22.dp))
                            // A peek at the shape to come.
                            if (shape != ArrowsShape.Square) MiniShape(shape, Color.White.copy(alpha = 0.3f), Modifier.padding(top = 3.dp))
                        }
                    }
                }
            }
            }
        }
    }
}

/** How far the board may reach into the screen's side margins: less than its rim, so every square stays inside them. */
private val BOARD_SPREAD = 8.dp

/** Lays the content out [extra] wider on each side than the space it is given, centred on it. */
private fun Modifier.spreadSideways(extra: Dp) = layout { measurable, constraints ->
    val e = if (constraints.hasBoundedWidth) extra.roundToPx() else 0
    val wide = constraints.maxWidth + e * 2
    val placeable = measurable.measure(constraints.copy(minWidth = wide, maxWidth = wide))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-e, 0) }
}
