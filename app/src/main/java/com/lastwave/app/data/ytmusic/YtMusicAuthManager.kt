package com.lastwave.app.data.ytmusic

import android.util.Log
import android.webkit.CookieManager
import android.webkit.WebStorage
import java.security.MessageDigest
import kotlin.coroutines.resume
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Holds the connected YouTube Music account's session cookies and derives the
 * per-request SAPISIDHASH Authorization header that InnerTube write endpoints
 * require (same scheme music.youtube.com itself uses in the browser).
 *
 * Cookies are captured by [com.lastwave.app.ui.settings.YouTubeLoginScreen]'s
 * WebView sign-in flow and persisted via [YtMusicPreferences].
 */
@Singleton
class YtMusicAuthManager @Inject constructor(
    private val preferences: YtMusicPreferences,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val connectionLoaded = CompletableDeferred<Unit>()
    private val _connection = MutableStateFlow(YtConnection.DISCONNECTED)
    val connection: StateFlow<YtConnection> = _connection.asStateFlow()

    init {
        scope.launch {
            runCatching {
                preferences.connection.collect {
                    _connection.value = it
                    connectionLoaded.complete(Unit)
                }
            }.onFailure {
                connectionLoaded.complete(Unit)
                Log.w(TAG, "Failed to observe YT connection", it)
            }
        }
    }

    /** SAPISID token, extracted with SAPISID falling back to __Secure-3PAPISID if absent. */
    fun sapisid(account: YtConnection = connection.value): String? =
        account.cookies["SAPISID"]
            ?: account.cookies[COOKIE_SAPISID_PRIMARY]
            ?: account.cookies["APISID"]

    fun cookieHeaderValue(account: YtConnection = connection.value): String? {
        val cookies = account.cookies
        if (cookies.isEmpty()) return null
        return cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    suspend fun awaitLoadedConnection(): YtConnection {
        // Waiting for a captured preference value can hang forever if an
        // optimistic login/signout has already moved past that value.
        connectionLoaded.await()
        return connection.value
    }

    /**
     * Builds `SAPISIDHASH <unix_ts>_<sha1(ts SP sapisid SP origin)>` — the
     * reverse-engineered scheme documented at stackoverflow.com/a/32065323
     * and used by every InnerTube client with credentials.
     */
    fun authorizationHeaderValue(origin: String = AUTH_ORIGIN, account: YtConnection = connection.value): String? {
        val sapisid = sapisid(account) ?: return null
        val timestamp = System.currentTimeMillis() / 1000
        val payload = "$timestamp $sapisid $origin"
        val digest = MessageDigest.getInstance("SHA-1").digest(payload.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }
        return "SAPISIDHASH ${timestamp}_$hex"
    }

    suspend fun connect(rawCookieHeader: String, accountName: String, channelHandle: String?, photoUrl: String?) {
        val cookies = parseCookieHeader(rawCookieHeader)
        if (cookies.isEmpty()) return
        val name = accountName.ifBlank { "Google account" }
        // Optimistic in-memory update: DataStore persistence + Flow
        // re-collection is async and loses the race against an immediate
        // verify on slow devices, which then see DISCONNECTED and report
        // "YouTube rejected the session" for a perfectly good session.
        // Matches what saveConnection persists (fresh login resets channel
        // selection), so the collector converges to the same value.
        _connection.value = YtConnection(
            cookies = cookies,
            accountName = name,
            channelHandle = channelHandle,
            photoUrl = photoUrl,
        )
        preferences.saveConnection(cookies, name, channelHandle, photoUrl)
    }

    suspend fun updateAccountIdentity(accountName: String, channelHandle: String?, photoUrl: String?) {
        val current = connection.value
        if (!current.isConnected) return
        // A display-identity refresh must never reset the selected channel.
        preferences.saveConnection(
            current.cookies,
            accountName,
            channelHandle,
            photoUrl,
            onBehalfOfUser = current.onBehalfOfUser,
            authUserIndex = current.authUserIndex,
            pageId = current.pageId,
        )
    }

    /** Clears cookies + identity AND the local→remote mapping table, and
     *  wipes the WebView's own cookie jar so a later sign-in can never
     *  auto-capture the previous account's stale session. */
    suspend fun signOut() {
        _connection.value = YtConnection.DISCONNECTED
        preferences.clearConnection()
        runCatching {
            withContext(Dispatchers.Main) {
                val cm = CookieManager.getInstance()
                suspendCancellableCoroutine<Boolean> { cont ->
                    cm.removeAllCookies { result ->
                        if (cont.isActive) cont.resume(result)
                    }
                }
                cm.flush()
                WebStorage.getInstance().deleteAllData()
            }
        }
    }

    /**
     * Attempts to read updated session cookies from Android's system CookieManager.
     * If valid credentials are found and differ from the active connection,
     * updates the connection in preferences automatically.
     * Returns true if fresh cookies were found and saved.
     */
    suspend fun refreshCookiesFromCookieManager(): Boolean = withContext(Dispatchers.IO) {
        val current = connection.value
        if (!current.isConnected) return@withContext false

        try {
            val cm = CookieManager.getInstance()
            cm.flush()
            val domains = listOf(
                "https://music.youtube.com",
                "https://www.youtube.com",
                "https://accounts.google.com",
                "https://youtube.com",
            )
            val combined = domains.mapNotNull { cm.getCookie(it)?.takeIf(String::isNotBlank) }
                .joinToString("; ")
            if (combined.isBlank()) return@withContext false
            val cookies = parseCookieHeader(combined)
            val hasSapisid = cookies.containsKey("SAPISID") || cookies.containsKey(COOKIE_SAPISID_PRIMARY) || cookies.containsKey("APISID")
            val hasSid = cookies.containsKey("SID") || cookies.containsKey("__Secure-3PSID")
            if (!hasSapisid || !hasSid) return@withContext false

            if (current.cookies == cookies) return@withContext false

            preferences.saveConnection(
                cookies = cookies,
                accountName = current.accountName.ifBlank { "Google account" },
                channelHandle = current.channelHandle,
                photoUrl = current.photoUrl,
                onBehalfOfUser = current.onBehalfOfUser,
                authUserIndex = current.authUserIndex,
                pageId = current.pageId,
            )
            Log.i(TAG, "Auto-refreshed YouTube Music session cookies from CookieManager")
            true
        } catch (e: Throwable) {
            Log.w(TAG, "Could not auto-refresh cookies from CookieManager", e)
            false
        }
    }


    private fun parseCookieHeader(raw: String): Map<String, String> =
        raw.split(';')
            .mapNotNull { pair ->
                val idx = pair.indexOf('=')
                if (idx <= 0) null else {
                    val name = pair.substring(0, idx).trim()
                    val value = pair.substring(idx + 1).trim()
                    if (name.isBlank() || value.isBlank()) null else name to value
                }
            }
            .toMap()

    private companion object {
        const val TAG = "YtMusicAuthManager"
        const val COOKIE_SAPISID_PRIMARY = "__Secure-3PAPISID"
        const val AUTH_ORIGIN = "https://music.youtube.com"
    }
}
