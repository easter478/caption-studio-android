package com.captionstudio.app.render

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.ForegroundColorSpan
import com.captionstudio.app.data.Highlight
import com.captionstudio.app.data.Layer
import com.captionstudio.app.data.Line
import com.captionstudio.app.data.Look
import com.captionstudio.app.data.Project
import com.captionstudio.app.data.VideoPos
import kotlin.math.max
import kotlin.math.min

/** Caption fonts, loaded once from assets (variable Archivo needs Typeface.Builder). */
class CaptionFonts(ctx: Context) {
    private val am = ctx.assets
    private fun v(path: String, wght: Int) = Typeface.Builder(am, path).setFontVariationSettings("'wght' $wght").build()
    private fun a(path: String) = Typeface.createFromAsset(am, path)
    val latin: Typeface = v("fonts/Archivo.ttf", 500)
    val latinBold: Typeface = v("fonts/Archivo.ttf", 800)
    val deva: Typeface = a("fonts/Hind-Regular.ttf")
    val devaBold: Typeface = a("fonts/Hind-Bold.ttf")
    val tamil: Typeface = a("fonts/HindMadurai-Regular.ttf")
    val tamilBold: Typeface = a("fonts/HindMadurai-Bold.ttf")
    val script: Typeface = a("fonts/Kalam-Bold.ttf")

    fun forText(text: String, bold: Boolean): Typeface = when {
        text.any { it in 'ऀ'..'ॿ' } -> if (bold) devaBold else deva
        text.any { it in '஀'..'௿' } -> if (bold) tamilBold else tamil
        text.any { it.code > 0x2FF && !it.isWhitespace() && it !in ' '..'⃏' } -> if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        else -> if (bold) latinBold else latin
    }

    /** Kalam only covers Latin and Devanagari. */
    fun scriptCovers(text: String) = text.all { it.code < 0x250 || it in 'ऀ'..'ॿ' || it in ' '..'⃏' }
}

object Frame {
    /** Where the video sits inside the tall caption frame. */
    fun videoRect(w: Float, h: Float, vw: Int, vh: Int, pos: VideoPos): RectF {
        val a = vw.toFloat() / max(1, vh)
        if (a < 0.8f) { // tall video: fit the frame
            val fh = w / a
            return if (fh <= h) RectF(0f, (h - fh) / 2, w, (h + fh) / 2) else { val fw = h * a; RectF((w - fw) / 2, 0f, (w + fw) / 2, h) }
        }
        val rh = w / a
        val top = when (pos) {
            VideoPos.MIDDLE -> (h - rh) / 2
            VideoPos.LOWER -> min(h - rh, h * 0.62f - rh / 2)
        }
        return RectF(0f, top, w, top + rh)
    }

    fun letterboxed(vw: Int, vh: Int) = vw.toFloat() / max(1, vh) >= 0.8f
}

class CaptionRenderer(private val fonts: CaptionFonts) {
    private val tp = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x9E000000.toInt() }
    private var still = false

    companion object {
        const val WHITE = 0xFFFFFFFF.toInt()
        const val RED = 0xFFFF5A4E.toInt()
        const val YELLOW = 0xFFFFD23F.toInt()
        private const val POP_MS = 160f
        private const val HOLD_MS = 350L
    }

    private fun activeLine(p: Project, t: Long): Line? =
        p.lines.lastOrNull { t >= it.start && t <= it.end + HOLD_MS }

    private fun layer(l: Line, key: String, p: Project): Layer? = l.layers[key] ?: l.layers[p.layers.first()]

    private fun spokenIndex(ly: Layer, t: Long): Int = ly.words.indexOfLast { it.start <= t }

    /** Changes whenever the drawing would change (lets export reuse the last picture). */
    fun key(p: Project, t: Long): String {
        val l = activeLine(p, t) ?: return "-"
        val s = p.style
        val top = layer(l, s.topLayer, p)?.let { spokenIndex(it, t) } ?: -1
        val pop = layer(l, s.popLayer, p)
        val pi = pop?.let { spokenIndex(it, t) } ?: -1
        val anim = if (pop != null && pi >= 0) ((t - pop.words[pi].start) / POP_MS * 12).toInt().coerceIn(0, 12) else 0
        return "${l.id}|$top|$pi|$anim"
    }

    fun draw(c: Canvas, w: Float, h: Float, t: Long, p: Project, still: Boolean = false) {
        this.still = still
        val video = Frame.videoRect(w, h, p.videoW, p.videoH, p.style.videoPos)
        val l = activeLine(p, t) ?: return
        val u = w / 360f
        val s = p.style
        when (s.look) {
            Look.TICKER -> { drawTicker(c, w, h, u, t, l, p, video); drawPop(c, w, h, u, t, l, p, video, big = false) }
            Look.BIG -> drawPop(c, w, h, u, t, l, p, video, big = true)
            Look.KARAOKE -> drawKaraoke(c, w, h, u, t, l, p, video)
            Look.PLAIN -> drawPlain(c, w, h, u, l, p, video)
        }
    }

    private fun shadow(u: Float) = tp.setShadowLayer(3f * u, 0f, 1f * u, 0xD0000000.toInt())

    private fun layout(text: CharSequence, width: Int, align: Layout.Alignment, spacing: Float = 1.2f) =
        StaticLayout.Builder.obtain(text, 0, text.length, tp, width).setAlignment(align).setLineSpacing(0f, spacing).setIncludePad(false).build()

    private fun drawTicker(c: Canvas, w: Float, h: Float, u: Float, t: Long, l: Line, p: Project, video: RectF) {
        val ly = layer(l, p.style.topLayer, p) ?: return
        val i = spokenIndex(ly, t)
        if (i < 0) return
        val text = ly.words.take(i + 1).joinToString(" ") { it.text }
        tp.reset(); tp.isAntiAlias = true
        tp.color = WHITE
        tp.typeface = fonts.forText(text, bold = false)
        tp.textSize = (12.5f + p.style.topSize * 9f) * u
        shadow(u)
        val margin = 18f * u
        val lay = layout(text, (w - 2 * margin).toInt(), Layout.Alignment.ALIGN_NORMAL, 1.35f)
        val top = h * 0.07f
        val bottom = if (Frame.letterboxed(p.videoW, p.videoH)) video.top - 10f * u else h * 0.4f
        val room = bottom - top
        c.save()
        c.clipRect(0f, top, w, max(top, bottom))
        val shift = if (lay.height > room) lay.height - room else 0f
        c.translate(margin, top - shift)
        lay.draw(c)
        c.restore()
    }

    private fun drawPop(c: Canvas, w: Float, h: Float, u: Float, t: Long, l: Line, p: Project, video: RectF, big: Boolean) {
        val s = p.style
        val ly = layer(l, s.popLayer, p) ?: return
        val idx = spokenIndex(ly, t)
        if (idx < 0) return
        val n = s.wordsAtOnce.coerceIn(1, 3)
        val g0 = idx / n * n
        val base = if (big) (22f + s.popSize * 22f) * u else (14f + s.popSize * 14f) * u
        data class Piece(val text: String, val face: Typeface, val size: Float, val color: Int, val scale: Float)
        val pieces = (g0..idx).map { i ->
            val wd = ly.words[i]
            val txt = wd.text.trimEnd(',', '।', ';')
            val em = i in ly.emph && s.highlight != Highlight.OFF
            val script = em && s.highlight == Highlight.SCRIPT && fonts.scriptCovers(txt)
            val pr = if (still) 1f else ((t - wd.start) / POP_MS).coerceIn(0f, 1f)
            val ease = 1f - (1f - pr) * (1f - pr)
            Piece(
                txt,
                if (script) fonts.script else fonts.forText(txt, bold = true),
                when { script -> base * 1.7f; em -> base * 1.25f; else -> base },
                when { !em -> WHITE; s.highlight == Highlight.SCRIPT -> RED; else -> YELLOW },
                0.55f + 0.45f * ease,
            )
        }
        tp.reset(); tp.isAntiAlias = true
        shadow(u)
        val gap = base * 0.32f
        val widths = pieces.map { pc -> tp.typeface = pc.face; tp.textSize = pc.size; tp.measureText(pc.text) }
        val total = widths.sum() + gap * (pieces.size - 1)
        val maxW = w - 24f * u
        val fit = if (total > maxW) maxW / total else 1f
        val baseline = when {
            big -> video.centerY() + base * 0.35f
            Frame.letterboxed(p.videoW, p.videoH) -> video.bottom - video.height() * 0.13f
            else -> h * 0.74f
        }
        var x = w / 2 - total * fit / 2
        pieces.forEachIndexed { i, pc ->
            tp.typeface = pc.face; tp.textSize = pc.size * fit; tp.color = pc.color
            val ww = widths[i] * fit
            c.save()
            c.scale(pc.scale, pc.scale, x + ww / 2, baseline - pc.size * fit * 0.3f)
            // Dark outline first, so red/yellow words stay readable on bright or matching video.
            tp.style = Paint.Style.STROKE; tp.strokeJoin = Paint.Join.ROUND
            tp.strokeWidth = pc.size * fit * 0.09f; tp.color = 0xE6000000.toInt()
            c.drawText(pc.text, x, baseline, tp)
            tp.style = Paint.Style.FILL; tp.color = pc.color
            c.drawText(pc.text, x, baseline, tp)
            c.restore()
            x += ww + gap * fit
        }
    }

    private fun drawKaraoke(c: Canvas, w: Float, h: Float, u: Float, t: Long, l: Line, p: Project, video: RectF) {
        val ly = layer(l, p.style.popLayer, p) ?: return
        val idx = spokenIndex(ly, t)
        val sb = SpannableStringBuilder()
        ly.words.forEachIndexed { i, wd ->
            if (i > 0) sb.append(' ')
            val st = sb.length
            sb.append(wd.text)
            val col = when { i > idx -> WHITE; i in ly.emph && p.style.highlight == Highlight.SCRIPT -> RED; else -> YELLOW }
            sb.setSpan(ForegroundColorSpan(col), st, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        tp.reset(); tp.isAntiAlias = true; tp.color = WHITE
        tp.typeface = fonts.forText(ly.text, bold = true)
        tp.textSize = (14f + p.style.popSize * 10f) * u
        shadow(u)
        val margin = 20f * u
        val lay = layout(sb, (w - 2 * margin).toInt(), Layout.Alignment.ALIGN_CENTER, 1.25f)
        val below = h - video.bottom
        val top = if (Frame.letterboxed(p.videoW, p.videoH) && below > lay.height + 30f * u) video.bottom + 16f * u else h * 0.80f - lay.height
        c.save(); c.translate(margin, top); lay.draw(c); c.restore()
    }

    private fun drawPlain(c: Canvas, w: Float, h: Float, u: Float, l: Line, p: Project, video: RectF) {
        val ly = layer(l, p.style.popLayer, p) ?: return
        tp.reset(); tp.isAntiAlias = true; tp.color = WHITE
        tp.typeface = fonts.forText(ly.text, bold = false)
        tp.textSize = (13f + p.style.popSize * 7f) * u
        val margin = 24f * u
        val lay = layout(ly.text, (w - 2 * margin).toInt(), Layout.Alignment.ALIGN_CENTER, 1.2f)
        val below = h - video.bottom
        val top = if (Frame.letterboxed(p.videoW, p.videoH) && below > lay.height + 30f * u) video.bottom + 16f * u else h * 0.84f - lay.height
        c.save(); c.translate(margin, top)
        val padX = 6f * u; val padY = 2.5f * u
        for (i in 0 until lay.lineCount) {
            val r = RectF(lay.getLineLeft(i) - padX, lay.getLineTop(i) - padY, lay.getLineRight(i) + padX, lay.getLineBottom(i) + padY)
            c.drawRoundRect(r, 4f * u, 4f * u, bg)
        }
        lay.draw(c)
        c.restore()
    }
}
