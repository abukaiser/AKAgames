package com.akagames.app.games.hd

import android.annotation.SuppressLint
import android.util.Half
import com.akagames.app.games.moto.MotoScene
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.Scene
import com.google.android.filament.Skybox
import com.google.android.filament.Texture
import com.google.android.filament.View
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The places the 3D roads run through. [slots] says which roadside rules (trees, houses, towers,
 * cacti) and far hills a place uses.
 */
internal enum class Scenery(val slots: MotoScene) {
    Countryside(MotoScene.Countryside),
    Snow(MotoScene.Snow),
    CityNight(MotoScene.City),
    Desert(MotoScene.Desert),
    CityDusk(MotoScene.City),
    /** City Missions' town by day. */
    CityDay(MotoScene.City),
    ;

    val isCity get() = slots == MotoScene.City

    /** The far hills' model. */
    val hills get() = "hills_${slots.name.lowercase()}.glb"

    companion object {
        fun of(scene: MotoScene) = when (scene) {
            MotoScene.Countryside -> Countryside
            MotoScene.Snow -> Snow
            MotoScene.City -> CityNight
            MotoScene.Desert -> Desert
        }
    }
}

/** How a scene is lit: its sky, sun, exposure and haze. Colours are sRGB 0xRRGGBB. */
internal class SceneLook(
    val zenith: Int,
    val horizon: Int,
    val ground: Int,
    /** The sun's height above the horizon and its bearing, clockwise from the road's start, in degrees. */
    val sunHeight: Float,
    val sunBearing: Float,
    val sunColor: Int,
    val sunLux: Float,
    val skyIntensity: Float,
    /** Camera exposure, as EV at ISO 100. */
    val ev100: Float,
    val fogDensity: Float,
    val bloom: Float,
    /** Dark enough for headlights, lit windows and a dimmer ground. */
    val night: Boolean,
    val groundTexture: String,
    /** The vehicle's headlight, in candela; and each street lamp's light, in lumens. */
    val headlight: Float,
    val lampLumens: Float,
    val stars: Boolean = false,
) {
    companion object {
        private val looks = HashMap<Scenery, SceneLook>()

        fun of(scene: MotoScene) = of(Scenery.of(scene))

        fun of(scenery: Scenery): SceneLook = looks.getOrPut(scenery) {
            when (scenery) {
                Scenery.Countryside -> SceneLook(
                    0x3D84CF, 0xD3E6F3, 0x557F36, 48f, 140f, 0xFFF4E0, 100_000f, 32_000f, 15f,
                    0.0022f, 0.08f, false, "ground_grass.jpg", 0f, 0f,
                )
                Scenery.Snow -> SceneLook(
                    0x8DA4BE, 0xE6ECF2, 0xDCE3EA, 24f, 200f, 0xFFF0E6, 55_000f, 30_000f, 14.6f,
                    0.0055f, 0.08f, false, "ground_snow.jpg", 0f, 0f,
                )
                Scenery.CityNight -> SceneLook(
                    0x060A17, 0x1F2B4C, 0x262A31, 35f, 60f, 0xAFC4FF, 40f, 300f, 6f,
                    0.003f, 0.22f, true, "ground_pave.jpg", 22_000f, 200_000f, stars = true,
                )
                Scenery.Desert -> SceneLook(
                    0x4C7DBF, 0xF3C994, 0xC99556, 35f, 250f, 0xFFE2B8, 110_000f, 30_000f, 15.2f,
                    0.0018f, 0.08f, false, "ground_sand.jpg", 0f, 0f,
                )
                // A low orange sun ahead, a violet sky above it, and the lamps coming on.
                Scenery.CityDusk -> SceneLook(
                    0x2B2D63, 0xF29A6A, 0x2A2C33, 4f, 12f, 0xFFA260, 9_000f, 2_400f, 10.6f,
                    0.0026f, 0.18f, true, "ground_pave.jpg", 14_000f, 60_000f,
                )
                // A bright day, the sun high in the south-east.
                Scenery.CityDay -> SceneLook(
                    0x4F9BDB, 0xCFE6F5, 0x41454B, 64f, 140f, 0xFFF4E0, 100_000f, 45_000f, 15f,
                    0.0028f, 0.08f, false, "ground_pave.jpg", 0f, 0f,
                )
            }
        }

        fun lin(rgb: Int) = floatArrayOf(
            srgbToLinear(((rgb shr 16) and 0xFF) / 255f),
            srgbToLinear(((rgb shr 8) and 0xFF) / 255f),
            srgbToLinear((rgb and 0xFF) / 255f),
        )

        private fun mixRgb(a: Int, b: Int, t: Float): Int {
            var out = 0
            for (shift in intArrayOf(16, 8, 0)) {
                val x = (a shr shift) and 0xFF
                val y = (b shr shift) and 0xFF
                out = out or ((x + (y - x) * t).toInt().coerceIn(0, 255) shl shift)
            }
            return out
        }

        private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

        /** Light levels mix evenly in stops rather than in lux, so dusk falls smoothly. */
        private fun mixLog(a: Float, b: Float, t: Float) =
            if (a <= 0f || b <= 0f) mix(a, b, t) else exp(ln(a) + (ln(b) - ln(a)) * t)

        /** [a] turning into [b], [t] of the way (0 to 1). */
        fun blend(a: SceneLook, b: SceneLook, t: Float): SceneLook = when {
            t <= 0f || a === b -> a
            t >= 1f -> b
            else -> SceneLook(
                mixRgb(a.zenith, b.zenith, t), mixRgb(a.horizon, b.horizon, t), mixRgb(a.ground, b.ground, t),
                mix(a.sunHeight, b.sunHeight, t), mix(a.sunBearing, b.sunBearing, t), mixRgb(a.sunColor, b.sunColor, t),
                mixLog(a.sunLux, b.sunLux, t), mixLog(a.skyIntensity, b.skyIntensity, t), mix(a.ev100, b.ev100, t),
                mix(a.fogDensity, b.fogDensity, t), mix(a.bloom, b.bloom, t), if (t < 0.5f) a.night else b.night,
                if (t < 0.5f) a.groundTexture else b.groundTexture, mix(a.headlight, b.headlight, t),
                mix(a.lampLumens, b.lampLumens, t), if (t < 0.5f) a.stars else b.stars,
            )
        }
    }
}

/** A look's colours in linear light, with its sky and the glow round the sun. */
private class SkyColors(val look: SceneLook) {
    val zenith = SceneLook.lin(look.zenith)
    val horizon = SceneLook.lin(look.horizon)
    val ground = SceneLook.lin(look.ground)
    val sunColor = SceneLook.lin(look.sunColor)

    /** The sun's direction in the world when the road starts, pointing at the sun (Filament axes). */
    val toSun: FloatArray = run {
        val el = Math.toRadians(look.sunHeight.toDouble())
        val az = Math.toRadians(look.sunBearing.toDouble())
        // Game frame: x right, y ahead, z up. Filament: (x, z, -y).
        val gx = (cos(el) * sin(az)).toFloat()
        val gy = (cos(el) * cos(az)).toFloat()
        val gz = sin(el).toFloat()
        floatArrayOf(gx, gz, -gy)
    }

    /** The sky's colour at height [y] (-1 down to 1 up) away from the sun. */
    fun sky(y: Float): FloatArray {
        if (y < 0f) {
            val t = (-y * 4f).coerceAtMost(1f)
            return FloatArray(3) { horizon[it] * (1 - t) + ground[it] * 0.35f * t }
        }
        val t = y.toDouble().pow(0.55).toFloat()
        return FloatArray(3) { horizon[it] * (1 - t) + zenith[it] * t }
    }

    /** The sky's colour looking along ([x], [y], [z]), Filament axes, with the glow round the sun. */
    fun skyColor(x: Float, y: Float, z: Float, out: FloatArray) {
        val c = sky(y)
        val d = max(0f, x * toSun[0] + y * toSun[1] + z * toSun[2])
        val glow = if (look.night && look.sunHeight > 20f) d.pow(200f) * 0.6f else d.pow(48f) * 0.5f + d.pow(6f) * 0.12f
        for (i in 0 until 3) out[i] = c[i] + sunColor[i] * glow
    }
}

/**
 * The sky and the light from it: the sun, an image-based light made here from the sky's colours
 * (a small cubemap for reflections and a simple sky-above, ground-below irradiance), the haze and
 * the dome the sky is painted on. The world turns as the road bends, so [turn] keeps the sun and
 * the sky still in it.
 *
 * A road that passes from one place into another calls [set] each frame with the two looks and how
 * far it has come between them: the sun, haze and dome follow smoothly, and the sky's light (made
 * once for each place) changes over halfway.
 */
internal class SkyRig(private val engine: Engine, private val scene: Scene, look: SceneLook, background: Int? = null) {
    val sun: Int = EntityManager.get().create()
    private val skybox: Skybox
    private val lights = HashMap<SceneLook, Pair<Texture, IndirectLight>>()
    private var indirect: IndirectLight
    private var colors = SkyColors(look)

    /** The look now, blended between places if the road is passing from one to the next. */
    var look: SceneLook = look
        private set

    /** Bumped whenever [look] changes, so the dome is repainted only then. */
    var version = 0
        private set

    private var lastHeading = 0f
    private var lastShade = 1f

    init {
        LightManager.Builder(LightManager.Type.SUN)
            .color(colors.sunColor[0], colors.sunColor[1], colors.sunColor[2])
            .intensity(look.sunLux)
            .direction(-colors.toSun[0], -colors.toSun[1], -colors.toSun[2])
            .sunAngularRadius(1.2f)
            .castShadows(true)
            .shadowOptions(LightManager.ShadowOptions().apply {
                mapSize = 1024
                shadowCascades = 2
                shadowFar = 70f
                stable = false
                constantBias = 0.002f
                normalBias = 1.2f
            })
            .build(engine, sun)
        scene.addEntity(sun)

        indirect = lightFor(look)
        scene.indirectLight = indirect
        val bg = background?.let { SceneLook.lin(it) } ?: colors.horizon
        skybox = Skybox.Builder().color(bg[0], bg[1], bg[2], 1f).build(engine)
        scene.skybox = skybox
    }

    /** The sky's light for a place, made the first time it is needed. */
    private fun lightFor(look: SceneLook): IndirectLight = lights.getOrPut(look) {
        val c = SkyColors(look)
        val cubemap = buildCubemap(c, 32)
        val sky = c.sky(0.35f)
        val a = FloatArray(3) { (sky[it] + c.ground[it] * 0.35f) / 2f }
        val b = FloatArray(3) { (sky[it] - c.ground[it] * 0.35f) / 2f }
        val sh = FloatArray(27)
        for (k in 0 until 3) {
            sh[k] = a[k]
            sh[3 + k] = b[k]
        }
        cubemap to IndirectLight.Builder()
            .reflections(cubemap)
            .irradiance(3, sh)
            .intensity(look.skyIntensity)
            .build(engine)
    }.second

    /** Makes the light for [looks] now, so that no frame has to wait for it on the way. */
    fun ready(looks: List<SceneLook>) = looks.forEach { lightFor(it) }

    /** Moves the sky [t] of the way from place [a] to place [b]. */
    fun set(a: SceneLook, b: SceneLook, t: Float) {
        val now = SceneLook.blend(a, b, t)
        if (now === look) return
        look = now
        colors = SkyColors(now)
        version++
        val light = lightFor(if (t < 0.5f) a else b)
        if (light !== indirect) {
            indirect = light
            scene.indirectLight = light
        }
        val lm = engine.lightManager
        lm.setColor(lm.getInstance(sun), colors.sunColor[0], colors.sunColor[1], colors.sunColor[2])
        turn(lastHeading, lastShade)
    }

    /** The sky's colour looking along ([x], [y], [z]), Filament axes. */
    fun skyColor(x: Float, y: Float, z: Float, out: FloatArray) = colors.skyColor(x, y, z, out)

    // The half-float bits go straight into the texture buffer, which is what HalfFloat warns about.
    @SuppressLint("HalfFloat")
    private fun buildCubemap(c: SkyColors, size: Int): Texture {
        val levels = 1 + (31 - Integer.numberOfLeadingZeros(size))
        val tex = Texture.Builder()
            .width(size)
            .height(size)
            .levels(levels)
            .sampler(Texture.Sampler.SAMPLER_CUBEMAP)
            .format(Texture.InternalFormat.R11F_G11F_B10F)
            .build(engine)
        // Only the sharp top level is drawn here; Filament blurs it into the rougher levels. (Its
        // Android bridge sizes the buffer of a smaller cubemap level wrongly, so those cannot be
        // uploaded one by one.)
        val faceBytes = size * size * 8
        val buf = ByteBuffer.allocateDirect(faceBytes * 6).order(ByteOrder.nativeOrder())
        val col = FloatArray(3)
        for (face in 0 until 6) {
            for (yy in 0 until size) for (xx in 0 until size) {
                val cx = 2f * (xx + 0.5f) / size - 1f
                val cy = 1f - 2f * (yy + 0.5f) / size
                var dx: Float
                var dy: Float
                var dz: Float
                when (face) {
                    0 -> { dx = 1f; dy = cy; dz = -cx }
                    1 -> { dx = -1f; dy = cy; dz = cx }
                    2 -> { dx = cx; dy = 1f; dz = -cy }
                    3 -> { dx = cx; dy = -1f; dz = cy }
                    4 -> { dx = cx; dy = cy; dz = 1f }
                    else -> { dx = -cx; dy = cy; dz = -1f }
                }
                val l = sqrt(dx * dx + dy * dy + dz * dz)
                c.skyColor(dx / l, dy / l, dz / l, col)
                for (i in 0 until 3) buf.putShort(Half.toHalf(col[i]))
                buf.putShort(Half.toHalf(1f))
            }
        }
        buf.flip()
        val options = Texture.PrefilterOptions().apply {
            sampleCount = 16
            mirror = false
        }
        tex.generatePrefilterMipmap(
            engine,
            Texture.PixelBufferDescriptor(buf, Texture.Format.RGBA, Texture.Type.HALF),
            IntArray(6) { it * faceBytes },
            options,
        )
        return tex
    }

    /**
     * Keeps the sun and sky fixed in the world while the world turns by [heading] (radians, the
     * road's heading from its start) and dims them by [shade] (1 outside, less in a tunnel).
     */
    fun turn(heading: Float, shade: Float) {
        lastHeading = heading
        lastShade = shade
        // World to the vehicle's frame: a turn of +heading about the up axis.
        val c = cos(heading)
        val s = sin(heading)
        val toSun = colors.toSun
        val dx = -toSun[0]
        val dz = -toSun[2]
        val lm = engine.lightManager
        val li = lm.getInstance(sun)
        lm.setDirection(li, c * dx + s * dz, -toSun[1], -s * dx + c * dz)
        lm.setIntensity(li, look.sunLux * shade)
        indirect.setRotation(floatArrayOf(c, 0f, -s, 0f, 1f, 0f, s, 0f, c))
        indirect.intensity = look.skyIntensity * (0.015f + 0.985f * shade)
    }

    /** Sets the haze on [view]. */
    fun fog(view: View) {
        val horizon = colors.horizon
        view.fogOptions = View.FogOptions().apply {
            enabled = true
            distance = 20f
            density = look.fogDensity
            maximumOpacity = if (look.night) 0.9f else 0.85f
            height = 0f
            heightFalloff = 0.004f
            color = floatArrayOf(horizon[0] * 0.95f, horizon[1] * 0.95f, horizon[2] * 0.95f)
            fogColorFromIbl = false
            inScatteringStart = 0f
            inScatteringSize = -1f
            cutOffDistance = Float.POSITIVE_INFINITY
        }
    }

    /** Paints a dome of radius [r] round the origin with the sky's colours, on an unlit material. */
    fun paintDome(mesh: DynamicMesh, r: Float) {
        mesh.begin()
        mesh.normal(0f, 0f, -1f)
        val rings = 14
        val segs = 36
        val c = FloatArray(3)
        val rng = java.util.Random(7)
        fun dir(i: Int, j: Int, out: FloatArray) {
            // Rings from a little below the horizon to the top.
            val el = (-0.12 + (PI / 2 + 0.12) * j / rings)
            val az = 2 * PI * i / segs
            out[0] = (cos(el) * sin(az)).toFloat()
            out[1] = (cos(el) * cos(az)).toFloat()
            out[2] = sin(el).toFloat()
        }
        val p = Array(4) { FloatArray(3) }
        val cc = FloatArray(12)
        for (j in 0 until rings) for (i in 0 until segs) {
            dir(i, j, p[0]); dir(i + 1, j, p[1]); dir(i + 1, j + 1, p[2]); dir(i, j + 1, p[3])
            for (k in 0 until 4) {
                skyColor(p[k][0], p[k][2], -p[k][1], c)
                cc[k * 3] = c[0]; cc[k * 3 + 1] = c[1]; cc[k * 3 + 2] = c[2]
            }
            mesh.cornerColors(cc)
            mesh.quad(
                p[0][0] * r, p[0][1] * r, p[0][2] * r, p[1][0] * r, p[1][1] * r, p[1][2] * r,
                p[2][0] * r, p[2][1] * r, p[2][2] * r, p[3][0] * r, p[3][1] * r, p[3][2] * r,
            )
        }
        if (look.stars) {
            // Small bright squares high in the night sky.
            mesh.color(0.9f, 0.92f, 1f)
            for (k in 0 until 160) {
                val az = rng.nextDouble() * 2 * PI
                val el = 0.12 + rng.nextDouble() * 1.3
                val x = (cos(el) * sin(az)).toFloat() * r * 0.98f
                val y = (cos(el) * cos(az)).toFloat() * r * 0.98f
                val z = sin(el).toFloat() * r * 0.98f
                val sz = r * (0.0012f + rng.nextFloat() * 0.0012f)
                // Facing the centre: spread across two directions at right angles to the line of sight.
                val ax = cos(az).toFloat()
                val ay = -sin(az).toFloat()
                mesh.quad(x - ax * sz, y - ay * sz, z - sz, x + ax * sz, y + ay * sz, z - sz, x + ax * sz, y + ay * sz, z + sz, x - ax * sz, y - ay * sz, z + sz)
            }
        }
        mesh.end()
    }

    fun destroy() {
        scene.remove(sun)
        engine.destroyEntity(sun)
        EntityManager.get().destroy(sun)
        scene.indirectLight = null
        scene.skybox = null
        for ((cubemap, light) in lights.values) {
            engine.destroyIndirectLight(light)
            engine.destroyTexture(cubemap)
        }
        lights.clear()
        engine.destroySkybox(skybox)
    }
}
