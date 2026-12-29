package com.lastwave.app.data.local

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
            it[stringPreferencesKey("lw_http_addons_json")] = "private endpoint"
        }
        val exported = SettingsTransfer(source, androidx.test.core.app.ApplicationProvider.getApplicationContext()).export()
        assertFalse(exported.contains("secret"))
        assertFalse(exported.contains("private endpoint"))
        val target = Store()
        SettingsTransfer(target, androidx.test.core.app.ApplicationProvider.getApplicationContext()).apply(exported)
        assertEquals(true, target.data.value[booleanPreferencesKey("lw_dynamic_now_playing")])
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
}
