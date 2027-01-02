package com.vfast.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.sin

/**
 * Neko's sound effects. The Windows build ships tiny 8-bit WAVs; here the same names are little
 * square-wave tones generated on the fly, so the APK stays small and the toggles sound the same.
 */
object NekoSound {
    private const val RATE = 22050

    // Each note is (frequency Hz, length ms); frequency 0 is a short pause.
    private val tones: Map<String, List<Pair<Int, Int>>> = mapOf(
        "tap" to listOf(620 to 38),
        "select" to listOf(780 to 45),
        "open" to listOf(520 to 40, 780 to 60),
        "close" to listOf(780 to 40, 520 to 60),
        "test" to listOf(900 to 70, 0 to 20, 900 to 70),
        "connect" to listOf(523 to 70, 659 to 70, 784 to 70, 1047 to 130),
        "disconnect" to listOf(784 to 70, 659 to 70, 523 to 70, 392 to 130),
        "success" to listOf(659 to 60, 880 to 90, 1047 to 110),
        "error" to listOf(196 to 120, 0 to 30, 165 to 160),
        "delete" to listOf(440 to 60, 330 to 60, 220 to 110),
        "toggle_on" to listOf(660 to 40, 990 to 70),
        "toggle_off" to listOf(660 to 40, 440 to 70),
        "scroll" to listOf(1200 to 18),
        "talk" to listOf(980 to 22),
        "swipe" to listOf(900 to 25, 1150 to 32),
    )

    fun play(ctx: Context, name: String, enabled: Boolean) {
        if (!enabled) return
        val notes = tones[name] ?: return
        Thread {
            var track: AudioTrack? = null
            try {
                var total = 0
                for ((_, ms) in notes) total += RATE * ms / 1000
                val samples = ShortArray(total)
                var at = 0
                for ((freq, ms) in notes) {
                    val count = RATE * ms / 1000
                    if (freq > 0) {
                        for (i in 0 until count) {
                            val phase = (i.toDouble() * freq / RATE) % 1.0
                            val square = if (phase < 0.5) 1.0 else -1.0
                            val edge = minOf(i, count - 1 - i).coerceAtMost(80) / 80.0
                            samples[at + i] = (square * edge * 5200.0).toInt().toShort()
                        }
                    }
                    at += count
                }
                val bytes = samples.size * 2
                track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(bytes)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                track.write(samples, 0, samples.size)
                track.play()
                Thread.sleep((total * 1000L / RATE) + 30)
            } catch (_: Throwable) {
            } finally {
                runCatching { track?.stop() }
                runCatching { track?.release() }
            }
        }.start()
    }
}
