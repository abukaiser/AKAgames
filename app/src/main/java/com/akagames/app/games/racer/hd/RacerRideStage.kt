package com.akagames.app.games.racer.hd

import android.content.Context
import com.akagames.app.games.hd.Mat4
import com.akagames.app.games.hd.Mirror
import com.akagames.app.games.hd.Prop
import com.akagames.app.games.moto.MotoCourse
import com.akagames.app.games.moto.MotoScene
import com.akagames.app.games.hd.RoadStage
import com.akagames.app.games.hd.Scenery
import com.akagames.app.games.hd.emissive
import com.akagames.app.games.racer.DZ
import com.akagames.app.games.racer.LAT
import com.akagames.app.games.racer.ROAD_SCROLL
import com.akagames.app.games.racer.RacerCar
import com.akagames.app.games.racer.RacerRules
import com.akagames.app.games.racer.RacerState
import com.akagames.app.games.racer.RacerStatus
import com.akagames.app.games.racer.RacerView
import com.akagames.app.games.racer.RoadMode
import com.akagames.app.games.racer.RoadScene
import com.akagames.app.games.racer.TrafficPaints
import com.akagames.app.games.racer.Vehicle
import com.akagames.app.games.racer.VehicleKind
import com.akagames.app.games.racer.ruleKm
import com.akagames.app.games.racer.worldAtKm
import com.google.android.filament.Camera
import com.google.android.filament.MaterialInstance
import com.google.android.filament.View
import com.google.android.filament.gltfio.FilamentAsset
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Highway Dash's endless run in 3D: the shared [RoadStage] highway through the countryside, the
 * desert, the snow and the city at dusk, every three kilometres, with the light and the ground
 * blending from one into the next. Your car is seen from the driver's seat, with its dashboard,
 * turning steering wheel and live dials, or from just behind.
 */
internal class RacerRideStage(
    context: Context,
    private val stateNow: () -> RacerState?,
    private val viewNow: () -> RacerView,
    private val car: RacerCar,
) : RoadStage(context) {
    override val sceneries = listOf(Scenery.Countryside, Scenery.Desert, Scenery.Snow, Scenery.CityDusk)
    override fun sceneryAt(s: Float) = sceneryOf(RoadScene.at(ruleKm(s)))
    override fun nextChange(s: Float): Float {
        val next = (floor(ruleKm(s) / RoadScene.KM_PER_SCENE) + 1f) * RoadScene.KM_PER_SCENE
        return worldAtKm(next)
    }
    override val blendLength = worldAtKm(RoadScene.BLEND_KM)
    override fun curvature(s: Float) = com.akagames.app.games.racer.curvature(s)
    override val shoulder = 0.7f
    override val rail get() = 9.9f
    override val headlampHeight = 0.7f

    /** Highway Run's own roadside, on top of the shared scenery: see [extraThings]. */
    override val extraProps = listOf(
        "turbine" to 8, "billboard_0" to 2, "billboard_1" to 2, "billboard_2" to 2, "fence" to 30, "hay" to 8,
        "barn" to 3, "roadsign" to 2, "limit" to 2, "hlamp" to 18,
        // More of the shared trees and rocks, for the rows further back.
        "pine_0" to 18, "pine_1" to 18, "tree_0" to 18, "tree_2" to 16, "bush_0" to 16, "bush_1" to 16,
        "snowpine_0" to 34, "snowpine_1" to 34, "redrock_0" to 16, "redrock_1" to 16, "palm_0" to 8, "palm_1" to 8,
    )

    private lateinit var state: RacerState
    private var viewMode = RacerView.Cockpit

    private lateinit var carAsset: FilamentAsset
    private val parts = HashMap<String, Int>()
    private val rest = HashMap<Int, FloatArray>()
    private var tailLamp: MaterialInstance? = null
    private val headLamps = ArrayList<MaterialInstance>()
    private val carWorld = FloatArray(16)
    private var playerD = 0f
    private var yaw = 0f
    private var followD = Float.NaN
    private var shownSpeed = -1f
    private var shownRevs = 0f
    private var carHidden = false
    private var carBody = IntArray(0)

    /** The rear-view and door mirrors, each with the node on its glass, and those in sight this frame. */
    private val mirrors = ArrayList<Pair<Mirror, Int>>()
    private val shown = ArrayList<View>()
    override val overlays: List<View> get() = shown

    // From the driver's seat the mirrors show the road well behind; from behind the car, no need.
    override val behind get() = if (viewMode == RacerView.Cockpit) 160f else RoadStage.BEHIND
    override val propsBehind get() = if (viewMode == RacerView.Cockpit) 70f else RoadStage.BEHIND

    override fun readFrame(): Boolean {
        state = stateNow() ?: return false
        viewMode = viewNow()
        sp = state.distance * ROAD_SCROLL
        twoWay = state.mode == RoadMode.TwoWay
        crashed = state.status == RacerStatus.Crashed
        playerD = (state.playerX - RacerRules.CENTER_LINE) * LAT
        // Which way the car points: along the road, turned gently towards where it is gliding to. The
        // sideways speed already eases in and out, so the car noses into a lane change and straightens
        // out of it smoothly; half the true angle, and never more than about 8 degrees, so it never swerves.
        val across = if (crashed || state.status != RacerStatus.Running) 0f else state.sideSpeed * LAT
        val heading = (atan2(across, max(state.speed / 3.6f, 8f)) * 0.5f).coerceIn(-MAX_YAW, MAX_YAW)
        yaw += (heading - yaw) * 0.25f
        return true
    }

    override fun setUpPlayer() {
        carAsset = kit.load("player_${car.name.lowercase()}.glb")
        scene.addEntities(carAsset.entities)
        val tm = engine.transformManager
        for (name in listOf("Car", "Dash", "Wheel", "NeedleSpeed", "NeedleRev", "Eye", "BlinkL", "BlinkR")) {
            val e = carAsset.getFirstEntityByName(name)
            if (e != 0) parts[name] = e
        }
        for (name in listOf("Wheel", "NeedleSpeed", "NeedleRev")) {
            val e = parts[name] ?: continue
            rest[e] = tm.getTransform(tm.getInstance(e), FloatArray(16))
        }
        // Your own indicators stay off.
        for (name in listOf("BlinkL", "BlinkR")) parts[name]?.let { scene.remove(it) }
        carBody = carAsset.renderableEntities.filter { carAsset.getName(it) !in setOf("BlinkL", "BlinkR") }.toIntArray()
        // Your own car is not seen in its mirrors.
        for (e in carAsset.renderableEntities) rm.setLayerMask(rm.getInstance(e), Mirror.LAYERS, Mirror.LAYER_OWN)
        view.setVisibleLayers(Mirror.LAYERS, Mirror.LAYERS)
        for (name in listOf("MirrorC", "MirrorL", "MirrorR")) {
            val e = carAsset.getFirstEntityByName(name)
            if (e != 0) mirrors += Mirror(engine, scene, view) to e
        }
        forEachMaterial(carAsset.renderableEntities) { _, _, mi ->
            when (mi.name) {
                "CarTail" -> tailLamp = mi
                "CarHead" -> headLamps += mi
            }
        }
    }

    override fun skyChanged() {
        for ((mirror, _) in mirrors) sky.fog(mirror.view)
    }

    override fun tearDown() {
        shown.clear()
        mirrors.forEach { it.first.destroy() }
        mirrors.clear()
        super.tearDown()
    }

    override fun nightChanged(night: Boolean) {
        for (mi in headLamps) if (night) mi.emissive(6f, 5.6f, 4.8f) else mi.emissive(0.4f, 0.4f, 0.36f)
    }

    // ---------------------------------------------------------------- the roadside

    /** Each wind turbine's rotor and where it rests, found the first time it is placed. */
    private val rotors = HashMap<Prop, Pair<Int, FloatArray>>()

    /** Takes a copy of [name] and stands it at [s], [d], turned [turn] from the road. */
    private fun stand(name: String, s: Float, d: Float, turn: Float, scale: Float = 1f): Prop? {
        val prop = propPools[name]?.take() ?: return null
        put(prop, s, d, turn, scale)
        return prop
    }

    /**
     * Highway Run's roadside beyond the shared slots: rows of trees further back, fences and hay in
     * the fields, barns, wind turbines on the skyline, billboards, highway signs and street lights,
     * and big red rocks out in the desert. All decided by the place and a hash of where they stand,
     * so they are the same each time you pass.
     */
    override fun extraThings() {
        val s0 = sp - propsBehind + 4f
        val s1 = sp + RoadStage.FAR
        val pi = PI.toFloat()
        var k = floor(s0 / STEP).toInt()
        while (k * STEP < s1) {
            val s = k * STEP
            val near = s < sp + NEAR
            val scene = sceneryAt(s).slots
            for (side in intArrayOf(-1, 1)) {
                val h = MotoCourse.hash(k, 911 + side)
                val r = h % 100
                when (scene) {
                    MotoScene.Countryside -> {
                        // Fields fenced off in long runs, with hay bales here and there.
                        if (near && MotoCourse.hash(k / 6, 313 + side) % 3 != 0) stand("fence", s, side * (rail + 2.3f), 0f)
                        if (r < 7) stand("hay", s + 5f, side * (rail + 9f + (h shr 7) % 14), (h shr 3) % 628 / 100f)
                        if (r in 7..8 && k % 3 == 0) stand("barn", s, side * (rail + 30f + (h shr 7) % 20), if (side < 0) pi / 2 else -pi / 2)
                        if (r in 20..69) tree(s + 8f, side * (rail + 22f + (h shr 7) % 26), h, "pine_0", "tree_0", "pine_1", "tree_2", "bush_0", "bush_1")
                    }
                    MotoScene.Snow -> {
                        if (r < 70) tree(s + 6f, side * (rail + 20f + (h shr 7) % 28), h, "snowpine_0", "snowpine_1")
                    }
                    MotoScene.Desert -> {
                        if (r < 22 && k % 2 == 0) stand(if (h % 2 == 0) "redrock_0" else "redrock_1", s, side * (rail + 45f + (h shr 7) % 70), (h shr 3) % 628 / 100f, 3.5f + (h shr 5) % 30 / 10f)
                        if (r in 40..47) stand(if (h % 2 == 0) "palm_0" else "palm_1", s + 4f, side * (rail + 6f + (h shr 7) % 6), (h shr 3) % 628 / 100f)
                    }
                    MotoScene.City -> Unit
                }
                // Street lights along the highway out of town, staggered side to side.
                if (scene != MotoScene.City && near && (k + (if (side > 0) 0 else 2)) % 4 == 0) {
                    stand("hlamp", s, side * (rail + 1.1f), if (side > 0) 0f else pi)
                }
            }
            // Wind turbines on the skyline, in the country and the snow.
            if ((scene == MotoScene.Countryside || scene == MotoScene.Snow) && k % 5 == 0) {
                val h = MotoCourse.hash(k, 977)
                if (h % 100 < 55) {
                    val side = if (h % 2 == 0) -1 else 1
                    stand("turbine", s, side * (90f + (h shr 7) % 120), 0f)?.let { spin(it, k) }
                }
            }
            // A billboard every so often, angled towards you; signs at each kilometre and half.
            if (k % 30 == 12) {
                val h = MotoCourse.hash(k, 733)
                val side = if (h % 2 == 0) -1 else 1
                stand("billboard_${(k / 30) % 3}", s, side * (rail + 7f), side * 0.35f)
            }
            if (k % 50 == 25) stand("roadsign", s, rail + 2.6f, 0f)
            if (k % 25 == 0) stand("limit", s, rail + 1.3f, 0f)
            k++
        }
    }

    /** One of [names] (chosen by [h]) at [s], [d], turned and sized by the hash. */
    private fun tree(s: Float, d: Float, h: Int, vararg names: String) {
        stand(names[(h shr 9) % names.size], s, d, (h shr 3) % 628 / 100f, 0.9f + (h shr 6) % 50 / 100f)
    }

    /** Turns a wind turbine's rotor, each at its own angle. */
    private fun spin(prop: Prop, k: Int) {
        val (rotor, rest) = rotors.getOrPut(prop) {
            val inst = prop.shown.instance
            val e = inst.entities.firstOrNull { inst.asset.getName(it) == "Rotor" } ?: return
            val tm = engine.transformManager
            e to tm.getTransform(tm.getInstance(e), FloatArray(16))
        }
        Mat4.spinZ(m2, clock * 1.3f + k * 0.7f)
        Mat4.multiply(m3, rest, m2)
        val tm = engine.transformManager
        tm.setTransform(tm.getInstance(rotor), m3)
    }

    // ---------------------------------------------------------------- traffic

    override fun placeVehicles() {
        val py = state.playerY
        for (v in state.vehicles) {
            val ahead = (py - v.y) * DZ
            val s = sp + ahead
            val d = (v.x - RacerRules.CENTER_LINE) * LAT
            val blink = when {
                v.targetLane < 0 -> 0
                v.targetLane > v.lane -> if (v.oncoming) -1 else 1
                else -> if (v.oncoming) 1 else -1
            }
            // New traffic appears about 160 m ahead: it grows in over a few metres rather than popping up.
            val grow = ((APPEAR - ahead) / 12f).coerceIn(0.02f, 1f)
            vehicle(
                model(v), s, d, v.oncoming, TrafficPaints[v.color % TrafficPaints.size],
                if (v.kind == VehicleKind.Van) 0.45f else 0f, braking = false, blink = blink,
                scale = grow, fallback = if (v.kind == VehicleKind.Car) "saloon" else null,
            )
        }
    }

    /** Which model a vehicle is drawn with: cars vary by their number, the rest by kind. */
    private fun model(v: Vehicle) = when (v.kind) {
        VehicleKind.Car -> CARS[v.id % CARS.size]
        VehicleKind.Van -> "van"
        VehicleKind.Truck -> "lorry"
        VehicleKind.Bus -> "bus"
    }

    override fun headlamp(): Float {
        val h = at(sp + 1.8f, playerD)
        return h + yaw
    }

    // ---------------------------------------------------------------- your car and the camera

    /** How far round the car has spun since the crash. */
    private fun spin() = if (crashed) min(state.crashAge * 0.9f, 0.5f) * (if (state.lean >= 0f) 1f else -1f) else 0f

    override fun placePlayer(dt: Float) {
        val h = at(sp, playerD) + yaw + spin()
        // A little body roll into the turn.
        Mat4.place(carWorld, px, py, 0f, h, state.lean * 0.035f)
        val tm = engine.transformManager
        tm.setTransform(tm.getInstance(carAsset.root), carWorld)
        // Just after a knock the car flashes (from behind) while nothing can hit it.
        val flashOff = viewMode != RacerView.Cockpit && state.shielded && state.status == RacerStatus.Running &&
            ((state.hitAge * 9f).toInt() % 2 == 1)
        if (flashOff != carHidden) {
            carHidden = flashOff
            if (flashOff) scene.removeEntities(carBody) else scene.addEntities(carBody)
        }

        // The steering wheel follows your steering; the needles ease towards the speed and revs.
        val ease = if (shownSpeed < 0f) 1f else min(1f, dt * 10f)
        shownSpeed += (state.speed - shownSpeed) * ease
        shownRevs += (RacerRules.revs(state.speed, state.gas) - shownRevs) * ease
        turn("Wheel", -state.lean * 1.7f)
        turn("NeedleSpeed", -dial(shownSpeed / RacerRules.BOOST_MAX))
        turn("NeedleRev", -dial(shownRevs))

        tailLamp?.let {
            when {
                crashed -> it.emissive(0f, 0f, 0f)
                state.braking -> it.emissive(6f, 0.3f, 0.2f)
                else -> it.emissive(if (look.night) 1.6f else 0.6f, 0.04f, 0.03f)
            }
        }
    }

    /** A needle's angle, clockwise from straight up, for a dial [t] (0..1) of the way round. */
    private fun dial(t: Float) = (-0.75f + 1.5f * t.coerceIn(0f, 1f)) * PI.toFloat()

    /** Turns part [name] by [angle] about its own z axis (towards the driver: positive is anticlockwise). */
    private fun turn(name: String, angle: Float) {
        val e = parts[name] ?: return
        val r = rest[e] ?: return
        Mat4.spinZ(m2, angle)
        Mat4.multiply(m, r, m2)
        val tm = engine.transformManager
        tm.setTransform(tm.getInstance(e), m)
    }

    override fun placeCamera() {
        val aspect = width.toDouble() / height
        val tm = engine.transformManager
        // Wider at speed, which makes it feel faster.
        val kick = ((state.speed - 90f) / 190f).coerceIn(0f, 1f)
        val shake = if (crashed) max(0f, 1f - state.crashAge / 1.2f) * 0.05f
        else max(0f, 0.5f - state.hitAge) * 0.08f
        val wobble = if (state.status == RacerStatus.Running) state.speed / RacerRules.MAX_SPEED * 0.0025f else 0f
        val jx = (shake + wobble) * sin(clock * 47f)
        val jz = (shake + wobble) * sin(clock * 53f + 1f)
        if (viewMode == RacerView.Cockpit) {
            val eye = parts["Eye"]
            if (eye != null) {
                tm.getWorldTransform(tm.getInstance(eye), m2)
            } else {
                Mat4.place(m2, px, py, 1.1f, 0f)
            }
            val h = at(sp, playerD) + yaw + spin()
            // Looking a little down, so the bonnet, the top of the wheel and the dials are in view.
            Mat4.place(m, m2[12] + jx, -m2[14], m2[13] + jz, h, state.lean * 0.035f, -0.12f)
            camera.setModelMatrix(m)
            camera.setProjection(52.0 + 5.0 * kick, aspect, 0.05, 3000.0, Camera.Fov.VERTICAL)
            // The mirrors show the road behind, from where they are.
            shown.clear()
            for ((mirror, e) in mirrors) {
                tm.getWorldTransform(tm.getInstance(e), m3)
                if (mirror.place(m3, camera, width, height)) shown += mirror.view
            }
        } else {
            shown.clear()
            // From behind and above, following your lane a little lazily.
            if (followD.isNaN() || state.status == RacerStatus.Ready) followD = playerD
            followD += (playerD * 0.85f - followD) * 0.12f
            val back = if (crashed) 8.2f + min(state.crashAge, 2f) * 1.5f else 8.2f
            val up = if (crashed) 2.35f + min(state.crashAge, 2f) * 0.5f else 2.35f
            val h = at(sp - back, followD)
            Mat4.place(m, px + jx, py, up + jz, h, 0f, -0.1f)
            camera.setModelMatrix(m)
            camera.setProjection(vertical(aspect, 70.0 + 10.0 * kick), aspect, 0.2, 3000.0, Camera.Fov.VERTICAL)
        }
    }

    companion object {
        /** The roadside's extra things stand on a grid of this many metres. */
        private const val STEP = 20f
        /** Fences and street lights are only placed this far ahead: beyond, they are lost in the haze. */
        private const val NEAR = 300f
        /** Where new traffic comes into view, in metres ahead. */
        private const val APPEAR = 158f
        /** The most your car turns from the road's direction when changing lane, in radians. */
        private const val MAX_YAW = 0.15f
        private val CARS = listOf("hatch", "saloon", "coupe", "hatch", "suv", "saloon", "taxi", "coupe2")

        fun sceneryOf(scene: RoadScene) = when (scene) {
            RoadScene.Country -> Scenery.Countryside
            RoadScene.Desert -> Scenery.Desert
            RoadScene.Snow -> Scenery.Snow
            RoadScene.City -> Scenery.CityDusk
        }

        /** The vertical field of view that gives [horizontal] degrees across, capped for tall screens. */
        fun vertical(aspect: Double, horizontal: Double): Double {
            val h = Math.toRadians(horizontal) / 2
            return min(Math.toDegrees(2 * kotlin.math.atan(kotlin.math.tan(h) / aspect)), 62.0)
        }
    }
}
