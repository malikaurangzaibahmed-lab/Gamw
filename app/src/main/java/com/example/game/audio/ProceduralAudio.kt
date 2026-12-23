package com.example.game.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Lightweight zero-asset synthesized sound effects for Atlas Horizon.
 */
class ProceduralAudio {
    @Volatile
    var muted: Boolean = false

    private val executor = Executors.newSingleThreadExecutor()
    private val sampleRate = 22050

    fun playSlash() = playSweep(420.0, 140.0, 0.11, 0.25)
    fun playPulse() = playSweep(920.0, 260.0, 0.14, 0.22)
    fun playHarvest() = playChord(doubleArrayOf(523.25, 659.25, 783.99), 0.16, 0.20)
    fun playHit() = playSweep(190.0, 62.0, 0.09, 0.28)
    fun playEnterVehicle() = playSweep(120.0, 310.0, 0.18, 0.22)
    fun playWarp() = playSweep(220.0, 1180.0, 0.36, 0.24)
    fun playUpgrade() = playChord(doubleArrayOf(440.0, 554.37, 659.25, 880.0), 0.28, 0.22)
    fun playFlare() = playSweep(320.0, 980.0, 0.26, 0.22)

    private fun playSweep(startHz: Double, endHz: Double, durSec: Double, volume: Double) {
        if (muted) return
        executor.execute {
            try {
                val count = (sampleRate * durSec).toInt()
                val pcm = ShortArray(count)
                var phase = 0.0
                for (i in 0 until count) {
                    val t = i.toDouble() / count
                    val freq = startHz + (endHz - startHz) * t
                    phase += 2.0 * PI * freq / sampleRate
                    val env = exp(-t * 4.5) * (1.0 - t)
                    pcm[i] = (sin(phase) * env * volume * Short.MAX_VALUE).toInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                }
                emitPcm(pcm)
            } catch (_: Exception) { }
        }
    }

    private fun playChord(freqs: DoubleArray, durSec: Double, volume: Double) {
        if (muted) return
        executor.execute {
            try {
                val count = (sampleRate * durSec).toInt()
                val pcm = ShortArray(count)
                for (i in 0 until count) {
                    val t = i.toDouble() / count
                    var mix = 0.0
                    for (f in freqs) {
                        mix += sin(2.0 * PI * f * i / sampleRate)
                    }
                    mix /= freqs.size
                    val env = exp(-t * 3.8)
                    pcm[i] = (mix * env * volume * Short.MAX_VALUE).toInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                }
                emitPcm(pcm)
            } catch (_: Exception) { }
        }
    }

    private fun emitPcm(pcm: ShortArray) {
        val bytes = pcm.size * 2
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(bytes)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        track.write(pcm, 0, pcm.size)
        track.play()
        Thread.sleep((pcm.size * 1000L) / sampleRate + 25L)
        track.release()
    }

    fun release() {
        executor.shutdownNow()
    }
}
