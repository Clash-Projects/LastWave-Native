package com.lastwave.wear.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.lastwave.core.sync.WearCachePreferences
import com.lastwave.core.sync.WearYtAuthPayload
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.wearDataStore by preferencesDataStore(name = "lastwave_wear_prefs")

enum class OutputMode {
    PHONE,
    WATCH,
}

class WearPreferences(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true }

    private object Keys {
        val MAX_CACHE_BYTES = longPreferencesKey("max_cache_bytes")
        val OUTPUT_MODE = stringPreferencesKey("output_mode")
        val ALBUM_ART_BACKGROUND = booleanPreferencesKey("album_art_background")
        val VISITOR_DATA = stringPreferencesKey("innertube_visitor_data")
        val YT_AUTH_JSON = stringPreferencesKey("yt_auth_json")
    }

    val maxCacheBytesFlow: Flow<Long> = context.wearDataStore.data
        .map { prefs -> prefs[Keys.MAX_CACHE_BYTES] ?: WearCachePreferences.DEFAULT_CACHE_CAP_BYTES }

    val outputModeFlow: Flow<OutputMode> = context.wearDataStore.data
        .map { prefs ->
            if (prefs[Keys.OUTPUT_MODE] == OutputMode.WATCH.name) OutputMode.WATCH else OutputMode.PHONE
        }

    val albumArtBackgroundFlow: Flow<Boolean> = context.wearDataStore.data
        .map { prefs -> prefs[Keys.ALBUM_ART_BACKGROUND] ?: true }

    val visitorDataFlow: Flow<String?> = context.wearDataStore.data
        .map { prefs -> prefs[Keys.VISITOR_DATA]?.takeIf { it.isNotBlank() } }

    val ytAuthFlow: Flow<WearYtAuthPayload?> = context.wearDataStore.data
        .map { prefs ->
            val raw = prefs[Keys.YT_AUTH_JSON] ?: return@map null
            runCatching { json.decodeFromString<WearYtAuthPayload>(raw) }
                .getOrNull()
                ?.takeIf { it.isConnected }
        }

    suspend fun getMaxCacheBytes(): Long = maxCacheBytesFlow.first()

    suspend fun setMaxCacheBytes(bytes: Long) {
        context.wearDataStore.edit { it[Keys.MAX_CACHE_BYTES] = bytes }
    }

    suspend fun setOutputMode(mode: OutputMode) {
        context.wearDataStore.edit { it[Keys.OUTPUT_MODE] = mode.name }
    }

    suspend fun setAlbumArtBackground(enabled: Boolean) {
        context.wearDataStore.edit { it[Keys.ALBUM_ART_BACKGROUND] = enabled }
    }

    suspend fun getVisitorData(): String? = visitorDataFlow.first()

    suspend fun setVisitorData(visitorData: String?) {
        context.wearDataStore.edit { prefs ->
            if (visitorData.isNullOrBlank()) prefs.remove(Keys.VISITOR_DATA)
            else prefs[Keys.VISITOR_DATA] = visitorData
        }
    }

    suspend fun setYtAuth(payload: WearYtAuthPayload?) {
        context.wearDataStore.edit { prefs ->
            if (payload == null || !payload.isConnected) {
                prefs.remove(Keys.YT_AUTH_JSON)
            } else {
                prefs[Keys.YT_AUTH_JSON] = json.encodeToString(payload)
            }
        }
    }
}
