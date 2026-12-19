package com.lastwave.app.data.backup

/**
 * Session state that belongs to one device and therefore never travels in the
 * exported backup file.
 *
 * The backup is a plain-text JSON file the app writes for the user to keep or
 * move between devices, and `BackupRepository` snapshots every preference it
 * finds. That copied the YouTube Music cookie jar and the Spotify session
 * tokens into the file: anyone holding those strings is signed in as the user,
 * on any device, until they expire.
 *
 * The YouTube connection is excluded as a whole bundle, not just the cookies.
 * [com.lastwave.app.data.ytmusic.YtConnection.isConnected] is
 * `cookies.isNotEmpty() && accountName.isNotBlank()`, and the channel
 * delegation fields ([AUTH_USER_INDEX], [ON_BEHALF_OF_USER], [PAGE_ID]) belong
 * to the same session. Keeping the cookies while restoring another device's
 * account name would leave the app connected to one account's cookies under
 * another account's identity, and a backup taken before YouTube was connected
 * would silently break the connection it did preserve.
 *
 * Last.fm, ListenBrainz and Libre.fm keys are deliberately not listed here: the
 * restore path already treats them as an explicit user choice
 * (`preserveSignedInSession`), and their round trip is covered by
 * `BackupScrobblerCredentialsTest`.
 */
internal object BackupSecrets {
    /** YouTube Music session: cookies plus the identity the cookies resolve to. */
    const val YT_COOKIES = "ytm_cookies"
    const val YT_ACCOUNT_NAME = "ytm_account_name"
    const val YT_CHANNEL_HANDLE = "ytm_channel_handle"
    const val YT_PHOTO_URL = "ytm_photo_url"
    const val YT_CONNECTED_AT = "ytm_connected_at"
    const val YT_ON_BEHALF_OF_USER = "ytm_on_behalf_of_user"
    const val YT_AUTH_USER_INDEX = "ytm_auth_user_index"
    const val YT_PAGE_ID = "ytm_page_id"

    /** Spotify session cookie and the tokens minted from it. */
    const val SPOTIFY_SP_DC = "spotify_sp_dc"
    const val SPOTIFY_PERSONAL_TOKEN = "spotify_personal_token"
    const val SPOTIFY_PERSONAL_TOKEN_EXPIRES = "spotify_personal_token_expires"
    const val SPOTIFY_CLIENT_TOKEN = "spotify_client_token"
    const val SPOTIFY_CLIENT_TOKEN_EXPIRES = "spotify_client_token_expires"

    private val EXCLUDED_KEYS = setOf(
        YT_COOKIES, YT_ACCOUNT_NAME, YT_CHANNEL_HANDLE, YT_PHOTO_URL,
        YT_CONNECTED_AT, YT_ON_BEHALF_OF_USER, YT_AUTH_USER_INDEX, YT_PAGE_ID,
        SPOTIFY_SP_DC, SPOTIFY_PERSONAL_TOKEN, SPOTIFY_PERSONAL_TOKEN_EXPIRES,
        SPOTIFY_CLIENT_TOKEN, SPOTIFY_CLIENT_TOKEN_EXPIRES,
    )

    /** True when [key] holds session state that must stay off disk in a shareable file. */
    fun isExcluded(key: String): Boolean = key in EXCLUDED_KEYS
}
