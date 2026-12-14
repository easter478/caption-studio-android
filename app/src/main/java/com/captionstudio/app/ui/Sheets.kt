package com.captionstudio.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.captionstudio.app.AppVm
import com.captionstudio.app.data.Project
import com.captionstudio.app.engine.ModelStore
import com.captionstudio.app.engine.SpeechModel

/** Bottom sheet in the app's own colours (same background as the screens). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val t = LocalTokens.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = t.bg, contentColor = t.ink, scrimColor = androidx.compose.ui.graphics.Color.Black.copy(alpha = .45f),
        dragHandle = { BottomSheetDefaults.DragHandle(color = t.line) },
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Space.l).padding(bottom = 24.dp).navigationBarsPadding(), content = content)
    }
}

@Composable
fun SheetTitle(text: String, sub: String? = null) {
    Txt(text, Type.title)
    if (sub != null) Txt(sub, Type.small, LocalTokens.current.mute, Modifier.padding(top = 4.dp))
}

@Composable
fun appTextFieldColors() = LocalTokens.current.let { t ->
    OutlinedTextFieldDefaults.colors(
        focusedTextColor = t.ink, unfocusedTextColor = t.ink, cursorColor = t.ink,
        focusedBorderColor = t.acc, unfocusedBorderColor = t.line,
        focusedContainerColor = t.tint, unfocusedContainerColor = t.tint,
    )
}

@Composable
fun SettingsSheet(vm: AppVm, onDismiss: () -> Unit) {
    val t = LocalTokens.current
    val ctx = LocalContext.current
    var tick by remember { mutableStateOf(0) }
    Sheet(onDismiss) {
        SheetTitle("Settings")
        Label("Theme")
        ChipFlow {
            listOf("system" to "Same as phone", "light" to "Light", "dark" to "Dark").forEach { (k, l) -> Chip(l, vm.themeMode == k, { vm.setTheme(k) }) }
        }
        Label("Speech model")
        Txt("Runs on this phone, offline. Download once; bigger models are more accurate but slower.", Type.small, t.mute, Modifier.padding(bottom = 10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SpeechModel.entries.forEach { m ->
                @Suppress("UNUSED_EXPRESSION") tick
                val has = ModelStore.has(ctx, m)
                val dl = vm.download?.takeIf { it.model == m }
                Panel(Modifier.fillMaxWidth(), selected = vm.model == m, onClick = { vm.chooseModel(m) }) {
                    Column(Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Txt(m.title + if (vm.model == m) " · in use" else "", Type.bodyStrong)
                                Txt(m.sub + " ${m.sizeMb} MB.", Type.small, t.mute)
                            }
                        }
                        when {
                            dl != null && dl.error == null -> {
                                Spacer(Modifier.height(10.dp)); ThinProgress(dl.progress)
                                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Txt("Downloading… ${(dl.progress * 100).toInt()}%", Type.small, t.mute, Modifier.weight(1f))
                                    GhostButton("Stop", { vm.cancelDownload() })
                                }
                            }
                            has -> Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Txt("Downloaded", Type.small, t.mute, Modifier.weight(1f))
                                GhostButton("Delete", { vm.deleteModel(m); tick++ }, color = t.danger)
                            }
                            else -> Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Txt(dl?.error ?: "Not downloaded", Type.small, if (dl?.error != null) t.danger else t.mute, Modifier.weight(1f))
                                GhostButton("Download", { vm.downloadModel(m) { tick++ } })
                            }
                        }
                    }
                }
            }
        }
        Label("Translation")
        Txt("Translations also run on the phone. Each language downloads a small pack (about 30 MB) the first time.", Type.small, t.mute)
    }
}

@Composable
fun ProjectMenu(vm: AppVm, p: Project, onDismiss: () -> Unit) {
    val t = LocalTokens.current
    var name by remember { mutableStateOf(p.name.substringBeforeLast('.')) }
    var confirm by remember { mutableStateOf(false) }
    Sheet(onDismiss) {
        SheetTitle(p.name.substringBeforeLast('.'))
        Label("Name")
        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(14.dp),
            textStyle = TextStyle(fontFamily = LocalFonts.current.ui, fontSize = Type.body.fontSize), colors = appTextFieldColors(),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
        Spacer(Modifier.height(12.dp))
        PrimaryButton("Save name", { vm.rename(p, name); onDismiss() })
        Spacer(Modifier.height(10.dp))
        if (!confirm) GhostButton("Delete project", { confirm = true }, Modifier.fillMaxWidth(), color = t.danger)
        else {
            Txt("Delete this project? Its transcript and caption settings are removed. Your video stays on the phone.", Type.small, t.mute, Modifier.padding(vertical = 6.dp))
            GhostButton("Delete", { vm.deleteProject(p.id); onDismiss() }, Modifier.fillMaxWidth(), color = t.danger)
        }
    }
}
