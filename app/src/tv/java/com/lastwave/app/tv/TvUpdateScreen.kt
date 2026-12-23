package com.lastwave.app.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.ui.settings.SettingsViewModel

@Composable
internal fun TvUpdateScreen(viewModel: SettingsViewModel = hiltViewModel()) {
    val info by viewModel.updateInfo.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LazyColumn(Modifier.fillMaxSize().focusRestorer(), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = 40.dp)) {
        item { TvHeading("LastWave for TV updates") }
        item { Text("Installed: ${info.currentVersion}", style = MaterialTheme.typography.titleLarge) }
        item { TvButton(if (info.isChecking) "Checking…" else "Check for updates", viewModel::checkForUpdates) }
        if (info.latestVersion.isNotBlank()) item { Text("Latest release: ${info.latestVersion}", style = MaterialTheme.typography.titleLarge) }
        info.message?.let { item { TvMessage(it) } }
        info.installError?.let { item { TvMessage(it) } }
        info.downloadProgress?.let { progress ->
            item { TvMessage("Downloading TV update: $progress%") }
            item { TvButton("Cancel download", viewModel.appUpdateManager::cancelDownload) }
        }
        if (info.isInstalling) item { TvMessage("Installing TV update…") }
        if (info.isUpdateAvailable && !info.isInstalling && info.downloadProgress == null) {
            if (info.downloadFileName == null) {
                item { TvMessage("This release has no TV APK. Your TV installation will be kept until a TV update is available.") }
            } else {
                item { TvButton(if (info.readyToInstall) "Install TV update" else "Download and install TV update", { viewModel.appUpdateManager.startUpdate(context) }) }
            }
        }
        if (info.releaseNotes.isNotBlank()) item { Text(info.releaseNotes, style = MaterialTheme.typography.bodyLarge) }
    }
}
