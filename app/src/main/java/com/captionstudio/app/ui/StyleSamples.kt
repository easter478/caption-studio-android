package com.captionstudio.app.ui

import android.animation.ValueAnimator
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.captionstudio.app.data.Entrance
import com.captionstudio.app.data.KEY_SRC
import com.captionstudio.app.data.Layer
import com.captionstudio.app.data.Line
import com.captionstudio.app.data.Look
import com.captionstudio.app.data.Project
import com.captionstudio.app.data.Style
import com.captionstudio.app.render.CaptionRenderer

private const val HOLD = 900L

/** A made-up one-line project, spoken at a steady pace, for the moving samples. */
private fun sample(text: String, emph: Set<Int>, style: Style, perWord: Long = 380): Project {
    val words = text.split(' ')
    val end = words.size * perWord
    val ly = Layer(text, words.mapIndexed { i, w -> com.captionstudio.app.data.Word(w, i * perWord, (i + 1) * perWord) }, emph)
    return Project("sample", "", "", end, 9, 16, "en", listOf(KEY_SRC), listOf(Line(0, 0, end + HOLD, mapOf(KEY_SRC to ly))), style, 0, 0)
}

private fun lookSample(look: Look, st: Style): Project {
    val (text, emph) = when (look) {
        Look.MIX -> "this mouse looks futuristic and super light colour" to setOf(7)
        Look.RED_BELOW -> "the cool colour" to setOf(2)
        Look.RED_TOP -> "super light mouse" to setOf(0)
        Look.BESIDE -> "best on the connection" to emptySet()
        Look.ABOVE -> "this is very futuristic" to emptySet()
        Look.BELOW -> "switch to it now" to emptySet()
        else -> "this mouse looks super cool" to setOf(4)
    }
    val size = when (look) { Look.TICKER -> 1.6f; Look.BIG -> 1.1f; Look.KARAOKE -> 2f; Look.PLAIN -> 2.6f; else -> 1.7f }
    return sample(text, emph, Style(look = look, highlight = st.highlight, entrance = st.entrance, topSize = 1.3f, popSize = size))
}

/** One clock for every sample. Stays at 0 when the phone has animations turned off. */
@Composable
fun rememberSampleClock(): LongState {
    val clock = remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        if (!ValueAnimator.areAnimatorsEnabled()) return@LaunchedEffect
        val t0 = withFrameMillis { it }
        while (true) withFrameMillis { clock.longValue = it - t0 + 1 }
    }
    return clock
}

@Composable
private fun SampleScreen(renderer: CaptionRenderer, p: Project, clock: LongState, modifier: Modifier) {
    val t = LocalTokens.current
    Canvas(modifier.clipToBounds().background(t.screen)) {
        val total = p.durationMs + HOLD
        val now = clock.longValue
        val still = now == 0L
        drawIntoCanvas { renderer.draw(it.nativeCanvas, size.width, size.height, if (still) p.durationMs - 1 else now % total, p, still) }
    }
}

@Composable
fun LookPicker(renderer: CaptionRenderer, st: Style, clock: LongState, onPick: (Look) -> Unit) {
    val t = LocalTokens.current
    val step = with(LocalDensity.current) { 166.dp.roundToPx() }
    val scroll = rememberScrollState(initial = (st.look.ordinal * step - step / 2).coerceAtLeast(0))
    Row(Modifier.horizontalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Look.entries.forEach { lk ->
            val p = remember(lk, st.highlight, st.entrance) { lookSample(lk, st) }
            Panel(Modifier.width(156.dp), selected = st.look == lk, onClick = { onPick(lk) }) {
                SampleScreen(renderer, p, clock, Modifier.fillMaxWidth().height(88.dp))
                Column(Modifier.padding(12.dp)) {
                    Txt(lk.title, Type.bodyStrong.copy(fontSize = Type.small.fontSize), maxLines = 1)
                    Txt(lk.sub, Type.small.copy(fontSize = Type.label.fontSize), t.mute, Modifier.padding(top = 4.dp).height(36.dp), maxLines = 2)
                }
            }
        }
    }
}

@Composable
fun EntrancePicker(renderer: CaptionRenderer, st: Style, clock: LongState, onPick: (Entrance) -> Unit) {
    val step = with(LocalDensity.current) { 114.dp.roundToPx() }
    val scroll = rememberScrollState(initial = (st.entrance.ordinal * step - step).coerceAtLeast(0))
    Row(Modifier.horizontalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Entrance.entries.forEach { e ->
            val p = remember(e) { sample("wow", emptySet(), Style(look = Look.ABOVE, entrance = e, popSize = 2.9f), perWord = 900) }
            Panel(Modifier.width(104.dp), selected = st.entrance == e, onClick = { onPick(e) }) {
                SampleScreen(renderer, p, clock, Modifier.fillMaxWidth().height(58.dp))
                Txt(e.title, Type.bodyStrong.copy(fontSize = Type.small.fontSize), modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp), maxLines = 1)
            }
        }
    }
}
