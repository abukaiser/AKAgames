package com.akagames.app.games.racer.city.hd

import com.akagames.app.games.hd.DynamicMesh
import com.akagames.app.games.hd.GltfKit
import com.akagames.app.games.hd.Mat4
import com.akagames.app.games.hd.Prop
import com.akagames.app.games.hd.StaticMesh
import com.akagames.app.games.hd.baseColor
import com.akagames.app.games.hd.carProp
import com.akagames.app.games.hd.roll
import com.akagames.app.games.hd.emissive
import com.akagames.app.games.hd.linear
import com.akagames.app.games.racer.city.CarMat
import com.akagames.app.games.racer.city.CarMesh
import com.akagames.app.games.racer.city.CarSkins
import com.akagames.app.games.racer.city.CityCar
import com.google.android.filament.Engine
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Scene
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * One of your cars in 3D, for the drive and the garage: a town car is its model, recoloured; a car
 * drawn from its picture is the picture on a body raised from its outline, with wheels that steer
 * and turn. From the driver's seat only the front shows: a town car's bonnet, or the picture car's
 * nose below the eye.
 *
 * [paint] and [ground] are materials to copy (a plain paint, and one that takes a texture). The
 * model's headlamp material goes into [heads], to be lit at night.
 */
internal class CityCarModel(
    private val engine: Engine,
    kit: GltfKit,
    private val scene: Scene,
    val car: CityCar,
    skins: CarSkins?,
    paint: MaterialInstance,
    ground: MaterialInstance,
    heads: MutableCollection<MaterialInstance>,
) {
    private val skin = if (car.fromPicture) skins?.of(car) else null

    /** The driver's eye height, in metres. */
    val eye: Float = when {
        car.fromPicture -> skin?.shape?.eye ?: 1.2f
        car.body == 5 -> 1.7f
        car.body == 2 -> 1.5f
        car.body == 4 -> 1.02f
        else -> 1.2f
    }

    private val built = ArrayList<StaticMesh.Built>()
    private var prop: Prop? = null
    private var modelLength = 4.4f
    private var body: StaticMesh.Built? = null
    private var nose: StaticMesh.Built? = null
    private val partners = HashMap<StaticMesh.Built, StaticMesh.Built>()
    private var mesh: CarMesh? = null
    private var wheels: DynamicMesh? = null
    private var bonnet: StaticMesh.Built? = null
    private val shown = HashMap<StaticMesh.Built, Boolean>()
    private var wheelsShown = true
    private val world = FloatArray(16)
    private val m = FloatArray(16)

    init {
        if (skin != null) {
            val tex = kit.texture(skin.bitmap)
            val skinMat = kit.copy(ground, "Skin${car.name}").apply {
                setParameter("baseColorMap", tex, GltfKit.clamped())
                // The picture's own colours, with a painted shine.
                baseColor(floatArrayOf(1f, 1f, 1f))
                setParameter("roughnessFactor", 0.6f)
                setParameter("metallicFactor", 0f)
            }
            val parts = kit.copy(paint, "CarParts${car.name}")
            val fine = skin.fine
            mesh = fine
            val bw = skin.bitmap.width.toFloat()
            val bh = skin.bitmap.height.toFloat()
            body = buildSkin(fine, bw, bh, skinMat, parts, Float.NaN)
            nose = buildSkin(fine, bw, bh, skinMat, parts, 0.55f)
            wheels = DynamicMesh(engine, 2000, parts, scene, castShadows = true)
            // Built shown; [place] decides what stays.
            listOfNotNull(body, nose).forEach { shown[it] = true }
        } else {
            val name = if (car.fromPicture) "coupe" else CityDriveStage.shapeModel(car.body)
            val inst = kit.loadMany("car_$name.glb", 1)[0]
            modelLength = inst.asset.boundingBox.halfExtent[2] * 2f
            val p = carProp(engine, kit, scene, inst, "player${car.name}", heads)
            p.paint?.baseColor(linear(car.paint))
            prop = p
            bonnet = buildBonnet(kit.copy(paint, "Bonnet${car.name}").apply { baseColor(linear(car.paint)) })
            bonnet?.let { shown[it] = true }
        }
    }

    /**
     * Puts the car at ([x], [y]) facing [heading] (clockwise from north), its front wheels turned
     * by [wheelAngle] and rolled round by [spin]. [cockpit] shows only what the driver sees, [dim]
     * darkens a town car's paint (for damage), and [tail] is its tail lamps' glow.
     */
    fun place(x: Float, y: Float, heading: Float, wheelAngle: Float, spin: Float, cockpit: Boolean, dim: Float = 1f, tail: FloatArray? = null) {
        Mat4.place(world, x, y, 0f, heading)
        val tm = engine.transformManager
        prop?.let { p ->
            Mat4.place(m, x, y, 0f, heading, scale = car.length / modelLength)
            tm.setTransform(tm.getInstance(p.shown.instance.root), m)
            p.axles.roll(engine, spin)
            // From the driver's seat the body would wall you in: only the bonnet shows.
            if (cockpit) p.hide()
            else if (!p.shown.shown) {
                p.shown.show(true)
                // Showing the model shows its indicators too: off until wanted.
                p.blink(scene, 0)
            }
            if (dim < 1f || tail != null) p.paint?.baseColor(linear(car.paint).let { c -> floatArrayOf(c[0] * dim, c[1] * dim, c[2] * dim) })
            tail?.let { p.tail?.emissive(it[0], it[1], it[2]) }
        }
        bonnet?.let { b ->
            show(b, cockpit)
            if (cockpit) b.transform(engine, world)
        }
        val whole = body
        val front = nose
        if (whole != null && front != null) {
            show(whole, !cockpit)
            show(front, cockpit)
            val on = if (cockpit) front else whole
            on.transform(engine, world)
            partners[on]?.transform(engine, world)
            buildWheels(if (cockpit) null else wheelAngle, spin)
        }
    }

    /** Takes the car out of the scene, until it is next placed. */
    fun hide() {
        prop?.hide()
        listOfNotNull(body, nose, bonnet).forEach { show(it, false) }
        buildWheels(null, 0f)
    }

    /** Frees the meshes it built. (The model and materials go with the kit.) */
    fun destroy() {
        hide()
        built.forEach { it.destroy(engine, scene) }
        built.clear()
        wheels?.destroy(scene)
        wheels = null
    }

    private fun show(b: StaticMesh.Built, on: Boolean) {
        if (shown[b] == on) return
        shown[b] = on
        val partner = partners[b]
        if (on) {
            scene.addEntity(b.entity)
            partner?.let { scene.addEntity(it.entity) }
        } else {
            scene.remove(b.entity)
            partner?.let { scene.remove(it.entity) }
        }
    }

    /**
     * The picture's body in the car's frame (x right, y ahead): the picture on its skin, the rest in
     * its colours. With [frontOf] set, only the nose ahead of that point and below the eye, for the
     * view from the driver's seat.
     */
    private fun buildSkin(mesh: CarMesh, bw: Float, bh: Float, skinMat: MaterialInstance, partsMat: MaterialInstance, frontOf: Float): StaticMesh.Built? {
        val skin = StaticMesh()
        val parts = StaticMesh()
        skin.color(1f, 1f, 1f)
        for (f in 0 until mesh.faces) {
            if (!frontOf.isNaN() && (mesh.ca[f] < frontOf || mesh.cz[f] > eye - 0.22f)) continue
            val mat = mesh.mat[f].toInt()
            val target = if (mat == CarMat.SKIN) skin else parts
            if (mat != CarMat.SKIN) target.color(partColor(mat))
            target.normal(mesh.fb[f], mesh.fa[f], mesh.fz[f])
            val n = mesh.corners[f].toInt()
            val i = f * 4
            fun px(k: Int) = mesh.pb[i + min(k, n - 1)]
            fun py(k: Int) = mesh.pa[i + min(k, n - 1)]
            fun pz(k: Int) = mesh.pz[i + min(k, n - 1)]
            fun u(k: Int) = mesh.tu[i + min(k, n - 1)] / bw
            fun v(k: Int) = mesh.tv[i + min(k, n - 1)] / bh
            // Wound as the body is, so its faces front outwards (a two-sided material turns the normal of a back face).
            target.quad(
                px(0), py(0), pz(0), u(0), v(0), px(1), py(1), pz(1), u(1), v(1),
                px(2), py(2), pz(2), u(2), v(2), px(3), py(3), pz(3), u(3), v(3),
            )
        }
        val a = skin.build(engine, scene, skinMat, castShadows = frontOf.isNaN())
        val b = parts.build(engine, scene, partsMat, castShadows = frontOf.isNaN())
        b?.let { built += it }
        a?.let { built += it }
        // The two halves move together.
        if (a != null && b != null) partners[a] = b
        return a
    }

    /**
     * A town car's bonnet in its own frame: a gently crowned panel from the foot of the windscreen to
     * the nose, a little below the eye, with its sides turned down.
     */
    private fun buildBonnet(material: MaterialInstance): StaticMesh.Built? {
        val mesh = StaticMesh()
        mesh.color(1f, 1f, 1f)
        val a0 = 0.9f
        val a1 = car.length / 2 - 0.05f
        val hw = car.width / 2 - 0.1f
        val z0 = eye - 0.27f
        val z1 = eye - 0.45f
        val crown = 0.05f
        val xs = floatArrayOf(-hw, -hw * 0.45f, hw * 0.45f, hw)
        val lift = floatArrayOf(0f, crown, crown, 0f)
        for (k in 0 until 3) {
            mesh.normal((lift[k] - lift[k + 1]) / (xs[k + 1] - xs[k]), 0.25f, 1f)
            mesh.quad(
                xs[k], a0, z0 + lift[k], xs[k + 1], a0, z0 + lift[k + 1],
                xs[k + 1], a1, z1 + lift[k + 1], xs[k], a1, z1 + lift[k],
            )
        }
        for (side in floatArrayOf(-1f, 1f)) {
            val x = side * hw
            mesh.normal(side, 0f, 0f)
            mesh.quad(x, a0, z0, x, a1, z1, x, a1, z1 - 0.25f, x, a0, z0 - 0.25f)
        }
        mesh.normal(0f, 1f, 0f)
        mesh.quad(-hw, a1, z1, hw, a1, z1, hw, a1, z1 - 0.25f, -hw, a1, z1 - 0.25f)
        return mesh.build(engine, scene, material, castShadows = false)?.also { built += it }
    }

    /** The picture car's wheels in the car's frame; none when [steer] is null. */
    private fun buildWheels(steer: Float?, spin: Float) {
        val wm = wheels ?: return
        val mesh = mesh ?: return
        if (steer == null && !wheelsShown) return
        wheelsShown = steer != null
        wm.begin()
        if (steer != null) for (w in mesh.wheels) {
            wheel(wm, w.b, w.a, w.radius, w.width, if (w.steers) steer else 0f, if (w.b >= 0f) 1f else -1f, spin)
        }
        wm.end()
        wm.transform(world)
    }

    private fun wheel(wm: DynamicMesh, cx: Float, cy: Float, r: Float, width: Float, steer: Float, side: Float, spin: Float) {
        val segs = 15
        val fx = sin(steer); val fy = cos(steer)
        val ax = cos(steer); val ay = -sin(steer)
        val half = width / 2
        for (k in 0 until segs) {
            val t0 = k * 2 * PI.toFloat() / segs + spin
            val t1 = (k + 1) * 2 * PI.toFloat() / segs + spin
            val tm = (t0 + t1) / 2
            // The tread.
            wm.color(0x141518)
            wm.normal(fx * sin(tm), fy * sin(tm), cos(tm))
            fun p(t: Float, s: Float) = floatArrayOf(cx + fx * r * sin(t) + ax * s, cy + fy * r * sin(t) + ay * s, r + r * cos(t))
            val a0 = p(t0, -half); val a1 = p(t1, -half); val b1 = p(t1, half); val b0 = p(t0, half)
            if (side > 0) wm.quad(a0[0], a0[1], a0[2], a1[0], a1[1], a1[2], b1[0], b1[1], b1[2], b0[0], b0[1], b0[2])
            else wm.quad(b0[0], b0[1], b0[2], b1[0], b1[1], b1[2], a1[0], a1[1], a1[2], a0[0], a0[1], a0[2])
            // The face: a black tyre wall, a silver rim of five spokes and a dark hub, on the outer side.
            val rim = if (k % 3 == 0) 0x2A2D32 else 0x9EA4AC
            val ox = cx + ax * side * half
            val oy = cy + ay * side * half
            wm.normal(ax * side, ay * side, 0f)
            for ((r0, r1, col) in listOf(Triple(r * 0.56f, r, 0x17181B), Triple(r * 0.16f, r * 0.56f, rim), Triple(0f, r * 0.16f, 0x3A3E44))) {
                wm.color(col)
                val q0x = ox + fx * r0 * sin(t0); val q0y = oy + fy * r0 * sin(t0); val q0z = r + r0 * cos(t0)
                val q1x = ox + fx * r1 * sin(t0); val q1y = oy + fy * r1 * sin(t0); val q1z = r + r1 * cos(t0)
                val q2x = ox + fx * r1 * sin(t1); val q2y = oy + fy * r1 * sin(t1); val q2z = r + r1 * cos(t1)
                val q3x = ox + fx * r0 * sin(t1); val q3y = oy + fy * r0 * sin(t1); val q3z = r + r0 * cos(t1)
                if (side > 0) wm.quad(q0x, q0y, q0z, q1x, q1y, q1z, q2x, q2y, q2z, q3x, q3y, q3z)
                else wm.quad(q3x, q3y, q3z, q2x, q2y, q2z, q1x, q1y, q1z, q0x, q0y, q0z)
            }
        }
    }

    private fun partColor(mat: Int): Int = when (mat) {
        CarMat.GLASS -> 0x10161E
        CarMat.TRIM -> 0x1C1E22
        CarMat.UNDER -> 0x0B0C0E
        CarMat.HEAD -> 0xF2F4F7
        CarMat.TAIL -> 0xB01818
        CarMat.TYRE -> 0x141518
        CarMat.RIM -> 0xBFC4CA
        else -> 0x202226
    }
}
