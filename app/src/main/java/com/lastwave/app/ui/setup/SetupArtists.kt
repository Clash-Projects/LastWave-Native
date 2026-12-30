package com.lastwave.app.ui.setup

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.music.YouTubeMusicEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Genre key (also the search term) to the artists offered for it; the first one fronts its card. */
internal val GenreArtists = linkedMapOf(
    "Pop" to listOf("Taylor Swift", "Harry Styles", "Ariana Grande", "Olivia Rodrigo", "Sabrina Carpenter"),
    "Rock" to listOf("Queen", "Linkin Park", "Arctic Monkeys", "Nirvana", "Imagine Dragons"),
    "Hip-hop" to listOf("Kendrick Lamar", "Drake", "Eminem", "Travis Scott", "J. Cole"),
    "R&B" to listOf("SZA", "Frank Ocean", "Beyoncé", "Daniel Caesar", "Rihanna"),
    "Jazz" to listOf("Miles Davis", "Frank Sinatra", "Norah Jones", "Louis Armstrong", "Laufey"),
    "Indie" to listOf("Tame Impala", "Lana Del Rey", "The Neighbourhood", "Cigarettes After Sex", "Mitski"),
    "Electronic" to listOf("Daft Punk", "Calvin Harris", "Avicii", "David Guetta", "Fred again.."),
    "Metal" to listOf("Metallica", "Iron Maiden", "Slipknot", "System Of A Down"),
    "Classical" to listOf("Ludovico Einaudi", "Ludwig van Beethoven", "Mozart", "Max Richter"),
    "Bollywood" to listOf("Arijit Singh", "Shreya Ghoshal", "Pritam", "A. R. Rahman", "Atif Aslam"),
    "K-pop" to listOf("BTS", "BLACKPINK", "Stray Kids", "NewJeans", "TWICE"),
    "Folk" to listOf("Noah Kahan", "Bob Dylan", "The Lumineers", "Hozier"),
)

/** Song style (also the search term) to the artist whose photo fronts its card. */
internal val MoodArtists = linkedMapOf(
    "Acoustic" to "Ed Sheeran",
    "Upbeat" to "Dua Lipa",
    "Chill" to "Joji",
    "Instrumental" to "Hans Zimmer",
    "Romantic" to "Shreya Ghoshal",
    "Live" to "Coldplay",
)

private val PopularArtists = listOf(
    "Taylor Swift", "The Weeknd", "Arijit Singh", "Drake", "Billie Eilish", "Bad Bunny", "BTS", "Ed Sheeran",
    "Ariana Grande", "Coldplay", "Dua Lipa", "Kendrick Lamar", "Sabrina Carpenter", "Karan Aujla", "Eminem",
    "Rihanna", "Bruno Mars", "Post Malone", "SZA", "Imagine Dragons", "Diljit Dosanjh", "Lana Del Rey",
    "Karol G", "BLACKPINK",
)

/** Artists from the chosen genres first, taking turns, then the worldwide favourites. */
internal fun suggestedArtists(genres: Set<String>): List<String> {
    val chosen = genres.sorted().map { GenreArtists[it].orEmpty() }
    val mixed = (0 until (chosen.maxOfOrNull { it.size } ?: 0)).flatMap { i -> chosen.mapNotNull { it.getOrNull(i) } }
    return (mixed + PopularArtists).distinct().take(30)
}

private val ThumbSize = Regex("""=w\d+-h\d+""")

/** Artist photos and search from YouTube Music; works signed out. */
@HiltViewModel
class SetupArtistsViewModel @Inject constructor(private val innerTube: InnerTubeMusicApi) : ViewModel() {
    val photos = mutableStateMapOf<String, String>()
    var query by mutableStateOf("")
        private set
    var results by mutableStateOf<List<String>?>(null)
        private set
    var failed by mutableStateOf(false)
        private set
    var attempt by mutableStateOf(0)
        private set

    private val gate = Semaphore(4)
    private val pending = mutableSetOf<String>()
    private var search: Job? = null

    fun load(name: String) {
        if (name in photos || !pending.add(name)) return
        viewModelScope.launch {
            try {
                val found = gate.withPermit { find(name, 5) }
                if (found.isEmpty()) failed = true
                // Localised results may not spell the name the same way; the top hit is still the artist.
                else (found.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: found.first()).let { remember(name, it) }
            } finally {
                pending.remove(name)
            }
        }
    }

    fun search(text: String) {
        query = text.take(60)
        search?.cancel()
        results = null
        failed = false
        if (query.isBlank()) return
        search = viewModelScope.launch {
            delay(300)
            val found = find(query, 18)
            found.forEach { remember(it.name, it) }
            failed = found.isEmpty()
            results = found.map { it.name }.distinct()
        }
    }

    fun retry() {
        failed = false
        attempt++
        if (query.isNotBlank()) search(query)
    }

    private suspend fun find(text: String, limit: Int): List<YouTubeMusicEntity> =
        runCatching { innerTube.searchArtists(text, limit) }
            .onFailure { currentCoroutineContext().ensureActive() }
            .getOrDefault(emptyList())

    private fun remember(name: String, artist: YouTubeMusicEntity) {
        artist.artworkUrl?.let { photos[name] = it.replace(ThumbSize, "=w400-h400") }
    }
}
