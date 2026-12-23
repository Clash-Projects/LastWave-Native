package com.lastwave.wear.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.wear.compose.foundation.AmbientMode
import androidx.wear.compose.foundation.LocalAmbientModeManager
import androidx.wear.compose.foundation.rememberAmbientModeManager
import com.lastwave.wear.WearApp
import com.lastwave.wear.ui.theme.LastWaveWearTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val app by lazy { WearApp.instance }
    private var isAmbient = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val ambientModeManager = rememberAmbientModeManager()
            val ambient = ambientModeManager.currentAmbientMode is AmbientMode.Ambient
            val activeScreen = rememberSaveableStateHolder()
            val playbackState by app.repository.activePlaybackState.collectAsStateWithLifecycle()

            LaunchedEffect(ambient) {
                isAmbient = ambient
                syncVisibility(!ambient)
            }

            CompositionLocalProvider(LocalAmbientModeManager provides ambientModeManager) {
                LastWaveWearTheme(artworkUrl = playbackState.artworkUrl) {
                    if (ambient) {
                        // A blank ambient surface prevents burn-in and needs no position timer.
                        Box(Modifier.fillMaxSize())
                    } else {
                        activeScreen.SaveableStateProvider("active") {
                            WearAppRoot(app)
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        syncVisibility(!isAmbient)
    }

    override fun onPause() {
        syncVisibility(false)
        super.onPause()
    }

    private fun syncVisibility(visible: Boolean) {
        lifecycleScope.launch { app.syncClient.setVisible(visible) }
    }
}
