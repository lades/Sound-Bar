package com.canett.soundbar.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.IntentCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import com.canett.soundbar.BarState
import com.canett.soundbar.BarState.Mode
import com.canett.soundbar.BarState.Now
import com.canett.soundbar.Engine
import com.canett.soundbar.I18n
import com.canett.soundbar.MainActivity
import com.canett.soundbar.R
import com.canett.soundbar.bar.BarClient
import com.canett.soundbar.bar.BarStreamer
import com.canett.soundbar.data.Settings
import com.canett.soundbar.data.Store
import com.canett.soundbar.radio.Playlists
import com.canett.soundbar.radio.Station
import com.canett.soundbar.stage.Stage
import com.canett.soundbar.t
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Service de premier plan : garde la diffusion vivante écran éteint
 * (notification, verrou de veille, Wi-Fi en haute performance).
 */
class BarService : Service() {

    companion object {
        const val ACTION_RADIO = "com.canett.soundbar.RADIO"
        const val ACTION_FILES = "com.canett.soundbar.FILES"
        const val ACTION_MIC = "com.canett.soundbar.MIC"
        const val ACTION_CAPTURE = "com.canett.soundbar.CAPTURE"
        const val ACTION_NEXT = "com.canett.soundbar.NEXT"
        const val ACTION_STOP = "com.canett.soundbar.STOP"
        const val EXTRA_STATION = "station"
        const val EXTRA_SHUFFLE = "shuffle"
        const val EXTRA_REPEAT = "repeat"
        const val EXTRA_RESULT_CODE = "resultCode"
        const val EXTRA_RESULT_DATA = "resultData"
        private const val CHANNEL = "diffusion"
        private const val NOTIFICATION_ID = 7
        private const val TAG = "SoundBar"
    }

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main.immediate + CoroutineExceptionHandler { _, e -> Log.w(TAG, "service", e) },
    )
    private val mainHandler = Handler(Looper.getMainLooper())
    private var source: Source? = null
    private var streamer: BarStreamer? = null
    private var client: BarClient? = null
    @Volatile private var session = 0
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var titleJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, t("svc.channel"), NotificationManager.IMPORTANCE_LOW),
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            shutdown(stopBar = true)
            return START_NOT_STICKY
        }
        when (val action = intent.action ?: ACTION_STOP) {
            ACTION_STOP -> shutdown(stopBar = true)
            ACTION_NEXT -> source?.next()
            else -> begin(action, intent)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        if (source != null || streamer != null) cleanup(stopBar = true)
        scope.cancel()
        super.onDestroy()
    }

    private fun begin(action: String, intent: Intent) {
        val mode = when (action) {
            ACTION_MIC -> Mode.MIC
            ACTION_CAPTURE -> Mode.CAPTURE
            ACTION_FILES -> Mode.FILES
            else -> Mode.RADIO
        }
        val type = when (mode) {
            Mode.MIC -> ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            Mode.CAPTURE -> ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            else -> ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        }
        val started = try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification("Sound Bar", t("svc.preparing"), false), type)
            true
        } catch (e: Exception) {
            Log.w(TAG, "startForeground", e)
            // Android exige un startForeground : on le fait avec le type le plus simple, puis on s'arrête.
            try {
                ServiceCompat.startForeground(
                    this, NOTIFICATION_ID, notification("Sound Bar", t("svc.stopping"), false),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
                )
            } catch (e2: Exception) {
                Log.w(TAG, "startForeground (repli)", e2)
            }
            false
        }
        if (!started) {
            BarState.say(t("svc.refused"))
            shutdown(stopBar = false)
            return
        }

        stopSource()
        val settings = Store.get(this).settings.value
        if (settings.host.isBlank()) {
            BarState.say(t("eng.needHost"))
            shutdown(stopBar = false)
            return
        }
        val c = BarClient(settings.host, settings.token)
        client = c
        displayErrorShown = false
        val mySession = ++session
        val st = BarStreamer(
            c, scope, settings.chunkSeconds, settings.prebufferMs.toLong(), settings.leadMs.toLong(),
            streamerListener(mySession),
        )
        streamer = st
        BarState.streamer = st
        st.start()
        acquireLocks()
        // Musique : fond animé et molette. Micro : le texte seul, comme avant.
        if (mode == Mode.MIC) Stage.detach(removeBackdrop = true) else Stage.attach(this, c)

        when (mode) {
            Mode.RADIO -> startRadio(intent, st, settings, mySession)
            Mode.FILES -> startFiles(intent, st, settings, mySession)
            Mode.MIC -> {
                BarState.set(Now(mode = Mode.MIC, title = t("svc.micLive"), status = t("svc.preparing")))
                updateNotification(t("svc.micLive"), t("svc.toBar"))
                source = MicSource(st, settings.micGain, ::problem).also { it.start() }
                showOnBar(I18n.bar("svc.micLive"), mySession)
            }
            Mode.CAPTURE -> startCapture(intent, st, mySession)
            Mode.IDLE -> Unit
        }
    }

    private fun startRadio(intent: Intent, st: BarStreamer, settings: Settings, mySession: Int) {
        val station = intent.getStringExtra(EXTRA_STATION)?.let {
            try {
                Station.fromJson(JSONObject(it))
            } catch (e: Exception) {
                null
            }
        }
        if (station == null || station.url.isBlank()) {
            problem(t("svc.unknownRadio"))
            return
        }
        BarState.set(Now(mode = Mode.RADIO, title = station.name, status = t("svc.connecting"), stationUuid = station.uuid))
        updateNotification(station.name, t("svc.connecting"))
        scope.launch {
            val url = withContext(Dispatchers.IO) { Playlists.resolve(station.url) }
            if (mySession != session) return@launch
            val builder = MediaItem.Builder().setUri(url)
            if (station.hls || url.substringBefore('?').endsWith(".m3u8", true)) {
                builder.setMimeType(MimeTypes.APPLICATION_M3U8)
            }
            val src = PlayerSource(
                this@BarService, listOf(builder.build()), live = true,
                listenOnPhone = settings.listenOnPhone, shuffle = false, repeat = false,
                streamer = st, events = playerEvents(mySession),
            )
            source = src
            src.start()
            showOnBar(station.name, mySession)
        }
    }

    private fun startFiles(intent: Intent, st: BarStreamer, settings: Settings, mySession: Int) {
        val tracks = Engine.pendingFiles
        if (tracks.isEmpty()) {
            problem(t("svc.noTracks"))
            return
        }
        val items = tracks.map { MediaItem.Builder().setUri(it.uri).setMediaId(it.name).build() }
        val title = if (tracks.size == 1) tracks[0].name else t("svc.tracksN", "n" to tracks.size)
        BarState.set(Now(mode = Mode.FILES, title = title, status = t("svc.preparing")))
        updateNotification(title, t("svc.toBar"))
        val src = PlayerSource(
            this, items, live = false, listenOnPhone = settings.listenOnPhone,
            shuffle = intent.getBooleanExtra(EXTRA_SHUFFLE, false),
            repeat = intent.getBooleanExtra(EXTRA_REPEAT, false),
            streamer = st, events = playerEvents(mySession),
        )
        source = src
        src.start()
    }

    private fun startCapture(intent: Intent, st: BarStreamer, mySession: Int) {
        if (Build.VERSION.SDK_INT < 29) {
            problem(t("music.needAndroid10"))
            return
        }
        val code = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
        val data = IntentCompat.getParcelableExtra(intent, EXTRA_RESULT_DATA, Intent::class.java)
        if (data == null) {
            problem(t("svc.captureMissing"))
            return
        }
        val mpm = getSystemService(MediaProjectionManager::class.java)
        val projection: MediaProjection? = try {
            mpm.getMediaProjection(code, data)
        } catch (e: Exception) {
            Log.w(TAG, "getMediaProjection", e)
            null
        }
        if (projection == null) {
            problem(t("svc.captureRefused"))
            return
        }
        projection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                // Arrêt depuis Android (bouton « Arrêter le partage ») : on suit.
                mainHandler.post { if (mySession == session && source is CaptureSource) shutdown(stopBar = true) }
            }
        }, mainHandler)
        BarState.set(Now(mode = Mode.CAPTURE, title = t("svc.phoneSound"), status = t("svc.preparing")))
        updateNotification(t("svc.phoneSound"), t("svc.toBar"))
        source = CaptureSource(projection, st, ::problem).also { it.start() }
        showOnBar(I18n.bar("svc.phoneSound"), mySession)
    }

    private fun streamerListener(mySession: Int) = object : BarStreamer.Listener {
        override fun onStats(stats: BarStreamer.Stats) {
            if (mySession != session) return
            BarState.update {
                it.copy(
                    playing = stats.playing,
                    kbPerSec = stats.kbPerSec,
                    gaps = stats.gaps,
                    dropped = stats.dropped,
                    latencyMs = stats.latencyMs,
                    status = if (stats.playing) t("now.onBar") else t("svc.firstSeconds"),
                    error = false,
                )
            }
        }

        override fun onError(message: String) {
            if (mySession == session) BarState.update { it.copy(status = message, error = true) }
        }
    }

    private fun playerEvents(mySession: Int) = object : PlayerSource.Events {
        override fun onTitle(title: String) {
            if (mySession != session) return
            BarState.update { it.copy(detail = title) }
            val now = BarState.now.value
            updateNotification(now.title, title)
            // Radio : « nom - titre » ; fichiers : le morceau seul.
            showOnBar(if (now.mode == Mode.RADIO) "${now.title} - $title" else title, mySession)
        }

        override fun onProblem(message: String) {
            if (mySession == session) BarState.update { it.copy(status = message, error = true) }
        }

        override fun onPlaying() {
            if (mySession == session) {
                BarState.update {
                    if (it.error) it.copy(error = false, status = if (it.playing) t("now.onBar") else t("svc.firstSeconds")) else it
                }
            }
        }

        override fun onEnded() {
            if (mySession != session) return
            BarState.update { it.copy(status = t("svc.endOfList")) }
            val wait = (streamer?.latencyMs ?: 8000L) + 2000L
            scope.launch {
                delay(wait)
                if (mySession == session) shutdown(stopBar = false)
            }
        }
    }

    private fun problem(message: String) {
        BarState.update { it.copy(status = message, error = true) }
    }

    /**
     * Montre un texte sur la barre au moment où le son correspondant y arrive.
     * Il reste affiché jusqu'au titre suivant, et s'efface à l'arrêt.
     */
    private fun showOnBar(text: String, mySession: Int) {
        if (!Store.get(this).settings.value.showTitles || text.isBlank()) return
        val c = client ?: return
        val wait = streamer?.latencyMs ?: 0L
        if (BarState.now.value.mode != Mode.MIC && Stage.state.value.active) {
            Stage.title(text, wait)
            return
        }
        titleJob?.cancel()
        titleJob = scope.launch {
            delay(wait)
            if (mySession != session) return@launch
            val error = withContext(Dispatchers.IO) {
                try {
                    drewOnBar = true
                    c.showText(text, 0)
                    null
                } catch (e: Exception) {
                    e.message ?: e.javaClass.simpleName
                }
            }
            // Un refus de la barre se dit une fois par lecture, au lieu de rester dans le journal.
            if (error != null && mySession == session && !displayErrorShown) {
                displayErrorShown = true
                BarState.say(t("eng.displayRefused", "e" to error))
            }
        }
    }

    private var displayErrorShown = false

    // L'écran n'est effacé que si l'on y a écrit : en Wi-Fi, certains firmwares
    // (1.2.4) bloquent toute l'API au deuxième appel d'affichage.
    @Volatile private var drewOnBar = false

    private fun stopSource() {
        val s = source
        source = null
        s?.stop()
        streamer?.stop()
        streamer = null
        BarState.streamer = null
        titleJob?.cancel()
    }

    private fun cleanup(stopBar: Boolean) {
        session++
        stopSource()
        val c = client
        client = null
        val clear = drewOnBar || Stage.drew
        drewOnBar = false
        Stage.detach(removeBackdrop = false)
        if (stopBar && c != null) {
            // Après les derniers dessins en cours : ils passent par le même couloir.
            Engine.io.launch(Stage.lane) {
                try {
                    c.stopAudio()
                } catch (e: Exception) {
                    Log.i(TAG, "arrêt du son : ${e.message}")
                }
                if (clear) {
                    try {
                        c.clearDisplay()
                    } catch (e: Exception) {
                        Log.i(TAG, "effacement : ${e.message}")
                    }
                }
            }
        }
        BarState.set(Now())
        releaseLocks()
    }

    private fun shutdown(stopBar: Boolean) {
        cleanup(stopBar)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    @Suppress("DEPRECATION")
    private fun acquireLocks() {
        if (wakeLock == null) {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "soundbar:diffusion").apply {
                setReferenceCounted(false)
                acquire(12 * 60 * 60 * 1000L)
            }
        }
        if (wifiLock == null) {
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            wifiLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "soundbar:wifi").apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    private fun releaseLocks() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        wifiLock?.let { if (it.isHeld) it.release() }
        wifiLock = null
    }

    private fun notification(title: String, text: String, withNext: Boolean): Notification {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), flags,
        )
        val stop = PendingIntent.getService(this, 1, Intent(this, BarService::class.java).setAction(ACTION_STOP), flags)
        val b = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_soundbar)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .addAction(0, t("now.stop"), stop)
        if (withNext) {
            val next = PendingIntent.getService(this, 2, Intent(this, BarService::class.java).setAction(ACTION_NEXT), flags)
            b.addAction(0, t("now.next"), next)
        }
        return b.build()
    }

    private fun updateNotification(title: String, text: String) {
        if (streamer == null) return
        val withNext = BarState.now.value.mode == Mode.FILES
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(title, text, withNext))
    }
}
