package com.lastwave.app.tv

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.compose.runtime.staticCompositionLocalOf
import com.lastwave.app.data.download.TrackDownloadManager
import com.lastwave.app.data.local.SettingsPreferences
import com.lastwave.app.data.playlist.TrackLikeController
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.automix.api.AutoMixPreferences
import com.lastwave.app.playback.automix.api.AutoMixSettings
import com.lastwave.app.playback.automix.api.ThermalProfile
import com.lastwave.app.playback.automix.api.TransitionDurationMode
import com.lastwave.app.ui.player.PlayerViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal val LocalTvPlayerViewModel = staticCompositionLocalOf<PlayerViewModel?> { null }

@HiltViewModel
class TvPlayerViewModel @Inject constructor(
    private val autoMixPreferences: AutoMixPreferences,
    private val settingsPreferences: SettingsPreferences,
    private val downloads: TrackDownloadManager,
    private val likes: TrackLikeController,
    private val applicationScope: CoroutineScope,
) : ViewModel() {
    val autoMix = autoMixPreferences.settings.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000), AutoMixSettings(),
    )
    val likedKeys = likes.likedTrackKeys
    val downloadProgress = downloads.downloads
    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()

    fun isLiked(track: PlayableTrack, keys: Set<String>) = likes.isLiked(track, keys)

    fun download(track: PlayableTrack, quality: Int? = null) {
        downloads.downloadTrack(
            title = track.title, artist = track.artist, album = track.album,
            artworkUrl = track.artworkUrl, videoId = track.videoId,
            durationMs = track.durationMs, qualityOverride = quality,
        )
        _message.value = "Download queued. Progress is available in Downloads."
    }

    fun cancelDownload(track: PlayableTrack) = downloads.cancelDownload(track.title, track.artist)
    fun setAutoMix(enabled: Boolean) = save {
        autoMixPreferences.setAutoMixEnabled(enabled)
        if (enabled) settingsPreferences.setCrossfadeEnabled(false)
    }
    fun setDurationMode(mode: TransitionDurationMode) = save { autoMixPreferences.setDurationMode(mode) }
    fun setDuration(seconds: Int) = save { autoMixPreferences.setTargetDurationSeconds(seconds.coerceIn(12, 30)) }
    fun setSweeps(enabled: Boolean) = save { autoMixPreferences.setSpectralFilterSweepsEnabled(enabled) }
    fun setThermalProfile(profile: ThermalProfile) = save { autoMixPreferences.setThermalProfile(profile) }
    fun setCrossfade(enabled: Boolean) = save {
        settingsPreferences.setCrossfadeEnabled(enabled)
        if (enabled) autoMixPreferences.setAutoMixEnabled(false)
    }
    fun setCrossfadeSeconds(seconds: Int) = save { settingsPreferences.setCrossfadeSeconds(seconds.coerceIn(1, 12)) }

    private fun save(block: suspend () -> Unit) {
        // Settings writes must finish even when Back immediately removes this destination.
        applicationScope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _message.value = error.message ?: "Couldn't save the setting"
            }
        }
    }
}
