package com.lastwave.app.data.music

/**
 * Which language a title or album says a recording is in. Dubbed film songs share title, artist and
 * length across languages, so this is often the only thing telling a Hindi cut from a Tamil one.
 */
internal object SongLanguage {
    private val ALIASES = mapOf(
        "panjabi" to "punjabi", "bangla" to "bengali", "oriya" to "odia", "sinhalese" to "sinhala",
        "espanol" to "spanish", "francais" to "french", "deutsch" to "german", "italiano" to "italian",
        "portugues" to "portuguese", "farsi" to "persian", "filipino" to "tagalog",
    )

    val TOKENS: Set<String> = setOf(
        "telugu", "tamil", "hindi", "kannada", "malayalam", "punjabi",
        "marathi", "gujarati", "bengali", "bhojpuri", "odia", "oriya",
        "assamese", "urdu", "sanskrit", "haryanvi", "rajasthani", "nepali",
        "sinhala", "sinhalese", "english", "spanish", "espanol", "french",
        "francais", "german", "deutsch", "italian", "italiano", "portuguese",
        "portugues", "japanese", "korean", "chinese", "mandarin", "cantonese",
        "arabic", "turkish", "persian", "farsi", "russian", "indonesian",
        "malay", "thai", "vietnamese", "tagalog", "filipino",
    )

    /** Several languages share a script: Devanagari alone must not turn a Marathi song into a Hindi one. */
    private val SCRIPTS: Map<Character.UnicodeScript, Set<String>> = mapOf(
        Character.UnicodeScript.TELUGU to setOf("telugu"),
        Character.UnicodeScript.TAMIL to setOf("tamil"),
        Character.UnicodeScript.KANNADA to setOf("kannada"),
        Character.UnicodeScript.MALAYALAM to setOf("malayalam"),
        Character.UnicodeScript.GURMUKHI to setOf("punjabi"),
        Character.UnicodeScript.GUJARATI to setOf("gujarati"),
        Character.UnicodeScript.BENGALI to setOf("bengali", "assamese"),
        Character.UnicodeScript.DEVANAGARI to
            setOf("hindi", "marathi", "nepali", "sanskrit", "bhojpuri", "haryanvi", "rajasthani"),
        Character.UnicodeScript.HANGUL to setOf("korean"),
        Character.UnicodeScript.HIRAGANA to setOf("japanese"),
        Character.UnicodeScript.KATAKANA to setOf("japanese"),
    )

    /** Languages spelled out in [text]: "Song (Hindi)", "Film - Telugu". */
    fun named(text: String): Set<String> = TextMatch.normalize(text).split(' ')
        .mapNotNullTo(LinkedHashSet()) { word -> ALIASES[word] ?: word.takeIf { it in TOKENS } }

    /** [named] languages plus the ones its script allows, unless a name already settles that script. */
    fun of(text: String): Set<String> {
        val named = named(text)
        return text.mapNotNullTo(HashSet()) { SCRIPTS[Character.UnicodeScript.of(it.code)] }
            .filter { possible -> possible.none(named::contains) }
            .fold(named) { found, possible -> found + possible }
    }

    /** True only when both sides say what language they are and they disagree. */
    fun conflict(a: String, b: String): Boolean {
        val left = of(a)
        if (left.isEmpty()) return false
        val right = of(b)
        return right.isNotEmpty() && left.none(right::contains)
    }
}
