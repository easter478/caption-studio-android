package com.captionstudio.app.engine

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.tasks.await

/** On-device translation (ML Kit). Language packs (~30 MB each) download on first use. */
object Translate {
    fun supported(code: String) = TranslateLanguage.fromLanguageTag(code) != null

    suspend fun lines(texts: List<String>, from: String, to: String, onEach: (Int) -> Unit = {}): List<String> {
        val src = TranslateLanguage.fromLanguageTag(from) ?: throw IllegalArgumentException("Can't translate from ${from}.")
        val dst = TranslateLanguage.fromLanguageTag(to) ?: throw IllegalArgumentException("Can't translate to ${to}.")
        val client = Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(src).setTargetLanguage(dst).build())
        try {
            client.downloadModelIfNeeded(DownloadConditions.Builder().build()).await()
            return texts.mapIndexed { i, t ->
                val r = if (t.isBlank()) "" else client.translate(t).await()
                onEach(i + 1)
                r
            }
        } finally {
            client.close()
        }
    }
}
