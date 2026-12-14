package com.captionstudio.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.captionstudio.app.AppVm
import com.captionstudio.app.Screen
import com.captionstudio.app.data.Languages
import com.captionstudio.app.engine.ModelStore
import com.captionstudio.app.engine.SpeechModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun NewScreen(vm: AppVm, s: Screen.New) {
    val t = LocalTokens.current
    val ctx = LocalContext.current
    var speak by remember { mutableStateOf("auto") }
    var romanize by remember { mutableStateOf(true) }
    var targets by remember { mutableStateOf(listOf("en")) }
    var more by remember { mutableStateOf(false) }
    var models by remember { mutableStateOf(false) }
    val thumb by produceState<android.graphics.Bitmap?>(null, s.uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val r = android.media.MediaMetadataRetriever(); r.setDataSource(ctx, s.uri)
                r.getScaledFrameAtTime(1_000_000, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 240, 240).also { r.release() }
            }.getOrNull()
        }
    }
    Column(Modifier.fillMaxSize()) {
        TopBar("New video", { vm.back() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Space.l)) {
            Panel(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(54.dp).height(96.dp).clip(RoundedCornerShape(8.dp)).background(Color.Black), contentAlignment = Alignment.Center) {
                        thumb?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                    }
                    Column(Modifier.padding(start = 14.dp)) {
                        Txt(s.info.name, Type.bodyStrong, maxLines = 2)
                        Txt("${fmtDur(s.info.durationMs)} · ${s.info.width} × ${s.info.height}", Type.small, t.mute)
                    }
                }
            }
            Label("They speak")
            ChipFlow { listOf("auto", "hi", "en", "ta", "te", "ml", "kn").forEach { k -> Chip(Languages.name(k), speak == k, { speak = k }) } }
            Txt("Mixed Hindi and English is fine. Words are written the way they're said.", Type.small, t.mute, Modifier.padding(top = 10.dp))

            Label("Make captions in")
            ChipFlow {
                Chip("As spoken", true, {})
                Chip("Also in English letters", romanize, { romanize = !romanize })
                (listOf("en", "hi", "ta") + targets.filter { it !in listOf("en", "hi", "ta") }).forEach { k ->
                    Chip(Languages.name(k), k in targets, { targets = if (k in targets) targets - k else targets + k })
                }
                Chip("More languages", false, { more = true })
            }
            Txt("\"Also in English letters\" writes Hindi or Tamil speech in Hinglish/Tanglish style.", Type.small, t.mute, Modifier.padding(top = 10.dp))

            Label("Speech model")
            Panel(Modifier.fillMaxWidth(), onClick = { models = true }) {
                Column(Modifier.padding(14.dp)) {
                    Txt(vm.model.title + " · on this phone", Type.bodyStrong)
                    Txt(if (ModelStore.has(ctx, vm.model)) vm.model.sub + " Ready." else vm.model.sub + " Downloads ${vm.model.sizeMb} MB first.", Type.small, t.mute)
                }
            }
            vm.download?.let { d ->
                Spacer(Modifier.height(12.dp))
                Txt(if (d.error != null) d.error else "Downloading the ${d.model.title} model… ${(d.progress * 100).toInt()}%", Type.small, if (d.error != null) t.danger else t.mute)
                if (d.error == null) ThinProgress(d.progress, Modifier.padding(top = 8.dp))
            }
            Spacer(Modifier.height(20.dp))
        }
        Column(Modifier.navigationBarsPadding().padding(Space.l)) {
            val downloading = vm.download?.let { it.error == null } == true
            PrimaryButton(if (downloading) "Downloading model…" else "Transcribe", {
                vm.transcribe(s.uri, s.info, speak, romanize, targets)
            }, enabled = !downloading)
        }
    }
    if (more) Sheet({ more = false }) {
        SheetTitle("Caption languages", "Pick as many as you like. You can add more later.")
        Spacer(Modifier.height(14.dp))
        ChipFlow { Languages.targets.forEach { k -> Chip(Languages.name(k), k in targets, { targets = if (k in targets) targets - k else targets + k }) } }
        Spacer(Modifier.height(16.dp))
        PrimaryButton("Done", { more = false })
    }
    if (models) Sheet({ models = false }) {
        SheetTitle("Speech model", "Runs on this phone, offline.")
        Spacer(Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SpeechModel.entries.forEach { m ->
                Panel(Modifier.fillMaxWidth(), selected = vm.model == m, onClick = { vm.chooseModel(m); models = false }) {
                    Column(Modifier.padding(14.dp)) {
                        Txt(m.title, Type.bodyStrong)
                        Txt(m.sub + " ${m.sizeMb} MB" + if (ModelStore.has(ctx, m)) ", downloaded." else ".", Type.small, t.mute)
                    }
                }
            }
        }
    }
}

@Composable
fun WorkingScreen(vm: AppVm) {
    val t = LocalTokens.current
    val j = vm.job
    val overall = (j.audio * 0.1f + j.speech * 0.7f + j.translate * 0.2f).coerceIn(0f, 1f)
    Column(Modifier.fillMaxSize()) {
        TopBar("Transcribing", { vm.cancelWork() })
        Column(Modifier.weight(1f).padding(horizontal = Space.l)) {
            Panel(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp)) {
                    Txt(vm.jobName, Type.heading, maxLines = 2)
                    ThinProgress(overall, Modifier.padding(top = 16.dp, bottom = 6.dp))
                    Txt("${(overall * 100).toInt()}%", Type.label, t.mute)
                    Spacer(Modifier.height(18.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        StepRow("Pulling out the sound", "", j.step, 0)
                        StepRow("Writing down what's said", if (j.step == 1) "${(j.speech * 100).toInt()}%" else "", j.step, 1)
                        StepRow("Translating", if (j.step == 2) "${(j.translate * 100).toInt()}% · language packs download the first time" else "", j.step, 2)
                    }
                }
            }
            j.error?.let {
                Txt(it, Type.body, t.danger, Modifier.padding(top = 16.dp))
            } ?: Txt("Keep the app open while it works. Longer videos take longer.", Type.small, t.mute, Modifier.padding(16.dp))
        }
        Column(Modifier.navigationBarsPadding().padding(Space.l)) {
            GhostButton(if (j.error != null) "Back" else "Cancel", { vm.cancelWork() }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun StepRow(label: String, sub: String, step: Int, me: Int) {
    val t = LocalTokens.current
    val done = step > me
    val now = step == me
    Row(verticalAlignment = Alignment.Top) {
        Box(Modifier.size(22.dp).clip(CircleShape).background(if (done) t.acc else Color.Transparent).border(2.dp, if (done || now) t.acc else t.line, CircleShape),
            contentAlignment = Alignment.Center) { if (done) Icon(Icons.Rounded.Check, null, tint = t.accInk, modifier = Modifier.size(14.dp)) }
        Column(Modifier.padding(start = 12.dp)) {
            Txt(label, Type.bodyStrong.copy(fontSize = Type.button.fontSize), if (done || now) t.ink else t.mute)
            if (sub.isNotEmpty()) Txt(sub, Type.small, t.mute)
        }
    }
}
