package com.canett.soundbar.radio

import android.net.Uri
import org.json.JSONObject

data class Station(
    val uuid: String,
    val name: String,
    val url: String,
    val favicon: String = "",
    val country: String = "",
    val countryCode: String = "",
    val tags: String = "",
    val codec: String = "",
    val bitrate: Int = 0,
    val hls: Boolean = false,
) {
    val isManual: Boolean get() = uuid.startsWith(MANUAL_PREFIX)

    /** « France · MP3 · 128 kbit/s », ou l'hôte du flux pour une radio ajoutée à la main. */
    val details: String
        get() {
            val parts = ArrayList<String>()
            if (country.isNotBlank()) parts += country
            if (codec.isNotBlank() && !codec.equals("UNKNOWN", true)) parts += codec
            if (bitrate > 0) parts += "$bitrate kbit/s"
            if (parts.isEmpty()) parts += (Uri.parse(url).host ?: url)
            return parts.joinToString(" · ")
        }

    fun toJson(): JSONObject = JSONObject()
        .put("uuid", uuid)
        .put("name", name)
        .put("url", url)
        .put("favicon", favicon)
        .put("country", country)
        .put("countryCode", countryCode)
        .put("tags", tags)
        .put("codec", codec)
        .put("bitrate", bitrate)
        .put("hls", hls)

    companion object {
        const val MANUAL_PREFIX = "manuel-"

        fun fromJson(o: JSONObject) = Station(
            uuid = o.optString("uuid"),
            name = o.optString("name"),
            url = o.optString("url"),
            favicon = o.optString("favicon"),
            country = o.optString("country"),
            countryCode = o.optString("countryCode"),
            tags = o.optString("tags"),
            codec = o.optString("codec"),
            bitrate = o.optInt("bitrate"),
            hls = o.optBoolean("hls"),
        )

        /** Une entrée de l'annuaire Radio Browser. */
        fun fromApi(o: JSONObject): Station? {
            val url = o.optString("url_resolved").trim().ifBlank { o.optString("url").trim() }
            val uuid = o.optString("stationuuid").trim()
            if (url.isBlank() || uuid.isBlank()) return null
            return Station(
                uuid = uuid,
                name = o.optString("name").trim().ifBlank { "Sans nom" },
                url = url,
                favicon = o.optString("favicon").trim(),
                country = o.optString("country").trim(),
                countryCode = o.optString("countrycode").trim(),
                tags = o.optString("tags").trim(),
                codec = o.optString("codec").trim(),
                bitrate = o.optInt("bitrate"),
                hls = o.optInt("hls") == 1,
            )
        }
    }
}

data class Country(val code: String, val name: String, val count: Int)
