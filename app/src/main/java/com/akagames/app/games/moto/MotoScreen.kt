package com.akagames.app.games.moto

import com.akagames.app.games.racer.clearOfHomeSwipe
import androidx.compose.foundation.systemGestureExclusion
import com.akagames.app.sound.HornDuck
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import com.akagames.app.games.hd.Pictures3D
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.akagames.app.GameRegistry
import com.akagames.app.games.hd.Filament3D
import com.akagames.app.games.hd.FilamentSurface
import com.akagames.app.games.tilt.PhoneTilt
import com.akagames.app.games.moto.hd.GarageStage
import com.akagames.app.games.moto.hd.MotoRoad3D
import com.akagames.app.games.racer.GlassIcon
import com.akagames.app.games.racer.LandscapeWhileShown
import com.akagames.app.games.racer.Pedal
import com.akagames.app.games.skypatrol.TiltSpeed
import com.akagames.app.games.skypatrol.rememberHasTiltSensor
import com.akagames.app.sound.Sfx
import com.akagames.app.theme.Inter
import com.akagames.app.theme.LocalDarkTheme
import com.akagames.app.theme.NumberStyle
import com.akagames.app.theme.darkLook
import com.akagames.app.theme.hudPanel
import com.akagames.app.games.racer.drawKnock
import com.akagames.app.sound.EngineAudio
import com.akagames.app.ui.AkaIcons
import com.akagames.app.ui.GameControls
import com.akagames.app.ui.GameHaptics
import com.akagames.app.ui.GamePanelColors
import com.akagames.app.ui.GameScaffold
import com.akagames.app.ui.GameSettingsDialog
import com.akagames.app.ui.GameSound
import com.akagames.app.games.racer.HornButton
import com.akagames.app.games.racer.LocalHorn
import com.akagames.app.games.racer.horn
import com.akagames.app.games.racer.rememberHorn
import com.akagames.app.ui.ImmersiveMode
import com.akagames.app.ui.LocalAppSettings
import com.akagames.app.ui.SettingChoiceRow
import com.akagames.app.ui.SettingLinkRow
import com.akagames.app.ui.SettingSection
import com.akagames.app.ui.SoundSettingRows
import com.akagames.app.ui.appContainer
import com.akagames.app.ui.gameViewModel
import com.akagames.app.ui.onAccentColor
import com.akagames.app.ui.rememberBest
import com.akagames.app.ui.rememberGameHaptics
import com.akagames.app.ui.rememberGamePrefs
import com.akagames.app.ui.rememberGameSound
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

object MotoRushGame {
    const val ID = "moto"

    val rules = listOf(
        "Ride your motorbike down the highway, weaving through the traffic. Pick a bike, a road and a place to ride, then press RIDE.",
        "Hold THROTTLE to speed up and BRAKE to slow down. Let go of both and the bike rolls on, slowing gently.",
        "Steer with the two arrow buttons, or switch to TILT in the settings and lean the phone like the bike. The bike leans into the turn.",
        "You score all the time you ride, half as much again over 100 km/h. Pass a vehicle very closely above 80 km/h for a NEAR MISS bonus; several in a row build a combo worth up to five times as much.",
        "ENDLESS: one-way traffic, ride as far as you can. TWO-WAY: the left lanes are oncoming; riding there scores double, and near misses with oncoming traffic count double. TIME TRIAL: reach each checkpoint before the clock runs out.",
        "You have three lives, the hearts under your score. Touching a vehicle costs one and slows you down, then the bike flashes for a moment while nothing can hit you. Losing the last life throws you off and ends the ride. Scraping the rail only slows you down.",
        "Every ride pays coins. Spend them in the garage on new bikes and on engine, brake and handling upgrades.",
        "The camera button switches between the view over your handlebars and the view from behind the bike.",
    )

    fun recordId(mode: MotoMode) = when (mode) {
        MotoMode.Endless -> ID
        MotoMode.TwoWay -> "${ID}_twoway"
        MotoMode.TimeTrial -> "${ID}_trial"
    }

    /** "Best: Endless 1,200 · Two-way 800 · Time trial 600", for the modes with a best. */
    fun bestSummary(bests: Map<String, Int>): String? {
        val parts = MotoMode.entries.mapNotNull { m -> bests[recordId(m)]?.let { "${m.label.lowercase().replaceFirstChar { c -> c.uppercase() }} $it" } }
        return if (parts.isEmpty()) null else "Best: " + parts.joinToString(" · ")
    }

    @Composable
    fun Screen(onExit: () -> Unit) {
        LandscapeWhileShown()
        ImmersiveMode(true)
        val vm = gameViewModel { MotoViewModel(it.gamePrefs, it.records, it.random) }
        var riding by rememberSaveable { mutableStateOf(false) }
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        val lifeState by lifecycle.currentStateFlow.collectAsState()
        LaunchedEffect(lifeState.isAtLeast(Lifecycle.State.RESUMED)) { vm.setActive(lifeState.isAtLeast(Lifecycle.State.RESUMED)) }
        LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { vm.pause() }
        MotoPages(vm, riding, onRiding = { riding = it }, onExit = onExit)
    }
}

private val Gold = GamePanelColors.Gold
private val Glass = Color(0xB3101620)
private val GlassEdge = Color.White.copy(alpha = 0.14f)

/** Smaller fonts during the ride, so very large font settings don't cover the road. */
@Composable
private fun CappedFont(content: @Composable () -> Unit) {
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(1.15f)), content = content)
}

@Composable
private fun Modifier.glass(accent: Color, shape: RoundedCornerShape = RoundedCornerShape(8.dp), base: Color = Glass): Modifier {
    val look = darkLook()
    return this.hudPanel(look, shape, base, GlassEdge, accent).clip(shape)
}

@Composable
private fun MotoPages(vm: MotoViewModel, riding: Boolean, onRiding: (Boolean) -> Unit, onExit: () -> Unit) {
    val id = MotoRushGame.ID
    val definition = GameRegistry.find(id)!!
    val accent = definition.accent.resolve(LocalDarkTheme.current)
    val prefs by rememberGamePrefs(id)
    val settings = MotoSettings.from(prefs ?: emptyMap())
    val container = appContainer()
    val scope = rememberCoroutineScope()
    fun save(key: String, value: String) {
        scope.launch { container.gamePrefs.set(id, key, value) }
    }
    val sound = rememberGameSound(settings.sound.on, settings.sound.volume)
    val haptics = rememberGameHaptics()
    val tiltAvailable = rememberHasTiltSensor()
    var showSettings by rememberSaveable { mutableStateOf(false) }
    val hud by vm.hud.collectAsStateWithLifecycle()
    var controlsRef by remember { mutableStateOf<GameControls?>(null) }

    // After the app was closed during a ride, set it up again.
    LaunchedEffect(riding, prefs != null) { if (riding && vm.sim == null && prefs != null) vm.load(settings.mode, settings.scene) }
    val active = riding && (hud.status == MotoStatus.Running || hud.status == MotoStatus.Paused)
    if (riding) {
        MotoSoundEffects(hud, sound, haptics) { vm.sim?.brake == true }
        MotoEngineSound(vm, hud, sound)
    }
    val tilt = settings.controls == MotoControls.Tilt && tiltAvailable
    PhoneTilt(active = riding && tilt && hud.status == MotoStatus.Running && !showSettings, speed = settings.tiltSpeed, onSteer = vm::tilt)

    fun leaveRide() {
        vm.unload()
        onRiding(false)
    }

    GameScaffold(
        title = definition.title,
        accent = accent,
        howToPlay = MotoRushGame.rules,
        roundActive = active,
        result = null,
        onRestart = { vm.restart() },
        onExit = { if (riding) leaveRide() else onExit() },
        onInterrupt = vm::pause,
        fullBleed = true,
        edgeToEdge = riding,
        topBar = { controls -> SideEffect { controlsRef = controls } },
    ) { _ ->
        val controls = controlsRef
        if (riding) {
            // The horn button sounds this bike's own horn.
            CompositionLocalProvider(LocalHorn provides rememberHorn(sound, { vm.sim?.spec?.bike?.horn() }) { vm.sim?.honk() }) {
                MotoRide(
                    vm = vm,
                    hud = hud,
                    settings = settings,
                    accent = accent,
                    tilt = tilt,
                    onBack = { controls?.requestLeave?.invoke() },
                    onAskRestart = { controls?.requestRestart?.invoke() },
                    onHelp = { controls?.showHelp?.invoke() },
                    onSettings = { vm.pause(); showSettings = true },
                    onCamera = { save(MotoSettings.VIEW, (if (settings.view == MotoView.Rider) MotoView.Chase else MotoView.Rider).name) },
                    onMenu = { leaveRide() },
                )
            }
        } else {
            MotoHub(
                vm = vm,
                settings = settings,
                accent = accent,
                onBack = { controls?.requestLeave?.invoke() },
                onHelp = { controls?.showHelp?.invoke() },
                onSettings = { showSettings = true },
                onSave = ::save,
                onRide = {
                    sound.play(Sfx.Click)
                    vm.load(settings.mode, settings.scene)
                    onRiding(true)
                },
            )
        }
    }
    val controls = controlsRef
    if (showSettings && controls != null) {
        MotoSettingsDialog(
            settings = settings,
            tiltAvailable = tiltAvailable,
            haptics = LocalAppSettings.current.haptics,
            onSave = ::save,
            onHaptics = { on -> scope.launch { container.settings.setHaptics(on) } },
            onPreview = { volume -> sound.preview(Sfx.CloseCall, volume) },
            onHelp = { showSettings = false; controls.showHelp() },
            onDismiss = { showSettings = false },
        )
    }
}

// ---------------------------------------------------------------- the menu and garage

@Composable
private fun MotoHub(
    vm: MotoViewModel,
    settings: MotoSettings,
    accent: Color,
    onBack: () -> Unit,
    onHelp: () -> Unit,
    onSettings: () -> Unit,
    onSave: (String, String) -> Unit,
    onRide: () -> Unit,
) {
    val progress by vm.progress.collectAsStateWithLifecycle()
    val p = progress ?: MotoProgress()
    var shown by remember(p.bike) { mutableStateOf(p.bike) }
    val renderer = remember { MotoRenderer() }
    val start = remember { System.nanoTime() }
    var hdFailed by remember { mutableStateOf(false) }
    val best by rememberBest(MotoRushGame.recordId(settings.mode))
    CappedFont {
        Row(Modifier.fillMaxSize().background(Color(0xFF0B0F17)).testTag("moto_hub")) {
            // The bike on its stand, and its numbers below it.
            Column(Modifier.weight(1f).fillMaxHeight().background(Color(0xFF0F131A))) {
                Row(Modifier.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    GlassIcon("Back to games", onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = Color.White, modifier = Modifier.size(22.dp)) }
                    Text("MOTO RUSH", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp, modifier = Modifier.padding(start = 8.dp))
                }
                val standModifier = Modifier.weight(1f).fillMaxWidth().clipToBounds()
                    .semantics { contentDescription = "${shown.label}, turning on the stand" }
                if (settings.graphics == MotoGraphics.HD && Filament3D.available(LocalContext.current) && !hdFailed) {
                    val bikeNow by rememberUpdatedState(shown)
                    FilamentSurface(
                        key = Unit,
                        create = { ctx -> GarageStage(ctx) { bikeNow } },
                        onFailed = { hdFailed = true },
                        modifier = standModifier,
                    )
                } else {
                    Canvas(standModifier) {
                        vm.frame.longValue
                        val angle = ((System.nanoTime() - start) / 1e9f) * 0.5f + 2.3f
                        with(renderer) { renderPreview(shown, angle) }
                    }
                }
                Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 10.dp)) {
                    Text(shown.label, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                    Text(shown.blurb, color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, maxLines = 2, modifier = Modifier.widthIn(max = 300.dp))
                    val spec = BikeSpec.of(shown, p.levels(shown))
                    StatBar("Top speed", spec.topSpeed * 3.6f / 330f, "${(spec.topSpeed * 3.6f).toInt()} km/h")
                    StatBar("Pick-up", spec.acceleration / 9f, null)
                    StatBar("Brakes", spec.braking / 12f, null)
                    StatBar("Handling", spec.handling / 1.4f, null)
                }
            }
            Column(Modifier.weight(1.1f).fillMaxHeight().background(Color(0xFF111723))) {
            Column(Modifier.weight(1f).fillMaxWidth().testTag("moto_hub_list").verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, top = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Bikes", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.weight(1f))
                    CoinChip(p.coins, accent)
                    GlassIcon("How to play", onHelp) { Text("?", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
                    GlassIcon("Game settings", onSettings) { Icon(Icons.Filled.Settings, null, tint = Color.White, modifier = Modifier.size(20.dp)) }
                }
                Row(
                    Modifier.fillMaxWidth().padding(top = 6.dp).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Bike.entries.forEach { bike ->
                        val on = bike == shown
                        Surface(
                            onClick = { shown = bike },
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xFF1F2733),
                            border = BorderStroke(if (on) 2.dp else 1.dp, if (on) Gold else Color.White.copy(alpha = 0.15f)),
                            modifier = Modifier.width(92.dp).testTag("moto_bike_${bike.name}"),
                        ) {
                            Column(Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Image(painterResource(Pictures3D.of(bike)), contentDescription = null, modifier = Modifier.width(80.dp).height(44.dp))
                                Text(bike.label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                Text(
                                    when {
                                        bike == p.bike -> "RIDING"
                                        bike in p.owned -> "OWNED"
                                        else -> "${bike.price}"
                                    },
                                    color = if (bike == p.bike) Color(0xFF4ADE80) else if (bike in p.owned) Color.White.copy(alpha = 0.6f) else Gold,
                                    fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
                val owned = shown in p.owned
                if (shown != p.bike) {
                    val canBuy = p.canBuy(shown)
                    Button(
                        onClick = { if (owned) vm.select(shown) else vm.buy(shown) },
                        enabled = owned || canBuy,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = onAccentColor(),
                            disabledContainerColor = Color.White.copy(alpha = 0.08f),
                            disabledContentColor = Color.White.copy(alpha = 0.6f),
                        ),
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 46.dp).testTag("moto_buy"),
                    ) {
                        Text(
                            when {
                                owned -> "Ride this bike"
                                canBuy -> "Buy for ${shown.price} coins"
                                else -> "Needs ${shown.price} coins"
                            },
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                if (owned) {
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        BikeUpgrade.entries.forEach { u ->
                            val level = p.levels(shown)[u] ?: 0
                            val cost = p.upgradeCost(shown, u)
                            OutlinedButton(
                                onClick = { vm.upgrade(shown, u) },
                                enabled = cost != null && p.coins >= cost,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                                modifier = Modifier.weight(1f).heightIn(min = 52.dp).testTag("moto_upgrade_${u.name}")
                                    .semantics { contentDescription = "${u.label}: ${u.effect}. Level $level of ${BikeUpgrade.MAX}. " + if (cost == null) "Fully upgraded" else "Costs $cost coins" },
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(u.label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    Row(Modifier.padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                        repeat(BikeUpgrade.MAX) { k ->
                                            Box(Modifier.size(width = 12.dp, height = 4.dp).clip(RoundedCornerShape(2.dp)).background(if (k < level) accent else Color.White.copy(alpha = 0.18f)))
                                        }
                                    }
                                    Text(if (cost == null) "MAX" else "$cost", color = if (cost == null) Color(0xFF4ADE80) else Gold, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                Text("Mode", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.padding(top = 12.dp))
                ChipRow(MotoMode.entries.map { it.label }, settings.mode.ordinal, accent, "moto_mode") { onSave(MotoSettings.MODE, MotoMode.entries[it].name) }
                Text(settings.mode.blurb, color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                Text("Where", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.padding(top = 10.dp))
                ChipRow(MotoScene.entries.map { it.label }, settings.scene.ordinal, accent, "moto_scene") { onSave(MotoSettings.SCENE, MotoScene.entries[it].name) }
                Spacer(Modifier.height(10.dp))
            }
                // Always in reach, whatever is scrolled above.
                Row(
                    Modifier.fillMaxWidth().background(Color(0xFF0D121C)).padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        best?.let { "Best: $it" } ?: "No best yet",
                        color = Gold, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = onRide,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccentColor()),
                        modifier = Modifier.heightIn(min = 52.dp).widthIn(min = 160.dp).testTag("moto_ride"),
                    ) {
                        Text("RIDE", fontWeight = FontWeight.Black, fontSize = 18.sp, letterSpacing = 2.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun ChipRow(labels: List<String>, selected: Int, accent: Color, tag: String, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        labels.forEachIndexed { i, label ->
            val on = i == selected
            Surface(
                onClick = { onSelect(i) },
                shape = RoundedCornerShape(8.dp),
                color = if (on) accent.copy(alpha = 0.25f) else Color(0xFF1F2733),
                border = BorderStroke(if (on) 2.dp else 1.dp, if (on) accent else Color.White.copy(alpha = 0.15f)),
                modifier = Modifier.heightIn(min = 40.dp).testTag("${tag}_$i").semantics { role = Role.RadioButton },
            ) {
                Box(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), contentAlignment = Alignment.Center) {
                    Text(label, color = Color.White, fontSize = 13.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun StatBar(label: String, value: Float, text: String?) {
    Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.White.copy(alpha = 0.75f), fontSize = 11.sp, modifier = Modifier.width(74.dp))
        Box(Modifier.width(110.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.15f))) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(value.coerceIn(0.05f, 1f)).background(Brush.horizontalGradient(listOf(Color(0xFFF97316), Color(0xFFFACC15)))))
        }
        if (text != null) Text(text, color = Color.White.copy(alpha = 0.75f), fontSize = 11.sp, modifier = Modifier.padding(start = 6.dp))
    }
}

@Composable
private fun CoinChip(coins: Int, accent: Color) {
    Row(
        Modifier.padding(end = 2.dp).glass(accent).padding(horizontal = 10.dp, vertical = 6.dp).semantics(mergeDescendants = true) { contentDescription = "$coins coins" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(16.dp)) {
            drawCircle(Gold)
            drawCircle(Color(0xFFB8892A), radius = size.minDimension * 0.34f, style = Stroke(size.minDimension * 0.1f))
        }
        Spacer(Modifier.width(6.dp))
        Text(coins.toString(), style = NumberStyle.copy(fontFamily = Inter, fontSize = 15.sp, color = Color.White))
    }
}

// ---------------------------------------------------------------- the ride

@Composable
private fun MotoRide(
    vm: MotoViewModel,
    hud: MotoHud,
    settings: MotoSettings,
    accent: Color,
    tilt: Boolean,
    onBack: () -> Unit,
    onAskRestart: () -> Unit,
    onHelp: () -> Unit,
    onSettings: () -> Unit,
    onCamera: () -> Unit,
    onMenu: () -> Unit,
) {
    val renderer = remember { MotoRenderer() }
    // 3D unless it is turned off, cannot start here, or has failed during this ride.
    var hdFailed by remember { mutableStateOf(false) }
    val hd = settings.graphics == MotoGraphics.HD && Filament3D.available(LocalContext.current) && !hdFailed
    val description = "Moto Rush. Score ${hud.score}, ${hud.kmh} kilometres an hour, ${formatKm(hud.metres)}." + when (hud.status) {
        MotoStatus.Ready -> " Press Start to ride."
        MotoStatus.Paused -> " Paused."
        MotoStatus.Crashed -> " Crashed."
        MotoStatus.TimeUp -> " Time up."
        else -> ""
    }
    CappedFont {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            val roadModifier = Modifier.fillMaxSize().testTag("moto_road").semantics { contentDescription = description }
            val sim = vm.sim
            if (hd && sim != null) {
                MotoRoad3D(sim, { vm.sim }, settings.view, vm.frame, onFailed = { hdFailed = true }, modifier = roadModifier)
            } else {
                Canvas(roadModifier) {
                    vm.frame.longValue
                    val s = vm.sim ?: return@Canvas
                    with(renderer) { render(s, settings.view, System.nanoTime()) }
                }
            }
            // A red flash round the edges after a knock.
            val sim0 = vm.sim
            if (sim0 != null && hud.status == MotoStatus.Running && hud.hitAge < 0.6f) {
                Canvas(Modifier.fillMaxSize()) {
                    vm.frame.longValue
                    drawKnock(sim0.hitAge)
                }
            }
            // The picture fills the screen to its edges; the buttons keep clear of the bars and the cutout.
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                RideHud(hud, settings.view, accent, onBack, onAskRestart, onHelp, onSettings, onCamera, vm)
                if (hud.status == MotoStatus.Running || hud.status == MotoStatus.Ready || hud.status == MotoStatus.Paused) {
                    if (!tilt) SteerButtons(vm::steerButton, Modifier.align(Alignment.BottomStart).clearOfHomeSwipe().padding(start = 14.dp, bottom = 12.dp))
                    HornButton(Modifier.align(Alignment.BottomStart).clearOfHomeSwipe().padding(start = 18.dp, bottom = if (tilt) 6.dp else 96.dp))
                    Row(Modifier.align(Alignment.BottomEnd).clearOfHomeSwipe().padding(end = 6.dp, bottom = 2.dp), verticalAlignment = Alignment.Bottom) {
                        var brake by remember { mutableStateOf(false) }
                        var gas by remember { mutableStateOf(false) }
                        Pedal("BRAKE", "moto_brake", "Brake, hold to slow down", 92, 78, brake, Color(0xFFE5484D)) { brake = it; vm.brake(it) }
                        Pedal("GAS", "moto_gas", "Throttle, hold to speed up", 84, 116, gas, Color(0xFF34D399)) { gas = it; vm.gas(it) }
                    }
                }
                when (hud.status) {
                    MotoStatus.Ready, MotoStatus.Paused -> StartPanel(hud, vm.sim, tilt, accent, onStart = vm::start, Modifier.align(Alignment.Center))
                    MotoStatus.Crashed, MotoStatus.TimeUp -> if (hud.overFor >= 1f) OverPanel(hud, vm.sim, accent, onAgain = vm::restart, onMenu = onMenu, Modifier.align(Alignment.Center))
                    else -> Unit
                }
            }
        }
    }
}

private fun formatKm(metres: Int) = String.format(Locale.US, "%.1f km", metres / 1000f)

@Composable
private fun BoxScope.RideHud(
    hud: MotoHud,
    view: MotoView,
    accent: Color,
    onBack: () -> Unit,
    onRestart: () -> Unit,
    onHelp: () -> Unit,
    onSettings: () -> Unit,
    onCamera: () -> Unit,
    vm: MotoViewModel,
) {
    Column(Modifier.align(Alignment.TopStart).padding(start = 6.dp, top = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlassIcon("Back to menu", onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = Color.White, modifier = Modifier.size(22.dp)) }
            if (hud.status == MotoStatus.Running) {
                GlassIcon("Pause", vm::pause) { Icon(AkaIcons.Pause, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
            }
            GlassIcon("Restart", onRestart) { Icon(Icons.Filled.Refresh, null, tint = Color.White, modifier = Modifier.size(20.dp)) }
            GlassIcon("How to play", onHelp) { Text("?", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
        }
        Row(
            Modifier.padding(start = 6.dp, top = 4.dp).glass(accent).padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HudNumber("SCORE", hud.score.toString(), Color.White)
            HudNumber("DIST", formatKm(hud.metres), Color.White)
            if (vm.sim?.mode == MotoMode.TimeTrial) {
                HudNumber("TIME", "${hud.timeLeft}s", if (hud.timeLeft <= 10) Color(0xFFF87171) else Gold)
            }
        }
        Lives(hud, Modifier.padding(start = 6.dp, top = 4.dp))
    }
    // Middle: bonuses as they happen, up in the sky between the buttons, never over the road ahead.
    Column(
        Modifier.align(Alignment.TopCenter).padding(top = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        if (hud.popup != null) {
            Text(
                hud.popup, color = Color(0xFFFDE047), fontSize = 15.sp, fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Glass).padding(horizontal = 9.dp, vertical = 2.dp),
            )
        }
        if (hud.status == MotoStatus.Running && hud.hitAge < 1.4f) {
            val left = hud.lives
            Text(
                if (left == 1) "KNOCK! LAST LIFE" else "KNOCK! $left LIVES LEFT",
                color = Color(0xFFFF6B6B), fontSize = 13.sp, fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Glass).padding(horizontal = 9.dp, vertical = 2.dp)
                    .testTag("moto_knock"),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (hud.highSpeed) Badge("HIGH SPEED ×1.5", Color(0xFF38BDF8))
            if (hud.wrongWay) Badge("ONCOMING ×2", Color(0xFFF97316))
        }
    }
    Row(Modifier.align(Alignment.TopEnd).padding(end = 6.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.glass(accent).padding(horizontal = 12.dp, vertical = 2.dp), horizontalAlignment = Alignment.End) {
            Text(hud.kmh.toString(), style = NumberStyle.copy(fontFamily = Inter, fontSize = 30.sp, lineHeight = 32.sp, fontWeight = FontWeight.ExtraBold, color = Color.White))
            Text("KM/H", color = accent.copy(alpha = 0.95f), fontSize = 10.sp, lineHeight = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
        }
        GlassIcon(if (view == MotoView.Rider) "Switch to the view from behind" else "Switch to the view over the bars", onCamera) {
            Canvas(Modifier.size(20.dp)) {
                val w = size.width
                drawRoundRect(Color.White, Offset(0f, w * 0.28f), Size(w * 0.7f, w * 0.5f), CornerRadius(w * 0.1f))
                drawPath(Path().apply { moveTo(w * 0.72f, w * 0.53f); lineTo(w, w * 0.3f); lineTo(w, w * 0.76f); close() }, Color.White)
            }
        }
        GlassIcon("Game settings", onSettings) { Icon(Icons.Filled.Settings, null, tint = Color.White, modifier = Modifier.size(20.dp)) }
    }
}

/** The lives left, as hearts: full for each one left, hollow for each lost. The newest loss pulses. */
@Composable
private fun Lives(hud: MotoHud, modifier: Modifier) {
    val left = hud.lives.coerceAtLeast(0)
    Row(
        modifier.glass(Color.White.copy(alpha = 0.3f)).padding(horizontal = 10.dp, vertical = 4.dp)
            .testTag("moto_lives")
            .semantics { contentDescription = "Lives: $left of ${MotoSim.LIVES}" },
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (k in 0 until MotoSim.LIVES) {
            val full = k < left
            val justLost = k == left && hud.hitAge < 0.8f && hud.status == MotoStatus.Running
            val size = if (justLost) (16f + 8f * (1f - hud.hitAge / 0.8f)).dp else 16.dp
            Icon(
                if (full) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, null,
                tint = if (full) Color(0xFFFF4D5E) else Color.White.copy(alpha = if (justLost) 0.9f else 0.45f),
                modifier = Modifier.size(size),
            )
        }
    }
}

@Composable
private fun Badge(text: String, color: Color) {
    Text(
        text, color = color, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Glass).border(1.dp, color.copy(alpha = 0.6f), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

@Composable
private fun HudNumber(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = Color.White.copy(alpha = 0.6f), fontSize = 9.sp, lineHeight = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
        Text(value, style = NumberStyle.copy(fontFamily = Inter, fontSize = 16.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, color = color))
    }
}

/** Two round buttons: hold one to steer that way. */
@Composable
private fun SteerButtons(onSteer: (Float) -> Unit, modifier: Modifier) {
    val steer by rememberUpdatedState(onSteer)
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        for (dir in listOf(-1f, 1f)) {
            var down by remember { mutableStateOf(false) }
            Box(
                Modifier
                    .size(80.dp)
                    .systemGestureExclusion()
                    .clip(CircleShape)
                    .background(if (down) Color(0xCC2B3445) else Color(0x80101620))
                    .border(2.dp, Color.White.copy(alpha = if (down) 0.5f else 0.22f), CircleShape)
                    .testTag(if (dir < 0) "moto_left" else "moto_right")
                    .semantics { contentDescription = if (dir < 0) "Steer left, hold" else "Steer right, hold"; role = Role.Button }
                    .pointerInput(dir) {
                        // Held until every finger lifts, even if the thumb rolls off the edge.
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false).consume()
                            down = true
                            steer(dir)
                            try {
                                while (true) {
                                    val e = awaitPointerEvent()
                                    e.changes.forEach { it.consume() }
                                    if (e.changes.none { it.pressed }) break
                                }
                            } finally {
                                down = false
                                steer(0f)
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.size(30.dp)) {
                    val w = size.width
                    val p = Path().apply {
                        if (dir < 0) { moveTo(w * 0.15f, w * 0.5f); lineTo(w * 0.8f, w * 0.08f); lineTo(w * 0.8f, w * 0.92f) }
                        else { moveTo(w * 0.85f, w * 0.5f); lineTo(w * 0.2f, w * 0.08f); lineTo(w * 0.2f, w * 0.92f) }
                        close()
                    }
                    drawPath(p, Color.White.copy(alpha = 0.92f))
                }
            }
        }
    }
}

@Composable
private fun StartPanel(hud: MotoHud, sim: MotoSim?, tilt: Boolean, accent: Color, onStart: () -> Unit, modifier: Modifier) {
    val paused = hud.status == MotoStatus.Paused
    Column(
        modifier.widthIn(max = 380.dp).glass(accent, base = Color(0xD90E141E)).padding(horizontal = 22.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (!paused) Text("Moto Rush", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        Text(
            if (paused) "PAUSED" else ((sim?.scene?.label ?: "").uppercase() + " · " + (sim?.mode?.label ?: "")),
            color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp,
        )
        Text(
            if (paused) "Take a breath." else if (tilt) "Lean the phone to steer. Hold THROTTLE to go." else "Steer with the arrows. Hold THROTTLE to go.",
            color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp),
        )
        Button(
            onClick = onStart,
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccentColor()),
            modifier = Modifier.padding(top = 12.dp).heightIn(min = 48.dp).widthIn(min = 160.dp).testTag("moto_start"),
        ) { Text(if (paused) "Resume" else "Start", fontWeight = FontWeight.Bold, fontSize = 16.sp) }
    }
}

@Composable
private fun OverPanel(hud: MotoHud, sim: MotoSim?, accent: Color, onAgain: () -> Unit, onMenu: () -> Unit, modifier: Modifier) {
    Column(
        modifier.widthIn(max = 400.dp).glass(accent, base = Color(0xE60E141E)).padding(horizontal = 22.dp, vertical = 14.dp).testTag("moto_over"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(if (hud.status == MotoStatus.TimeUp) "Time up" else "Crashed!", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        if (hud.newBest) Text("NEW BEST", color = Gold, fontSize = 13.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            HudNumber("SCORE", hud.score.toString(), Color.White)
            HudNumber("DIST", formatKm(hud.metres), Color.White)
            HudNumber("NEAR MISSES", hud.nearMisses.toString(), Color.White)
            HudNumber("TOP", "${hud.topSpeed} km/h", Color.White)
            if (sim?.mode == MotoMode.TimeTrial) HudNumber("CHECKPOINTS", hud.checkpoints.toString(), Color.White)
        }
        Text("+${hud.coins} coins", color = Gold, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = onMenu,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                modifier = Modifier.heightIn(min = 48.dp).testTag("moto_menu"),
            ) { Text("Garage", color = Color.White, fontWeight = FontWeight.Bold) }
            Button(
                onClick = onAgain,
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccentColor()),
                modifier = Modifier.heightIn(min = 48.dp).testTag("moto_again"),
            ) { Text("Ride again", fontWeight = FontWeight.Bold) }
        }
    }
}

// ---------------------------------------------------------------- sound, tilt and settings

@Composable
private fun MotoSoundEffects(hud: MotoHud, sound: GameSound, haptics: GameHaptics, braking: () -> Boolean) {
    val last = remember { arrayOfNulls<MotoHud>(1) }
    val wasBraking = remember { booleanArrayOf(false) }
    SideEffect {
        val before = last[0]
        last[0] = hud
        if (before == null) return@SideEffect
        if (before.status == MotoStatus.Ready && hud.status == MotoStatus.Running) sound.play(Sfx.Clunk)
        if (hud.popupId > before.popupId && hud.status == MotoStatus.Running) {
            if (hud.popup?.startsWith("CHECKPOINT") == true) sound.play(Sfx.Chime)
            else {
                // A car whooshing past, and now and then its driver leaning on the horn.
                sound.play(Sfx.CloseCall)
                if (hud.nearMisses % 3 == 1) sound.play(Sfx.Horn)
            }
        }
        if (hud.metres / 1000 > before.metres / 1000 && hud.status == MotoStatus.Running && hud.metres > 500) sound.play(Sfx.Chime)
        if (hud.knocks > before.knocks && hud.status == MotoStatus.Running) { sound.play(Sfx.Bump); haptics.tick() }
        // The tyres squeal when you grab the brake hard at speed.
        val brake = braking() && hud.status == MotoStatus.Running
        if (brake && !wasBraking[0] && hud.kmh > 70) sound.play(Sfx.Skid)
        wasBraking[0] = brake
        if (hud.status == MotoStatus.Crashed && before.status != MotoStatus.Crashed) { sound.play(Sfx.Crash); haptics.tick() }
        if (hud.status == MotoStatus.TimeUp && before.status != MotoStatus.TimeUp) sound.play(Sfx.GameOver)
    }
}

/**
 * The engine: made live for the bike you ride (a single's thump, a V-twin's lope, a four's howl,
 * an electric whine), revving through its gears as you ride, with the wind rushing past at speed.
 * Where the live engine can't play, a recorded loop stands in.
 */
@Composable
private fun MotoEngineSound(vm: MotoViewModel, hud: MotoHud, sound: GameSound) {
    val sim = vm.sim
    val bike = sim?.spec?.bike ?: Bike.Rookie
    val live = remember(bike, sound.on) { if (sound.on) EngineAudio.start(bike.engine()) else null }
    DisposableEffect(live) { onDispose { live?.release() } }
    // Only while the app is in front: never idling on in the background.
    val shown = LocalLifecycleOwner.current.lifecycle.currentStateAsState().value.isAtLeast(Lifecycle.State.RESUMED)
    val running = hud.status == MotoStatus.Running && shown
    val idling = hud.status == MotoStatus.Ready && shown
    if (live != null && sim != null) {
        LaunchedEffect(sim, live, running, idling) {
            live.active = running || idling
            if (!running && !idling) return@LaunchedEffect
            while (true) {
                withFrameNanos { it }
                val g = sim.gearbox
                val wind = (sim.kmh / 260f).coerceIn(0f, 1f)
                live.set(g.rpm, g.load, if (running) wind else 0f, sound.level * (if (running) 0.9f else 0.6f) * HornDuck.engine())
            }
        }
        return
    }
    val stream = remember { intArrayOf(0) }
    SideEffect {
        if (running) {
            val throttle = sim?.throttle == true
            val rate = MotoViewModel.engineRate(hud.kmh.toFloat(), (sim?.spec?.topSpeed ?: 40f) * 3.6f, throttle)
            val level = (if (throttle) 0.85f else 0.5f) * HornDuck.engine()
            if (stream[0] == 0) stream[0] = sound.loop(Sfx.Engine, level, rate)
            else sound.adjustLoop(stream[0], Sfx.Engine, level, rate)
        } else if (stream[0] != 0) {
            sound.stopLoop(stream[0])
            stream[0] = 0
        }
    }
    DisposableEffect(sound) {
        onDispose {
            sound.stopLoop(stream[0])
            stream[0] = 0
        }
    }
}

@Composable
private fun MotoSettingsDialog(
    settings: MotoSettings,
    tiltAvailable: Boolean,
    haptics: Boolean,
    onSave: (String, String) -> Unit,
    onHaptics: (Boolean) -> Unit,
    onPreview: (Float) -> Unit,
    onHelp: () -> Unit,
    onDismiss: () -> Unit,
) {
    var volume by remember { mutableFloatStateOf(settings.sound.volume) }
    GameSettingsDialog(onDismiss = onDismiss) {
        SettingChoiceRow(
            "Camera",
            MotoView.entries.map { it.label },
            settings.view.ordinal,
            { onSave(MotoSettings.VIEW, MotoView.entries[it].name) },
            note = if (settings.view == MotoView.Rider) "Over your handlebars" else "From just behind the bike",
        )
        if (Filament3D.available(LocalContext.current)) {
            SettingChoiceRow(
                "Graphics",
                MotoGraphics.entries.map { it.label },
                settings.graphics.ordinal,
                { onSave(MotoSettings.GRAPHICS, MotoGraphics.entries[it].name) },
                note = Filament3D.graphicsNote(settings.graphics == MotoGraphics.HD),
            )
        }
        SettingChoiceRow(
            "Steering",
            MotoControls.entries.map { it.label },
            settings.controls.ordinal,
            { onSave(MotoSettings.CONTROLS, MotoControls.entries[it].name) },
            note = when {
                !tiltAvailable -> "This phone has no motion sensor, so tilt can't be used"
                settings.controls == MotoControls.Tilt -> "Lean the phone like the bike"
                else -> "Hold the arrows to steer. Or switch to TILT"
            },
        )
        if (settings.controls == MotoControls.Tilt && tiltAvailable) {
            SettingChoiceRow(
                "Tilt speed",
                TiltSpeed.entries.map { it.label },
                settings.tiltSpeed.ordinal,
                { onSave(MotoSettings.TILT_SPEED, TiltSpeed.entries[it].name) },
            )
        }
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
    }
}
