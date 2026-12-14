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

/**
 * A mesh built once from quads and then left alone: a town's streets, kerbs and buildings. Points
 * are given in the game's frame (x right, y ahead, z up), as for [DynamicMesh], and the buffers
 * are made exactly the size needed when [build] is called.
 */
internal class StaticMesh {
    private var v = FloatArray(4096 * STRIDE)
    private var nv = 0
    private var r = 1f
    private var g = 1f
    private var b = 1f
    private var a = 1f
    private val q = FloatArray(4)
    private var minX = Float.MAX_VALUE
    private var minY = Float.MAX_VALUE
    private var minZ = Float.MAX_VALUE
    private var maxX = -Float.MAX_VALUE
    private var maxY = -Float.MAX_VALUE
    private var maxZ = -Float.MAX_VALUE

    val quads get() = nv / 4

    fun color(red: Float, green: Float, blue: Float) {
        r = red; g = green; b = blue; a = 1f
    }

    /** Uses an sRGB colour packed as 0xRRGGBB, times [k]. */
    fun color(rgb: Int, k: Float = 1f) {
        r = srgbToLinear(((rgb shr 16) and 0xFF) / 255f) * k
        g = srgbToLinear(((rgb shr 8) and 0xFF) / 255f) * k
        b = srgbToLinear((rgb and 0xFF) / 255f) * k
        a = 1f
    }

    /** The surface normal for the next quads, in the game's frame. */
    fun normal(nx: Float, ny: Float, nz: Float) = tangentFrame(nx, nz, -ny, q)

    private fun vertex(x: Float, y: Float, z: Float, u: Float, w: Float) {
        if ((nv + 1) * STRIDE > v.size) v = v.copyOf(v.size * 2)
        val o = nv * STRIDE
        v[o] = x; v[o + 1] = z; v[o + 2] = -y
        v[o + 3] = q[0]; v[o + 4] = q[1]; v[o + 5] = q[2]; v[o + 6] = q[3]
        v[o + 7] = r; v[o + 8] = g; v[o + 9] = b; v[o + 10] = a
        v[o + 11] = u; v[o + 12] = w
        nv++
        if (x < minX) minX = x; if (x > maxX) maxX = x
        if (z < minY) minY = z; if (z > maxY) maxY = z
        if (-y < minZ) minZ = -y; if (-y > maxZ) maxZ = -y
    }

    /** A quad through four corners in order, with UVs. */
    fun quad(
        x0: Float, y0: Float, z0: Float, u0: Float, w0: Float,
        x1: Float, y1: Float, z1: Float, u1: Float, w1: Float,
        x2: Float, y2: Float, z2: Float, u2: Float, w2: Float,
        x3: Float, y3: Float, z3: Float, u3: Float, w3: Float,
    ) {
        vertex(x0, y0, z0, u0, w0)
        vertex(x1, y1, z1, u1, w1)
        vertex(x2, y2, z2, u2, w2)
        vertex(x3, y3, z3, u3, w3)
    }

    /** A quad without texture coordinates. */
    fun quad(x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float, x2: Float, y2: Float, z2: Float, x3: Float, y3: Float, z3: Float) =
        quad(x0, y0, z0, 0f, 0f, x1, y1, z1, 1f, 0f, x2, y2, z2, 1f, 1f, x3, y3, z3, 0f, 1f)

    /** A flat rectangle on the ground at height [z], its texture [uv] metres to a repeat (0 for none). */
    fun rect(x0: Float, y0: Float, x1: Float, y1: Float, z: Float, uv: Float = 0f) {
        normal(0f, 0f, 1f)
        if (uv > 0f) {
            quad(x0, y0, z, x0 / uv, -y0 / uv, x1, y0, z, x1 / uv, -y0 / uv, x1, y1, z, x1 / uv, -y1 / uv, x0, y1, z, x0 / uv, -y1 / uv)
        } else {
            quad(x0, y0, z, x1, y0, z, x1, y1, z, x0, y1, z)
        }
    }

    /** A wall standing on the line from (x0, y0) to (x1, y1), facing to the right of that line. */
    fun wall(x0: Float, y0: Float, x1: Float, y1: Float, z0: Float, z1: Float, uv: Float = 0f) {
        val dx = x1 - x0
        val dy = y1 - y0
        val len = kotlin.math.sqrt(dx * dx + dy * dy).coerceAtLeast(1e-4f)
        normal(dy / len, -dx / len, 0f)
        if (uv > 0f) {
            quad(x0, y0, z0, 0f, -z0 / uv, x1, y1, z0, len / uv, -z0 / uv, x1, y1, z1, len / uv, -z1 / uv, x0, y0, z1, 0f, -z1 / uv)
        } else {
            quad(x0, y0, z0, x1, y1, z0, x1, y1, z1, x0, y0, z1)
        }
    }

    /** A box from [z0] to [z1] over a rectangle, without a bottom. */
    fun box(x0: Float, y0: Float, x1: Float, y1: Float, z0: Float, z1: Float) {
        wall(x0, y0, x1, y0, z0, z1)
        wall(x1, y0, x1, y1, z0, z1)
        wall(x1, y1, x0, y1, z0, z1)
        wall(x0, y1, x0, y0, z0, z1)
        rect(x0, y0, x1, y1, z1)
    }

    /**
     * Sends the quads to the GPU as one renderable drawn with [material]. Returns its entity, or 0
     * if there was nothing to draw.
     */
    fun build(engine: Engine, scene: Scene, material: MaterialInstance, castShadows: Boolean, receiveShadows: Boolean = true, fog: Boolean = true): Built? {
        if (nv == 0) return null
        val vb = VertexBuffer.Builder()
            .bufferCount(1)
            .vertexCount(nv)
            .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, STRIDE * 4)
            .attribute(VertexBuffer.VertexAttribute.TANGENTS, 0, VertexBuffer.AttributeType.FLOAT4, 12, STRIDE * 4)
            .attribute(VertexBuffer.VertexAttribute.COLOR, 0, VertexBuffer.AttributeType.FLOAT4, 28, STRIDE * 4)
            .attribute(VertexBuffer.VertexAttribute.UV0, 0, VertexBuffer.AttributeType.FLOAT2, 44, STRIDE * 4)
            .build(engine)
        val vbuf = ByteBuffer.allocateDirect(nv * STRIDE * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        vbuf.put(v, 0, nv * STRIDE).flip()
        vb.setBufferAt(engine, 0, vbuf)
        val count = nv / 4 * 6
        val ib = IndexBuffer.Builder().indexCount(count).bufferType(IndexBuffer.Builder.IndexType.UINT).build(engine)
        val ibuf = ByteBuffer.allocateDirect(count * 4).order(ByteOrder.nativeOrder()).asIntBuffer()
        for (k in 0 until nv / 4) {
            val base = k * 4
            ibuf.put(base).put(base + 1).put(base + 2).put(base).put(base + 2).put(base + 3)
        }
        ibuf.flip()
        ib.setBuffer(engine, ibuf)
        val entity = EntityManager.get().create()
        val cx = (minX + maxX) / 2; val cy = (minY + maxY) / 2; val cz = (minZ + maxZ) / 2
        RenderableManager.Builder(1)
            .boundingBox(Box(cx, cy, cz, (maxX - minX) / 2 + 0.1f, (maxY - minY) / 2 + 0.1f, (maxZ - minZ) / 2 + 0.1f))
            .castShadows(castShadows)
            .receiveShadows(receiveShadows)
            .fog(fog)
            .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, vb, ib, 0, count)
            .material(0, material)
            .build(engine, entity)
        scene.addEntity(entity)
        // The arrays are no longer needed.
        v = FloatArray(0)
        nv = 0
        return Built(entity, vb, ib)
    }

    /** What [build] made, to move it or free it. */
    class Built(val entity: Int, private val vb: VertexBuffer, private val ib: IndexBuffer) {
        fun transform(engine: Engine, matrix: FloatArray) {
            val tm = engine.transformManager
            if (!tm.hasComponent(entity)) tm.create(entity)
            tm.setTransform(tm.getInstance(entity), matrix)
        }

        fun destroy(engine: Engine, scene: Scene) {
            scene.remove(entity)
            engine.destroyEntity(entity)
            EntityManager.get().destroy(entity)
            engine.destroyVertexBuffer(vb)
            engine.destroyIndexBuffer(ib)
        }
    }

    companion object {
        const val STRIDE = DynamicMesh.STRIDE
    }
}
