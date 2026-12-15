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
import com.captionstudio.app.data.Entrance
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
    private fun v(path: String, wght: Int, wdth: Int = 100) =
        Typeface.Builder(am, path).setFontVariationSettings("'wght' $wght, 'wdth' $wdth").build()
    private fun a(path: String) = Typeface.createFromAsset(am, path)
    val latin: Typeface = v("fonts/Archivo.ttf", 500)
    val latinBold: Typeface = v("fonts/Archivo.ttf", 800)
    val deva: Typeface = a("fonts/Hind-Regular.ttf")
    val devaBold: Typeface = a("fonts/Hind-Bold.ttf")
    val tamil: Typeface = a("fonts/HindMadurai-Regular.ttf")
    val tamilBold: Typeface = a("fonts/HindMadurai-Bold.ttf")
    val script: Typeface = a("fonts/Kalam-Bold.ttf")
    val heavy: Typeface = v("fonts/Archivo.ttf", 900, 114)
    val small: Typeface = v("fonts/Archivo.ttf", 650, 104)
    val brush: Typeface = a("fonts/GreatVibes.ttf")

    /** Calligraphy for the script word of a lockup, or null when no script font has these letters. */
    fun brushFor(text: String): Typeface? = when {
        text.all { it.code < 0x180 || it in ' '..'⃏' } -> brush
        scriptCovers(text) -> script
        else -> null
    }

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
        /** The deep red of the script word in lockups. */
        const val SCRIPT_RED = 0xFFF21B24.toInt()
        private const val SLOW_ZOOM_MS = 2200f
        private const val SLOW_ZOOM_BY = 0.16f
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
        val e = s.entrance
        val moving = when {
            e == Entrance.SLOW_ZOOM -> true
            e == Entrance.NONE -> false
            s.look == Look.PLAIN || s.look == Look.KARAOKE -> t - l.start <= e.ms
            else -> pop != null && pi >= 0 && t - pop.words[pi].start <= e.ms
        }
        // While anything moves every frame is different. "done" gives the settled frame its own picture.
        return "${l.id}|$top|$pi|${if (moving) t.toString() else "done"}"
    }

    fun draw(c: Canvas, w: Float, h: Float, t: Long, p: Project, still: Boolean = false) {
        this.still = still
        val video = Frame.videoRect(w, h, p.videoW, p.videoH, p.style.videoPos)
        val l = activeLine(p, t) ?: return
        val u = w / 360f
        val s = p.style
        when {
            s.look == Look.TICKER -> { drawTicker(c, w, h, u, t, l, p, video); drawPop(c, w, h, u, t, l, p, video, big = false) }
            s.look.lockup -> { if (s.topOn) drawTicker(c, w, h, u, t, l, p, video); drawLockup(c, w, h, u, t, l, p, video) }
            s.look == Look.BIG -> drawPop(c, w, h, u, t, l, p, video, big = true)
            s.look == Look.KARAOKE -> drawKaraoke(c, w, h, u, t, l, p, video)
            else -> drawPlain(c, w, h, u, t, l, p, video)
        }
    }

    /** 0..1 arrival of something that started at [start]. Paused frames show it fully arrived. */
    private fun arrival(e: Entrance, t: Long, start: Long) =
        if (still || e.ms == 0) 1f else ((t - start) / e.ms.toFloat()).coerceIn(0f, 1f)

    /** Slow zoom: how far the whole caption has grown since it appeared. */
    private fun drift(e: Entrance, t: Long, start: Long) =
        if (e == Entrance.SLOW_ZOOM) 1f + SLOW_ZOOM_BY * ((t - start) / SLOW_ZOOM_MS).coerceIn(0f, 1f) else 1f

    /** Runs [block] with the entrance applied around ([cx], [cy]). [r] bounds the drawing, [size] is its text size. */
    private inline fun enter(c: Canvas, e: Entrance, pr: Float, cx: Float, cy: Float, r: RectF, size: Float, block: () -> Unit) {
        if (pr >= 1f) { block(); return }
        val out = 1f - (1f - pr) * (1f - pr) * (1f - pr)                       // quick start, soft stop
        val q = pr - 1f
        val over = 1f + 2.9f * q * q * q + 1.9f * q * q                        // overshoots, then settles
        var alpha = 1f; var scale = 1f; var dy = 0f; var rot = 0f
        when (e) {
            Entrance.NONE -> {}
            Entrance.FADE, Entrance.SLOW_ZOOM -> alpha = pr
            Entrance.POP -> scale = 0.55f + 0.45f * (1f - (1f - pr) * (1f - pr))
            Entrance.ZOOM_IN -> { scale = 0.12f + 0.88f * out; alpha = min(1f, pr * 2.5f) }
            Entrance.ZOOM_OUT -> { scale = 2.5f - 1.5f * out; alpha = min(1f, pr * 1.8f) }
            Entrance.BOUNCE -> { scale = 0.25f + 0.75f * over; alpha = min(1f, pr * 5f) }
            Entrance.SLIDE -> { dy = size * 0.9f * (1f - out); alpha = pr }
            Entrance.TILT -> { rot = -24f * (1f - over); scale = 0.75f + 0.25f * out; alpha = min(1f, pr * 4f) }
        }
        val save = c.save()
        c.translate(0f, dy); c.rotate(rot, cx, cy); c.scale(scale, scale, cx, cy)
        // Outline and fill overlap, so fade them together as one picture.
        if (alpha < 1f) c.saveLayerAlpha(r.left - size, r.top - size, r.right + size, r.bottom + size, (alpha * 255).toInt())
        block()
        c.restoreToCount(save)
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
        data class Piece(val text: String, val face: Typeface, val size: Float, val color: Int, val pr: Float)
        val pieces = (g0..idx).map { i ->
            val wd = ly.words[i]
            val txt = wd.text.trimEnd(',', '।', ';')
            val em = i in ly.emph && s.highlight != Highlight.OFF
            val script = em && s.highlight == Highlight.SCRIPT && fonts.scriptCovers(txt)
            Piece(
                txt,
                if (script) fonts.script else fonts.forText(txt, bold = true),
                when { script -> base * 1.7f; em -> base * 1.25f; else -> base },
                when { !em -> WHITE; s.highlight == Highlight.SCRIPT -> RED; else -> YELLOW },
                arrival(s.entrance, t, wd.start),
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
        val grow = drift(s.entrance, t, ly.words[g0].start)
        c.save(); c.scale(grow, grow, w / 2, baseline - base * 0.3f)
        pieces.forEachIndexed { i, pc ->
            tp.typeface = pc.face; tp.textSize = pc.size * fit; tp.color = pc.color
            val ww = widths[i] * fit
            val sz = pc.size * fit
            enter(c, s.entrance, pc.pr, x + ww / 2, baseline - sz * 0.3f, RectF(x, baseline - sz, x + ww, baseline + sz * 0.3f), sz) {
                outlined(c, pc.text, x, baseline, pc.color, sz * 0.09f)
            }
            x += ww + gap * fit
        }
        c.restore()
    }

    /** Dark outline first, so red/yellow words stay readable on bright or matching video. */
    private fun outlined(c: Canvas, text: String, x: Float, y: Float, color: Int, stroke: Float, dark: Int = 0xE6000000.toInt(), weight: Float = 0f) {
        tp.style = Paint.Style.STROKE; tp.strokeJoin = Paint.Join.ROUND
        tp.strokeWidth = stroke; tp.color = dark
        c.drawText(text, x, y, tp)
        tp.color = color
        if (weight > 0f) { tp.style = Paint.Style.FILL_AND_STROKE; tp.strokeWidth = weight } else tp.style = Paint.Style.FILL
        c.drawText(text, x, y, tp)
        tp.style = Paint.Style.FILL
    }

    // ------------------------------------------------------------ Lockups (Shorts mix and friends)

    private class Item(val word: Int, val text: String, val face: Typeface, val size: Float, val color: Int, val x: Float, val y: Float, val w: Float, val script: Boolean)
    private class Placed(val items: List<Item>, val left: Float, val right: Float)

    private var splitLayer: Layer? = null
    private var splitLook: Look? = null
    private var splitGroups: List<Group> = emptyList()

    private fun groups(l: Line, ly: Layer, look: Look): List<Group> {
        if (splitLayer !== ly || splitLook != look) {
            splitGroups = Lockups.split(ly, look, l.id.toInt()); splitLayer = ly; splitLook = look
        }
        return splitGroups
    }

    private fun clean(s: String) = s.trim().trimEnd(',', '.', ';', ':', '।', '"', '”').trimStart('"', '“')

    /** Places one caption with the big word's left end at x = 0 and its baseline at y = 0. k = big word size. */
    private fun place(g: Group, ly: Layer, k: Float, accent: Int): Placed {
        val items = ArrayList<Item>()
        val sm = k * 0.46f
        val gap = sm * 0.30f
        fun width(s: String, f: Typeface, size: Float): Float { tp.typeface = f; tp.textSize = size; return tp.measureText(s) }
        fun smallFace(s: String) = fonts.forText(s, bold = true).let { if (it === fonts.latinBold) fonts.small else it }
        fun rowWidth(ix: List<Int>) = ix.sumOf { val s = clean(ly.words[it].text); width(s, smallFace(s), sm).toDouble() }.toFloat() + gap * (ix.size - 1)
        fun row(ix: List<Int>, x0: Float, y: Float) {
            var x = x0
            ix.forEach { i ->
                val s = clean(ly.words[i].text); val f = smallFace(s); val ww = width(s, f, sm)
                items += Item(i, s, f, sm, WHITE, x, y, ww, false)
                x += ww + gap
            }
        }
        if (g.key < 0) row((g.from until g.to).toList(), 0f, 0f)
        else {
            val raw = clean(ly.words[g.key].text)
            // Like the Short: real words shout in capitals, little grammar words stay lowercase.
            val txt = if (Lockups.isStop(raw)) raw else raw.uppercase()
            val f = fonts.forText(txt, bold = true).let { if (it === fonts.latinBold) fonts.heavy else it }
            val kw = width(txt, f, k)
            val latin = f === fonts.heavy
            val cap = k * if (latin) 0.69f else 0.86f            // Devanagari and Tamil marks rise higher
            val deep = k * if (latin) 0f else 0.26f              // ...and hang lower
            val pre = (g.from until g.key).filter { it != g.script }
            val post = (g.key + 1 until g.to).filter { it != g.script }
            if (pre.isNotEmpty()) {
                if (g.arr == Arr.BESIDE) {
                    val rows = if (pre.size == 1) listOf(pre) else listOf(pre.take(pre.size / 2), pre.drop(pre.size / 2))
                    rows.forEachIndexed { r, ix -> row(ix, -sm * 0.28f - rowWidth(ix), -(rows.size - 1 - r) * sm * 0.98f) }
                } else {
                    val rw = rowWidth(pre)
                    row(pre, if (rw > kw) (kw - rw) / 2 else k * 0.03f, -cap - sm * 0.22f)
                }
            }
            items += Item(g.key, txt, f, k, WHITE, 0f, 0f, kw, false)
            if (post.isNotEmpty()) {
                if (g.arr == Arr.BELOW) {
                    val rw = rowWidth(post)
                    row(post, if (rw > kw) (kw - rw) / 2 else k * 0.03f, deep + sm * 1.0f)
                } else {
                    val x = kw + sm * 0.22f
                    if (post.size == 2 && rowWidth(post) > sm * 4.2f) { row(post.take(1), x, -sm * 0.98f); row(post.drop(1), x, 0f) }
                    else row(post, x, 0f)
                }
            }
            if (g.script >= 0) {
                val s0 = clean(ly.words[g.script].text)
                val face = fonts.brushFor(s0)
                val size = k * when { face === fonts.brush -> 1.62f; face != null -> 1.05f; else -> 0.8f }
                val s = if (face != null) s0.replaceFirstChar { it.uppercase() } else s0
                val ff = face ?: fonts.forText(s0, bold = true)
                val sw = width(s, ff, size)
                val top = g.arr == Arr.RED_TOP
                val cx = kw * if (top) 0.36f else 0.66f
                val wide = sw > kw * 0.95f                        // would hide the big word: overlap it less
                items += Item(g.script, s, ff, size, accent, cx - sw / 2, if (top) -cap * (if (wide) 1.02f else 0.72f) else deep + k * (if (wide) 0.74f else 0.44f), sw, true)
            }
        }
        return Placed(items, items.minOf { it.x }, items.maxOf { it.x + it.w })
    }

    private fun drawLockup(c: Canvas, w: Float, h: Float, u: Float, t: Long, l: Line, p: Project, video: RectF) {
        val s = p.style
        val ly = layer(l, s.popLayer, p) ?: return
        val idx = spokenIndex(ly, t)
        if (idx < 0) return
        val g = groups(l, ly, s.look).firstOrNull { idx >= it.from && idx < it.to } ?: return
        tp.reset(); tp.isAntiAlias = true
        val k = (14f + s.popSize * 22f) * u
        val accent = when (s.highlight) { Highlight.SCRIPT -> SCRIPT_RED; Highlight.COLOR -> YELLOW; Highlight.OFF -> WHITE }
        val placed = place(g, ly, k, accent)
        val total = placed.right - placed.left
        val room = (w - 28f * u) / if (s.entrance == Entrance.SLOW_ZOOM) 1f + SLOW_ZOOM_BY else 1f
        val fit = min(1f, room / total)
        val y = if (Frame.letterboxed(p.videoW, p.videoH)) video.bottom - max(video.height() * 0.15f, k * 0.75f) else h * 0.74f
        val z = fit * drift(s.entrance, t, ly.words[g.from].start)
        c.save()
        c.translate(w / 2, y)
        c.scale(z, z, 0f, -k * 0.3f)
        c.translate(-(placed.left + placed.right) / 2, 0f)
        // The script word always lies on top of the big one.
        placed.items.sortedBy { it.script }.forEach { it2 ->
            if (it2.word > idx) return@forEach
            tp.typeface = it2.face; tp.textSize = it2.size
            tp.setShadowLayer(it2.size * if (it2.script) 0.08f else 0.14f, 0f, 1f * u, 0xC0000000.toInt())
            val r = RectF(it2.x, it2.y - it2.size, it2.x + it2.w, it2.y + it2.size * 0.4f)
            enter(c, s.entrance, arrival(s.entrance, t, ly.words[it2.word].start), it2.x + it2.w / 2, it2.y - it2.size * 0.3f, r, it2.size) {
                outlined(c, it2.text, it2.x, it2.y, it2.color, if (it2.script) k * 0.11f else it2.size * 0.05f, 0x99000000.toInt(),
                    weight = if (it2.script) k * 0.035f else 0f)
            }
        }
        c.restore()
        tp.clearShadowLayer()
    }

    /** Karaoke and plain lines arrive as one block. */
    private inline fun enterBlock(c: Canvas, p: Project, t: Long, l: Line, r: RectF, size: Float, block: () -> Unit) {
        val e = p.style.entrance
        val grow = drift(e, t, l.start)
        c.save(); c.scale(grow, grow, r.centerX(), r.centerY())
        enter(c, e, arrival(e, t, l.start), r.centerX(), r.centerY(), r, size, block)
        c.restore()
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
        val margin = (if (p.style.entrance == Entrance.SLOW_ZOOM) 36f else 20f) * u
        val lay = layout(sb, (w - 2 * margin).toInt(), Layout.Alignment.ALIGN_CENTER, 1.25f)
        val below = h - video.bottom
        val top = if (Frame.letterboxed(p.videoW, p.videoH) && below > lay.height + 30f * u) video.bottom + 16f * u else h * 0.80f - lay.height
        enterBlock(c, p, t, l, RectF(margin, top, w - margin, top + lay.height), tp.textSize) {
            c.save(); c.translate(margin, top); lay.draw(c); c.restore()
        }
    }

    private fun drawPlain(c: Canvas, w: Float, h: Float, u: Float, t: Long, l: Line, p: Project, video: RectF) {
        val ly = layer(l, p.style.popLayer, p) ?: return
        tp.reset(); tp.isAntiAlias = true; tp.color = WHITE
        tp.typeface = fonts.forText(ly.text, bold = false)
        tp.textSize = (13f + p.style.popSize * 7f) * u
        val margin = (if (p.style.entrance == Entrance.SLOW_ZOOM) 38f else 24f) * u
        val lay = layout(ly.text, (w - 2 * margin).toInt(), Layout.Alignment.ALIGN_CENTER, 1.2f)
        val below = h - video.bottom
        val top = if (Frame.letterboxed(p.videoW, p.videoH) && below > lay.height + 30f * u) video.bottom + 16f * u else h * 0.84f - lay.height
        val padX = 6f * u; val padY = 2.5f * u
        enterBlock(c, p, t, l, RectF(margin, top, w - margin, top + lay.height), tp.textSize) {
            c.save(); c.translate(margin, top)
            for (i in 0 until lay.lineCount) {
                val r = RectF(lay.getLineLeft(i) - padX, lay.getLineTop(i) - padY, lay.getLineRight(i) + padX, lay.getLineBottom(i) + padY)
                c.drawRoundRect(r, 4f * u, 4f * u, bg)
            }
            lay.draw(c)
            c.restore()
        }
    }
}
