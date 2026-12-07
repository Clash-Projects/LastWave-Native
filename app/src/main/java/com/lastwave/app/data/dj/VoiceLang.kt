package com.lastwave.app.data.dj

/** Splits a line into runs of Russian (Cyrillic) and everything else, so each is spoken in its own language. */
object VoiceLang {
    private fun cyr(c: Char) = c in 'Ѐ'..'ӿ'

    /** [("en", "Up next,"), ("ru", "Кино"), ("en", "with")]. Neutral words (numbers, punctuation) stay with the run before. */
    fun runs(text: String): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, StringBuilder>>()
        val words = text.split(' ').filter { it.isNotEmpty() }
        fun own(w: String): String? {
            val letters = w.filter { it.isLetter() }
            return when {
                letters.any { cyr(it) } -> "ru"
                letters.isEmpty() -> null
                else -> "en"
            }
        }
        for ((i, word) in words.withIndex()) {
            // Numbers and symbols join a Russian word next to them ("22 раза" stays in one language), else the run before.
            val lang = own(word) ?: if (words.drop(i + 1).firstNotNullOfOrNull { own(it) } == "ru" && out.lastOrNull()?.first != "ru") "ru" else (out.lastOrNull()?.first ?: "en")
            val last = out.lastOrNull()
            if (last != null && last.first == lang) last.second.append(' ').append(word) else out += lang to StringBuilder(word)
        }
        return out.map { it.first to it.second.toString() }
    }

    fun hasCyrillic(text: String) = text.any { cyr(it) }

    private val map = mapOf(
        'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'е' to "ye", 'ё' to "yo", 'ж' to "zh", 'з' to "z", 'и' to "ee", 'й' to "y",
        'к' to "k", 'л' to "l", 'м' to "m", 'н' to "n", 'о' to "o", 'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t", 'у' to "oo", 'ф' to "f",
        'х' to "kh", 'ц' to "ts", 'ч' to "ch", 'ш' to "sh", 'щ' to "shch", 'ъ' to "", 'ы' to "i", 'ь' to "", 'э' to "e", 'ю' to "yu", 'я' to "ya",
    )

    /** For voices that only speak English: Russian written out in Latin letters so it's at least readable aloud. */
    fun translit(text: String): String {
        if (!hasCyrillic(text)) return text
        val sb = StringBuilder()
        for (c in text) {
            val l = c.lowercaseChar()
            val m = map[l]
            if (m == null) sb.append(c) else sb.append(if (c.isUpperCase() && m.isNotEmpty()) m.replaceFirstChar { it.uppercase() } else m)
        }
        return sb.toString()
    }
}
