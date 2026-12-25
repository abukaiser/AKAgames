package com.akagames.app.games.skypatrol

import com.akagames.app.sound.SilenceOnPause
import com.akagames.app.theme.stylePanel
import com.akagames.app.theme.currentLook
import com.akagames.app.theme.Inter
import androidx.compose.foundation.BorderStroke
import com.akagames.app.theme.LocalReducedMotion
import androidx.compose.foundation.border
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.compose.runtime.DisposableEffect
import com.akagames.app.sound.EngineAudio
import com.akagames.app.sound.JetVoice
import kotlin.math.abs
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.akagames.app.GameRegistry
import com.akagames.app.sound.Sfx
import com.akagames.app.theme.LocalDarkTheme
import com.akagames.app.ui.AkaIcons
import com.akagames.app.ui.GameControls
import com.akagames.app.ui.GameHaptics
import com.akagames.app.ui.GamePanelColors
import com.akagames.app.ui.GameScaffold
import com.akagames.app.ui.GameSettingsDialog
import com.akagames.app.ui.GameSound
import com.akagames.app.ui.ImmersiveMode
import com.akagames.app.ui.LocalAppSettings
import com.akagames.app.ui.ResultKind
import com.akagames.app.ui.RoundResult
import com.akagames.app.ui.SettingChoiceRow
import com.akagames.app.ui.SettingLinkRow
import com.akagames.app.ui.SettingSection
import com.akagames.app.ui.SoundSettingRows
import com.akagames.app.ui.StatChip
import com.akagames.app.ui.appContainer
import com.akagames.app.ui.gameViewModel
import com.akagames.app.ui.onAccentColor
import com.akagames.app.ui.rememberBest
import com.akagames.app.ui.rememberGameHaptics
import com.akagames.app.ui.rememberGamePrefs
import com.akagames.app.ui.rememberGameSound
import kotlinx.coroutines.launch

object SkyPatrolGame {
    const val ID = "skypatrol"

    val rules = listOf(
        "Press Start, then drag anywhere on the sky to fly. Your plane fires by itself.",
        "Shoot down each wave of enemy jets. Interceptors are fast, fighters weave and shoot, bombers are tough and fire spreads.",
        "The ground fires too. Tanks turn their guns on you and fire heavy shells, from level 2 flak guns fire shells that burst into a ring of fragments near you, and from level 3 missile launchers fire homing missiles. Patrol boats fire from the sea. Shoot them for points; they sometimes leave a bomb or a gun power-up.",
        "Tap BOMB for an air strike: it wipes every bullet and missile out of the sky, shoots down every enemy in sight, destroys everything on the ground and takes a tenth off the boss. You start with three bombs and can carry five; catch the orange bomb token for another, and losing a life tops you up to two.",
        "Catch the falling W for stronger guns (up to four levels), M for homing missiles (up to three levels), the blue token for wingmen, and + to repair a life.",
        "The blue token brings two wingmen who fly and fire beside you. Bullets and missiles wear them down, and they're shot down at once if you crash into a bomber or boss. Catch another blue token to repair them and double their guns, or to bring them back.",
        "Bombers and bosses fire homing missiles too. Dodge them, or shoot them down for 5 points.",
        "Getting hit or ramming a plane costs a life, a gun level and a missile level; then you're shielded for a moment. Three lives in all.",
        "Each level has four waves and then a boss: a stealth bomber, a flying gunship, a destroyer or a tilt-rotor, with a health bar, that changes its attack as it is damaged. Shoot it down for a big bonus and a new level with new country below. The ground is made up as you fly, so every round is different.",
        "Level 1 is gentle; every level after it is harder up to level 8. From level 5 scouts shoot back, and from level 7 bombers chase you and fire wider spreads. Every boss is tougher than the last. Pause any time; leaving the app pauses too.",
        "Tap the gear for settings: difficulty (each keeps its own best), your plane, touch or tilt controls, full screen, sound and vibration.",
    )

    /** Normal keeps the original key, so bests from before difficulty levels still count. */
    fun recordId(difficulty: SkyDifficulty) = if (difficulty == SkyDifficulty.Normal) ID else "${ID}_${difficulty.name.lowercase()}"

    /** "Best: Easy 900 · Normal 1,200" once an Easy or Hard best exists; otherwise the plain best line. */
    fun bestSummary(bests: Map<String, Int>): String? {
        if (SkyDifficulty.entries.none { it != SkyDifficulty.Normal && bests[recordId(it)] != null }) return null
        val parts = SkyDifficulty.entries.mapNotNull { d -> bests[recordId(d)]?.let { "${d.label} $it" } }
        return "Best: " + parts.joinToString(" · ")
    }

    @Composable
    fun Screen(onExit: () -> Unit) {
        val vm = gameViewModel { SkyViewModel(it.records, it.random) }
        // Changes every frame: only the sky and the sounds may read it.
        val live = vm.state.collectAsStateWithLifecycle()
        val game by remember(live) { derivedStateOf { live.value.game.steady() } }
        val newBest by remember(live) { derivedStateOf { live.value.newBest } }
        val definition = GameRegistry.find(ID)!!
        val accent = definition.accent.resolve(LocalDarkTheme.current)
        val best by rememberBest(recordId(game.difficulty))
        val bestShown = maxOf(best ?: 0, if (game.isOver) game.score else 0)

        val prefs by rememberGamePrefs(ID)
        val settings = SkySettings.from(prefs ?: emptyMap())
        val container = appContainer()
        val scope = rememberCoroutineScope()
        fun save(key: String, value: String) {
            scope.launch { container.gamePrefs.set(ID, key, value) }
        }
        val sound = rememberGameSound(settings.sound.on, settings.sound.volume)
        val haptics = rememberGameHaptics()
        var showSettings by rememberSaveable { mutableStateOf(false) }
        val full = settings.fullScreen

        // The field is taller in full screen; it's set up once the settings have loaded.
        var fullHeight by remember { mutableFloatStateOf(SkyRules.HEIGHT) }
        LaunchedEffect(prefs != null, settings.difficulty, full, fullHeight) {
            if (prefs != null) vm.configure(settings.difficulty, if (full) fullHeight else SkyRules.HEIGHT)
        }

        // Action stops whenever the app leaves the foreground and stays paused on return.
        LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { vm.pause() }
        ImmersiveMode(full)
        // Tilt steering runs only while the round is running and the settings are closed.
        val tiltAvailable = rememberHasTiltSensor()
        val tilt = settings.controls == SkyControls.Tilt && tiltAvailable
        TiltSteering(active = tilt && game.status == SkyStatus.Running && !showSettings, speed = settings.tiltSpeed, onMove = vm::moveBy)
        SkySoundEffects(live, sound, haptics)
        JetEngineSound(live, sound)

        val primary = { if (game.status == SkyStatus.Running) vm.pause() else vm.start() }
        val openSettings = {
            vm.pause()
            showSettings = true
        }
        // The popup lives outside the header, which full screen swaps for the one-line bar, so
        // switching full screen on or off doesn't close and reopen it.
        var controlsRef by remember { mutableStateOf<GameControls?>(null) }
        val settingsDialog: @Composable (GameControls) -> Unit = { controls ->
            if (showSettings) {
                SkySettingsDialog(
                    settings = settings,
                    accent = accent,
                    tiltAvailable = tiltAvailable,
                    roundActive = game.status == SkyStatus.Running || game.status == SkyStatus.Paused,
                    haptics = LocalAppSettings.current.haptics,
                    onSave = ::save,
                    onHaptics = { on -> scope.launch { container.settings.setHaptics(on) } },
                    onPreview = { volume -> sound.preview(Sfx.PowerUp, volume) },
                    onHelp = { showSettings = false; controls.showHelp() },
                    onNewGame = { showSettings = false; controls.requestRestart() },
                    onDismiss = { showSettings = false },
                )
            }
        }

        GameScaffold(
            title = definition.title,
            accent = accent,
            howToPlay = rules,
            roundActive = game.status == SkyStatus.Running || game.status == SkyStatus.Paused,
            result = if (game.isOver) {
                RoundResult(
                    ResultKind.Loss,
                    if (newBest) "Shot down — new best!" else "Shot down",
                    "You scored ${game.score} and reached level ${game.level}, ${if (game.bossFight) "the boss" else "wave ${game.waveInLevel}"}, on ${game.difficulty.label}.",
                )
            } else null,
            onRestart = vm::restart,
            onExit = onExit,
            onInterrupt = vm::pause,
            fullBleed = full,
            hint = when (game.status) {
                SkyStatus.Ready -> if (tilt) "Hold the phone comfortably, press Start, then tilt to fly. Your plane fires by itself." else "Drag on the sky to fly. Your plane fires by itself."
                SkyStatus.Paused -> "Paused — press Resume when you're ready."
                else -> null
            },
            stats = {
                StatChip("Score", game.score.toString(), accent)
                StatChip("Level", levelLabel(game), accent)
                StatChip("Lives", "♥".repeat(game.lives).ifEmpty { "0" }, Color(0xFFF43F5E))
                StatChip("Best", bestShown.toString(), MaterialTheme.colorScheme.secondary)
            },
            actions = { controls ->
                IconButton(onClick = openSettings) { Icon(Icons.Filled.Settings, contentDescription = "Game settings") }
                SideEffect { controlsRef = controls }
            },
            topBar = if (full) {
                { controls ->
                    SkyHud(game, bestShown, accent, controls.requestLeave, primary, openSettings)
                    SideEffect { controlsRef = controls }
                }
            } else null,
            controls = { if (!full) Controls(game.status, accent, vm::start, vm::pause) },
        ) { _ ->
            Sky(
                live = live,
                game = game,
                accent = accent,
                plane = settings.plane,
                fullScreen = full,
                onMove = vm::moveBy,
                onFieldHeight = { fullHeight = it },
                onPrimary = primary,
                onBomb = vm::bomb,
            )
        }
        controlsRef?.let { settingsDialog(it) }
    }
}

/** "2-3" for level 2, wave 3; "2-★" while fighting the level's boss. */
internal fun levelLabel(game: SkyState) = "${game.level}-" + if (game.bossFight) "★" else game.waveInLevel.toString()

/** The sounds for what happened between two frames. A new round (the totals went down) is silent. */
internal fun skySounds(before: SkyState, after: SkyState): List<Sfx> = buildList {
    if (after.volleys < before.volleys || after.time < before.time) return@buildList
    if (before.status == SkyStatus.Ready && after.status == SkyStatus.Running) add(Sfx.Wave)
    if (after.volleys > before.volleys) add(Sfx.Shoot)
    if (after.bombsUsed > before.bombsUsed) add(Sfx.Bomb)
    else if (after.bossKills > before.bossKills) add(Sfx.BossDown)
    else if (after.kills > before.kills || after.groundKills > before.groundKills) add(Sfx.Explode)
    else if (after.hits > before.hits) add(Sfx.EnemyHit)
    if (after.bossWarning > 0f && before.bossWarning == 0f) add(Sfx.BossAlarm)
    if (after.pickups > before.pickups) add(Sfx.PowerUp)
    if (after.missileLaunches > before.missileLaunches || after.enemyMissileLaunches > before.enemyMissileLaunches) add(Sfx.Missile)
    if (after.shellsFired > before.shellsFired) add(Sfx.TankShell)
    if (after.flakBursts > before.flakBursts) add(Sfx.FlakBurst)
    if (after.playerHits > before.playerHits) add(Sfx.PlayerHit)
    if (after.level > before.level) add(Sfx.LevelUp) else if (after.wave > before.wave) add(Sfx.Wave)
    if (after.isOver && !before.isOver) add(Sfx.GameOver)
}

@Composable
private fun SkySoundEffects(live: State<SkyUiState>, sound: GameSound, haptics: GameHaptics) {
    val game = live.value.game
    val last = remember { arrayOfNulls<SkyState>(1) }
    SideEffect {
        val before = last[0]
        last[0] = game
        if (before != null && before !== game) {
            skySounds(before, game).forEach(sound::play)
            if (game.playerHits > before.playerHits && game.volleys >= before.volleys) haptics.tick()
        }
    }
}

/**
 * The jet's engine, heard live while the round runs and the app is in front: it opens up as you
 * throw the plane about and when the afterburner is lit for a bomb run.
 */
@Composable
private fun JetEngineSound(live: State<SkyUiState>, sound: GameSound) {
    val game = live.value.game
    val voice = remember { JetVoice(EngineAudio.RATE) }
    val engine = remember(sound.on) { if (sound.on) EngineAudio.start(voice) else null }
    DisposableEffect(engine) { onDispose { engine?.release() } }
    SilenceOnPause { engine?.active = false }
    val shown = LocalLifecycleOwner.current.lifecycle.currentStateAsState().value.isAtLeast(Lifecycle.State.RESUMED)
    val running = game.status == SkyStatus.Running && shown
    SideEffect {
        if (engine == null) return@SideEffect
        engine.active = running
        voice.thrust = (0.55f + abs(game.bank) * 0.35f + if (game.bombAge < SkyRules.BOMB_SECONDS) 0.3f else 0f).coerceAtMost(1f)
        voice.gain = sound.level * 0.42f
    }
}

/** Full screen: one line at the top with Back, the score boxes, Pause/Start and the settings gear. */
@Composable
private fun SkyHud(game: SkyState, best: Int, accent: Color, onBack: () -> Unit, onPrimary: () -> Unit, onSettings: () -> Unit) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.3f))) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 4.dp).testTag("sky_hud"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(44.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to games")
            }
            HudBox("Score", game.score.toString(), accent, Modifier.weight(1.25f))
            HudBox("Level", levelLabel(game), accent, Modifier.weight(0.9f))
            HudBox("Lives", "♥".repeat(game.lives).ifEmpty { "0" }, Color(0xFFF43F5E), Modifier.weight(1f))
            HudBox("Best", best.toString(), MaterialTheme.colorScheme.secondary, Modifier.weight(1.15f))
            val running = game.status == SkyStatus.Running
            IconButton(onClick = onPrimary, enabled = !game.isOver, modifier = Modifier.size(44.dp)) {
                Icon(if (running) AkaIcons.Pause else Icons.Filled.PlayArrow, contentDescription = if (running) "Pause" else "Start")
            }
            IconButton(onClick = onSettings, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Filled.Settings, contentDescription = "Game settings")
            }
        }
    }
}

@Composable
private fun HudBox(label: String, value: String, color: Color, modifier: Modifier) {
    Column(
        modifier
            .stylePanel(currentLook(), RoundedCornerShape(8.dp), accent = color)
            .clip(RoundedCornerShape(8.dp))
            .padding(horizontal = 2.dp, vertical = 3.dp)
            .semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label.uppercase(), fontSize = 9.sp, lineHeight = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        BasicText(
            value,
            style = TextStyle(fontFamily = Inter, color = color, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 17.sp),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun SkySettingsDialog(
    settings: SkySettings,
    accent: Color,
    roundActive: Boolean,
    haptics: Boolean,
    tiltAvailable: Boolean,
    onSave: (String, String) -> Unit,
    onHaptics: (Boolean) -> Unit,
    onPreview: (Float) -> Unit,
    onHelp: () -> Unit,
    onNewGame: () -> Unit,
    onDismiss: () -> Unit,
) {
    // The slider moves freely and is saved when released.
    var volume by remember { mutableFloatStateOf(settings.sound.volume) }
    GameSettingsDialog(onDismiss = onDismiss) {
        SettingChoiceRow(
            "Difficulty",
            SkyDifficulty.entries.map { it.label },
            settings.difficulty.ordinal,
            { onSave(SkySettings.DIFFICULTY, SkyDifficulty.entries[it].name) },
            note = if (roundActive) "Applies from your next game" else "Each difficulty keeps its own best",
        )
        PlaneChoice(settings.plane, accent) { onSave(SkySettings.PLANE, it.name) }
        SettingChoiceRow(
            "Controls",
            SkyControls.entries.map { it.label },
            settings.controls.ordinal,
            { onSave(SkySettings.CONTROLS, SkyControls.entries[it].name) },
            note = when {
                !tiltAvailable -> "This phone has no motion sensor, so tilt can't be used"
                settings.controls == SkyControls.Tilt -> "Tilt the phone to fly. The way you hold it when you press Start counts as level. Dragging still works."
                else -> "Drag on the sky to fly, or switch to TILT to fly by tilting the phone"
            },
        )
        if (settings.controls == SkyControls.Tilt && tiltAvailable) {
            SettingChoiceRow(
                "Tilt speed",
                TiltSpeed.entries.map { it.label },
                settings.tiltSpeed.ordinal,
                { onSave(SkySettings.TILT_SPEED, TiltSpeed.entries[it].name) },
            )
        }
        SettingChoiceRow(
            "Full screen",
            listOf("ON", "OFF"),
            if (settings.fullScreen) 0 else 1,
            { onSave(SkySettings.FULL_SCREEN, if (it == 0) "on" else "off") },
            note = "Scores and buttons in one line at the top",
        )
        SoundSettingRows(
            sound = settings.sound.copy(volume = volume),
            onSound = { onSave("sound", if (it) "on" else "off") },
            onVolume = { volume = it },
            onPreview = { onSave("volume", volume.toString()); onPreview(volume) },
            haptics = haptics,
            onHaptics = onHaptics,
        )
        SettingSection("How to play")
        SettingLinkRow("Rules", onHelp)
        SettingLinkRow("New game", onNewGame)
    }
}

/** The three planes side by side, drawn as they look in the game. */
@Composable
private fun PlaneChoice(selected: SkyPlane, accent: Color, onSelect: (SkyPlane) -> Unit) {
    val sprites = rememberSkySprites()
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text("Plane", fontSize = 18.sp, color = Color.White.copy(alpha = 0.92f))
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SkyPlane.entries.forEach { plane ->
                val on = plane == selected
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFF1E3A6E),
                    border = BorderStroke(if (on) 3.dp else 1.dp, if (on) GamePanelColors.Gold else Color.White.copy(alpha = 0.2f)),
                    modifier = Modifier
                        .weight(1f)
                        .selectable(selected = on, role = Role.RadioButton) { onSelect(plane) }
                        .testTag("sky_plane_${plane.name}"),
                ) {
                    Column(Modifier.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Canvas(Modifier.size(56.dp)) {
                            val k = size.height / 21f
                            drawPlayerJet(sprites, plane, Vec(size.width / k / 2f, 10f), k, 0f, 0.3f, shadow = false)
                        }
                        Text(plane.label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (on) GamePanelColors.Gold else Color.White.copy(alpha = 0.8f))
                    }
                }
            }
        }
    }
}

@Composable
internal fun Sky(
    live: State<SkyUiState>,
    /** The [SkyState.steady] part of it. */
    game: SkyState,
    accent: Color,
    plane: SkyPlane,
    fullScreen: Boolean,
    onMove: (Float, Float) -> Unit,
    onFieldHeight: (Float) -> Unit,
    onPrimary: () -> Unit,
    onBomb: () -> Unit = {},
) {
    val scene = SkyScene.forLevel(game.level)
    val sprites = rememberSkySprites()
    val scope = rememberCoroutineScope()
    val terrain = remember { TerrainCache(ahead = scope) }
    val reduceMotion = LocalReducedMotion.current
    // A new level opens with a bright flash as the scenery changes.
    val flash = remember { Animatable(0f) }
    LaunchedEffect(game.level) {
        if (game.level > 1 && !reduceMotion) {
            flash.snapTo(0.85f)
            flash.animateTo(0f, tween(900))
        } else {
            flash.snapTo(0f)
        }
    }
    val boss = game.boss
    val measurer = rememberTextMeasurer()
    val sizing = if (fullScreen) {
        Modifier.fillMaxSize()
    } else {
        // As tall as the space allows, unless that would be wider than the screen.
        Modifier.aspectRatio(SkyRules.WIDTH / game.height, matchHeightConstraintsFirst = true)
    }
    BoxWithConstraints(
        sizing
            .clip(if (fullScreen) RoundedCornerShape(0.dp) else MaterialTheme.shapes.medium)
            .testTag("sky_board")
            .semantics { contentDescription = describe(live.value.game) }
            .pointerInput(onMove, game.height) {
                detectDragGestures { change, amount ->
                    change.consume()
                    val k = minOf(size.width / SkyRules.WIDTH, size.height / game.height)
                    onMove(amount.x / k, amount.y / k)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (fullScreen) {
            // Fill the screen: the field is as tall as the screen's shape allows.
            val wanted = (SkyRules.WIDTH * maxHeight.value / maxWidth.value).coerceIn(SkyRules.HEIGHT, SkyRules.MAX_HEIGHT)
            val rounded = kotlin.math.floor(wanted)
            LaunchedEffect(rounded) { onFieldHeight(rounded) }
        }
        Canvas(Modifier.fillMaxSize()) {
            val k = minOf(size.width / SkyRules.WIDTH, size.height / game.height)
            val ox = (size.width - SkyRules.WIDTH * k) / 2
            val oy = (size.height - game.height * k) / 2
            // Read here, while drawing: a new frame draws the sky again and nothing else.
            val game = live.value.drawn()
            drawRect(SkyTerrain.base(scene))
            translate(ox, oy) {
                // The ground, made up as you fly, scrolls down to give a sense of flying forward;
                // the vehicles on it, then clouds below you, then everything in the air.
                drawTerrain(scene, game.terrainSeed, game.time, game.height, k, terrain)
                game.ground.forEach { u -> drawGroundUnit(sprites, u, k, game.time) }
                drawClouds(scene, game.terrainSeed, game.time, game.height, k)
                game.flak.forEach { f -> drawFlakShell(f, k) }
                game.powerUps.forEach { p -> drawPowerUp(p, k, game.time) }
                game.boss?.let { boss -> drawBossSprite(sprites, boss, k, game.time) }
                game.enemies.forEach { e -> drawEnemyJet(sprites, e, k, game.time) }
                game.missiles.forEach { m -> drawMissile(m, k, enemy = false) }
                game.shots.forEach { s -> drawPlayerShot(s, k) }
                if (!game.isOver && game.wingmenFlying) {
                    // They fly in from below when the token brings them, and blink when badly worn.
                    val back = game.wingArrive / SkyRules.WINGMEN_FLY_IN * (game.height - game.player.y + 20f)
                    val worn = game.wingmen <= 4 && (game.time * 6f).toInt() % 2 == 0
                    SkyRules.wingmenAt(game.player).forEach {
                        drawWingmanJet(sprites, plane, Vec(it.x, it.y + back), k, game.bank, game.time, boosted = game.wingBoost > 0f && (game.wingBoost > 3f || (game.time * 8f).toInt() % 2 == 0), alpha = if (worn) 0.45f else 1f)
                    }
                }
                val blink = game.shielded > 0f && ((game.time * 10).toInt() % 2 == 0)
                if (!game.isOver) drawPlayerJet(sprites, plane, game.player, k, game.bank, game.time, alpha = if (blink) 0.4f else 1f)
                if (game.shielded > 0f && !game.isOver) {
                    drawCircle(Color.White.copy(alpha = 0.5f), radius = 9f * k, center = Offset(game.player.x * k, game.player.y * k), style = Stroke(1.2f * k))
                }
                game.enemyMissiles.forEach { m -> drawMissile(m, k, enemy = true) }
                game.enemyShots.forEach { s -> if (s.heavy) drawHeavyShot(s, k) else drawEnemyShot(s, k) }
                game.explosions.forEach { x -> drawExplosion(x, k) }
                drawBombBlast(sprites, game.bombAge, game.player, game.height, k, game.time)
                game.popups.forEach { p -> drawPopup(p, k, measurer) }
            }
            if (flash.value > 0f) drawRect(Color.White.copy(alpha = flash.value))
        }
        if (boss != null && game.status != SkyStatus.Ready) BossBar(boss, Modifier.align(Alignment.TopCenter))
        if (game.status == SkyStatus.Running) BombButton(game.bombs, ready = game.bombAge >= SkyRules.BOMB_COOLDOWN, onBomb = onBomb, modifier = Modifier.align(Alignment.BottomEnd))
        val warning = game.status == SkyStatus.Running && game.bannerKind == SkyBanner.Boss && game.bossWarning > 0f
        val (overlay, subtitle) = when {
            game.status == SkyStatus.Ready -> "Ready?" to "Level ${game.level} · ${scene.title}"
            game.status == SkyStatus.Paused -> "Paused" to "Level ${game.level} · ${scene.title}"
            warning -> "WARNING" to "Boss ahead: ${bossName(game.level)}"
            game.status == SkyStatus.Running && game.banner > 0f && game.bannerKind == SkyBanner.Level -> "Level ${game.level}" to scene.title
            game.status == SkyStatus.Running && game.banner > 0f && game.bannerKind == SkyBanner.Wave ->
                "Wave ${game.waveInLevel}" to "Level ${game.level} · ${game.waveInLevel} of ${SkyRules.WAVES_PER_LEVEL}"
            else -> null to null
        }
        if (overlay != null) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = if (warning) Color(0xE6991B1B) else Color.Transparent,
                contentColor = if (warning) Color.White else MaterialTheme.colorScheme.onSurface,
                border = if (warning) BorderStroke(2.dp, Color(0xFFFCA5A5)) else null,
                modifier = Modifier
                    .align(Alignment.Center)
                    .then(
                        if (warning) Modifier
                        else Modifier.stylePanel(
                            currentLook(),
                            MaterialTheme.shapes.medium,
                            base = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.9f),
                            accent = accent,
                            solid = true,
                        ),
                    )
                    .testTag("sky_banner"),
            ) {
                Column(Modifier.padding(horizontal = 24.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(overlay, style = MaterialTheme.typography.headlineSmall, fontWeight = if (warning) FontWeight.ExtraBold else null)
                    if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                    // In full screen there is no button row under the sky, so Start and Resume live here.
                    if (fullScreen && game.status != SkyStatus.Running) {
                        Button(
                            onClick = onPrimary,
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccentColor()),
                            modifier = Modifier.padding(top = 10.dp).heightIn(min = 48.dp).widthIn(min = 140.dp).testTag("sky_primary"),
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            Spacer(Modifier.size(8.dp))
                            Text(if (game.status == SkyStatus.Ready) "Start" else "Resume")
                        }
                    }
                }
            }
        }
    }
}

/** The sky in words, for a screen reader. */
private fun describe(game: SkyState): String {
    val boss = game.boss
    return "Sky Patrol. Score ${game.score}, level ${game.level}, ${game.scene.title}, " +
        (if (game.bossFight) "boss fight" else "wave ${game.waveInLevel} of ${SkyRules.WAVES_PER_LEVEL}") +
        ", ${game.lives} lives, gun level ${game.weapon}, missiles ${game.missileLevel}, ${if (game.wingmenFlying) "wingmen ${game.wingmen} of ${SkyRules.WINGMEN_STRENGTH}, " else ""}${game.enemies.size} enemy planes, ${game.ground.count { it.alive }} on the ground, ${game.bombs} bombs." +
        (if (boss != null) " Boss health ${boss.hp * 100 / boss.maxHp}%." else "") + when (game.status) {
            SkyStatus.Ready -> " Press Start to begin."
            SkyStatus.Paused -> " Paused."
            else -> ""
        }
}

/** The boss's name and health along the top of the sky. */
@Composable
private fun BossBar(boss: Boss, modifier: Modifier) {
    val fraction = boss.hp.toFloat() / boss.maxHp
    Column(
        modifier.padding(top = 8.dp, start = 16.dp, end = 16.dp).fillMaxWidth().testTag("sky_boss_bar"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            bossName(boss.level).uppercase(),
            color = Color.White,
            fontSize = 11.sp,
            lineHeight = 13.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp,
            maxLines = 1,
            modifier = Modifier.background(Color.Black.copy(alpha = 0.35f), RoundedCornerShape(8.dp)).padding(horizontal = 6.dp),
        )
        Box(
            Modifier
                .padding(top = 3.dp)
                .fillMaxWidth()
                .heightIn(min = 8.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.Black.copy(alpha = 0.45f))
                .border(1.dp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(8.dp)),
        ) {
            val color = when (boss.phase) { 1 -> Color(0xFF4ADE80); 2 -> Color(0xFFFBBF24); else -> Color(0xFFEF4444) }
            Box(Modifier.fillMaxWidth(fraction).heightIn(min = 8.dp).background(color))
        }
    }
}

/** The special bomb's button, with a pip for each bomb left. */
@Composable
private fun BombButton(bombs: Int, ready: Boolean, onBomb: () -> Unit, modifier: Modifier) {
    val enabled = bombs > 0 && ready
    Box(
        modifier
            .padding(12.dp)
            .size(64.dp)
            .clip(CircleShape)
            .background(if (enabled) Color(0xCCB91C1C) else Color(0x66111827))
            .border(2.dp, Color.White.copy(alpha = if (enabled) 0.85f else 0.4f), CircleShape)
            .clickable(enabled = enabled, onClickLabel = "Drop a bomb", onClick = onBomb)
            .semantics { contentDescription = "Bomb, $bombs left" }
            .testTag("sky_bomb"),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("BOMB", color = Color.White, fontSize = 12.sp, lineHeight = 13.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
            Row(Modifier.padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                repeat(SkyRules.MAX_BOMBS) { i ->
                    Box(Modifier.size(6.dp).clip(CircleShape).background(if (i < bombs) Color(0xFFFDE047) else Color.White.copy(alpha = 0.25f)))
                }
            }
        }
    }
}

@Composable
private fun Controls(status: SkyStatus, accent: Color, onStart: () -> Unit, onPause: () -> Unit) {
    val running = status == SkyStatus.Running
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Button(
            onClick = if (running) onPause else onStart,
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccentColor()),
            modifier = Modifier.heightIn(min = 48.dp).widthIn(min = 160.dp).testTag("sky_primary"),
        ) {
            Icon(if (running) AkaIcons.Pause else Icons.Filled.PlayArrow, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text(
                when (status) {
                    SkyStatus.Ready -> "Start"
                    SkyStatus.Running -> "Pause"
                    else -> "Resume"
                },
            )
        }
    }
}
