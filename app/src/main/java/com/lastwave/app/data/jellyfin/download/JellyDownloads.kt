package com.lastwave.app.data.jellyfin.download

import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.lastwave.app.data.jellyfin.JellyfinApi
import com.lastwave.app.data.jellyfin.JellyfinException
import com.lastwave.app.data.jellyfin.JellyfinSession
import com.lastwave.app.data.jellyfin.JellyfinSessionStore
import com.lastwave.app.data.jellyfin.JfItem
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

const val COLLECTION_ALBUM = "album"
const val COLLECTION_PLAYLIST = "playlist"

/**
 * Offline copies of Jellyfin albums and playlists.
 *
 * Every song is stored once, at `<Music>/JellyWave/<Album artist>/<Album>/<NN - Title>.<ext>`, and
 * albums/playlists only point at songs, so a song in an album and a playlist is never stored twice.
 * A song's file is deleted only when no downloaded album or playlist still uses it.
 *
 * Files go in the app's own storage, so they stay out of the Local files tab. They are removed if the
 * app is uninstalled.
 */
@Singleton
class JellyDownloads @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: JellyDownloadDao,
    private val api: JellyfinApi,
    private val store: JellyfinSessionStore,
    private val lyrics: com.lastwave.app.data.jellyfin.JellyLyrics,
    private val tdm: com.lastwave.app.data.download.TrackDownloadManager,
    private val savedPlaylists: com.lastwave.app.data.local.db.SavedPlaylistDao,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val collections: Flow<List<JfCollectionEntity>> = dao.collections()
    val progress: Flow<Map<String, CollectionProgress>> = dao.progress().map { list -> list.associateBy { it.collectionId } }

    private val tracks: StateFlow<Map<String, JfTrackEntity>> = dao.allTracks()
        .map { list -> list.associateBy { it.itemId } }
        .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    /** Live byte progress (0..1) of songs being fetched right now. */
    private val live = kotlinx.coroutines.flow.MutableStateFlow<Map<String, Float>>(emptyMap())

    /** Per-song state for the little download indicators in track lists. */
    data class TrackDlState(val done: Boolean = false, val fraction: Float = 0f, val failed: Boolean = false)

    val trackStates: StateFlow<Map<String, TrackDlState>> =
        kotlinx.coroutines.flow.combine(tracks, live) { all, progress ->
            all.mapValues { (id, t) ->
                when (t.state) {
                    JF_STATE_DONE -> TrackDlState(done = true)
                    JF_STATE_FAILED -> TrackDlState(failed = true)
                    else -> TrackDlState(fraction = progress[id] ?: 0f)
                }
            }
        }.stateIn(scope, SharingStarted.Eagerly, emptyMap())

    init {
        // Pick up anything left unfinished when the app was closed.
        scope.launch { if (dao.pending().isNotEmpty()) enqueue() }
    }

    // ---- lookups used while mapping server items to playable songs (no I/O beyond File.exists) ----

    /** `file://` URI of a finished download, or null. */
    fun downloadedEntities(): List<JfTrackEntity> = tracks.value.values.filter { it.state == JF_STATE_DONE }

    fun localUri(itemId: String): String? {
        val t = tracks.value[itemId] ?: return null
        val path = t.filePath ?: return null
        if (t.state != JF_STATE_DONE) return null
        val f = File(path)
        return if (f.exists()) Uri.fromFile(f).toString() else null
    }

    /** Saved cover for an album or playlist id, or null. */
    fun localCover(id: String?): String? {
        if (id == null) return null
        val f = coverFile(id)
        return if (f.exists()) Uri.fromFile(f).toString() else null
    }

    suspend fun collection(id: String) = dao.collection(id)
    /** The "download on Wi-Fi only" setting. */
    suspend fun wifiOnly(): Boolean = store.currentWifiOnly()
    suspend fun tracksOf(id: String) = dao.tracksOf(id)

    // ---- storage layout ----

    private fun root() = File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir, "JellyWave")
    /** A new cover was uploaded: if a downloaded copy exists, replace it so the old one doesn't win after a restart. */
    fun replaceCover(id: String, bytes: ByteArray) {
        val f = coverFile(id)
        if (f.exists()) runCatching { f.writeBytes(bytes) }
    }

    private fun coverFile(id: String) = File(File(root(), ".covers"), "$id.jpg")

    /**
     * A playlist without a picture of its own (the server often has none) gets a 2x2 of its songs' album covers, saved once
     * beside the other covers so every place that shows the playlist's cover picks it up. Needs the album covers that
     * downloaded songs already saved, so it works offline and fills in on a later call if they aren't there yet.
     */
    suspend fun ensureCollectionCover(id: String) = withContext(Dispatchers.IO) {
        val dest = coverFile(id)
        if (dest.exists()) return@withContext
        runCatching {
            val bitmaps = dao.tracksOf(id).mapNotNull { it.albumId }.distinct()
                .mapNotNull { a -> coverFile(a).takeIf { it.exists() } }
                .mapNotNull { f -> android.graphics.BitmapFactory.decodeFile(f.path) }
                .take(4)
            if (bitmaps.isEmpty()) return@runCatching
            val size = 600
            val out = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(out)
            val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
            fun draw(b: android.graphics.Bitmap, l: Int, t: Int, r: Int, bt: Int) {
                // centre-crop to the cell
                val side = minOf(b.width, b.height)
                val src = android.graphics.Rect((b.width - side) / 2, (b.height - side) / 2, (b.width + side) / 2, (b.height + side) / 2)
                canvas.drawBitmap(b, src, android.graphics.Rect(l, t, r, bt), paint)
            }
            if (bitmaps.size < 4) {
                draw(bitmaps[0], 0, 0, size, size)
            } else {
                val h = size / 2
                draw(bitmaps[0], 0, 0, h, h); draw(bitmaps[1], h, 0, size, h)
                draw(bitmaps[2], 0, h, h, size); draw(bitmaps[3], h, h, size, size)
            }
            dest.parentFile?.mkdirs()
            dest.outputStream().use { out.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, it) }
            bitmaps.forEach { it.recycle() }; out.recycle()
        }
    }

    private fun safe(name: String?): String {
        val cleaned = (name ?: "").replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().trim('.')
        return cleaned.ifBlank { "Unknown" }.take(80)
    }

    internal fun trackFile(t: JfTrackEntity): File {
        val dir = File(File(root(), safe(t.albumArtist ?: t.artist)), safe(t.album))
        val number = "%02d".format(t.trackNumber ?: 0)
        return File(dir, "$number - ${safe(t.title)}.${t.container ?: "audio"}")
    }

    private fun extensionOf(item: JfItem): String? {
        val raw = item.mediaSources.firstOrNull()?.container?.substringBefore(',')?.lowercase() ?: return null
        return when (raw) {
            "mov", "mp4" -> "m4a"
            "matroska" -> "mka"
            "" -> null
            else -> raw
        }
    }

    // ---- collections ----

    private suspend fun requireSession(): JellyfinSession =
        store.current() ?: throw JellyfinException("Not signed in to Jellyfin")

    private suspend fun register(items: List<JfItem>, collectionId: String? = null) {
        val wantKbps = collectionId?.let { collectionQuality(it) } ?: store.currentDownloadKbps()
        items.forEach { item ->
            val existing = dao.track(item.id)
            val sourceKbps = item.mediaSources.firstOrNull()?.bitrate?.let { (it / 1000L).toInt() }
            // Only transcode when the original is bigger than the chosen quality.
            val transcode = if (wantKbps > 0 && (sourceKbps == null || sourceKbps > wantKbps)) wantKbps else 0
            if (existing == null) {
                dao.insertTrackIfAbsent(
                    JfTrackEntity(
                        itemId = item.id,
                        title = item.name.orEmpty().ifBlank { "Unknown track" },
                        artist = item.artists.joinToString(", ").ifBlank { item.albumArtist.orEmpty() }.ifBlank { "Unknown artist" },
                        albumArtist = item.albumArtist,
                        album = item.album,
                        albumId = item.albumId,
                        trackNumber = item.trackNumber,
                        durationMs = item.durationMs,
                        container = if (transcode > 0) "mp3" else extensionOf(item),
                        filePath = null,
                        sizeBytes = if (transcode > 0) 0L else item.mediaSources.firstOrNull()?.size ?: 0L,
                        state = JF_STATE_QUEUED,
                        transcodeKbps = transcode,
                    ),
                )
            } else if (existing.state == JF_STATE_FAILED) {
                dao.requeueFailed()
            }
        }
    }

    private suspend fun fetchItems(session: JellyfinSession, type: String, id: String): List<JfItem> =
        if (id == "liked-songs") api.favoriteTracks(session).items // the Liked songs page: your Jellyfin favourites
        else if (type == COLLECTION_PLAYLIST) api.playlistTracks(session, id).items else api.albumTracks(session, id).items

    /** Saves an album or playlist for offline use. Playlists start in "keep in sync" mode. */
    suspend fun download(item: JfItem, type: String, kbps: Int? = null) {
        val session = requireSession()
        if (kbps != null) setCollectionQuality(item.id, kbps)
        val items = fetchItems(session, type, item.id)
        register(items, item.id)
        val existing = dao.collection(item.id)
        // YouTube songs already added to this collection stay in it.
        val keepYt = ytIdsOf(item.id)
        dao.replaceCollection(
            JfCollectionEntity(
                id = item.id,
                type = type,
                name = item.name.orEmpty(),
                subtitle = item.albumArtist,
                autoSync = existing?.autoSync ?: (type == COLLECTION_PLAYLIST),
                createdAt = existing?.createdAt ?: System.currentTimeMillis(),
            ),
            items.mapIndexed { i, t -> JfCollectionTrackEntity(item.id, i, t.id) } +
                keepYt.mapIndexed { i, y -> JfCollectionTrackEntity(item.id, items.size + i, y) },
        )
        item.imageTags["Primary"]?.let { tag ->
            runCatching { saveCover(session, item.id, tag) }
        }
        enqueue()
    }

    /** Songs the engine expects you to want, kept on the phone: new ones first, older ones stay until pushed out (60 max). */
    suspend fun keepPredicted(items: List<JfItem>) {
        requireSession()
        register(items)
        val id = "jw-predicted"
        val existing = dao.collection(id)
        val ids = (items.map { it.id } + dao.tracksOf(id).map { it.itemId }).distinct().take(60)
        dao.replaceCollection(
            JfCollectionEntity(id = id, type = COLLECTION_PLAYLIST, name = "Predicted for you", subtitle = null, autoSync = false, createdAt = existing?.createdAt ?: System.currentTimeMillis()),
            ids.mapIndexed { i, t -> JfCollectionTrackEntity(id, i, t) },
        )
        deleteOrphans()
        enqueue()
    }

    /** Re-reads a "keep in sync" playlist from the server and downloads/drops songs to match. */
    suspend fun sync(playlistId: String) {
        val existing = dao.collection(playlistId) ?: return
        if (!existing.autoSync || existing.type != COLLECTION_PLAYLIST) return
        val session = requireSession()
        val items = fetchItems(session, COLLECTION_PLAYLIST, playlistId)
        register(items, playlistId)
        val keepYt = ytIdsOf(playlistId)
        dao.replaceCollection(
            existing,
            items.mapIndexed { i, t -> JfCollectionTrackEntity(playlistId, i, t.id) } +
                keepYt.mapIndexed { i, y -> JfCollectionTrackEntity(playlistId, items.size + i, y) },
        )
        deleteOrphans()
        enqueue()
    }

    suspend fun setAutoSync(id: String, on: Boolean) {
        dao.setAutoSync(id, on)
        if (on) sync(id)
    }

    suspend fun remove(id: String) {
        setCollectionQuality(id, null)
        dao.deleteCollection(id)
        dao.clearLinks(id)
        deleteOrphans()
        coverFile(id).delete()
    }

    private suspend fun deleteOrphans() = withContext(Dispatchers.IO) {
        dao.orphans().forEach { t ->
            t.filePath?.let { path ->
                val f = File(path)
                f.delete()
                File(path + ".part").delete()
                File(f.parentFile, f.nameWithoutExtension + ".lrc").delete()
                // Tidy up empty album/artist folders.
                var dir = f.parentFile
                repeat(2) {
                    if (dir != null && dir!!.exists() && dir!!.list().isNullOrEmpty() && dir != root()) {
                        dir!!.delete()
                        dir = dir!!.parentFile
                    }
                }
            }
            dao.deleteTrack(t.itemId)
        }
    }

    private suspend fun saveCover(session: JellyfinSession, id: String, tag: String?) {
        val dest = coverFile(id)
        dest.parentFile?.mkdirs()
        api.downloadToFile(session, api.imageUrl(session, id, tag, 600), dest) {}
    }

    // ---- per-album / per-playlist quality ----

    private fun qPrefs() = context.getSharedPreferences("jw_dl_quality", Context.MODE_PRIVATE)

    /** This album/playlist's own download quality: null = follow the general setting, 0 = original, else MP3 kbps. */
    fun collectionQuality(id: String): Int? = qPrefs().let { if (it.contains(id)) it.getInt(id, 0) else null }

    fun setCollectionQuality(id: String, kbps: Int?) {
        qPrefs().edit().apply { if (kbps == null) remove(id) else putInt(id, kbps) }.apply()
    }

    /** Wipes the downloaded copy and fetches it again at [kbps] (songs shared with another download keep their quality). */
    suspend fun redownload(item: JfItem, type: String, kbps: Int) {
        val yt = ytIdsOf(item.id).mapNotNull { dao.track(it) }
        remove(item.id)
        download(item, type, kbps)
        if (yt.isNotEmpty()) addYtRows(item.id, yt)
    }

    // ---- YouTube songs inside a downloaded playlist ----

    private suspend fun ytIdsOf(collectionId: String): List<String> =
        dao.trackIds(collectionId).first().filter { it.startsWith(YT_PREFIX) }

    private suspend fun addYtRows(collectionId: String, rows: List<JfTrackEntity>) {
        val existing = dao.collection(collectionId) ?: return
        rows.forEach { dao.insertTrackIfAbsent(it.copy(state = JF_STATE_QUEUED, filePath = null, error = null)) }
        val have = dao.trackIds(collectionId).first()
        val fresh = rows.map { it.itemId }.filter { it !in have }
        if (fresh.isNotEmpty()) {
            dao.replaceCollection(existing, (have + fresh).mapIndexed { i, id -> JfCollectionTrackEntity(collectionId, i, id) })
        }
        dao.requeueFailed()
        enqueue()
    }

    /**
     * Adds YouTube songs to a downloaded playlist so they count as part of it: they show the same downloading and downloaded
     * marks, count towards the playlist's progress, and are saved with the rest (into `JellyWave/YouTube`). A song that was
     * downloaded earlier through the "On this phone" list is moved over instead of fetched again.
     */
    suspend fun addYt(collectionId: String, tracks: List<com.lastwave.app.playback.PlayableTrack>) {
        val rows = tracks.filter { !it.videoId.isNullOrBlank() }.map { t ->
            JfTrackEntity(
                itemId = YT_PREFIX + t.videoId, title = t.title, artist = t.artist, albumArtist = null, album = t.album,
                albumId = null, trackNumber = null, durationMs = t.durationMs, container = null, filePath = null,
                sizeBytes = 0L, state = JF_STATE_QUEUED,
            )
        }
        if (rows.isNotEmpty()) addYtRows(collectionId, rows)
    }

    /** The server has this song now: take its YouTube copy out of the playlist (and off the phone). */
    suspend fun dropYt(collectionId: String, title: String, artist: String) {
        val existing = dao.collection(collectionId) ?: return
        fun n(s: String) = s.trim().lowercase()
        val gone = dao.tracksOf(collectionId)
            .filter { it.itemId.startsWith(YT_PREFIX) && n(it.title) == n(title) && n(it.artist) == n(artist) }
            .map { it.itemId }.toSet()
        if (gone.isEmpty()) return
        val keep = dao.trackIds(collectionId).first().filter { it !in gone }
        dao.replaceCollection(existing, keep.mapIndexed { i, id -> JfCollectionTrackEntity(collectionId, i, id) })
        deleteOrphans()
    }

    private suspend fun inLastWavePlaylist(title: String, artist: String): Boolean = runCatching {
        val t = title.trim().lowercase()
        val a = artist.trim().lowercase()
        savedPlaylists.getAll().any { p -> val j = p.tracksJson.lowercase(); j.contains(t) && j.contains(a) }
    }.getOrDefault(true) // unsure: leave the original alone

    private fun openYtSource(row: com.lastwave.app.data.local.db.DownloadedTrackEntity): java.io.InputStream? {
        File(row.filePath).takeIf { it.exists() && it.length() > 0 }?.let { return it.inputStream() }
        return row.mediaStoreUri?.let { runCatching { context.contentResolver.openInputStream(Uri.parse(it)) }.getOrNull() }
    }

    private suspend fun downloadYt(t: JfTrackEntity) {
        val vid = t.itemId.removePrefix(YT_PREFIX)
        val key = tdm.makeDownloadKey(t.title, t.artist)
        val tdao = tdm.downloadedTrackDao
        suspend fun find() = tdao.findByTrackKey(key) ?: tdao.findByTitleAndArtist(t.title.trim(), t.artist.trim())
        var row = find()
        if (row == null) {
            tdm.downloadTrack(t.title, t.artist, t.album, "https://i.ytimg.com/vi/$vid/hqdefault.jpg", videoId = vid, durationMs = t.durationMs)
            val started = System.currentTimeMillis()
            while (row == null) {
                kotlinx.coroutines.delay(1500)
                row = find()
                val age = System.currentTimeMillis() - started
                if (row == null && !tdm.activeKeys.contains(key) && age > 8_000) throw JellyfinException("YouTube download failed")
                if (age > 15 * 60_000L) throw JellyfinException("YouTube download timed out")
            }
        }
        val src = openYtSource(row) ?: throw JellyfinException("Couldn't read the downloaded song")
        val ext = File(row.filePath).extension.ifBlank { "m4a" }
        val dest = File(File(root(), "YouTube"), safe("${t.artist} - ${t.title}") + "." + ext)
        dest.parentFile?.mkdirs()
        src.use { i -> dest.outputStream().use { o -> i.copyTo(o) } }
        if (dest.length() == 0L) { dest.delete(); throw JellyfinException("Couldn't save the song") }
        dao.markDone(t.itemId, dest.absolutePath, dest.length())
        // The copy now lives with the playlist; remove the separate one unless a LastWave playlist is using it.
        if (!inLastWavePlaylist(t.title, t.artist)) runCatching { tdm.deleteDownloadedTrack(row) }
    }

    // ---- background work ----

    fun enqueue(replace: Boolean = false) {
        scope.launch {
            val network = if (store.currentWifiOnly()) NetworkType.UNMETERED else NetworkType.CONNECTED
            val request = OneTimeWorkRequestBuilder<JellyDownloadWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(network).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                "jelly-downloads",
                if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
                request,
            )
        }
    }

    val wifiOnly: Flow<Boolean> get() = store.wifiOnly

    /** 0..1 progress of one album/playlist, counting the song being fetched right now. */
    fun collectionFraction(id: String): Flow<Float> =
        kotlinx.coroutines.flow.combine(dao.trackIds(id), trackStates) { ids, states ->
            if (ids.isEmpty()) 0f
            else ids.sumOf { itemId ->
                val s = states[itemId]
                (if (s?.done == true) 1f else s?.fraction ?: 0f).toDouble()
            }.toFloat() / ids.size
        }

    /** (finished songs, total bytes) for the settings page. */
    val summary: StateFlow<Pair<Int, Long>> = tracks
        .map { all ->
            val done = all.values.filter { it.state == JF_STATE_DONE }
            done.size to done.sumOf { it.sizeBytes }
        }
        .stateIn(scope, SharingStarted.Eagerly, 0 to 0L)

    suspend fun removeAll() {
        dao.collections().first().forEach { remove(it.id) }
    }

    suspend fun setWifiOnly(on: Boolean) {
        store.setWifiOnly(on)
        if (dao.pending().isNotEmpty()) enqueue(replace = true)
    }

    /** Downloads queued songs one at a time. Returns false if any failed. Called by the worker. */
    internal suspend fun runQueue(onStatus: suspend (done: Int, total: Int, title: String) -> Unit): Boolean {
        val session = store.current()
        var done = 0
        var allOk = true
        while (true) {
            // Without the server only the YouTube songs can be fetched; the rest stay queued for later.
            val queue = dao.pending().let { q -> if (session == null) q.filter { it.itemId.startsWith(YT_PREFIX) } else q }
            val next = queue.firstOrNull() ?: break
            onStatus(done, done + queue.size, next.title)
            val ok = try {
                if (next.itemId.startsWith(YT_PREFIX)) downloadYt(next) else downloadOne(session!!, next)
                true
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                dao.markFailed(next.itemId, e.message ?: "Download failed")
                false
            }
            if (ok) done++ else allOk = false
        }
        return allOk
    }

    private suspend fun downloadOne(session: JellyfinSession, t: JfTrackEntity) {
        val file = trackFile(t)
        file.parentFile?.mkdirs()
        val part = File(file.path + ".part")
        var last = -1
        try {
            val url = if (t.transcodeKbps > 0) api.transcodedFileUrl(session, t.itemId, t.transcodeKbps)
            else api.downloadUrl(session, t.itemId)
            // A transcode has no known size up front, so estimate it from the length and bitrate.
            val expected = if (t.sizeBytes > 0) t.sizeBytes
            else (t.durationMs ?: 0L) / 1000 * t.transcodeKbps * 125L
            api.downloadToFile(session, url, part) { bytes ->
                if (expected > 0) {
                    val pct = (bytes * 100 / expected).toInt().coerceIn(0, 99)
                    if (pct != last) {
                        last = pct
                        live.update { it + (t.itemId to pct / 100f) }
                    }
                }
            }
        } finally {
            live.update { it - t.itemId }
        }
        if (t.sizeBytes > 0 && part.length() != t.sizeBytes) {
            part.delete()
            throw JellyfinException("Download was incomplete, will retry")
        }
        if (file.exists()) file.delete()
        if (!part.renameTo(file)) throw JellyfinException("Couldn't save the file")
        dao.markDone(t.itemId, file.absolutePath, file.length())
        runCatching { lyrics.saveSidecar(t, file) }
        // One cover per album, shared by all its songs.
        t.albumId?.let { albumId ->
            if (!coverFile(albumId).exists()) runCatching { saveCover(session, albumId, null) }
        }
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface JellyDownloadsEntryPoint {
    fun downloads(): JellyDownloads
}

class JellyDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private fun notification(text: String, progress: Pair<Int, Int>? = null): android.app.Notification {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        manager.createNotificationChannel(
            android.app.NotificationChannel("jelly_downloads", "Downloads", android.app.NotificationManager.IMPORTANCE_LOW),
        )
        return androidx.core.app.NotificationCompat.Builder(applicationContext, "jelly_downloads")
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Downloading music")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .apply { if (progress != null) setProgress(progress.second, progress.first, false) }
            .build()
    }

    private fun info(text: String, progress: Pair<Int, Int>? = null) = ForegroundInfo(
        4711,
        notification(text, progress),
        android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
    )

    override suspend fun getForegroundInfo(): ForegroundInfo = info("Starting…")

    override suspend fun doWork(): Result {
        val downloads = EntryPointAccessors.fromApplication(applicationContext, JellyDownloadsEntryPoint::class.java).downloads()
        runCatching { setForeground(info("Starting…")) }
        val ok = downloads.runQueue { done, total, title ->
            runCatching { setForeground(info("$title (${done + 1} of $total)", done to total)) }
        }
        return if (ok) Result.success() else Result.retry()
    }
}

/** Marks a YouTube song stored as a row beside the Jellyfin ones (`yt:<videoId>`). */
const val YT_PREFIX = "yt:"
