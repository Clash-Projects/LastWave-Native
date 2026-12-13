package com.lastwave.app.data.backup

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BackupSecretsTest {
    @Test
    fun `youtube session travels as one bundle`() {
        // isConnected is cookies.isNotEmpty() && accountName.isNotBlank(), and the
        // channel fields belong to the same session, so they are excluded together.
        listOf(
            "ytm_cookies",
            "ytm_account_name",
            "ytm_channel_handle",
            "ytm_photo_url",
            "ytm_connected_at",
            "ytm_on_behalf_of_user",
            "ytm_auth_user_index",
            "ytm_page_id",
        ).forEach { key -> assertThat(BackupSecrets.isExcluded(key)).isTrue() }
    }

    @Test
    fun `spotify session stays out of the backup file`() {
        listOf(
            "spotify_sp_dc",
            "spotify_personal_token",
            "spotify_personal_token_expires",
            "spotify_client_token",
            "spotify_client_token_expires",
        ).forEach { key -> assertThat(BackupSecrets.isExcluded(key)).isTrue() }
    }

    @Test
    fun `settings, library and playlist data stay in the backup file`() {
        listOf(
            "lw_lyrics_style",
            "ytm_sync_enabled",
            "ytm_history_sync_enabled",
            "ytm_synced_playlist_ids",
            "ytm_playlist_mappings",
            "ytm_library_playlist_cache",
            "ytm_hidden_library_playlist_ids",
            "ytm_pinned_library_playlist_ids",
            "ytm_last_sync_at",
            "spotify_canvas_enabled",
            "spotify_device_id",
            // Last.fm round-trips on purpose; see BackupSecrets and preserveSignedInSession.
            "lw_sessionkey",
        ).forEach { key -> assertThat(BackupSecrets.isExcluded(key)).isFalse() }
    }
}
