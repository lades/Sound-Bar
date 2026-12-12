package com.canett.soundbar.data

import android.content.Context
import com.canett.soundbar.radio.Station
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray

data class Settings(
    val host: String = "",
    val token: String = "",
    val chunkSeconds: Int = 5,
    val prebufferMs: Int = 2000,
    val leadMs: Int = 80,
    val showTitles: Boolean = false,
    val listenOnPhone: Boolean = false,
    val chime: Boolean = true,
    val micGain: Float = 3f,
    val country: String = "",
    val volume: Int = 50,
    /** Vide : la langue du téléphone. */
    val language: String = "",
    /** Fond animé pendant la musique (« none » : aucun). */
    val backdrop: String = "fire",
    /** Écouter la molette et le bouton OK de la barre. */
    val barControls: Boolean = true,
)

/** Réglages et favoris, gardés dans les préférences de l'appli. */
class Store private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("soundbar", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(readSettings())
    val settings: StateFlow<Settings> = _settings

    private val _favorites = MutableStateFlow(readFavorites())
    val favorites: StateFlow<List<Station>> = _favorites

    fun updateSettings(change: (Settings) -> Settings) {
        val s = change(_settings.value)
        _settings.value = s
        prefs.edit()
            .putString("host", s.host)
            .putString("token", s.token)
            .putInt("chunk", s.chunkSeconds)
            .putInt("prebuffer", s.prebufferMs)
            .putInt("lead", s.leadMs)
            .putBoolean("titles_v2", s.showTitles)
            .putBoolean("phone", s.listenOnPhone)
            .putBoolean("chime", s.chime)
            .putFloat("micGain", s.micGain)
            .putString("country", s.country)
            .putInt("volume", s.volume)
            .putString("language", s.language)
            .putString("backdrop", s.backdrop)
            .putBoolean("barControls", s.barControls)
            .apply()
    }

    private fun readSettings(): Settings {
        val d = Settings()
        return Settings(
            host = prefs.getString("host", d.host) ?: d.host,
            token = prefs.getString("token", d.token) ?: d.token,
            chunkSeconds = prefs.getInt("chunk", d.chunkSeconds),
            prebufferMs = prefs.getInt("prebuffer", d.prebufferMs),
            leadMs = prefs.getInt("lead", d.leadMs),
            showTitles = prefs.getBoolean("titles_v2", d.showTitles),
            listenOnPhone = prefs.getBoolean("phone", d.listenOnPhone),
            chime = prefs.getBoolean("chime", d.chime),
            micGain = prefs.getFloat("micGain", d.micGain),
            country = prefs.getString("country", null) ?: defaultCountry(),
            volume = prefs.getInt("volume", d.volume),
            language = prefs.getString("language", d.language) ?: d.language,
            backdrop = prefs.getString("backdrop", d.backdrop) ?: d.backdrop,
            barControls = prefs.getBoolean("barControls", d.barControls),
        )
    }

    private fun defaultCountry(): String {
        val c = java.util.Locale.getDefault().country
        return if (c.length == 2) c.uppercase() else ""
    }

    /** Petites mémoires des messages (dernier prénom saisi, etc.). */
    fun memory(key: String): String = prefs.getString("mem_$key", "") ?: ""

    fun remember(key: String, value: String) {
        prefs.edit().putString("mem_$key", value).apply()
    }

    /** Variante choisie pour un fond (intensité, couleurs, vitesse), -1 si jamais réglée. */
    fun variant(backdrop: String): Int = prefs.getInt("bgv_$backdrop", -1)

    fun setVariant(backdrop: String, variant: Int) {
        prefs.edit().putInt("bgv_$backdrop", variant).apply()
    }

    fun isFavorite(uuid: String): Boolean = _favorites.value.any { it.uuid == uuid }

    fun toggleFavorite(station: Station) {
        val list = _favorites.value
        saveFavorites(if (list.any { it.uuid == station.uuid }) list.filterNot { it.uuid == station.uuid } else list + station)
    }

    fun addFavorite(station: Station) {
        if (!isFavorite(station.uuid)) saveFavorites(_favorites.value + station)
    }

    fun moveFavorite(index: Int, delta: Int) {
        val list = _favorites.value.toMutableList()
        val to = index + delta
        if (index !in list.indices || to !in list.indices) return
        val item = list.removeAt(index)
        list.add(to, item)
        saveFavorites(list)
    }

    private fun saveFavorites(list: List<Station>) {
        _favorites.value = list
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        prefs.edit().putString("favorites", arr.toString()).apply()
    }

    private fun readFavorites(): List<Station> = try {
        val arr = JSONArray(prefs.getString("favorites", "[]") ?: "[]")
        (0 until arr.length()).map { Station.fromJson(arr.getJSONObject(it)) }
    } catch (e: Exception) {
        emptyList()
    }

    companion object {
        @Volatile private var instance: Store? = null

        fun get(context: Context): Store =
            instance ?: synchronized(this) {
                instance ?: Store(context.applicationContext).also { instance = it }
            }
    }
}
