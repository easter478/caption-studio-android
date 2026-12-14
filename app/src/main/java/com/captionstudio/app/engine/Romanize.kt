package com.captionstudio.app.engine

import android.icu.text.Transliterator

/**
 * Writes non-Latin text in English letters. Hindi/Marathi (Devanagari) get a Hinglish-style
 * spelling with schwa deletion ("करता है" → "karta hai"); other scripts use ICU.
 */
object Romanize {
    private val icu by lazy { Transliterator.getInstance("Any-Latin; Latin-ASCII") }

    fun text(s: String, lang: String): String =
        if (s.any { it in 'ऀ'..'ॿ' }) s.split(" ").joinToString(" ") { devaWord(it) }
        else runCatching { icu.transliterate(s) }.getOrDefault(s)

    private val common = mapOf(
        "में" to "mein", "हैं" to "hain", "है" to "hai", "नहीं" to "nahi", "हूँ" to "hoon", "हूं" to "hoon",
        "यह" to "yeh", "वह" to "woh", "ये" to "ye", "वो" to "woh", "कि" to "ki", "ही" to "hi", "भी" to "bhi",
        "और" to "aur", "क्या" to "kya", "क्यों" to "kyon", "मैं" to "main", "हम" to "hum", "तुम" to "tum",
        "आप" to "aap", "हाँ" to "haan", "हां" to "haan", "एक" to "ek", "बहुत" to "bahut", "सब" to "sab",
    )

    private val vowels = mapOf(
        'अ' to "a", 'आ' to "aa", 'इ' to "i", 'ई' to "ee", 'उ' to "u", 'ऊ' to "oo", 'ऋ' to "ri",
        'ए' to "e", 'ऐ' to "ai", 'ओ' to "o", 'औ' to "au", 'ऑ' to "o", 'ऍ' to "e",
    )
    private val matras = mapOf(
        'ा' to "aa", 'ि' to "i", 'ी' to "ee", 'ु' to "u", 'ू' to "oo", 'ृ' to "ri",
        'े' to "e", 'ै' to "ai", 'ो' to "o", 'ौ' to "au", 'ॉ' to "o", 'ॅ' to "e",
    )
    private val cons = mapOf(
        'क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "n", 'च' to "ch", 'छ' to "chh", 'ज' to "j",
        'झ' to "jh", 'ञ' to "n", 'ट' to "t", 'ठ' to "th", 'ड' to "d", 'ढ' to "dh", 'ण' to "n", 'त' to "t",
        'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n", 'प' to "p", 'फ' to "f", 'ब' to "b", 'भ' to "bh",
        'म' to "m", 'य' to "y", 'र' to "r", 'ल' to "l", 'व' to "v", 'श' to "sh", 'ष' to "sh", 'स' to "s",
        'ह' to "h", 'ळ' to "l", '\u0958' to "q", '\u0959' to "kh", '\u095A' to "gh", '\u095B' to "z", '\u095C' to "r", '\u095D' to "rh",
        '\u095E' to "f", '\u095F' to "y",
    )
    private val nuktaForm = mapOf('क' to "q", 'ख' to "kh", 'ग' to "gh", 'ज' to "z", 'ड' to "r", 'ढ' to "rh", 'फ' to "f")

    /** A syllable: consonant cluster + vowel. vowel null = the inherent "a" (may be dropped). */
    private class Syl(val cons: String, var vowel: String?, var inherent: Boolean, var nasal: String = "")

    private fun devaWord(raw: String): String {
        val lead = raw.takeWhile { !it.isLetter() && it !in 'ऀ'..'ॿ' }
        val trail = raw.takeLastWhile { !it.isLetter() && it !in 'ऀ'..'ॿ' && it != '।' }
        var core = raw.removePrefix(lead).removeSuffix(trail)
        var danda = ""
        if (core.endsWith("।")) { core = core.dropLast(1); danda = "." }
        if (core.isEmpty()) return raw.replace('।', '.')
        common[core]?.let { return lead + it + danda + trail.replace('।', '.') }

        val syls = mutableListOf<Syl>()
        var i = 0
        val other = StringBuilder()
        while (i < core.length) {
            val c = core[i]
            when {
                c in vowels -> { syls += Syl("", vowels[c], false) }
                c in cons -> {
                    var cc = cons[c]!!
                    if (i + 1 < core.length && core[i + 1] == '़') { cc = nuktaForm[c] ?: cc; i++ }
                    val last = syls.lastOrNull()
                    if (last != null && last.vowel == null && !last.inherent) {
                        // previous consonant had a virama: join into a cluster
                        syls[syls.size - 1] = Syl(last.cons + cc, null, true)
                    } else syls += Syl(cc, null, true)
                }
                c in matras -> syls.lastOrNull()?.let { it.vowel = matras[c]; it.inherent = false }
                c == '्' -> syls.lastOrNull()?.let { it.inherent = false; it.vowel = null }
                c == 'ं' || c == 'ँ' -> syls.lastOrNull()?.let { it.nasal = "n" }
                c == 'ः' -> syls.lastOrNull()?.let { it.nasal = "h" }
                c in '०'..'९' -> syls += Syl(('0' + (c - '०')).toString(), "", false)
                else -> other.append(c)
            }
            i++
        }
        if (syls.isEmpty()) return raw
        // Schwa deletion: drop the final inherent a, then a medial one between two voiced syllables.
        if (syls.size > 1 && syls.last().inherent && syls.last().nasal.isEmpty()) syls.last().inherent = false
        for (k in syls.size - 2 downTo 1) {
            val s = syls[k]
            val next = syls[k + 1]
            val prev = syls[k - 1]
            val nextVoiced = next.vowel != null || next.inherent
            val prevVoiced = prev.vowel != null || prev.inherent
            if (s.inherent && s.nasal.isEmpty() && nextVoiced && prevVoiced && s.cons.isNotEmpty()) s.inherent = false
        }
        val sb = StringBuilder()
        syls.forEachIndexed { k, s ->
            val isLast = k == syls.size - 1
            var cc = s.cons
            if (cc == "v") {
                val v = s.vowel ?: if (s.inherent) "a" else ""
                if (k == 0 || v == "aa" || v == "e" || v == "a") cc = "w"
            }
            var v = s.vowel ?: if (s.inherent) "a" else ""
            if (isLast) v = when (v) { "aa" -> "a"; "ee" -> "i"; "oo" -> "u"; else -> v }
            var nasal = s.nasal
            if (nasal == "n" && k + 1 < syls.size && syls[k + 1].cons.firstOrNull() in setOf('p', 'b', 'm')) nasal = "m"
            sb.append(cc).append(v).append(nasal)
        }
        return lead + sb.toString() + other + danda + trail.replace('।', '.')
    }
}
