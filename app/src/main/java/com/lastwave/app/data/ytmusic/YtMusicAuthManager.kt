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
        // The sign-in time is part of the account key, so both must carry the same one.
        val connectedAt = System.currentTimeMillis()
        _connection.value = YtConnection(
            cookies = cookies,
            accountName = name,
            channelHandle = channelHandle,
            photoUrl = photoUrl,
            connectedAtMillis = connectedAt,
        )
        preferences.saveConnection(cookies, name, channelHandle, photoUrl, connectedAtMillis = connectedAt)
    }

    suspend fun updateAccountIdentity(accountName: String, channelHandle: String?, photoUrl: String?) {
        val current = connection.value
        if (!current.isConnected) return
        val name = accountName.ifBlank { return }
        _connection.value = current.copy(
            accountName = name,
            channelHandle = channelHandle,
            photoUrl = photoUrl,
        )
        // Reuse atomic identity+channel write so timestamps and syncEnabled stay untouched.
        preferences.saveChannelSelection(
            onBehalfOfUser = current.onBehalfOfUser,
            authUserIndex = current.authUserIndex,
            accountName = name,
            channelHandle = channelHandle,
            photoUrl = photoUrl,
            pageId = current.pageId,
        )
    }

    /** Optimistically switches the active channel and persists it atomically. */
    suspend fun selectChannel(
        onBehalfOfUser: String?,
        authUserIndex: Int?,
        accountName: String,
        channelHandle: String?,
        photoUrl: String?,
        pageId: String = "",
    ) {
        val current = connection.value
        if (!current.isConnected) return
        _connection.value = current.copy(
            onBehalfOfUser = onBehalfOfUser?.takeIf { it.isNotBlank() },
            authUserIndex = authUserIndex,
            accountName = accountName,
            channelHandle = channelHandle,
            photoUrl = photoUrl,
            pageId = pageId,
        )
        preferences.saveChannelSelection(
            onBehalfOfUser = onBehalfOfUser,
            authUserIndex = authUserIndex,
            accountName = accountName,
            channelHandle = channelHandle,
            photoUrl = photoUrl,
            pageId = pageId,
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
     * updates only the cookies in memory and preferences (preserving channel,
     * connectedAtMillis, and syncEnabled). Returns true if fresh cookies were saved.
     */
    suspend fun refreshCookiesFromCookieManager(): Boolean =
        refreshCookiesForAccount(connection.value) != null

    /** Refreshes cookies only if [expected] is still the active connection. */
    suspend fun refreshCookiesForAccount(expected: YtConnection): YtConnection? = withContext(Dispatchers.IO) {
        if (!expected.isConnected || connection.value != expected) return@withContext null
        try {
            val raw = readYouTubeSessionCookies() ?: return@withContext null
            val cookies = parseCookieHeader(raw)
            if (!hasRequiredSessionTokens(cookies) || expected.cookies == cookies) return@withContext null
            // Re-check before mutating so a sign-out or channel switch during flush wins.
            if (connection.value != expected) return@withContext null
            val updated = expected.copy(cookies = cookies)
            _connection.value = updated
            preferences.saveRefreshedCookies(cookies)
            Log.i(TAG, "Auto-refreshed YouTube Music session cookies from CookieManager")
            updated
        } catch (e: Throwable) {
            Log.w(TAG, "Could not auto-refresh cookies from CookieManager", e)
            null
        }
    }

    companion object {
        private const val TAG = "YtMusicAuthManager"
        const val PLACEHOLDER_ACCOUNT_NAME = "Google account"
        private const val COOKIE_SAPISID_PRIMARY = "__Secure-3PAPISID"
        private const val AUTH_ORIGIN = "https://music.youtube.com"
        // Lowest -> highest precedence so music.youtube.com cookies always win over accounts/youtube.com.
        internal val YOUTUBE_COOKIE_DOMAINS = listOf(
            "https://youtube.com",
            "https://accounts.google.com",
            "https://www.youtube.com",
            "https://music.youtube.com",
        )

        fun isMusicYouTubeUrl(url: String?): Boolean {
            if (url.isNullOrBlank()) return false
            return runCatching {
                java.net.URI(url).host?.equals("music.youtube.com", ignoreCase = true) == true
            }.getOrDefault(false)
        }

        fun hasRequiredSessionTokens(cookies: Map<String, String>): Boolean {
            val hasSapisid = cookies.containsKey("SAPISID") ||
                cookies.containsKey(COOKIE_SAPISID_PRIMARY) ||
                cookies.containsKey("APISID")
            val hasSid = cookies.containsKey("SID") || cookies.containsKey("__Secure-3PSID")
            return hasSapisid && hasSid
        }

        fun hasRequiredSessionTokens(raw: String?): Boolean =
            !raw.isNullOrBlank() && hasRequiredSessionTokens(parseCookieHeader(raw))

        fun parseCookieHeader(raw: String): Map<String, String> =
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

        internal fun mergeCookiesByPrecedence(domainCookies: List<String?>): Map<String, String> {
            val merged = linkedMapOf<String, String>()
            for (raw in domainCookies) {
                if (raw.isNullOrBlank()) continue
                parseCookieHeader(raw).forEach { (name, value) -> merged[name] = value }
            }
            return merged
        }

        fun readYouTubeSessionCookies(): String? = try {
            val cm = CookieManager.getInstance()
            cm.flush()
            val merged = mergeCookiesByPrecedence(YOUTUBE_COOKIE_DOMAINS.map { cm.getCookie(it) })
            if (merged.isEmpty()) null else merged.entries.joinToString("; ") { "${it.key}=${it.value}" }
        } catch (_: Exception) {
            null
        } catch (_: LinkageError) {
            null
        }
    }
}
