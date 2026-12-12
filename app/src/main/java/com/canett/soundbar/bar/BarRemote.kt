package com.canett.soundbar.bar

import android.util.Log
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Écoute la molette et les boutons de la barre, par le flux d'état /api/status/ws.
 *
 * En Wi-Fi, le mot de passe va dans l'adresse (x-api-token) : l'en-tête n'est pas lu à
 * l'ouverture d'un WebSocket. Après connexion, on demande le flux par {"enable": true}.
 * La barre n'accepte que quatre clients à la fois ; on se reconnecte de soi-même en cas de coupure.
 */
class BarRemote(
    private val base: String,
    private val token: String,
    private val listener: Listener,
) {
    interface Listener {
        fun onSignals(signals: List<StatusStream.Signal>)
        fun onState(connected: Boolean, problem: String?)
    }

    @Volatile private var socket: WebSocket? = null
    @Volatile private var running = false
    @Volatile private var attempt = 0

    fun start() {
        if (running) return
        running = true
        connect()
    }

    fun stop() {
        running = false
        socket?.close(1000, null)
        socket = null
    }

    private fun address(): String {
        val ws = when {
            base.startsWith("https://", true) -> "wss://" + base.substring(8)
            base.startsWith("http://", true) -> "ws://" + base.substring(7)
            else -> "ws://$base"
        }
        val query = if (token.isNotBlank()) "?x-api-token=" + URLEncoder.encode(token.trim(), "UTF-8") else ""
        return "$ws/api/status/ws$query"
    }

    private fun connect() {
        if (!running) return
        val request = try {
            Request.Builder().url(address()).build()
        } catch (e: IllegalArgumentException) {
            listener.onState(false, e.message)
            return
        }
        socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                attempt = 0
                webSocket.send("{\"enable\": true}")
                listener.onState(true, null)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                val signals = StatusStream.parse(bytes.toByteArray())
                if (signals.isNotEmpty()) listener.onSignals(signals)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (socket === webSocket) again(reason.ifBlank { null })
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (socket !== webSocket) return
                val problem = when (response?.code) {
                    400 -> "400"
                    401, 403 -> "403"
                    else -> t.message ?: t.javaClass.simpleName
                }
                Log.i("SoundBar", "molette : $problem")
                again(problem)
            }
        })
    }

    /** Nouvel essai après 2, 4, 8… secondes (30 au plus). */
    private fun again(problem: String?) {
        socket = null
        if (!running) return
        listener.onState(false, problem)
        val wait = minOf(30_000L, 2_000L shl minOf(attempt, 4))
        attempt++
        val retry = Thread {
            try {
                Thread.sleep(wait)
                if (running && socket == null) connect()
            } catch (e: InterruptedException) {
                // arrêt demandé
            }
        }
        retry.isDaemon = true
        retry.start()
    }

    companion object {
        private val client: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(5, TimeUnit.SECONDS)
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .pingInterval(20, TimeUnit.SECONDS)
                .build()
        }
    }
}
