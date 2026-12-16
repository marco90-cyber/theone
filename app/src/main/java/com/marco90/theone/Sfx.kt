package com.marco90.theone

import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/** Suoni semplici generati al volo, senza file audio. */
object Sfx {
    private const val RATE = 22050
    private val tracks = HashMap<String, AudioTrack?>()

    // Nota: frequenza in Hz, durata in millisecondi.
    private val SOUNDS = mapOf(
        "tap" to listOf(900 to 25),
        "play" to listOf(520 to 55, 780 to 70),
        "draw" to listOf(330 to 80, 250 to 90),
        "special" to listOf(440 to 70, 660 to 70, 880 to 110),
        "skip" to listOf(300 to 110, 240 to 140),
        "color" to listOf(600 to 80, 800 to 100),
        "one" to listOf(523 to 90, 659 to 90, 784 to 90, 1047 to 220),
        "win" to listOf(523 to 100, 659 to 100, 784 to 100, 1047 to 140, 784 to 90, 1047 to 90, 1319 to 380),
        "lose" to listOf(392 to 220, 330 to 220, 262 to 420),
    )

    private fun build(name: String): AudioTrack? {
        val notes = SOUNDS[name] ?: return null
        val total = notes.sumOf { RATE * it.second / 1000 }
        val pcm = ShortArray(total)
        var at = 0
        for ((freq, ms) in notes) {
            val n = RATE * ms / 1000
            for (i in 0 until n) {
                val env = min(1f, min(i / 120f, (n - i) / 400f))
                pcm[at + i] = (sin(2 * PI * freq * i / RATE) * env * 9000).toInt().toShort()
            }
            at += n
        }
        @Suppress("DEPRECATION")
        val t = AudioTrack(AudioManager.STREAM_MUSIC, RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT, pcm.size * 2, AudioTrack.MODE_STATIC)
        t.write(pcm, 0, pcm.size)
        return t
    }

    fun play(name: String) {
        try {
            val t = tracks.getOrPut(name) { build(name) } ?: return
            t.stop()
            t.reloadStaticData()
            t.play()
        } catch (_: Throwable) {
        }
    }
}
