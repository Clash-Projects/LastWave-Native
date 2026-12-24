package com.lastwave.app.tv

import android.Manifest
import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.speech.RecognizerIntent
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.lastwave.app.data.download.TrackDownloadManager
import com.lastwave.app.playback.LinkPlaybackResolver
import com.lastwave.app.playback.MusicPlaybackService
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.ui.navigation.AppRouteNavigator
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.theme.LastWaveTheme
import com.lastwave.app.ui.theme.ThemeViewModel
import com.lastwave.app.util.AppLocaleManager
import dagger.Lazy
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

internal val LocalTvVoiceSearch = staticCompositionLocalOf<() -> Unit> { {} }
internal val LocalTvRequestPermission = staticCompositionLocalOf<(String) -> Unit> { {} }

@AndroidEntryPoint
class TvActivity : FragmentActivity() {
    @Inject lateinit var musicPlayer: Lazy<MusicPlayer>
    @Inject lateinit var linkPlaybackResolver: Lazy<LinkPlaybackResolver>
    @Inject lateinit var navigator: AppRouteNavigator
    @Inject lateinit var downloads: Lazy<TrackDownloadManager>
    @Inject lateinit var appLocaleManager: AppLocaleManager
    @Inject lateinit var settingsPreferences: com.lastwave.app.data.local.SettingsPreferences

    private var systemMessage by mutableStateOf<String?>(null)
    private var touch by mutableStateOf(false)

    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        systemMessage = if (granted) "Permission granted" else "Permission was not granted. Streaming remains available. You can change this in Android Settings."
        if (granted && ContextCompat.checkSelfPermission(this, TrackDownloadManager.getRequiredAudioPermission()) == PackageManager.PERMISSION_GRANTED) {
            lifecycleScope.launch(Dispatchers.IO) {
                try { downloads.get().restoreDownloadsAfterReinstall() }
                catch (cancel: CancellationException) { throw cancel }
                catch (failure: Exception) { android.util.Log.w("LastWaveTv", "Download restore unavailable", failure) }
            }
        }
    }

    private val voiceSearch = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let {
                navigator.navigateTo(Screen.Search.createRoute(it))
            }
        }
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocaleManager.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        volumeControlStream = android.media.AudioManager.STREAM_MUSIC
        if (Build.VERSION.SDK_INT >= 33) {
            lifecycleScope.launch { appLocaleManager.syncFromSystemIfNeeded() }
        } else {
            lifecycleScope.launch {
                settingsPreferences.settings.map { it.appLanguageTag }.distinctUntilChanged().drop(1).collect { recreate() }
            }
        }
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            val theme: ThemeViewModel = hiltViewModel()
            val state by theme.uiState.collectAsStateWithLifecycle()
            LastWaveTheme(state) {
                CompositionLocalProvider(
                    LocalTvVoiceSearch provides ::startVoiceSearch,
                    LocalTvRequestPermission provides ::requestOptionalPermission,
                    LocalTvTouch provides touch,
                ) {
                    TvApp(systemMessage) { systemMessage = null }
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        com.lastwave.app.diagnostics.Diagnostics.flush()
    }

    override fun onDestroy() {
        if (isFinishing) com.lastwave.app.diagnostics.Diagnostics.markCleanShutdown(this)
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        intent ?: return
        when (intent.action) {
            MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH -> {
                val service = Intent(this, MusicPlaybackService::class.java).setAction(intent.action)
                intent.extras?.let { service.putExtras(it) }
                ContextCompat.startForegroundService(this, service)
                navigator.navigateTo("tv_player")
            }
            Intent.ACTION_SEARCH -> navigator.navigateTo(Screen.Search.createRoute(intent.getStringExtra(SearchManager.QUERY).orEmpty()))
            Intent.ACTION_VIEW, Intent.ACTION_SEND -> {
                val uri = intent.data
                if ((uri?.scheme == "lastwave" && uri.host in listOf("jam", "sync")) ||
                    (uri?.scheme in listOf("https", "http") && uri?.host in listOf("jam.clashgram.org", "jam.clashprojects.qd.je"))) {
                    navigator.navigateTo(Screen.Jam.createRoute(uri?.getQueryParameter("code")))
                } else if (uri?.host != "auth-callback") {
                    linkPlaybackResolver.get().handleIntent(intent)
                    navigator.navigateTo("tv_player")
                }
            }
            TrackDownloadManager.ACTION_VIEW_DOWNLOADS -> navigator.navigateTo(Screen.Downloads.route)
        }
        if (intent.getBooleanExtra("tv_now_playing", false)) navigator.navigateTo("tv_player")
    }

    private fun startVoiceSearch() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Search LastWave")
        runCatching { voiceSearch.launch(intent) }.onFailure {
            systemMessage = "Voice input is unavailable on this device. Use Search with the remote or a keyboard."
        }
    }

    private fun requestOptionalPermission(name: String) {
        if (name == Manifest.permission.POST_NOTIFICATIONS && Build.VERSION.SDK_INT < 33) {
            systemMessage = "Notification permission is not needed on this Android version."
            return
        }
        runCatching { permission.launch(name) }.onFailure {
            systemMessage = "This permission cannot be requested on this device. Streaming remains available."
        }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        touch = true
        return super.dispatchTouchEvent(event)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_CENTER) touch = false
        if (event.keyCode == KeyEvent.KEYCODE_BUTTON_B) {
            if (event.action == KeyEvent.ACTION_UP) onBackPressedDispatcher.onBackPressed()
            return true
        }
        if (event.keyCode == KeyEvent.KEYCODE_BUTTON_A) {
            return super.dispatchKeyEvent(KeyEvent(event.downTime, event.eventTime, event.action,
                KeyEvent.KEYCODE_DPAD_CENTER, event.repeatCount, event.metaState, event.deviceId, event.scanCode, event.flags, event.source))
        }
        if (TvMediaKeys.handle(event, musicPlayer.get())) return true
        return super.dispatchKeyEvent(event)
    }
}
