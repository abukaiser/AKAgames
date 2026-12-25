package com.akagames.app.games.blocks

import com.akagames.app.theme.currentLook
import com.akagames.app.theme.stylePanel
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.akagames.app.GameRegistry
import com.akagames.app.data.ScoreDirection
import com.akagames.app.pluralMoves
import com.akagames.app.sound.Sfx
import com.akagames.app.theme.LocalDarkTheme
import com.akagames.app.theme.LocalReducedMotion
import com.akagames.app.ui.ContinueSavedGame
import com.akagames.app.ui.GameControls
import com.akagames.app.ui.GameSave
import com.akagames.app.ui.GameScaffold
import com.akagames.app.ui.SoundPrefs
import com.akagames.app.ui.StatChip
import com.akagames.app.ui.appContainer
import com.akagames.app.ui.gameViewModel
import com.akagames.app.ui.onAccentColor
import com.akagames.app.ui.rememberGamePrefs
import com.akagames.app.ui.rememberGameSound
import kotlinx.coroutines.launch
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import com.akagames.app.ui.GameSettingsDialog
import com.akagames.app.ui.SettingChoiceRow
import com.akagames.app.ui.SettingSection
import com.akagames.app.ui.SoundSettingRows
import com.akagames.app.ui.LocalAppSettings
import kotlin.math.roundToInt

object BlockEscapeGame {
    const val ID = "blocks"

    val rules = listOf(
        "Get the red block out through the gap in the right-hand side of the board.",
        "Drag a block to slide it. Blocks lying across slide left and right; blocks standing up slide up and down. They can't jump over each other.",
        "Every slide counts as one move, however far it goes. Undo takes a move back.",
        "Each level can be solved; the goal shows the fewest moves it takes. Solve it in that many for 3 stars, a few more for 2.",
        "Stuck? Hint shows the next move of the shortest way out.",
        "Five packs from Beginner to Expert, 30 levels each. Solve a level to open the next one in its pack.",
        "Solve every level of a pack to open the next pack: all of Beginner opens Easy, all of Easy opens Medium, and so on.",
    )

    /** Stored progress for level [index]: best stars and fewest moves. */
    fun starsKey(index: Int) = "stars_$index"
    const val BOARD = "board"
    const val BARS = "bars"
    const val SUCCESS = "success"
    fun boardStyle(prefs: Map<String, String>) = BoardStyle.entries.firstOrNull { it.name == prefs[BOARD] } ?: BoardStyle.Wood
    fun barStyle(prefs: Map<String, String>) = BarStyle.entries.firstOrNull { it.name == prefs[BARS] } ?: BarStyle.Wood
    fun successSound(prefs: Map<String, String>) = SuccessSound.entries.firstOrNull { it.name == prefs[SUCCESS] } ?: SuccessSound.LevelUp
    fun movesKey(index: Int) = "moves_$index"

    fun stars(prefs: Map<String, String>, level: BlocksLevel) = prefs[starsKey(level.index)]?.toIntOrNull() ?: 0

    /**
     * Beginner is always open; every other pack opens once the pack before it is solved in full.
     * A pack you have already solved a level in stays open, so progress from before packs were
     * locked is kept.
     */
    fun packOpen(prefs: Map<String, String>, pack: BlocksPack): Boolean {
        if (pack.ordinal == 0) return true
        if (BlocksLevels.inPack(pack).any { stars(prefs, it) > 0 }) return true
        return BlocksLevels.inPack(BlocksPack.entries[pack.ordinal - 1]).all { stars(prefs, it) > 0 }
    }

    /** In an open pack, the first level is open, and each other one once the one before it (or itself) is solved. */
    fun unlocked(prefs: Map<String, String>, level: BlocksLevel): Boolean {
        if (!packOpen(prefs, level.pack)) return false
        if (level.number == 1 || stars(prefs, level) > 0) return true
        return BlocksLevels.inPack(level.pack).getOrNull(level.number - 2)?.let { stars(prefs, it) > 0 } == true
    }

    @Composable
    fun Screen(onExit: () -> Unit) {
        val vm = gameViewModel { BlocksViewModel(it.records) }
        val ui by vm.state.collectAsStateWithLifecycle()
        val definition = GameRegistry.find(ID)!!
        val accent = definition.accent.resolve(LocalDarkTheme.current)
        val prefsState by rememberGamePrefs(ID)
        val prefs = prefsState ?: emptyMap()
        val container = appContainer()
        val scope = rememberCoroutineScope()
        val soundPrefs = SoundPrefs.from(prefs)
        val sound = rememberGameSound(soundPrefs.on, soundPrefs.volume)
        var showSettings by remember { mutableStateOf(false) }
        fun save(key: String, value: String) { container.background.launch { container.gamePrefs.set(ID, key, value) } }
        val game = ui.game
        val solvedCount = BlocksLevels.all.count { stars(prefs, it) > 0 }
        val starCount = BlocksLevels.all.sumOf { stars(prefs, it) }

        // A solved level saves its stars and fewest moves, and the number of levels solved is the record.
        // The saving runs in the app's background scope: this effect restarts as soon as the next
        // level opens, and a save it ran itself would be cancelled half-way.
        LaunchedEffect(game?.isSolved, game?.level) {
            val g = game ?: return@LaunchedEffect
            if (!g.isSolved) return@LaunchedEffect
            successSound(prefs).sfx?.let(sound::play)
            val i = g.level.index
            val earned = BlocksRules.stars(g.moves, g.level.minMoves)
            val old = prefs[starsKey(i)]?.toIntOrNull() ?: 0
            val oldMoves = prefs[movesKey(i)]?.toIntOrNull()
            val solved = solvedCount + if (old == 0) 1 else 0
            container.background.launch {
                if (earned > old) container.gamePrefs.set(ID, starsKey(i), earned.toString())
                if (oldMoves == null || g.moves < oldMoves) container.gamePrefs.set(ID, movesKey(i), g.moves.toString())
                container.records.submitResult(ID, solved, ScoreDirection.HigherIsBetter)
            }
        }
        // A knock for every slide.
        val lastMoves = remember { intArrayOf(-1) }
        SideEffect {
            val m = game?.moves ?: -1
            if (game != null && lastMoves[0] >= 0 && m != lastMoves[0]) sound.play(Sfx.Slide)
            lastMoves[0] = m
        }

        ContinueSavedGame(ID) { vm.resume(it) }
        var controlsRef by remember { mutableStateOf<GameControls?>(null) }
        GameScaffold(
            title = definition.title,
            accent = accent,
            howToPlay = rules,
            roundActive = game != null && game.moves > 0 && !game.isSolved,
            result = null,
            onRestart = { if (game != null) vm.reset() },
            onExit = onExit,
            save = GameSave(ID, auto = true, vm::snapshot),
            actions = {
                SideEffect { controlsRef = it }
                IconButton(onClick = { showSettings = true }, modifier = Modifier.testTag("blocks_settings")) {
                    Icon(Icons.Filled.Settings, contentDescription = "Game settings")
                }
            },
            hint = when {
                game == null -> "Choose a level. Solve one to open the next."
                game.isSolved -> null
                else -> "Slide the blocks so the red one can leave through the gap on the right."
            },
            stats = {
                if (game != null) {
                    StatChip(game.level.pack.label, game.level.number.toString(), accent)
                    StatChip("Moves", game.moves.toString(), accent)
                    StatChip("Goal", game.level.minMoves.toString(), MaterialTheme.colorScheme.secondary)
                } else {
                    StatChip("Solved", "$solvedCount/${BlocksLevels.all.size}", accent)
                    StatChip("Stars", "$starCount/${BlocksLevels.all.size * 3}", Color(0xFFF59E0B))
                }
            },
            controls = {
                when {
                    game == null -> {}
                    game.isSolved -> {
                        // The level just solved counts, even before its stars are saved.
                        val withThis = prefs + (starsKey(game.level.index) to maxOf(1, stars(prefs, game.level)).toString())
                        val next = vm.nextLevel()?.takeIf { unlocked(withThis, it) }
                        LevelComplete(game, accent, next, onNext = vm::play, onReplay = vm::reset, onLevels = vm::showLevels)
                    }
                    else -> PlayButtons(game, accent, vm::undo, vm::hint) { controlsRef?.requestEnd?.invoke(vm::showLevels) }
                }
            },
        ) { side ->
            if (game == null) {
                LevelPicker(ui.pack, prefs, accent, side, onPack = vm::choosePack, onPlay = vm::play)
            } else {
                Board(game, ui.hint, side, boardStyle(prefs), barStyle(prefs), onMove = vm::move)
            }
        }

        if (showSettings) {
            var volume by remember { mutableFloatStateOf(soundPrefs.volume) }
            GameSettingsDialog(onDismiss = { showSettings = false }) {
                SettingSection("Look")
                SettingChoiceRow("Board style", BoardStyle.entries.map { it.label }, boardStyle(prefs).ordinal, { save(BOARD, BoardStyle.entries[it].name) })
                SettingChoiceRow(
                    "Block style", BarStyle.entries.map { it.label }, barStyle(prefs).ordinal, { save(BARS, BarStyle.entries[it].name) },
                    note = "The red block stays red in every style.",
                )
                SettingSection("Sound")
                SettingChoiceRow(
                    "Success sound", SuccessSound.entries.map { it.label }, successSound(prefs).ordinal,
                    { i ->
                        val s = SuccessSound.entries[i]
                        save(SUCCESS, s.name)
                        s.sfx?.let { sound.preview(it, volume) }
                    },
                    note = "Plays when the red block gets out. Pick one to hear it.",
                )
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

/** Settings › Board style: the frame and the floor the blocks slide on. */
enum class BoardStyle(val label: String, val frame: Color, val frameLight: Color, val felt: Color) {
    Wood("WOOD", Color(0xFF6B3F1F), Color(0xFF8B5A2B), Color(0xFFE9CFA3)),
    Slate("SLATE", Color(0xFF374151), Color(0xFF4B5563), Color(0xFFD1D5DB)),
    Garden("GARDEN", Color(0xFF166534), Color(0xFF15803D), Color(0xFFBBF7D0)),
    Night("NIGHT", Color(0xFF1E1B4B), Color(0xFF312E81), Color(0xFF475569)),
}

/** Settings › Block style: how the other blocks look; the key block is always red. */
enum class BarStyle(val label: String) { Wood("WOOD"), Colour("COLOUR"), Stone("STONE"), Candy("CANDY") }

/** Settings › Success sound: what plays when the red block gets out. */
enum class SuccessSound(val label: String, val sfx: Sfx?) {
    LevelUp("SPARK", Sfx.LevelUp), Fanfare("TA-DA", Sfx.GameWin), Cheer("CHEER", Sfx.HandWin), Chime("CHIME", Sfx.PowerUp), Off("OFF", null),
}

private val BrightBars = listOf(
    Color(0xFF60A5FA) to Color(0xFF1D4ED8), Color(0xFF34D399) to Color(0xFF047857), Color(0xFFFBBF24) to Color(0xFFB45309),
    Color(0xFFA78BFA) to Color(0xFF6D28D9), Color(0xFF22D3EE) to Color(0xFF0E7490), Color(0xFFF472B6) to Color(0xFFBE185D),
    Color(0xFFFB923C) to Color(0xFFC2410C), Color(0xFFA3E635) to Color(0xFF4D7C0F),
)
private val CandyBars = listOf(
    Color(0xFFFBCFE8) to Color(0xFFF472B6), Color(0xFFBAE6FD) to Color(0xFF38BDF8), Color(0xFFFDE68A) to Color(0xFFF59E0B),
    Color(0xFFDDD6FE) to Color(0xFFA78BFA), Color(0xFFBBF7D0) to Color(0xFF4ADE80), Color(0xFFFED7AA) to Color(0xFFFB923C),
)

/** A block's light and dark shades in [style]. */
private fun barColours(style: BarStyle, id: Char): Pair<Color, Color> = when {
    id == BlocksRules.KEY -> KeyLight to KeyDark
    style == BarStyle.Wood -> WoodLight to WoodDark
    style == BarStyle.Stone -> Color(0xFFB8BCC4) to Color(0xFF6B7280)
    style == BarStyle.Colour -> BrightBars[(id - 'B').mod(BrightBars.size)]
    else -> CandyBars[(id - 'B').mod(CandyBars.size)]
}

private val WoodLight = Color(0xFFD9A066)
private val WoodDark = Color(0xFFA96A33)
private val KeyLight = Color(0xFFEF4444)
private val KeyDark = Color(0xFFB91C1C)

@Composable
private fun Board(game: BlocksState, hint: Pair<Char, Int>?, side: Dp, board: BoardStyle, bars: BarStyle, onMove: (Char, Int) -> Unit) {
    val Frame = board.frame
    val FrameLight = board.frameLight
    val Felt = board.felt
    val density = LocalDensity.current
    val frame = side * 0.06f
    val cell = (side - frame * 2) / BlocksRules.N
    val cellPx = with(density) { cell.toPx() }
    val description = "Block Escape board, ${game.level.pack.label} level ${game.level.number}, ${pluralMoves(game.moves)}. " +
        game.blocks.joinToString(". ") { b -> describe(b) } + if (game.isSolved) ". Solved." else "."
    Box(
        Modifier
            .size(side)
            .testTag("blocks_board")
            .semantics { contentDescription = description }
            .drawBehind {
                val f = frame.toPx()
                drawRoundRect(Brush.verticalGradient(listOf(FrameLight, Frame)), cornerRadius = CornerRadius(f))
                drawRoundRect(Felt, Offset(f, f), Size(size.width - 2 * f, size.height - 2 * f), CornerRadius(f / 3))
                val c = (size.width - 2 * f) / BlocksRules.N
                for (i in 1 until BlocksRules.N) {
                    drawLine(Frame.copy(alpha = 0.18f), Offset(f + i * c, f), Offset(f + i * c, size.height - f), strokeWidth = 1.5f)
                    drawLine(Frame.copy(alpha = 0.18f), Offset(f, f + i * c), Offset(size.width - f, f + i * c), strokeWidth = 1.5f)
                }
                // The exit: a gap in the right side of the frame, with an arrow.
                val y = f + BlocksRules.EXIT_ROW * c
                drawRect(Felt, Offset(size.width - f - 2f, y + 3f), Size(f + 2f, c - 6f))
                val ax = size.width - f * 0.55f
                val ay = y + c / 2
                drawLine(Color(0xFF16A34A), Offset(ax - f * 0.3f, ay - c * 0.18f), Offset(ax + f * 0.2f, ay), strokeWidth = f * 0.22f)
                drawLine(Color(0xFF16A34A), Offset(ax - f * 0.3f, ay + c * 0.18f), Offset(ax + f * 0.2f, ay), strokeWidth = f * 0.22f)
                // Where a hint says to slide the block.
                if (hint != null) {
                    val b = game.blocks.firstOrNull { it.id == hint.first }
                    if (b != null) {
                        val t = b.movedTo(hint.second)
                        val w = if (t.horizontal) c * t.length else c
                        val h = if (t.horizontal) c else c * t.length
                        drawRoundRect(
                            Color(0xFF16A34A), Offset(f + t.col * c + 4f, f + t.row * c + 4f), Size(w - 8f, h - 8f), CornerRadius(c * 0.18f),
                            style = Stroke(width = 4f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))),
                        )
                    }
                }
            },
    ) {
        for (b in game.blocks) key(b.id) {
            BlockPiece(b, game, cellPx, frame, cell, hinted = hint?.first == b.id, bars = bars, onMove = onMove)
        }
    }
}

private fun describe(b: Block): String {
    val name = if (b.id == BlocksRules.KEY) "Red block" else "Block ${b.id}"
    val shape = if (b.horizontal) "lying across" else "standing up"
    return "$name, $shape, ${b.length} long, at row ${b.row + 1}, column ${b.col + 1}"
}

@Composable
private fun BlockPiece(b: Block, game: BlocksState, cellPx: Float, frame: Dp, cell: Dp, hinted: Boolean, bars: BarStyle, onMove: (Char, Int) -> Unit) {
    val reduced = LocalReducedMotion.current
    val scope = rememberCoroutineScope()
    // Where the block is drawn along its axis, in pixels from the first square.
    val anim = remember(b.id) { Animatable(b.position * cellPx) }
    val dragging = remember { booleanArrayOf(false) }
    val solvedExit = game.isSolved && b.id == BlocksRules.KEY
    LaunchedEffect(b.position, cellPx, solvedExit) {
        if (dragging[0]) return@LaunchedEffect
        val target = if (solvedExit) (BlocksRules.N + 1) * cellPx else b.position * cellPx
        if (reduced) anim.snapTo(target) else anim.animateTo(target, tween(if (solvedExit) 700 else 160))
    }
    val blocks by rememberUpdatedState(game.blocks)
    val move by rememberUpdatedState(onMove)
    val canMove = !game.isSolved
    val isKey = b.id == BlocksRules.KEY
    val w = if (b.horizontal) cell * b.length else cell
    val h = if (b.horizontal) cell else cell * b.length
    val density = LocalDensity.current
    Box(
        Modifier
            .offset {
                val f = with(density) { frame.roundToPx() }
                val along = anim.value.roundToInt()
                if (b.horizontal) IntOffset(f + along, f + (b.row * cellPx).roundToInt())
                else IntOffset(f + (b.col * cellPx).roundToInt(), f + along)
            }
            .size(w, h)
            .padding(3.dp)
            .testTag("block_${b.id}")
            .semantics { role = Role.Button }
            .pointerInput(b.id, cellPx, canMove) {
                if (!canMove) return@pointerInput
                var range = 0..0
                var start = 0f
                var total = 0f
                detectDragGestures(
                    onDragStart = {
                        dragging[0] = true
                        val now = blocks.first { it.id == b.id }
                        range = BlocksRules.range(blocks, b.id)
                        start = now.position * cellPx
                        total = 0f
                    },
                    onDragEnd = {
                        val now = blocks.first { it.id == b.id }
                        val target = ((start + total) / cellPx).roundToInt().coerceIn(range)
                        dragging[0] = false
                        if (target != now.position) move(b.id, target)
                        scope.launch { anim.animateTo(target * cellPx, tween(120)) }
                    },
                    onDragCancel = {
                        dragging[0] = false
                        scope.launch { anim.animateTo(blocks.first { it.id == b.id }.position * cellPx, tween(120)) }
                    },
                ) { change, amount ->
                    change.consume()
                    total += if (b.horizontal) amount.x else amount.y
                    val px = (start + total).coerceIn(range.first * cellPx, range.last * cellPx)
                    scope.launch { anim.snapTo(px) }
                }
            }
            .drawBehind {
                val r = CornerRadius(size.minDimension * 0.18f)
                drawRoundRect(Color.Black.copy(alpha = 0.25f), Offset(3f, 5f), size, r)
                val (light, dark) = barColours(bars, b.id)
                drawRoundRect(
                    if (b.horizontal) Brush.verticalGradient(listOf(light, dark)) else Brush.horizontalGradient(listOf(light, dark)),
                    cornerRadius = r,
                )
                // Wood grain along the block (the painted styles are smooth).
                val lines = if (bars == BarStyle.Wood || isKey) 4 else 0
                for (i in 1..lines) {
                    val t = i / (lines + 1f)
                    if (b.horizontal) drawLine(dark.copy(alpha = 0.35f), Offset(size.width * 0.08f, size.height * t), Offset(size.width * 0.92f, size.height * t + (i % 2) * 3f), strokeWidth = 2f)
                    else drawLine(dark.copy(alpha = 0.35f), Offset(size.width * t, size.height * 0.08f), Offset(size.width * t + (i % 2) * 3f, size.height * 0.92f), strokeWidth = 2f)
                }
                drawRoundRect(Color.White.copy(alpha = 0.3f), Offset(4f, 4f), Size(size.width - 8f, size.height - 8f), CornerRadius(r.x * 0.7f), style = Stroke(2.5f))
                if (isKey) {
                    // An arrow pointing to the exit.
                    val cy = size.height / 2
                    val x = size.width * 0.62f
                    drawLine(Color.White, Offset(x - size.height * 0.2f, cy - size.height * 0.18f), Offset(x, cy), strokeWidth = size.height * 0.09f)
                    drawLine(Color.White, Offset(x - size.height * 0.2f, cy + size.height * 0.18f), Offset(x, cy), strokeWidth = size.height * 0.09f)
                }
                if (hinted) drawRoundRect(Color(0xFF22C55E), cornerRadius = r, style = Stroke(6f))
            },
    )
}

/** One of a row of equal-width buttons. The label never wraps: it stays on one line and shrinks to fit. */
@Composable
private fun RowScope.ActionButton(
    label: String,
    icon: ImageVector?,
    onClick: () -> Unit,
    primary: Color? = null,
    enabled: Boolean = true,
    iconAfter: Boolean = false,
    tag: String? = null,
) {
    val modifier = Modifier.weight(1f).heightIn(min = 48.dp).let { if (tag != null) it.testTag(tag) else it }
    val padding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
    // On narrow screens or with large text the words matter more than the icons.
    val config = LocalConfiguration.current
    val showIcon = icon != null && config.screenWidthDp / config.fontScale >= 380
    val content: @Composable RowScope.() -> Unit = {
        if (showIcon && icon != null && !iconAfter) { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)) }
        Text(label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        if (showIcon && icon != null && iconAfter) { Spacer(Modifier.width(6.dp)); Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) }
    }
    if (primary != null) {
        Button(
            onClick = onClick, enabled = enabled, modifier = modifier, contentPadding = padding, shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.buttonColors(containerColor = primary, contentColor = onAccentColor()),
            content = content,
        )
    } else {
        OutlinedButton(onClick = onClick, enabled = enabled, modifier = modifier, contentPadding = padding, shape = RoundedCornerShape(8.dp), content = content)
    }
}

@Composable
private fun PlayButtons(game: BlocksState, accent: Color, onUndo: () -> Unit, onHint: () -> Unit, onLevels: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        ActionButton("Undo", Icons.AutoMirrored.Filled.Undo, onUndo, enabled = game.history.isNotEmpty())
        ActionButton("Hint", Icons.Filled.Lightbulb, onHint, primary = accent, tag = "blocks_hint")
        ActionButton("Levels", Icons.AutoMirrored.Filled.List, onLevels)
    }
}

@Composable
private fun Stars(count: Int, size: Dp) {
    Row {
        repeat(3) { i ->
            Icon(
                Icons.Filled.Star,
                contentDescription = null,
                tint = if (i < count) Color(0xFFF59E0B) else MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.size(size),
            )
        }
    }
}

@Composable
private fun LevelComplete(game: BlocksState, accent: Color, next: BlocksLevel?, onNext: (BlocksLevel) -> Unit, onReplay: () -> Unit, onLevels: () -> Unit) {
    val stars = BlocksRules.stars(game.moves, game.level.minMoves)
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.semantics(mergeDescendants = true) {}) {
        Text("Level complete!", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Stars(stars, 32.dp)
        Text(
            "Solved in ${pluralMoves(game.moves)}" + if (stars == 3) " — the fewest possible!" else ". It can be done in ${game.level.minMoves}.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Spacer(Modifier.size(8.dp))
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ActionButton("Replay", Icons.Filled.Replay, onReplay)
        ActionButton("Levels", Icons.AutoMirrored.Filled.List, onLevels)
        if (next != null) ActionButton("Next", Icons.AutoMirrored.Filled.ArrowForward, { onNext(next) }, primary = accent, iconAfter = true, tag = "blocks_next")
    }
}

@Composable
private fun LevelPicker(pack: BlocksPack, prefs: Map<String, String>, accent: Color, side: Dp, onPack: (BlocksPack) -> Unit, onPlay: (BlocksLevel) -> Unit) {
    Column(Modifier.width(side).fillMaxHeight().verticalScroll(rememberScrollState()).padding(top = 8.dp).testTag("blocks_levels")) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BlocksPack.entries.forEach { p ->
                val levels = BlocksLevels.inPack(p)
                val done = levels.count { BlockEscapeGame.stars(prefs, it) > 0 }
                val packOpen = BlockEscapeGame.packOpen(prefs, p)
                FilterChip(
                    selected = p == pack,
                    onClick = { onPack(p) },
                    label = { Text("${p.label} $done/${levels.size}") },
                    leadingIcon = if (packOpen) null else ({ Icon(Icons.Filled.Lock, contentDescription = "Locked", modifier = Modifier.size(16.dp)) }),
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = accent, selectedLabelColor = onAccentColor()),
                    modifier = Modifier.testTag("blocks_pack_${p.name}"),
                )
            }
        }
        Spacer(Modifier.size(8.dp))
        if (!BlockEscapeGame.packOpen(prefs, pack)) {
            val before = BlocksPack.entries[pack.ordinal - 1]
            val left = BlocksLevels.inPack(before).count { BlockEscapeGame.stars(prefs, it) == 0 }
            Text(
                "Solve all ${before.label} levels to open ${pack.label}. ${if (left == 1) "1 level" else "$left levels"} to go.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp).testTag("blocks_pack_locked"),
            )
        }
        val levels = BlocksLevels.inPack(pack)
        val columns = 4
        val look = currentLook()
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            levels.chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { level ->
                        val open = BlockEscapeGame.unlocked(prefs, level)
                        val stars = BlockEscapeGame.stars(prefs, level)
                        Surface(
                            onClick = { onPlay(level) },
                            enabled = open,
                            shape = RoundedCornerShape(8.dp),
                            color = Color.Transparent,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            border = BorderStroke(1.dp, if (open) accent.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .stylePanel(
                                    look,
                                    RoundedCornerShape(8.dp),
                                    base = if (stars > 0) accent.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceContainer,
                                    accent = accent,
                                )
                                .testTag("blocks_level_${pack.name}_${level.number}")
                                .semantics {
                                    contentDescription = "${pack.label} level ${level.number}" +
                                        if (!open) ", locked" else if (stars > 0) ", $stars stars" else ", not solved yet"
                                },
                        ) {
                            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                if (open) {
                                    Text(level.number.toString(), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                                    Stars(stars, 14.dp)
                                } else {
                                    Icon(Icons.Filled.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.outline)
                                }
                            }
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}
