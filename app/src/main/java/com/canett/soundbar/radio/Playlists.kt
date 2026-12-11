package com.canett.soundbar.radio

import java.net.HttpURLConnection
import java.net.URL

/**
 * Les adresses de l'annuaire sont déjà « résolues ». Une radio ajoutée à la main peut
 * pointer vers une liste .pls, .m3u ou .asx, qu'ExoPlayer ne lit pas : on en extrait
 * la première adresse de flux.
 */
object Playlists {
    fun resolve(url: String): String {
        val path = url.substringBefore('?').lowercase()
        val isList = path.endsWith(".pls") || path.endsWith(".m3u") || path.endsWith(".asx")
        if (!isList) return url
        return try {
            val text = fetch(url)
            Regex("href\\s*=\\s*\"([^\"]+)\"", RegexOption.IGNORE_CASE).find(text)?.groupValues?.get(1)
                ?: text.lineSequence()
                    .map { it.trim() }
                    .mapNotNull { line ->
                        when {
                            line.startsWith("file", true) && line.contains('=') -> line.substringAfter('=').trim()
                            line.startsWith("http://", true) || line.startsWith("https://", true) -> line
                            else -> null
                        }
                    }
                    .firstOrNull { it.startsWith("http", true) }
                ?: url
        } catch (e: Exception) {
            url
        }
    }

    private fun fetch(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 6000
            c.readTimeout = 8000
            c.setRequestProperty("User-Agent", "SoundBar/0.1")
            c.inputStream.use { input ->
                val bytes = ByteArray(64 * 1024)
                var total = 0
                while (total < bytes.size) {
                    val n = input.read(bytes, total, bytes.size - total)
                    if (n <= 0) break
                    total += n
                }
                return String(bytes, 0, total, Charsets.UTF_8)
            }
        } finally {
            c.disconnect()
        }
    }
}
