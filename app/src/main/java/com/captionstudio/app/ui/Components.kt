package com.captionstudio.app.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
fun Txt(text: String, style: TextStyle = Type.body, color: Color = LocalTokens.current.ink, modifier: Modifier = Modifier,
        maxLines: Int = Int.MAX_VALUE, family: FontFamily? = null) {
    Text(text, modifier, color = color, style = style.copy(fontFamily = family ?: LocalFonts.current.ui), maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

@Composable
fun Label(text: String, modifier: Modifier = Modifier) =
    Txt(text, Type.label, LocalTokens.current.mute, modifier.padding(top = 18.dp, bottom = 8.dp))

/** Tinted surface with a hairline: blends into the background in both themes. */
@Composable
fun Panel(modifier: Modifier = Modifier, selected: Boolean = false, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val t = LocalTokens.current
    val shape = RoundedCornerShape(Radius.card)
    Column(
        modifier.clip(shape).background(t.tint)
            .border(if (selected) 2.dp else 1.dp, if (selected) t.acc else t.line, shape)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier),
        content = content,
    )
}

@Composable
fun Chip(text: String, on: Boolean, onClick: () -> Unit, family: FontFamily? = null) {
    val t = LocalTokens.current
    val shape = RoundedCornerShape(Radius.chip)
    Box(
        Modifier.heightIn(min = 40.dp).clip(shape)
            .background(if (on) t.ink else t.tint)
            .border(1.dp, if (on) t.ink else t.line, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) { Txt(text, Type.chip, if (on) t.bg else t.ink, maxLines = 1, family = family) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChipFlow(content: @Composable () -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val t = LocalTokens.current
    Box(
        modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(Radius.btn))
            .background(if (enabled) t.acc else t.line)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Txt(text, Type.button, if (enabled) t.accInk else t.mute) }
}

@Composable
fun GhostButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color? = null) {
    val t = LocalTokens.current
    val shape = RoundedCornerShape(Radius.btn)
    Box(
        modifier.heightIn(min = 48.dp).clip(shape).background(t.tint).border(1.dp, t.line, shape)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) { Txt(text, Type.bodyStrong.copy(fontSize = Type.button.fontSize), color ?: t.ink, maxLines = 1) }
}

@Composable
fun IconBtn(icon: ImageVector, desc: String, onClick: () -> Unit, modifier: Modifier = Modifier, tint: Color? = null, filled: Boolean = false) {
    val t = LocalTokens.current
    Box(
        modifier.size(44.dp).clip(CircleShape)
            .then(if (filled) Modifier.background(t.tint).border(1.dp, t.line, CircleShape) else Modifier)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = desc },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = tint ?: t.ink, modifier = Modifier.size(22.dp)) }
}

@Composable
fun TopBar(title: String, onBack: (() -> Unit)?, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().height(60.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) IconBtn(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack)
        Txt(title, Type.title, modifier = Modifier.weight(1f).padding(start = if (onBack == null) 10.dp else 2.dp), maxLines = 1)
        actions()
    }
}

@Composable
fun ThinProgress(value: Float, modifier: Modifier = Modifier) {
    val t = LocalTokens.current
    Box(modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(t.line)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(value.coerceIn(0f, 1f)).background(t.acc))
    }
}

/** Modern slider: thin track, round bead with a halo, value bubble while dragging (never the stock M3 slider). */
@Composable
fun BeadSlider(value: Float, onChange: (Float) -> Unit, range: ClosedFloatingPointRange<Float> = 0f..1f, bubble: String? = null,
               desc: String = "", modifier: Modifier = Modifier, onDone: (() -> Unit)? = null) {
    val t = LocalTokens.current
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    var dragging by remember { mutableStateOf(false) }
    val span = (range.endInclusive - range.start).takeIf { it > 0f } ?: 1f
    val frac = ((value - range.start) / span).coerceIn(0f, 1f)
    val halo by animateDpAsState(if (dragging) 9.dp else 4.dp, tween(120), label = "halo")
    val pop by animateFloatAsState(if (dragging) 1f else 0f, tween(120), label = "bubble")
    BoxWithConstraints(
        modifier.fillMaxWidth().height(44.dp).semantics {
            contentDescription = desc
            progressBarRangeInfo = ProgressBarRangeInfo(value, range, 0)
            setProgress { v -> change(v.coerceIn(range.start, range.endInclusive)); done?.invoke(); true }
        }
    ) {
        val w = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val thumb = 18.dp
        fun at(x: Float) = range.start + (x / w).coerceIn(0f, 1f) * span
        Box(Modifier.matchParentSize()
            .pointerInput(range) { detectTapGestures(onPress = { o -> dragging = true; change(at(o.x)); if (tryAwaitRelease()) { dragging = false; done?.invoke() } else dragging = false }) }
            .pointerInput(range) {
                detectHorizontalDragGestures(
                    onDragStart = { o -> dragging = true; change(at(o.x)) },
                    onDragEnd = { dragging = false; done?.invoke() }, onDragCancel = { dragging = false; done?.invoke() },
                ) { ch, _ -> ch.consume(); change(at(ch.position.x)) }
            })
        Box(Modifier.align(Alignment.CenterStart).fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(t.line)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(frac).clip(RoundedCornerShape(2.dp)).background(t.acc))
        }
        val x = maxWidth * frac - thumb / 2
        Box(Modifier.align(Alignment.CenterStart).offset(x = x - halo).size(thumb + halo * 2).clip(CircleShape).background(t.halo))
        Box(Modifier.align(Alignment.CenterStart).offset(x = x).size(thumb).shadow(3.dp, CircleShape).clip(CircleShape).background(Color.White))
        if (bubble != null && pop > 0f) {
            Box(Modifier.align(Alignment.CenterStart).offset(x = x + thumb / 2, y = (-28).dp).graphicsLayer {
                alpha = pop; scaleX = .7f + .3f * pop; scaleY = .7f + .3f * pop; translationX = -size.width / 2; transformOrigin = TransformOrigin(.5f, 1f)
            }.clip(RoundedCornerShape(Radius.sm)).background(t.acc).padding(horizontal = 9.dp, vertical = 4.dp)) {
                Txt(bubble, Type.label, t.accInk, maxLines = 1)
            }
        }
    }
}
