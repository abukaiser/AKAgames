package com.akagames.app.games.skypatrol

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.akagames.app.R
import java.lang.ref.WeakReference
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * The aircraft and vehicles of Sky Patrol are 3D models (art/sky3d/jets.py) rendered from above
 * into pictures: planes at five angles of bank, the rest once. Each picture comes with the size
 * of its model in metres, which sets how big it is drawn, and where its engines' nozzles are, so
 * the afterburners can be drawn live.
 */

/** A model's pictures, its size in metres (nose to tail, wingtip to wingtip) and its nozzles (x, y). */
class Sprite(val frames: List<ImageBitmap>, val length: Float, val span: Float, val nozzles: List<Pair<Float, Float>> = emptyList()) {
    /** The picture for a bank of -1 (hard left) to 1 (hard right). */
    fun frame(bank: Float): ImageBitmap = if (frames.size == 1) frames[0] else frames[((bank.coerceIn(-1f, 1f) + 1f) * 2f).roundToInt().coerceIn(0, frames.size - 1)]
}

/** Every picture the game draws, loaded once. */
class SkySprites(
    val planes: Map<SkyPlane, Sprite>,
    val enemies: Map<EnemyKind, Sprite>,
    val bosses: Map<BossType, Sprite>,
    val hulls: Map<GroundKind, Sprite>,
    val turrets: Map<GroundKind, Sprite>,
)

/** The pictures while a screen is using them, so the plane choice in the settings shares the game's. */
private var loaded = WeakReference<SkySprites>(null)

/** The game's pictures: loaded once, on opening, and shared by every part of the screen that draws with them. */
@Composable
fun rememberSkySprites(): SkySprites {
    val resources = LocalContext.current.resources
    return remember(resources) { loaded.get() ?: loadSkySprites(resources).also { loaded = WeakReference(it) } }
}

private fun loadSkySprites(resources: Resources): SkySprites {
    fun frames(vararg ids: Int) = ids.map { ImageBitmap.imageResource(resources, it) }
    // The frame round each model is 6% bigger than the model.
    fun sprite(frames: List<ImageBitmap>, length: Float, span: Float, vararg nozzles: Pair<Float, Float>) = Sprite(frames, length * 1.06f, span * 1.06f, nozzles.toList())
    val falcon = frames(R.drawable.sky3d_falcon_0, R.drawable.sky3d_falcon_1, R.drawable.sky3d_falcon_2, R.drawable.sky3d_falcon_3, R.drawable.sky3d_falcon_4)
    val arrow = frames(R.drawable.sky3d_arrow_0, R.drawable.sky3d_arrow_1, R.drawable.sky3d_arrow_2, R.drawable.sky3d_arrow_3, R.drawable.sky3d_arrow_4)
    val hornet = frames(R.drawable.sky3d_hornet_0, R.drawable.sky3d_hornet_1, R.drawable.sky3d_hornet_2, R.drawable.sky3d_hornet_3, R.drawable.sky3d_hornet_4)
    val scout = frames(R.drawable.sky3d_scout_0, R.drawable.sky3d_scout_1, R.drawable.sky3d_scout_2, R.drawable.sky3d_scout_3, R.drawable.sky3d_scout_4)
    val fighter = frames(R.drawable.sky3d_fighter_0, R.drawable.sky3d_fighter_1, R.drawable.sky3d_fighter_2, R.drawable.sky3d_fighter_3, R.drawable.sky3d_fighter_4)
    val bomber = frames(R.drawable.sky3d_bomber_0, R.drawable.sky3d_bomber_1, R.drawable.sky3d_bomber_2, R.drawable.sky3d_bomber_3, R.drawable.sky3d_bomber_4)
    val bosses = frames(R.drawable.sky3d_boss_wing, R.drawable.sky3d_boss_fortress, R.drawable.sky3d_boss_ship, R.drawable.sky3d_boss_tilt)
    val hulls = frames(R.drawable.sky3d_tank, R.drawable.sky3d_flak, R.drawable.sky3d_sam, R.drawable.sky3d_boat)
    val tops = frames(R.drawable.sky3d_tank_top, R.drawable.sky3d_flak_top, R.drawable.sky3d_sam_top, R.drawable.sky3d_boat_top)
    return SkySprites(
        planes = mapOf(
            SkyPlane.Falcon to sprite(falcon, 16f, 10.4f, 0f to -7.9f),
            SkyPlane.Arrow to sprite(arrow, 18.8f, 13.6f, -0.65f to -9.4f, 0.65f to -9.4f),
            SkyPlane.Hornet to sprite(hornet, 17.6f, 13f, -0.55f to -9.05f, 0.55f to -9.05f),
        ),
        enemies = mapOf(
            EnemyKind.Scout to sprite(scout, 14.4f, 7.4f, 0f to -7.1f),
            EnemyKind.Fighter to sprite(fighter, 21.8f, 15f, -1.4f to -10.6f, 1.4f to -10.6f),
            EnemyKind.Bomber to sprite(bomber, 40f, 34f),
        ),
        bosses = mapOf(
            BossType.Bomber to sprite(listOf(bosses[0]), 20f, 52f),
            BossType.Fortress to sprite(listOf(bosses[1]), 30f, 40f),
            BossType.Battleship to sprite(listOf(bosses[2]), 136f, 24f),
            BossType.Gunship to sprite(listOf(bosses[3]), 19.4f, 19f),
        ),
        hulls = mapOf(
            GroundKind.Tank to sprite(listOf(hulls[0]), 8.2f, 4.2f),
            GroundKind.Flak to sprite(listOf(hulls[1]), 7.2f, 4.2f),
            GroundKind.Sam to sprite(listOf(hulls[2]), 9.2f, 3f),
            GroundKind.Boat to sprite(listOf(hulls[3]), 24f, 5.4f),
        ),
        turrets = mapOf(
            GroundKind.Tank to sprite(listOf(tops[0]), 18f, 4.2f),
            GroundKind.Flak to sprite(listOf(tops[1]), 12.4f, 4.4f),
            GroundKind.Sam to sprite(listOf(tops[2]), 8f, 3.4f),
            GroundKind.Boat to sprite(listOf(tops[3]), 9.6f, 2.4f),
        ),
    )
}

// ---------------------------------------------------------------- scales: field units a metre

/** How big each kind is drawn: field units to a metre of the model. */
fun planeScale(plane: SkyPlane) = when (plane) {
    SkyPlane.Falcon -> 1.22f
    SkyPlane.Arrow -> 1.05f
    SkyPlane.Hornet -> 1.12f
}
fun enemyScale(kind: EnemyKind) = when (kind) {
    EnemyKind.Scout -> 0.82f
    EnemyKind.Fighter -> 0.6f
    EnemyKind.Bomber -> 0.56f
}
fun groundScale(kind: GroundKind) = when (kind) {
    GroundKind.Boat -> 0.56f
    GroundKind.Sam -> 1.2f
    else -> 1.32f
}

/** The boss's scale: as big as its box allows. */
fun bossScale(sprite: Sprite, type: BossType) = minOf(type.halfW * 2.1f / sprite.span, type.halfH * 2.1f / sprite.length)

/** A long, narrow ship is drawn a little broader than true, to fill more of its box. */
private fun bossWidening(type: BossType) = if (type == BossType.Battleship) 1.6f else 1f

private val ShadowFilter = ColorFilter.tint(Color(0xFF0B1220).copy(alpha = 0.32f), BlendMode.SrcIn)
private val FlashFilter = ColorFilter.tint(Color(0xFFFFF1F2).copy(alpha = 0.55f), BlendMode.SrcAtop)
private val WreckFilter = ColorFilter.tint(Color(0xFF1C1917).copy(alpha = 0.78f), BlendMode.SrcAtop)

/**
 * Draws [image] centred on ([x], [y]) field units, [w] by [h] units, turned by [degrees]
 * (clockwise), with an optional [filter] and [alpha].
 */
private fun DrawScope.picture(image: ImageBitmap, x: Float, y: Float, w: Float, h: Float, k: Float, degrees: Float = 0f, filter: ColorFilter? = null, alpha: Float = 1f) {
    val c = Offset(x * k, y * k)
    val pw = (w * k).roundToInt().coerceAtLeast(1)
    val ph = (h * k).roundToInt().coerceAtLeast(1)
    val draw: DrawScope.() -> Unit = {
        drawImage(image, dstOffset = IntOffset((c.x - pw / 2f).roundToInt(), (c.y - ph / 2f).roundToInt()), dstSize = IntSize(pw, ph), colorFilter = filter, alpha = alpha, filterQuality = FilterQuality.Medium)
    }
    if (degrees == 0f) draw() else rotate(degrees, c) { draw() }
}

/** How far below and to the right a plane's shadow falls, and how much smaller it is: further off for higher planes. */
private const val SHADOW_DX = 4f
private const val SHADOW_DY = 8f

/**
 * A jet at [p] seen from above with its shadow, nose up (or down if [noseDown]), drawn [scale]
 * units a metre and banked by [bank]; [burner] (0..1) is how bright its afterburners burn.
 */
fun DrawScope.drawJet(sprite: Sprite, p: Vec, k: Float, scale: Float, bank: Float, time: Float, noseDown: Boolean = false, alpha: Float = 1f, burner: Float = 0.7f, shadow: Boolean = true, flash: Boolean = false, widen: Float = 1f) {
    val image = sprite.frame(if (noseDown) -bank else bank)
    val w = sprite.span * scale * widen
    val h = sprite.length * scale
    val deg = if (noseDown) 180f else 0f
    if (shadow) picture(image, p.x + SHADOW_DX * scale, p.y + SHADOW_DY * scale, w * 0.86f, h * 0.86f, k, deg, ShadowFilter, alpha)
    // The afterburners, behind the nozzles: flickering cones of blue-white and orange.
    if (burner > 0f) {
        val dir = if (noseDown) -1f else 1f
        for ((i, n) in sprite.nozzles.withIndex()) {
            val x = p.x + n.first * scale * dir * cos(bank * 0.6f)
            val y = p.y - n.second * scale * dir
            val f = (0.75f + 0.25f * abs(sin(time * 41f + i * 1.7f))) * burner
            val len = 3.6f * scale * f
            val r = (if (sprite.nozzles.size == 1) 0.55f else 0.42f) * scale
            val top = Offset((x - r) * k, if (noseDown) (y - len) * k else y * k)
            drawOval(Brush.verticalGradient(if (noseDown) listOf(Color(0x00FB923C), Color(0xCCFB923C)) else listOf(Color(0xCCFB923C), Color(0x00FB923C)), startY = top.y, endY = top.y + len * k), top, Size(r * 2 * k, len * k), alpha = alpha)
            drawOval(Color(0xFFE0F2FE).copy(alpha = 0.9f * alpha), Offset((x - r * 0.5f) * k, if (noseDown) (y - len * 0.45f) * k else y * k), Size(r * k, len * 0.45f * k))
        }
    }
    picture(image, p.x, p.y, w, h, k, deg, if (flash) FlashFilter else null, alpha)
}

/** The player's jet. */
fun DrawScope.drawPlayerJet(sprites: SkySprites, plane: SkyPlane, p: Vec, k: Float, bank: Float, time: Float, alpha: Float = 1f, shadow: Boolean = true) {
    drawJet(sprites.planes.getValue(plane), p, k, planeScale(plane), bank, time, alpha = alpha, burner = 0.85f, shadow = shadow)
}

/** A wingman: a smaller jet of the player's kind. */
fun DrawScope.drawWingmanJet(sprites: SkySprites, plane: SkyPlane, p: Vec, k: Float, bank: Float, time: Float, boosted: Boolean, alpha: Float = 1f) {
    if (boosted) drawCircle(Color(0xFF60A5FA).copy(alpha = 0.22f + 0.1f * sin(time * 9f)), radius = 7.5f * k, center = Offset(p.x * k, p.y * k))
    drawJet(sprites.planes.getValue(plane), p, k, 0.62f, bank, time, alpha = alpha, burner = 0.6f)
}

/** An enemy plane, nose down, banking as it weaves, with a health bar once damaged. */
fun DrawScope.drawEnemyJet(sprites: SkySprites, e: Enemy, k: Float, time: Float) {
    // A weaving fighter banks the way it is turning.
    val bank = if (e.kind == EnemyKind.Fighter) (cos(e.age * 1.8f) * 1.1f).coerceIn(-1f, 1f) else 0f
    drawJet(sprites.enemies.getValue(e.kind), e.pos, k, enemyScale(e.kind), bank, time + e.id, noseDown = true, burner = if (e.kind == EnemyKind.Bomber) 0f else 0.6f)
    if (e.hp < e.maxHp) {
        val w = e.kind.radius * 1.5f * k
        val y = (e.pos.y - e.kind.radius - 2.6f) * k
        drawRect(Color.Black.copy(alpha = 0.45f), Offset(e.pos.x * k - w / 2, y), Size(w, 0.9f * k))
        drawRect(Color(0xFFEF4444), Offset(e.pos.x * k - w / 2, y), Size(w * e.hp / e.maxHp, 0.9f * k))
    }
}

/** The boss, nose down: a flash when hit, fires as it is damaged and spinning rotors on the tilt-rotor. */
fun DrawScope.drawBossSprite(sprites: SkySprites, boss: Boss, k: Float, time: Float) {
    val type = boss.type
    val sprite = sprites.bosses.getValue(type)
    val scale = bossScale(sprite, type)
    val sea = type == BossType.Battleship
    if (sea) {
        // A wake behind the ship (above it on screen) and a bow wave.
        val stern = boss.pos.y - sprite.length * scale / 2
        for (i in 0 until 6) {
            val t = ((time * 1.6f + i / 6f) % 1f)
            drawCircle(Color.White.copy(alpha = 0.32f * (1f - t)), radius = (2.5f + t * 7f) * k, center = Offset(boss.pos.x * k, (stern - t * 22f) * k), style = Stroke(1.1f * k))
        }
        drawCircle(Color.White.copy(alpha = 0.35f), radius = 3f * k, center = Offset(boss.pos.x * k, (boss.pos.y + sprite.length * scale / 2) * k), style = Stroke(1f * k))
    }
    drawJet(sprite, boss.pos, k, scale, 0f, time, noseDown = true, burner = 0f, shadow = !sea, flash = boss.flash > 0f, widen = bossWidening(type))
    if (type == BossType.Gunship) {
        // The two big rotors, a blur with a bright edge.
        for (sx in listOf(-1f, 1f)) {
            val c = Offset((boss.pos.x + sx * 7.4f * scale) * k, (boss.pos.y + 0.3f * scale) * k)
            val r = 7.2f * scale * k
            drawCircle(Color(0xFF1F2937).copy(alpha = 0.28f), r, c)
            drawCircle(Color(0xFFE5E7EB).copy(alpha = 0.35f), r, c, style = Stroke(0.4f * k))
            for (b in 0 until 3) {
                val a = time * 25f * sx + b * 2.094f
                drawLine(Color(0xFF111827).copy(alpha = 0.5f), c, c + Offset(cos(a) * r, sin(a) * r), 0.7f * k)
            }
        }
    }
    if (boss.phase >= 2) {
        val spots = if (boss.phase == 2) listOf(-0.5f to -0.2f, 0.45f to 0.3f) else listOf(-0.5f to -0.2f, 0.45f to 0.3f, 0.1f to -0.55f, -0.3f to 0.5f)
        spots.forEachIndexed { i, (fx, fy) ->
            val c = Offset((boss.pos.x + fx * type.halfW * 0.8f) * k, (boss.pos.y + fy * type.halfH * 0.8f) * k)
            val f = 0.7f + 0.3f * abs(sin(time * 17f + i * 2f))
            drawCircle(Color(0xFF111827).copy(alpha = 0.35f), radius = 3.2f * k, center = c + Offset(0f, -2.5f * k))
            drawCircle(Color(0xFFF97316).copy(alpha = 0.8f), radius = 2f * k * f, center = c)
            drawCircle(Color(0xFFFEF08A), radius = 0.9f * k * f, center = c)
        }
    }
}

/** A vehicle on the ground, its turret turned to its aim; a wreck smokes and burns. */
fun DrawScope.drawGroundUnit(sprites: SkySprites, u: GroundUnit, k: Float, time: Float) {
    val scale = groundScale(u.kind)
    val hull = sprites.hulls.getValue(u.kind)
    val top = sprites.turrets.getValue(u.kind)
    val heading = u.heading * 180f / PI.toFloat()
    val aim = u.aim * 180f / PI.toFloat()
    val wreck = !u.alive
    val fade = if (wreck) (1f - (u.wreck - 6f) / 2f).coerceIn(0f, 1f) else 1f
    if (fade <= 0f) return
    val filter = if (wreck) WreckFilter else null
    // A little shadow to the lower right, as for the planes.
    picture(hull.frame(0f), u.pos.x + 0.5f, u.pos.y + 0.7f, hull.span * scale, hull.length * scale, k, heading, ShadowFilter, fade)
    picture(hull.frame(0f), u.pos.x, u.pos.y, hull.span * scale, hull.length * scale, k, heading, filter, fade)
    // Where the turret sits on the hull, along its heading.
    val forward = when (u.kind) {
        GroundKind.Boat -> 5.5f
        GroundKind.Sam -> -1.5f
        GroundKind.Tank -> -0.3f
        GroundKind.Flak -> 0f
    } * scale
    val tx = u.pos.x + sin(u.heading) * forward
    val ty = u.pos.y - cos(u.heading) * forward
    if (!wreck) {
        picture(top.frame(0f), tx, ty, top.span * scale, top.length * scale, k, aim)
        if (u.hp < u.maxHp) {
            val w = 6f * k
            val y = (u.pos.y + hull.length * scale / 2 + 1f) * k
            drawRect(Color.Black.copy(alpha = 0.45f), Offset(u.pos.x * k - w / 2, y), Size(w, 0.8f * k))
            drawRect(Color(0xFFF59E0B), Offset(u.pos.x * k - w / 2, y), Size(w * u.hp / u.maxHp, 0.8f * k))
        }
        // A boat leaves a wake.
        if (u.kind == GroundKind.Boat) {
            for (i in 0 until 4) {
                val t = ((time * 1.4f + i / 4f) % 1f)
                val back = hull.length * scale / 2 + t * 10f
                drawCircle(Color.White.copy(alpha = 0.3f * (1f - t)), (1.2f + t * 3f) * k, Offset((u.pos.x - sin(u.heading) * back) * k, (u.pos.y + cos(u.heading) * back) * k), style = Stroke(0.6f * k))
            }
        }
    } else {
        // Fire and a column of smoke drifting off.
        val c = Offset(u.pos.x * k, u.pos.y * k)
        val f = 0.7f + 0.3f * abs(sin(time * 15f + u.id))
        for (i in 0 until 4) {
            val t = ((time * 0.8f + i / 4f + u.id * 0.13f) % 1f)
            drawCircle(Color(0xFF292524).copy(alpha = 0.45f * (1f - t) * fade), radius = (1.4f + t * 3.5f) * k, center = c + Offset((t * 4f) * k, -t * 9f * k))
        }
        if (u.wreck < 5f) {
            drawCircle(Color(0xFFF97316).copy(alpha = 0.8f * fade), radius = 1.6f * k * f, center = c)
            drawCircle(Color(0xFFFEF08A).copy(alpha = fade), radius = 0.7f * k * f, center = c)
        }
    }
}

/** A flak shell climbing: a small dark round with a bright tracer behind it. */
fun DrawScope.drawFlakShell(f: FlakShell, k: Float) {
    val c = Offset(f.pos.x * k, f.pos.y * k)
    val len = 0.06f
    drawLine(Color(0xFFFDE68A).copy(alpha = 0.7f), c, c - Offset(f.vel.x * len * k, f.vel.y * len * k), 0.5f * k)
    drawCircle(Color(0xFF292524), radius = 0.9f * k, center = c)
}

/** A tank's or ship's shell: a heavy glowing slug. */
fun DrawScope.drawHeavyShot(s: Shot, k: Float) {
    val c = Offset(s.pos.x * k, s.pos.y * k)
    val angle = kotlin.math.atan2(s.vel.x, -s.vel.y) * 180f / PI.toFloat()
    rotate(angle, c) {
        drawOval(Color(0xFFF59E0B).copy(alpha = 0.35f), Offset(c.x - 1.6f * k, c.y - 2.2f * k), Size(3.2f * k, 5.6f * k))
        drawOval(Color(0xFFB45309), Offset(c.x - 0.8f * k, c.y - 1.4f * k), Size(1.6f * k, 3.2f * k))
        drawOval(Color(0xFFFEF3C7), Offset(c.x - 0.4f * k, c.y - 1.1f * k), Size(0.8f * k, 1.6f * k))
    }
}

/**
 * The special bomb going off, [age] seconds ago, from the player at [from]: a white flash, a
 * shockwave racing out across the field and a pair of strike jets sweeping over.
 */
fun DrawScope.drawBombBlast(sprites: SkySprites, age: Float, from: Vec, height: Float, k: Float, time: Float) {
    if (age >= SkyRules.BOMB_SECONDS) return
    val t = age / SkyRules.BOMB_SECONDS
    val c = Offset(from.x * k, from.y * k)
    if (t < 0.25f) drawRect(Color.White.copy(alpha = 0.7f * (1f - t * 4f)), size = Size(SkyRules.WIDTH * k, height * k))
    for (ring in 0 until 2) {
        val r = (t * 1.6f - ring * 0.12f).coerceAtLeast(0f) * height * k
        if (r > 0f) drawCircle(Color.White.copy(alpha = 0.55f * (1f - t)), radius = r, center = c, style = Stroke((3f - ring) * k))
    }
    drawCircle(Brush.radialGradient(listOf(Color(0x66FDE68A), Color.Transparent), c, (0.2f + t) * height * k), radius = (0.2f + t) * height * k, center = c)
    // The strike jets fly in from the bottom and over the top.
    val y = height + 20f - t * (height + 60f)
    for (x in listOf(30f, 70f)) {
        drawJet(sprites.planes.getValue(SkyPlane.Arrow), Vec(x, y + if (x > 50f) 8f else 0f), k, 0.9f, 0f, time, burner = 1f)
    }
}
