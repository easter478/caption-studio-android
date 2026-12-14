package com.captionstudio.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.captionstudio.app.AppVm
import com.captionstudio.app.Screen
import com.captionstudio.app.data.Languages
import com.captionstudio.app.data.Project
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun fmtDur(ms: Long): String { val s = ms / 1000; return "%d:%02d".format(s / 60, s % 60) }

@Composable
fun HomeScreen(vm: AppVm) {
    val t = LocalTokens.current
    var settings by remember { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<Project?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) vm.openVideo(uri) }
    Column(Modifier.fillMaxSize()) {
        TopBar("Caption Studio", null) {
            IconBtn(if (t.dark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode, "Switch light or dark", {
                vm.setTheme(if (t.dark) "light" else "dark")
            })
            IconBtn(Icons.Rounded.Settings, "Settings", { settings = true })
        }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = Space.l), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 32.dp)) {
            item {
                Txt("Turn what people say in a video into captions, in the language your viewers read.", Type.body, t.mute,
                    Modifier.padding(top = 4.dp, bottom = 18.dp, end = 40.dp))
                Panel(Modifier.fillMaxWidth(), onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }) {
                    Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(t.acc), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Add, null, tint = t.accInk, modifier = Modifier.size(28.dp))
                        }
                        Column(Modifier.padding(start = 14.dp)) {
                            Txt("New video", Type.heading)
                            Txt("Pick a clip from your phone", Type.small, t.mute)
                        }
                    }
                }
                if (vm.projects.isNotEmpty()) Label("Recent", Modifier.padding(top = 10.dp))
                else Txt("Your captioned videos will show up here.", Type.small, t.mute, Modifier.padding(top = 24.dp))
            }
            items(vm.projects, key = { it.id }) { p ->
                ProjectRow(vm, p, onOpen = { vm.screen = Screen.Editor(p.id) }, onMenu = { menuFor = p })
                Spacer(Modifier.height(10.dp))
            }
        }
    }
    if (settings) SettingsSheet(vm) { settings = false }
    menuFor?.let { p -> ProjectMenu(vm, p) { menuFor = null } }
}

@Composable
private fun ProjectRow(vm: AppVm, p: Project, onOpen: () -> Unit, onMenu: () -> Unit) {
    val t = LocalTokens.current
    val thumb by produceState<android.graphics.Bitmap?>(null, p.id) { value = withContext(Dispatchers.IO) { vm.store.thumb(p.id) } }
    val shape = RoundedCornerShape(Radius.card)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(t.tint)
            .then(Modifier.combinedClickable(role = Role.Button, onClick = onOpen, onLongClick = onMenu, onLongClickLabel = "More actions"))
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(50.dp).height(88.dp).clip(RoundedCornerShape(8.dp)).background(Color.Black), contentAlignment = Alignment.Center) {
            thumb?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth) }
        }
        Column(Modifier.padding(start = 14.dp).weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Txt(p.name.substringBeforeLast('.'), Type.bodyStrong, maxLines = 1)
            Txt(Languages.name(p.srcLang) + " → " + p.layers.drop(1).joinToString(", ") { Languages.layerShort(p, it) }.ifEmpty { "as spoken" }, Type.small, t.mute, maxLines = 2)
            Txt(fmtDur(p.durationMs) + " · " + SimpleDateFormat("d MMM", Locale.ENGLISH).format(Date(p.updated)), Type.label.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), t.mute)
        }
    }
}

@Composable
fun Toast(vm: AppVm) {
    val t = LocalTokens.current
    val msg = vm.message
    LaunchedEffect(msg) { if (msg != null) { delay(4500); vm.message = null } }
    Box(Modifier.fillMaxSize().navigationBarsPadding().padding(16.dp), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(msg != null, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.clip(RoundedCornerShape(14.dp)).background(t.ink).padding(horizontal = 16.dp, vertical = 12.dp)) {
                Txt(msg ?: "", Type.small, t.bg)
            }
        }
    }
}
