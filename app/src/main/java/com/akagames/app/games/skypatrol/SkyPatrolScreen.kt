package com.akagames.app.games.skypatrol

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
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
        "Shoot down each wave of enemy planes. Scouts are fast, fighters weave and shoot, bombers are tough and fire spreads.",
        "Catch the falling W for stronger guns (up to four levels) and + to repair a life.",
        "Getting hit or ramming a plane costs a life and a gun level, then you're shielded for a moment. Three lives in all.",
        "Each level has four waves and then a boss: a big plane with a health bar that changes its attack as it is damaged. Shoot it down for a big bonus and a new level with new scenery.",
        "Waves get bigger and faster, and every boss is tougher than the last. Pause any time; leaving the app pauses too.",
        "Tap the gear for settings: difficulty (each keeps its own best), your plane, full screen, sound and vibration.",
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
        val ui by vm.state.collectAsStateWithLifecycle()
        val definition = GameRegistry.find(ID)!!
        val accent = definition.accent.resolve(LocalDarkTheme.current)
        val game = ui.game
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
        SkySoundEffects(game, sound, haptics)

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
                    if (ui.newBest) "Shot down — new best!" else "Shot down",
                    "You scored ${game.score} and reached level ${game.level}, ${if (game.bossFight) "the boss" else "wave ${game.waveInLevel}"}, on ${game.difficulty.label}.",
                )
            } else null,
            onRestart = vm::restart,
            onExit = onExit,
            onInterrupt = vm::pause,
            fullBleed = full,
            hint = when (game.status) {
                SkyStatus.Ready -> "Drag on the sky to fly. Your plane fires by itself."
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
                game = game,
                accent = accent,
                plane = settings.plane,
                fullScreen = full,
                onMove = vm::moveBy,
                onFieldHeight = { fullHeight = it },
                onPrimary = primary,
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
    if (after.bossKills > before.bossKills) add(Sfx.BossDown)
    else if (after.kills > before.kills) add(Sfx.Explode)
    else if (after.hits > before.hits) add(Sfx.EnemyHit)
    if (after.bossWarning > 0f && before.bossWarning == 0f) add(Sfx.BossAlarm)
    if (after.pickups > before.pickups) add(Sfx.PowerUp)
    if (after.playerHits > before.playerHits) add(Sfx.PlayerHit)
    if (after.level > before.level) add(Sfx.LevelUp) else if (after.wave > before.wave) add(Sfx.Wave)
    if (after.isOver && !before.isOver) add(Sfx.GameOver)
}

@Composable
private fun SkySoundEffects(game: SkyState, sound: GameSound, haptics: GameHaptics) {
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
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 2.dp, vertical = 3.dp)
            .semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label.uppercase(), fontSize = 9.sp, lineHeight = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        BasicText(
            value,
            style = TextStyle(color = color, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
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
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text("Plane", fontSize = 18.sp, color = Color.White.copy(alpha = 0.92f))
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SkyPlane.entries.forEach { plane ->
                val on = plane == selected
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF1E3A6E),
                    border = BorderStroke(if (on) 3.dp else 1.dp, if (on) GamePanelColors.Gold else Color.White.copy(alpha = 0.2f)),
                    modifier = Modifier
                        .weight(1f)
                        .selectable(selected = on, role = Role.RadioButton) { onSelect(plane) }
                        .testTag("sky_plane_${plane.name}"),
                ) {
                    Column(Modifier.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Canvas(Modifier.size(48.dp)) {
                            val k = size.width / 16f
                            drawPlane(plane, Vec(8f, 8f), k, accent, 1f)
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
    game: SkyState,
    accent: Color,
    plane: SkyPlane,
    fullScreen: Boolean,
    onMove: (Float, Float) -> Unit,
    onFieldHeight: (Float) -> Unit,
    onPrimary: () -> Unit,
) {
    val dark = LocalDarkTheme.current
    val scene = SkyScene.forLevel(game.level)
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
    val description = "Sky Patrol. Score ${game.score}, level ${game.level}, ${scene.title}, " +
        (if (game.bossFight) "boss fight" else "wave ${game.waveInLevel} of ${SkyRules.WAVES_PER_LEVEL}") +
        ", ${game.lives} lives, gun level ${game.weapon}, ${game.enemies.size} enemy planes." +
        (if (boss != null) " Boss health ${boss.hp * 100 / boss.maxHp}%." else "") + when (game.status) {
            SkyStatus.Ready -> " Press Start to begin."
            SkyStatus.Paused -> " Paused."
            else -> ""
        }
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
            .semantics { contentDescription = description }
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
            drawRect(sceneEdge(scene, dark))
            translate(ox, oy) {
                // The level's scenery scrolls down to give a sense of flying forward.
                drawScenery(scene, game.time, game.height, k, dark)
                game.powerUps.forEach { p -> drawPowerUp(p, k) }
                game.shots.forEach { s ->
                    drawRoundRect(
                        Color(0xFFFDE047),
                        topLeft = Offset((s.pos.x - 0.6f) * k, (s.pos.y - 2f) * k),
                        size = Size(1.2f * k, 4f * k),
                        cornerRadius = CornerRadius(0.6f * k),
                    )
                }
                game.enemies.forEach { e -> drawEnemy(e, k) }
                if (boss != null) drawBoss(boss, k, game.time)
                game.enemyShots.forEach { s ->
                    drawCircle(Color(0xFFFF6B9A), radius = 1.3f * k, center = Offset(s.pos.x * k, s.pos.y * k))
                    drawCircle(Color.White, radius = 0.6f * k, center = Offset(s.pos.x * k, s.pos.y * k))
                }
                val blink = game.shielded > 0f && ((game.time * 10).toInt() % 2 == 0)
                if (!game.isOver) drawPlane(plane, game.player, k, accent, alpha = if (blink) 0.4f else 1f)
                if (game.shielded > 0f && !game.isOver) {
                    drawCircle(Color.White.copy(alpha = 0.5f), radius = 7f * k, center = Offset(game.player.x * k, game.player.y * k), style = Stroke(1.2f * k))
                }
                game.explosions.forEach { x ->
                    val t = x.age / 0.5f
                    drawCircle(Color(0xFFFBBF24).copy(alpha = (1f - t) * 0.9f), radius = x.size * (0.4f + t) * k, center = Offset(x.pos.x * k, x.pos.y * k))
                    drawCircle(Color(0xFFF97316).copy(alpha = (1f - t)), radius = x.size * (0.2f + t * 0.6f) * k, center = Offset(x.pos.x * k, x.pos.y * k))
                }
            }
            if (flash.value > 0f) drawRect(Color.White.copy(alpha = flash.value))
        }
        if (boss != null && game.status != SkyStatus.Ready) BossBar(boss, Modifier.align(Alignment.TopCenter))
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
                color = if (warning) Color(0xE6991B1B) else MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.9f),
                contentColor = if (warning) Color.White else MaterialTheme.colorScheme.onSurface,
                border = if (warning) BorderStroke(2.dp, Color(0xFFFCA5A5)) else null,
                modifier = Modifier.align(Alignment.Center).testTag("sky_banner"),
            ) {
                Column(Modifier.padding(horizontal = 24.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(overlay, style = MaterialTheme.typography.headlineSmall, fontWeight = if (warning) FontWeight.Black else null)
                    if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                    // In full screen there is no button row under the sky, so Start and Resume live here.
                    if (fullScreen && game.status != SkyStatus.Running) {
                        Button(
                            onClick = onPrimary,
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

/** The player's plane, pointing up. */
private fun DrawScope.drawPlane(plane: SkyPlane, p: Vec, k: Float, accent: Color, alpha: Float) {
    translate(p.x * k, p.y * k) {
        when (plane) {
            SkyPlane.Falcon -> {
                // A swept-wing jet in the game's accent colour.
                val body = Path().apply {
                    moveTo(0f, -6.5f * k)
                    lineTo(1.4f * k, -3f * k)
                    lineTo(6.5f * k, 1.8f * k)
                    lineTo(6.5f * k, 3f * k)
                    lineTo(1.5f * k, 1.6f * k)
                    lineTo(1.2f * k, 4f * k)
                    lineTo(3.2f * k, 5.6f * k)
                    lineTo(3.2f * k, 6.4f * k)
                    lineTo(0f, 5.6f * k)
                    lineTo(-3.2f * k, 6.4f * k)
                    lineTo(-3.2f * k, 5.6f * k)
                    lineTo(-1.2f * k, 4f * k)
                    lineTo(-1.5f * k, 1.6f * k)
                    lineTo(-6.5f * k, 3f * k)
                    lineTo(-6.5f * k, 1.8f * k)
                    lineTo(-1.4f * k, -3f * k)
                    close()
                }
                drawPath(body, accent, alpha = alpha)
                drawPath(body, Color.White, alpha = alpha * 0.6f, style = Stroke(0.35f * k))
                drawOval(Color.White, Offset(-0.8f * k, -3.6f * k), Size(1.6f * k, 3f * k), alpha = alpha * 0.9f)
                drawCircle(Color(0xFFFDBA74), radius = 0.9f * k, center = Offset(0f, 6.6f * k), alpha = alpha)
            }
            SkyPlane.Arrow -> {
                // A white delta-wing jet with red trim.
                val delta = Path().apply {
                    moveTo(0f, -7f * k)
                    lineTo(1.2f * k, -3.5f * k)
                    lineTo(6f * k, 4.2f * k)
                    lineTo(1.6f * k, 3.6f * k)
                    lineTo(1.2f * k, 5.6f * k)
                    lineTo(-1.2f * k, 5.6f * k)
                    lineTo(-1.6f * k, 3.6f * k)
                    lineTo(-6f * k, 4.2f * k)
                    lineTo(-1.2f * k, -3.5f * k)
                    close()
                }
                drawPath(delta, Color(0xFFF1F5F9), alpha = alpha)
                drawPath(delta, Color(0xFFDC2626), alpha = alpha, style = Stroke(0.45f * k))
                drawLine(Color(0xFFDC2626), Offset(-4.6f * k, 3.4f * k), Offset(4.6f * k, 3.4f * k), 0.5f * k, alpha = alpha)
                drawOval(Color(0xFF38BDF8), Offset(-0.7f * k, -4f * k), Size(1.4f * k, 3.2f * k), alpha = alpha)
                drawCircle(Color(0xFFFDBA74), radius = 0.9f * k, center = Offset(0f, 6.4f * k), alpha = alpha)
            }
            SkyPlane.Hornet -> {
                // A yellow twin-engine plane with straight wings and dark stripes.
                drawRoundRect(Color(0xFFFACC15), Offset(-7f * k, -0.6f * k), Size(14f * k, 2.6f * k), CornerRadius(1.2f * k), alpha = alpha)
                drawRoundRect(Color(0xFFEAB308), Offset(-1.3f * k, -6f * k), Size(2.6f * k, 11.5f * k), CornerRadius(1.3f * k), alpha = alpha)
                for (x in listOf(-3.6f, 3.6f)) {
                    drawRoundRect(Color(0xFF1F2937), Offset((x - 1.1f) * k, -3f * k), Size(2.2f * k, 6f * k), CornerRadius(1.1f * k), alpha = alpha)
                    drawCircle(Color(0xFFFDBA74), radius = 0.7f * k, center = Offset(x * k, 3.4f * k), alpha = alpha)
                }
                drawRoundRect(Color(0xFFEAB308), Offset(-3.2f * k, 4f * k), Size(6.4f * k, 1.6f * k), CornerRadius(0.8f * k), alpha = alpha)
                drawLine(Color(0xFF1F2937), Offset(-6.4f * k, 0.6f * k), Offset(-5f * k, 0.6f * k), 0.6f * k, alpha = alpha)
                drawLine(Color(0xFF1F2937), Offset(5f * k, 0.6f * k), Offset(6.4f * k, 0.6f * k), 0.6f * k, alpha = alpha)
                drawOval(Color(0xFF38BDF8), Offset(-0.7f * k, -4.4f * k), Size(1.4f * k, 2.6f * k), alpha = alpha)
            }
        }
    }
}

/** Enemy planes point down: an orange scout dart, a red straight-wing fighter, a wide green bomber. */
private fun DrawScope.drawEnemy(e: Enemy, k: Float) {
    translate(e.pos.x * k, e.pos.y * k) {
        when (e.kind) {
            EnemyKind.Scout -> {
                val dart = Path().apply {
                    moveTo(0f, 4.5f * k); lineTo(4f * k, -3f * k); lineTo(0f, -1.5f * k); lineTo(-4f * k, -3f * k); close()
                }
                drawPath(dart, Color(0xFFF97316))
                drawCircle(Color(0xFF7C2D12), radius = 0.8f * k, center = Offset(0f, 0.5f * k))
            }
            EnemyKind.Fighter -> {
                drawRoundRect(Color(0xFFDC2626), Offset(-1.3f * k, -5f * k), Size(2.6f * k, 10f * k), CornerRadius(1.3f * k))
                drawRoundRect(Color(0xFFB91C1C), Offset(-5.5f * k, -0.5f * k), Size(11f * k, 2.4f * k), CornerRadius(1f * k))
                drawRoundRect(Color(0xFFB91C1C), Offset(-2.6f * k, -4.6f * k), Size(5.2f * k, 1.3f * k), CornerRadius(0.6f * k))
                drawCircle(Color(0xFFFECACA), radius = 0.8f * k, center = Offset(0f, 2.6f * k))
            }
            EnemyKind.Bomber -> {
                drawRoundRect(Color(0xFF4D7C0F), Offset(-9f * k, -1.5f * k), Size(18f * k, 3.6f * k), CornerRadius(1.6f * k))
                drawRoundRect(Color(0xFF3F6212), Offset(-2.2f * k, -8f * k), Size(4.4f * k, 15f * k), CornerRadius(2.2f * k))
                drawRoundRect(Color(0xFF3F6212), Offset(-4f * k, -7.5f * k), Size(8f * k, 1.6f * k), CornerRadius(0.8f * k))
                for (x in listOf(-5.2f, 5.2f)) drawCircle(Color(0xFF365314), radius = 1.5f * k, center = Offset(x * k, 1.8f * k))
                drawCircle(Color(0xFFD9F99D), radius = 1f * k, center = Offset(0f, 5f * k))
                // Health bar while damaged.
                if (e.hp < e.kind.hp) {
                    val w = 12f * k
                    drawRect(Color.Black.copy(alpha = 0.35f), Offset(-w / 2, -11f * k), Size(w, 1.2f * k))
                    drawRect(Color(0xFF4ADE80), Offset(-w / 2, -11f * k), Size(w * e.hp / e.kind.hp, 1.2f * k))
                }
            }
        }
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
            modifier = Modifier.background(Color.Black.copy(alpha = 0.35f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp),
        )
        Box(
            Modifier
                .padding(top = 3.dp)
                .fillMaxWidth()
                .heightIn(min = 8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color.Black.copy(alpha = 0.45f))
                .border(1.dp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(4.dp)),
        ) {
            val color = when (boss.phase) { 1 -> Color(0xFF4ADE80); 2 -> Color(0xFFFBBF24); else -> Color(0xFFEF4444) }
            Box(Modifier.fillMaxWidth(fraction).heightIn(min = 8.dp).background(color))
        }
    }
}

/** The colour outside the field, where the screen's shape leaves a sliver on either side. */
private fun sceneEdge(scene: SkyScene, dark: Boolean): Color = when (scene) {
    SkyScene.Coast -> if (dark) Color(0xFF0B1A3A) else Color(0xFF7CC4F5)
    SkyScene.Desert -> Color(0xFFE9A55B)
    SkyScene.Sunset -> Color(0xFF3B1E5C)
    SkyScene.Islands -> Color(0xFF0E7490)
    SkyScene.NightCity -> Color(0xFF050816)
    SkyScene.Arctic -> Color(0xFF1E3A5F)
    SkyScene.Volcano -> Color(0xFF2A0F0F)
    SkyScene.Space -> Color(0xFF020617)
}

/** Each level's boss has its own colours, and one of three airframes, pointing down. */
private fun DrawScope.drawBoss(boss: Boss, k: Float, time: Float) {
    val palettes = listOf(
        Color(0xFF64748B) to Color(0xFF334155), // steel
        Color(0xFFD97706) to Color(0xFF92400E), // sand
        Color(0xFFDC2626) to Color(0xFF7F1D1D), // crimson
        Color(0xFF16A34A) to Color(0xFF14532D), // jungle
        Color(0xFF4338CA) to Color(0xFF1E1B4B), // night
        Color(0xFF7DD3FC) to Color(0xFF0369A1), // frost
        Color(0xFFEA580C) to Color(0xFF431407), // magma
        Color(0xFFA855F7) to Color(0xFF3B0764), // star
    )
    val (main, deep) = palettes[(boss.level - 1).mod(palettes.size)]
    val hit = boss.flash > 0f
    val body = if (hit) Color.White else main
    val shade = if (hit) Color(0xFFFEE2E2) else deep
    fun p(x: Float, y: Float) = Offset(x * k, y * k)
    translate(boss.pos.x * k, boss.pos.y * k) {
        // Engine glow at the back (the top, since it flies down the screen).
        val glow = 0.6f + 0.4f * kotlin.math.abs(kotlin.math.sin(time * 14f))
        when ((boss.level - 1) % 3) {
            0 -> {
                // A wide flying wing with four engines.
                val wing = Path().apply {
                    moveTo(0f, 9f * k); lineTo(16f * k, -2f * k); lineTo(16f * k, -5f * k); lineTo(6f * k, -4f * k)
                    lineTo(0f, -7f * k); lineTo(-6f * k, -4f * k); lineTo(-16f * k, -5f * k); lineTo(-16f * k, -2f * k); close()
                }
                drawPath(wing, body)
                drawPath(wing, shade, style = Stroke(0.6f * k))
                for (x in listOf(-10f, -4.5f, 4.5f, 10f)) {
                    drawRoundRect(shade, p(x - 1.3f, -6.5f), Size(2.6f * k, 6f * k), CornerRadius(1.2f * k))
                    drawCircle(Color(0xFFFDBA74), radius = 1f * k * glow, center = p(x, -7.3f))
                }
                drawOval(Color(0xFF38BDF8), p(-1.8f, 1f), Size(3.6f * k, 4.5f * k))
            }
            1 -> {
                // A twin-boom gunship with a central pod.
                for (x in listOf(-9f, 9f)) {
                    drawRoundRect(body, p(x - 2.4f, -9f), Size(4.8f * k, 18f * k), CornerRadius(2.4f * k))
                    drawRoundRect(shade, p(x - 2.4f, -9f), Size(4.8f * k, 18f * k), CornerRadius(2.4f * k), style = Stroke(0.5f * k))
                    drawCircle(Color(0xFFFDBA74), radius = 1.4f * k * glow, center = p(x, -9.5f))
                    drawCircle(shade, radius = 1f * k, center = p(x, 8f))
                }
                drawRoundRect(shade, p(-15f, -2.5f), Size(30f * k, 5f * k), CornerRadius(2f * k))
                drawRoundRect(body, p(-4.5f, -6f), Size(9f * k, 14f * k), CornerRadius(4f * k))
                drawOval(Color(0xFF38BDF8), p(-2f, 2f), Size(4f * k, 4.5f * k))
            }
            else -> {
                // A huge jet with canards and swept wings.
                val jet = Path().apply {
                    moveTo(0f, 11f * k); lineTo(3f * k, 4f * k); lineTo(15f * k, -3f * k); lineTo(15f * k, -6f * k); lineTo(4f * k, -3f * k)
                    lineTo(3.5f * k, -8f * k); lineTo(-3.5f * k, -8f * k); lineTo(-4f * k, -3f * k); lineTo(-15f * k, -6f * k)
                    lineTo(-15f * k, -3f * k); lineTo(-3f * k, 4f * k); close()
                }
                drawPath(jet, body)
                drawPath(jet, shade, style = Stroke(0.6f * k))
                drawLine(shade, p(-7f, 6f), p(7f, 6f), 1.4f * k)
                for (x in listOf(-2f, 2f)) drawCircle(Color(0xFFFDBA74), radius = 1.5f * k * glow, center = p(x, -8.6f))
                drawOval(Color(0xFF38BDF8), p(-1.5f, 3f), Size(3f * k, 5f * k))
            }
        }
    }
}

private fun DrawScope.drawPowerUp(p: PowerUp, k: Float) {
    val c = Offset(p.pos.x * k, p.pos.y * k)
    val color = if (p.kind == PowerKind.Weapon) Color(0xFFFACC15) else Color(0xFF34D399)
    drawCircle(color, radius = 3.6f * k, center = c)
    drawCircle(Color.White, radius = 3.6f * k, center = c, style = Stroke(0.5f * k))
    val ink = Color(0xFF0B1026)
    val w = 0.7f * k
    if (p.kind == PowerKind.Repair) {
        drawLine(ink, c + Offset(-1.8f * k, 0f), c + Offset(1.8f * k, 0f), w)
        drawLine(ink, c + Offset(0f, -1.8f * k), c + Offset(0f, 1.8f * k), w)
    } else {
        // A "W".
        val pts = listOf(-2f to -1.6f, -1f to 1.6f, 0f to -0.6f, 1f to 1.6f, 2f to -1.6f)
        pts.zipWithNext().forEach { (a, b) -> drawLine(ink, c + Offset(a.first * k, a.second * k), c + Offset(b.first * k, b.second * k), w) }
    }
}

@Composable
private fun Controls(status: SkyStatus, accent: Color, onStart: () -> Unit, onPause: () -> Unit) {
    val running = status == SkyStatus.Running
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Button(
            onClick = if (running) onPause else onStart,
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
