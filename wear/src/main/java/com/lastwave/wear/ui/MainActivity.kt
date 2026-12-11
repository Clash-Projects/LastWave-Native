package com.lastwave.wear.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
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
        // AndroidX AmbientLifecycleObserverImpl throws IllegalStateException inside its ON_CREATE
        // callback (dispatched after Activity.onCreate returns) when com.google.android.wearable
        // is absent (LASTWAVE-WEAR-1). Check library availability up front and guard callbacks too.
        if (packageManager.systemSharedLibraryNames?.contains("com.google.android.wearable") != true) {
            return
        }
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
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            private inline fun forward(block: () -> Unit) {
                try {
                    block()
                } catch (_: IllegalStateException) {
                    lifecycle.removeObserver(this)
                } catch (_: LinkageError) {
                    lifecycle.removeObserver(this)
                }
            }

            override fun onCreate(owner: LifecycleOwner) = forward { observer.onCreate(owner) }
            override fun onStart(owner: LifecycleOwner) = forward { observer.onStart(owner) }
            override fun onResume(owner: LifecycleOwner) = forward { observer.onResume(owner) }
            override fun onPause(owner: LifecycleOwner) = forward { observer.onPause(owner) }
            override fun onStop(owner: LifecycleOwner) = forward { observer.onStop(owner) }
            override fun onDestroy(owner: LifecycleOwner) = forward { observer.onDestroy(owner) }
        })
    }

    private fun syncVisibility(visible: Boolean) {
        lifecycleScope.launch { app.syncClient.setVisible(visible) }
    }
}
