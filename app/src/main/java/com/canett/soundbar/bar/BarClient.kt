package com.canett.soundbar.bar

import com.canett.soundbar.I18n
import com.canett.soundbar.t
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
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
import java.util.concurrent.TimeUnit

class BarException(val code: Int, message: String) : IOException(message)

/**
 * API HTTP locale de la BUSY Bar (préfixe /api), d'après sa spécification OpenAPI :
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

    fun upload(file: String, data: ByteArray, app: String = APP) {
        call("POST", "assets/upload?application_name=$app&file=${enc(file)}", data, "application/octet-stream")
    }

    fun play(file: String, app: String = APP) {
        val body = JSONObject().put("application_name", app).put("path", file)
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
        val element = textElement("titre", text, "#FFFFFFFF", 0, 72, seconds)
        val body = JSONObject()
            .put("application_name", APP)
            .put("priority", 50)
            .put("elements", JSONArray().put(element))
        call("POST", "display/draw", body.toString().toByteArray(), "application/json")
    }

    /**
     * Un message : icône animée (ou image fixe) de 16x16 à gauche, texte défilant à droite,
     * témoin lumineux qui clignote. [seconds] = 0 : jusqu'à effacement.
     */
    fun showEvent(iconFile: String, animated: Boolean, text: String, color: String, led: String, seconds: Int) {
        val icon = JSONObject()
            .put("id", "ev_icon")
            .put("type", if (animated) "animation" else "image")
            .put("path", iconFile)
            .put("x", 0)
            .put("y", 0)
            .put("align", "top_left")
            .put("display", "front")
            .put("z_index", 1)
            .put("timeout", seconds.coerceAtLeast(0))
        if (animated) icon.put("section", "default").put("loop", true)
        val label = textElement("ev_text", text, color, 18, 54, seconds).put("z_index", 2)
        val body = JSONObject()
            .put("application_name", EVENTS_APP)
            .put("priority", 60)
            .put("led_notification_color", led)
            .put("elements", JSONArray().put(icon).put(label))
        call("POST", "display/draw", body.toString().toByteArray(), "application/json")
    }

    fun clearDisplay(app: String = APP) {
        call("DELETE", "display/draw?application_name=$app")
    }

    /** Plusieurs éléments d'un coup ; ceux qui portent l'identifiant d'un élément affiché le remplacent. */
    fun draw(elements: List<JSONObject>, priority: Int = 50, app: String = APP) {
        val list = JSONArray()
        elements.forEach { list.put(it) }
        val body = JSONObject()
            .put("application_name", app)
            .put("priority", priority)
            .put("elements", list)
        call("POST", "display/draw", body.toString().toByteArray(), "application/json")
    }

    /**
     * Retire quelques éléments seulement. La liste va dans le corps d'un DELETE,
     * ce que HttpURLConnection ne sait pas toujours faire : OkHttp s'en charge.
     */
    fun removeElements(ids: List<String>, app: String = APP) {
        if (base.isEmpty()) throw BarException(0, t("bc.noHost"))
        val body = JSONObject().put("application_name", app).put("element_ids", JSONArray(ids)).toString()
        val builder = Request.Builder()
            .url("$base/api/display/draw")
            .delete(body.toRequestBody("application/json".toMediaType()))
        if (token.isNotBlank()) builder.header("X-API-Token", token.trim())
        try {
            http.newCall(builder.build()).execute().use { r ->
                if (!r.isSuccessful) throw BarException(r.code, describe(r.code, r.body?.string() ?: ""))
            }
        } catch (e: BarException) {
            throw e
        } catch (e: IOException) {
            throw BarException(0, t("bc.network", "e" to (e.message ?: e.javaClass.simpleName)))
        }
    }

    private fun call(method: String, path: String, body: ByteArray? = null, contentType: String? = null): String {
        if (base.isEmpty()) throw BarException(0, t("bc.noHost"))
        val c = try {
            URL("$base/api/$path").openConnection() as HttpURLConnection
        } catch (e: Exception) {
            throw BarException(0, t("bc.badHost", "h" to base))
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
            throw BarException(0, t("bc.timeout"))
        } catch (e: ConnectException) {
            throw BarException(0, t("bc.unreachable", "h" to base))
        } catch (e: UnknownHostException) {
            throw BarException(0, t("bc.unknownHost", "h" to base))
        } catch (e: IOException) {
            throw BarException(0, t("bc.network", "e" to (e.message ?: e.javaClass.simpleName)))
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
            401, 403 -> t("bc.denied")
            404 -> t("bc.notFound")
            409 -> t("bc.busy")
            413 -> t("bc.tooBig")
            507 -> t("bc.full")
            else -> t("bc.http", "n" to code) + if (detail.isNotBlank()) " : $detail" else ""
        }
    }

    companion object {
        /** Nom d'application sous lequel Sound Bar range ses fichiers sur la barre. */
        const val APP = "soundbar"

        private val http: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(4, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .build()
        }

        /** Texte défilant (polices ASCII seulement) ; [seconds] = 0 : jusqu'au prochain affichage. */
        fun textElement(
            id: String,
            text: String,
            color: String,
            x: Int,
            width: Int,
            seconds: Int,
            centered: Boolean = false,
        ): JSONObject =
            JSONObject()
                .put("id", id)
                .put("type", "text")
                .put("text", ascii(text, I18n.barLang).ifBlank { "..." })
                .put("x", x)
                .put("y", 8)
                .put("align", if (centered) "center" else "mid_left")
                .put("font", "normal")
                .put("color", color)
                .put("width", width)
                .put("scroll_rate", 1800)
                .put("scroll_start_delay", 1200)
                .put("scroll_repeat_delay", 1500)
                .put("display", "front")
                .put("timeout", seconds.coerceAtLeast(0))

        /** Fond animé plein écran, rejoué en boucle par la barre. */
        fun animationElement(id: String, path: String, z: Int): JSONObject =
            JSONObject()
                .put("id", id)
                .put("type", "animation")
                .put("path", path)
                .put("section", "default")
                .put("loop", true)
                .put("x", 0)
                .put("y", 0)
                .put("align", "top_left")
                .put("display", "front")
                .put("z_index", z)
                .put("timeout", 0)

        /** Voile sombre, à moitié transparent, pour qu'un texte se lise par-dessus le fond. */
        fun veilElement(id: String, z: Int, seconds: Int): JSONObject =
            JSONObject()
                .put("id", id)
                .put("type", "rectangle")
                .put("x", 0)
                .put("y", 0)
                .put("align", "top_left")
                .put("width", 72)
                .put("height", 16)
                .put("border_width", 0)
                .put("fill", "solid")
                .put("fill_colors", JSONArray().put("#000000B4"))
                .put("display", "front")
                .put("z_index", z)
                .put("timeout", seconds.coerceAtLeast(0))

        /** Les messages ont leur propre nom : ils passent devant le titre de la radio. */
        const val EVENTS_APP = "soundbar_ev"

        fun normalize(host: String): String {
            var s = host.trim().trimEnd('/')
            if (s.isEmpty()) return ""
            if (!s.startsWith("http://", true) && !s.startsWith("https://", true)) s = "http://$s"
            return s
        }

        private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

        private val cyrillic = mapOf(
            'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'е' to "e", 'ё' to "yo", 'ж' to "zh",
            'з' to "z", 'и' to "i", 'й' to "y", 'к' to "k", 'л' to "l", 'м' to "m", 'н' to "n", 'о' to "o",
            'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t", 'у' to "u", 'ф' to "f", 'х' to "kh", 'ц' to "ts",
            'ч' to "ch", 'ш' to "sh", 'щ' to "shch", 'ъ' to "", 'ы' to "y", 'ь' to "", 'э' to "e", 'ю' to "yu",
            'я' to "ya", 'і' to "i", 'ї' to "yi", 'є' to "ye", 'ґ' to "g",
        )

        private val special = mapOf(
            'œ' to "oe", 'Œ' to "OE", 'æ' to "ae", 'Æ' to "AE", 'ß' to "ss", 'ø' to "o", 'Ø' to "O",
            'ł' to "l", 'Ł' to "L", 'đ' to "d", 'Đ' to "D", 'ı' to "i", 'þ' to "th", 'ð' to "d",
            '’' to "'", '‘' to "'", '“' to "\"", '”' to "\"", '«' to "\"", '»' to "\"", '„' to "\"",
            '–' to "-", '—' to "-", '…' to "...", '°' to " deg", '€' to "EUR", '£' to "GBP",
            '¡' to "", '¿' to "", '\u00A0' to " ", '\u202F' to " ", '·' to "-",
        )

        private val german = mapOf('ä' to "ae", 'ö' to "oe", 'ü' to "ue", 'Ä' to "Ae", 'Ö' to "Oe", 'Ü' to "Ue")

        /**
         * Les polices de la barre ne dessinent que l'ASCII : accents retirés (ü → ue en allemand),
         * cyrillique translittéré, le reste supprimé.
         */
        fun ascii(text: String, lang: String = "en"): String {
            val sb = StringBuilder()
            for (ch in text) {
                val lower = ch.lowercaseChar()
                when {
                    lang == "de" && german.containsKey(ch) -> sb.append(german.getValue(ch))
                    special.containsKey(ch) -> sb.append(special.getValue(ch))
                    cyrillic.containsKey(lower) -> {
                        val latin = cyrillic.getValue(lower)
                        sb.append(if (ch.isUpperCase()) latin.replaceFirstChar { it.uppercaseChar() } else latin)
                    }
                    else -> sb.append(ch)
                }
            }
            val decomposed = Normalizer.normalize(sb.toString(), Normalizer.Form.NFD)
            val out = StringBuilder()
            for (ch in decomposed) if (ch in ' '..'~') out.append(ch)
            return out.toString().replace(Regex("\\s+"), " ").trim()
        }
    }
}
