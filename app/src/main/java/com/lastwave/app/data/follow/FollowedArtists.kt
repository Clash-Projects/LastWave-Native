package com.lastwave.app.data.follow

import android.content.Context
import com.lastwave.app.data.jellyfin.JellyConnectivity
import com.lastwave.app.data.jellyfin.JellyfinRepository
import com.lastwave.app.data.jellyfin.JfItem
import com.lastwave.app.data.jellyfin.importer.ImportMatcher
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/** Artists you follow. Kept on the phone by name, so it works for artists that aren't on your server too. */
@Singleton
class FollowedArtists @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("jw_follow", Context.MODE_PRIVATE)
    private val _names = MutableStateFlow(load())
    val names: StateFlow<List<String>> = _names.asStateFlow()

    private fun load(): List<String> = runCatching {
        val a = JSONArray(prefs.getString("names", "[]"))
        (0 until a.length()).map { a.getString(it) }
    }.getOrDefault(emptyList())

    private fun save(list: List<String>) {
        prefs.edit().putString("names", JSONArray(list).toString()).apply()
        _names.value = list
    }

    private fun key(name: String) = ImportMatcher.norm(name)
    fun isFollowing(name: String): Boolean = _names.value.any { key(it) == key(name) }

    fun follow(name: String) {
        val n = name.trim()
        if (n.isNotEmpty() && !isFollowing(n)) save(_names.value + n)
    }

    fun unfollow(name: String) = save(_names.value.filterNot { key(it) == key(name) })

    fun toggle(name: String) = if (isFollowing(name)) unfollow(name) else follow(name)
}

/** Where each followed artist is: found on your server (remembered, so it still shows offline) or only online. */
@Singleton
class FollowedOnServer @Inject constructor(
    @ApplicationContext context: Context,
    private val followed: FollowedArtists,
    private val repository: JellyfinRepository,
    private val connectivity: JellyConnectivity,
    private val snapshot: com.lastwave.app.data.jellyfin.LibrarySnapshot,
) {
    private val prefs = context.getSharedPreferences("jw_follow_server", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** key -> the server artist, or null when the server was asked and doesn't have them. */
    private val _found = MutableStateFlow(loadAll())
    val found: StateFlow<Map<String, JfItem?>> = _found.asStateFlow()

    private fun loadAll(): Map<String, JfItem?> = runCatching {
        val o = JSONObject(prefs.getString("found", "{}"))
        o.keys().asSequence().associateWith { k ->
            val v = o.optString(k)
            if (v.isBlank()) null else runCatching { json.decodeFromString(JfItem.serializer(), v) }.getOrNull()
        }
    }.getOrDefault(emptyMap())

    private fun persist(map: Map<String, JfItem?>) {
        val o = JSONObject()
        map.forEach { (k, v) -> o.put(k, if (v == null) "" else json.encodeToString(JfItem.serializer(), v)) }
        prefs.edit().putString("found", o.toString()).apply()
    }

    fun key(name: String) = ImportMatcher.norm(name)

    /** Asks the server about any followed artist not checked yet (or re-checks the ones not found). */
    fun refresh() {
        if (!connectivity.online.value) {
            // No server: match against the saved copy of the library instead.
            if (!snapshot.hasData) return
            var map = _found.value
            for (name in followed.names.value) {
                val k = key(name)
                if (map[k] == null) snapshot.findArtist(name)?.let { map = map + (k to it) }
            }
            _found.update { map }
            return
        }
        scope.launch {
            var map = _found.value
            for (name in followed.names.value) {
                val k = key(name)
                if (map.containsKey(k) && map[k] != null) continue
                val res = runCatching { repository.findArtist(name) }
                if (res.isFailure) return@launch
                map = map + (k to res.getOrNull())
            }
            _found.update { map }
            persist(map)
        }
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface FollowEntry {
    fun followed(): FollowedArtists
    fun onServer(): FollowedOnServer
    fun releases(): NewReleases
    fun snapshot(): com.lastwave.app.data.jellyfin.LibrarySnapshot
    fun downloads(): com.lastwave.app.data.jellyfin.download.JellyDownloads
}

fun followEntry(context: Context): FollowEntry =
    EntryPointAccessors.fromApplication(context.applicationContext, FollowEntry::class.java)
