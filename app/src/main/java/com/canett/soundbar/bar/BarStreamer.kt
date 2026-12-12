package com.canett.soundbar.bar

import com.canett.soundbar.t
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlin.math.max
import kotlin.math.min

/**
 * La BusyBar ne lit pas de flux : seulement des fichiers. On découpe donc le son en
 * tranches .snd, on envoie chacune pendant que la précédente joue (en tournant sur
 * quelques noms de fichier), et on lance chacune à l'heure où la précédente finit.
 */
class BarStreamer(
    private val client: BarClient,
    private val scope: CoroutineScope,
    chunkSeconds: Int,
    private val prebufferMs: Long,
    private val leadMs: Long,
    private val listener: Listener,
) {
    interface Listener {
        fun onStats(stats: Stats)
        fun onError(message: String)
    }

    data class Stats(
        val playing: Boolean = false,
        val kbPerSec: Int = 0,
        val gaps: Int = 0,
        val dropped: Int = 0,
        val latencyMs: Long = 0,
    )

    private class Chunk(val pcm: ShortArray)
    private class Ready(val file: String, val durMs: Long)

    private val chunkSamples = Pcm.RATE * chunkSeconds.coerceIn(1, 30)
    private var buf = ShortArray(chunkSamples)
    private var fill = 0
    private val input = Channel<Chunk>(2)
    private val ready = Channel<Ready>(Channel.UNLIMITED)

    // Une tranche garde son fichier tant qu'elle n'a pas fini de jouer.
    private val slots = Semaphore(SLOTS - 1)
    private val jobs = ArrayList<Job>()

    @Volatile private var holdUntil = 0L
    @Volatile private var stats = Stats()
    @Volatile private var lastUploadMs = 0L
    @Volatile private var stopped = false

    /** Décalage approximatif entre ce qui entre et ce que la barre joue. */
    val latencyMs: Long
        get() = chunkSamples * 1000L / Pcm.RATE + lastUploadMs + prebufferMs + leadMs

    fun start() {
        jobs += scope.launch(Dispatchers.IO) { uploadLoop() }
        jobs += scope.launch(Dispatchers.IO) { playLoop() }
    }

    fun stop() {
        stopped = true
        jobs.forEach { it.cancel() }
        input.close()
    }

    /** Son mono 44,1 kHz. À appeler depuis un seul fil (lecteur, micro ou capture). */
    fun push(src: ShortArray, n: Int) {
        if (stopped) return
        var off = 0
        while (off < n) {
            val take = min(n - off, chunkSamples - fill)
            System.arraycopy(src, off, buf, fill, take)
            fill += take
            off += take
            if (fill == chunkSamples) emit()
        }
    }

    /** Envoie ce qui reste (fin de la liste de lecture). */
    fun flush() {
        if (fill > Pcm.RATE / 5) emit() else fill = 0
    }

    /** Un message vocal passe : on laisse la barre tranquille pendant [ms]. */
    fun hold(ms: Long) {
        holdUntil = SystemClock.elapsedRealtime() + ms
    }

    private fun isHeld() = SystemClock.elapsedRealtime() < holdUntil

    private fun emit() {
        val pcm = if (fill == chunkSamples) buf else buf.copyOf(fill)
        buf = ShortArray(chunkSamples)
        fill = 0
        if (input.trySend(Chunk(pcm)).isFailure && !stopped) {
            // L'envoi ne suit pas : le Wi-Fi est trop lent, on saute une tranche.
            stats = stats.copy(dropped = stats.dropped + 1)
            listener.onStats(stats)
        }
    }

    private suspend fun uploadLoop() {
        var seq = 0L
        var failures = 0
        try {
            for (chunk in input) {
                slots.acquire()
                val file = "s${seq % SLOTS}.snd"
                val bytes = Pcm.toBytes(chunk.pcm)
                val t0 = SystemClock.elapsedRealtime()
                try {
                    client.upload(file, bytes)
                } catch (e: CancellationException) {
                    slots.release()
                    throw e
                } catch (e: Exception) {
                    slots.release()
                    failures++
                    if (!stopped) listener.onError(e.message ?: t("st.sendFailed"))
                    if (failures >= 3) delay(2000)
                    continue
                }
                failures = 0
                val dt = max(1L, SystemClock.elapsedRealtime() - t0)
                lastUploadMs = dt
                stats = stats.copy(kbPerSec = (bytes.size / dt).toInt(), latencyMs = latencyMs)
                listener.onStats(stats)
                ready.send(Ready(file, Pcm.durationMs(chunk.pcm.size)))
                seq++
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!stopped) listener.onError(t("st.sendStopped", "e" to e.message))
        }
    }

    private suspend fun playLoop() {
        var started = false
        var nextStart = 0L
        var current: Ready? = null
        try {
            for (r in ready) {
                if (isHeld()) {
                    if (current != null) slots.release()
                    current = null
                    slots.release()
                    started = false
                    continue
                }
                if (!started) {
                    if (prebufferMs > 0) delay(prebufferMs)
                    if (isHeld()) {
                        slots.release()
                        continue
                    }
                    val now = SystemClock.elapsedRealtime()
                    safePlay(r.file)
                    nextStart = now + leadMs + r.durMs
                    started = true
                } else {
                    val target = nextStart - leadMs
                    val now = SystemClock.elapsedRealtime()
                    var start = nextStart
                    if (now < target) {
                        delay(target - now)
                    } else if (now > target + LATE_TOLERANCE_MS) {
                        // La tranche est arrivée trop tard : un petit blanc s'entend.
                        stats = stats.copy(gaps = stats.gaps + 1)
                        start = now + leadMs
                    }
                    if (isHeld()) {
                        slots.release()
                        if (current != null) slots.release()
                        current = null
                        started = false
                        continue
                    }
                    safePlay(r.file)
                    nextStart = start + r.durMs
                }
                if (current != null) slots.release()
                current = r
                stats = stats.copy(playing = true, latencyMs = latencyMs)
                listener.onStats(stats)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!stopped) listener.onError(t("st.playStopped", "e" to e.message))
        }
    }

    private fun safePlay(file: String) {
        try {
            client.play(file)
        } catch (e: Exception) {
            if (!stopped) listener.onError(e.message ?: t("st.playRefused"))
        }
    }

    private companion object {
        const val SLOTS = 5
        const val LATE_TOLERANCE_MS = 30L
    }
}
