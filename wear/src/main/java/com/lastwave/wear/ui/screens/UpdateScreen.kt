package com.lastwave.wear.ui.screens

import androidx.compose.runtime.Composable
import com.lastwave.wear.BuildConfig
import com.lastwave.wear.update.WearUpdateState

@Composable
internal fun UpdateScreen(state: WearUpdateState, onCheck: () -> Unit, onInstall: () -> Unit, onCancel: () -> Unit) {
    WatchList("App update") { spec ->
        when {
            state.installing -> item { WatchMessage("Installing. Your watch may ask you to confirm.") }
            state.progress != null -> item { WatchAction("Downloading ${state.progress}%", "Tap to stop", spec, onCancel) }
            state.asset != null -> {
                item { WatchMessage("Version ${state.version} is out. You have ${BuildConfig.VERSION_NAME}.") }
                item { WatchAction("Download and install", "${(state.asset.size + 500_000) / 1_000_000} MB", spec, onInstall) }
            }
            state.checking -> item { WatchMessage("Looking for a new version...") }
            else -> {
                item {
                    WatchMessage(
                        when {
                            state.version != null -> "Version ${state.version} is out, but it has no watch app."
                            state.upToDate -> "You have the newest version, ${BuildConfig.VERSION_NAME}."
                            else -> "You have version ${BuildConfig.VERSION_NAME}."
                        },
                    )
                }
                item { WatchAction("Check again", transformationSpec = spec, onClick = onCheck) }
            }
        }
        state.error?.let { error -> item { WatchMessage(error) } }
    }
}
