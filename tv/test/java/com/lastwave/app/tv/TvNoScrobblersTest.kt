package com.lastwave.app.tv

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.local.SessionPreferences
import com.lastwave.app.data.local.awaitLoadedSession
import com.lastwave.app.data.scrobbler.ExtraScrobblerPreferences
import com.lastwave.app.data.scrobbler.ExtraService
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TvNoScrobblersTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun `accounts from an older version or a phone backup stay unused`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val store = PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "test.preferences_pb") }
        store.edit {
            it[stringPreferencesKey("lw_username")] = "listener"
            it[stringPreferencesKey("lw_sessionkey")] = "session"
            it[stringPreferencesKey("lw_lb_token")] = "token"
        }
        val session = SessionPreferences(store, scope)
        withTimeout(10_000) {
            assertThat(session.awaitLoadedSession().username).isEmpty()
            assertThat(session.awaitLoadedSession().sessionKey).isEmpty()
            // They skip the welcome page all the same.
            assertThat(session.guestMode.first { it }).isTrue()
            assertThat(ExtraScrobblerPreferences(store).current(ExtraService.LISTENBRAINZ).connected).isFalse()
        }
        scope.cancel()
    }
}
