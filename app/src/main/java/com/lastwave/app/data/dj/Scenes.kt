package com.lastwave.app.data.dj

import android.content.Context
import com.lastwave.app.data.taste.JwActivity
import com.lastwave.app.data.taste.JwMood
import java.util.Calendar

/**
 * Which mood fits this moment: the time of day and what you're doing (walking, driving...), or, once the mood check-ins
 * have taught it, how you usually feel at a time like this. Also the ready-made scenes for radios and playlists.
 */
object Scenes {
    class Scene(val id: String, val label: String, val mood: String)
    class Fit(val mood: String, val label: String)

    val ALL = listOf(
        Scene("morning-walk", "Morning walk", "happy"), Scene("commute", "Commute", "happy"), Scene("workout", "Workout", "energetic"),
        Scene("focus", "Deep focus", "focus"), Scene("evening-chill", "Evening chill", "chill"),
        Scene("late-drive", "Late-night drive", "melancholy"), Scene("wind-down", "Wind down", "sleep"),
    )

    @Volatile private var guessAt = 0L
    @Volatile private var guessMood: String? = null

    private fun learned(c: Context): String? {
        val now = System.currentTimeMillis()
        if (now - guessAt > 20 * 60_000L) {
            guessAt = now
            val app = c.applicationContext
            Thread {
                val g = runCatching { JwMood.guess(app) }.getOrDefault(emptyList()).firstOrNull()?.takeIf { it.p >= 0.45 }
                guessMood = when (g?.mood?.id) {
                    "happy" -> "happy"; "energetic", "restless" -> "energetic"; "calm" -> "chill"; "focused" -> "focus"; "low" -> "melancholy"; else -> null
                }
            }.start()
        }
        return guessMood
    }

    /** The best-fitting mood now. Cheap to call; the mood-check-in guess is refreshed in the background. */
    fun fit(c: Context): Fit {
        learned(c)?.let { return Fit(it, "how you usually feel around now") }
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val night = h >= 22 || h < 5
        return when (JwActivity.current(c)) {
            "running", "cycling" -> Fit("energetic", "a workout")
            "driving" -> if (night) Fit("melancholy", "a late-night drive") else Fit("happy", "a drive")
            "walking" -> when { h in 5..10 -> Fit("happy", "a morning walk"); night -> Fit("chill", "a night walk"); else -> Fit("happy", "a walk") }
            else -> when {
                h in 5..8 -> Fit("chill", "an easy morning")
                h in 9..17 -> Fit("focus", "the working day")
                h in 18..21 -> Fit("chill", "an evening in")
                h >= 22 -> Fit("chill", "late evening")
                else -> Fit("sleep", "the small hours")
            }
        }
    }
}
