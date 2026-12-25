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
class SoundPlayer(private val context: Context, private val scope: CoroutineScope) {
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
    private val asked = ConcurrentHashMap.newKeySet<Sfx>()
    private val loaded = ConcurrentHashMap.newKeySet<Int>()

    init {
        pool?.setOnLoadCompleteListener { _, id, status -> if (status == 0) loaded += id }
        scope.launch {
            runCatching {
                for (sfx in Sfx.entries) if (!sfx.onDemand) load(sfx)
            }
        }
    }

    /** Loads a game's [Sfx.onDemand] sounds, when that game is opened. */
    fun prepare(sounds: List<Sfx>) {
        scope.launch { runCatching { for (sfx in sounds) if (asked.add(sfx)) load(sfx) } }
    }

    private fun load(sfx: Sfx) {
        val dir = File(context.cacheDir, "sfx").apply { mkdirs() }
        val file = File(dir, "v$VERSION-${sfx.name}${if (sfx.take > 1) "-${sfx.take}" else ""}.wav")
        if (!file.exists()) {
            val tmp = File(dir, "${file.name}.tmp")
            tmp.writeBytes(SfxSynth.wav(SfxSynth.render(sfx)))
            tmp.renameTo(file)
        }
        pool?.load(file.path, 1)?.let { ids[sfx] = it }
    }

    /** Plays [sfx] at [volume] (0..1), scaled by the effect's own gain, at playback [rate] (0.5..2). Does nothing until it has loaded. */
    fun play(sfx: Sfx, volume: Float, rate: Float = 1f) {
        val id = ids[sfx] ?: return
        if (id !in loaded) return
        val v = (volume * sfx.gain).coerceIn(0f, 1f)
        if (v > 0f) pool?.play(id, v, v, 1, 0, rate.coerceIn(0.5f, 2f))
    }

    /** Starts [sfx] looping at [volume] and playback [rate] (0.5..2). Returns the stream to adjust, or 0 if not loaded yet. */
    fun loop(sfx: Sfx, volume: Float, rate: Float): Int {
        val id = ids[sfx] ?: return 0
        if (id !in loaded) return 0
        val v = (volume * sfx.gain).coerceIn(0f, 1f)
        return pool?.play(id, v, v, 2, -1, rate.coerceIn(0.5f, 2f)) ?: 0
    }

    fun adjust(stream: Int, sfx: Sfx, volume: Float, rate: Float) {
        if (stream == 0) return
        val v = (volume * sfx.gain).coerceIn(0f, 1f)
        pool?.setVolume(stream, v, v)
        pool?.setRate(stream, rate.coerceIn(0.5f, 2f))
    }

    fun stop(stream: Int) {
        if (stream != 0) pool?.stop(stream)
    }

    private companion object {
        /** Bump when the sounds change, so old cached files are not reused. */
        const val VERSION = 5
    }
}
