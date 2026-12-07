package com.lastwave.app.data.stats

import android.content.Context
import com.lastwave.app.data.listenbrainz.ListenBrainzClient
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * One timestamped list of every play, shared by Home's Stats page and the Listening Stats page so
 * their numbers agree. Filled two ways: the app records each play itself ([record]), and when
 * ListenBrainz is connected [sync] pulls your listens from there (other devices, history from before
 * this install). Duplicates (same second, artist and title) collapse.
 */
@Singleton
class PlayHistory @Inject constructor(
    @ApplicationContext private val context: Context,
    private val lb: ListenBrainzClient,
) {
    data class Play(val ts: Long, val artist: String, val title: String, val album: String?, val cover: String?)

    private val file = File(context.filesDir, "jw-stats/plays.jsonl")
    private val prefs = context.getSharedPreferences("jw_stats", Context.MODE_PRIVATE)
    private val lock = Any()
    private val syncMutex = Mutex()
    private var plays: ArrayList<Play>? = null
    private var seen = HashSet<String>()
    @Volatile private var lastSyncAt = 0L
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)

    /** Starts a sync that outlives the screen that asked for it; await it (with a timeout) if you want to wait. */
    fun syncAsync(force: Boolean = false): kotlinx.coroutines.Deferred<Boolean> = scope.async { runCatching { sync(force) }.getOrDefault(false) }

    private fun key(p: Play) = "${p.ts / 1000}|${p.artist.trim().lowercase(Locale.ROOT)}|${p.title.trim().lowercase(Locale.ROOT)}"

    private fun loadLocked(): ArrayList<Play> {
        plays?.let { return it }
        val out = ArrayList<Play>()
        runCatching {
            if (file.exists()) file.forEachLine { line ->
                runCatching {
                    val o = JSONObject(line)
                    out += Play(o.getLong("t"), o.getString("a"), o.getString("n"), o.optString("b").takeIf { it.isNotBlank() }, o.optString("c").takeIf { it.isNotBlank() })
                }
            }
        }
        seen = HashSet(out.map(::key))
        plays = out
        return out
    }

    /** Every known play, newest first. */
    fun all(): List<Play> = synchronized(lock) { loadLocked().sortedByDescending { it.ts } }

    fun since(ms: Long): List<Play> = all().filter { it.ts >= ms }

    fun addAll(list: List<Play>): Int = synchronized(lock) {
        val mem = loadLocked()
        val fresh = list.filter { it.artist.isNotBlank() && it.title.isNotBlank() && seen.add(key(it)) }
        if (fresh.isEmpty()) return 0
        mem += fresh
        runCatching {
            file.parentFile?.mkdirs()
            file.appendText(fresh.joinToString("") { p ->
                JSONObject().put("t", p.ts).put("a", p.artist).put("n", p.title).put("b", p.album.orEmpty()).put("c", p.cover.orEmpty()).toString() + "\n"
            })
        }
        fresh.size
    }

    /** The app's own record of a play (called when a play is scrobbled). */
    fun record(artist: String, title: String, album: String?, tsSec: Long) {
        addAll(listOf(Play(tsSec * 1000, artist, title, album, null)))
    }

    /** All-time play count: ListenBrainz's own total when connected (the history here may be capped), else what's logged. */
    suspend fun totalPlays(): Long {
        val n = if (lb.user.value != null) lb.listenCount() else null
        return maxOf(n ?: 0L, all().size.toLong())
    }

    /** Pulls new ListenBrainz listens (a capped number of pages the first time). No-op when not connected. */
    suspend fun sync(force: Boolean = false): Boolean = syncMutex.withLock {
        if (lb.user.value == null) return@withLock false
        val now = System.currentTimeMillis()
        if (!force && now - lastSyncAt < 60_000L) return@withLock true
        withContext(Dispatchers.IO) {
            val known = prefs.getLong("lb_latest", 0L)
            var before: Long? = null
            var newest = known
            var pages = 0
            while (pages < MAX_PAGES) {
                val page = lb.listensBefore(before) ?: return@withContext false
                if (page.isEmpty()) break
                val fresh = page.filter { it.ts > known }
                addAll(fresh.map { Play(it.ts * 1000, it.artist, it.title, it.album, it.cover) })
                newest = maxOf(newest, page.maxOf { it.ts })
                if (fresh.size < page.size) break
                before = page.minOf { it.ts }
                pages++
                delay(400)
            }
            prefs.edit().putLong("lb_latest", newest).apply()
            lastSyncAt = System.currentTimeMillis()
            true
        }
    }

    private companion object { const val MAX_PAGES = 30 }
}
