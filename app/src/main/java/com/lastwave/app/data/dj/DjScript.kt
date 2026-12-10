package com.lastwave.app.data.dj

import com.lastwave.app.playback.PlayableTrack
import java.util.Calendar

/** What the DJ says. Plain templates with plenty of variety; a smarter writer can replace this later. */
object DjScript {
    private fun greeting(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        in 17..21 -> "Good evening"
        else -> "Late night"
    }

    /** Spoken form of a title: drops "(feat. …)", "[Explicit]", "- Remastered 2011" and similar clutter. */
    private fun say(title: String): String = title
        .replace(Regex("\\s*[\\(\\[][^\\)\\]]*[\\)\\]]"), "")
        .replace(Regex("\\s+-\\s+(remaster|remastered|live|mono|stereo|single|radio|deluxe|\\d{4}).*", RegexOption.IGNORE_CASE), "")
        .trim().ifBlank { title }

    /** "A, B, C" or "A & B" read as "A, B and C". */
    private fun sayArtist(a: String): String {
        val names = a.split(Regex("\\s*[;,]\\s*|\\s+&\\s+|\\s+and\\s+", RegexOption.IGNORE_CASE)).map { it.trim() }.filter { it.isNotEmpty() }
        return when {
            names.size <= 1 -> a
            names.size == 2 -> "${names[0]} and ${names[1]}"
            else -> names.dropLast(1).joinToString(", ") + " and " + names.last()
        }
    }

    private fun <T> pick(vararg options: T): T = options.random()

    fun theme(request: DjRequest, picks: List<DjPick>): String = when (request) {
        DjRequest.Auto -> picks.firstOrNull()?.why?.replaceFirstChar { it.uppercase() } ?: "A mix for right now"
        else -> request.label
    }

    private fun intro(request: DjRequest, t: PlayableTrack): String {
        val up = "${say(t.title)}, by ${sayArtist(t.artist)}"
        val what = when (request) {
            DjRequest.Auto -> pick(
                "I've put together a mix of what you usually love around now!",
                "Here's a mix that fits this time of day, just for you!",
                "I picked a few things I think you'll love right now!",
            )
            is DjRequest.Genre -> "Some ${request.name}, coming right up!"
            is DjRequest.Era -> "Let's take a trip back to ${request.label}!"
            DjRequest.Tops -> "Your most played, back to back! Let's go!"
            is DjRequest.Mood -> "Something ${request.name}, just for you!"
            is DjRequest.Song -> "You asked for ${say(request.title)}! Here it is, and then more like it!"
            is DjRequest.Artist -> "A whole set of ${request.name}, plus a few artists in their orbit!"
            DjRequest.Discover -> "Let's find you something new, right from your own library!"
            DjRequest.BackInTime -> "Time for a trip back through what you used to play!"
        }
        return if (request is DjRequest.Song) "${greeting()}! $what" else "${greeting()}! $what Up first, $up!"
    }

    /** What to say when this pick starts, or null to let the music speak. */
    fun lineFor(tag: String, why: String, t: PlayableTrack, note: String?, first: Boolean, request: DjRequest): String? {
        if (first) return intro(request, t)
        val up = "${say(t.title)}, by ${sayArtist(t.artist)}"
        return when {
            tag == "explore" -> pick(
                "Here's something from your library you haven't played yet! $up!",
                "Let's try something new! $up. Skip it if it's not for you!",
                "Wildcard time! This one is $up!",
            )
            tag == "memory" && note != null ->
                "${note.replaceFirstChar { it.uppercase() }}, you were really into $up!"
            tag == "tops" -> pick("One of your most played! $up!", "You love this one! $up!")
            tag == "seed" -> null
            else -> null
        }
    }

    /**
     * Patter for a pick that has no line of its own: links what just played to what's on now and (sometimes) what's next,
     * names a change of genre, and carries a one-off [note] (a mood move, a switch-up). Varied so it never sounds scripted.
     */
    fun patter(tag: String, why: String, cur: PlayableTrack, prev: PlayableTrack?, next: PlayableTrack?, note: String?, tagChanged: Boolean): String {
        fun nm(t: PlayableTrack) = "${say(t.title)} by ${sayArtist(t.artist)}"
        val flavour: String? = when {
            tag.startsWith("genre:") && tagChanged -> {
                val g = tag.removePrefix("genre:")
                pick("Let's head into some $g.", "Time for a little $g.", "Now some $g.")
            }
            tag.startsWith("artist:") -> {
                val a = why.removeSuffix(" and artists like them").removePrefix("like ")
                if (why.endsWith("artists like them") && a.isNotBlank()) pick("A bit of $a now.", "Some $a, one of your regulars.") else null
            }
            tag == "favourites" -> pick("One of your favourites.", "A favourite of yours.", "You know this one.")
            tag.startsWith("era:") -> pick("Taking you back a little.", "From $why.")
            tag.startsWith("mood:") && tagChanged -> pick("Staying in the mood.", "Keeping that feeling going.")
            else -> null
        }
        val mode = (0..3).random()
        val parts = ArrayList<String>()
        note?.trim()?.takeIf { it.isNotEmpty() }?.let { parts += it.replaceFirstChar { c -> c.uppercase() }.let { n -> if (n.last() in ".!?") n else "$n." } }
        if (mode == 0 && prev != null) parts += pick("That was ${nm(prev)}.", "You just heard ${nm(prev)}.")
        flavour?.let { parts += it }
        parts += when (mode) {
            1 -> pick("This is ${nm(cur)}.", "Now playing, ${nm(cur)}.")
            2 -> pick("Here's ${nm(cur)}.", "Next, ${nm(cur)}.")
            else -> pick("On now, ${nm(cur)}.", "Now, ${nm(cur)}.")
        }
        if (mode >= 2 && next != null) parts += pick("And coming up, ${nm(next)}.", "After this, ${nm(next)}.", "Up next, ${nm(next)}.")
        return parts.joinToString(" ")
    }
}
