package com.captionstudio.app.data

import org.json.JSONArray
import org.json.JSONObject

/** One word with its time on the video (ms). */
data class Word(val text: String, val start: Long, val end: Long)

/** One language version of a caption line. emph = indexes of words that get the highlight look. */
data class Layer(val text: String, val words: List<Word>, val emph: Set<Int> = emptySet()) {
    /** New text for this line: keep word times when the word count is the same, else spread them by length. */
    fun withText(newText: String, start: Long, end: Long): Layer {
        val tokens = newText.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val newWords = if (tokens.size == words.size) tokens.mapIndexed { i, w -> words[i].copy(text = w) }
        else spread(tokens, start, end)
        val oldEmph = emph.mapNotNull { words.getOrNull(it)?.text?.let(::bare) }.toSet()
        val keep = newWords.indices.filter { bare(newWords[it].text) in oldEmph }.toSet()
        return Layer(tokens.joinToString(" "), newWords, keep)
    }

    companion object {
        fun bare(w: String) = w.trim().trim(',', '.', '!', '?', '।', '"', '\'', ':', ';', '—', '-').lowercase()

        /** Even timing for text that has no real word times (translations, edits). */
        fun spread(tokens: List<String>, start: Long, end: Long): List<Word> {
            if (tokens.isEmpty()) return emptyList()
            val weights = tokens.map { it.length + 2.0 }
            val total = weights.sum()
            var acc = 0.0
            val span = (end - start).coerceAtLeast(1)
            return tokens.mapIndexed { i, w ->
                val s = start + (span * acc / total).toLong()
                acc += weights[i]
                Word(w, s, start + (span * acc / total).toLong())
            }
        }

        fun of(text: String, start: Long, end: Long, emphWords: Set<String> = emptySet()): Layer {
            val tokens = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            val words = spread(tokens, start, end)
            return Layer(tokens.joinToString(" "), words, words.indices.filter { bare(words[it].text) in emphWords }.toSet())
        }
    }
}

data class Line(val id: Long, val start: Long, val end: Long, val layers: Map<String, Layer>)

enum class Look(val title: String, val sub: String) {
    TICKER("Top transcript + word pop", "Full lines above, 1–3 words on the video"),
    MIX("Shorts mix", "Changes layout every few words"),
    RED_BELOW("Script below", "Red script word over the bottom of a big one"),
    RED_TOP("Script on top", "Red script word over the top of a big one"),
    BESIDE("Small beside", "Small words stacked left of a big one"),
    ABOVE("Small above", "Small words over a big one"),
    BELOW("Small below", "Small words under a big one"),
    BIG("Big words", "Large words in the middle of the video"),
    KARAOKE("Karaoke line", "Whole line, words light up as spoken"),
    PLAIN("Plain subtitles", "Classic line at the bottom");

    /** Looks built from a big word with small and script words arranged around it. */
    val lockup get() = this in MIX..BELOW
    /** Lockup looks that use the script word. */
    val hasScript get() = this == MIX || this == RED_BELOW || this == RED_TOP
}

/** How captions come in. ms = how long one word takes to arrive. */
enum class Entrance(val title: String, val ms: Int) {
    NONE("None", 0),
    FADE("Fade", 140),
    POP("Pop", 160),
    ZOOM_IN("Zoom in", 280),
    ZOOM_OUT("Zoom out", 280),
    BOUNCE("Bounce", 420),
    SLIDE("Slide up", 240),
    TILT("Swing", 380),
    SLOW_ZOOM("Slow zoom", 200),
}

enum class Highlight(val title: String) { SCRIPT("Red script"), COLOR("Yellow"), OFF("No highlight") }
enum class VideoPos(val title: String) { MIDDLE("Middle"), LOWER("Lower") }

data class Style(
    val look: Look = Look.TICKER,
    val topLayer: String = KEY_SRC,
    val popLayer: String = KEY_SRC,
    val wordsAtOnce: Int = 2,
    val highlight: Highlight = Highlight.SCRIPT,
    val videoPos: VideoPos = VideoPos.MIDDLE,
    val topSize: Float = 0.4f,   // 0..1
    val popSize: Float = 0.4f,   // 0..1
    val entrance: Entrance = Entrance.POP,
    val topOn: Boolean = false,  // lockup looks: also show the running transcript above the video
)

const val KEY_SRC = "src"
const val KEY_ROM = "rom"

data class Project(
    val id: String,
    val name: String,
    val videoUri: String,
    val durationMs: Long,
    val videoW: Int,
    val videoH: Int,
    val srcLang: String,          // detected or chosen language of the speech
    val layers: List<String>,     // layer keys in display order: src, rom?, then target language codes
    val lines: List<Line>,
    val style: Style = Style(),
    val created: Long = System.currentTimeMillis(),
    val updated: Long = System.currentTimeMillis(),
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("name", name); put("videoUri", videoUri); put("durationMs", durationMs)
        put("videoW", videoW); put("videoH", videoH); put("srcLang", srcLang)
        put("layers", JSONArray(layers)); put("created", created); put("updated", updated)
        put("style", JSONObject().apply {
            put("look", style.look.name); put("topLayer", style.topLayer); put("popLayer", style.popLayer)
            put("wordsAtOnce", style.wordsAtOnce); put("highlight", style.highlight.name); put("videoPos", style.videoPos.name)
            put("topSize", style.topSize.toDouble()); put("popSize", style.popSize.toDouble())
            put("entrance", style.entrance.name); put("topOn", style.topOn)
        })
        put("lines", JSONArray().apply {
            lines.forEach { l ->
                put(JSONObject().apply {
                    put("id", l.id); put("start", l.start); put("end", l.end)
                    put("layers", JSONObject().apply {
                        l.layers.forEach { (k, ly) ->
                            put(k, JSONObject().apply {
                                put("text", ly.text)
                                put("emph", JSONArray(ly.emph.sorted()))
                                put("words", JSONArray().apply { ly.words.forEach { w -> put(JSONArray().put(w.text).put(w.start).put(w.end)) } })
                            })
                        }
                    })
                })
            }
        })
    }

    companion object {
        fun fromJson(o: JSONObject): Project {
            val st = o.optJSONObject("style") ?: JSONObject()
            val style = Style(
                look = runCatching { Look.valueOf(st.optString("look")) }.getOrDefault(Look.TICKER),
                topLayer = st.optString("topLayer", KEY_SRC), popLayer = st.optString("popLayer", KEY_SRC),
                wordsAtOnce = st.optInt("wordsAtOnce", 2),
                highlight = runCatching { Highlight.valueOf(st.optString("highlight")) }.getOrDefault(Highlight.SCRIPT),
                videoPos = runCatching { VideoPos.valueOf(st.optString("videoPos")) }.getOrDefault(VideoPos.MIDDLE),
                topSize = st.optDouble("topSize", 0.4).toFloat(), popSize = st.optDouble("popSize", 0.4).toFloat(),
                entrance = runCatching { Entrance.valueOf(st.optString("entrance")) }.getOrDefault(Entrance.POP),
                topOn = st.optBoolean("topOn", false),
            )
            val la = o.getJSONArray("layers")
            val ls = o.getJSONArray("lines")
            val lines = (0 until ls.length()).map { i ->
                val l = ls.getJSONObject(i)
                val lo = l.getJSONObject("layers")
                val layers = lo.keys().asSequence().associateWith { k ->
                    val ly = lo.getJSONObject(k)
                    val wa = ly.getJSONArray("words")
                    val ea = ly.optJSONArray("emph") ?: JSONArray()
                    Layer(
                        ly.getString("text"),
                        (0 until wa.length()).map { j -> val w = wa.getJSONArray(j); Word(w.getString(0), w.getLong(1), w.getLong(2)) },
                        (0 until ea.length()).map { ea.getInt(it) }.toSet(),
                    )
                }
                Line(l.getLong("id"), l.getLong("start"), l.getLong("end"), layers)
            }
            return Project(
                o.getString("id"), o.getString("name"), o.getString("videoUri"), o.getLong("durationMs"),
                o.getInt("videoW"), o.getInt("videoH"), o.getString("srcLang"),
                (0 until la.length()).map { la.getString(it) }, lines, style,
                o.optLong("created"), o.optLong("updated"),
            )
        }
    }
}
