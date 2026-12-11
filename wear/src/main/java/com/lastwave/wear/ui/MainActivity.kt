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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        registerAmbientObserver()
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

    private fun registerAmbientObserver() {
        // AndroidX AmbientLifecycleObserverImpl throws IllegalStateException in onCreate when the
        // com.google.android.wearable shared library is absent on the host device (LASTWAVE-WEAR-1).
        val observer = runCatching {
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
        }.getOrNull() ?: return
        try {
            lifecycle.addObserver(observer)
        } catch (_: IllegalStateException) {
            lifecycle.removeObserver(observer)
        } catch (_: LinkageError) {
            lifecycle.removeObserver(observer)
        }
    }

    private fun syncVisibility(visible: Boolean) {
        lifecycleScope.launch { app.syncClient.setVisible(visible) }
    }
}
