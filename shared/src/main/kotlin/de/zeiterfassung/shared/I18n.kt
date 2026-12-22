package de.zeiterfassung.shared

import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.util.Locale

/**
 * Translations. The English text in the source code is the key; the files in
 * `resources/lang/<code>.json` map it to the other languages. A missing entry
 * falls back to the English text, so a partial translation is always usable.
 */
object I18n {
    /** Supported languages with their own names, in display order. */
    val LANGUAGES: Map<String, String> = linkedMapOf(
        "en" to "English", "de" to "Deutsch", "es" to "Español", "fr" to "Français",
        "it" to "Italiano", "ja" to "日本語", "ko" to "한국어", "nl" to "Nederlands",
        "pl" to "Polski", "pt-BR" to "Português (Brasil)", "ru" to "Русский",
        "tr" to "Türkçe", "zh-CN" to "简体中文", "zh-TW" to "繁體中文",
    )

    @Volatile private var texts: Map<String, String> = emptyMap()

    @Volatile var language: String = "en"
        private set

    /** Switches to [code] (one of [LANGUAGES]); anything else falls back to English. */
    fun use(code: String) {
        val lang = if (code in LANGUAGES) code else "en"
        if (lang == language) return
        texts = load(lang)
        language = lang
    }

    /** Texts of a language file; empty for English. */
    fun load(lang: String): Map<String, String> {
        if (lang == "en" || lang !in LANGUAGES) return emptyMap()
        val json = I18n::class.java.getResourceAsStream("/lang/$lang.json")
            ?.use { it.readBytes().toString(Charsets.UTF_8) } ?: return emptyMap()
        return Json.decodeFromString(MapSerializer(String.serializer(), String.serializer()), json)
    }

    /** Best supported language for a locale such as "pt-PT", "zh-Hant-HK" or "de-AT". */
    fun match(locale: Locale): String {
        val lang = locale.language
        if (lang == "zh") {
            val traditional = locale.script == "Hant" || locale.country in setOf("TW", "HK", "MO")
            return if (traditional) "zh-TW" else "zh-CN"
        }
        if (lang == "pt") return "pt-BR"
        return if (lang in LANGUAGES) lang else "en"
    }

    fun text(key: String): String = texts[key] ?: key
}

/** Translates an English text; `{0}`, `{1}` … are replaced by [args]. */
fun tr(text: String, vararg args: Any?): String {
    val t = I18n.text(text)
    if (args.isEmpty()) return t
    return PLACEHOLDER.replace(t) { m ->
        val i = m.groupValues[1].toInt()
        if (i < args.size) args[i].toString() else m.value
    }
}

private val PLACEHOLDER = Regex("\\{(\\d)\\}")

/** Marks a text for translation where it is only stored; show it with [tr] later. */
fun trKey(text: String): String = text
