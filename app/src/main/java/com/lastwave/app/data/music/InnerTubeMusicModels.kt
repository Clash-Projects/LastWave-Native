package com.lastwave.app.data.music

import okhttp3.MediaType.Companion.toMediaType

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

@androidx.compose.runtime.Immutable
@kotlinx.serialization.Serializable
data class YouTubeMusicTrack(
    val videoId: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val artworkUrl: String? = null,
    val durationSeconds: Int? = null,
    val albumBrowseId: String? = null,
    val isExplicit: Boolean = false,
)

/**
 * Collapses the same song appearing twice in a fetched playlist. A YouTube
 * playlist can legitimately repeat a track under two uploads (different
 * videoIds), and an account-authenticated browse can hand back the same song
 * under two renderers; both surface as two identical title+artist rows in
 * every playlist detail, which reads as a duplication bug. Keeps the first
 * occurrence per videoId and per normalized title+artist.
 */
internal fun List<YouTubeMusicTrack>.distinctPlaylistSongs(): List<YouTubeMusicTrack> {
    if (size < 2) return this
    val seenVideoIds = mutableSetOf<String>()
    val seenSongs = mutableSetOf<String>()
    val out = ArrayList<YouTubeMusicTrack>(size)
    for (track in this) {
        val songKey = "${track.title.normalizeTrackText()}|${track.artist.normalizeTrackText()}".lowercase()
        if (!seenVideoIds.add(track.videoId) || !seenSongs.add(songKey)) continue
        out += track
    }
    return out
}

enum class YouTubeMusicEntityKind { ARTIST, ALBUM }

data class YouTubeMusicEntity(
    val kind: YouTubeMusicEntityKind,
    val name: String,
    val artist: String? = null,
    val subtitle: String? = null,
    val browseId: String,
    val playlistId: String? = null,
    val artworkUrl: String? = null,
)

data class YouTubeAudioStream(
    val videoId: String,
    val url: String,
    val itag: Int?,
    val mimeType: String?,
    val codec: String?,
    val bitrate: Int,
    val sampleRateHz: Int?,
    val durationMs: Long?,
    val contentLength: Long?,
    val isAdaptive: Boolean,
    val clientProfile: String,
    val authScope: String,
    val requestHeaders: Map<String, String> = emptyMap(),
    val expiresAtEpochMs: Long? = null,
    val userAgent: String = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0",
    /** YouTube "Stable volume" variant: compressed and several dB quieter than the master. */
    val isDrc: Boolean = false,
) {
    val mediaCacheKey: String
        get() = "youtube:$videoId:$clientProfile:${itag ?: -1}:$authScope:${expiresAtEpochMs ?: 0L}"
}

internal fun YouTubeAudioStream.meetsBitrateLimit(maxBitrateBps: Int?): Boolean =
    maxBitrateBps == null || (
        bitrate in 1..maxBitrateBps &&
            mimeType?.startsWith("audio/", ignoreCase = true) == true &&
            codec?.equals("hls", ignoreCase = true) != true &&
            !url.substringBefore('?').endsWith(".m3u8", ignoreCase = true)
    )

enum class YtSyncFailureKind {
    AUTH_EXPIRED,
    EMPTY,
    UNSUPPORTED,
    PARSE_ERROR,
    NETWORK,
    HTTP_ERROR,
}

sealed interface YtFetchResult<out T> {
    data class Success<T>(val data: T) : YtFetchResult<T>
    data class Empty(val reason: String? = null) : YtFetchResult<Nothing>
    data class Failure(
        val kind: YtSyncFailureKind,
        val message: String,
        val httpStatus: Int? = null,
    ) : YtFetchResult<Nothing>
}

/** Sanitized diagnostics only: operation, HTTP status, parse outcome, count, and timing. */
internal object YtSyncDiagnostics {
    fun log(op: String, status: Int? = null, outcome: String, count: Int = 0, elapsedMs: Long = 0L) {
        runCatching {
            com.lastwave.app.diagnostics.AppLog.i(
                "YtMusicSync",
                "op=$op status=${status ?: -1} outcome=$outcome count=$count elapsedMs=$elapsedMs",
            )
        }
    }
}

data class YtMusicTasteSignals(
    val recentTracks: List<YouTubeMusicTrack> = emptyList(),
    val likedTracks: List<YouTubeMusicTrack> = emptyList(),
    val feedTracks: List<YouTubeMusicTrack> = emptyList(),
    val historyError: YtFetchResult.Failure? = null,
    val likedError: YtFetchResult.Failure? = null,
    val authExpired: Boolean = false,
)

/** A provider explicitly identified the media as unavailable, rather than a
 * request merely failing because the network or extractor was slow. */
class ConfirmedUnplayableMediaException(
    message: String,
    cause: Throwable? = null,
) : IOException(message, cause)

data class YouTubePlaylistResult(
    val id: String,
    val title: String,
    val author: String? = null,
    val artworkUrl: String? = null,
    val trackCount: Int = 0,
    val tracks: List<YouTubeMusicTrack> = emptyList(),
    /** False when continuation pages failed mid-load and [tracks] is only a
     *  prefix. Callers showing this must offer retry instead of caching it
     *  as the full playlist. */
    val isComplete: Boolean = true,
)

@androidx.compose.runtime.Immutable
@kotlinx.serialization.Serializable
data class YouTubePlaylistSummary(
    val id: String,
    val title: String,
    val author: String? = null,
    val trackCountText: String? = null,
    val artworkUrl: String? = null,
)

data class YtAccountInfo(
    val accountName: String,
    val channelHandle: String? = null,
    val photoUrl: String? = null,
)

/** Rate endpoints: like, and clear a like (the web player's pair). */
internal const val LIKE_ENDPOINT = "like/like"
internal const val REMOVE_LIKE_ENDPOINT = "like/removelike"

/** `{"videoId": …}` — the rate target shared by like and remove-like. */
internal fun likeTargetBody(videoId: String): kotlinx.serialization.json.JsonObject =
    buildJsonObject {
        put("videoId", videoId)
    }

/**
 * One switchable YouTube channel within the signed-in session. Selection is
 * applied per-request, never via cookies: [pageId] (brand-channel delegation
 * token from `account/get_account_switcher`'s `pageIdToken`, the same
 * `pageid=` music.youtube.com sends when the user picks a channel) goes out
 * as the `X-Goog-PageId` header (+`X-Goog-AuthUser: 0`); [channelId]
 * (legacy `onBehalfOfUser`/UC token from `account_menu`) is sent as the
 * InnerTube context `user.onBehalfOfUser`; [authUserIndex] (multi-login
 * session index) goes out as the `X-Goog-AuthUser` header. Blank [pageId]
 * + null [channelId] = YouTube's default (first) channel.
 */
data class YtChannelOption(
    val channelId: String? = null,
    val authUserIndex: Int? = null,
    val accountName: String,
    val channelHandle: String? = null,
    val photoUrl: String? = null,
    val isActive: Boolean = false,
    val pageId: String = "",
)

/** One item of an OWNED playlist, carrying its `setVideoId` — the unique
 *  per-entry token required by ACTION_REMOVE_VIDEO edits. */
data class YtOwnedPlaylistItem(
    val videoId: String,
    val setVideoId: String? = null,
)

data class YtOwnedPlaylist(
    val id: String,
    val title: String,
    val items: List<YtOwnedPlaylistItem> = emptyList(),
    /**
     * False when a continuation page failed to load (e.g. a 429) and [items] is
     * therefore a truncated view of the real playlist. Callers that diff against
     * the remote must skip the merge when this is false, otherwise present
     * tracks look "removed remotely" and get deleted.
     */
    val complete: Boolean = true,
)

internal data class SharedStreamRequest(
val deferred: Deferred<YouTubeAudioStream>,
val waiters: AtomicInteger = AtomicInteger(0),
)
internal data class CachedStream(
val cachedAtEpochMs: Long,
val stream: YouTubeAudioStream,
)
internal data class StreamCacheKey(
val videoId: String,
val clientProfile: String,
val itag: Int?,
val authScope: String,
val expiresAtEpochMs: Long?,
val lookupAuthScope: String,
val maxBitrateBps: Int?,
) {
fun matches(stream: YouTubeAudioStream): Boolean =
clientProfile == stream.clientProfile &&
itag == stream.itag &&
authScope == stream.authScope &&
expiresAtEpochMs == stream.expiresAtEpochMs
companion object {
fun from(stream: YouTubeAudioStream, lookupAuthScope: String, maxBitrateBps: Int?) = StreamCacheKey(
videoId = stream.videoId,
clientProfile = stream.clientProfile,
itag = stream.itag,
authScope = stream.authScope,
expiresAtEpochMs = stream.expiresAtEpochMs,
lookupAuthScope = lookupAuthScope,
maxBitrateBps = maxBitrateBps,
)
}
}



open class InnerTubeHttpException(val responseCode: Int) :
    IOException("InnerTube HTTP $responseCode")

data class PlayerClient(
    val name: String,
    val version: String,
    val apiKey: String,
    val userAgent: String,
    val osName: String? = null,
    val osVersion: String? = null,
    val deviceMake: String? = null,
    val deviceModel: String? = null,
    val androidSdkVersion: String? = null,
    val id: String = name,
    val platform: String? = null,
    val loginSupported: Boolean = false,
    val loginRequired: Boolean = false,
    val includeUserAgentInContext: Boolean = false,
    val useMusicPlayerEndpoint: Boolean = false,
    val isProgressiveOnly: Boolean = false,
) {
    val key = "$id@$version"
    val isEmbedded: Boolean
        get() = name == "WEB_EMBEDDED_PLAYER" || name == "TVHTML5_SIMPLY_EMBEDDED_PLAYER"
    val requiresCipher: Boolean
        get() = name == "WEB_REMIX" || name == "WEB_CREATOR" || name == "TVHTML5_SIMPLY" ||
            name == "WEB_KIDS" || name == "TVHTML5" || name == "WEB_EMBEDDED_PLAYER" || name == "MWEB"
    val needsSignatureTimestamp: Boolean
        get() = requiresCipher || name == "TVHTML5_SIMPLY_EMBEDDED_PLAYER"
    val needsPoToken: Boolean
        get() = name == "WEB_REMIX" || name == "WEB_CREATOR" || name == "TVHTML5_SIMPLY" ||
            name == "WEB_EMBEDDED_PLAYER" || name == "MWEB" || name == "ANDROID_MUSIC" || name == "ANDROID"
    val needsGvsPoToken: Boolean
        get() = needsPoToken || name == "TVHTML5" || name == "TVHTML5_SIMPLY_EMBEDDED_PLAYER"
    val requiresWebOrigin: Boolean
        get() = name == "WEB_REMIX" || name == "WEB_CREATOR" || name == "TVHTML5" ||
            name == "TVHTML5_SIMPLY_EMBEDDED_PLAYER" || name == "WEB_EMBEDDED_PLAYER" ||
            name == "MWEB" || name == "WEB_KIDS"
    val stripsMediaHeaders: Boolean
        get() = name == "VISIONOS" || name == "ANDROID_VR" || name == "TVHTML5_SIMPLY"
    val playerApiBase: String
        get() = when {
            name == "WEB_REMIX" || useMusicPlayerEndpoint -> MUSIC_API
            name == "WEB_CREATOR" -> STUDIO_API
            name == "MWEB" -> MWEB_API
            else -> YOUTUBE_API
        }
    val origin: String
        get() = when {
            name == "WEB_REMIX" || useMusicPlayerEndpoint -> YOUTUBE_MUSIC_ORIGIN
            name == "WEB_CREATOR" -> YOUTUBE_STUDIO_ORIGIN
            name == "MWEB" -> YOUTUBE_MWEB_ORIGIN
            else -> YOUTUBE_ORIGIN
        }
    val referer: String
        get() = if (isEmbedded) "https://www.reddit.com/" else "$origin/"
    // Mirrors Metrolist InnerTubeExtractor.buildHeaders(): non-web clients do not attach Origin/Referer.
    val streamRequestHeaders: Map<String, String> = buildMap {
        if (!stripsMediaHeaders && requiresWebOrigin) {
            put("Origin", origin)
            put("Referer", referer)
        }
    }
}

internal const val ARTIST_RELEASE_MAX_PAGES = 10
internal val EP_MARKER = Regex("(^|[^a-z])ep([^a-z]|$)")
internal val LATIN_AMERICA_OR_SPAIN = setOf("ES", "MX", "AR", "CO", "CL", "PE", "VE", "EC", "GT", "CU", "BO", "DO", "HN", "PY", "SV", "NI", "CR", "PR", "PA", "UY")
internal val ARABIC_COUNTRIES = setOf("SA", "EG", "AE", "IQ", "MA", "DZ", "SD", "YE", "SY", "TN", "JO", "LY", "LB", "OM", "KW", "QA", "BH")
internal val ENGLISH_COUNTRIES = setOf("US", "GB", "CA", "AU", "NZ", "IE", "ZA")
internal val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
internal val CLIENT_IDS = mapOf(
    "WEB" to "1",
    "MWEB" to "2",
    "ANDROID" to "3",
    "IOS" to "5",
    "TVHTML5" to "7",
    "ANDROID_CREATOR" to "14",
    "IOS_CREATOR" to "15",
    "ANDROID_KIDS" to "18",
    "ANDROID_MUSIC" to "21",
    "IOS_MUSIC" to "26",
    "ANDROID_VR" to "28",
    "ANDROID_TESTSUITE" to "30",
    "WEB_EMBEDDED_PLAYER" to "56",
    "WEB_CREATOR" to "62",
    "WEB_REMIX" to "67",
    "TVHTML5_SIMPLY" to "75",
    "WEB_KIDS" to "76",
    "TVHTML5_SIMPLY_EMBEDDED_PLAYER" to "85",
    "IOS_PRODUCER" to "92",
    "VISIONOS" to "101",
)
internal const val YOUTUBE_MUSIC_ORIGIN = "https://music.youtube.com"
internal const val YOUTUBE_STUDIO_ORIGIN = "https://studio.youtube.com"
internal const val YOUTUBE_MWEB_ORIGIN = "https://m.youtube.com"
internal const val MUSIC_API = "https://music.youtube.com/youtubei/v1"
internal const val STUDIO_API = "https://studio.youtube.com/youtubei/v1"
internal const val MWEB_API = "https://m.youtube.com/youtubei/v1"
internal const val YOUTUBE_API = "https://www.youtube.com/youtubei/v1"
internal const val MUSIC_VIDEO_TYPE_OMV = "MUSIC_VIDEO_TYPE_OMV"
internal val VIDEO_ID_PATTERN = Regex("[A-Za-z0-9_-]{11}")
internal const val LIBRARY_PLAYLISTS_BROWSE_ID = "FEmusic_liked_playlists"
internal const val LIBRARY_ALBUMS_BROWSE_ID = "FEmusic_liked_albums"
internal const val LIBRARY_ARTISTS_BROWSE_ID = "FEmusic_library_corpus_artists"
internal const val YT_HISTORY_BROWSE_ID = "FEmusic_history"
internal const val YT_LIKED_BROWSE_ID = "VLLM"

/** Every playlist browses as "VL" + id, RDCLAK mood playlists too: bare they 400 and fell back to a 24-track /next queue. */
internal fun playlistBrowseId(rawId: String): String =
    if (rawId.startsWith("VL") || rawId.startsWith("FE") || rawId.startsWith("MPRE") || rawId.startsWith("UC")) rawId else "VL$rawId"
internal const val YT_HOME_BROWSE_ID = "FEmusic_home"
internal const val YT_NEW_RELEASES_BROWSE_ID = "FEmusic_new_releases"
internal const val YT_CHARTS_BROWSE_ID = "FEmusic_charts"
internal const val MAX_CONTINUATION_PAGES = 600
internal const val WRITE_ACTIONS_PER_REQUEST = 50

internal const val HEDGED_CLIENT_STAGGER_DELAY_MS = 300L
internal const val DIRECT_FAST_CLIENT_TIMEOUT_MS = 8_000L
internal const val VISITOR_BOOTSTRAP_BUDGET_MS = 4_000L
internal const val VISITOR_BOOTSTRAP_RETRY_COOLDOWN_MS = 60_000L
internal const val BOT_CHECK_VISITOR_REFRESH_COOLDOWN_MS = 10_000L
internal const val POTOKEN_FAST_BUDGET_MS = 8_000L
internal const val DIRECT_FAST_PATH_BUDGET_MS = 16_000L
internal const val AUTHENTICATED_CIPHER_PATH_BUDGET_MS = 24_000L
internal const val AUTHENTICATED_CIPHER_CLIENT_BUDGET_MS = 20_000L
internal const val PLAYER_REQUEST_CALL_TIMEOUT_MS = 20_000L
internal const val CLIENT_RACE_TIMEOUT_MS = 8_000L
internal const val STREAM_RESOLVE_TOTAL_TIMEOUT_MS = 40_000L
internal const val INNERTUBEX_STAGE_TIMEOUT_MS = 10_000L
internal const val SIGNED_IN_INNERTUBEX_STAGE_TIMEOUT_MS = 16_000L
internal const val YOUTUBE_PROMOTE_BUDGET_MS = 12_000L

internal const val FAST_PREFERRED_CLIENT = "VISIONOS"
/**
 * visionOS direct URLs only: token-free, no cipher, full file over bounded ranges.
 * Everything else goes to InnerTubeX, whose health-scored catalog, cipher and
 * stream recovery replaced the hand-rolled web/TV fallbacks that used to sit here.
 */
internal val DIRECT_FAST_CLIENT_ORDER = listOf(
    "VISIONOS",
    "VISIONOS_1_02",
)
internal const val VIDEO_LOG_TAG = "InnerTubeVideo"
internal val VIDEO_CLIENT_ORDER = listOf("VISIONOS", "ANDROID_VR", "IOS", "TVHTML5")
internal val ALIGNMENT_AUDIO_CLIENT_ORDER = listOf("VISIONOS", "ANDROID_VR")
internal const val VIDEO_CLIENT_TIMEOUT_MS = 6_000L
internal const val VIDEO_CIPHER_CONTEXT_TTL_MS = 30 * 60 * 1000L
internal const val MAX_VIDEO_PROBES_PER_CLIENT = 2
internal const val MAX_FORMAT_PROBES_PER_CLIENT = 4
internal const val MAX_PLAYER_REQUEST_ATTEMPTS = 2
internal const val CONFIG_REQUEST_TIMEOUT_MS = 6_000L
internal const val WEB_CONFIG_RETRY_COOLDOWN_MS = 30_000L
internal const val RELATED_REQUEST_TIMEOUT_MS = 8_000L
internal const val SEARCH_REQUEST_TIMEOUT_MS = 10_000L
internal const val ACCOUNT_SWITCHER_TIMEOUT_MS = 15_000L
internal const val STREAM_PROBE_TIMEOUT_MS = 15_000L
internal const val DEFERRED_PROBE_DELAY_MS = 5_000L
internal const val HISTORY_PING_TIMEOUT_MS = 15_000L
internal const val URL_EXPIRY_MARGIN_MS = 2 * 60 * 1000L
internal const val REQUEST_RETRY_BASE_DELAY_MS = 250L
internal const val REQUEST_RETRY_JITTER_MS = 180L
internal const val UNKNOWN_STREAM_EXPIRY_TTL_MS = 5 * 60 * 1000L

internal val CONFIRMED_UNAVAILABLE_REASONS = listOf(
    "video has been removed",
    "video has been deleted",
    "video was removed",
    "video was deleted",
    "this video is private",
    "this is a private video",
    "not available in your country",
    "blocked in your country",
    "copyright claim",
)

internal const val CLIENT_COOLDOWN_MS = 60_000L
internal const val MAX_STREAM_CACHE_ENTRIES = 64
internal const val STREAM_TTL_MS = 4 * 60 * 60 * 1000L
internal const val MAX_MATCH_CACHE_ENTRIES = 1024
internal const val FALLBACK_TOKEN_SESSION = "lastwave_session"
internal const val ANONYMOUS_AUTH_SCOPE = "anonymous"
internal const val STREAM_LOG_TAG = "LastWaveStream"
internal const val PLAYLIST_LOG_TAG = "LastWavePlaylist"
internal const val WEB_USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"
internal const val FALLBACK_WEB_KEY = "AIzaSyC9XL3ZjWddXya6X74dJoCTL-WEYFDNX30"
internal const val FALLBACK_WEB_VERSION = "1.20260707.12.00"
internal const val VIDEO_SEARCH_FILTER = "EgWKAQIQAWoKEAkQBRAKEAMQBA=="
internal const val ARTIST_SEARCH_FILTER = "EgWKAQIgAWoKEAkQBRAKEAMQBA=="
internal const val ALBUM_SEARCH_FILTER = "EgWKAQIYAWoKEAkQBRAKEAMQBA=="
internal const val PODCASTS_BROWSE_ID = "FEmusic_podcasts"
internal const val PODCAST_EPISODES_SEARCH_FILTER = "EgWKAQJIAWoSEBEQAxAQEAUQChAOEAkQBBAV"
internal val CODEC_PATTERN = Regex("""codecs?=[\"']([^\"']+)["']""", RegexOption.IGNORE_CASE)

internal val PLAYER_CLIENTS = listOf(
    PlayerClient(
        name = "VISIONOS",
        version = "0.1",
        apiKey = "AIzaSyB-63vPrdThhKuerbB2N_l7Kwwcxj6yUAc",
        userAgent = "Mozilla/5.0 (Macintosh; Intel Mac OS X 14_6) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 Safari/605.1.15",
        osName = "VISION_OS",
        osVersion = "1.3",
        deviceMake = "Apple",
        deviceModel = "RealityDevice14,1",
        platform = "MOBILE",
        useMusicPlayerEndpoint = true,
    ),
    PlayerClient(
        id = "VISIONOS_1_02",
        name = "VISIONOS",
        version = "1.02",
        apiKey = "AIzaSyB-63vPrdThhKuerbB2N_l7Kwwcxj6yUAc",
        userAgent = "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15",
        osName = "visionOS",
        osVersion = "26.5.23O471",
        deviceMake = "Apple",
        deviceModel = "RealityDevice17,1",
        useMusicPlayerEndpoint = true,
    ),
    PlayerClient(
        name = "WEB_REMIX",
        version = FALLBACK_WEB_VERSION,
        apiKey = FALLBACK_WEB_KEY,
        userAgent = WEB_USER_AGENT,
        loginSupported = true,
    ),
    PlayerClient(
        name = "WEB_CREATOR",
        version = "1.20260708.06.00",
        apiKey = FALLBACK_WEB_KEY,
        userAgent = WEB_USER_AGENT,
        loginSupported = true,
        loginRequired = true,
    ),
    PlayerClient(
        name = "TVHTML5_SIMPLY",
        version = "1.0",
        apiKey = "AIzaSyAO_FJ2SlqAz8GlBg1fA54p0wDE7Xk80mU",
        userAgent = "Mozilla/5.0 (ChromiumStylePlatform) Cobalt/25.lts.30.1034943-gold (unlike Gecko), Unknown_TV_Unknown_0/Unknown (Unknown, Unknown)",
        useMusicPlayerEndpoint = true,
    ),
    PlayerClient(
        name = "ANDROID_KIDS",
        version = "7.36.1",
        apiKey = "AIzaSyA8eiZmM1FaDVjRy-df2KTyQ_vz_yYM39w",
        userAgent = "com.google.android.apps.youtube.kids/7.36.1 (Linux; U; Android 11) gzip",
        osName = "Android",
        osVersion = "11",
        androidSdkVersion = "30",
        includeUserAgentInContext = true,
    ),
    PlayerClient(
        name = "WEB_KIDS",
        version = "2.20260205.00.00",
        apiKey = FALLBACK_WEB_KEY,
        userAgent = WEB_USER_AGENT,
    ),
    PlayerClient(
        name = "ANDROID_VR",
        version = "1.65.10",
        apiKey = "AIzaSyD-p045F_WzU-vA_YgX20SCx4KAo",
        userAgent = "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
        osName = "Android",
        osVersion = "12L",
        deviceMake = "Oculus",
        deviceModel = "Quest 3",
        androidSdkVersion = "32",
        includeUserAgentInContext = true,
        useMusicPlayerEndpoint = true,
    ),
    PlayerClient(
        name = "IOS_PRODUCER",
        version = "0.10",
        apiKey = "AIzaSyB-63vPrdThhKuerbB2N_l7Kwwcxj6yUAc",
        userAgent = "com.google.ios.youtubeproducer/0.10 (iPhone16,2; U; CPU iOS 18_6_2 like Mac OS X;)",
        osName = "iPhone",
        osVersion = "18.6.2.22G100",
        deviceMake = "Apple",
        deviceModel = "iPhone16,2",
        includeUserAgentInContext = true,
        isProgressiveOnly = true,
    ),
    PlayerClient(
        name = "TVHTML5",
        version = "7.20260707.07.00",
        apiKey = "AIzaSyAO_FJ2SlqAz8GlBg1fA54p0wDE7Xk80mU",
        userAgent = "Mozilla/5.0 (ChromiumStylePlatform) Cobalt/25.lts.30.1034943-gold (unlike Gecko), Unknown_TV_Unknown_0/Unknown (Unknown, Unknown)",
        loginSupported = true,
        includeUserAgentInContext = true,
    ),
    PlayerClient(
        name = "ANDROID_MUSIC",
        version = "8.25.52",
        apiKey = "AIzaSyA8eiZmM1FaDVjRy-df2KTyQ_vz_yYM39w",
        userAgent = "com.google.android.apps.youtube.music/8.25.52 (Linux; U; Android 14) gzip",
        osName = "Android",
        osVersion = "14",
        androidSdkVersion = "34",
        includeUserAgentInContext = true,
    ),
    PlayerClient(
        name = "IOS",
        version = "21.26.4",
        apiKey = "AIzaSyB-63vPrdThhKuerbB2N_l7Kwwcxj6yUAc",
        userAgent = "com.google.ios.youtube/21.26.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)",
        osName = "iPhone",
        osVersion = "18.3.2.22D82",
        deviceMake = "Apple",
        deviceModel = "iPhone16,2",
        includeUserAgentInContext = true,
    ),
)
