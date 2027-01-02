package com.lastwave.app.data.newreleases

import android.graphics.Bitmap
import android.net.Uri
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.lastwave.app.data.music.YtFetchResult
import com.lastwave.app.data.playlist.SavedLibraryCollections
import com.lastwave.app.data.repository.SongPlayStatsRepository
import com.lastwave.app.ui.navigation.Screen
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Calendar
import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.lastwave.app.MainShellActivity
import com.lastwave.app.R
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.music.YouTubePlaylistSummary
import com.lastwave.app.data.ytmusic.YtConnection
import com.lastwave.app.data.ytmusic.YtMusicAuthManager
import com.lastwave.app.diagnostics.AppLog
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

internal data class ReleaseNotificationSnapshot(
    val unseen: List<YouTubePlaylistSummary>,
    val seenIds: List<String>,
)

internal fun releaseNotificationAudience(connection: YtConnection, market: Pair<String, String>): String {
    val account = if (connection.isConnected) {
        listOf(connection.accountName, connection.channelHandle, connection.authUserIndex, connection.pageId, connection.onBehalfOfUser)
            .joinToString("\u0000")
    } else "guest"
    val identity = "$account\u0000${market.first}\u0000${market.second}"
    return MessageDigest.getInstance("SHA-256").digest(identity.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
}

internal fun releaseNotificationSnapshot(
    releases: List<YouTubePlaylistSummary>,
    previousIds: List<String>?,
): ReleaseNotificationSnapshot {
    val current = releases.filter { it.id.isNotBlank() && it.title.isNotBlank() }.distinctBy { it.id }
    val seen = previousIds.orEmpty().toHashSet()
    return ReleaseNotificationSnapshot(
        // The first successful check establishes a baseline, so installing an
        // update never announces the entire existing release shelf as new.
        unseen = if (previousIds == null) emptyList() else current.filter { it.id !in seen },
        seenIds = (current.map { it.id } + previousIds.orEmpty()).distinct().take(1_000),
    )
}

object NewReleaseNotifications {
    const val ACTION_OPEN = "com.lastwave.app.OPEN_NEW_RELEASES"
    internal const val CHANNEL_ID = "new_music_releases"
    internal const val PREFS = "new_release_notifications"
    private const val NOTIFICATION_ID = 6_301
    private const val TAG_PREFIX = "lastwave.release."
    internal const val LEDGER = "artist_release_history_v1"

    // In-app switch: OriginOS and some other skins hide Android's per-channel toggles.
    fun isUserEnabled(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("enabled", true)

    // Same lock as show()'s final check + notify, so an alert can't post right after the switch turns off.
    fun setUserEnabled(context: Context, on: Boolean) = synchronized(this) {
        val edit = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("enabled", on)
        if (!on) {
            edit.remove(LEDGER)
            cancelAlerts(context)
        }
        edit.apply()
    }

    internal fun cancelAlerts(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.cancel(NOTIFICATION_ID)
        manager.activeNotifications.filter { it.tag?.startsWith(TAG_PREFIX) == true }
            .forEach { manager.cancel(it.tag, it.id) }
    }

    fun schedule(context: Context) {
        createChannel(context)
        val request = PeriodicWorkRequestBuilder<NewReleaseNotificationWorker>(12, TimeUnit.HOURS)
            .setInitialDelay(1, TimeUnit.MINUTES)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .setRequiresBatteryNotLow(true)
                    .build(),
            )
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "new_music_releases", ExistingPeriodicWorkPolicy.KEEP, request,
        )
    }

    internal fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.release_notifications_channel),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply { description = context.getString(R.string.release_notifications_description) },
            )
        }
    }

    internal fun enabled(context: Context): Boolean {
        if (!isUserEnabled(context)) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            context.getSystemService(NotificationManager::class.java)
                ?.getNotificationChannel(CHANNEL_ID)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    internal fun destination(intent: Intent): String {
        val uri = intent.data
        // Also handle taps on the previous version's outstanding digest.
        val id = uri?.lastPathSegment
        if (uri?.scheme != "lastwave" || uri.host != "release" || id == null || !releaseId.matches(id)) {
            return Screen.NewReleases.route
        }
        val title = intent.getStringExtra("title")?.take(300)?.takeIf { it.isNotBlank() }
            ?: return Screen.NewReleases.route
        return Screen.AlbumDetail.createRoute(title, intent.getStringExtra("artist").orEmpty().take(300), id)
    }

    internal fun show(context: Context, release: YouTubePlaylistSummary, artwork: Bitmap? = null) {
        val artist = release.author?.takeIf { it.isNotBlank() } ?: return
        if (!releaseId.matches(release.id) || !enabled(context)) return
        val intent = Intent(context, MainShellActivity::class.java).apply {
            action = ACTION_OPEN
            data = Uri.Builder().scheme("lastwave").authority("release").appendPath(release.id).build()
            putExtra("title", release.title)
            putExtra("artist", artist)
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        // Intent data and notification tag use the entire ID, even on a hash collision.
        val id = release.id.hashCode()
        val pendingIntent = PendingIntent.getActivity(
            context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_lastwave_logo_mono)
            .setContentTitle(artist)
            .setContentText(release.title)
            .setOnlyAlertOnce(true)
            .setTimeoutAfter(TimeUnit.DAYS.toMillis(2))
            .apply {
                if (artwork != null) {
                    setLargeIcon(artwork)
                    setStyle(NotificationCompat.BigPictureStyle().bigPicture(artwork).setSummaryText(release.title))
                }
            }
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .build()
        synchronized(this) {
            if (!enabled(context)) return
            context.getSystemService(NotificationManager::class.java)?.notify(TAG_PREFIX + release.id, id, notification)
        }
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface NewReleaseNotificationDependencies {
    fun innerTubeMusicApi(): InnerTubeMusicApi
    fun ytMusicAuthManager(): YtMusicAuthManager
    fun savedLibraryCollections(): SavedLibraryCollections
    fun songPlayStatsRepository(): SongPlayStatsRepository
}

class NewReleaseNotificationWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        NewReleaseNotifications.createChannel(applicationContext)
        if (!NewReleaseNotifications.enabled(applicationContext)) return Result.success()
        return try {
            val dependencies = EntryPointAccessors.fromApplication(
                applicationContext, NewReleaseNotificationDependencies::class.java,
            )
            withTimeoutOrNull(60_000) { checkArtists(dependencies) } ?: retryOrWait()
        } catch (error: Exception) {
            currentCoroutineContext().ensureActive()
            AppLog.w("NewReleaseNotifications", "New release check will retry", error)
            retryOrWait()
        }
    }

    private fun retryOrWait(): Result = if (runAttemptCount < 3) Result.retry() else Result.success()

    private suspend fun checkArtists(deps: NewReleaseNotificationDependencies): Result {
        val api = deps.innerTubeMusicApi()
        val auth = deps.ytMusicAuthManager()
        val connection = auth.awaitLoadedConnection()
        val audience = releaseNotificationAudience(connection, api.getEffectiveHlGl())
        val prefs = applicationContext.getSharedPreferences(NewReleaseNotifications.PREFS, Context.MODE_PRIVATE)
        val sameAccount = prefs.getString("audience", null) == audience
        if (!sameAccount) NewReleaseNotifications.cancelAlerts(applicationContext)
        val encoded = prefs.getString(NewReleaseNotifications.LEDGER, null)
        val previous = if (sameAccount && encoded != null) {
            runCatching { Json.decodeFromString<ReleaseLedger>(encoded) }.getOrNull()
        } else null
        val ledger = previous ?: ReleaseLedger()
        val library = deps.savedLibraryCollections()
        val audienceAtStart = library.releaseAudience()
        val (local, muted) = audienceAtStart
        val followed = local.mapNotNull { it.browseId }.toMutableSet()
        // Never trust the last account's on-disk subscription mirror.
        if (connection.isConnected) {
            when (val result = api.fetchLibraryArtistsResult(connection)) {
                is YtFetchResult.Success -> followed.addAll(result.data.map { it.browseId })
                is YtFetchResult.Empty -> Unit
                is YtFetchResult.Failure -> return retryOrWait()
            }
        }

        val favouritesById = mutableMapOf<String, Favourite>()
        val top = favourites(deps.songPlayStatsRepository().mostPlayedSince(days = 90, limit = 250))
        for (artist in top) {
            // Resolve only a short list of artist names. Play counts and listening
            // history stay local. Two real song IDs must also match before use.
            val results = optional { api.searchArtists(artist.name, limit = 5) } ?: continue
            val match = results.filter { it.name.trim().equals(artist.name, ignoreCase = true) }
                .distinctBy { it.browseId }.singleOrNull() ?: continue
            if (match.browseId !in followed) favouritesById[match.browseId] = artist
        }
        val ids = (followed + favouritesById.keys).filterTo(linkedSetOf()) { channelId.matches(it) && it !in muted }
        // Rotate large libraries, most overdue first. Never follow track or discography continuations.
        val batch = ids.sortedBy { ledger.artists[it]?.checkedAt ?: 0L }.take(12)
        val pages = batch.chunked(3).flatMap { group ->
            coroutineScope {
                group.map { id ->
                    async {
                        val page = optional { api.fetchArtistPage(id, releasesOnly = true) } ?: return@async null
                        if (page.browseId == id && (id in followed || favouritesById[id]?.matches(page) == true)) page
                        else null
                    }
                }.awaitAll().filterNotNull()
            }
        }
        val now = System.currentTimeMillis()
        val result = checkReleases(ledger, ids, pages, now, Calendar.getInstance().get(Calendar.YEAR))
        val images = result.alerts.map { loadCover(it.artworkUrl) }
        currentCoroutineContext().ensureActive()
        if (auth.connection.value != connection || library.releaseAudience() != audienceAtStart ||
            audience != releaseNotificationAudience(connection, api.getEffectiveHlGl())
        ) return retryOrWait()
        val state = Json.encodeToString(result.next)
        synchronized(NewReleaseNotifications) {
            if (!NewReleaseNotifications.enabled(applicationContext) ||
                prefs.getString(NewReleaseNotifications.LEDGER, null) != encoded
            ) return Result.success()
            val saved = prefs.edit().putString("audience", audience)
                .remove("seen_ids").remove("seen_release_ids")
                .putString(NewReleaseNotifications.LEDGER, state).commit()
            if (!saved) return retryOrWait()
            result.alerts.forEachIndexed { index, release ->
                NewReleaseNotifications.show(applicationContext, release, images[index])
            }
        }
        return if (pages.isEmpty() && batch.isNotEmpty()) retryOrWait() else Result.success()
    }

    private suspend fun loadCover(url: String?): Bitmap? {
        if (url == null) return null
        val uri = Uri.parse(url)
        val host = uri.host ?: return null
        if (uri.scheme != "https" || listOf(".googleusercontent.com", ".ytimg.com", ".ggpht.com").none { host.endsWith(it) }) {
            return null
        }
        return optional(2_500) {
            val request = ImageRequest.Builder(applicationContext).data(url).size(384).allowHardware(false).build()
            (applicationContext.imageLoader.execute(request) as? SuccessResult)?.drawable?.toBitmap()
        }
    }

    private suspend fun <T> optional(timeout: Long = 7_000, load: suspend () -> T): T? = try {
        withTimeoutOrNull(timeout) { load() }
    } catch (_: Exception) {
        currentCoroutineContext().ensureActive()
        null
    }
}
