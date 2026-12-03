package com.lastwave.app.data.dj

import java.io.File

/**
 * The on-phone Kokoro voice has no text-to-phonemes step: it only pronounces words from its word list and skips the
 * rest, which drops most artist names. This rewrites unknown words into pieces it does know ("radiohead" becomes
 * "radio head"), so they get spoken instead of skipped.
 */
object SpeechText {
    private var words: Set<String>? = null
    private var wordsFor: String? = null

    private fun lexicon(file: File): Set<String> {
        if (wordsFor == file.path) words?.let { return it }
        val set = HashSet<String>(200_000)
        runCatching { file.bufferedReader().useLines { ls -> ls.forEach { l -> val w = l.substringBefore(' '); if (w.isNotEmpty()) set += w } } }
        words = set; wordsFor = file.path
        return set
    }

    /** How to say particular names ("name" lowercase to its respelling). Set from settings; these defaults cover a few common ones. */
    @Volatile var overrides: Map<String, String> = emptyMap()
    private val defaults = mapOf(
        "billie eilish" to "billy eye lish", "khruangbin" to "kroo ang bin", "sza" to "siss uh", "haim" to "hime", "mgmt" to "m g m t",
        "kendrick lamar" to "ken drick la mar", "beyonce" to "bee yon say", "lizzo" to "lizz oh", "doja cat" to "doh jah cat",
        "tyler, the creator" to "tyler the creator", "ac/dc" to "a c d c", "blink-182" to "blink one eighty two", "u2" to "u two",
        "sade" to "shar day", "bjork" to "byerk", "björk" to "byerk", "daft punk" to "daft punk",
    )

    /** Parses "name = how to say it" lines. */
    fun parse(text: String): Map<String, String> = text.lines().mapNotNull { l ->
        val i = l.indexOf('='); if (i <= 0) null else l.substring(0, i).trim().lowercase() to l.substring(i + 1).trim()
    }.filter { it.first.isNotEmpty() && it.second.isNotEmpty() }.toMap()

    /** Only the user's own "say it like" lines (Supertonic reads normal text, so the built-in respellings are left out). */
    fun userRespell(text: String): String {
        var out = text.replace('’', '\'').replace("—", ", ").replace("–", ", ")
        for ((k, v) in overrides) out = Regex("(?<![A-Za-z])" + Regex.escape(k) + "(?![A-Za-z])", RegexOption.IGNORE_CASE).replace(out, Regex.escapeReplacement(v))
        return out
    }

    private fun applyOverrides(text: String): String {
        var out = text
        for ((k, v) in defaults + overrides) {
            out = Regex("(?<![A-Za-z])" + Regex.escape(k) + "(?![A-Za-z])", RegexOption.IGNORE_CASE).replace(out, Regex.escapeReplacement(v))
        }
        return out
    }

    private val ACRONYMS = setOf("usb", "bbc", "cd", "dvd", "tv", "uk", "usa", "fm", "mtv", "nba", "nfl", "nyc", "la", "dj", "mp3", "abc", "cia", "fbi", "gps", "ufo", "vip", "ep", "lp")
    private val wordRe = Regex("[A-Za-z][A-Za-z']*")

    fun fix(text: String, lexiconFile: File): String {
        val known = lexicon(lexiconFile)
        if (known.isEmpty()) return text
        val clean = applyOverrides(text).replace('’', '\'').replace('‘', '\'').replace("—", ", ").replace("–", ", ")
        return wordRe.replace(clean) { m ->
            val w = m.value.lowercase()
            // ALL CAPS makes the voice spell a word out ("CAR" -> "see-ay-are"): say real words in lower case. Short acronyms (DJ, USB) stay.
            if (w in known && m.value.length >= 3 && m.value.all { it.isUpperCase() || it == '\'' } && w.length >= 3 && w !in ACRONYMS) w
            else if (w in known || w.length < 2) m.value else (split(w, known) ?: m.value)
        }
    }

    /** The cheapest way to write [w] as known words (fewer, longer pieces are better), or null. */
    private fun split(w: String, known: Set<String>): String? {
        val base = w.removeSuffix("'s")
        if (base != w && base in known) return w  // possessives are handled by the engine's list
        val n = base.length
        val cost = DoubleArray(n + 1) { Double.MAX_VALUE }
        val from = IntArray(n + 1) { -1 }
        cost[0] = 0.0
        for (i in 0 until n) {
            if (cost[i] == Double.MAX_VALUE) continue
            for (j in i + 1..n) {
                val piece = base.substring(i, j)
                if (piece !in known) continue
                val len = j - i
                val c = cost[i] + (if (len == 1) 2.0 else if (len == 2) 1.2 else 1.0)
                if (c < cost[j]) { cost[j] = c; from[j] = i }
            }
        }
        if (from[n] < 0) return null
        val parts = ArrayList<String>()
        var k = n
        while (k > 0) { parts += base.substring(from[k], k); k = from[k] }
        return parts.reversed().joinToString(" ")
    }
}
