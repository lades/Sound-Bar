package com.canett.soundbar

import com.canett.soundbar.bar.BarStreamer
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** Ce qui joue en ce moment, partagé entre le service et l'interface. */
object BarState {
    enum class Mode { IDLE, RADIO, FILES, MIC, CAPTURE }

    data class Now(
        val mode: Mode = Mode.IDLE,
        val title: String = "",
        val detail: String = "",
        val status: String = "",
        val error: Boolean = false,
        val playing: Boolean = false,
        val kbPerSec: Int = 0,
        val gaps: Int = 0,
        val dropped: Int = 0,
        val latencyMs: Long = 0,
        val stationUuid: String = "",
    )

    private val _now = MutableStateFlow(Now())
    val now: StateFlow<Now> = _now

    fun set(value: Now) {
        _now.value = value
    }

    fun update(change: (Now) -> Now) {
        _now.update(change)
    }

    /** Messages courts pour l'utilisateur (affichés en bas de l'écran). */
    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events

    fun say(message: String) {
        _events.tryEmit(message)
    }

    /** La diffusion en cours, pour qu'un message vocal puisse lui demander de patienter. */
    @Volatile var streamer: BarStreamer? = null
}
