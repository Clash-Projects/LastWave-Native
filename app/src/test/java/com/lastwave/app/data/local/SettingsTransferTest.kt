package com.lastwave.app.data.local

import kotlinx.coroutines.flow.first
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SettingsTransferTest {
    private class Store : DataStore<Preferences> {
        override val data = MutableStateFlow<Preferences>(emptyPreferences())
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            transform(data.value).also { data.value = it }
    }

    @Test fun roundTripKeepsTypesAndLeavesCredentialsPrivate() = runTest {
        val source = Store()
        source.edit {
            it[booleanPreferencesKey("lw_dynamic_now_playing")] = true
            it[stringPreferencesKey("session_key")] = "secret"
            it[stringPreferencesKey("lw_jam_display_name")] = "personal"
            it[stringPreferencesKey("lw_liked_songs_local_only")] = "personal"
            it[stringSetPreferencesKey("lw_watch_synced_playlist_ids")] = setOf("personal")
            it[stringPreferencesKey("lw_http_addons_json")] = "private endpoint"
        }
        val exported = SettingsTransfer(source, androidx.test.core.app.ApplicationProvider.getApplicationContext()).export()
        assertFalse(exported.contains("secret"))
        assertFalse(exported.contains("personal"))
        assertFalse(exported.contains("private endpoint"))
        val target = Store()
        target.edit {
            it[stringPreferencesKey("lw_app_font")] = "old font"
            it[stringPreferencesKey("session_key")] = "receiver secret"
        }
        SettingsTransfer(target, androidx.test.core.app.ApplicationProvider.getApplicationContext()).apply(exported)
        assertEquals(true, target.data.value[booleanPreferencesKey("lw_dynamic_now_playing")])
        assertNull(target.data.value[stringPreferencesKey("lw_app_font")])
        assertEquals("receiver secret", target.data.value[stringPreferencesKey("session_key")])
    }

    @Test fun invalidTypeDoesNotPartiallyApply() = runTest {
        val store = Store()
        val transfer = SettingsTransfer(store, androidx.test.core.app.ApplicationProvider.getApplicationContext())
        val file = JSONObject().put("format", "cplw").put("version", 1)
            .put("settings", JSONObject().put("lw_dynamic_now_playing", "wrong type"))
        try {
            transfer.apply(file.toString())
            fail("must reject mismatched preference types")
        } catch (_: IllegalArgumentException) { }
        assertTrue(store.data.value.asMap().isEmpty())
    }

    @Test fun cancelledAndUnsupportedFilesLeaveDataUntouched() = runTest {
        val store = Store()
        val key = booleanPreferencesKey("lw_amoled")
        store.edit { it[key] = true }
        val transfer = SettingsTransfer(store, androidx.test.core.app.ApplicationProvider.getApplicationContext())
        fun file(values: JSONObject) = JSONObject().put("format", "cplw").put("version", 1)
            .put("settings", values).toString()
        // Opening then cancelling validates without calling apply.
        transfer.validate(file(JSONObject().put("lw_amoled", false)))
        assertEquals(true, store.data.value[key])
        for (invalid in listOf(file(JSONObject().put("token", "private")),
            file(JSONObject().put("lw_pinned_home_sections", org.json.JSONArray().put(42))),
            """{"type":"lastwave-backup","schemaVersion":9}""")) {
            assertTrue(runCatching { transfer.apply(invalid) }.isFailure)
            assertEquals(true, store.data.value[key])
        }
    }

    @Test fun mixedPresetSurvivesReopeningIndependentlyOfTheme() = runTest {
        val store = Store()
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        SettingsPreferences(store, context).setAppFont(AppFont.IOS_STYLE)
        assertEquals(AppFont.IOS_STYLE, SettingsPreferences(store, context).settings.first().appFont)
        assertFalse(ThemePreferences(store).prefs.first().iosTheme)
        assertFalse(store.data.value.asMap().values.any { it.toString().contains("typeface") })
    }
}
