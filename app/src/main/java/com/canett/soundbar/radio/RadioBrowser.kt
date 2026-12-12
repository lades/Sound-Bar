package com.canett.soundbar.radio

import com.canett.soundbar.I18n
import com.canett.soundbar.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.Collator
import java.util.Locale

/**
 * Annuaire mondial et collaboratif Radio Browser (https://www.radio-browser.info),
 * libre d'accès, sans clé. Plusieurs serveurs miroirs : on en tire un au hasard
 * et on passe au suivant s'il ne répond pas.
 */
object RadioBrowser {
    const val PAGE = 60
    private const val AGENT = "SoundBar/0.1 (Android; BUSY Bar radio)"
    private val fallback = listOf(
        "de1.api.radio-browser.info",
        "de2.api.radio-browser.info",
        "nl1.api.radio-browser.info",
        "at1.api.radio-browser.info",
        "fi1.api.radio-browser.info",
    )

    @Volatile private var servers: List<String>? = null

    suspend fun search(name: String, countryCode: String, offset: Int = 0): List<Station> = withContext(Dispatchers.IO) {
        val q = StringBuilder("/json/stations/search?hidebroken=true&order=clickcount&reverse=true")
        q.append("&limit=").append(PAGE).append("&offset=").append(offset)
        if (name.isNotBlank()) q.append("&name=").append(enc(name.trim()))
        if (countryCode.isNotBlank()) q.append("&countrycode=").append(enc(countryCode))
        val arr = JSONArray(query(q.toString()))
        (0 until arr.length())
            .mapNotNull { i -> arr.optJSONObject(i)?.let { Station.fromApi(it) } }
            .distinctBy { it.uuid }
    }

    /** Pays qui ont des radios, avec leur nom dans la langue de l'appli, triés. */
    suspend fun countries(): List<Country> = withContext(Dispatchers.IO) {
        val arr = JSONArray(query("/json/countries?hidebroken=true"))
        val byCode = HashMap<String, Country>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val code = o.optString("iso_3166_1").trim().uppercase()
            val count = o.optInt("stationcount")
            if (code.length != 2 || count <= 0) continue
            val local = Locale("", code).getDisplayCountry(I18n.locale)
            val name = if (local.isBlank() || local.equals(code, true)) o.optString("name") else local
            val old = byCode[code]
            byCode[code] = Country(code, name, count + (old?.count ?: 0))
        }
        val collator = Collator.getInstance(I18n.locale)
        byCode.values.sortedWith { a, b -> collator.compare(a.name, b.name) }
    }

    /** Compte un clic, comme le demande l'annuaire (sert à classer les radios populaires). */
    fun click(uuid: String) {
        try {
            query("/json/url/" + enc(uuid))
        } catch (e: Exception) {
            // sans importance
        }
    }

    private fun serverList(): List<String> {
        servers?.let { return it }
        val found = try {
            val arr = JSONArray(get("https://all.api.radio-browser.info/json/servers"))
            (0 until arr.length())
                .mapNotNull { i -> arr.optJSONObject(i)?.optString("name")?.trim()?.takeIf { it.isNotEmpty() } }
                .distinct()
        } catch (e: Exception) {
            emptyList()
        }
        val list = found.ifEmpty { fallback }.shuffled()
        servers = list
        return list
    }

    private fun query(pathAndQuery: String): String {
        var last: Exception? = null
        for (host in serverList()) {
            try {
                return get("https://$host$pathAndQuery")
            } catch (e: Exception) {
                last = e
            }
        }
        servers = null
        throw last ?: IOException(t("rb.noServer"))
    }

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 6000
            c.readTimeout = 15000
            c.setRequestProperty("User-Agent", AGENT)
            val code = c.responseCode
            if (code !in 200..299) throw IOException("HTTP $code")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
}
