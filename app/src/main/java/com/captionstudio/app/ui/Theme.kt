package com.captionstudio.app.ui

import android.content.res.AssetManager
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Tokens from THEME.md ("editing bay": neutral chrome, one subtitle-yellow accent). */
@Immutable
data class Tokens(
    val dark: Boolean,
    val bg: Color,
    val ink: Color,
    val mute: Color,
    val tint: Color,
    val line: Color,
    val acc: Color,
    val accInk: Color,
    val link: Color,
    val halo: Color,
    val danger: Color,
    /** Stand-in for video behind caption samples: always dark enough for white captions. */
    val screen: Color,
)

val LightTokens = Tokens(
    dark = false, bg = Color(0xFFF1F2F4), ink = Color(0xFF16181D), mute = Color(0xFF565B66),
    tint = Color(0x0B16181D), line = Color(0x1F16181D), acc = Color(0xFFF2B705), accInk = Color(0xFF1A1400),
    link = Color(0xFF3346D3), halo = Color(0x47F2B705), danger = Color(0xFFC62828), screen = Color(0xFF4A5160),
)
val DarkTokens = Tokens(
    dark = true, bg = Color(0xFF0F1115), ink = Color(0xFFECEEF2), mute = Color(0xFFA3A9B5),
    tint = Color(0x0EFFFFFF), line = Color(0x1FFFFFFF), acc = Color(0xFFF7C325), accInk = Color(0xFF1A1400),
    link = Color(0xFF9AA6FF), halo = Color(0x40F7C325), danger = Color(0xFFFF8A80), screen = Color(0xFF1C2029),
)

val LocalTokens = staticCompositionLocalOf { LightTokens }

object Space { val xs = 4.dp; val s = 8.dp; val m = 12.dp; val l = 16.dp; val xl = 24.dp }
object Radius { val chip = 18.dp; val card = 18.dp; val btn = 16.dp; val sm = 10.dp }

class AppFonts(am: AssetManager) {
    @OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
    private fun archivo(am: AssetManager, w: Int) = Font("fonts/Archivo.ttf", am, FontWeight(w),
        variationSettings = FontVariation.Settings(FontVariation.weight(w)))
    val ui = FontFamily(archivo(am, 400), archivo(am, 600), archivo(am, 700), archivo(am, 800))
    val deva = FontFamily(Font("fonts/Hind-Regular.ttf", am, FontWeight.Normal), Font("fonts/Hind-SemiBold.ttf", am, FontWeight.SemiBold), Font("fonts/Hind-Bold.ttf", am, FontWeight.Bold))
    val tamil = FontFamily(Font("fonts/HindMadurai-Regular.ttf", am, FontWeight.Normal), Font("fonts/HindMadurai-Bold.ttf", am, FontWeight.Bold))

    fun forText(s: String): FontFamily = when {
        s.any { it in 'ऀ'..'ॿ' } -> deva
        s.any { it in '஀'..'௿' } -> tamil
        else -> ui
    }
}

val LocalFonts = staticCompositionLocalOf<AppFonts> { error("fonts") }

object Type {
    val title = TextStyle(fontSize = 21.sp, fontWeight = FontWeight(800), letterSpacing = (-0.2).sp)
    val heading = TextStyle(fontSize = 17.sp, fontWeight = FontWeight(800))
    val body = TextStyle(fontSize = 16.sp, fontWeight = FontWeight(400), lineHeight = 23.sp)
    val bodyStrong = TextStyle(fontSize = 16.sp, fontWeight = FontWeight(700))
    val small = TextStyle(fontSize = 14.sp, fontWeight = FontWeight(400), lineHeight = 20.sp)
    val label = TextStyle(fontSize = 13.sp, fontWeight = FontWeight(600))
    val button = TextStyle(fontSize = 15.sp, fontWeight = FontWeight(800))
    val chip = TextStyle(fontSize = 13.sp, fontWeight = FontWeight(600))
}

@Composable
fun CaptionTheme(mode: String, content: @Composable () -> Unit) {
    val dark = when (mode) { "light" -> false; "dark" -> true; else -> isSystemInDarkTheme() }
    val t = if (dark) DarkTokens else LightTokens
    val ctx = LocalContext.current
    val fonts = remember { AppFonts(ctx.assets) }
    val scheme = if (dark) darkColorScheme(primary = t.acc, onPrimary = t.accInk, background = t.bg, surface = t.bg, onSurface = t.ink, onBackground = t.ink)
    else lightColorScheme(primary = t.acc, onPrimary = t.accInk, background = t.bg, surface = t.bg, onSurface = t.ink, onBackground = t.ink)
    CompositionLocalProvider(LocalTokens provides t, LocalFonts provides fonts) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
