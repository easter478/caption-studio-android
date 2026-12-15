package com.captionstudio.app

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import com.captionstudio.app.ui.CaptionTheme
import com.captionstudio.app.ui.DarkTokens
import com.captionstudio.app.ui.EditorScreen
import com.captionstudio.app.ui.HomeScreen
import com.captionstudio.app.ui.LightTokens
import com.captionstudio.app.ui.LocalTokens
import com.captionstudio.app.ui.NewScreen
import com.captionstudio.app.ui.Toast
import com.captionstudio.app.ui.WorkingScreen
import java.io.File

class MainActivity : ComponentActivity() {
    private val vm: AppVm by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyBars()
        handleIntent(savedInstanceState == null)
        setContent {
            CaptionTheme(vm.themeMode) {
                val t = LocalTokens.current
                LaunchedEffect(t.dark) { applyBars(t.dark) }
                BackHandler(enabled = vm.screen !is Screen.Home) { vm.back() }
                Box(Modifier.fillMaxSize().background(t.bg)) {
                    AnimatedContent(vm.screen, transitionSpec = { fadeIn() togetherWith fadeOut() },
                        contentKey = { it::class }, label = "screen") { s ->
                        when (s) {
                            is Screen.Home -> HomeScreen(vm)
                            is Screen.New -> NewScreen(vm, s)
                            is Screen.Working -> WorkingScreen(vm)
                            is Screen.Editor -> EditorScreen(vm, s)
                        }
                    }
                    Toast(vm)
                }
            }
        }
    }

    private fun applyBars(dark: Boolean? = null) {
        val d = dark ?: when (vm.themeMode) { "dark" -> true; "light" -> false; else -> (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES }
        val bg = (if (d) DarkTokens else LightTokens).bg.toArgb()
        val style = if (d) SystemBarStyle.dark(bg) else SystemBarStyle.light(bg, bg)
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }

    /** Test hooks (adb): --es demoVideo <file in the app's external files dir>, --es demoTab 0|1|2, --es demoProject <id>,
     *  with demoProject also --es demoLook <Look> and --es demoEffect <Entrance>. */
    private fun handleIntent(first: Boolean) {
        if (!first) return
        val i = intent ?: return
        if (i.action == android.content.Intent.ACTION_SEND) {
            @Suppress("DEPRECATION")
            (i.getParcelableExtra<Uri>(android.content.Intent.EXTRA_STREAM))?.let { vm.openVideo(it) }
        }
        i.getStringExtra("demoVideo")?.let { name ->
            val f = File(getExternalFilesDir(null), name)
            if (f.exists()) vm.openVideo(Uri.fromFile(f))
        }
        i.getStringExtra("demoProject")?.let { id ->
            val p = if (id == "latest") vm.projects.firstOrNull() else vm.project(id)
            if (p != null) vm.update(p.copy(style = p.style.copy(
                look = com.captionstudio.app.data.Look.entries.firstOrNull { it.name == i.getStringExtra("demoLook") } ?: p.style.look,
                entrance = com.captionstudio.app.data.Entrance.entries.firstOrNull { it.name == i.getStringExtra("demoEffect") } ?: p.style.entrance)))
            if (p != null) vm.screen = Screen.Editor(p.id, i.getStringExtra("demoTab")?.toIntOrNull() ?: 0)
        }
        i.getStringExtra("demoTheme")?.let { vm.setTheme(it) }
    }
}
