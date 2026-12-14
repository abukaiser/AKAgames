package com.akagames.app.games.hd

import com.google.android.filament.Box
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndexBuffer
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import com.google.android.filament.Scene
import com.google.android.filament.VertexBuffer
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer
import kotlin.math.sqrt

/**
 * A mesh rebuilt every frame from quads, for the road and everything laid along it. Points are
 * given in the game's frame (x right, y ahead, z up) and stored in Filament's (x right, y up,
 * z towards the viewer). Each vertex has a position, a tangent frame, a colour and a UV.
 */
internal class DynamicMesh(
    private val engine: Engine,
    private val capacity: Int,
    material: MaterialInstance,
    scene: Scene,
    castShadows: Boolean = false,
    receiveShadows: Boolean = true,
    fog: Boolean = true,
    priority: Int = 4,
) {
    val entity: Int = EntityManager.get().create()
    private val vertexBuffer: VertexBuffer = VertexBuffer.Builder()
        .bufferCount(1)
        .vertexCount(capacity)
        .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, STRIDE * 4)
        .attribute(VertexBuffer.VertexAttribute.TANGENTS, 0, VertexBuffer.AttributeType.FLOAT4, 12, STRIDE * 4)
        .attribute(VertexBuffer.VertexAttribute.COLOR, 0, VertexBuffer.AttributeType.FLOAT4, 28, STRIDE * 4)
        .attribute(VertexBuffer.VertexAttribute.UV0, 0, VertexBuffer.AttributeType.FLOAT2, 44, STRIDE * 4)
        .build(engine)
    private val indexCapacity = capacity / 4 * 6
    private val indexBuffer: IndexBuffer = IndexBuffer.Builder()
        .indexCount(indexCapacity)
        .bufferType(IndexBuffer.Builder.IndexType.UINT)
        .build(engine)

    private val v = FloatArray(capacity * STRIDE)
    private val ix = IntArray(indexCapacity)
    private var nv = 0
    private var ni = 0

    // Filament reads a buffer some time after it is handed over, so three take turns.
    private val vBufs = Array(3) { ByteBuffer.allocateDirect(capacity * STRIDE * 4).order(ByteOrder.nativeOrder()).asFloatBuffer() }
    private val iBufs = Array(3) { ByteBuffer.allocateDirect(indexCapacity * 4).order(ByteOrder.nativeOrder()).asIntBuffer() }
    private var turn = 0

    // The current colour, normal and tangent frame.
    private var r = 1f
    private var g = 1f
    private var b = 1f
    private var a = 1f
    private val q = FloatArray(4)

    val isFull get() = nv + 4 > capacity

    init {
        // Start with nothing to draw: zeroed indices make empty triangles.
        upload()
        RenderableManager.Builder(1)
            .boundingBox(Box(0f, 0f, 0f, 5000f, 5000f, 5000f))
            .culling(false)
            .castShadows(castShadows)
            .receiveShadows(receiveShadows)
            .fog(fog)
            .priority(priority)
            .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, vertexBuffer, indexBuffer, 0, 3)
            .material(0, material)
            .build(engine, entity)
        scene.addEntity(entity)
    }

    fun begin() {
        nv = 0
        ni = 0
    }

    fun color(red: Float, green: Float, blue: Float, alpha: Float = 1f) {
        r = red; g = green; b = blue; a = alpha
    }

    /** Uses an sRGB colour packed as 0xRRGGBB, times [k]. */
    fun color(rgb: Int, k: Float = 1f) {
        r = srgbToLinear(((rgb shr 16) and 0xFF) / 255f) * k
        g = srgbToLinear(((rgb shr 8) and 0xFF) / 255f) * k
        b = srgbToLinear((rgb and 0xFF) / 255f) * k
        a = 1f
    }

    private var corners: FloatArray? = null

    /** Colours for each corner of the next quad only: four RGB triples. */
    fun cornerColors(rgb: FloatArray) {
        corners = rgb
    }

    /** The surface normal for the next quads, in the game's frame. */
    fun normal(nx: Float, ny: Float, nz: Float) = tangentFrame(nx, nz, -ny, q)

    private fun vertex(x: Float, y: Float, z: Float, u: Float, w: Float) {
        val o = nv * STRIDE
        v[o] = x; v[o + 1] = z; v[o + 2] = -y
        v[o + 3] = q[0]; v[o + 4] = q[1]; v[o + 5] = q[2]; v[o + 6] = q[3]
        v[o + 7] = r; v[o + 8] = g; v[o + 9] = b; v[o + 10] = a
        v[o + 11] = u; v[o + 12] = w
        nv++
    }

    /** A quad through four corners in order, with UVs. */
    fun quad(
        x0: Float, y0: Float, z0: Float, u0: Float, w0: Float,
        x1: Float, y1: Float, z1: Float, u1: Float, w1: Float,
        x2: Float, y2: Float, z2: Float, u2: Float, w2: Float,
        x3: Float, y3: Float, z3: Float, u3: Float, w3: Float,
    ) {
        if (isFull) return
        val base = nv
        val cc = corners
        corners = null
        if (cc != null) color(cc[0], cc[1], cc[2])
        vertex(x0, y0, z0, u0, w0)
        if (cc != null) color(cc[3], cc[4], cc[5])
        vertex(x1, y1, z1, u1, w1)
        if (cc != null) color(cc[6], cc[7], cc[8])
        vertex(x2, y2, z2, u2, w2)
        if (cc != null) color(cc[9], cc[10], cc[11])
        vertex(x3, y3, z3, u3, w3)
        ix[ni] = base; ix[ni + 1] = base + 1; ix[ni + 2] = base + 2
        ix[ni + 3] = base; ix[ni + 4] = base + 2; ix[ni + 5] = base + 3
        ni += 6
    }

    /** A quad without texture coordinates. */
    fun quad(x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float, x2: Float, y2: Float, z2: Float, x3: Float, y3: Float, z3: Float) =
        quad(x0, y0, z0, 0f, 0f, x1, y1, z1, 1f, 0f, x2, y2, z2, 1f, 1f, x3, y3, z3, 0f, 1f)

    /** Sends this frame's quads to the GPU. */
    fun end() {
        upload()
        val rm = engine.renderableManager
        rm.setGeometryAt(rm.getInstance(entity), 0, RenderableManager.PrimitiveType.TRIANGLES, vertexBuffer, indexBuffer, 0, maxOf(ni, 3))
    }

    private fun upload() {
        turn = (turn + 1) % 3
        val vb: FloatBuffer = vBufs[turn]
        vb.clear()
        vb.put(v, 0, maxOf(nv, 1) * STRIDE)
        vb.flip()
        vertexBuffer.setBufferAt(engine, 0, vb)
        val ib: IntBuffer = iBufs[turn]
        ib.clear()
        ib.put(ix, 0, maxOf(ni, 3))
        ib.flip()
        indexBuffer.setBuffer(engine, ib)
    }

    /** Draws with [mi] from now on. */
    fun material(mi: MaterialInstance) {
        val rm = engine.renderableManager
        rm.setMaterialInstanceAt(rm.getInstance(entity), 0, mi)
    }

    /** Moves the whole mesh, for the sky dome that turns with the world. */
    fun transform(matrix: FloatArray) {
        val tm = engine.transformManager
        if (!tm.hasComponent(entity)) tm.create(entity)
        tm.setTransform(tm.getInstance(entity), matrix)
    }

    fun destroy(scene: Scene) {
        scene.remove(entity)
        engine.destroyEntity(entity)
        EntityManager.get().destroy(entity)
        engine.destroyVertexBuffer(vertexBuffer)
        engine.destroyIndexBuffer(indexBuffer)
    }

    companion object {
        const val STRIDE = 13
    }
}

internal fun srgbToLinear(c: Float): Float =
    if (c <= 0.04045f) c / 12.92f else Math.pow(((c + 0.055f) / 1.055f).toDouble(), 2.4).toFloat()

/**
 * The quaternion Filament wants for a surface with normal ([nx], [ny], [nz]) in its own frame: the
 * rotation taking tangent space (tangent x, bitangent y, normal z) to the surface.
 */
internal fun tangentFrame(nx: Float, ny: Float, nz: Float, out: FloatArray) {
    // Any tangent at right angles to the normal.
    var tx: Float
    var ty: Float
    var tz: Float
    if (kotlin.math.abs(ny) < 0.9f) {
        // up × n
        tx = nz; ty = 0f; tz = -nx
    } else {
        // n × x
        tx = 0f; ty = nz; tz = -ny
    }
    val tl = sqrt(tx * tx + ty * ty + tz * tz)
    tx /= tl; ty /= tl; tz /= tl
    // b = n × t
    val bx = ny * tz - nz * ty
    val by = nz * tx - nx * tz
    val bz = nx * ty - ny * tx
    // Columns t, b, n.
    val m00 = tx; val m10 = ty; val m20 = tz
    val m01 = bx; val m11 = by; val m21 = bz
    val m02 = nx; val m12 = ny; val m22 = nz
    val trace = m00 + m11 + m22
    var x: Float
    var y: Float
    var z: Float
    var w: Float
    if (trace > 0f) {
        val s = sqrt(trace + 1f) * 2f
        w = 0.25f * s; x = (m21 - m12) / s; y = (m02 - m20) / s; z = (m10 - m01) / s
    } else if (m00 > m11 && m00 > m22) {
        val s = sqrt(1f + m00 - m11 - m22) * 2f
        w = (m21 - m12) / s; x = 0.25f * s; y = (m01 + m10) / s; z = (m02 + m20) / s
    } else if (m11 > m22) {
        val s = sqrt(1f + m11 - m00 - m22) * 2f
        w = (m02 - m20) / s; x = (m01 + m10) / s; y = 0.25f * s; z = (m12 + m21) / s
    } else {
        val s = sqrt(1f + m22 - m00 - m11) * 2f
        w = (m10 - m01) / s; x = (m02 + m20) / s; y = (m12 + m21) / s; z = 0.25f * s
    }
    if (w < 0f) { x = -x; y = -y; z = -z; w = -w }
    out[0] = x; out[1] = y; out[2] = z; out[3] = w
}
