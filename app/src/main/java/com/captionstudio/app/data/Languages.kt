package com.captionstudio.app.data

import java.util.Locale

/** Languages the app offers for speech and captions (all supported by on-device translation). */
object Languages {
    val speech = listOf("auto", "hi", "en", "ta", "te", "kn", "ml", "mr", "bn", "gu", "ur", "pa")
    val targets = listOf("en", "hi", "ta", "te", "kn", "ml", "mr", "bn", "gu", "ur", "ar", "es", "fr", "de", "pt", "ru", "ja", "ko", "zh", "id")

    fun name(code: String): String = when (code) {
        "auto" -> "Auto-detect"
        else -> Locale.forLanguageTag(code).getDisplayLanguage(Locale.ENGLISH).ifBlank { code }
    }

    /** Scripts that are not Latin, so a romanized ("Hinglish-style") layer makes sense. */
    fun nonLatin(code: String) = code in setOf("hi", "mr", "ta", "te", "kn", "ml", "bn", "gu", "pa", "ur", "ar", "ru", "ja", "ko", "zh")

    fun layerLabel(p: Project, key: String): String = when (key) {
        KEY_SRC -> "As spoken (${name(p.srcLang)})"
        KEY_ROM -> if (p.srcLang == "hi") "Hinglish" else "${name(p.srcLang)} in English letters"
        else -> name(key)
    }

    fun layerShort(p: Project, key: String): String = when (key) {
        KEY_SRC -> "As spoken"
        KEY_ROM -> if (p.srcLang == "hi") "Hinglish" else "Romanized"
        else -> name(key)
    }
}
