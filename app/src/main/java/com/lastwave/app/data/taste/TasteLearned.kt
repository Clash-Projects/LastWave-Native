package com.lastwave.app.data.taste

/** One thing the app has learned, in plain words. [entity] is "a:artist" / "g:genre" so it can be forgotten. */
data class LearnedItem(val name: String, val detail: String, val entity: String? = null)

data class DayLearned(val part: DayPart, val plays: Int, val genres: List<LearnedItem>, val artists: List<LearnedItem>)

data class ActivityLearned(val id: String, val label: String, val plays: Int, val genres: List<LearnedItem>, val artists: List<LearnedItem>)

/** Everything shown under Settings > Smart suggestions > What I've learned. */
data class Learned(
    val plays: Int,
    val days: Int,
    val ready: Boolean,
    val dayParts: List<DayLearned>,
    val activities: List<ActivityLearned>,
    val loved: List<LearnedItem>,
    val avoided: List<LearnedItem>,
    val returned: List<LearnedItem>,
    val categorySkips: List<LearnedItem>,
    val thumbsUp: Int,
    val thumbsDown: Int,
    val forgotten: List<String>,
)

internal fun pretty(entity: String, rawGenre: (String) -> String): String {
    val name = entity.substring(2)
    return if (entity.startsWith("g:")) rawGenre(name) else name.split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
}
