package com.lastwave.app.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

data class ScrobblerSettings(
    /** Mirrors Last.fm's own scrobble.updateNowPlaying call — shows "now
     *  playing" on your profile immediately, separate from the actual
     *  scrobble which only submits once the track has played long enough. */
    val submitNowPlaying: Boolean = true,
)

@Singleton
class ScrobblerPreferences @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    private object Keys {
        val SUBMIT_NOW_PLAYING = booleanPreferencesKey("lw_scrobbler_now_playing")
    }

    val settings: Flow<ScrobblerSettings> = dataStore.data
        .recoverPreferences("ScrobblerPreferences")
        .map { p ->
            ScrobblerSettings(
                submitNowPlaying = p.readSafely(Keys.SUBMIT_NOW_PLAYING) ?: true,
            )
        }

    suspend fun setSubmitNowPlaying(enabled: Boolean) {
        dataStore.edit { it[Keys.SUBMIT_NOW_PLAYING] = enabled }
    }
}
