package com.lastwave.app.data.music

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Base64
import com.lastwave.app.data.local.AppLanguage
import com.lastwave.app.data.local.SettingsPreferences
import com.lastwave.app.data.local.appLocale
import com.lastwave.app.data.generate.normalizeTrackText
import com.lastwave.app.data.podcast.PodcastEpisode
import com.lastwave.app.data.podcast.PodcastEpisodePage
import com.lastwave.app.data.podcast.PodcastParser
import com.lastwave.app.data.podcast.PodcastShelf
import com.lastwave.app.data.podcast.PodcastShowPage
import java.util.Locale
import com.lastwave.app.data.music.potoken.BotGuardTokenGenerator
import com.lastwave.app.data.music.potoken.PoTokenResult
import com.lastwave.app.data.ytmusic.YtMusicAuthManager
import com.lastwave.app.data.ytmusic.YtConnection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random
import javax.inject.Inject
import javax.inject.Singleton


internal fun InnerTubeMusicApi.isLoggedOutResponse(root: JsonObject): Boolean {
    val error = root.obj("error")
    if (error != null) {
        val code = (error["code"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull()
        val status = error.string("status").orEmpty()
        if (code == 401 || code == 403 ||
            status.equals("UNAUTHENTICATED", ignoreCase = true) ||
            status.equals("PERMISSION_DENIED", ignoreCase = true)
        ) return true
    }
    val trackingParams = root.obj("responseContext")?.array("serviceTrackingParams").orEmpty()
    for (service in trackingParams) {
        val params = service.asObject()?.array("params").orEmpty()
        for (param in params) {
            val paramObj = param.asObject() ?: continue
            val key = paramObj.string("key")
            val value = paramObj.string("value")
            if (key == "logged_in" && value == "0") return true
        }
    }
    return false
}

internal fun InnerTubeMusicApi.extractHeaderText(element: JsonObject?): String? {
    if (element == null) return null
    val runs = element.array("runs")
        ?.mapNotNull { it.asObject()?.string("text") }
        ?.joinToString("")
        ?.trim()
        ?.takeIf { it.isNotBlank() }
    return runs ?: element.string("simpleText")?.trim()?.takeIf { it.isNotBlank() }
}

internal fun InnerTubeMusicApi.parseAccountInfoResponse(root: JsonObject): YtFetchResult<YtAccountInfo> {
    if (isLoggedOutResponse(root)) {
        return YtFetchResult.Failure(
            kind = YtSyncFailureKind.AUTH_EXPIRED,
            message = "YouTube Music session expired. Please sign in again.",
            httpStatus = (root.obj("error")?.get("code") as? JsonPrimitive)?.contentOrNull?.toIntOrNull(),
        )
    }
    val activeHeaders = mutableListOf<JsonObject>()
    collectObjects(root, "activeAccountHeaderRenderer", activeHeaders)
    val googleHeaders = mutableListOf<JsonObject>()
    collectObjects(root, "googleAccountHeaderRenderer", googleHeaders)
    val header = activeHeaders.firstOrNull() ?: googleHeaders.firstOrNull()
        ?: return YtFetchResult.Failure(
            kind = YtSyncFailureKind.PARSE_ERROR,
            message = "Couldn't read your YouTube Music profile response.",
        )
    val accountName = extractHeaderText(header.obj("accountName"))
        ?: extractHeaderText(header.obj("name"))
        ?: return YtFetchResult.Failure(
            kind = YtSyncFailureKind.PARSE_ERROR,
            message = "YouTube Music profile response did not include a channel name.",
        )
    return YtFetchResult.Success(
        YtAccountInfo(
            accountName = accountName,
            channelHandle = extractHeaderText(header.obj("channelHandle")),
            photoUrl = header.obj("accountPhoto")?.let { extractThumbnailsUrl(it) }
                ?: header.obj("avatar")?.let { extractThumbnailsUrl(it) },
        ),
    )
}

internal suspend fun InnerTubeMusicApi.fetchAccountInfoResultImpl(
    account: YtConnection = ytAuth.connection.value,
    checkAccountMatch: Boolean = true,
): YtFetchResult<YtAccountInfo> = withContext(Dispatchers.IO) {
    if (account.cookies.isEmpty()) {
        return@withContext YtFetchResult.Failure(
            YtSyncFailureKind.AUTH_EXPIRED,
            "Not signed in to YouTube Music.",
        )
    }
    val startedAt = SystemClock.elapsedRealtime()
    val config = try {
        getWebConfig()
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (_: Exception) {
        YtSyncDiagnostics.log("account_menu", outcome = "config_network_error", elapsedMs = SystemClock.elapsedRealtime() - startedAt)
        return@withContext YtFetchResult.Failure(
            YtSyncFailureKind.NETWORK,
            "Couldn't reach YouTube Music to verify your account.",
        )
    }
    val primaryFailure: YtFetchResult.Failure = try {
        val root = post(
            url = "$MUSIC_API/account/account_menu?key=${config.apiKey}&prettyPrint=false",
            body = buildJsonObject {
                put("context", authenticatedContext("WEB_REMIX", config.clientVersion, config.visitorData, account))
            },
            clientName = "WEB_REMIX",
            clientVersion = config.clientVersion,
            userAgent = WEB_USER_AGENT,
            authenticated = true,
            authenticatedAccount = account,
            checkAccountMatch = checkAccountMatch,
        )
        when (val parsed = parseAccountInfoResponse(root)) {
            is YtFetchResult.Success -> {
                YtSyncDiagnostics.log("account_menu", status = 200, outcome = "success", count = 1, elapsedMs = SystemClock.elapsedRealtime() - startedAt)
                return@withContext parsed
            }
            is YtFetchResult.Empty -> {
                YtFetchResult.Failure(YtSyncFailureKind.PARSE_ERROR, "Empty YouTube Music profile response.")
            }
            is YtFetchResult.Failure -> parsed
        }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: InnerTubeMusicApi.InnerTubeHttpException) {
        val kind = if (e.responseCode == 401 || e.responseCode == 403) YtSyncFailureKind.AUTH_EXPIRED else YtSyncFailureKind.HTTP_ERROR
        val msg = if (kind == YtSyncFailureKind.AUTH_EXPIRED) {
            "YouTube Music session expired or was rejected. Please sign in again."
        } else {
            "YouTube Music returned HTTP ${e.responseCode} while loading your profile."
        }
        YtFetchResult.Failure(kind, msg, e.responseCode)
    } catch (_: Exception) {
        YtFetchResult.Failure(YtSyncFailureKind.NETWORK, "Network error while verifying your YouTube Music account.")
    }

    // Fallback to getAccountSwitcherEndpoint if account_menu was unparseable (never hide a 401/403).
    if (primaryFailure.kind != YtSyncFailureKind.AUTH_EXPIRED) {
        val switcherOption = runCatching {
            val switcherRoot = fetchAccountSwitcherRoot(config, account)
            val options = parseAccountSwitcherChannels(switcherRoot)
            markActiveChannel(options, account).firstOrNull()
        }.getOrNull()
        if (switcherOption != null && switcherOption.accountName.isNotBlank()) {
            YtSyncDiagnostics.log("account_switcher", status = 200, outcome = "fallback_success", count = 1, elapsedMs = SystemClock.elapsedRealtime() - startedAt)
            return@withContext YtFetchResult.Success(
                YtAccountInfo(
                    accountName = switcherOption.accountName,
                    channelHandle = switcherOption.channelHandle,
                    photoUrl = switcherOption.photoUrl,
                ),
            )
        }
    }
    YtSyncDiagnostics.log(
        "account_menu",
        status = primaryFailure.httpStatus,
        outcome = primaryFailure.kind.name.lowercase(),
        elapsedMs = SystemClock.elapsedRealtime() - startedAt,
    )
    primaryFailure
}

internal suspend fun InnerTubeMusicApi.fetchAccountInfoImpl(): YtAccountInfo? =
    (fetchAccountInfoResultImpl() as? YtFetchResult.Success)?.data

    /**
     * Every channel/profile switchable inside the current session, active
     * entry first. Primary source is `GET /getAccountSwitcherEndpoint` — the
     * same endpoint music.youtube.com fires on the avatar → switch-account
     * button — whose `accountItem` entries carry the brand-channel delegation
     * token (`pageIdToken.pageId`, surfaced in the web client's
     * `signin?...&pageid=` switch request) and/or a multi-login
     * `authuser=N` index. `account_menu` (`accountItemRenderer` /
     * `onBehalfOfUser`) is kept as a fallback. Cookies stay identical across
     * channels, which is why cookie-only clients are stuck on the first one.
     */
internal suspend fun InnerTubeMusicApi.fetchAvailableChannelsImpl(): List<YtChannelOption> = withContext(Dispatchers.IO) {
        val account = ytAuth.connection.value
        if (!account.isConnected) return@withContext emptyList()
        val config = getWebConfig()
        val switcherRoot = runCatching { fetchAccountSwitcherRoot(config, account) }.getOrNull()
        val switcherOptions = switcherRoot?.let(::parseAccountSwitcherChannels).orEmpty()
        if (switcherOptions.isNotEmpty()) return@withContext markActiveChannel(switcherOptions, account)

        val root = runCatching {
            post(
                url = "$MUSIC_API/account/account_menu?key=${config.apiKey}&prettyPrint=false",
                body = buildJsonObject {
                    put("context", authenticatedContext("WEB_REMIX", config.clientVersion, config.visitorData, account))
                },
                clientName = "WEB_REMIX",
                clientVersion = config.clientVersion,
                userAgent = WEB_USER_AGENT,
                authenticated = true,
                authenticatedAccount = account,
            )
        }.getOrNull() ?: return@withContext emptyList()

        val options = mutableListOf<YtChannelOption>()
        // Active session channel — the baseline "default" choice.
        val activeHeaders = mutableListOf<JsonObject>()
        collectObjects(root, "activeAccountHeaderRenderer", activeHeaders)
        activeHeaders.firstOrNull()?.let { header ->
            val name = extractHeaderText(header.obj("accountName")).orEmpty()
            if (name.isNotBlank()) {
                options += YtChannelOption(
                    accountName = name,
                    channelHandle = extractHeaderText(header.obj("channelHandle")),
                    photoUrl = header.obj("accountPhoto")?.let { extractThumbnailsUrl(it) },
                    isActive = true,
                )
            }
        }

        val items = mutableListOf<JsonObject>()
        collectObjects(root, "accountItemRenderer", items)
        for (item in items) {
            val name = extractHeaderText(item.obj("accountName")) ?: continue
            if (name.isBlank()) continue
            val (channelId, authUser) = findChannelToken(item)
            val photo = item.obj("accountPhoto")?.let { extractThumbnailsUrl(it) }
                ?: extractThumbnailsUrl(item)
            val handle = extractHeaderText(item.obj("channelHandle"))
            // Skip the row that merely repeats the active session entry.
            if (channelId == null && authUser == null &&
                options.any { it.accountName.equals(name, ignoreCase = true) }
            ) continue
            options += YtChannelOption(
                channelId = channelId,
                authUserIndex = authUser,
                accountName = name,
                channelHandle = handle,
                photoUrl = photo,
                isActive = false,
            )
        }
        markActiveChannel(
            options.distinctBy { Triple(it.channelId, it.authUserIndex, it.accountName.lowercase()) },
            account,
        )
    }

    /**
     * GETs music.youtube.com's own account-switcher endpoint (the one the
     * avatar → switch-account button fires), which answers as `)]}\'` +
     * `{"code":"SUCCESS","data":{...}}`. Returns the `data` subtree, or
     * throws on any failure (callers fall back to `account_menu`).
     */
internal suspend fun InnerTubeMusicApi.fetchAccountSwitcherRoot(
    config: InnerTubeMusicApi.WebConfig,
    account: YtConnection = ytAuth.connection.value,
): JsonObject = withContext(Dispatchers.IO) {
        currentCoroutineContext().ensureActive()
        if (account.cookies.isEmpty()) throw IOException("YouTube Music not connected")
        val builder = Request.Builder()
            .url("$YOUTUBE_MUSIC_ORIGIN/getAccountSwitcherEndpoint")
            .get()
            .header("User-Agent", WEB_USER_AGENT)
            .header("Origin", YOUTUBE_MUSIC_ORIGIN)
            .header("Referer", "$YOUTUBE_MUSIC_ORIGIN/")
            .header("X-YouTube-Client-Name", CLIENT_IDS["WEB_REMIX"] ?: "WEB_REMIX")
            .header("X-YouTube-Client-Version", config.clientVersion)
        ytAuth.cookieHeaderValue(account)?.let { builder.header("Cookie", it) }
        ytAuth.authorizationHeaderValue(account = account)?.let { builder.header("Authorization", it) }
        // The web client always sends an explicit authuser here (0 for the
        // first login); brand rows under it carry `authuser=0&pageid=...`.
        builder.header("X-Goog-AuthUser", (account.authUserIndex ?: 0).toString())
        config.visitorData?.takeIf { isValidVisitorData(it) }?.let { builder.header("X-Goog-Visitor-Id", it) }
        val call = innerTubeClient.newCall(builder.build())
        call.timeout().timeout(ACCOUNT_SWITCHER_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        val (status, text) = call.readResponseBody()
        if (status !in 200..299) throw InnerTubeHttpException(status)
        // Anti-hijack prefix (`)]}\'`): the JSON payload starts at the first `{`.
        val body = text.substringAfter('{', missingDelimiterValue = "")
        if (body.isEmpty()) throw IOException("Empty account switcher response")
        val parsed = try {
            json.parseToJsonElement("{$body").jsonObject
        } catch (error: Exception) {
            throw IOException("Invalid account switcher response", error)
        }
        if (parsed["code"]?.jsonPrimitive?.contentOrNull != "SUCCESS") {
            throw IOException("Account switcher rejected session")
        }
        parsed["data"]?.jsonObject ?: parsed
    }

    /**
     * Parses `getAccountSwitcherEndpoint` rows (`accountItem`, not
     * `accountItemRenderer`). Brand channels carry
     * `supportedTokens[].pageIdToken.pageId`; the main channel has no
     * `pageIdToken`. Multi-login index comes from
     * `accountSigninToken.signinUrl`'s `authuser=N` (brand rows under the
     * first login carry `authuser=0&pageid=...`).
     */
internal fun InnerTubeMusicApi.parseAccountSwitcherChannels(root: JsonObject): List<YtChannelOption> {
        val items = mutableListOf<JsonObject>()
        collectObjects(root, "accountItem", items)
        if (items.isEmpty()) return emptyList()
        val options = mutableListOf<YtChannelOption>()
        for (item in items) {
            val name = item.obj("accountName")?.string("simpleText")?.trim()
                ?: item.obj("accountName")?.array("runs")?.firstOrNull()
                    ?.asObject()?.string("text")?.trim()
                ?: continue
            if (name.isBlank()) continue
            // "Other accounts" rows without a channel are still useful as
            // multi-login targets, but nameless rows never are.
            val (pageId, authUser, isSelected) = findSwitcherToken(item)
            val photo = item.obj("accountPhoto")?.let { extractThumbnailsUrl(it) }
                ?: extractThumbnailsUrl(item)
            val handle = item.obj("channelHandle")?.array("runs")?.firstOrNull()
                ?.asObject()?.string("text")
            options += YtChannelOption(
                channelId = null,
                authUserIndex = authUser,
                accountName = name,
                channelHandle = handle,
                photoUrl = photo,
                isActive = isSelected,
                pageId = pageId.orEmpty(),
            )
        }
        return options.distinctBy { Triple(it.pageId, it.authUserIndex, it.accountName.lowercase()) }
    }

    /** Marks the locally selected channel active (server `isSelected` is only
     *  a fallback for fresh logins — we switch per-request, never server-side). */
internal fun InnerTubeMusicApi.markActiveChannel(
    options: List<YtChannelOption>,
    current: YtConnection = ytAuth.connection.value,
): List<YtChannelOption> {
        if (options.isEmpty()) return options
        val matchIndex = options.indexOfFirst { option ->
            option.pageId == current.pageId &&
                option.channelId == current.onBehalfOfUser &&
                option.authUserIndex == current.authUserIndex
        }
        val resolved = if (matchIndex >= 0) {
            options.mapIndexed { index, option -> option.copy(isActive = index == matchIndex) }
        } else if (options.none { it.isActive }) {
            // No stored selection and no server hint: default (blank pageId) first.
            options.mapIndexed { index, option ->
                option.copy(isActive = index == options.indexOfFirst { it.pageId.isBlank() }.takeIf { it >= 0 } ?: 0)
            }
        } else {
            options
        }
        return resolved.sortedByDescending { it.isActive }
    }

internal data class SwitcherToken(
        val pageId: String?,
        val authUserIndex: Int?,
        val isSelected: Boolean,
    )

internal fun InnerTubeMusicApi.findSwitcherToken(item: JsonObject): SwitcherToken {
        var pageId: String? = null
        var pageIdFromUrl: String? = null
        var authUser: Int? = null
        var isSelected = false
        fun visit(element: JsonElement) {
            when (element) {
                is JsonObject -> element.forEach { (key, child) ->
                    if (child is JsonPrimitive && child.isString) {
                        val value = child.contentOrNull.orEmpty()
                        when (key) {
                            "pageId" -> if (pageId == null && value.isNotBlank()) pageId = value
                            "signinUrl", "signinurl" -> {
                                if (authUser == null) {
                                    Regex("authuser=(\\d+)").find(value)?.groupValues
                                        ?.getOrNull(1)?.toIntOrNull()?.let { authUser = it }
                                }
                                if (pageIdFromUrl == null) {
                                    Regex("[?&]pageid=(\\d+)").find(value)?.groupValues
                                        ?.getOrNull(1)?.takeIf { it.isNotBlank() }?.let { pageIdFromUrl = it }
                                }
                            }
                        }
                        if (authUser == null) {
                            Regex("authuser=(\\d+)").find(value)?.groupValues
                                ?.getOrNull(1)?.toIntOrNull()?.let { authUser = it }
                        }
                    } else if (child is JsonPrimitive) {
                        if (key == "isSelected" && child.toString() == "true") isSelected = true
                    }
                    visit(child)
                }
                is JsonArray -> element.forEach(::visit)
                else -> Unit
            }
        }
        visit(item)
        return SwitcherToken(pageId ?: pageIdFromUrl, authUser, isSelected)
    }

    /** Scoped search for a channel delegation token inside one menu entry. */
internal fun InnerTubeMusicApi.findChannelToken(item: JsonObject): Pair<String?, Int?> {
        var onBehalf: String? = null
        var channelId: String? = null
        var browseId: String? = null
        var authUser: Int? = null
        fun visit(element: JsonElement) {
            when (element) {
                is JsonObject -> element.forEach { (key, child) ->
                    if (child is JsonPrimitive && child.isString) {
                        val value = child.contentOrNull.orEmpty()
                        when (key) {
                            "onBehalfOfUser" -> if (value.isNotBlank()) onBehalf = value
                            "channelId" -> if (value.isChannelId()) channelId = value
                            "browseId" -> if (value.isChannelId()) browseId = value
                        }
                        if (authUser == null) {
                            Regex("authuser=(\\d+)").find(value)?.groupValues
                                ?.getOrNull(1)?.toIntOrNull()?.let { authUser = it }
                        }
                    }
                    visit(child)
                }
                is JsonArray -> element.forEach(::visit)
                else -> Unit
            }
        }
        visit(item)
        return Pair(onBehalf ?: channelId ?: browseId, authUser)
    }

internal fun String.isChannelId(): Boolean =
        startsWith("UC") && length >= 20 && all { it.isLetterOrDigit() || it == '_' || it == '-' }

    /** Creates a PRIVATE playlist owned by the connected account; returns its id. */
internal suspend fun InnerTubeMusicApi.createRemotePlaylistImpl(title: String): String? = withContext(Dispatchers.IO) {
        val account = ytAuth.connection.value
        if (!account.isConnected) return@withContext null
        val cleanTitle = title.replace("<", "(").replace(">", ")").take(150)
            .ifBlank { "LastWave Playlist" }
        val config = getWebConfig()
        val root = runCatching {
            post(
                url = "$MUSIC_API/playlist/create?key=${config.apiKey}&prettyPrint=false",
                body = buildJsonObject {
                    put("context", authenticatedContext("WEB_REMIX", config.clientVersion, config.visitorData, account))
                    put("title", cleanTitle)
                    put("privacyStatus", "PRIVATE")
                },
                clientName = "WEB_REMIX",
                clientVersion = config.clientVersion,
                userAgent = WEB_USER_AGENT,
                authenticated = true,
                authenticatedAccount = account,
            )
        }.onFailure {
            android.util.Log.w(PLAYLIST_LOG_TAG, "createRemotePlaylist failed", it)
        }.getOrNull() ?: return@withContext null
        root.string("playlistId")?.takeIf { it.isNotBlank() }
            ?: findString(root, "playlistId")?.takeIf { it.isNotBlank() }
    }

    /** Renames an owned remote playlist via ACTION_SET_PLAYLIST_NAME. */
internal suspend fun InnerTubeMusicApi.renameRemotePlaylistImpl(playlistId: String, title: String): Boolean = withContext(Dispatchers.IO) {
        editRemotePlaylist(
            playlistId = playlistId,
            actions = listOf(buildJsonObject {
                put("action", "ACTION_SET_PLAYLIST_NAME")
                put("playlistName", title.take(150))
            }),
        )
    }

    /** Deletes a remote playlist owned by the connected account. */
internal suspend fun InnerTubeMusicApi.deleteRemotePlaylistImpl(playlistId: String): Boolean = withContext(Dispatchers.IO) {
        val account = ytAuth.connection.value
        if (!account.isConnected) return@withContext false
        val config = getWebConfig()
        // HTTP success is authoritative for this endpoint; some responses omit
        // the "status" field entirely, so don't require it.
        runCatching {
            post(
                url = "$MUSIC_API/playlist/delete?key=${config.apiKey}&prettyPrint=false",
                body = buildJsonObject {
                    put("context", authenticatedContext("WEB_REMIX", config.clientVersion, config.visitorData, account))
                    put("playlistId", playlistId)
                },
                clientName = "WEB_REMIX",
                clientVersion = config.clientVersion,
                userAgent = WEB_USER_AGENT,
                authenticated = true,
                authenticatedAccount = account,
            )
            true
        }.getOrDefault(false)
    }

    /** Appends videos (deduped server-side); batched at InnerTube's ~50 actions/request. */
internal suspend fun InnerTubeMusicApi.addVideosToRemotePlaylistImpl(playlistId: String, videoIds: List<String>): Boolean =
        withContext(Dispatchers.IO) {
            if (videoIds.isEmpty()) return@withContext true
            videoIds.chunked(WRITE_ACTIONS_PER_REQUEST).all { chunk ->
                editRemotePlaylist(
                    playlistId = playlistId,
                    actions = chunk.map { videoId ->
                        buildJsonObject {
                            put("action", "ACTION_ADD_VIDEO")
                            put("addedVideoId", videoId)
                            put("dedupeOption", "DEDUPE_OPTION_SKIP")
                        }
                    },
                )
            }
        }

    /** Removes entries by their per-entry setVideoId (from [fetchOwnedPlaylist]). */
internal suspend fun InnerTubeMusicApi.removeVideosFromRemotePlaylistImpl(
        playlistId: String,
        removals: List<Pair<String, String>>,
    ): Boolean = withContext(Dispatchers.IO) {
        if (removals.isEmpty()) return@withContext true
        removals.chunked(WRITE_ACTIONS_PER_REQUEST).all { chunk ->
            editRemotePlaylist(
                playlistId = playlistId,
                actions = chunk.map { (setVideoId, removedVideoId) ->
                    buildJsonObject {
                        put("action", "ACTION_REMOVE_VIDEO")
                        put("setVideoId", setVideoId)
                        put("removedVideoId", removedVideoId)
                    }
                },
            )
        }
    }

    /**
     * Likes a video on the connected YouTube Music account (the same
     * `like/like` the web player posts). Best effort: a failure returns
     * false for the caller to report, never throws.
     */
internal suspend fun InnerTubeMusicApi.likeVideoImpl(videoId: String): Boolean = setVideoLiked(videoId, liked = true)

    /** Clears a like (unliking in the player removes it on YouTube too). */
internal suspend fun InnerTubeMusicApi.removeVideoLikeImpl(videoId: String): Boolean = setVideoLiked(videoId, liked = false)

    /**
     * Whether the connected account has liked [videoId] on YouTube Music, read
     * the way SimpMusic's getLikedInfo does: an authenticated WEB_REMIX `next`
     * and the player overlay's likeButtonRenderer.likeStatus ("LIKE" /
     * "INDIFFERENT" / "DISLIKE"). Null when signed out or the read failed.
     */
internal suspend fun InnerTubeMusicApi.getYouTubeLikeStatusImpl(videoId: String): Boolean? = withContext(Dispatchers.IO) {
        val account = ytAuth.connection.value
        if (videoId.isBlank() || !account.isConnected) return@withContext null
        runCatching {
            val config = getWebConfig()
            val root = post(
                url = "$MUSIC_API/next?key=${config.apiKey}&prettyPrint=false",
                body = buildJsonObject {
                    put("context", authenticatedContext("WEB_REMIX", config.clientVersion, config.visitorData, account))
                    put("videoId", videoId)
                },
                clientName = "WEB_REMIX",
                clientVersion = config.clientVersion,
                userAgent = WEB_USER_AGENT,
                authenticated = true,
                authenticatedAccount = account,
                callTimeoutMs = RELATED_REQUEST_TIMEOUT_MS,
            )
            val status = root.obj("playerOverlays")
                ?.obj("playerOverlayRenderer")
                ?.array("actions")
                ?.firstNotNullOfOrNull { it.obj("likeButtonRenderer")?.string("likeStatus") }
            when (status) {
                "LIKE" -> true
                "INDIFFERENT", "DISLIKE" -> false
                else -> null
            }
        }.onFailure {
            android.util.Log.w(PLAYLIST_LOG_TAG, "like status read failed", it)
        }.getOrNull()
    }

internal suspend fun InnerTubeMusicApi.setVideoLiked(
    videoId: String,
    liked: Boolean,
    account: YtConnection = ytAuth.connection.value,
): Boolean =
        withContext(Dispatchers.IO) {
            if (videoId.isBlank()) return@withContext false
            if (!account.isConnected || ytAuth.connection.value != account) return@withContext false
            val config = getWebConfig()
            val endpoint = if (liked) LIKE_ENDPOINT else REMOVE_LIKE_ENDPOINT
            runCatching {
                post(
                    url = "$MUSIC_API/$endpoint?key=${config.apiKey}&prettyPrint=false",
                    body = buildJsonObject {
                        put("context", authenticatedContext("WEB_REMIX", config.clientVersion, config.visitorData, account))
                        put("target", likeTargetBody(videoId))
                    },
                    clientName = "WEB_REMIX",
                    clientVersion = config.clientVersion,
                    userAgent = WEB_USER_AGENT,
                    authenticated = true,
                    authenticatedAccount = account,
                )
                true
            }.onFailure {
                android.util.Log.w(PLAYLIST_LOG_TAG, "$endpoint failed", it)
            }.getOrDefault(false)
        }

    /** Reads back an OWNED playlist with each item's setVideoId for diffs/removals. */
internal suspend fun InnerTubeMusicApi.fetchOwnedPlaylistImpl(
        playlistIdOrUrl: String,
        stopAfterVideoId: String? = null,
    ): YtOwnedPlaylist? = withContext(Dispatchers.IO) {
        val account = ytAuth.connection.value
        if (!account.isConnected) return@withContext null
        val rawId = extractPlaylistId(playlistIdOrUrl)
        if (rawId.isBlank()) return@withContext null
        val browseId = playlistBrowseId(rawId)

        val rootResult = runCatching { browseRoot(browseId, authenticated = true, account = account) }
        val root = rootResult.getOrNull()
            ?: (if (browseId != rawId) runCatching { browseRoot(rawId, authenticated = true, account = account) }.getOrNull() else null)
            ?: run {
                android.util.Log.w(PLAYLIST_LOG_TAG, "fetchOwnedPlaylist failed for browseId=$browseId", rootResult.exceptionOrNull())
                return@withContext null
            }

        val header = playlistHeader(root)
        val title = extractTitleFromHeader(header, root)
            ?: root.obj("header")?.obj("musicEditablePlaylistDetailHeaderRenderer")
                ?.obj("header")?.obj("musicResponsiveHeaderRenderer")?.obj("title")?.array("runs")
                ?.joinToString("") { it.asObject()?.string("text").orEmpty() }
            ?: root.obj("header")?.obj("musicDetailHeaderRenderer")?.obj("title")?.array("runs")
                ?.joinToString("") { it.asObject()?.string("text").orEmpty() }
            ?: root.obj("header")?.obj("musicResponsiveHeaderRenderer")?.obj("title")?.array("runs")
                ?.joinToString("") { it.asObject()?.string("text").orEmpty() }
            ?: "Playlist"

        val shelves = playlistTrackContainers(root)
        val containers = if (shelves.isNotEmpty()) shelves else listOf(root)

        val items = mutableListOf<YtOwnedPlaylistItem>()
        val seenEntries = mutableSetOf<String>()
        fun absorb(element: JsonElement) {
            val renderers = mutableListOf<JsonObject>()
            collectObjects(element, "musicResponsiveListItemRenderer", renderers)
            collectObjects(element, "playlistVideoRenderer", renderers)
            for (renderer in renderers) {
                if (isSuggestionItem(renderer)) continue
                val videoId = renderer.obj("playlistItemData")?.string("videoId")
                    ?: (renderer["videoId"] as? JsonPrimitive)?.contentOrNull
                    ?: findString(renderer, "videoId")
                    ?: continue
                val setVideoId = extractSetVideoId(renderer)
                val entryKey = setVideoId ?: videoId
                if (videoId.isBlank() || !seenEntries.add(entryKey)) continue
                items += YtOwnedPlaylistItem(videoId, setVideoId)
            }
        }
        containers.forEach(::absorb)

        var token = containers.firstNotNullOfOrNull(::playlistTrackContinuationToken)
        val seenTokens = mutableSetOf<String>()
        var page = 0
        fun targetFound() = stopAfterVideoId != null && items.any {
            it.videoId == stopAfterVideoId && !it.setVideoId.isNullOrBlank()
        }
        var complete = true
        while (!targetFound() && !token.isNullOrBlank() && page < MAX_CONTINUATION_PAGES) {
            val currentToken = token ?: break
            if (!seenTokens.add(currentToken)) break
            val nextPage = runCatching { browseContinuation(currentToken, authenticated = true, account = account) }
                .getOrNull()
            if (nextPage == null) {
                // A continuation page failed to load (e.g. a 429). items is now a
                // truncated view of the real playlist — flag it so diffing callers
                // skip the merge instead of treating present tracks as "removed".
                complete = false
                break
            }
            val pageContainers = playlistTrackContainers(nextPage)
            val effectivePageContainers = if (pageContainers.isNotEmpty()) pageContainers else listOf(nextPage)
            effectivePageContainers.forEach(::absorb)
            token = effectivePageContainers.firstNotNullOfOrNull(::playlistTrackContinuationToken)
            page++
        }
        // Hitting the page cap with a token still pending is also a truncated view
        // (unless we stopped early because the target was already found).
        if (!targetFound() && !token.isNullOrBlank() && page >= MAX_CONTINUATION_PAGES) {
            complete = false
        }

        YtOwnedPlaylist(id = rawId, title = title, items = items, complete = complete)
    }

internal suspend fun InnerTubeMusicApi.editRemotePlaylist(playlistId: String, actions: List<JsonElement>): Boolean =
        withContext(Dispatchers.IO) {
            val account = ytAuth.connection.value
            if (!account.isConnected) return@withContext false
            val cleanId = playlistId.removePrefix("VL")
            val config = getWebConfig()
            runCatching {
                val root = post(
                    url = "$MUSIC_API/browse/edit_playlist?key=${config.apiKey}&prettyPrint=false",
                    body = buildJsonObject {
                        put("context", authenticatedContext("WEB_REMIX", config.clientVersion, config.visitorData, account))
                        put("playlistId", cleanId)
                        put("actions", JsonArray(actions))
                    },
                    clientName = "WEB_REMIX",
                    clientVersion = config.clientVersion,
                    userAgent = WEB_USER_AGENT,
                    authenticated = true,
                    authenticatedAccount = account,
                    maxAttempts = 3,
                )
                val status = root.string("status").orEmpty()
                val accepted = status.isBlank() || status.contains("SUCCEEDED", ignoreCase = true) || root["actions"] != null
                if (!accepted) android.util.Log.w(PLAYLIST_LOG_TAG, "edit_playlist refused for $cleanId: $status")
                accepted
            }.onFailure {
                android.util.Log.w(PLAYLIST_LOG_TAG, "edit_playlist failed for $cleanId", it)
            }.getOrDefault(false)
        }

internal fun InnerTubeMusicApi.parseHistoryTracksResponse(
    root: JsonObject,
    limit: Int = 50,
): YtFetchResult<List<YouTubeMusicTrack>> {
    if (isLoggedOutResponse(root)) {
        return YtFetchResult.Failure(
            kind = YtSyncFailureKind.AUTH_EXPIRED,
            message = "YouTube Music session expired. Please sign in again.",
            httpStatus = (root.obj("error")?.get("code") as? JsonPrimitive)?.contentOrNull?.toIntOrNull(),
        )
    }
    val notifiers = mutableListOf<JsonObject>()
    collectObjects(root, "musicNotifierShelfRenderer", notifiers)
    val notifierText = notifiers.mapNotNull { shelf ->
        extractHeaderText(shelf.obj("title"))
    }.joinToString(" ").lowercase()

    val tracks = parseSongRenderers(root)
        .distinctBy { it.videoId }
        .take(limit.coerceIn(0, 50))
    if (tracks.isNotEmpty()) return YtFetchResult.Success(tracks)

    if (notifierText.contains("sign in") || notifierText.contains("log in")) {
        return YtFetchResult.Failure(
            kind = YtSyncFailureKind.AUTH_EXPIRED,
            message = "YouTube Music session expired. Please sign in again.",
        )
    }
    if (notifierText.isNotBlank()) {
        val reason = if (notifierText.contains("paused")) {
            "Watch history is paused on this YouTube Music account."
        } else {
            "No YouTube Music listening history yet on this channel."
        }
        return YtFetchResult.Empty(reason)
    }
    val hasHistoryContainer = root.obj("contents") != null && (
        mutableListOf<JsonObject>().also { collectObjects(root, "musicShelfRenderer", it) }.isNotEmpty() ||
            mutableListOf<JsonObject>().also { collectObjects(root, "sectionListRenderer", it) }.isNotEmpty()
        )
    return if (hasHistoryContainer) {
        YtFetchResult.Empty("No YouTube Music listening history yet on this channel.")
    } else {
        YtFetchResult.Failure(
            kind = YtSyncFailureKind.PARSE_ERROR,
            message = "Couldn't read YouTube Music listening history.",
        )
    }
}

internal suspend fun InnerTubeMusicApi.fetchHistoryResultImpl(
    limit: Int = 50,
    account: YtConnection = ytAuth.connection.value,
): YtFetchResult<List<YouTubeMusicTrack>> = withContext(Dispatchers.IO) {
    if (!account.isConnected) {
        return@withContext YtFetchResult.Failure(
            YtSyncFailureKind.AUTH_EXPIRED,
            "Sign in to YouTube Music to view your listening history.",
        )
    }
    val startedAt = SystemClock.elapsedRealtime()
    val result = try {
        val root = browseRoot(YT_HISTORY_BROWSE_ID, authenticated = true, account = account)
        parseHistoryTracksResponse(root, limit)
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: InnerTubeMusicApi.InnerTubeHttpException) {
        val kind = if (e.responseCode == 401 || e.responseCode == 403) YtSyncFailureKind.AUTH_EXPIRED else YtSyncFailureKind.HTTP_ERROR
        YtFetchResult.Failure(
            kind = kind,
            message = if (kind == YtSyncFailureKind.AUTH_EXPIRED) {
                "YouTube Music session expired. Please sign in again."
            } else {
                "YouTube Music returned HTTP ${e.responseCode} while loading history."
            },
            httpStatus = e.responseCode,
        )
    } catch (_: Exception) {
        YtFetchResult.Failure(
            YtSyncFailureKind.NETWORK,
            "Couldn't load YouTube Music history. Check your connection and retry.",
        )
    }
    val (status, outcome, count) = when (result) {
        is YtFetchResult.Success -> Triple(200, "success", result.data.size)
        is YtFetchResult.Empty -> Triple(200, "empty", 0)
        is YtFetchResult.Failure -> Triple(result.httpStatus, result.kind.name.lowercase(), 0)
    }
    YtSyncDiagnostics.log("history", status = status, outcome = outcome, count = count, elapsedMs = SystemClock.elapsedRealtime() - startedAt)
    result
}

internal suspend fun InnerTubeMusicApi.fetchLikedSongsResultImpl(
    maxTracks: Int? = null,
    progressive: Boolean = false,
    account: YtConnection = ytAuth.connection.value,
    onPageLoaded: ((List<YouTubeMusicTrack>) -> Unit)? = null,
): YtFetchResult<YouTubePlaylistResult> = withContext(Dispatchers.IO) {
    if (!account.isConnected) {
        return@withContext YtFetchResult.Failure(
            YtSyncFailureKind.AUTH_EXPIRED,
            "Sign in to YouTube Music to view your liked music.",
        )
    }
    val startedAt = SystemClock.elapsedRealtime()
    val result = when (
        val raw = fetchPlaylistInternal(
            playlistIdOrUrl = "LM",
            maxTracks = maxTracks,
            progressive = progressive,
            account = account,
            strictAuthForLiked = true,
            onPageLoaded = onPageLoaded,
        )
    ) {
        is YtFetchResult.Success -> if (raw.data.tracks.isEmpty()) {
            YtFetchResult.Empty("No liked songs found on this YouTube Music channel.")
        } else {
            raw
        }
        else -> raw
    }
    val (status, outcome, count) = when (result) {
        is YtFetchResult.Success -> Triple(200, "success", result.data.tracks.size)
        is YtFetchResult.Empty -> Triple(200, "empty", 0)
        is YtFetchResult.Failure -> Triple(result.httpStatus, result.kind.name.lowercase(), 0)
    }
    YtSyncDiagnostics.log("liked_music", status = status, outcome = outcome, count = count, elapsedMs = SystemClock.elapsedRealtime() - startedAt)
    result
}

/** Extracts an album's `OLAK5uy_...` / `PL...` playlistId so it can be saved or unsaved via `like/like`. */
internal fun InnerTubeMusicApi.extractAlbumPlaylistId(root: JsonObject): String? {
    val candidates = mutableListOf<String>()
    val playButtons = mutableListOf<JsonObject>()
    collectObjects(root, "musicPlayButtonRenderer", playButtons)
    for (btn in playButtons) {
        btn.obj("playNavigationEndpoint")?.obj("watchPlaylistEndpoint")?.string("playlistId")
            ?.let(candidates::add)
    }
    val watchEndpoints = mutableListOf<JsonObject>()
    collectObjects(root, "watchPlaylistEndpoint", watchEndpoints)
    for (ep in watchEndpoints) {
        ep.string("playlistId")?.let(candidates::add)
    }
    return candidates
        .map { it.removePrefix("VL").trim() }
        .firstOrNull { it.startsWith("OLAK") || it.startsWith("PL") }
}

internal suspend fun InnerTubeMusicApi.fetchAlbumPlaylistIdImpl(browseId: String): String? = withContext(Dispatchers.IO) {
    if (browseId.isBlank()) return@withContext null
    val normalized = if (browseId.startsWith("PL") || browseId.startsWith("OLAK")) "VL$browseId" else browseId
    val root = runCatching {
        browseRoot(normalized, authenticated = ytAuth.connection.value.isConnected)
    }.getOrNull() ?: return@withContext null
    extractAlbumPlaylistId(root)
}

internal suspend fun InnerTubeMusicApi.setArtistSubscribedImpl(
    channelId: String,
    subscribed: Boolean,
    account: YtConnection = ytAuth.connection.value,
): Boolean = withContext(Dispatchers.IO) {
    val cleanId = channelId.trim()
    if (!cleanId.startsWith("UC") || !account.isConnected || ytAuth.connection.value != account) {
        return@withContext false
    }
    val config = getWebConfig()
    val endpoint = if (subscribed) "subscription/subscribe" else "subscription/unsubscribe"
    runCatching {
        post(
            url = "$MUSIC_API/$endpoint?key=${config.apiKey}&prettyPrint=false",
            body = buildJsonObject {
                put("context", authenticatedContext("WEB_REMIX", config.clientVersion, config.visitorData, account))
                put("channelIds", JsonArray(listOf(JsonPrimitive(cleanId))))
            },
            clientName = "WEB_REMIX",
            clientVersion = config.clientVersion,
            userAgent = WEB_USER_AGENT,
            authenticated = true,
            authenticatedAccount = account,
        )
        true
    }.onFailure {
        android.util.Log.w(PLAYLIST_LOG_TAG, "$endpoint failed for $cleanId", it)
    }.getOrDefault(false)
}

internal suspend fun InnerTubeMusicApi.setAlbumSavedImpl(
    playlistId: String,
    saved: Boolean,
    account: YtConnection = ytAuth.connection.value,
): Boolean = withContext(Dispatchers.IO) {
    val cleanId = playlistId.removePrefix("VL").trim()
    if (cleanId.isBlank() || !account.isConnected || ytAuth.connection.value != account) {
        return@withContext false
    }
    val config = getWebConfig()
    val endpoint = if (saved) LIKE_ENDPOINT else REMOVE_LIKE_ENDPOINT
    runCatching {
        post(
            url = "$MUSIC_API/$endpoint?key=${config.apiKey}&prettyPrint=false",
            body = buildJsonObject {
                put("context", authenticatedContext("WEB_REMIX", config.clientVersion, config.visitorData, account))
                put(
                    "target",
                    buildJsonObject {
                        put("playlistId", cleanId)
                    },
                )
            },
            clientName = "WEB_REMIX",
            clientVersion = config.clientVersion,
            userAgent = WEB_USER_AGENT,
            authenticated = true,
            authenticatedAccount = account,
        )
        true
    }.onFailure {
        android.util.Log.w(PLAYLIST_LOG_TAG, "$endpoint failed for album $cleanId", it)
    }.getOrDefault(false)
}

internal suspend fun InnerTubeMusicApi.fetchLibraryAlbumsResultImpl(
    account: YtConnection = ytAuth.connection.value,
): YtFetchResult<List<com.lastwave.app.data.model.ArtistAlbumItem>> = withContext(Dispatchers.IO) {
    if (!account.isConnected) {
        return@withContext YtFetchResult.Failure(
            YtSyncFailureKind.AUTH_EXPIRED,
            "Sign in to YouTube Music to view saved albums.",
        )
    }
    val startedAt = SystemClock.elapsedRealtime()
    val result = try {
        val root = browseRoot(LIBRARY_ALBUMS_BROWSE_ID, authenticated = true, account = account)
        if (isLoggedOutResponse(root)) {
            YtFetchResult.Failure(
                YtSyncFailureKind.AUTH_EXPIRED,
                "YouTube Music session expired. Please sign in again.",
            )
        } else {
            val albums = LinkedHashMap<String, com.lastwave.app.data.model.ArtistAlbumItem>()
            val twoRowItems = mutableListOf<JsonObject>()
            collectObjects(root, "musicTwoRowItemRenderer", twoRowItems)
            for (item in twoRowItems) {
                val title = item.obj("title")?.array("runs")?.joinToString("") { it.asObject()?.string("text").orEmpty() }
                    ?: item.obj("title")?.string("simpleText")
                    ?: continue
                val browseId = (item.obj("navigationEndpoint")?.obj("browseEndpoint")
                    ?: item.obj("title")?.array("runs")?.firstOrNull()?.asObject()?.obj("navigationEndpoint")?.obj("browseEndpoint"))
                    ?.string("browseId")
                    ?.takeIf { it.isNotBlank() && !it.startsWith("UC") }
                    ?: continue
                val subtitleRuns = item.obj("subtitle")?.array("runs")?.mapNotNull { it.asObject()?.string("text")?.trim() }
                    ?.filter { it.isNotBlank() && it != "•" && it != "·" }
                    .orEmpty()
                val year = subtitleRuns.firstOrNull { it.matches(com.lastwave.app.util.ArtistHelper.YEAR) }
                val artist = subtitleRuns.firstOrNull {
                    !it.matches(com.lastwave.app.util.ArtistHelper.YEAR) &&
                        com.lastwave.app.util.ArtistHelper.canonicalReleaseType(it) == null
                }
                val artworkUrl = (item.obj("thumbnailRenderer")?.obj("musicThumbnailRenderer")?.obj("thumbnail")?.array("thumbnails")
                    ?: item.obj("thumbnail")?.array("thumbnails"))
                    ?.lastOrNull()?.asObject()?.string("url")?.highResolutionArtwork()
                albums.putIfAbsent(
                    browseId,
                    com.lastwave.app.data.model.ArtistAlbumItem(
                        title = title.trim(),
                        browseId = browseId,
                        year = year,
                        type = artist,
                        artworkUrl = artworkUrl,
                    ),
                )
            }
            if (albums.isEmpty()) {
                YtFetchResult.Empty("No saved albums found on this YouTube Music channel.")
            } else {
                YtFetchResult.Success(albums.values.toList())
            }
        }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: InnerTubeMusicApi.InnerTubeHttpException) {
        val kind = if (e.responseCode == 401 || e.responseCode == 403) YtSyncFailureKind.AUTH_EXPIRED else YtSyncFailureKind.HTTP_ERROR
        YtFetchResult.Failure(kind, "YouTube Music returned HTTP ${e.responseCode} while loading albums.", httpStatus = e.responseCode)
    } catch (_: Exception) {
        YtFetchResult.Failure(YtSyncFailureKind.NETWORK, "Couldn't load YouTube Music albums.")
    }
    val (status, outcome, count) = when (result) {
        is YtFetchResult.Success -> Triple(200, "success", result.data.size)
        is YtFetchResult.Empty -> Triple(200, "empty", 0)
        is YtFetchResult.Failure -> Triple(result.httpStatus, result.kind.name.lowercase(), 0)
    }
    YtSyncDiagnostics.log("library_albums", status = status, outcome = outcome, count = count, elapsedMs = SystemClock.elapsedRealtime() - startedAt)
    result
}

internal suspend fun InnerTubeMusicApi.fetchLibraryArtistsResultImpl(
    account: YtConnection = ytAuth.connection.value,
): YtFetchResult<List<com.lastwave.app.data.model.ArtistSummaryItem>> = withContext(Dispatchers.IO) {
    if (!account.isConnected) {
        return@withContext YtFetchResult.Failure(
            YtSyncFailureKind.AUTH_EXPIRED,
            "Sign in to YouTube Music to view followed artists.",
        )
    }
    val startedAt = SystemClock.elapsedRealtime()
    val result = try {
        val root = browseRoot(LIBRARY_ARTISTS_BROWSE_ID, authenticated = true, account = account)
        if (isLoggedOutResponse(root)) {
            YtFetchResult.Failure(
                YtSyncFailureKind.AUTH_EXPIRED,
                "YouTube Music session expired. Please sign in again.",
            )
        } else {
            val artists = LinkedHashMap<String, com.lastwave.app.data.model.ArtistSummaryItem>()
            val listItems = mutableListOf<JsonObject>()
            collectObjects(root, "musicResponsiveListItemRenderer", listItems)
            for (item in listItems) {
                val browseId = item.obj("navigationEndpoint")?.obj("browseEndpoint")?.string("browseId")
                    ?.takeIf { it.startsWith("UC") }
                    ?: continue
                val firstColRuns = item.array("flexColumns")?.firstOrNull()?.asObject()
                    ?.obj("musicResponsiveListItemFlexColumnRenderer")?.obj("text")?.array("runs")
                val name = firstColRuns?.joinToString("") { it.asObject()?.string("text").orEmpty() }?.trim()
                    ?.takeIf { it.isNotBlank() } ?: continue
                val artworkUrl = item.obj("thumbnail")?.obj("musicThumbnailRenderer")?.obj("thumbnail")?.array("thumbnails")
                    ?.lastOrNull()?.asObject()?.string("url")?.highResolutionArtwork()
                artists.putIfAbsent(
                    browseId,
                    com.lastwave.app.data.model.ArtistSummaryItem(
                        name = name,
                        browseId = browseId,
                        artworkUrl = artworkUrl,
                    ),
                )
            }
            if (artists.isEmpty()) {
                val twoRowItems = mutableListOf<JsonObject>()
                collectObjects(root, "musicTwoRowItemRenderer", twoRowItems)
                for (item in twoRowItems) {
                    val browseId = (item.obj("navigationEndpoint")?.obj("browseEndpoint")
                        ?: item.obj("title")?.array("runs")?.firstOrNull()?.asObject()?.obj("navigationEndpoint")?.obj("browseEndpoint"))
                        ?.string("browseId")
                        ?.takeIf { it.startsWith("UC") }
                        ?: continue
                    val name = (item.obj("title")?.array("runs")?.joinToString("") { it.asObject()?.string("text").orEmpty() }
                        ?: item.obj("title")?.string("simpleText"))
                        ?.trim()
                        ?.takeIf { it.isNotBlank() } ?: continue
                    val artworkUrl = (item.obj("thumbnailRenderer")?.obj("musicThumbnailRenderer")?.obj("thumbnail")?.array("thumbnails")
                        ?: item.obj("thumbnail")?.array("thumbnails"))
                        ?.lastOrNull()?.asObject()?.string("url")?.highResolutionArtwork()
                    artists.putIfAbsent(
                        browseId,
                        com.lastwave.app.data.model.ArtistSummaryItem(
                            name = name,
                            browseId = browseId,
                            artworkUrl = artworkUrl,
                        ),
                    )
                }
            }
            if (artists.isEmpty()) {
                YtFetchResult.Empty("No followed artists found on this YouTube Music channel.")
            } else {
                YtFetchResult.Success(artists.values.toList())
            }
        }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: InnerTubeMusicApi.InnerTubeHttpException) {
        val kind = if (e.responseCode == 401 || e.responseCode == 403) YtSyncFailureKind.AUTH_EXPIRED else YtSyncFailureKind.HTTP_ERROR
        YtFetchResult.Failure(kind, "YouTube Music returned HTTP ${e.responseCode} while loading artists.", httpStatus = e.responseCode)
    } catch (_: Exception) {
        YtFetchResult.Failure(YtSyncFailureKind.NETWORK, "Couldn't load YouTube Music artists.")
    }
    val (status, outcome, count) = when (result) {
        is YtFetchResult.Success -> Triple(200, "success", result.data.size)
        is YtFetchResult.Empty -> Triple(200, "empty", 0)
        is YtFetchResult.Failure -> Triple(result.httpStatus, result.kind.name.lowercase(), 0)
    }
    YtSyncDiagnostics.log("library_artists", status = status, outcome = outcome, count = count, elapsedMs = SystemClock.elapsedRealtime() - startedAt)
    result
}



