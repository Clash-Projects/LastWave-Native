package com.lastwave.app.ui.voice

/**
 * Makes spoken sentences easy to match: removes politeness and filler ("hey, could you please ..."), turns the many ways of
 * asking into one verb ("play" or "open"), and removes tail words ("for me", "right now", "some music").
 * "Hey, could you put on something chill for me?" -> "play something chill".
 */
object VoiceGrammar {
    private val lead = listOf(
        "hey jellywave", "ok jellywave", "okay jellywave", "jellywave", "hey dj", "ok dj", "okay dj", "hey", "okay", "ok", "so", "um", "uh", "yeah", "right",
        "can you", "could you", "would you", "will you", "can we", "could we", "can i", "could i", "may i", "please",
        "go ahead and", "i want you to", "i need you to", "i'd like you to", "i would like you to",
    )
    private val playVerbs = listOf(
        "i want to hear", "i wanna hear", "i want to listen to", "i wanna listen to", "i'd like to hear", "i would like to hear", "i'd like to listen to",
        "let me hear", "let me listen to", "let's hear", "lets hear", "let's listen to", "lets listen to", "i feel like listening to", "i feel like hearing",
        "i feel like", "i'm in the mood for", "im in the mood for", "i'm feeling", "im feeling", "i am in the mood for",
        "put on", "throw on", "start playing", "start", "queue up", "give me", "play me", "listen to", "hear some", "hear",
        "play some", "play",
    )
    private val openVerbs = listOf("take me to", "bring up", "pull up", "switch to", "show me", "go to", "open up", "open", "show", "display", "view", "see")
    private val tail = listOf("for me", "right now", "right away", "straight away", "now", "thanks", "thank you", "please", "if you can", "for a bit", "for a while", "would you")
    private val fillerNouns = Regex("\\s+(music|songs?|tunes|tracks?|stuff|vibes?|playlist of)$")

    /** Things recognisers commonly hear wrong for music commands. */
    private val misheard = mapOf(
        "paws" to "pause", "pores" to "pause", "paused" to "pause", "nest" to "next", "necks" to "next", "nexxt" to "next",
        "sweep" to "skip", "skipp" to "skip", "lyric" to "lyrics", "lyrics's" to "lyrics", "cue" to "queue",
        "plays" to "play", "played" to "play", "dee jay" to "dj", "d j" to "dj", "deejay" to "dj", "eighties" to "80s",
        "nineties" to "90s", "seventies" to "70s", "sixties" to "60s", "noughties" to "2000s", "shuffled" to "shuffle",
    )

    fun normalise(said: String): String {
        val base = said.lowercase().replace("’", "'").replace(Regex("[^a-z0-9' ]+"), " ").replace(Regex("\\s+"), " ").trim()
        // Only short phrases are fixed, so artist and song names are left alone.
        if (base.split(' ').size > 3) return base
        var out = base
        // two-word fixes first ("dee jay", "d j"), then single words
        for ((k, v) in misheard) if (k.contains(' ')) out = out.replace(Regex("\\b$k\\b"), v)
        return out.split(' ').joinToString(" ") { w -> if (!w.contains(' ')) misheard[w] ?: w else w }
    }

    /** The sentence reduced to its core, starting with "play ..." / "open ..." when it was a request for one. */
    fun clean(said: String): String {
        var n = normalise(said)
        var changed = true
        while (changed) {
            changed = false
            for (p in lead) if (n == p || n.startsWith("$p ")) { n = n.removePrefix(p).trim(); changed = true }
            for (t in tail) if (n == t || n.endsWith(" $t")) { n = n.removeSuffix(t).trim(); changed = true }
        }
        for (v in playVerbs) if (n.startsWith("$v ") || n == v) {
            val rest = n.removePrefix(v).trim().removePrefix("the ").removePrefix("a ").trim()
            return finishPlay(if (rest.isEmpty()) "play" else "play $rest")
        }
        for (v in openVerbs) if (n.startsWith("$v ")) return "open " + n.removePrefix(v).trim()
        return n
    }

    /** "play something chill music" -> "play something chill". */
    private fun finishPlay(n: String): String {
        var r = n
        r = fillerNouns.replace(r, "")
        return r.trim()
    }

    /** What to give the DJ's request parser: the part after "play". */
    fun djAsk(said: String): String = clean(said).removePrefix("play").trim().removePrefix("dj").trim()
}
