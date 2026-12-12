package com.canett.soundbar

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.util.Locale

/**
 * Traductions : un fichier JSON par langue dans assets/i18n. La langue du téléphone si elle est
 * disponible, sinon l'anglais ; une clé absente retombe sur l'anglais.
 * L'état est observable par Compose : changer de langue redessine l'interface.
 */
object I18n {
    /** [bar] : la langue s'écrit en alphabet latin (ou cyrillique, translittéré) et peut aller sur la barre. */
    class Lang(val code: String, val name: String, val rtl: Boolean = false, val bar: Boolean = false)

    val languages = listOf(
        Lang("en", "English", bar = true),
        Lang("zh", "中文（简体）"),
        Lang("hi", "हिन्दी"),
        Lang("es", "Español", bar = true),
        Lang("fr", "Français", bar = true),
        Lang("ar", "العربية", rtl = true),
        Lang("bn", "বাংলা"),
        Lang("pt", "Português", bar = true),
        Lang("ru", "Русский", bar = true),
        Lang("ur", "اردو", rtl = true),
        Lang("id", "Bahasa Indonesia", bar = true),
        Lang("de", "Deutsch", bar = true),
        Lang("ja", "日本語"),
        Lang("mr", "मराठी"),
        Lang("te", "తెలుగు"),
        Lang("tr", "Türkçe", bar = true),
        Lang("ta", "தமிழ்"),
        Lang("vi", "Tiếng Việt", bar = true),
        Lang("ko", "한국어"),
        Lang("it", "Italiano", bar = true),
    )

    private var context: Context? = null
    private var english: Map<String, String> = emptyMap()

    var lang by mutableStateOf("en")
        private set
    private var table by mutableStateOf<Map<String, String>>(emptyMap())

    fun init(ctx: Context, preference: String) {
        if (context == null) {
            context = ctx.applicationContext
            english = load("en")
        }
        apply(preference)
    }

    /** [preference] vide : la langue du téléphone. */
    fun apply(preference: String) {
        val code = if (languages.any { it.code == preference }) preference else systemLanguage()
        table = if (code == "en") english else load(code)
        lang = code
    }

    fun systemLanguage(): String {
        // toLanguageTag() donne « id » et non l'ancien « in » pour l'indonésien.
        val code = Locale.getDefault().toLanguageTag().substringBefore('-').lowercase()
        return if (languages.any { it.code == code }) code else "en"
    }

    val locale: Locale get() = Locale.forLanguageTag(lang)
    val isRtl: Boolean get() = languages.firstOrNull { it.code == lang }?.rtl == true

    /** Langue des textes envoyés à la barre : ses polices ne dessinent que l'ASCII. */
    val barLang: String get() = if (languages.firstOrNull { it.code == lang }?.bar == true) lang else "en"

    fun t(key: String, vararg args: Pair<String, Any?>): String =
        fill(table[key] ?: english[key] ?: key, args)

    /** Texte destiné à l'écran de la barre (anglais si la langue n'a pas d'alphabet latin). */
    fun bar(key: String, vararg args: Pair<String, Any?>): String {
        val source = if (barLang == lang) table else english
        return fill(source[key] ?: english[key] ?: key, args)
    }

    private fun fill(template: String, args: Array<out Pair<String, Any?>>): String {
        var s = template
        for ((k, v) in args) s = s.replace("{$k}", v?.toString() ?: "")
        return s
    }

    private fun load(code: String): Map<String, String> = try {
        val ctx = context ?: return emptyMap()
        val text = ctx.assets.open("i18n/$code.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        val o = JSONObject(text)
        val map = HashMap<String, String>()
        val keys = o.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            map[k] = o.optString(k)
        }
        map
    } catch (e: Exception) {
        emptyMap()
    }
}

/** Raccourci : texte de l'interface dans la langue choisie. */
fun t(key: String, vararg args: Pair<String, Any?>): String = I18n.t(key, *args)
