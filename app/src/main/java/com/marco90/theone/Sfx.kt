package com.marco90.theone

import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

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
        "hit" to listOf(180 to 90, 130 to 200),
        "no" to listOf(220 to 60, 196 to 90),
        "goal" to listOf(784 to 90, 988 to 90, 1175 to 90, 1568 to 260),
        "color" to listOf(600 to 80, 800 to 100),
        "one" to listOf(523 to 90, 659 to 90, 784 to 90, 1047 to 220),
        "win" to listOf(523 to 100, 659 to 100, 784 to 100, 1047 to 140, 784 to 90, 1047 to 90, 1319 to 380),
        "lose" to listOf(392 to 220, 330 to 220, 262 to 420),
    )

    /** Durata del fruscio di carta, in millisecondi. */
    private val SWISH = mapOf("play" to 120, "draw" to 170, "special" to 140)

    private fun build(name: String): AudioTrack? {
        val notes = SOUNDS[name] ?: return null
        val swish = SWISH[name] ?: 0
        val tail = if (notes.last().second > 60) RATE * 90 / 1000 else 0
        val total = max(notes.sumOf { RATE * it.second / 1000 } + tail, RATE * swish / 1000)
        val mixed = FloatArray(total)
        var at = 0
        for ((freq, ms) in notes) {
            // Ogni nota si spegne piano, come un tasto di marimba, e copre l'inizio della successiva.
            val n = min(RATE * ms / 1000 + tail, total - at)
            for (i in 0 until n) {
                val env = min(1f, i / 60f) * exp(-3.2f * i / n) * min(1f, (n - i) / 200f)
                val w = 2 * PI * freq * i / RATE
                mixed[at + i] += ((sin(w) + .35 * sin(2 * w) + .12 * sin(4 * w)) * env).toFloat() * .42f
            }
            at += RATE * ms / 1000
        }
        // Fruscio di carta.
        if (swish > 0) {
            val n = RATE * swish / 1000
            val rnd = Random(3)
            var low = 0f
            for (i in 0 until n) {
                low += (rnd.nextFloat() * 2 - 1 - low) * .45f
                val k = i.toFloat() / n
                mixed[i] += low * sin(PI * k).toFloat() * (1 - k) * .9f
            }
        }
        val pcm = ShortArray(total) { (mixed[it].coerceIn(-1f, 1f) * 15000).toInt().toShort() }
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
