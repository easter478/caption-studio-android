package com.captionstudio.app.render

import com.captionstudio.app.data.Layer
import com.captionstudio.app.data.Look

/**
 * How one caption is arranged around its big word. Every arrangement keeps reading order:
 * words said before the big word sit above or left of it, words said after sit right or below.
 */
enum class Arr {
    ABOVE,      // "mouse mein / HUMEIN"
    BESIDE,     // "best / on the" stacked left of "CONNECTION"
    BELOW,      // "SWITCH / bhi milta"
    TAIL,       // "COOL dekhne"
    RED_BELOW,  // "NAAM" with a script word overlapping its lower half
    RED_TOP,    // script word overlapping the top of "KHARIDOGE"
    SOLO,       // just the big word
    QUIET,      // only small words
}

/** Words [from, to) of a line shown together. key/script are word indexes, -1 when there is none. */
data class Group(val from: Int, val to: Int, val key: Int, val script: Int, val arr: Arr)

/** Splits a spoken line into captions and picks the big word and the script word of each one. */
object Lockups {
    private val stop = (
        "a an the is are was were be am i we you he she it this that of to in on at for with and or but so as if its my our your " +
            "na ne ka ki ke ko se me mein men hai hain tha thi ho hi bhi ye yeh wo woh is iss us uss iske iska iski aur par ek jo toh to kar koi kuch aap hum wala waala wali waali sirf bas " +
            "ना ने का की के को से में है हैं था थी थे हो ही भी ये यह वो वह इस उस इसके इसका इसकी और पर एक जो तो कर कोई कुछ आप हम वाला वाली सिर्फ बस"
        ).split(' ').toSet()

    fun isStop(w: String) = Layer.bare(w) in stop

    private fun letters(w: String) = w.count { it.isLetterOrDigit() }

    private fun number(w: String) = w.any { it.isDigit() }

    /** 0..1.5: how much a word deserves to be the big one. */
    private fun value(w: String): Float = when {
        number(w) -> 1.3f
        isStop(w) -> 0.1f
        else -> 0.45f + 0.1f * letters(w).coerceAtMost(9)
    }

    private fun allowed(look: Look): List<Arr> = when (look) {
        Look.MIX -> Arr.entries
        Look.RED_BELOW -> listOf(Arr.RED_BELOW, Arr.SOLO, Arr.QUIET)
        Look.RED_TOP -> listOf(Arr.RED_TOP, Arr.SOLO, Arr.QUIET)
        Look.BESIDE -> listOf(Arr.BESIDE, Arr.SOLO, Arr.QUIET)
        Look.ABOVE -> listOf(Arr.ABOVE, Arr.SOLO, Arr.QUIET)
        else -> listOf(Arr.BELOW, Arr.SOLO, Arr.QUIET)
    }

    /** Every way arrangement [a] can start at word [i] with [left] words remaining. */
    private fun options(a: Arr, i: Int, left: Int): List<Group> = buildList {
        fun put(n: Int, key: Int, script: Int = -1) { if (n <= left) add(Group(i, i + n, if (key < 0) -1 else i + key, if (script < 0) -1 else i + script, a)) }
        when (a) {
            Arr.ABOVE -> for (pre in 1..3) for (post in 0..1) put(pre + 1 + post, pre)
            Arr.BESIDE -> for (pre in 1..3) for (post in 0..1) put(pre + 1 + post, pre)
            Arr.BELOW -> for (post in 1..3) put(1 + post, 0)
            Arr.TAIL -> for (post in 1..2) put(1 + post, 0)
            Arr.RED_BELOW -> for (pre in 0..2) for (mid in 0..1) put(pre + mid + 2, pre, pre + 1 + mid)
            Arr.RED_TOP -> for (post in 0..1) put(2 + post, 1, 0)
            Arr.SOLO -> put(1, 0)
            Arr.QUIET -> for (n in 1..2) put(n, -1)
        }
    }

    private fun score(g: Group, ly: Layer, look: Look): Float {
        val w = ly.words
        val redLook = look == Look.MIX || look == Look.RED_BELOW || look == Look.RED_TOP
        var s = -0.6f
        for (i in g.from until g.to) {
            val tapped = i in ly.emph
            s += when (i) {
                // Tapped words go to the script spot when the look has one, except numbers: those read best big.
                g.key -> value(w[i].text) + (if (tapped) (if (redLook && !number(w[i].text)) 1f else 3f) else 0f) - (if (isStop(w[i].text)) 1.1f else 0f)
                g.script -> 0.8f * value(w[i].text) + (if (tapped) 3f else 0f) - (if (letters(w[i].text) < 2) 0.6f else 0f) - (if (number(w[i].text)) 2.5f else 0f)
                else -> -0.5f * value(w[i].text) - if (tapped) 2f else 0f
            }
            // A caption shouldn't straddle a pause.
            if (i > g.from && w[i].start - w[i - 1].end > 450) s -= 1.5f
        }
        // Too short to read before the next caption replaces it.
        val next = w.getOrNull(g.to)?.start ?: (w[g.to - 1].end + 350)
        if (next - w[g.from].start < 550) s -= 0.7f
        when (g.arr) {
            Arr.SOLO -> s -= 0.15f
            Arr.QUIET -> s -= 0.3f
            Arr.RED_BELOW, Arr.RED_TOP -> s += if (look == Look.MIX) -0.45f else 0.4f
            else -> s += 0.2f
        }
        return s
    }

    private fun isRed(a: Int) = a == Arr.RED_BELOW.ordinal || a == Arr.RED_TOP.ordinal

    /** Best split of the whole line. [seed] varies the mix from line to line. */
    fun split(ly: Layer, look: Look, seed: Int): List<Group> {
        val n = ly.words.size
        if (n == 0) return emptyList()
        val arrs = allowed(look)
        val m = Arr.entries.size
        // best[i][a] = best score for words 0 until i when the last caption used arrangement a (m = none yet).
        val best = Array(n + 1) { FloatArray(m + 1) { Float.NEGATIVE_INFINITY } }
        val from = Array(n + 1) { arrayOfNulls<Pair<Group, Int>>(m + 1) }
        best[0][m] = 0f
        for (i in 0 until n) for (a in arrs) for (g in options(a, i, n - i)) {
            val base = score(g, ly, look) + if (look == Look.MIX && (a.ordinal + seed) % m == 0) 0.2f else 0f
            for (prev in 0..m) {
                if (best[i][prev] == Float.NEGATIVE_INFINITY) continue
                var s = best[i][prev] + base
                if (look == Look.MIX) {
                    if (prev == a.ordinal) s -= 0.7f
                    if (isRed(prev) && isRed(a.ordinal)) s -= 0.4f
                }
                if (s > best[g.to][a.ordinal]) { best[g.to][a.ordinal] = s; from[g.to][a.ordinal] = g to prev }
            }
        }
        val out = ArrayDeque<Group>()
        var i = n
        var a = (0..m).maxByOrNull { best[n][it] } ?: return emptyList()
        while (i > 0) {
            val (g, prev) = from[i][a] ?: break
            out.addFirst(g); i = g.from; a = prev
        }
        return out
    }
}
