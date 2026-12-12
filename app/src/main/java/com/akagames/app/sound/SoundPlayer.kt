package com.akagames.app.sound

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Plays the [Sfx] effects. On first use it renders them once into the app's cache as WAV files
 * and loads them into a [SoundPool], which can play several at once with low latency.
 */
class SoundPlayer(private val context: Context, scope: CoroutineScope) {
    private val pool: SoundPool? = runCatching {
        SoundPool.Builder()
            .setMaxStreams(8)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            .build()
    }.getOrNull()
    private val ids = ConcurrentHashMap<Sfx, Int>()
    private val loaded = ConcurrentHashMap.newKeySet<Int>()

    init {
        pool?.setOnLoadCompleteListener { _, id, status -> if (status == 0) loaded += id }
        scope.launch {
            runCatching {
                val dir = File(context.cacheDir, "sfx").apply { mkdirs() }
                for (sfx in Sfx.entries) {
                    val file = File(dir, "v$VERSION-${sfx.name}.wav")
                    if (!file.exists()) {
                        val tmp = File(dir, "${file.name}.tmp")
                        tmp.writeBytes(SfxSynth.wav(SfxSynth.render(sfx)))
                        tmp.renameTo(file)
                    }
                    pool?.load(file.path, 1)?.let { ids[sfx] = it }
                }
            }
        }
    }

    /** Plays [sfx] at [volume] (0..1), scaled by the effect's own gain. Does nothing until it has loaded. */
    fun play(sfx: Sfx, volume: Float) {
        val id = ids[sfx] ?: return
        if (id !in loaded) return
        val v = (volume * sfx.gain).coerceIn(0f, 1f)
        if (v > 0f) pool?.play(id, v, v, 1, 0, 1f)
    }

    private companion object {
        /** Bump when the sounds change, so old cached files are not reused. */
        const val VERSION = 1
    }
}
