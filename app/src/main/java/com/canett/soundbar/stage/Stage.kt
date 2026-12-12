package com.canett.soundbar.stage

import android.content.Context
import android.util.Log
import com.canett.soundbar.BarState
import com.canett.soundbar.Engine
import com.canett.soundbar.I18n
import com.canett.soundbar.backdrops.Backdrop
import com.canett.soundbar.backdrops.Backdrops
import com.canett.soundbar.backdrops.CompactAnim
import com.canett.soundbar.backdrops.Tune
import com.canett.soundbar.bar.BarClient
import com.canett.soundbar.bar.BarException
import com.canett.soundbar.bar.BarRemote
import com.canett.soundbar.bar.StatusStream
import com.canett.soundbar.data.Store
import com.canett.soundbar.events.AnimFile
import com.canett.soundbar.t
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.zip.CRC32
import kotlin.math.sign

/**
 * L'écran de la barre pendant la musique : le fond animé, le titre par-dessus, et la molette.
 *
 * La molette a trois fonctions, et le bouton OK passe de l'une à l'autre :
 * le volume, le réglage du fond (intensité du feu, couleurs, vitesse), le choix du fond.
 * Tant que Sound Bar occupe l'écran, le firmware garde pour lui la molette, OK et Start
 * et ne fait que les signaler : c'est le seul moment où on y répond. Retour, ou un mouvement
 * du curseur, rend l'écran à la barre ; la musique continue, et l'appli peut le réafficher.
 */
object Stage {
    enum class Knob { VOLUME, TUNE, SCENE }

    enum class Link { OFF, CONNECTING, ON, LOST }

    data class State(
        val active: Boolean = false,
        val supported: Boolean = true,
        val hidden: Boolean = false,
        val knob: Knob = Knob.VOLUME,
        val link: Link = Link.OFF,
        val problem: String? = null,
        val volume: Int = -1,
        val busy: Boolean = false,
        val backdrop: String = Backdrops.NONE,
        val variant: Int = 0,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    private const val TAG = "SoundBar"
    private const val VOLUME_STEP = 3

    /** Les appels à la barre pour l'écran passent un par un, dans l'ordre. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val lane = Dispatchers.IO.limitedParallelism(1)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val control = Dispatchers.Default.limitedParallelism(1)

    private val handler = CoroutineExceptionHandler { _, e -> Log.w(TAG, "écran", e) }

    private var store: Store? = null
    private var client: BarClient? = null
    private var remote: BarRemote? = null
    private var scope: CoroutineScope? = null

    /** Quelque chose a été dessiné pendant cette diffusion : à effacer à l'arrêt. */
    @Volatile var drew = false
        private set

    private var title = ""
    private var shownFile: String? = null
    private var owning = false
    private var errorShown = false
    private var pendingRestore = false
    private var titleJob: Job? = null
    private var backdropJob: Job? = null
    private var hudJob: Job? = null
    private var volumeJob: Job? = null
    private var restoreJob: Job? = null

    /** À l'ouverture de l'appli : le fond et sa variante choisis la dernière fois. */
    fun init(context: Context) {
        if (store != null) return
        val st = Store.get(context)
        store = st
        val chosen = chosen(st)
        _state.update { it.copy(backdrop = chosen?.first?.id ?: Backdrops.NONE, variant = chosen?.second ?: 0) }
    }

    private fun chosen(st: Store): Pair<Backdrop, Int>? {
        val b = Backdrops.byId(st.settings.value.backdrop) ?: return null
        val v = st.variant(b.id).takeIf { it in 0 until b.variants } ?: b.defaultVariant
        return b to v
    }

    // ------------------------------------------------------------ côté service

    /** Une diffusion de musique commence (ou change de source) : on prend l'écran. */
    fun attach(context: Context, c: BarClient) {
        init(context)
        val st = store ?: return
        val existing = scope
        if (existing != null && client?.base == c.base) {
            // Même barre : le fond reste, seul le titre changera.
            client = c
            existing.launch(control) { title = "" }
            return
        }
        detach(removeBackdrop = false)
        client = c
        val s = CoroutineScope(SupervisorJob() + control + handler)
        scope = s
        drew = false
        shownFile = null
        owning = false
        errorShown = false
        pendingRestore = false
        title = ""
        val settings = st.settings.value
        _state.update {
            it.copy(
                active = true, hidden = false, knob = Knob.VOLUME, problem = null, busy = false,
                volume = settings.volume, link = if (settings.barControls) Link.CONNECTING else Link.OFF,
            )
        }
        s.launch {
            val api = withContext(lane) {
                try {
                    c.version()
                } catch (e: Exception) {
                    ""
                }
            }
            _state.update { it.copy(supported = AnimFile.supportsAnimations(api)) }
            withContext(lane) { c.volume() }?.let { v -> _state.update { it.copy(volume = v) } }
            showBackdrop()
        }
        if (settings.barControls) {
            remote = BarRemote(c.base, settings.token, object : BarRemote.Listener {
                override fun onSignals(signals: List<StatusStream.Signal>) {
                    s.launch { signals.forEach { handle(it, fromBar = true) } }
                }

                override fun onState(connected: Boolean, problem: String?) {
                    _state.update {
                        it.copy(link = if (connected) Link.ON else Link.LOST, problem = if (connected) null else problem)
                    }
                }
            }).also { it.start() }
        }
    }

    /**
     * Fin de la diffusion, ou passage au micro. [removeBackdrop] : retirer le fond tout de suite
     * (l'effacement complet, à l'arrêt, est fait par le service).
     */
    fun detach(removeBackdrop: Boolean) {
        remote?.stop()
        remote = null
        scope?.cancel()
        scope = null
        val c = client
        client = null
        if (removeBackdrop && c != null && shownFile != null) {
            Engine.io.launch(lane) {
                try {
                    c.removeElements(listOf("bg", "veil", "titre"))
                } catch (e: Exception) {
                    Log.i(TAG, "retrait du fond : ${e.message}")
                }
            }
        }
        shownFile = null
        owning = false
        _state.update { it.copy(active = false, link = Link.OFF, busy = false, hidden = false, problem = null) }
    }

    /** Titre du morceau, montré quand le son correspondant arrive sur la barre. */
    fun title(text: String, delayMs: Long) {
        val s = scope ?: return
        s.launch {
            title = text
            titleJob?.cancel()
            titleJob = s.launch {
                delay(delayMs)
                drawTitle()
            }
        }
    }

    /** Un message vient de passer devant : on redessine l'écran quand il aura fini. */
    fun eventShown(seconds: Int) {
        val s = scope ?: return
        s.launch {
            restoreJob?.cancel()
            if (seconds <= 0) {
                pendingRestore = true
                return@launch
            }
            restoreJob = s.launch {
                delay(seconds * 1000L + 1200L)
                redraw()
            }
        }
    }

    fun eventsCleared() {
        val s = scope ?: return
        s.launch {
            if (!pendingRestore && shownFile == null && title.isBlank()) return@launch
            pendingRestore = false
            restoreJob?.cancel()
            restoreJob = s.launch {
                delay(600)
                redraw()
            }
        }
    }

    // ------------------------------------------------------------ côté appli

    fun select(context: Context, id: String) {
        init(context)
        val st = store ?: return
        st.updateSettings { it.copy(backdrop = id) }
        val chosen = chosen(st)
        _state.update { it.copy(backdrop = chosen?.first?.id ?: Backdrops.NONE, variant = chosen?.second ?: 0) }
        scheduleBackdrop(0)
    }

    fun setVariant(context: Context, variant: Int) {
        init(context)
        val st = store ?: return
        val b = Backdrops.byId(_state.value.backdrop) ?: return
        val v = variant.coerceIn(0, b.variants - 1)
        st.setVariant(b.id, v)
        _state.update { it.copy(variant = v) }
        scheduleBackdrop(0)
    }

    fun setKnob(knob: Knob) {
        _state.update { it.copy(knob = knob) }
        scope?.launch { hud(knobText(knob)) }
    }

    /** La molette et OK, depuis la télécommande de l'appli (sans condition sur l'écran). */
    fun wheel(delta: Int) {
        scope?.launch { handle(StatusStream.Signal.Wheel(delta), fromBar = false) }
    }

    fun ok() {
        scope?.launch { handle(StatusStream.Signal.Button(StatusStream.OK, true), fromBar = false) }
    }

    /** Réaffiche l'écran après un Retour sur la barre. */
    fun show() {
        val s = scope ?: return
        s.launch {
            _state.update { it.copy(hidden = false) }
            redraw()
        }
    }

    /** Le volume a été changé depuis l'appli. */
    fun noteVolume(v: Int) {
        _state.update { it.copy(volume = v) }
    }

    // ------------------------------------------------------------ la molette

    private fun handle(signal: StatusStream.Signal, fromBar: Boolean) {
        val st = store ?: return
        // Hors de notre écran, la molette et les boutons sont à la barre.
        if (fromBar && signal !is StatusStream.Signal.Volume && !owning) return
        when (signal) {
            is StatusStream.Signal.Volume -> _state.update { it.copy(volume = signal.percent) }
            is StatusStream.Signal.Button -> {
                if (!signal.pressed) return
                when (signal.button) {
                    StatusStream.OK -> {
                        val next = nextKnob(_state.value.knob)
                        _state.update { it.copy(knob = next) }
                        hud(knobText(next))
                    }
                    StatusStream.BACK -> lostScreen()
                }
            }
            is StatusStream.Signal.Slider -> lostScreen()
            is StatusStream.Signal.Wheel -> {
                if (signal.delta == 0) return
                when (effectiveKnob()) {
                    Knob.VOLUME -> {
                        val now = _state.value.volume.takeIf { it >= 0 } ?: st.settings.value.volume
                        val v = (now + VOLUME_STEP * signal.delta).coerceIn(0, 100)
                        _state.update { it.copy(volume = v) }
                        st.updateSettings { it.copy(volume = v) }
                        sendVolume()
                        hud(I18n.bar("hud.volume.bar", "n" to v))
                    }
                    Knob.TUNE -> {
                        val b = Backdrops.byId(_state.value.backdrop) ?: return
                        val v = when (b.tune) {
                            Tune.COLOR -> Math.floorMod(_state.value.variant + signal.delta, b.variants)
                            else -> (_state.value.variant + signal.delta).coerceIn(0, b.variants - 1)
                        }
                        st.setVariant(b.id, v)
                        _state.update { it.copy(variant = v) }
                        hud(tuneText(b, v))
                        scheduleBackdrop(650)
                    }
                    Knob.SCENE -> {
                        val ids = listOf(Backdrops.NONE) + Backdrops.all.map { it.id }
                        val i = Math.floorMod(ids.indexOf(_state.value.backdrop) + signal.delta.sign, ids.size)
                        st.updateSettings { it.copy(backdrop = ids[i]) }
                        val chosen = chosen(st)
                        _state.update { it.copy(backdrop = chosen?.first?.id ?: Backdrops.NONE, variant = chosen?.second ?: 0) }
                        hud(I18n.bar("bg.${ids[i]}.bar"))
                        scheduleBackdrop(750)
                    }
                }
            }
        }
    }

    /** Sans fond (ou firmware trop ancien), le réglage et le choix du fond n'ont pas de sens. */
    private fun nextKnob(k: Knob): Knob {
        val s = _state.value
        val order = Knob.values()
        var n = k
        repeat(order.size) {
            n = order[(n.ordinal + 1) % order.size]
            val usable = when (n) {
                Knob.VOLUME -> true
                Knob.TUNE -> s.supported && s.backdrop != Backdrops.NONE
                Knob.SCENE -> s.supported
            }
            if (usable) return n
        }
        return Knob.VOLUME
    }

    private fun effectiveKnob(): Knob {
        val s = _state.value
        return when {
            s.knob == Knob.TUNE && (s.backdrop == Backdrops.NONE || !s.supported) -> Knob.VOLUME
            s.knob == Knob.SCENE && !s.supported -> Knob.VOLUME
            else -> s.knob
        }
    }

    private fun knobText(k: Knob): String = when (k) {
        Knob.VOLUME -> I18n.bar("hud.volume.bar", "n" to _state.value.volume.coerceAtLeast(0))
        Knob.TUNE -> Backdrops.byId(_state.value.backdrop)?.let { tuneText(it, _state.value.variant) } ?: ""
        Knob.SCENE -> I18n.bar("hud.scene.bar", "name" to I18n.bar("bg.${_state.value.backdrop}.bar"))
    }

    private fun tuneText(b: Backdrop, v: Int): String {
        val key = when (b.tune) {
            Tune.LEVEL -> I18n.bar("hud.level.bar", "n" to v + 1, "max" to b.variants)
            Tune.SPEED -> I18n.bar("hud.speed.bar", "n" to v + 1, "max" to b.variants)
            Tune.COLOR -> I18n.bar("hud.color.bar", "n" to v + 1, "max" to b.variants)
        }
        return key
    }

    /** Retour ou curseur : le firmware a effacé notre écran et reprend la main. */
    private fun lostScreen() {
        if (!owning) return
        owning = false
        shownFile = null
        backdropJob?.cancel()
        hudJob?.cancel()
        _state.update { it.copy(hidden = true) }
    }

    // ------------------------------------------------------------ dessin

    private fun sendVolume() {
        if (volumeJob?.isActive == true) return
        val c = client ?: return
        volumeJob = scope?.launch {
            delay(120)
            val v = _state.value.volume
            withContext(Dispatchers.IO) {
                try {
                    c.setVolume(v)
                } catch (e: Exception) {
                    Log.i(TAG, "volume : ${e.message}")
                }
            }
        }
    }

    private fun scheduleBackdrop(waitMs: Long) {
        val s = scope ?: return
        s.launch {
            backdropJob?.cancel()
            backdropJob = s.launch {
                delay(waitMs)
                showBackdrop()
            }
        }
    }

    private suspend fun redraw() {
        if (_state.value.hidden) return
        shownFile = null
        showBackdrop()
        drawTitle()
    }

    /** Envoie (une fois pour toutes) puis affiche le fond choisi ; sans fond, retire l'ancien. */
    private suspend fun showBackdrop() {
        val c = client ?: return
        val st = store ?: return
        val s = _state.value
        if (s.hidden || !s.active) return
        val chosen = if (s.supported) chosen(st) else null
        if (chosen == null) {
            if (shownFile != null) {
                shownFile = null
                // L'écran se vide : la molette revient à la barre, sauf si un titre permanent le reprend.
                owning = false
                withContext(lane) {
                    try {
                        c.removeElements(listOf("bg", "veil"))
                    } catch (e: Exception) {
                        Log.i(TAG, "retrait du fond : ${e.message}")
                    }
                }
                drawTitle()
            }
            return
        }
        val (b, v) = chosen
        val file = b.file(v)
        if (file == shownFile) return
        _state.update { it.copy(busy = true) }
        val error = withContext(lane) {
            try {
                upload(c, st, b, v, force = false)
                try {
                    c.draw(listOf(BarClient.animationElement("bg", file, 0)))
                } catch (e: BarException) {
                    // Fichier disparu de la barre (réinitialisée ?) : on le renvoie une fois.
                    if (e.code != 400 && e.code != 404) throw e
                    upload(c, st, b, v, force = true)
                    c.draw(listOf(BarClient.animationElement("bg", file, 0)))
                }
                null
            } catch (e: Exception) {
                e.message ?: e.javaClass.simpleName
            }
        }
        _state.update { it.copy(busy = false) }
        if (error == null) {
            drew = true
            owning = true
            val wasPermanentTitle = shownFile == null && title.isNotBlank()
            shownFile = file
            // Le titre affiché sans fond était permanent : il redevient passager.
            if (wasPermanentTitle) drawTitle()
        } else {
            refused(error)
        }
    }

    private fun upload(c: BarClient, st: Store, b: Backdrop, v: Int, force: Boolean) {
        val file = b.file(v)
        val bytes = CompactAnim.encode(b.anim(v))
        val crc = CRC32().apply { update(bytes) }.value
        val stamp = "${c.base}|$crc"
        val key = "bgc_$file"
        if (!force && st.memory(key) == stamp) return
        c.upload(file, bytes)
        st.remember(key, stamp)
    }

    private suspend fun drawTitle() {
        val c = client ?: return
        val st = store ?: return
        if (_state.value.hidden || title.isBlank() || !st.settings.value.showTitles) return
        val withBackdrop = shownFile != null
        // Sur un fond, le titre passe une fois (le temps de défiler) sur un voile sombre.
        val seconds = if (withBackdrop) titleSeconds(title) else 0
        val elements = ArrayList<org.json.JSONObject>()
        if (withBackdrop) elements += BarClient.veilElement("veil", 1, seconds)
        elements += BarClient.textElement("titre", title, "#FFFFFFFF", 0, 72, seconds).put("z_index", 2)
        val error = withContext(lane) {
            try {
                c.draw(elements)
                null
            } catch (e: Exception) {
                e.message ?: e.javaClass.simpleName
            }
        }
        if (error == null) {
            drew = true
            if (!withBackdrop) owning = true
        } else {
            refused(error)
        }
    }

    private fun titleSeconds(text: String): Int {
        val chars = BarClient.ascii(text, I18n.barLang).length
        return (4 + chars * 6 / 30 + 3).coerceIn(6, 40)
    }

    /** Indication passagère : la fonction de la molette et sa valeur. */
    private fun hud(text: String) {
        if (text.isBlank()) return
        val c = client ?: return
        if (_state.value.hidden) return
        hudJob?.cancel()
        hudJob = scope?.launch {
            delay(80)
            val elements = listOf(
                BarClient.veilElement("hudveil", 3, 3),
                BarClient.textElement("hud", text, "#FFFFFFFF", 36, 72, 3, centered = true).put("z_index", 4),
            )
            withContext(lane) {
                try {
                    c.draw(elements)
                    drew = true
                } catch (e: Exception) {
                    // Un message plus prioritaire occupe l'écran : rien à faire.
                    Log.i(TAG, "indication : ${e.message}")
                }
            }
        }
    }

    private fun refused(error: String) {
        if (errorShown) return
        errorShown = true
        BarState.say(t("eng.displayRefused", "e" to error))
    }
}
