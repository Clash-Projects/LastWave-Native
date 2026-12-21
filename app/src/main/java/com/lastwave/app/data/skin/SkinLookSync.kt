package com.lastwave.app.data.skin

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import javax.inject.Inject
import javax.inject.Singleton

/** Keeps the app's look settings in step with the `looks` of the skins that are on. */
@Singleton
class SkinLookSync @Inject constructor(
    @ApplicationContext context: Context,
    private val store: SkinStore,
    dataStore: DataStore<Preferences>,
) {
    private val restore = SkinLookRestore(
        DataStoreLookSettings(dataStore),
        PrefsLookBackups(context.getSharedPreferences("lastwave_skin_looks", Context.MODE_PRIVATE)),
    )
    private val lock = Mutex()

    /** Never returns: launch it on its own. */
    suspend fun run() {
        store.active.map { SkinLooks.writes(it?.looks.orEmpty()) }.distinctUntilChanged().collect { desired ->
            try {
                lock.withLock { restore.sync(desired) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("SkinLookSync", "could not apply the skin's looks", e)
            }
        }
    }
}

private class DataStoreLookSettings(private val dataStore: DataStore<Preferences>) : LookSettings {

    override suspend fun read(keys: Set<String>): Map<String, String> =
        dataStore.data.first().asMap().entries.filter { it.key.name in keys }.associate { (key, value) ->
            key.name to when (value) {
                is Boolean -> "b:$value"
                is Float -> "f:$value"
                is String -> "s:$value"
                // No look uses any other type; tagged apart so it never equals a value a look writes.
                else -> "x:$value"
            }
        }

    override suspend fun write(changes: Map<String, String?>) {
        dataStore.edit { p ->
            changes.forEach { (name, value) ->
                if (value?.startsWith("x:") == true) return@forEach
                p.asMap().keys.filter { it.name == name }.forEach { p.remove(it) }
                if (value != null) p.put(name, value)
            }
        }
    }

    private fun MutablePreferences.put(name: String, value: String) {
        val raw = value.drop(2)
        when (value.take(2)) {
            "b:" -> raw.toBooleanStrictOrNull()?.let { this[booleanPreferencesKey(name)] = it }
            "f:" -> raw.toFloatOrNull()?.let { this[floatPreferencesKey(name)] = it }
            "s:" -> this[stringPreferencesKey(name)] = raw
        }
    }
}

internal class PrefsLookBackups(private val prefs: android.content.SharedPreferences) : LookBackups {

    override fun all(): Map<String, LookBackup> =
        prefs.all.mapNotNull { (key, value) -> (value as? String)?.let(::decode)?.let { key to it } }.toMap()

    // commit, not apply: the backup must be on disk before the setting it guards changes.
    override fun put(key: String, backup: LookBackup?) {
        prefs.edit().apply { if (backup == null) remove(key) else putString(key, encode(backup)) }.commit()
    }

    private fun encode(b: LookBackup) = JsonObject(
        buildMap {
            b.original?.let { put("original", JsonPrimitive(it)) }
            put("set", JsonPrimitive(b.set))
            b.prior?.let { put("prior", JsonPrimitive(it)) }
            put("confirmed", JsonPrimitive(b.confirmed))
            put("released", JsonPrimitive(b.released))
        },
    ).toString()

    private fun decode(text: String): LookBackup? {
        val o = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
        fun s(key: String) = (o[key] as? JsonPrimitive)?.contentOrNull
        fun b(key: String) = (o[key] as? JsonPrimitive)?.booleanOrNull ?: false
        return LookBackup(s("original"), s("set") ?: return null, s("prior"), b("confirmed"), b("released"))
    }
}
