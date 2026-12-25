package com.akagames.app.sound

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.Process

/** A sound made as it plays, [render]ed a little at a time. */
interface LiveVoice {
    /** Draws the next [n] samples into [out], each -1..1. */
    fun render(out: FloatArray, n: Int = out.size)
}

/**
 * Plays a [LiveVoice] live, on its own thread: an engine's sound is made as it runs, so it
 * follows every change of revs, gear and throttle at once. [set] the engine each frame; [release]
 * when the ride ends. While [active] is false the speaker is let go and nothing is drawn.
 */
class EngineAudio private constructor(private val voice: LiveVoice, private var track: AudioTrack) {
    @Volatile private var running = true
    @Volatile var active = false
    private val thread = Thread({ loop() }, "engine-audio")

    init {
        thread.start()
    }

    /** The engine now: its [rpm], [load] (0..1), [wind] (0..1) and [volume] (0..1). */
    fun set(rpm: Float, load: Float, wind: Float, volume: Float) {
        val v = voice as? EngineVoice ?: return
        v.rpm = rpm
        v.load = load
        v.wind = wind
        v.gain = volume
    }

    fun release() {
        running = false
        thread.interrupt()
    }

    private fun loop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
        val buf = FloatArray(CHUNK)
        val pcm = ShortArray(CHUNK)
        var playing = false
        var failures = 0
        try {
            while (running) {
                if (!active) {
                    if (playing) {
                        track.pause()
                        track.flush()
                        playing = false
                    }
                    try {
                        Thread.sleep(40)
                    } catch (_: InterruptedException) {
                    }
                    continue
                }
                voice.render(buf)
                for (i in 0 until CHUNK) pcm[i] = (buf[i] * 32000f).toInt().toShort()
                if (!playing) {
                    track.play()
                    playing = true
                }
                // Blocks until there is room: that paces the loop.
                if (track.write(pcm, 0, CHUNK) >= 0) {
                    failures = 0
                } else {
                    // The phone's audio service restarted: the old track is dead, so open a new one.
                    if (++failures > MAX_FAILURES) break
                    track.release()
                    track = newTrack() ?: break
                    playing = false
                }
            }
        } catch (_: Throwable) {
        } finally {
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }

    companion object {
        const val RATE = 22050
        private const val CHUNK = 512
        /** New tracks tried in a row before giving up on the sound. */
        private const val MAX_FAILURES = 3

        /** Starts an engine of [layout], or null where sound can't play (or under test). */
        fun start(layout: EngineLayout): EngineAudio? = start(EngineVoice(layout, RATE))

        /** Plays [voice] (made for [RATE] Hz), or null where sound can't play (or under test). */
        fun start(voice: LiveVoice): EngineAudio? {
            if (Build.FINGERPRINT == "robolectric") return null
            return newTrack()?.let { EngineAudio(voice, it) }
        }

        private fun newTrack(): AudioTrack? = runCatching {
            val min = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(maxOf(min, CHUNK * 2 * 4))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            if (track.state != AudioTrack.STATE_INITIALIZED) {
                track.release()
                null
            } else {
                track
            }
        }.getOrNull()
    }
}
