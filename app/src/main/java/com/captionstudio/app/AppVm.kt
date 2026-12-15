package com.captionstudio.app

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.captionstudio.app.data.KEY_ROM
import com.captionstudio.app.data.KEY_SRC
import com.captionstudio.app.data.Languages
import com.captionstudio.app.data.Layer
import com.captionstudio.app.data.Line
import com.captionstudio.app.data.Project
import com.captionstudio.app.data.ProjectStore
import com.captionstudio.app.data.Style
import com.captionstudio.app.data.VideoInfo
import com.captionstudio.app.data.readVideoInfo
import com.captionstudio.app.engine.JobState
import com.captionstudio.app.engine.ModelStore
import com.captionstudio.app.engine.Pipeline
import com.captionstudio.app.engine.SpeechModel
import com.captionstudio.app.engine.Translate
import com.captionstudio.app.engine.WhisperLib
import com.captionstudio.app.render.CaptionFonts
import com.captionstudio.app.render.CaptionRenderer
import com.captionstudio.app.render.Exporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

sealed interface Screen {
    data object Home : Screen
    data class New(val uri: Uri, val info: VideoInfo) : Screen
    data object Working : Screen
    data class Editor(val id: String, val tab: Int = 0) : Screen
}

data class ModelDownload(val model: SpeechModel, val progress: Float, val error: String? = null)
data class ExportState(val running: Boolean = false, val progress: Float = 0f, val done: Uri? = null, val srt: List<String> = emptyList(), val error: String? = null)

class AppVm(app: Application) : AndroidViewModel(app) {
    private val ctx: Context get() = getApplication()
    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)
    val store = ProjectStore(app)
    private val captionFonts by lazy { CaptionFonts(app) }
    val renderer by lazy { CaptionRenderer(captionFonts) }
    /** Small moving samples on the Style tab. */
    val sampler by lazy { CaptionRenderer(captionFonts) }

    var screen by mutableStateOf<Screen>(Screen.Home)
    var projects by mutableStateOf(store.list())
    var themeMode by mutableStateOf(prefs.getString("theme", "system")!!)
        private set
    var model by mutableStateOf(runCatching { SpeechModel.valueOf(prefs.getString("model", "BEST")!!) }.getOrDefault(SpeechModel.BEST))
        private set
    var download by mutableStateOf<ModelDownload?>(null)
    var job by mutableStateOf(JobState())
    var jobName by mutableStateOf("")
    var exportState by mutableStateOf(ExportState())
    var busyLines by mutableStateOf(setOf<Long>())
    var message by mutableStateOf<String?>(null)

    private var work: Job? = null
    private var dlJob: Job? = null
    @Volatile private var cancelled = false

    fun setTheme(m: String) { themeMode = m; prefs.edit().putString("theme", m).apply() }
    fun chooseModel(m: SpeechModel) { model = m; prefs.edit().putString("model", m.name).apply() }

    fun project(id: String) = projects.firstOrNull { it.id == id }

    fun back() {
        when (val s = screen) {
            is Screen.New -> screen = Screen.Home
            is Screen.Working -> { cancelWork(); }
            is Screen.Editor -> if (s.tab > 0) screen = s.copy(tab = s.tab - 1) else screen = Screen.Home
            else -> {}
        }
    }

    fun openVideo(uri: Uri) {
        runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        viewModelScope.launch {
            val info = runCatching { withContext(Dispatchers.IO) { readVideoInfo(ctx, uri) } }.getOrElse {
                message = "This video can't be opened."; return@launch
            }
            if (info.durationMs <= 0) { message = "This file doesn't look like a video."; return@launch }
            screen = Screen.New(uri, info)
        }
    }

    // ---------- models ----------
    fun downloadModel(m: SpeechModel, then: (() -> Unit)? = null) {
        if (dlJob?.isActive == true) return
        dlJob = viewModelScope.launch {
            download = ModelDownload(m, 0f)
            try {
                ModelStore.download(ctx, m) { p -> download = ModelDownload(m, p) }
                download = null
                then?.invoke()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) { download = null; throw e }
                download = ModelDownload(m, 0f, e.message ?: "Download failed.")
            }
        }
    }

    fun cancelDownload() { dlJob?.cancel(); download = null }

    fun deleteModel(m: SpeechModel) { ModelStore.delete(ctx, m); projects = projects }

    // ---------- transcribe ----------
    fun transcribe(uri: Uri, info: VideoInfo, speak: String, romanize: Boolean, targets: List<String>) {
        if (!ModelStore.has(ctx, model)) { downloadModel(model) { transcribe(uri, info, speak, romanize, targets) }; return }
        cancelled = false
        job = JobState()
        jobName = info.name
        screen = Screen.Working
        val newScreen = Screen.New(uri, info)
        work = viewModelScope.launch {
            try {
                val tr = Pipeline.transcribe(ctx, uri, ModelStore.file(ctx, model).path, speak, 0, { cancelled }) { f -> job = f(job) }
                val lang = tr.lang
                val layers = buildList {
                    add(KEY_SRC)
                    if (romanize && Languages.nonLatin(lang)) add(KEY_ROM)
                    targets.filter { it != lang && Translate.supported(it) }.forEach { add(it) }
                }
                job = job.copy(step = 2, speech = 1f, note = "")
                // English letters are made on the phone; each translation succeeds or fails on its own.
                var lines = if (KEY_ROM in layers) Pipeline.deriveLayers(tr.lines, lang, listOf(KEY_SRC, KEY_ROM)) else tr.lines
                val targetsOk = layers.filter { it != KEY_SRC && it != KEY_ROM }
                val failed = mutableListOf<String>()
                targetsOk.forEachIndexed { i, k ->
                    try {
                        lines = Pipeline.deriveLayers(lines, lang, listOf(KEY_SRC, k)) { p -> job = job.copy(translate = (i + p) / targetsOk.size) }
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        failed += k
                    }
                }
                if (failed.isNotEmpty()) message = "Couldn't translate to ${failed.joinToString { Languages.name(it) }} yet. Open it in the transcript and tap Translate now."
                val present = layers
                val top = if (lang == "hi" && present.contains(KEY_SRC)) KEY_SRC else present.first()
                val pop = if (present.contains(KEY_ROM)) KEY_ROM else KEY_SRC
                val p = Project(
                    UUID.randomUUID().toString(), info.name, uri.toString(), info.durationMs, info.width, info.height, lang,
                    present, lines, Style(topLayer = top, popLayer = pop),
                )
                withContext(Dispatchers.IO) { store.save(p); store.makeThumb(p.id, uri) }
                projects = store.list()
                job = job.copy(step = 3, translate = 1f)
                screen = Screen.Editor(p.id, 0)
            } catch (e: Exception) {
                if (cancelled || e is kotlinx.coroutines.CancellationException || e.message == "cancelled") { screen = newScreen; return@launch }
                job = job.copy(error = e.message ?: "Something went wrong.")
            }
        }
    }

    fun cancelWork() {
        cancelled = true
        runCatching { WhisperLib.abort() }
        work?.cancel()
        val s = screen
        if (s is Screen.Working) screen = Screen.Home
    }

    // ---------- editing ----------
    fun update(p: Project) {
        val np = p.copy(updated = System.currentTimeMillis())
        projects = projects.map { if (it.id == np.id) np else it }
        viewModelScope.launch(Dispatchers.IO) { store.save(np) }
    }

    private fun mapLine(p: Project, id: Long, f: (Line) -> Line) = p.copy(lines = p.lines.map { if (it.id == id) f(it) else it })

    fun editText(p: Project, id: Long, key: String, text: String) {
        if (text.isBlank()) return
        update(mapLine(p, id) { l ->
            val ly = l.layers[key] ?: Layer.of("", l.start, l.end)
            val nl = ly.withText(text, l.start, l.end)
            var layers = l.layers + (key to nl)
            // Romanized words follow the spoken ones 1:1, so redo them straight away.
            if (key == KEY_SRC && p.layers.contains(KEY_ROM)) {
                val rom = com.captionstudio.app.engine.Romanize.text(nl.text, p.srcLang).split(" ").filter { it.isNotEmpty() }
                layers = layers + (KEY_ROM to if (rom.size == nl.words.size) Layer(rom.joinToString(" "), nl.words.mapIndexed { i, w -> w.copy(text = rom[i]) }, nl.emph) else Layer.of(rom.joinToString(" "), l.start, l.end))
            }
            l.copy(layers = layers)
        })
    }

    fun toggleEmph(p: Project, id: Long, key: String, idx: Int) = update(mapLine(p, id) { l ->
        val ly = l.layers[key] ?: return@mapLine l
        l.copy(layers = l.layers + (key to ly.copy(emph = if (idx in ly.emph) ly.emph - idx else ly.emph + idx)))
    })

    fun deleteLine(p: Project, id: Long) = update(p.copy(lines = p.lines.filter { it.id != id }))

    fun mergeNext(p: Project, id: Long) {
        val i = p.lines.indexOfFirst { it.id == id }
        if (i < 0 || i >= p.lines.size - 1) return
        val a = p.lines[i]; val b = p.lines[i + 1]
        val keys = a.layers.keys + b.layers.keys
        val merged = Line(a.id, a.start, b.end, keys.associateWith { k ->
            val x = a.layers[k]; val y = b.layers[k]
            if (x != null && y != null) Layer("${x.text} ${y.text}", x.words + y.words, x.emph + y.emph.map { it + x.words.size })
            else (x ?: y)!!
        })
        update(p.copy(lines = p.lines.toMutableList().apply { set(i, merged); removeAt(i + 1) }))
    }

    /** Move a line's start or end (ms). Word times inside are squeezed to fit. */
    fun nudge(p: Project, id: Long, dStart: Long, dEnd: Long) = update(mapLine(p, id) { l ->
        val ns = (l.start + dStart).coerceAtLeast(0)
        val ne = (l.end + dEnd).coerceAtLeast(ns + 200)
        val f = { t: Long -> ns + ((t - l.start).toDouble() / (l.end - l.start).coerceAtLeast(1) * (ne - ns)).toLong() }
        l.copy(start = ns, end = ne, layers = l.layers.mapValues { (_, ly) -> ly.copy(words = ly.words.map { it.copy(start = f(it.start), end = f(it.end)) }) })
    })

    /** Re-make romanized + translated versions of one line from its spoken text. */
    fun retranslate(p: Project, id: Long) {
        val line = p.lines.firstOrNull { it.id == id } ?: return
        busyLines = busyLines + id
        viewModelScope.launch {
            try {
                val nl = Pipeline.deriveLayers(listOf(line), p.srcLang, p.layers).first()
                val cur = project(p.id) ?: p
                update(mapLine(cur, id) { nl })
            } catch (e: Exception) {
                message = "Couldn't translate: ${e.message ?: "no connection"}"
            } finally { busyLines = busyLines - id }
        }
    }

    fun addLanguage(p: Project, key: String) {
        if (p.layers.contains(key)) return
        busyLines = busyLines + p.lines.map { it.id }
        viewModelScope.launch {
            try {
                val layers = p.layers + key
                val lines = Pipeline.deriveLayers(p.lines, p.srcLang, listOf(KEY_SRC, key))
                val cur = project(p.id) ?: p
                update(cur.copy(layers = layers, lines = cur.lines.map { l -> lines.firstOrNull { it.id == l.id }?.let { n -> l.copy(layers = l.layers + (key to n.layers[key]!!)) } ?: l }))
            } catch (e: Exception) {
                message = "Couldn't add ${Languages.name(key)}: ${e.message ?: "no connection"}"
            } finally { busyLines = emptySet() }
        }
    }

    /** Translate the lines that don't have this language yet. */
    fun fillLayer(p: Project, key: String) {
        val missing = p.lines.filter { it.layers[key] == null }
        if (missing.isEmpty()) return
        busyLines = busyLines + missing.map { it.id }
        viewModelScope.launch {
            try {
                val done = Pipeline.deriveLayers(missing, p.srcLang, listOf(KEY_SRC, key))
                val cur = project(p.id) ?: p
                update(cur.copy(lines = cur.lines.map { l -> done.firstOrNull { it.id == l.id }?.let { n -> l.copy(layers = l.layers + (key to n.layers[key]!!)) } ?: l }))
            } catch (e: Exception) {
                message = "Couldn't translate to ${Languages.name(key)}: ${e.message ?: "no connection"}. Check the internet and try again."
            } finally { busyLines = busyLines - missing.map { it.id }.toSet() }
        }
    }

    fun removeLanguage(p: Project, key: String) {
        if (key == KEY_SRC) return
        val st = p.style
        update(p.copy(layers = p.layers - key, lines = p.lines.map { it.copy(layers = it.layers - key) },
            style = st.copy(topLayer = if (st.topLayer == key) KEY_SRC else st.topLayer, popLayer = if (st.popLayer == key) KEY_SRC else st.popLayer)))
    }

    fun rename(p: Project, name: String) { if (name.isNotBlank()) update(p.copy(name = name.trim())) }

    fun deleteProject(id: String) {
        store.delete(id)
        projects = store.list()
        if ((screen as? Screen.Editor)?.id == id) screen = Screen.Home
    }

    // ---------- export ----------
    fun export(p: Project, burn: Boolean, srt: Boolean, height: Int) {
        if (exportState.running) return
        exportState = ExportState(running = true)
        work = viewModelScope.launch {
            try {
                val names = if (srt) withContext(Dispatchers.IO) { Exporter.exportSrt(ctx, p) { Languages.layerShort(p, it) } } else emptyList()
                val uri = if (burn) Exporter.exportVideo(ctx, p, CaptionRenderer(captionFonts), height) { f -> exportState = exportState.copy(progress = f) } else null
                exportState = ExportState(done = uri, srt = names)
            } catch (e: Exception) {
                exportState = if (e is kotlinx.coroutines.CancellationException) ExportState() else ExportState(error = e.message ?: "Export failed.")
            }
        }
    }

    fun cancelExport() { work?.cancel(); exportState = ExportState() }
    fun resetExport() { exportState = ExportState() }
}
