package com.akagames.app.games.hd

import com.google.android.filament.Engine
import java.io.File
import java.nio.ByteBuffer

/**
 * What the off-phone 3D picture checks share: Filament built for this computer, loaded from
 * `-Pmoto3d.jni=<folder with libfilament-jni.so and libgltfio-jni.so>` (the checks are skipped
 * without it), and plain PPM pictures written to `-Pmoto3d.out` (default build/moto3d).
 */
internal object RenderCheckKit {
    val jni: String? = System.getProperty("moto3d.jni")?.takeIf { it.isNotBlank() }
    val out: File get() = File(System.getProperty("moto3d.out")?.takeIf { it.isNotBlank() } ?: "build/moto3d").also { it.mkdirs() }
    val shots: List<String> get() = (System.getProperty("moto3d.shots") ?: "all").split(",")

    /** Frames drawn before each picture is taken: one more or fewer shows what moves, such as the wheels. */
    val frames: Int get() = System.getProperty("moto3d.frames")?.toIntOrNull() ?: 3

    fun wanted(name: String) = "all" in shots || name in shots

    fun load() {
        System.load("$jni/libfilament-jni.so")
        System.load("$jni/libgltfio-jni.so")
        Filament3D.backend = Engine.Backend.VULKAN
    }

    /** Writes a plain PPM picture. (Read back through Vulkan, the rows already run top-down.) */
    fun save(name: String, w: Int, h: Int, rgba: ByteBuffer) {
        val px = ByteArray(w * h * 3)
        for (i in 0 until w * h) {
            px[i * 3] = rgba.get(i * 4)
            px[i * 3 + 1] = rgba.get(i * 4 + 1)
            px[i * 3 + 2] = rgba.get(i * 4 + 2)
        }
        File(out, "$name.ppm").outputStream().use {
            it.write("P6\n$w $h\n255\n".toByteArray())
            it.write(px)
        }
    }
}
