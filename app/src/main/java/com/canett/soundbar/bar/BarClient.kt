package com.canett.soundbar.bar

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException
import java.text.Normalizer

class BarException(val code: Int, message: String) : IOException(message)

/**
 * API HTTP locale de la BUSY Bar (préfixe /api), d'après la bibliothèque officielle busylib :
 * assets/upload, audio/play, audio/volume, display/draw, version.
 */
class BarClient(host: String, private val token: String) {
    val base: String = normalize(host)

    fun version(): String {
        val text = call("GET", "version")
        return try {
            JSONObject(text).optString("api_semver", text.trim())
        } catch (e: Exception) {
            text.trim()
        }
    }

    fun upload(file: String, data: ByteArray) {
        call("POST", "assets/upload?application_name=$APP&file=${enc(file)}", data, "application/octet-stream")
    }

    fun play(file: String) {
        val body = JSONObject().put("application_name", APP).put("path", file)
        call("POST", "audio/play", body.toString().toByteArray(), "application/json")
    }

    fun stopAudio() {
        call("DELETE", "audio/play")
    }

    /** `silent=1` : la barre ne joue pas son petit bruit de volume. */
    fun setVolume(percent: Int) {
        call("POST", "audio/volume?volume=${percent.coerceIn(0, 100)}&silent=1", ByteArray(0))
    }

    fun volume(): Int? = try {
        JSONObject(call("GET", "audio/volume")).optDouble("volume", -1.0).toInt().takeIf { it >= 0 }
    } catch (e: Exception) {
        null
    }

    /** Texte défilant sur l'écran avant (polices ASCII seulement) ; [seconds] = 0 : sans limite. */
    fun showText(text: String, seconds: Int) {
        val element = JSONObject()
            .put("id", "titre")
            .put("type", "text")
            .put("text", ascii(text).ifBlank { "..." })
            .put("x", 0)
            .put("y", 8)
            .put("align", "mid_left")
            .put("font", "normal")
            .put("color", "#FFFFFFFF")
            .put("width", 72)
            .put("scroll_rate", 2400)
            .put("scroll_start_delay", 800)
            .put("display", "front")
        element.put("timeout", seconds.coerceAtLeast(0)) // 0 : jusqu'au prochain affichage
        val body = JSONObject()
            .put("application_name", APP)
            .put("priority", 50)
            .put("elements", JSONArray().put(element))
        call("POST", "display/draw", body.toString().toByteArray(), "application/json")
    }

    fun clearDisplay() {
        call("DELETE", "display/draw?application_name=$APP")
    }

    private fun call(method: String, path: String, body: ByteArray? = null, contentType: String? = null): String {
        if (base.isEmpty()) throw BarException(0, "Adresse de la BusyBar non réglée")
        val c = try {
            URL("$base/api/$path").openConnection() as HttpURLConnection
        } catch (e: Exception) {
            throw BarException(0, "Adresse invalide : $base")
        }
        try {
            c.requestMethod = method
            c.connectTimeout = 4000
            c.readTimeout = 20000
            c.useCaches = false
            // En Wi-Fi, le mot de passe de l'API locale va dans X-API-Token (Bearer sert à l'API cloud).
            if (token.isNotBlank()) c.setRequestProperty("X-API-Token", token.trim())
            if (contentType != null) c.setRequestProperty("Content-Type", contentType)
            if (body != null) {
                c.doOutput = true
                c.setFixedLengthStreamingMode(body.size)
                c.outputStream.use { it.write(body) }
            }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) throw BarException(code, describe(code, text))
            return text
        } catch (e: BarException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw BarException(0, "La BusyBar ne répond pas (délai dépassé)")
        } catch (e: ConnectException) {
            throw BarException(0, "BusyBar injoignable à $base")
        } catch (e: UnknownHostException) {
            throw BarException(0, "Adresse inconnue : $base")
        } catch (e: IOException) {
            throw BarException(0, "Erreur réseau : ${e.message ?: e.javaClass.simpleName}")
        } finally {
            c.disconnect()
        }
    }

    private fun describe(code: Int, body: String): String {
        val detail = (try {
            JSONObject(body).optString("error", "")
        } catch (e: Exception) {
            ""
        }).ifBlank { body.trim().take(120) }
        return when (code) {
            401, 403 -> "Accès refusé : vérifiez le mot de passe de l'API (réglé dans l'interface web de la barre)"
            404 -> "Commande inconnue de la BusyBar (firmware à mettre à jour ?)"
            409 -> "BusyBar occupée (une session BUSY est en cours)"
            413 -> "Fichier trop gros pour la BusyBar"
            507 -> "Plus de place sur la BusyBar"
            else -> "Erreur HTTP $code" + if (detail.isNotBlank()) " : $detail" else ""
        }
    }

    companion object {
        /** Nom d'application sous lequel Sound Bar range ses fichiers sur la barre. */
        const val APP = "soundbar"

        fun normalize(host: String): String {
            var s = host.trim().trimEnd('/')
            if (s.isEmpty()) return ""
            if (!s.startsWith("http://", true) && !s.startsWith("https://", true)) s = "http://$s"
            return s
        }

        private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

        /** Les polices de la barre sont en ASCII : on retire accents et signes exotiques. */
        fun ascii(text: String): String {
            val replaced = text
                .replace("œ", "oe").replace("Œ", "OE")
                .replace("æ", "ae").replace("Æ", "AE")
                .replace("ß", "ss").replace("…", "...")
                .replace('’', '\'').replace('‘', '\'')
                .replace('“', '"').replace('”', '"')
                .replace('«', '"').replace('»', '"')
                .replace('–', '-').replace('—', '-')
            val decomposed = Normalizer.normalize(replaced, Normalizer.Form.NFD)
            val sb = StringBuilder()
            for (ch in decomposed) if (ch in ' '..'~') sb.append(ch)
            return sb.toString().replace(Regex("\\s+"), " ").trim()
        }
    }
}
