package com.lastwave.wear.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.core.content.IntentCompat
import com.lastwave.core.update.ReleaseChecks
import com.lastwave.wear.BuildConfig
import com.lastwave.wear.WearApp
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

@Serializable
internal data class GitHubRelease(@SerialName("tag_name") val tag: String = "", val assets: List<GitHubAsset> = emptyList())

@Serializable
internal data class GitHubAsset(
    val name: String = "",
    val size: Long = 0L,
    val digest: String? = null,
    @SerialName("browser_download_url") val url: String = "",
)

internal data class WearUpdateState(
    val checking: Boolean = false,
    /** The newest release was looked up and this watch has it. */
    val upToDate: Boolean = false,
    /** The newer version, null when there is none. */
    val version: String? = null,
    val asset: GitHubAsset? = null,
    val progress: Int? = null,
    val installing: Boolean = false,
    val error: String? = null,
)

/** Only the watch app for this package, never the phone or TV one: they share its package name and signature. */
internal fun List<GitHubAsset>.forWatch(packageName: String): GitHubAsset? = firstOrNull {
    it.name.startsWith("LastWave-wear-", ignoreCase = true) && it.name.endsWith(".apk", ignoreCase = true) &&
        it.name.contains("vivo-origin", ignoreCase = true) == (packageName == VIVO_PACKAGE) &&
        it.url.startsWith("https://") && it.digest != null && it.size > 0
}

private const val NOT_ALLOWED = "This watch does not let apps install updates. Get the LastWave-wear file from GitHub."
private const val VIVO_PACKAGE = "com.tencent.qqmusic"

/** Looks for a newer watch app on GitHub, downloads it, checks it and hands it to Android, which asks before installing. */
internal class WearUpdater(private val context: Context, private val http: OkHttpClient) {
    val state = MutableStateFlow(WearUpdateState())
    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val folder = File(context.cacheDir, "updates")
    private var checkedAtMs = 0L
    private var download: Job? = null

    /** Once in twelve hours, or right away when [asked]. */
    fun lookForUpdate(asked: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        if (state.value.let { it.checking || it.progress != null || it.installing }) return
        if (!asked && checkedAtMs > 0L && now - checkedAtMs < TWELVE_HOURS_MS) return
        state.update { it.copy(checking = true, error = null) }
        scope.launch {
            runCatching {
                val request = Request.Builder().url(LATEST_RELEASE)
                    .header("Accept", "application/vnd.github.v3+json").header("User-Agent", "LastWave-Wear").build()
                http.newCall(request).execute().use { response ->
                    check(response.isSuccessful) { "HTTP ${response.code}" }
                    json.decodeFromString<GitHubRelease>(response.body?.string().orEmpty())
                }
            }.onSuccess { release ->
                checkedAtMs = now
                val newer = ReleaseChecks.isNewerVersion(release.tag, BuildConfig.VERSION_NAME)
                val asset = release.assets.forWatch(context.packageName).takeIf { newer }
                if (!newer) folder.deleteRecursively()
                state.value = WearUpdateState(upToDate = !newer, version = release.tag.trimStart('v', 'V').takeIf { newer }, asset = asset)
            }.onFailure { error ->
                Log.w(TAG, "Could not look for an update", error)
                state.update { it.copy(checking = false, error = "Could not look for a new version".takeIf { asked }) }
            }
        }
    }

    fun install() {
        val asset = state.value.asset ?: return
        if (download?.isActive == true || state.value.installing) return
        if (!context.packageManager.canRequestPackageInstalls()) {
            val opened = runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }.isSuccess
            state.update {
                it.copy(error = if (opened) "Allow LastWave to install apps, then try again" else NOT_ALLOWED)
            }
            return
        }
        state.update { it.copy(progress = 0, error = null) }
        download = scope.launch {
            // Without it the watch falls asleep in the middle of a slow Bluetooth download.
            val awake = context.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LastWave:update")
            awake.acquire(DOWNLOAD_LIMIT_MS)
            try {
                val file = fetch(asset)
                state.update { it.copy(progress = null, installing = true) }
                handOver(file)
            } catch (canceled: CancellationException) {
                state.update { it.copy(progress = null) }
                throw canceled
            } catch (error: Exception) {
                Log.w(TAG, "Update failed", error)
                state.update { it.copy(progress = null, installing = false, error = "Update failed: ${error.message ?: "no connection"}") }
            } finally {
                if (awake.isHeld) awake.release()
            }
        }
    }

    fun cancel() { download?.cancel() }

    private suspend fun fetch(asset: GitHubAsset): File {
        folder.deleteRecursively()
        folder.mkdirs()
        check(folder.usableSpace > asset.size * 2 + SPARE_BYTES) { "not enough storage" }
        val file = File(folder, "update.apk")
        http.newCall(Request.Builder().url(asset.url).header("User-Agent", "LastWave-Wear").build()).execute().use { response ->
            check(response.isSuccessful) { "HTTP ${response.code}" }
            val input = checkNotNull(response.body).byteStream()
            file.outputStream().buffered().use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var done = 0L
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    done += count
                    check(done <= asset.size) { "file is larger than the release says" }
                    output.write(buffer, 0, count)
                    val progress = (done * 100 / asset.size).toInt()
                    state.update { if (it.progress == progress) it else it.copy(progress = progress) }
                }
            }
        }
        check(ReleaseChecks.digestMatches(file, asset.digest.orEmpty())) { "the file is damaged" }
        check(context.packageManager.getPackageArchiveInfo(file.path, 0)?.packageName == context.packageName) { "the file is for another app" }
        return file
    }

    private fun handOver(file: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(file.length())
        }
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                session.openWrite("base.apk", 0, file.length()).use { output ->
                    file.inputStream().use { it.copyTo(output) }
                    session.fsync(output)
                }
                // Mutable: Android adds the result to it.
                val result = PendingIntent.getBroadcast(
                    context, id, Intent(context, WearUpdateReceiver::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                )
                session.commit(result.intentSender)
            }
        } catch (error: Exception) {
            runCatching { installer.abandonSession(id) }
            throw error
        }
    }

    fun onResult(status: Int, message: String?) = state.update {
        // A refused question is not an error, the person just said no.
        val failed = status != PackageInstaller.STATUS_SUCCESS && status != PackageInstaller.STATUS_FAILURE_ABORTED
        it.copy(installing = false, error = if (failed) "Update failed" + message?.let { text -> ": $text" }.orEmpty() else null)
    }

    private companion object {
        const val TAG = "WearUpdater"
        const val LATEST_RELEASE = "https://api.github.com/repos/Clash-Projects/LastWave-native/releases/latest"
        const val TWELVE_HOURS_MS = 12 * 60 * 60 * 1000L
        const val DOWNLOAD_LIMIT_MS = 15 * 60 * 1000L
        const val SPARE_BYTES = 16L * 1024 * 1024
    }
}

/** Opens Android's question before the install and passes the result on. A finished update restarts the app by itself. */
class WearUpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val updater = WearApp.instance.updater
        if (status != PackageInstaller.STATUS_PENDING_USER_ACTION) {
            return updater.onResult(status, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
        }
        val question = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
        runCatching { context.startActivity(checkNotNull(question).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { updater.onResult(PackageInstaller.STATUS_FAILURE, NOT_ALLOWED) }
    }
}
