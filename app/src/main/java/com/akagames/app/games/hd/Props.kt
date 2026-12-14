package com.akagames.app.games.hd

import com.google.android.filament.Engine
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Scene
import com.google.android.filament.gltfio.FilamentInstance

/** One copy of a model, and for cars their own paint, tail lights and indicators. */
internal class Prop(
    val shown: Shown,
    val paint: MaterialInstance? = null,
    val tail: MaterialInstance? = null,
    private val left: IntArray = IntArray(0),
    private val right: IntArray = IntArray(0),
) {
    private var blinking = 2

    /** Shows the left (-1) or right (1) indicators, or neither (0). */
    fun blink(scene: Scene, side: Int) {
        if (side == blinking) return
        blinking = side
        if (left.isNotEmpty()) if (side == -1) scene.addEntities(left) else scene.removeEntities(left)
        if (right.isNotEmpty()) if (side == 1) scene.addEntities(right) else scene.removeEntities(right)
    }

    fun hide() {
        shown.show(false)
        blinking = 2
    }
}

/** Copies of one model, handed out each frame and the unused ones hidden. */
internal class Pool(private val items: List<Prop>) {
    var used = 0

    fun take(): Prop? = if (used < items.size) items[used++] else null

    fun hideRest() {
        for (i in used until items.size) items[i].hide()
    }
}

/**
 * One car: its own copies of the paint and tail-light materials, so each can differ, and its
 * indicators. Its headlamp material goes into [heads], to be lit at night.
 */
internal fun carProp(engine: Engine, kit: GltfKit, scene: Scene, inst: FilamentInstance, tag: String, heads: MutableCollection<MaterialInstance>): Prop {
    val rm = engine.renderableManager
    var paint: MaterialInstance? = null
    var tail: MaterialInstance? = null
    for (e in inst.entities) {
        if (!rm.hasComponent(e)) continue
        val ri = rm.getInstance(e)
        for (p in 0 until rm.getPrimitiveCount(ri)) {
            val mi = rm.getMaterialInstanceAt(ri, p)
            when (mi.name) {
                "Paint" -> {
                    val copy = paint ?: kit.copy(mi, "Paint$tag").also { paint = it }
                    rm.setMaterialInstanceAt(ri, p, copy)
                }
                "CarTail" -> {
                    val copy = tail ?: kit.copy(mi, "Tail$tag").also { tail = it }
                    rm.setMaterialInstanceAt(ri, p, copy)
                }
                "CarHead" -> heads += mi
            }
        }
    }
    val asset = inst.asset
    val left = inst.entities.filter { asset.getName(it) == "BlinkL" }.toIntArray()
    val right = inst.entities.filter { asset.getName(it) == "BlinkR" }.toIntArray()
    return Prop(Shown(scene, inst), paint, tail, left, right)
}
