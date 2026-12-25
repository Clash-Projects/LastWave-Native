package com.lastwave.wear.ui

import android.content.pm.PackageManager
import android.os.Bundle
import android.view.Gravity
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.wear.compose.foundation.AmbientMode
import androidx.wear.compose.foundation.LocalAmbientModeManager
import androidx.wear.compose.foundation.rememberAmbientModeManager
import com.lastwave.wear.R
import com.lastwave.wear.WearApp
import com.lastwave.wear.ui.screens.AmbientScreen
import com.lastwave.wear.ui.theme.LastWaveWearTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val app by lazy { WearApp.instance }
    private var isAmbient = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // People install the watch file on a phone, where the ambient mode code crashes.
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_WATCH)) {
            setContentView(TextView(this).apply {
                setText(R.string.watch_only)
                gravity = Gravity.CENTER
                textSize = 20f
            })
            return
        }
        setContent {
            val ambientModeManager = rememberAmbientModeManager()
            val ambient = ambientModeManager.currentAmbientMode is AmbientMode.Ambient
            val activeScreen = rememberSaveableStateHolder()
            val playbackState by app.repository.activePlaybackState.collectAsStateWithLifecycle()

            LaunchedEffect(ambient) {
                isAmbient = ambient
                syncVisibility(true)
            }

            CompositionLocalProvider(LocalAmbientModeManager provides ambientModeManager) {
                LastWaveWearTheme(artworkUrl = playbackState.artworkUrl) {
                    if (ambient) {
                        AmbientScreen(playbackState)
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
        syncVisibility(true)
    }

    override fun onPause() {
        // The dimmed screen still shows the song.
        if (!isAmbient) syncVisibility(false)
        super.onPause()
    }

    override fun onStop() {
        syncVisibility(false)
        super.onStop()
    }

    private fun syncVisibility(visible: Boolean) {
        lifecycleScope.launch { app.syncClient.setVisible(visible) }
    }
}
