package com.akagames.app.games.racer.city

import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.graphics.ImageBitmap
import com.akagames.app.games.hd.Pictures3D
import com.akagames.app.games.hd.drawPictureAtStart
import com.akagames.app.games.hd.Filament3D
import com.akagames.app.games.racer.RacerGraphics
import com.akagames.app.games.racer.city.hd.CityDrive3D
import com.akagames.app.games.racer.city.hd.CityGarageStage
import com.akagames.app.games.racer.city.hd.CityDriveStage
import com.akagames.app.games.hd.FilamentSurface

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface as ViewSurface
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.akagames.app.games.racer.Glass
import com.akagames.app.games.racer.GlassEdge
import com.akagames.app.games.racer.GlassIcon
import com.akagames.app.games.racer.Pedal
import com.akagames.app.games.skypatrol.TiltSpeed
import com.akagames.app.theme.Inter
import com.akagames.app.theme.NumberStyle
import com.akagames.app.theme.darkLook
import com.akagames.app.theme.hudPanel
import com.akagames.app.ui.AkaIcons
import com.akagames.app.ui.GamePanelColors
import com.akagames.app.ui.GameSettingsDialog
import com.akagames.app.ui.SettingChoiceRow
import com.akagames.app.ui.SettingLinkRow
import com.akagames.app.ui.SettingSection
import com.akagames.app.ui.SoundSettingRows
import com.akagames.app.ui.onAccentColor
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

private val Gold = GamePanelColors.Gold
private val Panel = Color(0xE60E141E)

/** Smaller fonts inside the drive, so very large font settings don't cover the road. */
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
private fun CoinChip(coins: Int, accent: Color, modifier: Modifier = Modifier) {
    Row(
        modifier.glass(accent).padding(horizontal = 10.dp, vertical = 6.dp).semantics(mergeDescendants = true) { contentDescription = "$coins coins" },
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

@Composable
private fun StarChip(stars: Int, total: Int, accent: Color, modifier: Modifier = Modifier) {
    Row(
        modifier.glass(accent).padding(horizontal = 10.dp, vertical = 6.dp).semantics(mergeDescendants = true) { contentDescription = "$stars of $total stars" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StarIcon(true, 16)
        Spacer(Modifier.width(6.dp))
        Text("$stars/$total", style = NumberStyle.copy(fontFamily = Inter, fontSize = 15.sp, color = Color.White))
    }
}

@Composable
private fun StarIcon(on: Boolean, sizeDp: Int) {
    Canvas(Modifier.size(sizeDp.dp)) {
        val r = size.minDimension / 2
        val c = Offset(size.width / 2, size.height / 2 + r * 0.06f)
        val p = Path()
        for (k in 0 until 10) {
            val a = -PI / 2 + k * PI / 5
            val rr = if (k % 2 == 0) r else r * 0.45f
            val x = c.x + (cos(a) * rr).toFloat()
            val y = c.y + (sin(a) * rr).toFloat()
            if (k == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        p.close()
        if (on) drawPath(p, Gold) else drawPath(p, Color.White.copy(alpha = 0.22f))
    }
}

// ---------------------------------------------------------------- The hub

/** Highway Dash's front page: pick city missions, the highway run, or the garage. */
@Composable
internal fun RacerHub(
    vm: CityViewModel,
    accent: Color,
    bestLine: String?,
    onBack: () -> Unit,
    onHelp: () -> Unit,
    onSettings: () -> Unit,
    onCity: () -> Unit,
    onHighway: () -> Unit,
    onGarage: () -> Unit,
    hd: Boolean = false,
) {
    val progress by vm.progress.collectAsStateLifecycle()
    val p = progress ?: CityProgress()
    val skins = rememberCarSkins()
    val garagePicture = ImageBitmap.imageResource(Pictures3D.of(p.car))
    CappedFont {
        Box(Modifier.fillMaxSize().background(Color(0xFF0B0F17))) {
            Showcase(vm, Modifier.fillMaxSize().testTag("racer_hub"), hd)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x99000000), Color(0x22000000), Color(0xAA000000)))))
            Row(Modifier.align(Alignment.TopStart).fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassIcon("Back to games", onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = Color.White, modifier = Modifier.size(22.dp)) }
                Column(Modifier.padding(start = 8.dp).weight(1f)) {
                    Text("HIGHWAY DASH", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp, maxLines = 1)
                    Text("Drive the town, run the highway", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, maxLines = 1)
                }
                StarChip(p.totalStars, CityMissions.all.size * 3, accent)
                Spacer(Modifier.width(6.dp))
                CoinChip(p.coins, accent)
                GlassIcon("How to play", onHelp) { Text("?", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
                GlassIcon("Game settings", onSettings) { Icon(Icons.Filled.Settings, null, tint = Color.White, modifier = Modifier.size(20.dp)) }
            }
            Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val done = CityMissions.all.count { p.starsFor(it.number) > 0 }
                ModeCard(
                    "CITY MISSIONS", "$done of ${CityMissions.all.size} done · drive, park, beat the clock",
                    "racer_mode_city", accent, Modifier.weight(1.25f), onCity,
                ) { drawCityIcon() }
                ModeCard(
                    "HIGHWAY RUN", bestLine ?: "Endless traffic · beat your best",
                    "racer_mode_highway", accent, Modifier.weight(1f), onHighway,
                ) { drawRoadIcon() }
                ModeCard(
                    "GARAGE", "${p.owned.size} of ${CityCar.entries.size} cars · ${p.car.label}",
                    "racer_mode_garage", accent, Modifier.weight(1f), onGarage,
                ) { drawPictureAtStart(garagePicture) }
            }
        }
    }
}

@Composable
private fun <T> kotlinx.coroutines.flow.StateFlow<T>.collectAsStateLifecycle(): androidx.compose.runtime.State<T> = collectAsStateWithLifecycle()

@Composable
private fun ModeCard(
    title: String,
    subtitle: String,
    tag: String,
    accent: Color,
    modifier: Modifier,
    onClick: () -> Unit,
    icon: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = Color.Transparent,
        modifier = modifier.heightIn(min = 120.dp).glass(accent, base = Color(0xCC0E141E)).testTag(tag),
    ) {
        Column(Modifier.padding(14.dp)) {
            Canvas(Modifier.fillMaxWidth().height(54.dp)) { icon() }
            Spacer(Modifier.height(8.dp))
            Text(title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp, maxLines = 1)
            Text(subtitle, color = Color.White.copy(alpha = 0.72f), fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawCityIcon() {
    val h = size.height
    val heights = floatArrayOf(0.55f, 0.85f, 0.65f, 1f, 0.7f, 0.5f)
    val w = h * 0.34f
    heights.forEachIndexed { k, f ->
        val x = k * (w + 4f)
        drawRect(Color(0xFF64748B).copy(alpha = 0.9f), Offset(x, h * (1 - f)), Size(w, h * f))
        for (row in 1 until (f * 5).toInt()) drawRect(Color(0xFFFFD98A).copy(alpha = 0.8f), Offset(x + w * 0.25f, h * (1 - f) + row * h * 0.17f), Size(w * 0.5f, h * 0.07f))
    }
    val px = heights.size * (w + 4f) + 10f
    drawCircle(Color(0xFF22C55E), radius = h * 0.2f, center = Offset(px, h * 0.35f))
    drawCircle(Color.White, radius = h * 0.08f, center = Offset(px, h * 0.35f))
    drawPath(Path().apply { moveTo(px - h * 0.17f, h * 0.45f); lineTo(px, h * 0.85f); lineTo(px + h * 0.17f, h * 0.45f); close() }, Color(0xFF22C55E))
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawRoadIcon() {
    val h = size.height
    val w = h * 2.2f
    drawPath(Path().apply { moveTo(w * 0.42f, 0f); lineTo(w * 0.58f, 0f); lineTo(w * 0.95f, h); lineTo(w * 0.05f, h); close() }, Color(0xFF4B5563))
    for (k in 0 until 4) {
        val t0 = k / 4f + 0.05f
        val t1 = t0 + 0.12f
        drawLine(Color.White, Offset(w * 0.5f, h * t0), Offset(w * 0.5f, h * t1), strokeWidth = 2f + t0 * 4f)
    }
    drawRoundRect(Color(0xFFEF4444), Offset(w * 0.56f, h * 0.55f), Size(h * 0.3f, h * 0.36f), CornerRadius(4f))
}


/** The live town behind the menus. */
@Composable
internal fun Showcase(vm: CityViewModel, modifier: Modifier, hd: Boolean = false) {
    val skins = rememberCarSkins()
    val renderer = remember { CityRenderer(skins) }
    val sim = remember(vm) { vm.showcase() }
    val start = remember { System.nanoTime() }
    var hdFailed by remember { mutableStateOf(false) }
    if (hd && Filament3D.available(LocalContext.current) && !hdFailed) {
        // The town in 3D at dusk, the camera circling high above it.
        FilamentSurface(
            key = Unit,
            create = { ctx -> CityDriveStage(ctx, { sim }, { CityView.Chase }, TimeOfDay.Dusk, CityCar.Gt, null, showcase = true) },
            onFailed = { hdFailed = true },
            modifier = modifier,
        )
        return
    }
    Canvas(modifier) {
        vm.frame.longValue
        val now = System.nanoTime()
        val angle = ((now - start) / 1e9f) * 0.045f + 0.6f
        with(renderer) { renderShowcase(sim, angle, now) }
    }
}

// ---------------------------------------------------------------- Mission list

@Composable
internal fun CityMissionList(vm: CityViewModel, accent: Color, onBack: () -> Unit, onHelp: () -> Unit, onPlay: (Int) -> Unit) {
    val progress by vm.progress.collectAsStateLifecycle()
    val p = progress ?: CityProgress()
    CappedFont {
        Box(Modifier.fillMaxSize().background(Color(0xFF0B0F17))) {
            Showcase(vm, Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Color(0xB3000000)))
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    GlassIcon("Back", onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = Color.White, modifier = Modifier.size(22.dp)) }
                    Text("CITY MISSIONS", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp, modifier = Modifier.padding(start = 8.dp).weight(1f))
                    StarChip(p.totalStars, CityMissions.all.size * 3, accent)
                    Spacer(Modifier.width(6.dp))
                    CoinChip(p.coins, accent)
                    GlassIcon("How to play", onHelp) { Text("?", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
                }
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(132.dp),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize().testTag("city_missions"),
                ) {
                    items(CityMissions.all, key = { it.number }) { m ->
                        MissionTile(m, p.starsFor(m.number), p.unlocked(m.number), accent) { onPlay(m.number) }
                    }
                }
            }
        }
    }
}

@Composable
private fun MissionTile(m: Mission, stars: Int, open: Boolean, accent: Color, onClick: () -> Unit) {
    val kind = when (m.goal) { Goal.Park -> "PARK"; Goal.Tour -> "TOUR"; Goal.Reach -> "DRIVE" }
    Surface(
        onClick = onClick,
        enabled = open,
        shape = RoundedCornerShape(8.dp),
        color = Color.Transparent,
        modifier = Modifier
            .heightIn(min = 104.dp)
            .glass(if (open) accent else Color.Gray, base = if (open) Color(0xD9141B27) else Color(0xB30B0F17))
            .testTag("city_mission_${m.number}")
            .semantics {
                stateDescription = if (!open) "Locked" else if (stars > 0) "$stars of 3 stars" else "Not done yet"
            },
    ) {
        Column(Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(m.number.toString(), style = NumberStyle.copy(fontFamily = Inter, fontSize = 24.sp, fontWeight = FontWeight.Black, color = if (open) Color.White else Color.White.copy(alpha = 0.4f)))
                Spacer(Modifier.weight(1f))
                Text(
                    kind + if (m.time != TimeOfDay.Day) " · ${m.time.label.uppercase()}" else "",
                    color = if (open) accent else Color.White.copy(alpha = 0.35f), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
                )
            }
            Text(m.title, color = Color.White.copy(alpha = if (open) 0.95f else 0.45f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            if (open) {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) { repeat(3) { StarIcon(it < stars, 18) } }
            } else {
                Icon(Icons.Filled.Lock, contentDescription = null, tint = Color.White.copy(alpha = 0.45f), modifier = Modifier.size(18.dp))
            }
        }
    }
}

// ---------------------------------------------------------------- Garage

@Composable
internal fun CityGarageScreen(vm: CityViewModel, accent: Color, hd: Boolean = false, onBack: () -> Unit) {
    val progress by vm.progress.collectAsStateLifecycle()
    val p = progress ?: CityProgress()
    var shown by remember { mutableStateOf(p.car) }
    val skins = rememberCarSkins()
    val renderer = remember { CityRenderer(skins) }
    val start = remember { System.nanoTime() }
    var hdFailed by remember { mutableStateOf(false) }
    CappedFont {
        Row(Modifier.fillMaxSize().background(Color(0xFF0B0F17)).testTag("city_garage")) {
            Box(Modifier.weight(1f).fillMaxHeight()) {
                val standModifier = Modifier.fillMaxSize().semantics { contentDescription = "${shown.label}, turning on the stand" }
                if (hd && Filament3D.available(LocalContext.current) && !hdFailed) {
                    // The car in 3D, as it drives.
                    val carNow by rememberUpdatedState(shown)
                    FilamentSurface(
                        key = Unit,
                        create = { ctx -> CityGarageStage(ctx, skins) { carNow } },
                        onFailed = { hdFailed = true },
                        modifier = standModifier,
                    )
                } else {
                    Canvas(standModifier) {
                        vm.frame.longValue
                        val angle = ((System.nanoTime() - start) / 1e9f) * 0.5f + 2.3f
                        with(renderer) { renderCarPreview(shown, angle) }
                    }
                }
                Row(Modifier.align(Alignment.TopStart).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    GlassIcon("Back", onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = Color.White, modifier = Modifier.size(22.dp)) }
                    Text("GARAGE", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp, modifier = Modifier.padding(start = 8.dp))
                }
                Column(Modifier.align(Alignment.BottomStart).padding(12.dp)) {
                    Text(shown.label, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                    val spec = CarSpec.of(shown, p.levels(shown))
                    StatBar("Top speed", spec.topSpeed / 56f, "${(spec.topSpeed * 3.6f).toInt()} km/h")
                    StatBar("Pick-up", spec.acceleration / 9f, null)
                    StatBar("Brakes", spec.braking / 13.5f, null)
                    StatBar("Grip", spec.handling / 1.45f, null)
                    StatBar("Economy", (1.5f - spec.thirst) / 0.9f, null)
                    StatBar("Toughness", (1.5f - spec.toughness) / 1f, null)
                }
            }
            Column(
                Modifier.weight(1.05f).fillMaxHeight().background(Color(0xFF111723)).verticalScroll(rememberScrollState()).padding(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Cars", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.weight(1f))
                    CoinChip(p.coins, accent)
                }
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CityCar.entries.forEach { car ->
                        val on = car == shown
                        Surface(
                            onClick = { shown = car },
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xFF1F2733),
                            border = BorderStroke(if (on) 2.dp else 1.dp, if (on) Gold else Color.White.copy(alpha = 0.15f)),
                            modifier = Modifier.width(92.dp).testTag("city_car_${car.name}"),
                        ) {
                            Column(Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Image(painterResource(Pictures3D.of(car)), contentDescription = null, modifier = Modifier.width(80.dp).height(38.dp))
                                Text(car.label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                Text(
                                    when {
                                        car == p.car -> "DRIVING"
                                        car in p.owned -> "OWNED"
                                        else -> "${car.price}"
                                    },
                                    color = if (car == p.car) Color(0xFF4ADE80) else if (car in p.owned) Color.White.copy(alpha = 0.6f) else Gold,
                                    fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                val owned = shown in p.owned
                val canBuy = p.canBuy(shown)
                Button(
                    onClick = { if (owned) vm.select(shown) else vm.buy(shown) },
                    enabled = (owned && p.car != shown) || canBuy,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccentColor()),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("city_buy"),
                ) {
                    Text(
                        when {
                            p.car == shown -> "You're driving this"
                            owned -> "Drive this car"
                            canBuy -> "Buy for ${shown.price} coins"
                            else -> "Needs ${shown.price} coins"
                        },
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text("Upgrades", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                Upgrade.entries.forEach { u ->
                    val level = p.levels(shown)[u] ?: 0
                    val cost = p.upgradeCost(shown, u)
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(u.label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(u.effect, color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
                            Row(Modifier.padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                repeat(Upgrade.MAX) { k ->
                                    Box(Modifier.size(width = 18.dp, height = 5.dp).clip(RoundedCornerShape(2.dp)).background(if (k < level) accent else Color.White.copy(alpha = 0.18f)))
                                }
                            }
                        }
                        OutlinedButton(
                            onClick = { vm.upgrade(shown, u) },
                            enabled = owned && cost != null && p.coins >= cost,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.3f)),
                            modifier = Modifier.heightIn(min = 44.dp).testTag("city_upgrade_${u.name}"),
                        ) {
                            Text(if (cost == null) "MAX" else "$cost", color = if (cost == null) Color(0xFF4ADE80) else Gold, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                if (!owned) Text("Buy this car to upgrade it.", color = Color.White.copy(alpha = 0.55f), fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}

@Composable
private fun StatBar(label: String, value: Float, text: String?) {
    Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.White.copy(alpha = 0.75f), fontSize = 11.sp, modifier = Modifier.width(74.dp))
        Box(Modifier.width(110.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.15f))) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(value.coerceIn(0.05f, 1f)).background(Brush.horizontalGradient(listOf(Color(0xFF38BDF8), Color(0xFF4ADE80)))))
        }
        if (text != null) Text(text, color = Color.White.copy(alpha = 0.75f), fontSize = 11.sp, modifier = Modifier.padding(start = 6.dp))
    }
}

// ---------------------------------------------------------------- The drive

@Composable
internal fun CityDrive(
    vm: CityViewModel,
    settings: CitySettings,
    accent: Color,
    tiltAvailable: Boolean,
    dialogOpen: Boolean,
    onBack: () -> Unit,
    onAskRestart: () -> Unit,
    onHelp: () -> Unit,
    onSettings: () -> Unit,
    onCamera: () -> Unit,
    onMissions: () -> Unit,
    onNext: (Int) -> Unit,
) {
    val hud by vm.hud.collectAsStateLifecycle()
    val sim = vm.sim ?: return
    val skins = rememberCarSkins()
    val renderer = remember(sim) { CityRenderer(skins) }
    // 3D unless it is turned off, cannot start here, or has failed during this mission.
    var hdFailed by remember(sim) { mutableStateOf(false) }
    val hd = settings.graphics == RacerGraphics.HD && Filament3D.available(LocalContext.current) && !hdFailed
    val tilt = settings.steering == CitySteering.Tilt && tiltAvailable
    CityTilt(active = tilt && hud.status == CityStatus.Running && !dialogOpen, speed = settings.tiltSpeed, onTilt = vm::tilt)
    val unit = settings.units
    val speedShown = (hud.speed * unit.factor).toInt()
    val description = "City Missions. Mission ${hud.mission}, $speedShown ${if (unit == SpeedUnit.Kmh) "kilometres an hour" else "miles an hour"}, " +
        "gear ${if (hud.gear == Gear.Drive) "drive" else "reverse"}, ${hud.distance} metres to the target, fuel ${hud.fuel}%, damage ${hud.damage}%, " +
        "${settings.view.label.lowercase()} view." + when (hud.status) {
            CityStatus.Ready -> " Press Start to begin."
            CityStatus.Paused -> " Paused."
            CityStatus.Won -> " Mission complete."
            CityStatus.Failed -> " Mission failed."
            else -> ""
        }
    CappedFont {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            val viewModifier = Modifier.fillMaxSize().testTag("city_view").semantics { contentDescription = description }
            if (hd) {
                CityDrive3D(sim, settings.view, skins, onFailed = { hdFailed = true }, modifier = viewModifier)
            } else {
                Canvas(viewModifier) {
                    vm.frame.longValue
                    with(renderer) { render(sim, settings.view, sim.mission.time, System.nanoTime()) }
                }
            }
            DriveHud(vm, sim, hud, settings, accent, speedShown, onBack, onAskRestart, onHelp, onSettings, onCamera)

            val driving = hud.status == CityStatus.Running
            if (hud.status == CityStatus.Running || hud.status == CityStatus.Ready || hud.status == CityStatus.Paused) {
                Box(Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 8.dp)) {
                    when {
                        settings.steering == CitySteering.Buttons -> SteerButtons(vm)
                        tilt -> TiltBadge()
                        else -> SteeringWheel(vm, sim, enabled = driving)
                    }
                }
                Row(
                    Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    GearLever(hud.gear, accent, vm::toggleGear)
                    var braking by remember { mutableStateOf(false) }
                    var gassing by remember { mutableStateOf(false) }
                    Pedal("BRAKE", "city_brake", "Brake, hold to slow down", 92, 78, braking, Color(0xFFE5484D)) { braking = it; vm.brake(it) }
                    Pedal("GAS", "city_gas", "Gas, hold to drive", 76, 116, gassing, Color(0xFF34D399)) { gassing = it; vm.gas(it) }
                }
            }
            when (hud.status) {
                CityStatus.Ready, CityStatus.Paused -> BriefPanel(sim, hud, accent, tilt, vm::start, onMissions, Modifier.align(Alignment.Center))
                CityStatus.Won, CityStatus.Failed -> hud.result?.let { r ->
                    ResultPanel(sim, r, hud, accent, onRetry = vm::restart, onMissions = onMissions, onNext = onNext, Modifier.align(Alignment.Center))
                }
                else -> Unit
            }
        }
    }
}

@Composable
private fun BoxScope.DriveHud(
    vm: CityViewModel,
    sim: CitySim,
    hud: CityHud,
    settings: CitySettings,
    accent: Color,
    speedShown: Int,
    onBack: () -> Unit,
    onAskRestart: () -> Unit,
    onHelp: () -> Unit,
    onSettings: () -> Unit,
    onCamera: () -> Unit,
) {
    // Left: buttons, then the clock, fuel and damage.
    Column(Modifier.align(Alignment.TopStart).padding(start = 6.dp, top = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlassIcon("Back to missions", onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = Color.White, modifier = Modifier.size(22.dp)) }
            if (hud.status == CityStatus.Running) {
                GlassIcon("Pause", vm::pause) { Icon(AkaIcons.Pause, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
            }
            GlassIcon("Restart", onAskRestart) { Icon(Icons.Filled.Refresh, null, tint = Color.White, modifier = Modifier.size(20.dp)) }
            GlassIcon("How to play", onHelp) { Text("?", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
        }
        Column(Modifier.padding(start = 6.dp, top = 2.dp).width(150.dp).glass(accent).padding(horizontal = 10.dp, vertical = 6.dp)) {
            val t = hud.timeLeft
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("TIME", color = Color.White.copy(alpha = 0.6f), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.weight(1f))
                Text(
                    "%d:%02d".format(t / 60, t % 60),
                    style = NumberStyle.copy(fontFamily = Inter, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = if (t <= 10 && hud.status == CityStatus.Running) Color(0xFFFF6B6B) else Color.White),
                )
            }
            HudBar("FUEL", hud.fuel / 100f, if (hud.fuel <= 15) Color(0xFFFF6B6B) else Color(0xFFFACC15))
            HudBar("DAMAGE", hud.damage / 100f, Color(0xFFF97316), empty = true)
        }
    }

    // Middle: where to go.
    Column(Modifier.align(Alignment.TopCenter).padding(top = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.glass(accent).padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(26.dp).semantics { contentDescription = "Direction to the target" }) {
                vm.frame.longValue
                val b = CityViewModel.bearing(sim)
                rotate(b * 180f / kotlin.math.PI.toFloat()) {
                    val w = size.width
                    val p = Path().apply { moveTo(w / 2, 0f); lineTo(w * 0.92f, w * 0.78f); lineTo(w / 2, w * 0.6f); lineTo(w * 0.08f, w * 0.78f); close() }
                    drawPath(p, Color(0xFF4ADE80))
                }
            }
            Spacer(Modifier.width(8.dp))
            Column {
                Text(objective(sim, hud), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text("${hud.distance} m", color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp)
            }
        }
        val warn = hud.warning
        if (warn != null && hud.status == CityStatus.Running) {
            Text(
                warn.uppercase(), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp,
                modifier = Modifier.padding(top = 8.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xCCDC2626)).padding(horizontal = 12.dp, vertical = 4.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        } else if (hud.holding && hud.status == CityStatus.Running) {
            Text(
                if (sim.mission.goal == Goal.Park) "PARKED — HOLD STILL" else "STOP HERE", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Black,
                modifier = Modifier.padding(top = 8.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xCC16A34A)).padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
    }

    // Right: speed, camera, settings and the map.
    Column(Modifier.align(Alignment.TopEnd).padding(end = 6.dp, top = 4.dp), horizontalAlignment = Alignment.End) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.glass(accent).padding(horizontal = 12.dp, vertical = 2.dp), horizontalAlignment = Alignment.End) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        if (hud.gear == Gear.Reverse) "R " else "",
                        color = Color(0xFFF97316), fontSize = 16.sp, fontWeight = FontWeight.Black,
                    )
                    Text(speedShown.toString(), style = NumberStyle.copy(fontFamily = Inter, fontSize = 28.sp, lineHeight = 30.sp, fontWeight = FontWeight.ExtraBold, color = Color.White))
                }
                Text(settings.units.label, color = accent, fontSize = 10.sp, lineHeight = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
            }
            GlassIcon(if (settings.view == CityView.Cockpit) "Switch to chase camera" else "Switch to cockpit camera", onCamera) {
                Canvas(Modifier.size(20.dp)) {
                    val w = size.width
                    drawRoundRect(Color.White, Offset(0f, w * 0.28f), Size(w * 0.7f, w * 0.5f), CornerRadius(w * 0.1f))
                    drawPath(Path().apply { moveTo(w * 0.72f, w * 0.53f); lineTo(w, w * 0.3f); lineTo(w, w * 0.76f); close() }, Color.White)
                }
            }
            GlassIcon("Game settings", onSettings) { Icon(Icons.Filled.Settings, null, tint = Color.White, modifier = Modifier.size(20.dp)) }
        }
        if (settings.minimap) MiniMap(vm, sim, Modifier.padding(top = 6.dp).size(112.dp))
    }
}

private fun objective(sim: CitySim, hud: CityHud): String = when (sim.mission.goal) {
    Goal.Park -> "Park in the yellow bay"
    Goal.Reach -> "Stop in the green circle"
    Goal.Tour -> if (sim.currentSpot?.stop == false) "Gate ${hud.gate} of ${hud.gates}" else "Stop in the green circle"
}

@Composable
private fun HudBar(label: String, value: Float, color: Color, empty: Boolean = false) {
    Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.White.copy(alpha = 0.6f), fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, modifier = Modifier.width(52.dp))
        Box(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.15f))) {
            val v = value.coerceIn(0f, 1f)
            if (v > 0f || !empty) Box(Modifier.fillMaxHeight().fillMaxWidth(v).background(color))
        }
    }
}

/** A small map that turns with you: you're the arrow in the middle, facing up. */
@Composable
private fun MiniMap(vm: CityViewModel, sim: CitySim, modifier: Modifier) {
    Canvas(modifier.clip(CircleShape).background(Color(0xCC0B1220)).border(2.dp, Color.White.copy(alpha = 0.25f), CircleShape).testTag("city_minimap")) {
        vm.frame.longValue
        val r = size.minDimension / 2
        val c = Offset(size.width / 2, size.height / 2)
        val k = r / 95f
        val h = sim.heading
        fun map(x: Float, y: Float): Offset {
            val dx = x - sim.x
            val dy = y - sim.y
            // Rotate so the heading points up the screen.
            val rx = dx * cos(h) - dy * sin(h)
            val ry = dx * sin(h) + dy * cos(h)
            return Offset(c.x + rx * k, c.y - ry * k)
        }
        // Blocks.
        for (b in CityMap.blocks) {
            val col = when (b.kind) {
                CityMap.BlockKind.Buildings -> Color(0xFF3A4252)
                CityMap.BlockKind.Park -> Color(0xFF2F5A2A)
                CityMap.BlockKind.CarPark -> Color(0xFF2A303B)
            }
            val p = Path()
            val a = map(b.x0, b.y0); val bb = map(b.x1, b.y0); val cc = map(b.x1, b.y1); val d = map(b.x0, b.y1)
            p.moveTo(a.x, a.y); p.lineTo(bb.x, bb.y); p.lineTo(cc.x, cc.y); p.lineTo(d.x, d.y); p.close()
            drawPath(p, col)
        }
        // Traffic.
        for (t in sim.traffic) {
            val o = map(t.x, t.y)
            if ((o - c).getDistance() < r) drawCircle(Color(0xFF94A3B8), radius = 2.2f * density / 2.5f + 1f, center = o)
        }
        // The target, pinned to the edge when it's off the map.
        val (tx, ty) = sim.target
        var to = map(tx, ty)
        val off = to - c
        val dist = off.getDistance()
        if (dist > r - 6f) to = c + off * ((r - 6f) / dist)
        drawCircle(Color(0xFF22C55E), radius = 5f * density / 2.5f + 2f, center = to)
        drawCircle(Color.White, radius = 2f * density / 2.5f + 1f, center = to)
        // You.
        val s = 6f * density / 2.5f + 3f
        drawPath(Path().apply { moveTo(c.x, c.y - s * 1.3f); lineTo(c.x + s, c.y + s); lineTo(c.x, c.y + s * 0.45f); lineTo(c.x - s, c.y + s); close() }, Color(0xFFFACC15))
    }
}

/** The steering wheel: put a finger on it and turn. It turns back to the middle when you let go. */
@Composable
private fun SteeringWheel(vm: CityViewModel, sim: CitySim, enabled: Boolean) {
    val en by rememberUpdatedState(enabled)
    Box(
        Modifier
            .size(150.dp)
            .testTag("city_wheel")
            .semantics { contentDescription = "Steering wheel, turn with your finger"; role = Role.Button }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val c = Offset(size.width / 2f, size.height / 2f)
                    fun angleOf(p: Offset) = atan2(p.x - c.x, -(p.y - c.y))
                    var last = angleOf(down.position)
                    // Degrees the wheel is turned, starting from where it is now.
                    var turned = sim.steer * LOCK
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        val a = angleOf(change.position)
                        var d = a - last
                        if (d > PI) d -= (2 * PI).toFloat()
                        if (d < -PI) d += (2 * PI).toFloat()
                        last = a
                        // Near the middle the angle jumps about, so ignore it there.
                        if ((change.position - c).getDistance() > size.width * 0.12f) {
                            turned = (turned + d * 180f / PI.toFloat()).coerceIn(-LOCK, LOCK)
                            if (en) vm.wheel(turned / LOCK)
                        }
                        change.consume()
                    }
                    vm.releaseWheel()
                }
            },
    ) {
        Canvas(Modifier.matchParentSize()) {
            vm.frame.longValue
            val r = size.minDimension / 2
            val c = center
            rotate(sim.steer * LOCK, c) {
                drawCircle(Color(0x66000000), radius = r, center = c + Offset(0f, 4f))
                drawCircle(Color(0xFF1C1F24), radius = r * 0.96f, center = c, style = Stroke(r * 0.2f))
                drawCircle(Color(0xFF3A3F47), radius = r * 0.96f, center = c, style = Stroke(r * 0.06f))
                // Spokes.
                for (a in floatArrayOf(-90f, 90f, 180f)) {
                    val rad = a * PI.toFloat() / 180f
                    drawLine(Color(0xFF25292F), c, c + Offset(cos(rad) * r * 0.86f, sin(rad) * r * 0.86f), strokeWidth = r * 0.16f, cap = StrokeCap.Round)
                }
                drawCircle(Color(0xFF2B3038), radius = r * 0.3f, center = c)
                drawCircle(Color(0xFF4B515B), radius = r * 0.3f, center = c, style = Stroke(r * 0.04f))
                // A marker at the top, so you can see how far it's turned.
                drawLine(Color(0xFFFACC15), c + Offset(0f, -r * 1.05f), c + Offset(0f, -r * 0.87f), strokeWidth = r * 0.08f, cap = StrokeCap.Round)
            }
        }
    }
}

/** Degrees the steering wheel turns each way. */
private const val LOCK = 220f

@Composable
private fun SteerButtons(vm: CityViewModel) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        for (dir in listOf(-1f, 1f)) {
            var down by remember { mutableStateOf(false) }
            Box(
                Modifier
                    .size(76.dp)
                    .clip(CircleShape)
                    .background(if (down) Color(0xCC2B3445) else Color(0x80101620))
                    .border(2.dp, Color.White.copy(alpha = if (down) 0.5f else 0.22f), CircleShape)
                    .testTag(if (dir < 0) "city_left" else "city_right")
                    .semantics { contentDescription = if (dir < 0) "Steer left, hold" else "Steer right, hold"; role = Role.Button }
                    .pointerInput(dir) {
                        awaitEachGesture {
                            awaitFirstDown()
                            down = true
                            vm.steerButton(dir)
                            waitForUpOrCancellation()
                            down = false
                            vm.steerButton(0f)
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
private fun TiltBadge() {
    Text(
        "TILT TO STEER", color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Glass).padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

/** The gear lever: D to drive forwards, R to back up. */
@Composable
private fun GearLever(gear: Gear, accent: Color, onToggle: () -> Unit) {
    val reverse = gear == Gear.Reverse
    Column(
        Modifier
            .width(54.dp)
            .height(104.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xB3101620))
            .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(8.dp))
            .clickable(role = Role.Switch, onClick = onToggle)
            .testTag("city_gear")
            .semantics { contentDescription = "Gear"; stateDescription = if (reverse) "Reverse" else "Drive" },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly,
    ) {
        Text("R", color = if (reverse) Color(0xFFF97316) else Color.White.copy(alpha = 0.35f), fontSize = 20.sp, fontWeight = FontWeight.Black)
        Box(Modifier.width(6.dp).height(18.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.25f)))
        Text("D", color = if (!reverse) Color(0xFF4ADE80) else Color.White.copy(alpha = 0.35f), fontSize = 20.sp, fontWeight = FontWeight.Black)
    }
}

@Composable
private fun BriefPanel(sim: CitySim, hud: CityHud, accent: Color, tilt: Boolean, onStart: () -> Unit, onMissions: () -> Unit, modifier: Modifier) {
    val m = sim.mission
    val paused = hud.status == CityStatus.Paused
    Column(
        modifier
            .widthIn(max = 400.dp)
            .padding(12.dp)
            .glass(accent, base = Panel)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            if (paused) "PAUSED" else "MISSION ${m.number}" + if (m.time != TimeOfDay.Day) " · ${m.time.label.uppercase()}" else "",
            color = accent, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp,
        )
        Text(m.title, color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
        if (!paused) {
            Text(m.brief, color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
            Column(Modifier.padding(top = 8.dp)) {
                for (rule in m.rules) Text("•  $rule", color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp)
                Text(
                    if (tilt) "•  Tilt the phone to steer" else "•  Turn the wheel, hold GAS to drive, R to back up",
                    color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp,
                )
            }
        }
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = onMissions, shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, Color.White.copy(alpha = 0.4f)), modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Missions", color = Color.White)
            }
            Button(
                onClick = onStart,
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccentColor()),
                modifier = Modifier.heightIn(min = 48.dp).widthIn(min = 140.dp).testTag("city_start"),
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                Spacer(Modifier.size(6.dp))
                Text(if (paused) "Resume" else "Start", fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun ResultPanel(
    sim: CitySim,
    r: CityResult,
    hud: CityHud,
    accent: Color,
    onRetry: () -> Unit,
    onMissions: () -> Unit,
    onNext: (Int) -> Unit,
    modifier: Modifier,
) {
    val m = sim.mission
    val next = CityMissions.all.firstOrNull { it.number == m.number + 1 }
    Column(
        modifier
            .widthIn(max = 420.dp)
            .padding(12.dp)
            .glass(accent, base = Panel)
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .testTag("city_result")
            .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            if (r.won) "MISSION COMPLETE" else "MISSION FAILED",
            color = if (r.won) Color(0xFF4ADE80) else Color(0xFFFF6B6B), fontSize = 20.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp,
        )
        if (r.won) {
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { repeat(3) { StarIcon(it < r.stars, 34) } }
            Text("+${hud.coins} coins" + if (!hud.firstClear) " (replay)" else "", color = Gold, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
            val lines = buildList {
                add(if (m.fuelStar) "Fuel left: ${r.fuelLeft.toInt()}%" else "Time left: ${r.timeLeft.toInt()} s")
                add(if (r.damage < 1f && r.violations == 0) "Clean drive" else listOfNotNull(
                    if (r.damage >= 1f) "Damage ${r.damage.toInt()}%" else null,
                    if (r.violations > 0) "${r.violations} red light${if (r.violations == 1) "" else "s"}" else null,
                ).joinToString(" · "))
            }
            Text(lines.joinToString("  ·  "), color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 2.dp))
        } else {
            Text(r.reason, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
        }
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = onMissions, shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, Color.White.copy(alpha = 0.4f)), modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Missions", color = Color.White)
            }
            OutlinedButton(onClick = onRetry, shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, Color.White.copy(alpha = 0.4f)), modifier = Modifier.heightIn(min = 48.dp).testTag("city_retry")) {
                Text("Retry", color = Color.White)
            }
            if (r.won && next != null) {
                Button(
                    onClick = { onNext(next.number) },
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccentColor()),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("city_next"),
                ) { Text("Next", fontWeight = FontWeight.Bold) }
            }
        }
    }
}

// ---------------------------------------------------------------- Settings

@Composable
internal fun CitySettingsDialog(
    settings: CitySettings,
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
        SettingSection("City missions")
        SettingChoiceRow(
            "Camera", CityView.entries.map { it.label }, settings.view.ordinal,
            { onSave(CitySettings.VIEW, CityView.entries[it].name) },
            note = if (settings.view == CityView.Cockpit) "From the driver's seat" else "From just behind your car",
        )
        SettingChoiceRow(
            "Steering", CitySteering.entries.map { it.label }, settings.steering.ordinal,
            { onSave(CitySettings.STEERING, CitySteering.entries[it].name) },
            note = when {
                settings.steering == CitySteering.Tilt && !tiltAvailable -> "This phone has no motion sensor, so the wheel is used"
                settings.steering == CitySteering.Tilt -> "Turn the phone like a steering wheel"
                settings.steering == CitySteering.Buttons -> "Hold the arrows to steer"
                else -> "Turn the wheel with your finger; it straightens when you let go"
            },
        )
        if (settings.steering == CitySteering.Tilt && tiltAvailable) {
            SettingChoiceRow("Tilt speed", TiltSpeed.entries.map { it.label }, settings.tiltSpeed.ordinal, { onSave(CitySettings.TILT_SPEED, TiltSpeed.entries[it].name) })
        }
        SettingChoiceRow("Speed", SpeedUnit.entries.map { it.label }, settings.units.ordinal, { onSave(CitySettings.UNITS, SpeedUnit.entries[it].name) })
        SettingChoiceRow("Map", listOf("ON", "OFF"), if (settings.minimap) 0 else 1, { onSave(CitySettings.MINIMAP, if (it == 0) "on" else "off") }, note = "The small map in the corner")
        if (Filament3D.available(LocalContext.current)) {
            SettingChoiceRow(
                "Graphics", RacerGraphics.entries.map { it.label }, settings.graphics.ordinal,
                { onSave(CitySettings.GRAPHICS, RacerGraphics.entries[it].name) },
                note = if (settings.graphics == RacerGraphics.HD) "Full 3D with light and shadow" else "Lighter drawing for older phones",
            )
        }
        SettingSection("Sound")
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

/**
 * Tilt steering: the phone is the wheel. How it's held when the drive starts counts as straight;
 * lowering the right edge steers right, further for a sharper turn.
 */
@Composable
private fun CityTilt(active: Boolean, speed: TiltSpeed, onTilt: (Float) -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val tilt by rememberUpdatedState(onTilt)
    val range = when (speed) { TiltSpeed.Low -> 4.6f; TiltSpeed.Medium -> 3.4f; TiltSpeed.High -> 2.4f }
    val currentRange by rememberUpdatedState(range)
    DisposableEffect(active, context) {
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (!active || manager == null || sensor == null) return@DisposableEffect onDispose { }
        val listener = object : SensorEventListener {
            var g = Float.NaN
            var level = Float.NaN

            fun across(e: SensorEvent) = when (view.display?.rotation) {
                ViewSurface.ROTATION_90 -> -e.values[1]
                ViewSurface.ROTATION_270 -> e.values[1]
                ViewSurface.ROTATION_180 -> -e.values[0]
                else -> e.values[0]
            }

            override fun onSensorChanged(event: SensorEvent) {
                val now = across(event)
                if (level.isNaN()) { g = now; level = now; return }
                g += (now - g) * 0.35f
                val v = (level - g) / currentRange
                // A little dead zone in the middle so straight is easy to hold.
                val shaped = if (abs(v) < 0.06f) 0f else v - 0.06f * kotlin.math.sign(v)
                tilt(shaped.coerceIn(-1f, 1f))
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        onDispose {
            manager.unregisterListener(listener)
            tilt(0f)
        }
    }
}
