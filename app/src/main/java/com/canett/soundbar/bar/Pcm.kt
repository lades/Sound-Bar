package com.canett.soundbar.bar

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Le seul format que la BusyBar sait jouer (.snd) : PCM 16 bits signé, mono,
 * 44,1 kHz, petit-boutiste, sans en-tête.
 */
object Pcm {
    const val RATE = 44100

    /** Octets par seconde de son : environ 88 Ko/s à envoyer en continu. */
    const val BYTES_PER_SECOND = RATE * 2

    fun toBytes(a: ShortArray, n: Int = a.size): ByteArray {
        val out = ByteArray(n * 2)
        var j = 0
        for (i in 0 until n) {
            val v = a[i].toInt()
            out[j++] = (v and 0xFF).toByte()
            out[j++] = ((v shr 8) and 0xFF).toByte()
        }
        return out
    }

    fun durationMs(samples: Int): Long = samples * 1000L / RATE

    fun silence(ms: Int): ShortArray = ShortArray(RATE * ms / 1000)

    fun concat(vararg parts: ShortArray): ShortArray {
        val out = ShortArray(parts.sumOf { it.size })
        var o = 0
        for (p in parts) {
            System.arraycopy(p, 0, out, o, p.size)
            o += p.size
        }
        return out
    }

    /** Retire les bords (le bruit du doigt sur l'écran au début et à la fin). */
    fun trim(a: ShortArray, startMs: Int, endMs: Int): ShortArray {
        val s = RATE * startMs / 1000
        val e = a.size - RATE * endMs / 1000
        return if (e - s < RATE / 4) a else a.copyOfRange(s, e)
    }

    /** Monte la voix au plus fort sans saturer ; gain plafonné pour ne pas gonfler le souffle. */
    fun normalize(a: ShortArray, maxGain: Float = 8f): ShortArray {
        var peak = 1
        for (s in a) peak = max(peak, abs(s.toInt()))
        val gain = min(maxGain, 29000f / peak)
        return ShortArray(a.size) { i -> (a[i] * gain).roundToInt().coerceIn(-32768, 32767).toShort() }
    }

    /** Gain avec écrêtage doux, pour le micro en direct. */
    fun gain(a: ShortArray, n: Int, g: Float) {
        if (g <= 1.01f) return
        for (i in 0 until n) {
            val x = a[i] / 32768f * g
            a[i] = (tanh(x) * 32767f).toInt().toShort()
        }
    }

    /** « Ding-dong » d'annonce, synthétisé (mi puis do, timbre de cloche). */
    fun chime(): ShortArray {
        val notes = doubleArrayOf(659.25, 523.25)
        val noteLen = (RATE * 0.6).toInt()
        val step = (RATE * 0.42).toInt()
        val out = FloatArray(step * (notes.size - 1) + noteLen + RATE / 5)
        for (k in notes.indices) {
            val f = notes[k]
            for (i in 0 until noteLen) {
                val t = i.toDouble() / RATE
                val env = exp(-4.0 * t) * min(1.0, i / 180.0)
                val v = sin(2 * PI * f * t) + 0.3 * sin(4 * PI * f * t) + 0.1 * sin(6 * PI * f * t)
                out[k * step + i] += (v * env * 0.5).toFloat()
            }
        }
        return ShortArray(out.size) { i -> (out[i] * 32767f).roundToInt().coerceIn(-32768, 32767).toShort() }
    }
}

/**
 * Ramène n'importe quel PCM (16 bits ou flottant, 1 à 8 canaux, toute fréquence)
 * en mono 44,1 kHz, par interpolation linéaire. Un seul fil doit l'alimenter.
 */
class MonoConverter(private val sink: (ShortArray, Int) -> Unit) {
    private var channels = 1
    private var step = 1.0
    private var t = 1.0
    private var prev = 0f
    private var mono = FloatArray(8192)
    private var out = ShortArray(8192)

    fun configure(sampleRate: Int, channelCount: Int) {
        channels = max(1, channelCount)
        step = if (sampleRate > 0) sampleRate.toDouble() / Pcm.RATE else 1.0
        t = 1.0
        prev = 0f
    }

    /** PCM 16 bits entrelacé, dans l'ordre natif (celui d'ExoPlayer). */
    fun feedPcm16(buffer: ByteBuffer) {
        val b = buffer.duplicate().order(ByteOrder.nativeOrder())
        val frames = b.remaining() / (2 * channels)
        ensureMono(frames)
        for (i in 0 until frames) {
            var s = 0f
            for (c in 0 until channels) s += b.short.toFloat()
            mono[i] = s / channels
        }
        resample(frames)
    }

    /** PCM flottant entrelacé (-1..1), ordre natif. */
    fun feedFloat(buffer: ByteBuffer) {
        val b = buffer.duplicate().order(ByteOrder.nativeOrder())
        val frames = b.remaining() / (4 * channels)
        ensureMono(frames)
        for (i in 0 until frames) {
            var s = 0f
            for (c in 0 until channels) s += b.float
            mono[i] = s / channels * 32767f
        }
        resample(frames)
    }

    /** Échantillons 16 bits entrelacés (AudioRecord). */
    fun feedShorts(a: ShortArray, n: Int) {
        val frames = n / channels
        ensureMono(frames)
        var j = 0
        for (i in 0 until frames) {
            var s = 0f
            for (c in 0 until channels) s += a[j++].toFloat()
            mono[i] = s / channels
        }
        resample(frames)
    }

    private fun ensureMono(n: Int) {
        if (mono.size < n) mono = FloatArray(n)
    }

    private fun ensureOut(n: Int) {
        if (out.size < n) out = ShortArray(n)
    }

    // Repère : `prev` est à la position 0, mono[j] à la position j + 1.
    private fun resample(n: Int) {
        if (n <= 0) return
        if (step == 1.0) {
            ensureOut(n)
            for (i in 0 until n) out[i] = clip(mono[i])
            prev = mono[n - 1]
            sink(out, n)
            return
        }
        ensureOut((n / step).toInt() + 4)
        var k = 0
        while (t < n) {
            val i = t.toInt()
            val frac = (t - i).toFloat()
            val a = if (i == 0) prev else mono[i - 1]
            val b = mono[i]
            out[k++] = clip(a + (b - a) * frac)
            t += step
        }
        t -= n
        prev = mono[n - 1]
        if (k > 0) sink(out, k)
    }

    private fun clip(v: Float): Short = v.roundToInt().coerceIn(-32768, 32767).toShort()
}
