package com.captionstudio.app.engine

import android.content.Context
import android.net.Uri
import com.captionstudio.app.data.KEY_ROM
import com.captionstudio.app.data.KEY_SRC
import com.captionstudio.app.data.Layer
import com.captionstudio.app.data.Line
import com.captionstudio.app.data.Word
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException

/** What the transcribe job is doing, for the progress screen. */
data class JobState(
    val step: Int = 0,             // 0 audio, 1 speech, 2 translate, 3 done
    val audio: Float = 0f,
    val speech: Float = 0f,
    val translate: Float = 0f,
    val note: String = "",
    val error: String? = null,
)

class Transcription(val lang: String, val lines: List<Line>)

object Pipeline {
    private val sentenceEnd = Regex("[.?!।]$")

    /** Turn whisper's word list into caption lines. */
    fun buildLines(words: List<Word>): List<Line> {
        val out = mutableListOf<Line>()
        var cur = mutableListOf<Word>()
        var id = System.currentTimeMillis()
        fun flush() {
            if (cur.isEmpty()) return
            val text = cur.joinToString(" ") { it.text }
            out += Line(id++, cur.first().start, cur.last().end, mapOf(KEY_SRC to Layer(text, cur.toList())))
            cur = mutableListOf()
        }
        // Visible letters only: Indic vowel signs and viramas don't take up a letter's room.
        fun visible(s: String) = s.count { Character.getType(it) != Character.NON_SPACING_MARK.toInt() && Character.getType(it) != Character.COMBINING_SPACING_MARK.toInt() } + 1
        fun wordsToSentenceEnd(from: Int): Int {
            var n = 0
            for (k in from until words.size) { n++; if (sentenceEnd.containsMatchIn(words[k].text)) return n }
            return Int.MAX_VALUE
        }
        words.forEachIndexed { i, w ->
            cur += w
            val next = words.getOrNull(i + 1)
            val chars = cur.sumOf { visible(it.text) }
            val gap = if (next != null) next.start - w.end else 0
            val long = (chars > 52 || w.end - cur.first().start > 6000) && wordsToSentenceEnd(i + 1) > 2
            if (sentenceEnd.containsMatchIn(w.text) || gap > 700 || long || chars > 70) flush()
        }
        flush()
        return out
    }

    /** Join whisper's pieces into whole words ("Nova" + "," → "Nova,"), drop non-speech markers. */
    private fun cleanWords(raw: List<Word>): List<Word> {
        val out = mutableListOf<Word>()
        raw.forEach { w ->
            val t = w.text
            if (t.isBlank()) return@forEach
            val trimmed = t.trim()
            if (trimmed.startsWith("[") || trimmed.startsWith("(") && trimmed.endsWith(")")) return@forEach
            if (!t.startsWith(" ") && out.isNotEmpty()) {
                val last = out.removeAt(out.size - 1)
                out += Word(last.text + trimmed, last.start, w.end)
            } else out += Word(trimmed, w.start, maxOf(w.end, w.start + 60))
        }
        return out
    }

    suspend fun transcribe(
        ctx: Context, uri: Uri, modelPath: String, lang: String, threads: Int,
        isCancelled: () -> Boolean, update: ((JobState) -> JobState) -> Unit,
    ): Transcription = withContext(Dispatchers.Default) {
        val samples = AudioDecoder.decode16k(ctx, uri, isCancelled) { p -> update { it.copy(audio = p) } }
        if (samples.size < 8000) throw IOException("The video has less than half a second of sound.")
        update { it.copy(step = 1, audio = 1f) }
        val wctx = WhisperLib.initContext(modelPath)
        if (wctx == 0L) throw IOException("The speech model could not be opened. Delete it in Settings and download it again.")
        val bytes = try {
            val prompt = if (lang == "hi" || lang == "auto") "हाँ, तो आज हम बात करेंगे। Okay, let's start." else null
            WhisperLib.transcribe(wctx, samples, lang, threads, prompt) { p -> update { it.copy(speech = p / 100f) } }
        } finally {
            WhisperLib.freeContext(wctx)
        }
        val o = JSONObject(String(bytes, Charsets.UTF_8))
        if (o.has("error")) throw IOException(if (o.getString("error") == "cancelled") "cancelled" else "Transcription failed.")
        val arr = o.getJSONArray("words")
        val raw = (0 until arr.length()).map { arr.getJSONObject(it).let { w -> Word(w.getString("w"), w.getLong("t0"), w.getLong("t1")) } }
        val words = cleanWords(raw)
        if (words.isEmpty()) throw IOException("No speech was found in this video.")
        Transcription(o.getString("lang"), buildLines(words))
    }

    /** Adds the romanized and translated layers to these lines (all lines, or only the ones given). */
    suspend fun deriveLayers(
        lines: List<Line>, srcLang: String, layers: List<String>, onProgress: (Float) -> Unit = {},
    ): List<Line> {
        var result = lines
        val targets = layers.filter { it != KEY_SRC }
        val total = (targets.size * lines.size).coerceAtLeast(1)
        var done = 0
        for (key in targets) {
            val texts: List<String> = if (key == KEY_ROM) {
                lines.map { Romanize.text(it.layers[KEY_SRC]?.text.orEmpty(), srcLang) }.also { done += lines.size; onProgress(done.toFloat() / total) }
            } else {
                val base = done
                Translate.lines(lines.map { it.layers[KEY_SRC]?.text.orEmpty() }, srcLang, key) { n ->
                    onProgress((base + n).toFloat() / total)
                }.also { done += lines.size }
            }
            result = result.mapIndexed { i, l ->
                val old = l.layers[key]
                val src = l.layers[KEY_SRC]
                // Romanized words line up 1:1 with the spoken words, so they keep the real timing.
                val layer = if (key == KEY_ROM && src != null) {
                    val toks = texts[i].split(" ").filter { it.isNotEmpty() }
                    if (toks.size == src.words.size) Layer(toks.joinToString(" "), src.words.mapIndexed { j, w -> w.copy(text = toks[j]) }, src.emph)
                    else Layer.of(texts[i], l.start, l.end)
                } else Layer.of(texts[i], l.start, l.end)
                l.copy(layers = l.layers + (key to if (old != null && old.emph.isNotEmpty()) layer.copy(emph = old.emph.filter { it < layer.words.size }.toSet()) else layer))
            }
        }
        return result
    }
}
