package com.lastwave.app.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.update.UpdateInfo
import com.lastwave.app.ui.settings.SettingsViewModel

@Composable
internal fun TvUpdateScreen(viewModel: SettingsViewModel = hiltViewModel()) {
    val info by viewModel.updateInfo.collectAsStateWithLifecycle()
    val context = LocalContext.current
    TvUpdateLayout(info, viewModel::checkForUpdates, { viewModel.appUpdateManager.startUpdate(context) }, viewModel.appUpdateManager::cancelDownload)
}

@Composable
internal fun TvUpdateLayout(info: UpdateInfo, onCheck: () -> Unit, onInstall: () -> Unit, onCancel: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val notes = remember(info.releaseNotes) { tvReleaseNotes(info.releaseNotes) }
    val busy = info.isChecking || info.isInstalling || info.downloadProgress != null
    LazyColumn(Modifier.fillMaxSize().focusRestorer(), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(start = 6.dp, end = 6.dp, bottom = 40.dp)) {
        item(key = "title") { TvHeading("App updates") }
        item(key = "versions") {
            Text(
                "This TV has version ${info.currentVersion}" + if (info.isUpdateAvailable) " · Version ${info.latestVersion} is out" else "",
                style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant,
            )
        }
        item(key = "status") {
            val status = tvUpdateStatus(info)
            if (busy) TvWorkLine(status, info.downloadProgress?.let { it / 100f })
            else Text(status, style = MaterialTheme.typography.titleLarge, color = if (info.installError != null) colors.error else colors.onSurface)
        }
        item(key = "action") {
            val (label, run) = when {
                info.isInstalling -> "Installing…" to {}
                info.downloadProgress != null -> "Cancel download" to onCancel
                info.isChecking -> "Checking…" to {}
                tvCanInstall(info) -> (if (info.readyToInstall) "Install" else if (info.installError != null) "Try again" else "Download and install") to onInstall
                else -> "Check for updates" to onCheck
            }
            // Always the same button, so the focus stays on it while its job changes.
            TvButton(label, run, Modifier.padding(vertical = 8.dp))
        }
        if (info.isUpdateAvailable && notes.isNotEmpty()) {
            item(key = "news") { TvHeading("What's new") }
            itemsIndexed(notes, key = { index, _ -> "note:$index" }) { index, note ->
                // Focusable lines, so the arrow keys can scroll a long text.
                TvAction(
                    "note:$index", {}, Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), focusScale = 1f, color = Color.Transparent,
                    focusedColor = colors.surfaceContainerHigh, focusedContentColor = colors.onSurface,
                ) { Text(note, Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.bodyLarge) }
            }
        }
    }
}

/** A TV has no browser to fall back on, so only a file the app can check and install itself counts. */
internal fun tvCanInstall(info: UpdateInfo): Boolean = info.isUpdateAvailable && info.downloadFileName != null && info.downloadDigest != null

internal fun tvUpdateStatus(info: UpdateInfo): String = when {
    info.isInstalling -> "Installing. The TV may ask you to confirm, then the app restarts."
    info.downloadProgress != null -> "Downloading version ${info.latestVersion} · ${info.downloadProgress}%"
    info.isChecking -> "Looking for a new version"
    info.installError != null -> info.installError.orEmpty()
    tvCanInstall(info) -> "Version ${info.latestVersion} is ready" + if (info.downloadSizeBytes > 0) " · ${info.downloadSizeBytes / 1_000_000} MB" else ""
    info.isUpdateAvailable -> "Version ${info.latestVersion} is not ready for TV yet. This app keeps working; look again later."
    info.message?.startsWith("Check failed") == true || info.message?.startsWith("Could not") == true ->
        "Could not look for updates. Check the internet connection and try again."
    info.latestVersion.isNotBlank() -> "You have the newest version."
    else -> "Not checked yet."
}

/** Release notes as plain lines, without the markup GitHub uses. */
internal fun tvReleaseNotes(markdown: String): List<String> = markdown.lines()
    .map { line ->
        line.replace(Regex("""!?\[([^\]]*)\]\([^)]*\)"""), "$1").replace(Regex("<[^>]*>"), "")
            .replace(Regex("""^\s*(#+|>|[-*+])\s+"""), "").replace("**", "").replace("`", "").trim()
    }
    .filter { line -> line.any(Char::isLetterOrDigit) }
    .take(60)
