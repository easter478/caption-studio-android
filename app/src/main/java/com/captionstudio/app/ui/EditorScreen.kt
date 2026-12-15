package com.captionstudio.app.ui

import android.content.Intent
import android.view.TextureView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.captionstudio.app.AppVm
import com.captionstudio.app.Screen
import com.captionstudio.app.data.Highlight
import com.captionstudio.app.data.KEY_SRC
import com.captionstudio.app.data.Languages
import com.captionstudio.app.data.Line
import com.captionstudio.app.data.Look
import com.captionstudio.app.data.Project
import com.captionstudio.app.data.VideoPos
import com.captionstudio.app.render.Frame

private val tabs = listOf("Transcript", "Style", "Export")

@Composable
fun EditorScreen(vm: AppVm, s: Screen.Editor) {
    val t = LocalTokens.current
    val p = vm.project(s.id) ?: run { vm.screen = Screen.Home; return }
    Column(Modifier.fillMaxSize()) {
        TopBar(p.name.substringBeforeLast('.'), { vm.screen = Screen.Home })
        Row(Modifier.padding(horizontal = Space.l).padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            tabs.forEachIndexed { i, label ->
                val on = s.tab == i
                Box(Modifier.weight(1f).heightIn(min = 40.dp).clip(RoundedCornerShape(Radius.sm))
                    .background(if (on) t.tint else Color.Transparent)
                    .border(1.dp, if (on) t.line else Color.Transparent, RoundedCornerShape(Radius.sm))
                    .clickable(role = Role.Tab) { vm.screen = s.copy(tab = i) }, contentAlignment = Alignment.Center) {
                    Txt(label, Type.chip, if (on) t.ink else t.mute)
                }
            }
        }
        Box(Modifier.weight(1f)) {
            when (s.tab) {
                0 -> TranscriptTab(vm, p)
                1 -> StyleTab(vm, p)
                else -> ExportTab(vm, p)
            }
        }
        Column(Modifier.navigationBarsPadding().padding(horizontal = Space.l, vertical = 10.dp)) {
            when (s.tab) {
                0 -> PrimaryButton("Style captions", { vm.screen = s.copy(tab = 1) })
                1 -> PrimaryButton("Export video", { vm.screen = s.copy(tab = 2) })
                else -> ExportButton(vm, p)
            }
        }
    }
}

fun fmtTime(ms: Long): String = "%d:%02d.%d".format(ms / 60000, ms / 1000 % 60, ms / 100 % 10)

// ---------------------------------------------------------------- Transcript

@Composable
private fun TranscriptTab(vm: AppVm, p: Project) {
    val t = LocalTokens.current
    val fonts = LocalFonts.current
    var view by remember(p.id) { mutableStateOf(KEY_SRC) }
    if (view !in p.layers) view = KEY_SRC
    var editing by remember { mutableStateOf<Line?>(null) }
    var langs by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = Space.l, end = Space.l, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Txt("Heard ${Languages.name(p.srcLang)} · ${p.lines.size} lines · ${fmtDur(p.durationMs)}", Type.small, t.mute, Modifier.padding(bottom = 10.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                p.layers.forEach { k -> Chip(Languages.layerShort(p, k), view == k, { view = k }) }
                Chip("+ Language", false, { langs = true })
            }
            Txt("Tap a word to make it pop on screen. Tap the pencil to change a line.", Type.small, t.mute, Modifier.padding(top = 12.dp))
            val missing = p.lines.count { it.layers[view] == null }
            if (missing > 0) Panel(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                Row(Modifier.padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Txt(if (vm.busyLines.isNotEmpty()) "Translating…" else "$missing lines aren't in ${Languages.layerShort(p, view)} yet.", Type.small, modifier = Modifier.weight(1f))
                    if (vm.busyLines.isEmpty()) GhostButton("Translate now", { vm.fillLayer(p, view) })
                }
            }
        }
        items(p.lines, key = { it.id }) { l ->
            val ly = l.layers[view]
            Panel(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(start = 12.dp, top = 6.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Txt("${fmtTime(l.start)} – ${fmtTime(l.end)}", Type.label, t.mute, Modifier.weight(1f))
                    if (l.id in vm.busyLines) Txt("Translating…", Type.label, t.mute, Modifier.padding(end = 8.dp))
                    IconBtn(Icons.Rounded.Edit, "Edit this line", { editing = l })
                }
                if (ly == null) Txt("Not translated yet.", Type.small, t.mute, Modifier.padding(start = 12.dp, bottom = 12.dp))
                else ChipFlowTight(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 12.dp)) {
                    ly.words.forEachIndexed { i, w ->
                        val on = i in ly.emph
                        Box(Modifier.clip(RoundedCornerShape(6.dp)).background(if (on) t.acc else Color.Transparent)
                            .clickable(role = Role.Button, onClickLabel = if (on) "Stop highlighting" else "Highlight") { vm.toggleEmph(p, l.id, view, i) }
                            .padding(horizontal = 4.dp, vertical = 2.dp)) {
                            Txt(w.text, Type.body.copy(fontSize = Type.heading.fontSize), if (on) t.accInk else t.ink, family = fonts.forText(w.text))
                        }
                    }
                }
            }
        }
    }
    editing?.let { l -> EditLineSheet(vm, p, p.lines.firstOrNull { it.id == l.id } ?: l, view) { editing = null } }
    if (langs) LanguagesSheet(vm, p) { langs = false }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ChipFlowTight(modifier: Modifier, content: @Composable () -> Unit) =
    androidx.compose.foundation.layout.FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(1.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) { content() }

@Composable
private fun EditLineSheet(vm: AppVm, p: Project, l: Line, key: String, onDismiss: () -> Unit) {
    val t = LocalTokens.current
    val fonts = LocalFonts.current
    var text by remember(l.id, key) { mutableStateOf(l.layers[key]?.text.orEmpty()) }
    var confirmDelete by remember { mutableStateOf(false) }
    val isSrc = key == KEY_SRC
    val others = p.layers.size > 1
    Sheet(onDismiss) {
        SheetTitle("Edit line", "${Languages.layerLabel(p, key)} · ${fmtTime(l.start)} – ${fmtTime(l.end)}")
        Spacer(Modifier.height(14.dp))
        OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().heightIn(min = 110.dp), shape = RoundedCornerShape(14.dp),
            textStyle = TextStyle(fontFamily = fonts.forText(text), fontSize = Type.heading.fontSize, color = t.ink),
            colors = appTextFieldColors(), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
        if (!isSrc) Txt("Editing a translation changes only this language.", Type.small, t.mute, Modifier.padding(top = 8.dp))
        Spacer(Modifier.height(14.dp))
        if (isSrc && others) {
            PrimaryButton("Save and translate again", { vm.editText(p, l.id, key, text); vm.retranslate(vm.project(p.id)!!, l.id); onDismiss() }, enabled = text.isNotBlank())
            Spacer(Modifier.height(8.dp))
            GhostButton("Save, keep translations", { vm.editText(p, l.id, key, text); onDismiss() }, Modifier.fillMaxWidth())
        } else PrimaryButton("Save", { vm.editText(p, l.id, key, text); onDismiss() }, enabled = text.isNotBlank())

        Label("Timing")
        TimingRow("Starts", fmtTime(l.start), { vm.nudge(p, l.id, -100, 0) }, { vm.nudge(p, l.id, 100, 0) })
        Spacer(Modifier.height(8.dp))
        TimingRow("Ends", fmtTime(l.end), { vm.nudge(p, l.id, 0, -100) }, { vm.nudge(p, l.id, 0, 100) })

        Label("Line")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (p.lines.lastOrNull()?.id != l.id) GhostButton("Join with next line", { vm.mergeNext(p, l.id); onDismiss() }, Modifier.weight(1f))
            GhostButton(if (confirmDelete) "Tap again to delete" else "Delete line", {
                if (confirmDelete) { vm.deleteLine(p, l.id); onDismiss() } else confirmDelete = true
            }, Modifier.weight(1f), color = t.danger)
        }
    }
}

@Composable
private fun TimingRow(label: String, value: String, minus: () -> Unit, plus: () -> Unit) {
    val t = LocalTokens.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Txt(label, Type.body, modifier = Modifier.width(70.dp))
        Txt(value, Type.bodyStrong, modifier = Modifier.weight(1f))
        GhostButton("−0.1 s", minus)
        Spacer(Modifier.width(8.dp))
        GhostButton("+0.1 s", plus)
    }
}

@Composable
private fun LanguagesSheet(vm: AppVm, p: Project, onDismiss: () -> Unit) {
    val t = LocalTokens.current
    Sheet(onDismiss) {
        SheetTitle("Caption languages", "Add a language to translate every line. Tap one you have to remove it.")
        Label("In this project")
        ChipFlow { p.layers.forEach { k -> Chip(Languages.layerShort(p, k) + if (k != KEY_SRC) "  ✕" else "", true, { if (k != KEY_SRC) vm.removeLanguage(p, k) }) } }
        Label("Add")
        ChipFlow {
            (listOfNotNull(if (Languages.nonLatin(p.srcLang) && "rom" !in p.layers) "rom" else null) +
                Languages.targets.filter { it !in p.layers && it != p.srcLang }).forEach { k ->
                Chip(if (k == "rom") "In English letters" else Languages.name(k), false, { vm.addLanguage(p, k); onDismiss() })
            }
        }
        Txt("New languages download a small pack the first time, so you need a connection once.", Type.small, t.mute, Modifier.padding(top = 12.dp))
    }
}

// ---------------------------------------------------------------- Style

@Composable
private fun StyleTab(vm: AppVm, p: Project) {
    val t = LocalTokens.current
    val ctx = LocalContext.current
    val st = p.style
    val player = remember(p.videoUri) {
        ExoPlayer.Builder(ctx).build().apply {
            setMediaItem(MediaItem.fromUri(p.videoUri)); repeatMode = Player.REPEAT_MODE_ONE; prepare(); playWhenReady = true
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    var pos by remember { mutableLongStateOf(0L) }
    var playing by remember { mutableStateOf(true) }
    LaunchedEffect(player) { while (true) withFrameMillis { pos = player.currentPosition; playing = player.isPlaying || player.playWhenReady } }
    fun set(f: (com.captionstudio.app.data.Style) -> com.captionstudio.app.data.Style) = vm.update(p.copy(style = f(p.style)))

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.l).padding(bottom = 16.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            val w = minOf(maxWidth * 0.62f, 260.dp)
            CaptionPreview(vm, p, player, pos, Modifier.width(w))
        }
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBtn(if (player.playWhenReady) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (player.playWhenReady) "Pause" else "Play",
                { player.playWhenReady = !player.playWhenReady; playing = player.playWhenReady }, filled = true)
            val dur = p.durationMs.coerceAtLeast(1)
            BeadSlider(pos.toFloat() / dur, { f -> player.seekTo((f * dur).toLong()); pos = (f * dur).toLong() }, bubble = fmtTime(pos),
                desc = "Playback position", modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
            Txt(fmtDur(pos), Type.label, t.mute)
        }

        val clock = rememberSampleClock()
        Label("Look")
        LookPicker(vm.sampler, st, clock) { lk -> set { it.copy(look = lk) } }
        Label("Effect when words appear")
        EntrancePicker(vm.sampler, st, clock) { e -> set { it.copy(entrance = e) } }

        if (st.look.lockup) {
            Label("Full transcript above the video")
            ChipFlow { listOf(false to "Off", true to "On").forEach { (on, l) -> Chip(l, st.topOn == on, { set { it.copy(topOn = on) } }) } }
        }
        if (st.look == Look.TICKER || (st.look.lockup && st.topOn)) {
            Panel(Modifier.fillMaxWidth().padding(top = 14.dp)) {
                Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp)) {
                    Label("Top transcript in")
                    ChipFlow { p.layers.forEach { k -> Chip(Languages.layerShort(p, k), st.topLayer == k, { set { it.copy(topLayer = k) } }) } }
                    Label("Text size")
                    BeadSlider(st.topSize, { v -> set { it.copy(topSize = v) } }, bubble = "${(12.5f + v(st.topSize) * 9f).toInt()}", desc = "Top transcript text size")
                }
            }
        }
        Panel(Modifier.fillMaxWidth().padding(top = 12.dp)) {
            Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp)) {
                Label(if (st.look == Look.PLAIN || st.look == Look.KARAOKE) "Captions in" else "Words on video in")
                ChipFlow { p.layers.forEach { k -> Chip(Languages.layerShort(p, k), st.popLayer == k, { set { it.copy(popLayer = k) } }) } }
                if (st.look == Look.TICKER || st.look == Look.BIG) {
                    Label("Words at a time")
                    ChipFlow { (1..3).forEach { n -> Chip("$n", st.wordsAtOnce == n, { set { it.copy(wordsAtOnce = n) } }) } }
                }
                if (st.look.hasScript) {
                    Label("Script word colour")
                    ChipFlow { listOf(Highlight.SCRIPT to "Red", Highlight.COLOR to "Yellow", Highlight.OFF to "White").forEach { (h, l) -> Chip(l, st.highlight == h, { set { it.copy(highlight = h) } }) } }
                }
                if (st.look.lockup) Txt(if (st.look.hasScript) "Words you tap in the transcript become the script word. The rest are picked for you."
                    else "Words you tap in the transcript become the big word. The rest are picked for you.", Type.small, t.mute, Modifier.padding(top = 10.dp))
                else if (st.look != Look.PLAIN) {
                    Label("Words you tapped")
                    ChipFlow { Highlight.entries.forEach { h -> Chip(h.title, st.highlight == h, { set { it.copy(highlight = h) } }) } }
                }
                Label("Text size")
                BeadSlider(st.popSize, { v -> set { it.copy(popSize = v) } }, bubble = "${(v(st.popSize) * 100).toInt()}%", desc = "Caption text size")
            }
        }
        if (Frame.letterboxed(p.videoW, p.videoH)) {
            Label("Video sits")
            ChipFlow { VideoPos.entries.forEach { vp -> Chip(vp.title, st.videoPos == vp, { set { it.copy(videoPos = vp) } }) } }
        }
    }
}

private fun v(x: Float) = x.coerceIn(0f, 1f)

@Composable
fun CaptionPreview(vm: AppVm, p: Project, player: ExoPlayer, pos: Long, modifier: Modifier) {
    val density = LocalDensity.current
    BoxWithConstraints(modifier.aspectRatio(9f / 16f).clip(RoundedCornerShape(14.dp)).background(Color.Black)) {
        val wPx = constraints.maxWidth.toFloat()
        val hPx = constraints.maxHeight.toFloat()
        val r = Frame.videoRect(wPx, hPx, p.videoW, p.videoH, p.style.videoPos)
        AndroidView(
            factory = { c -> TextureView(c).also { player.setVideoTextureView(it) } },
            modifier = Modifier.offset { IntOffset(r.left.toInt(), r.top.toInt()) }
                .size(with(density) { r.width().toDp() }, with(density) { r.height().toDp() }),
        )
        Canvas(Modifier.fillMaxSize()) {
            drawIntoCanvas { c -> vm.renderer.draw(c.nativeCanvas, size.width, size.height, pos, p, still = !player.isPlaying) }
        }
    }
}

// ---------------------------------------------------------------- Export

@Composable
private fun ExportTab(vm: AppVm, p: Project) {
    val t = LocalTokens.current
    val ctx = LocalContext.current
    val ex = vm.exportState
    var burn by remember { mutableStateOf(true) }
    var srt by remember { mutableStateOf(true) }
    var res by remember { mutableStateOf(1920) }
    ExportPrefs.burn = burn; ExportPrefs.srt = srt; ExportPrefs.res = res
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.l)) {
        Label("Save as", Modifier.padding(top = 0.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CheckPanel("Video with captions", "Captions drawn onto a tall 9:16 video, ready for Shorts and Reels. Saved in Movies/Caption Studio.", burn) { burn = !burn }
            CheckPanel("Subtitle files (.srt)", "One file per language: " + p.layers.joinToString(", ") { Languages.layerShort(p, it) } + ". Saved in Download/Caption Studio.", srt) { srt = !srt }
        }
        if (burn) {
            Label("Quality")
            ChipFlow { listOf(1280 to "720p", 1920 to "1080p").forEach { (h, l) -> Chip(l, res == h, { res = h }) } }
        }
        when {
            ex.running -> Panel(Modifier.fillMaxWidth().padding(top = 18.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Txt("Adding captions… ${(ex.progress * 100).toInt()}%", Type.bodyStrong)
                    ThinProgress(ex.progress, Modifier.padding(top = 12.dp))
                    Txt("Keep the app open until it finishes.", Type.small, t.mute, Modifier.padding(top = 10.dp))
                }
            }
            ex.error != null -> Txt(ex.error, Type.body, t.danger, Modifier.padding(top = 18.dp))
            ex.done != null || ex.srt.isNotEmpty() -> Panel(Modifier.fillMaxWidth().padding(top = 18.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Txt("Saved to your phone", Type.heading)
                    val parts = buildList {
                        if (ex.done != null) add("Movies/Caption Studio/${p.name.substringBeforeLast('.')} - captions.mp4")
                        ex.srt.forEach { add("Download/Caption Studio/$it") }
                    }
                    Txt(parts.joinToString("\n"), Type.small, t.mute, Modifier.padding(top = 6.dp))
                    ex.done?.let { uri ->
                        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GhostButton("Share", {
                                ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, uri)
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share video"))
                            }, Modifier.weight(1f))
                            GhostButton("Play", {
                                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
                            }, Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

private object ExportPrefs { var burn = true; var srt = true; var res = 1920 }

@Composable
private fun ExportButton(vm: AppVm, p: Project) {
    val ex = vm.exportState
    if (ex.running) GhostButton("Stop", { vm.cancelExport() }, Modifier.fillMaxWidth())
    else PrimaryButton(if (ex.done != null || ex.srt.isNotEmpty()) "Export again" else "Export", {
        if (ExportPrefs.burn || ExportPrefs.srt) vm.export(p, ExportPrefs.burn, ExportPrefs.srt, ExportPrefs.res)
        else vm.message = "Pick at least one thing to save."
    })
}

@Composable
private fun CheckPanel(title: String, sub: String, on: Boolean, onClick: () -> Unit) {
    val t = LocalTokens.current
    Panel(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(22.dp).clip(RoundedCornerShape(6.dp)).background(if (on) t.acc else Color.Transparent)
                .border(2.dp, if (on) t.acc else t.line, RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
                if (on) Icon(androidx.compose.material.icons.Icons.Rounded.Check, null, tint = t.accInk, modifier = Modifier.size(14.dp))
            }
            Column(Modifier.padding(start = 12.dp)) {
                Txt(title, Type.bodyStrong.copy(fontSize = Type.button.fontSize))
                Txt(sub, Type.small, t.mute)
            }
        }
    }
}
