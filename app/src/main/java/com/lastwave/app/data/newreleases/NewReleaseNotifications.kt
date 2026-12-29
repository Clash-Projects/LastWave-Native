package com.lastwave.app.data.newreleases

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
import org.json.JSONArray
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

    // In-app switch: OriginOS and some other skins hide Android's per-channel toggles.
    fun isUserEnabled(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("enabled", true)

    // Same lock as show()'s final check + notify, so an alert can't post right after the switch turns off.
    fun setUserEnabled(context: Context, on: Boolean) = synchronized(this) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("enabled", on).apply()
        if (!on) NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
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

    internal fun show(context: Context, releases: List<YouTubePlaylistSummary>) {
        if (releases.isEmpty() || !enabled(context)) return
        val intent = Intent(context, MainShellActivity::class.java).apply {
            action = ACTION_OPEN
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context, NOTIFICATION_ID, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val lines = releases.take(5).map { release ->
            release.author?.takeIf(String::isNotBlank)?.let { "${release.title} · $it" } ?: release.title
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_wave_widget_music)
            .setContentTitle(context.getString(R.string.release_notifications_title))
            .setContentText(lines.first())
            .setStyle(NotificationCompat.InboxStyle().also { style -> lines.forEach(style::addLine) })
            .setNumber(releases.size)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .build()
        synchronized(this) {
            if (!enabled(context)) return
            context.getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, notification)
        }
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface NewReleaseNotificationDependencies {
    fun innerTubeMusicApi(): InnerTubeMusicApi
    fun ytMusicAuthManager(): YtMusicAuthManager
}

class NewReleaseNotificationWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        NewReleaseNotifications.createChannel(applicationContext)
        if (!NewReleaseNotifications.enabled(applicationContext)) return Result.success()
        return try {
            val dependencies = EntryPointAccessors.fromApplication(
                applicationContext, NewReleaseNotificationDependencies::class.java,
            )
            val api = dependencies.innerTubeMusicApi()
            val auth = dependencies.ytMusicAuthManager()
            val loaded = withTimeoutOrNull(45_000) {
                val connection = auth.awaitLoadedConnection()
                connection to api.fetchNewReleasesPage()
            } ?: return retryOrWait()
            val (connection, page) = loaded
            if (auth.connection.value != connection) return retryOrWait()
            val releases = page.directTracks.filter { track -> track.videoId.isNotBlank() }.map { track ->
                YouTubePlaylistSummary(id = "video:${track.videoId}", title = track.title, author = track.artist)
            } + page.albums
            currentCoroutineContext().ensureActive()
            if (releases.isEmpty()) return retryOrWait()

            val preferences = applicationContext.getSharedPreferences(NewReleaseNotifications.PREFS, Context.MODE_PRIVATE)
            val audience = releaseNotificationAudience(connection, api.getEffectiveHlGl())
            val previousIds = if (preferences.getString("audience", null) == audience) {
                preferences.getString(SEEN_RELEASES, null)?.let { encoded ->
                    runCatching {
                        val ids = JSONArray(encoded)
                        List(ids.length()) { ids.getString(it) }
                    }.getOrNull()
                }
            } else null
            val snapshot = releaseNotificationSnapshot(releases, previousIds)
            NewReleaseNotifications.show(applicationContext, snapshot.unseen)
            val saved = preferences.edit()
                .putString("audience", audience)
                .remove("seen_ids")
                .putString(SEEN_RELEASES, JSONArray(snapshot.seenIds).toString())
                .commit()
            if (saved) Result.success() else retryOrWait()
        } catch (error: Exception) {
            currentCoroutineContext().ensureActive()
            AppLog.w("NewReleaseNotifications", "New release check will retry", error)
            retryOrWait()
        }
    }

    private fun retryOrWait(): Result = if (runAttemptCount < 3) Result.retry() else Result.success()

    private companion object {
        // Not the old "seen_ids": those lists held no albums, so every album on the shelf would be announced at once.
        const val SEEN_RELEASES = "seen_release_ids"
    }
}
