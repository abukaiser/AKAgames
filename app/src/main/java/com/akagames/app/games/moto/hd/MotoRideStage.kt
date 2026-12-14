package com.akagames.app.games.moto.hd

import android.content.Context
import com.akagames.app.games.hd.DynamicMesh
import com.akagames.app.games.hd.Mat4
import com.akagames.app.games.hd.RoadStage
import com.akagames.app.games.hd.Scenery
import com.akagames.app.games.hd.baseColor
import com.akagames.app.games.hd.emissive
import com.akagames.app.games.hd.linear
import com.akagames.app.games.moto.Bike
import com.akagames.app.games.moto.MotoCar
import com.akagames.app.games.moto.MotoCourse
import com.akagames.app.games.moto.MotoMode
import com.akagames.app.games.moto.MotoScene
import com.akagames.app.games.moto.MotoSim
import com.akagames.app.games.moto.MotoStatus
import com.akagames.app.games.moto.MotoVehicle
import com.akagames.app.games.moto.MotoView
import com.akagames.app.games.racer.city.TRAFFIC_PAINT
import com.google.android.filament.Camera
import com.google.android.filament.MaterialInstance
import com.google.android.filament.gltfio.FilamentAsset
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Moto Rush in 3D: the shared [RoadStage] highway through one place, with tunnels in the desert,
 * bridges in the countryside and snow, the checkpoint gantry in a time trial, and the bike and its
 * rider, seen over the bars or from behind.
 */
internal class MotoRideStage(
    context: Context,
    private val simNow: () -> MotoSim?,
    private val viewNow: () -> MotoView,
    private val course: MotoScene,
    private val bike: Bike,
) : RoadStage(context) {
    private val scenery = Scenery.of(course)
    override val sceneries = listOf(scenery)
    override fun sceneryAt(s: Float) = scenery
    override fun curvature(s: Float) = MotoSim.curvature(s)
    override val lanes = MotoSim.LANES
    override val laneWidth = MotoSim.LANE
    override val shoulder = MotoSim.SHOULDER

    override fun tunnels(s0: Float, s1: Float, out: MutableList<Float>) = MotoCourse.tunnelsIn(course, s0, s1) { out += it }
    override fun bridges(s0: Float, s1: Float, out: MutableList<Float>) = MotoCourse.bridgesIn(course, s0, s1) { out += it }
    override val extraProps = buildList {
        if (course == MotoScene.Desert) add("portal" to 2)
        if (course == MotoScene.Countryside || course == MotoScene.Snow) add("bridge" to 1)
        add("gantry" to 1)
    }

    private lateinit var sim: MotoSim
    private var viewMode = MotoView.Rider

    private lateinit var bikeAsset: FilamentAsset
    private val bikeParts = HashMap<String, Int>()
    private val wheelRest = HashMap<Int, FloatArray>()
    private val riderRest = HashMap<Int, FloatArray>()
    private var tailLamp: MaterialInstance? = null
    private val headLamps = ArrayList<MaterialInstance>()
    private var wheelSpin = 0f
    private val bikeWorld = FloatArray(16)

    override fun readFrame(): Boolean {
        sim = simNow() ?: return false
        viewMode = viewNow()
        sp = sim.s
        twoWay = sim.mode == MotoMode.TwoWay
        crashed = sim.status == MotoStatus.Crashed
        return true
    }

    override fun setUpPlayer() {
        bikeAsset = kit.load("bike_${bike.style.name.lowercase()}.glb")
        scene.addEntities(bikeAsset.entities)
        val tm = engine.transformManager
        for (name in listOf("Body", "WheelF", "WheelR", "RiderBody", "RiderHead", "RiderArms", "Eye")) {
            val e = bikeAsset.getFirstEntityByName(name)
            if (e != 0) bikeParts[name] = e
        }
        for (name in listOf("WheelF", "WheelR")) {
            val e = bikeParts[name] ?: continue
            wheelRest[e] = tm.getTransform(tm.getInstance(e), FloatArray(16))
        }
        for (name in listOf("RiderBody", "RiderHead")) {
            val e = bikeParts[name] ?: continue
            riderRest[e] = tm.getTransform(tm.getInstance(e), FloatArray(16))
        }
        val paint = linear(bike.paint)
        val accent = linear(bike.accent)
        forEachMaterial(bikeAsset.renderableEntities) { _, _, mi ->
            when (mi.name) {
                "Paint" -> mi.baseColor(paint)
                "Trim" -> mi.baseColor(accent)
                "TailLamp" -> tailLamp = mi
                "HeadLamp" -> headLamps += mi
            }
        }
    }

    override fun nightChanged(night: Boolean) {
        for (mi in headLamps) if (night) mi.emissive(6f, 5.6f, 4.8f) else mi.emissive(0f, 0f, 0f)
    }

    override fun extraMarks(marks: DynamicMesh) {
        if (sim.mode != MotoMode.TimeTrial) return
        // A chequered line across the road at the next checkpoint.
        val half = MotoSim.ROAD_HALF
        val z = 0.027f
        val cs = sim.nextCheckpoint.toFloat()
        if (cs >= roadEnd) return
        for (q in 0 until 8) {
            val d0 = -half + q * half / 4
            if (q % 2 == 0) marks.color(0.92f, 0.92f, 0.9f) else marks.color(0.02f, 0.02f, 0.03f)
            flat(marks, cs - 0.6f, cs, d0, d0 + half / 4, z)
            if (q % 2 == 1) marks.color(0.92f, 0.92f, 0.9f) else marks.color(0.02f, 0.02f, 0.03f)
            flat(marks, cs - 1.2f, cs - 0.6f, d0, d0 + half / 4, z)
        }
    }

    override fun extraThings() {
        if (sim.mode == MotoMode.TimeTrial) {
            val cs = sim.nextCheckpoint.toFloat()
            if (cs in sp - RoadStage.BEHIND..sp + RoadStage.FAR) propPools["gantry"]?.take()?.let { put(it, cs, 0f, 0f) }
        }
    }

    override fun placeVehicles() {
        for (c in sim.cars) {
            val side = if (c.targetLane < 0) 0 else if (c.targetLane > c.lane) 1 else -1
            vehicle(
                model(c), c.s, c.d, c.oncoming, TRAFFIC_PAINT[c.color % TRAFFIC_PAINT.size],
                if (c.kind == MotoVehicle.Van) 0.5f else 0f, c.braking, side,
            )
        }
    }

    /** Which model a car is drawn with. */
    private fun model(c: MotoCar) = when (c.kind) {
        MotoVehicle.Hatch -> "hatch"
        MotoVehicle.Saloon -> if (c.color % 5 == 0) "taxi" else "saloon"
        MotoVehicle.Coupe -> if (c.color % 2 == 0) "coupe" else "coupe2"
        MotoVehicle.Pickup -> "suv"
        MotoVehicle.Van -> "van"
        MotoVehicle.Lorry -> "lorry"
        MotoVehicle.Bus -> "bus"
    }

    override fun headlamp(): Float {
        val h = at(sim.s + 0.9f, sim.d)
        return h + atan2(sim.sideSpeed, max(sim.speed, 3f))
    }

    // ---------------------------------------------------------------- the bike, the rider and the camera

    override fun placePlayer(dt: Float) {
        wheelSpin = (wheelSpin + sim.speed * dt / 0.31f) % (2 * PI.toFloat())
        val bikeYaw = atan2(sim.sideSpeed, max(sim.speed, 3f))
        val h = at(sim.s, sim.d) + bikeYaw
        val roll: Float
        val turn: Float
        if (crashed) {
            roll = min(sim.crashAge * 5f, 1f) * 1.4f * (if (sim.lean >= 0f) 1f else -1f)
            turn = sim.crashAge * 0.8f
        } else {
            roll = sim.lean
            turn = 0f
        }
        // Lying on its side, the bike rests on its bars and pegs rather than sinking into the road.
        val lift = if (crashed) abs(sin(roll)) * 0.18f else 0f
        Mat4.place(bikeWorld, px, py, lift, h + turn, roll)
        val tm = engine.transformManager
        tm.setTransform(tm.getInstance(bikeAsset.root), bikeWorld)

        for ((e, rest) in wheelRest) {
            Mat4.spinX(m2, -wheelSpin)
            Mat4.multiply(m, rest, m2)
            tm.setTransform(tm.getInstance(e), m)
        }
        // The rider: on the bike, or thrown off and tumbling along behind it.
        val thrown = crashed
        for ((e, rest) in riderRest) {
            if (thrown) {
                at(sim.s - 2.5f - min(sim.crashAge, 1.5f) * 2f, sim.d + 1.2f)
                val tumble = min(sim.crashAge * 6f, PI.toFloat() / 2) * (if (sim.lean >= 0f) -1f else 1f)
                Mat4.place(m2, px, py, 0.32f, h, tumble)
                // Rotate about the hips rather than the feet: drop the seat height first.
                Mat4.place(m3, 0f, 0.18f, -0.9f, 0f)
                Mat4.multiply(m, m2, m3)
                Mat4.invertRigid(m3, bikeWorld)
                Mat4.multiply(m2, m3, m)
                tm.setTransform(tm.getInstance(e), m2)
            } else {
                tm.setTransform(tm.getInstance(e), rest)
            }
        }
        // Over the bars you see the bike, not yourself (seen from the eye, your own shoulders and
        // arms would fill the middle of the view); from behind, all of you.
        val rider = viewMode == MotoView.Rider && !crashed
        for (name in listOf("RiderBody", "RiderHead", "RiderArms")) {
            val e = bikeParts[name] ?: continue
            val hide = rider || (thrown && name == "RiderArms")
            if (hide) scene.remove(e) else if (!scene.hasEntity(e)) scene.addEntity(e)
        }
        tailLamp?.let {
            if (crashed) it.emissive(0f, 0f, 0f) else if (sim.brake) it.emissive(6f, 0.3f, 0.2f) else it.emissive(1.2f, 0.05f, 0.04f)
        }
    }

    override fun placeCamera() {
        val bikeYaw = atan2(sim.sideSpeed, max(sim.speed, 3f))
        val aspect = width.toDouble() / height
        val tm = engine.transformManager
        if (viewMode == MotoView.Rider && !crashed) {
            val eye = bikeParts["Eye"]
            val ex: Float
            val ey: Float
            val ez: Float
            if (eye != null) {
                tm.getWorldTransform(tm.getInstance(eye), m2)
                ex = m2[12]; ey = -m2[14]; ez = m2[13]
            } else {
                at(sim.s - 0.15f, sim.d + sin(sim.lean) * 1.3f)
                ex = px; ey = py; ez = cos(sim.lean) * 1.34f
            }
            val h = at(sim.s, sim.d) + bikeYaw
            val kick = ((sim.kmh - 80f) / 220f).coerceIn(0f, 1f)
            Mat4.place(m, ex, ey, ez, h, sim.lean * 0.7f, -0.16f)
            camera.setModelMatrix(m)
            camera.setProjection(50.0 + 9.0 * kick, aspect, 0.05, 3000.0, Camera.Fov.VERTICAL)
        } else {
            val back = if (crashed) 6.5f + min(sim.crashAge, 2f) * 1.5f else 5.0f + min(sim.kmh, 200f) * 0.004f
            val up = if (crashed) 2.6f + min(sim.crashAge, 2f) * 0.6f else 2.0f
            val h = at(sim.s - back, sim.d * 0.85f)
            Mat4.place(m, px, py, up, h + bikeYaw * 0.4f, if (crashed) 0f else sim.lean * 0.15f, if (crashed) -0.22f else -0.16f)
            camera.setModelMatrix(m)
            camera.setProjection(46.0, aspect, 0.2, 3000.0, Camera.Fov.VERTICAL)
        }
    }
}
