package com.lastwave.wear.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.ambient.AmbientLifecycleObserver
import com.lastwave.wear.WearApp
import com.lastwave.wear.ui.theme.LastWaveWearTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val app by lazy { WearApp.instance }
    private var ambient by mutableStateOf(false)
    private val ambientObserver by lazy {
        AmbientLifecycleObserver(this, object : AmbientLifecycleObserver.AmbientLifecycleCallback {
            override fun onEnterAmbient(ambientDetails: AmbientLifecycleObserver.AmbientDetails) {
                ambient = true
                syncVisibility(false)
            }
            override fun onExitAmbient() {
                ambient = false
                syncVisibility(true)
            }
        })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycle.addObserver(ambientObserver)
        setContent {
            val activeScreen = rememberSaveableStateHolder()
            val playbackState by app.repository.activePlaybackState.collectAsStateWithLifecycle()
            LastWaveWearTheme(artworkUrl = playbackState.artworkUrl) {
                if (ambient) {
                    // A blank ambient surface prevents burn-in and needs no position timer.
                    Box(Modifier.fillMaxSize())
                } else activeScreen.SaveableStateProvider("active") { WearAppRoot(app) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        syncVisibility(!ambient)
    }

    override fun onPause() {
        syncVisibility(false)
        super.onPause()
    }

    private fun syncVisibility(visible: Boolean) {
        lifecycleScope.launch { app.syncClient.setVisible(visible) }
    }
}
