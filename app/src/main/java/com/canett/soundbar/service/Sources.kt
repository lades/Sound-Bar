package com.canett.soundbar.service

import com.canett.soundbar.t
import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import androidx.annotation.RequiresApi
import com.canett.soundbar.bar.BarStreamer
import com.canett.soundbar.bar.MonoConverter
import com.canett.soundbar.bar.Pcm
import kotlin.math.abs
import kotlin.math.max

/** Une source de son qui alimente la diffusion vers la barre. */
interface Source {
    fun start()
    fun stop()
    fun next() {}
}

/** Le micro du téléphone, en continu. */
class MicSource(
    private val streamer: BarStreamer,
    private val gain: Float,
    private val onProblem: (String) -> Unit,
) : Source {
    @Volatile private var running = false
    private var thread: Thread? = null

    override fun start() {
        running = true
        val t = Thread({ loop() }, "soundbar-micro")
        thread = t
        t.start()
    }

    @SuppressLint("MissingPermission")
    private fun loop() {
        val min = AudioRecord.getMinBufferSize(Pcm.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                Pcm.RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                max(min, Pcm.RATE),
            )
        } catch (e: Exception) {
            onProblem(t("src.micUnavailable"))
            return
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            onProblem(t("src.micBusy"))
            return
        }
        val buf = ShortArray(Pcm.RATE / 20)
        try {
            rec.startRecording()
            while (running) {
                val n = rec.read(buf, 0, buf.size)
                if (n < 0) {
                    onProblem(t("src.micRead", "e" to n))
                    break
                }
                if (n > 0) {
                    Pcm.gain(buf, n, gain)
                    streamer.push(buf, n)
                }
            }
        } catch (e: Exception) {
            onProblem(t("src.mic", "e" to e.message))
        } finally {
            try {
                rec.stop()
            } catch (e: Exception) {
                // déjà arrêté
            }
            rec.release()
        }
    }

    override fun stop() {
        running = false
        thread?.join(800)
        thread = null
    }
}

/** Tout ce que joue le téléphone (Android 10 et plus), par la capture de lecture. */
@RequiresApi(29)
class CaptureSource(
    private val projection: MediaProjection,
    private val streamer: BarStreamer,
    private val onProblem: (String) -> Unit,
) : Source {
    @Volatile private var running = false
    private var thread: Thread? = null
    private val converter = MonoConverter { pcm, n -> streamer.push(pcm, n) }

    override fun start() {
        running = true
        val t = Thread({ loop() }, "soundbar-capture")
        thread = t
        t.start()
    }

    @SuppressLint("MissingPermission")
    private fun build(rate: Int, mask: Int): AudioRecord? = try {
        val config = AudioPlaybackCaptureConfiguration.Builder(projection)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .build()
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(rate)
            .setChannelMask(mask)
            .build()
        val min = AudioRecord.getMinBufferSize(rate, mask, AudioFormat.ENCODING_PCM_16BIT)
        val r = AudioRecord.Builder()
            .setAudioFormat(format)
            .setBufferSizeInBytes(max(min, rate * 2))
            .setAudioPlaybackCaptureConfig(config)
            .build()
        if (r.state == AudioRecord.STATE_INITIALIZED) {
            r
        } else {
            r.release()
            null
        }
    } catch (e: Exception) {
        null
    }

    private fun loop() {
        var rate = Pcm.RATE
        var channels = 1
        var rec = build(Pcm.RATE, AudioFormat.CHANNEL_IN_MONO)
        if (rec == null) {
            rate = 48000
            channels = 2
            rec = build(48000, AudioFormat.CHANNEL_IN_STEREO)
        }
        if (rec == null) {
            onProblem(t("src.captureImpossible"))
            return
        }
        converter.configure(rate, channels)
        val buf = ShortArray(rate / 20 * channels)
        try {
            rec.startRecording()
            while (running) {
                val n = rec.read(buf, 0, buf.size)
                if (n < 0) {
                    onProblem(t("src.captureInterrupted", "e" to n))
                    break
                }
                if (n > 0) converter.feedShorts(buf, n)
            }
        } catch (e: Exception) {
            onProblem(t("src.capture", "e" to e.message))
        } finally {
            try {
                rec.stop()
            } catch (e: Exception) {
                // déjà arrêtée
            }
            rec.release()
        }
    }

    override fun stop() {
        running = false
        thread?.join(800)
        thread = null
        try {
            projection.stop()
        } catch (e: Exception) {
            // déjà arrêtée
        }
    }
}

/** Enregistre un message vocal (touché pour parler, touché pour envoyer). */
class PttRecorder {
    @Volatile private var running = false
    private var thread: Thread? = null
    private val parts = ArrayList<ShortArray>()

    @Volatile var level = 0f
        private set
    @Volatile var samples = 0
        private set
    val isRunning: Boolean get() = running

    /** Démarre l'enregistrement ; faux si le micro est indisponible. */
    @SuppressLint("MissingPermission")
    fun start(maxSeconds: Int = 60): Boolean {
        synchronized(parts) { parts.clear() }
        samples = 0
        level = 0f
        val min = AudioRecord.getMinBufferSize(Pcm.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                Pcm.RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                max(min, Pcm.RATE),
            )
        } catch (e: Exception) {
            return false
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            return false
        }
        running = true
        val t = Thread({
            try {
                rec.startRecording()
                while (running && samples < Pcm.RATE * maxSeconds) {
                    val buf = ShortArray(Pcm.RATE / 20)
                    val n = rec.read(buf, 0, buf.size)
                    if (n < 0) break
                    if (n == 0) continue
                    var peak = 0
                    for (i in 0 until n) peak = max(peak, abs(buf[i].toInt()))
                    level = peak / 32768f
                    synchronized(parts) { parts.add(if (n == buf.size) buf else buf.copyOf(n)) }
                    samples += n
                }
            } catch (e: Exception) {
                // on garde ce qui a été enregistré
            } finally {
                running = false
                try {
                    rec.stop()
                } catch (e: Exception) {
                    // déjà arrêté
                }
                rec.release()
            }
        }, "soundbar-message")
        thread = t
        t.start()
        return true
    }

    /** Arrête et rend le son enregistré. */
    fun stop(): ShortArray {
        running = false
        thread?.join(1500)
        thread = null
        return synchronized(parts) { Pcm.concat(*parts.toTypedArray()).also { parts.clear() } }
    }

    fun cancel() {
        running = false
        thread?.join(1500)
        thread = null
        synchronized(parts) { parts.clear() }
    }
}
