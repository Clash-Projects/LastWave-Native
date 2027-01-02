package com.lastwave.app.data.ytmusic

import android.util.Log
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.generate.distinctSongs
import com.lastwave.app.data.generate.youtubeVideoIdOrNull
import com.lastwave.app.data.generate.isLocalFile
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.music.YtOwnedPlaylist
import com.lastwave.app.data.playlist.PlaylistImportManager
import com.lastwave.app.data.playlist.PlaylistRepository
import com.lastwave.app.data.playlist.SavedPlaylist
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import com.lastwave.app.util.AppVisibility
import javax.inject.Inject
import javax.inject.Singleton

sealed interface YtSyncState {
    /** Connected + enabled, waiting for the next change/interval. */
    data object Idle : YtSyncState

    data class Running(val current: Int, val total: Int, val label: String) : YtSyncState

    data class Completed(
        val atMillis: Long,
        val syncedPlaylists: Int,
        val failedPlaylists: Int,
        val unmatchedTracks: Int,
    ) : YtSyncState

    data class Failed(val message: String) : YtSyncState
}

/**
 * Keeps every LastWave playlist mirrored to the user's YouTube Music account
 * ("sync here → there, 24/7") — including the built-in Liked Songs, which
 * syncs as its own private "Liked Songs" mirror. Importing FROM YT Music
 * stays selective — the user picks which playlists to import — but everything
 * saved in LastWave is pushed up automatically.
 *
 * Reconcile model (idempotent full-diff per playlist — safe to run any number
 * of times, on any trigger):
 *   1. Ensure a remote counterpart exists (mapping table in DataStore;
 *      created PRIVATE so nothing goes public without consent).
 *   2. Match each local track to a videoId via InnerTube search (cached).
 *   3. Read back the owned playlist with setVideoIds.
 *   4. Remove entries no longer desired; append missing ones (batched ≤50).
 *   5. Rename the remote when the local title changed.
 * Local deletions propagate too: orphaned mappings delete their remote.
 *
 * Triggers: app start, every playlist mutation (debounced), and a periodic
 * timer — single-flight mutex keeps overlapping runs harmless.
 */
@Singleton
class YtMusicSyncManager @Inject constructor(
    private val playlistRepository: PlaylistRepository,
    private val innerTube: InnerTubeMusicApi,
    private val ytAuth: YtMusicAuthManager,
    private val preferences: YtMusicPreferences,
    private val libraryManager: YtMusicLibraryManager,
    private val applicationScope: CoroutineScope,
) {
    private val _state = MutableStateFlow<YtSyncState>(YtSyncState.Idle)
    val state: StateFlow<YtSyncState> = _state.asStateFlow()

    private val negativeMatchCache = ConcurrentHashMap<String, Long>()
    @Volatile private var started = false
    @Volatile private var sessionExpired = false

    fun start() {
        if (started) return
        started = true

        // Every playlist mutation eventually mirrors up. Debounced so bulk
        // operations (imports, restores) produce ONE sync pass, not hundreds.
        applicationScope.launch {
            playlistRepository.changes
                .debounce(DEBOUNCE_MS)
                .collect { runCatching { syncNow("change") } }
        }

        // Startup + heartbeat only while a screen is shown: each pass loads
        // WebView's CookieManager and reconciles the library, and running it
        // every minute in a UI-less background process got LastWave killed
        // for "excessive cpu" (diagnostics, LG L-51A, reason 9).
        applicationScope.launch {
            delay(INITIAL_DELAY_MS)
            if (AppVisibility.isVisible) runCatching { syncNow("startup") }
        }

        // Standing heartbeat — catches anything missed while offline and
        // repairs drift made directly in YT Music's own apps.
        applicationScope.launch {
            while (true) {
                delay(PERIODIC_INTERVAL_MS)
                if (AppVisibility.isVisible) runCatching { syncNow("periodic") }
            }
        }
    }

    /**
     * One full reconcile pass. Returns false when skipped (not connected /
     * sync disabled / already running) or when it failed outright.
     */
    suspend fun syncNow(reason: String = "manual"): Boolean = preferences.playlistSyncMutex.withLock {
        val conn = ytAuth.connection.value
        if (!conn.isConnected) {
            sessionExpired = false
            _state.value = YtSyncState.Idle
            return false
        }
        if (!preferences.isSyncActive()) {
            _state.value = YtSyncState.Idle
            return false
        }

        // Proactively refresh credentials from system CookieManager if available or expired
        if (sessionExpired) {
            val refreshed = ytAuth.refreshCookiesFromCookieManager()
            if (!refreshed) {
                _state.value = YtSyncState.Failed("YouTube Music session expired. Please sign in again.")
                return false
            }
            sessionExpired = false
        } else {
            ytAuth.refreshCookiesFromCookieManager()
        }

        try {
            // Liked Songs included: it mirrors as a private "Liked Songs"
            // playlist. Selective-sync users opt in via the sync picker.
            // "Local songs" holds files from this device only; never mirrored.
            val allPlaylists = playlistRepository.getAll()
                .filterNot { it.remotePlaylistId != null }
                .filterNot { it.mode == com.lastwave.app.data.playlist.LOCAL_SONGS_MODE }
                // The account's "Liked Music" is where this app's likes already go: the
                // direct like marks the song there. Mirroring the local list as well
                // would leave the account with two copies of the same likes, and would
                // rewrite every one of them on every pass.
                .filterNot { it.mode == com.lastwave.app.data.playlist.LIKED_SONGS_MODE }
            val syncedIds = preferences.syncedPlaylistIds.first()
            val playlists = if (syncedIds != null) allPlaylists.filter { it.id in syncedIds } else allPlaylists

            // Deletion propagation runs before the empty check: deleting the
            // LAST synced playlist used to return early and leave its remote
            // mirror (and mapping) behind forever.
            val mappings = preferences.mappings().toMutableMap()
            deleteOrphanedMirrors(mappings, liveIds = allPlaylists.mapTo(mutableSetOf()) { it.id })

            if (playlists.isEmpty()) {
                _state.value = YtSyncState.Completed(System.currentTimeMillis(), 0, 0, 0)
                preferences.setLastSyncAt(System.currentTimeMillis())
                libraryManager.refresh()
                return true
            }

            var unmatchedTotal = 0
            var failed = 0
            var authFailure = false
            playlists.forEachIndexed { index, playlist ->
                if (authFailure) return@forEachIndexed
                _state.value = YtSyncState.Running(index + 1, playlists.size, playlist.title)
                try {
                    unmatchedTotal += reconcile(playlist, mappings)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failed++
                    Log.w(TAG, "YT sync failed for \"${playlist.title}\"", e)
                    if (e.isAuthError() || e.cause?.isAuthError() == true) authFailure = true
                }
                delay(WRITE_PACE_MS)
            }

            if (authFailure) {
                val recovered = ytAuth.refreshCookiesFromCookieManager()
                if (!recovered) {
                    sessionExpired = true
                    _state.value = YtSyncState.Failed("YouTube Music session expired. Please sign in again.")
                    return false
                }
            }

            val now = System.currentTimeMillis()
            preferences.setLastSyncAt(now)
            _state.value = YtSyncState.Completed(now, playlists.size - failed, failed, unmatchedTotal)
            libraryManager.refresh()
            Log.d(TAG, "YT sync ($reason): ${playlists.size - failed}/${playlists.size} ok, $unmatchedTotal unmatched")
            return true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "YT sync pass failed", e)
            _state.value = YtSyncState.Failed(e.message ?: "Sync failed")
            return false
        }
    }

    /**
     * Reconciles one playlist against its remote mirror; returns unmatched track count.
     *
     * The account's liked list is not read back.
     *
     * It is the account's own list, and the app shows it as it is - streamed from
     * YouTube when it is opened, the same way YouTube Music shows it. Merging it
     * into this app's own list would mean paging through every song the account has
     * ever liked, keeping a second copy of all of them, and never dropping the ones
     * that go away on the other side.
     */
    private suspend fun reconcile(playlist: SavedPlaylist, allMappings: MutableMap<Long, YtPlaylistMapping>): Int {
        var mapping = allMappings[playlist.id]
        var remoteId = mapping?.remotePlaylistId

        var remote: YtOwnedPlaylist? = null
        if (remoteId != null) {
            try {
                remote = innerTube.fetchOwnedPlaylist(remoteId)
            } catch (e: InnerTubeMusicApi.InnerTubeHttpException) {
                if (e.responseCode == 404) {
                    Log.w(TAG, "Linked remote playlist $remoteId for \"${playlist.title}\" was deleted on YouTube; recreating mirror")
                    remoteId = null
                    mapping = null
                    allMappings.remove(playlist.id)
                    preferences.setMappings(allMappings)
                } else {
                    throw e
                }
            }
            if (remoteId != null && remote == null) {
                // fetchOwnedPlaylist() answers null for "deleted", "private",
                // AND "network/rate-limit failure" alike — it swallows the
                // HTTP exception internally. Recreating on that null (the old
                // fetchPlaylist() double-check returned null on a flaky
                // connection too) orphaned the user's real remote playlist
                // and stacked a duplicate mirror, once per flaky pass. An
                // unreadable remote is not a deleted one: skip this pass and
                // retry when the read succeeds.
                throw IllegalStateException("Could not read linked YouTube Music playlist: $remoteId; retrying next pass")
            }
        }
        var mutatedRemote = false
        // True when this pass linked an already-existing remote instead of
        // creating one: neither side is authoritative yet, so merge both.
        var adoptedExisting = false
        if (remoteId == null) {
            // Never stack a second mirror. A create that timed out client-side
            // has usually succeeded on YouTube; creating again on every
            // periodic pass is what filled accounts with copies of the same
            // playlist. Link an unlinked same-title remote first, and re-check
            // after a failed create before giving up.
            val adopted = findUnlinkedRemote(playlist.title, allMappings, refreshFirst = false)
            remoteId = adopted
                ?: innerTube.createRemotePlaylist(playlist.title)
                ?: findUnlinkedRemote(playlist.title, allMappings, refreshFirst = true)
                ?: throw IllegalStateException("Could not create YouTube Music playlist")
            adoptedExisting = adopted != null
            mapping = YtPlaylistMapping(remoteId, playlist.title)
            allMappings[playlist.id] = mapping
            preferences.setMappings(allMappings)
            mutatedRemote = true
        } else if (remoteId != null && mapping?.remoteTitle != playlist.title && playlist.title.isNotBlank()) {
            innerTube.renameRemotePlaylist(remoteId, playlist.title)
            mapping = (mapping ?: YtPlaylistMapping(remoteId, "")).copy(remoteTitle = playlist.title)
            allMappings[playlist.id] = mapping
            preferences.setMappings(allMappings)
        }
        remoteId ?: throw IllegalStateException("Unreachable")

        // Resolve every local track to a videoId (order-preserving).
        // Bounded parallel matching: a 200-track playlist used to chain up to
        // 200 sequential InnerTube searches (~2.5s cap each) while holding the
        // single sync mutex; six-way parallelism cuts that ~6x with identical
        // results.
        if (negativeMatchCache.size > MAX_NEGATIVE_CACHE_ENTRIES) {
            val t = System.currentTimeMillis()
            negativeMatchCache.entries.removeIf { it.value < t }
        }
        val now = System.currentTimeMillis()
        val matchLimiter = Semaphore(MATCH_CONCURRENCY)
        val resolvedVideoIds = coroutineScope {
            playlist.tracks.map { track ->
                async {
                    track.youtubeVideoIdOrNull()?.let { return@async it }
                    // Imported files stay local-only (no fuzzy YouTube match).
                    if (track.isLocalFile()) return@async null
                    matchLimiter.withPermit {
                        val cacheKey = track.key
                        val negativeUntil = negativeMatchCache[cacheKey] ?: 0L
                        if (now < negativeUntil) {
                            null
                        } else {
                            innerTube.findBestMatchOrNull(track.name, track.artist)?.videoId.also { resolved ->
                                if (resolved == null) negativeMatchCache[cacheKey] = now + NEGATIVE_MATCH_TTL_MS
                                else negativeMatchCache.remove(cacheKey)
                            }
                        }
                    }
                }
            }.awaitAll()
        }
        val desiredVideoIds = mutableListOf<String>()
        var unmatched = 0
        resolvedVideoIds.forEachIndexed { index, videoId ->
            if (videoId != null) desiredVideoIds += videoId
            else if (!playlist.tracks[index].isLocalFile()) unmatched++
        }
        // Push guard: only tracks carrying an explicit YouTube identity
        // (watch URL / bare videoId on the track itself) may be uploaded to
        // the user's YouTube playlist. Fuzzy search guesses stay local-only:
        // pushing a guess is how songs the user never added end up in their
        // YouTube playlist. Unresolvable tracks already count as unmatched;
        // fuzzy-but-unpushable ids are counted too so the report stays honest.
        val exactVideoIds = playlist.tracks.mapNotNull { it.youtubeVideoIdOrNull() }.toSet()

        // Fresh read-back only when we mutated the remote this pass (create /
        // rename); otherwise the top verification fetch is already current.
        val currentRemote = if (mutatedRemote) {
            innerTube.fetchOwnedPlaylist(remoteId)
        } else {
            remote
        } ?: innerTube.fetchOwnedPlaylist(remoteId)
        ?: throw IllegalStateException("Could not read complete YouTube Music playlist")
        if (!currentRemote.complete) {
            // A truncated remote view (a continuation page failed) makes present
            // tracks look "removed remotely" and they would be deleted. Abort this
            // pass and retry next time when a complete read succeeds.
            throw IllegalStateException("YouTube Music playlist read was incomplete; retrying")
        }
        val remoteItems = currentRemote.items
        val remoteVideoIds = remoteItems.map { it.videoId }
        val baseline = mapping?.lastSyncedVideoIds.orEmpty().toSet()
        val localSet = desiredVideoIds.toSet()
        val remoteSet = remoteVideoIds.toSet()

        // Three-way merge against the previous successful baseline. Additions
        // from either app flow to the other; a removal on either side remains
        // a removal instead of being resurrected by the unchanged copy.
        val removedLocally = baseline - localSet
        val removedRemotely = baseline - remoteSet
        val finalSet = if (adoptedExisting) {
            // Linking a pre-existing remote: keep everything on both sides so
            // adopting a same-title playlist can never delete its songs.
            localSet + remoteSet
        } else if (baseline.isEmpty()) {
            // A newly linked mirror has no shared history yet; LastWave is
            // authoritative for that first pass so stale remote entries do
            // not get imported as random local songs.
            localSet
        } else {
            (baseline - removedLocally - removedRemotely) +
                (localSet - baseline) + (remoteSet - baseline)
        }
        // Distinct: a duplicated videoId locally must collapse to one entry —
        // otherwise the duplicate is pushed to YouTube and amplified remote.
        val finalVideoIds = buildList {
            desiredVideoIds.filterTo(this) { it in finalSet }
            remoteVideoIds.filterTo(this) { it in finalSet && it !in this }
        }.distinct()

        val toRemove = remoteItems
            .filter { it.videoId !in finalSet }
            .map { item ->
                checkNotNull(item.setVideoId) { "Missing YouTube Music removal token" } to item.videoId
            }
        val toAdd = finalVideoIds.filter { it !in remoteSet && it in exactVideoIds }
        unmatched += finalVideoIds.count { it !in remoteSet && it !in exactVideoIds }
        // Only ids that are (or will be, after this pass) actually on the remote
        // may enter the baseline. Fuzzy/unpushable ids stay out, otherwise they
        // are remembered as "synced" while absent from the remote and get read
        // as remote removals on the next pass — deleting the local original.
        val recordedBaseline = run {
            val onRemote = remoteSet + toAdd
            finalVideoIds.filter { it in onRemote }
        }

        if (toRemove.isNotEmpty()) {
            check(innerTube.removeVideosFromRemotePlaylist(remoteId, toRemove)) {
                "YouTube Music rejected playlist removals"
            }
        }
        if (toAdd.isNotEmpty()) {
            check(innerTube.addVideosToRemotePlaylist(remoteId, toAdd)) {
                "YouTube Music rejected playlist additions"
            }
        }

        // Pull account-side additions/removals into the local copy. Unmatched
        // local tracks are preserved because they have no reliable video ID.
        if (finalVideoIds != desiredVideoIds) {
            val remoteMetadata = checkNotNull(innerTube.fetchPlaylist(remoteId)) {
                "Could not read YouTube Music track metadata"
            }.tracks
                .associateBy { it.videoId }
            val localByVideoId = resolvedVideoIds.mapIndexedNotNull { index, videoId ->
                videoId?.let { it to playlist.tracks[index] }
            }.toMap()
            // Keys of songs already represented with a KEPT resolved videoId. A
            // videoId-less local copy with the same key is the classic
            // heart-like (Qobuz/local, url="") vs YT-copy duplicate — drop it
            // here so the merge heals instead of preserving both copies.
            // (Only kept videoIds count: a removed copy must not swallow the
            // surviving videoId-less original.)
            val resolvedKeys = localByVideoId
                .filterKeys { it in finalSet }
                .values.mapTo(mutableSetOf()) { it.key }
            val localTracks = buildList {
                val seenVideoIds = mutableSetOf<String>()
                playlist.tracks.forEachIndexed { index, track ->
                    val videoId = resolvedVideoIds[index]
                    if (videoId == null) {
                        // An imported file is never a duplicate of its YouTube copy.
                        if (track.isLocalFile() || track.key !in resolvedKeys) add(track)
                    } else if (videoId in finalSet && seenVideoIds.add(videoId)) {
                        // The merge resolved this row's id: stamp it so the
                        // persisted copy plays directly instead of searching.
                        add(
                            if (track.youtubeVideoIdOrNull() == null) {
                                track.copy(url = "https://music.youtube.com/watch?v=$videoId")
                            } else {
                                track
                            },
                        )
                    }
                }
            }
            // Appending every remote addition made old songs look newer than
            // the latest local add. Keep each beside its preceding remote row.
            val additionsAfter = mutableMapOf<String?, MutableList<GeneratedTrack>>()
            var previousVideoId: String? = null
            remoteVideoIds.distinct().filter { it in finalSet }.forEach { videoId ->
                if (videoId in localByVideoId) {
                    previousVideoId = videoId
                } else {
                    additionsAfter.getOrPut(previousVideoId) { mutableListOf() }
                        .add(checkNotNull(remoteMetadata[videoId]?.toGeneratedTrack()) { "Missing YouTube Music track metadata" })
                }
            }
            // An earlier insertion must not let a remote duplicate displace
            // an existing local song or device file.
            val keptTracks = (localTracks + additionsAfter.values.flatten()).distinctSongs().toSet()
            additionsAfter.values.forEach { it.retainAll(keptTracks) }
            val mergedTracks = buildList {
                addAll(additionsAfter[null].orEmpty())
                localTracks.forEach { track ->
                    add(track)
                    track.youtubeVideoIdOrNull()?.let { addAll(additionsAfter[it].orEmpty()) }
                }
            }.distinctSongs()
            checkNotNull(playlistRepository.replaceTracksForSync(playlist.id, mergedTracks, playlist.tracks)) {
                "Playlist changed during sync; retry on the next pass"
            }
        }

        allMappings[playlist.id] = (allMappings[playlist.id] ?: YtPlaylistMapping(remoteId, playlist.title))
            .copy(
                remoteTitle = playlist.title,
                lastSyncAtMillis = now,
                lastSyncedVideoIds = recordedBaseline,
            )
        preferences.setMappings(allMappings)
        return unmatched
    }

    /**
     * Mappings whose local playlist vanished mean "deleted in LastWave":
     * delete the remote mirror too. Persists once for all removals.
     */
    private suspend fun deleteOrphanedMirrors(mappings: MutableMap<Long, YtPlaylistMapping>, liveIds: Set<Long>) {
        val orphans = mappings.keys.filterNot { it in liveIds }
        if (orphans.isEmpty()) return
        for (orphanId in orphans) {
            val removed = mappings.remove(orphanId) ?: continue
            if (removed.deleteRemoteWithLocal) {
                runCatching { innerTube.deleteRemotePlaylist(removed.remotePlaylistId) }
                    .onFailure { Log.w(TAG, "Orphan remote delete failed (${removed.remotePlaylistId})", it) }
            }
        }
        preferences.setMappings(mappings)
    }

    /**
     * An account playlist titled like [title] that no local playlist is linked
     * to yet (the account's Liked Music never qualifies), or null.
     */
    private suspend fun findUnlinkedRemote(
        title: String,
        mappings: Map<Long, YtPlaylistMapping>,
        refreshFirst: Boolean,
    ): String? {
        if (refreshFirst || libraryManager.accountPlaylists.value.isEmpty()) {
            runCatching { libraryManager.refresh() }
        }
        val wanted = remoteTitleOf(title)
        val linked = mappings.values.mapTo(mutableSetOf()) { it.remotePlaylistId.removePrefix("VL") }
        return libraryManager.accountPlaylists.value
            .asSequence()
            .map { it.id.removePrefix("VL") to it.title }
            .filterNot { (id, _) -> id in linked || PlaylistImportManager.isYtLikedId(id) }
            .firstOrNull { (_, remoteTitle) -> remoteTitle.trim().equals(wanted, ignoreCase = true) }
            ?.first
    }

    /** The title YouTube stores for [title] (same cleanup as createRemotePlaylist). */
    private fun remoteTitleOf(title: String): String =
        title.replace("<", "(").replace(">", ")").take(150).ifBlank { "LastWave Playlist" }.trim()

    private fun Throwable.isAuthError(): Boolean =
        this is InnerTubeMusicApi.InnerTubeHttpException && (responseCode == 401 || responseCode == 403)

    private companion object {
        const val TAG = "YtMusicSyncManager"
        const val DEBOUNCE_MS = 750L
        const val INITIAL_DELAY_MS = 2_000L
  const val PERIODIC_INTERVAL_MS = 60_000L
  const val WRITE_PACE_MS = 350L
        const val NEGATIVE_MATCH_TTL_MS = 6 * 60 * 60_000L
        const val MATCH_CONCURRENCY = 6
        const val MAX_NEGATIVE_CACHE_ENTRIES = 2048
    }
}
