package com.canett.soundbar

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import com.canett.soundbar.bar.BarClient
import com.canett.soundbar.bar.Pcm
import com.canett.soundbar.data.Store
import com.canett.soundbar.radio.RadioBrowser
import com.canett.soundbar.radio.Station
import com.canett.soundbar.service.BarService
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max

data class Track(val uri: Uri, val name: String)

/** Les commandes de l'interface : lancer, arrêter, envoyer un message, tester la barre. */
object Engine {
    val io = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, e -> Log.w("SoundBar", "io", e) },
    )

    /** Morceaux choisis, lus par le service (une liste peut être trop longue pour un Intent). */
    @Volatile var pendingFiles: List<Track> = emptyList()

    private const val MESSAGE_FILE = "message.snd"
    @Volatile private var lastMessageMs = 0L

    fun client(ctx: Context): BarClient? {
        val s = Store.get(ctx).settings.value
        return if (s.host.isBlank()) null else BarClient(s.host, s.token)
    }

    private fun hostReady(ctx: Context): Boolean {
        if (Store.get(ctx).settings.value.host.isBlank()) {
            BarState.say("Indiquez d'abord l'adresse de la BusyBar dans les réglages (roue en haut)")
            return false
        }
        return true
    }

    private fun startService(ctx: Context, intent: Intent) {
        try {
            ContextCompat.startForegroundService(ctx, intent)
        } catch (e: Exception) {
            BarState.say("Impossible de lancer la diffusion : ${e.message}")
        }
    }

    fun playStation(ctx: Context, station: Station) {
        if (!hostReady(ctx)) return
        val intent = Intent(ctx, BarService::class.java)
            .setAction(BarService.ACTION_RADIO)
            .putExtra(BarService.EXTRA_STATION, station.toJson().toString())
        startService(ctx, intent)
        if (!station.isManual) io.launch { RadioBrowser.click(station.uuid) }
    }

    fun playFiles(ctx: Context, tracks: List<Track>, shuffle: Boolean, repeat: Boolean) {
        if (!hostReady(ctx) || tracks.isEmpty()) return
        pendingFiles = tracks
        val intent = Intent(ctx, BarService::class.java)
            .setAction(BarService.ACTION_FILES)
            .putExtra(BarService.EXTRA_SHUFFLE, shuffle)
            .putExtra(BarService.EXTRA_REPEAT, repeat)
        startService(ctx, intent)
    }

    fun startMic(ctx: Context) {
        if (!hostReady(ctx)) return
        startService(ctx, Intent(ctx, BarService::class.java).setAction(BarService.ACTION_MIC))
    }

    fun startCapture(ctx: Context, resultCode: Int, data: Intent) {
        if (!hostReady(ctx)) return
        val intent = Intent(ctx, BarService::class.java)
            .setAction(BarService.ACTION_CAPTURE)
            .putExtra(BarService.EXTRA_RESULT_CODE, resultCode)
            .putExtra(BarService.EXTRA_RESULT_DATA, data)
        startService(ctx, intent)
    }

    fun next(ctx: Context) {
        if (BarState.now.value.mode != BarState.Mode.FILES) return
        ctx.startService(Intent(ctx, BarService::class.java).setAction(BarService.ACTION_NEXT))
    }

    fun stop(ctx: Context) {
        if (BarState.now.value.mode != BarState.Mode.IDLE) {
            ctx.startService(Intent(ctx, BarService::class.java).setAction(BarService.ACTION_STOP))
        } else {
            val c = client(ctx) ?: return
            io.launch {
                try {
                    c.stopAudio()
                } catch (e: Exception) {
                    BarState.say(e.message ?: "Arrêt impossible")
                }
            }
        }
    }

    /** Diffuse un message vocal ; la radio en cours s'efface le temps du message. */
    fun sendMessage(ctx: Context, recorded: ShortArray) {
        val c = client(ctx) ?: run {
            hostReady(ctx)
            return
        }
        val s = Store.get(ctx).settings.value
        io.launch {
            val voice = Pcm.normalize(Pcm.trim(recorded, 80, 180))
            val full = if (s.chime) Pcm.concat(Pcm.chime(), voice, Pcm.silence(300)) else Pcm.concat(voice, Pcm.silence(300))
            val ms = Pcm.durationMs(full.size)
            BarState.say("Envoi du message (${(ms + 500) / 1000} s)…")
            try {
                c.upload(MESSAGE_FILE, Pcm.toBytes(full))
                BarState.streamer?.hold(ms + 1500 + s.leadMs)
                c.play(MESSAGE_FILE)
                lastMessageMs = ms
                BarState.say("Message diffusé")
            } catch (e: Exception) {
                BarState.say("Message non envoyé : ${e.message}")
            }
        }
    }

    fun replayMessage(ctx: Context) {
        val c = client(ctx) ?: run {
            hostReady(ctx)
            return
        }
        if (lastMessageMs <= 0) {
            BarState.say("Aucun message depuis l'ouverture de l'appli")
            return
        }
        val lead = Store.get(ctx).settings.value.leadMs
        io.launch {
            try {
                BarState.streamer?.hold(lastMessageMs + 1500 + lead)
                c.play(MESSAGE_FILE)
            } catch (e: Exception) {
                BarState.say("Rediffusion impossible : ${e.message}")
            }
        }
    }

    fun setVolume(ctx: Context, percent: Int) {
        val c = client(ctx) ?: return
        io.launch {
            try {
                c.setVolume(percent)
            } catch (e: Exception) {
                BarState.say("Volume : ${e.message}")
            }
        }
    }

    suspend fun readVolume(ctx: Context): Int? = withContext(Dispatchers.IO) { client(ctx)?.volume() }

    /** Vérifie que la barre répond et que le code d'accès est bon. */
    suspend fun test(ctx: Context): String = withContext(Dispatchers.IO) {
        val c = client(ctx) ?: return@withContext "Indiquez l'adresse de la BusyBar."
        try {
            val v = c.version()
            val vol = c.volume()
            "Connectée à ${c.base}. API $v" + (vol?.let { ", volume $it %" } ?: "") + "."
        } catch (e: Exception) {
            e.message ?: "Échec"
        }
    }

    /** Écrit « Sound Bar » sur la barre pendant 8 secondes et dit ce qu'elle a répondu. */
    suspend fun testDisplay(ctx: Context): String = withContext(Dispatchers.IO) {
        val c = client(ctx) ?: return@withContext "Indiquez l'adresse de la BusyBar."
        try {
            c.showText("Sound Bar", 8)
            "La barre a accepté l'affichage : « Sound Bar » doit y apparaître 8 secondes."
        } catch (e: Exception) {
            "La barre refuse l'affichage : ${e.message}"
        }
    }

    /** Mesure le débit d'envoi vers la barre et son temps de réponse. */
    suspend fun measure(ctx: Context): String = withContext(Dispatchers.IO) {
        val c = client(ctx) ?: return@withContext "Indiquez l'adresse de la BusyBar."
        try {
            val bytes = ByteArray(Pcm.BYTES_PER_SECOND * 3)
            val t0 = SystemClock.elapsedRealtime()
            c.upload("test.snd", bytes)
            val dt = max(1L, SystemClock.elapsedRealtime() - t0)
            val kb = bytes.size / dt
            val t1 = SystemClock.elapsedRealtime()
            c.play("test.snd")
            val rt = SystemClock.elapsedRealtime() - t1
            try {
                c.stopAudio()
            } catch (e: Exception) {
                // silence de toute façon
            }
            val need = Pcm.BYTES_PER_SECOND / 1000
            val verdict = when {
                kb >= need * 2.5 -> "large marge"
                kb >= need * 1.4 -> "ça devrait passer"
                kb >= need -> "tout juste : allongez les tranches"
                else -> "trop lent pour du son continu : rapprochez la barre de la box"
            }
            "Débit vers la barre : $kb Ko/s (il en faut $need) : $verdict. " +
                "Réponse à l'ordre de lecture : $rt ms (une anticipation proche de cette valeur est un bon départ)."
        } catch (e: Exception) {
            e.message ?: "Échec"
        }
    }
}

/** Lecture des fichiers choisis avec le sélecteur d'Android. */
object Tracks {
    private val audioExtensions = setOf("mp3", "m4a", "aac", "ogg", "oga", "opus", "flac", "wav", "mka", "webm")

    suspend fun fromUris(ctx: Context, uris: List<Uri>): List<Track> = withContext(Dispatchers.IO) {
        uris.map { uri ->
            persist(ctx, uri)
            val name = DocumentFile.fromSingleUri(ctx, uri)?.name ?: uri.lastPathSegment ?: "morceau"
            Track(uri, name.substringBeforeLast('.'))
        }
    }

    suspend fun fromTree(ctx: Context, tree: Uri): List<Track> = withContext(Dispatchers.IO) {
        persist(ctx, tree)
        val root = DocumentFile.fromTreeUri(ctx, tree) ?: return@withContext emptyList()
        val out = ArrayList<Pair<String, Track>>()
        fun walk(dir: DocumentFile, path: String, depth: Int) {
            for (f in dir.listFiles()) {
                if (out.size >= 2000) return
                val name = f.name ?: continue
                if (f.isDirectory) {
                    if (depth < 3) walk(f, "$path$name/", depth + 1)
                } else if (isAudio(name, f.type)) {
                    out += Pair("$path$name".lowercase(), Track(f.uri, name.substringBeforeLast('.')))
                }
            }
        }
        walk(root, "", 0)
        out.sortedBy { it.first }.map { it.second }
    }

    private fun isAudio(name: String, type: String?): Boolean =
        type?.startsWith("audio/") == true || name.substringAfterLast('.', "").lowercase() in audioExtensions

    private fun persist(ctx: Context, uri: Uri) {
        try {
            ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (e: Exception) {
            // pas grave : l'accès vaut au moins jusqu'au redémarrage du téléphone
        }
    }
}
