package com.lastwave.app.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ProfileImagePreferences @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    externalScope: CoroutineScope,
) {
    private val imageKey = stringPreferencesKey("quick_actions_profile_image")
    private val displayNameKey = stringPreferencesKey("quick_actions_display_name")

    val image = dataStore.data.recoverPreferences("ProfileImagePreferences")
        .map { it.readSafely(imageKey)?.takeIf(String::isNotBlank) }
        .stateIn(externalScope, SharingStarted.Eagerly, null)

    /** Unlike [displayName], its first value is the saved one and never a placeholder. */
    val savedDisplayName = dataStore.data.recoverPreferences("ProfileImagePreferences")
        .map { it.readSafely(displayNameKey)?.trim()?.takeIf(String::isNotBlank) }

    val displayName = savedDisplayName
        .stateIn(externalScope, SharingStarted.Eagerly, null)

    suspend fun setImage(uri: String?) {
        dataStore.edit { preferences ->
            if (uri.isNullOrBlank()) preferences.remove(imageKey)
            else preferences[imageKey] = uri
        }
    }

    suspend fun setDisplayName(name: String?) {
        val cleaned = name?.trim()?.takeIf(String::isNotBlank)
        dataStore.edit { preferences ->
            if (cleaned == null) preferences.remove(displayNameKey)
            else preferences[displayNameKey] = cleaned
        }
    }
}
