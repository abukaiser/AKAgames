package com.akagames.app.games.hd

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Scene
import com.google.android.filament.Texture
import com.google.android.filament.TextureSampler
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.FilamentInstance
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.pow

/** Loads the glTF models and textures under assets/moto3d, and frees them all at the end. */
internal class GltfKit(private val context: Context, val engine: Engine) {
    private val materials = UbershaderProvider(engine)
    private val loader = AssetLoader(engine, materials, EntityManager.get())
    private val resources = ResourceLoader(engine)
    private val assets = ArrayList<FilamentAsset>()
    private val textures = ArrayList<Texture>()
    private val copies = ArrayList<MaterialInstance>()

    private fun read(path: String): ByteBuffer {
        val bytes = context.assets.open("moto3d/$path").use { it.readBytes() }
        return ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).put(bytes).also { it.flip() }
    }

    /** One copy of a model. Nothing of it is in a scene yet. */
    fun load(path: String): FilamentAsset {
        val asset = loader.createAsset(read(path)) ?: error("Cannot read $path")
        resources.loadResources(asset)
        asset.releaseSourceData()
        assets += asset
        return asset
    }

    /** Frees one model loaded with [load]. It must be out of every scene. */
    fun unload(asset: FilamentAsset) {
        if (assets.remove(asset)) loader.destroyAsset(asset)
    }

    /** [count] copies of a model that share its meshes and textures. */
    fun loadMany(path: String, count: Int): Array<FilamentInstance> {
        val out = arrayOfNulls<FilamentInstance>(count)
        val asset = loader.createInstancedAsset(read(path), out) ?: error("Cannot read $path")
        resources.loadResources(asset)
        asset.releaseSourceData()
        assets += asset
        @Suppress("UNCHECKED_CAST")
        return out as Array<FilamentInstance>
    }

    /** A tiling texture from assets/moto3d/tex, with mipmaps. */
    fun texture(name: String): Texture {
        val bitmap = context.assets.open("moto3d/tex/$name").use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 })
        } ?: error("Cannot read $name")
        val levels = 1 + (31 - Integer.numberOfLeadingZeros(maxOf(bitmap.width, bitmap.height)))
        val tex = Texture.Builder()
            .width(bitmap.width)
            .height(bitmap.height)
            .levels(levels)
            .sampler(Texture.Sampler.SAMPLER_2D)
            .format(Texture.InternalFormat.SRGB8_A8)
            .usage(Texture.Usage.DEFAULT or Texture.Usage.GEN_MIPMAPPABLE)
            .build(engine)
        // Packed by hand: the bytes copyPixelsToBuffer gives follow the platform's own order.
        val w = bitmap.width
        val h = bitmap.height
        val argb = IntArray(w * h)
        bitmap.getPixels(argb, 0, w, 0, 0, w, h)
        val pixels = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
        for (p in argb) {
            pixels.put((p shr 16).toByte())
            pixels.put((p shr 8).toByte())
            pixels.put(p.toByte())
            pixels.put((p ushr 24).toByte())
        }
        pixels.flip()
        tex.setImage(engine, 0, Texture.PixelBufferDescriptor(pixels, Texture.Format.RGBA, Texture.Type.UBYTE))
        bitmap.recycle()
        tex.generateMipmaps(engine)
        textures += tex
        return tex
    }

    /** A texture from [bitmap] (a car's picture), with mipmaps; freed with the kit. */
    fun texture(bitmap: Bitmap): Texture {
        val w = bitmap.width
        val h = bitmap.height
        val levels = 1 + (31 - Integer.numberOfLeadingZeros(maxOf(w, h)))
        val tex = Texture.Builder()
            .width(w)
            .height(h)
            .levels(levels)
            .sampler(Texture.Sampler.SAMPLER_2D)
            .format(Texture.InternalFormat.SRGB8_A8)
            .usage(Texture.Usage.DEFAULT or Texture.Usage.GEN_MIPMAPPABLE)
            .build(engine)
        val argb = IntArray(w * h)
        bitmap.getPixels(argb, 0, w, 0, 0, w, h)
        val pixels = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
        for (p in argb) {
            pixels.put((p shr 16).toByte())
            pixels.put((p shr 8).toByte())
            pixels.put(p.toByte())
            pixels.put((p ushr 24).toByte())
        }
        pixels.flip()
        tex.setImage(engine, 0, Texture.PixelBufferDescriptor(pixels, Texture.Format.RGBA, Texture.Type.UBYTE))
        tex.generateMipmaps(engine)
        textures += tex
        return tex
    }

    /** A copy of [source] that can be changed on its own; freed with the kit. */
    fun copy(source: MaterialInstance, name: String): MaterialInstance =
        MaterialInstance.duplicate(source, name).also { copies += it }

    /** Frees every model, texture and material copy. The models must be out of every scene. */
    fun destroy() {
        assets.forEach { loader.destroyAsset(it) }
        assets.clear()
        copies.forEach { engine.destroyMaterialInstance(it) }
        copies.clear()
        textures.forEach { engine.destroyTexture(it) }
        textures.clear()
        resources.destroy()
        loader.destroy()
        materials.destroyMaterials()
        materials.destroy()
    }

    companion object {
        /** A sampler that repeats, with mipmaps and some anisotropy for the road at a glancing angle. */
        fun repeating() = TextureSampler(
            TextureSampler.MinFilter.LINEAR_MIPMAP_LINEAR,
            TextureSampler.MagFilter.LINEAR,
            TextureSampler.WrapMode.REPEAT,
        ).apply { anisotropy = 8f }

        /** A sampler that stops at the edges, for a picture laid over a body. */
        fun clamped() = TextureSampler(
            TextureSampler.MinFilter.LINEAR_MIPMAP_LINEAR,
            TextureSampler.MagFilter.LINEAR,
            TextureSampler.WrapMode.CLAMP_TO_EDGE,
        ).apply { anisotropy = 4f }
    }
}

/** An ARGB colour as linear RGB, for material factors. */
internal fun linear(argb: Long): FloatArray {
    fun ch(shift: Int): Float {
        val c = ((argb shr shift) and 0xFF).toFloat() / 255f
        return if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
    }
    return floatArrayOf(ch(16), ch(8), ch(0))
}

internal fun MaterialInstance.baseColor(rgb: FloatArray, alpha: Float = 1f) =
    setParameter("baseColorFactor", rgb[0], rgb[1], rgb[2], alpha)

internal fun MaterialInstance.emissive(r: Float, g: Float, b: Float) =
    setParameter("emissiveFactor", r, g, b)

/** Puts the entities of [instance] into [scene], or takes them out, once. */
internal class Shown(private val scene: Scene, val instance: FilamentInstance) {
    private val entities = instance.entities
    var shown = false
        private set

    fun show(on: Boolean) {
        if (on == shown) return
        shown = on
        if (on) scene.addEntities(entities) else scene.removeEntities(entities)
    }
}
