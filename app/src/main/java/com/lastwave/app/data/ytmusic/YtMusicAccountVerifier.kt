package com.lastwave.app.data.ytmusic

import com.lastwave.app.data.feed.FeedRepository
import com.lastwave.app.data.generate.TasteProfileProvider
import com.lastwave.app.data.local.SessionPreferences
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.music.YtAccountInfo
import com.lastwave.app.data.music.YtFetchResult
import com.lastwave.app.data.music.YtSyncFailureKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

sealed interface YtConnectOutcome {
    data class Connected(val info: YtAccountInfo) : YtConnectOutcome
    data class Failed(val failure: YtFetchResult.Failure) : YtConnectOutcome
}

/**
 * Checks cookies against YouTube Music BEFORE mutating persisted auth state.
 * Only a session YouTube rejects is refused, and then any existing session stays
 * untouched. A slow or unreadable profile must never reject valid cookies: the
 * account connects under a placeholder and Home fetches the real name later.
 * Library/sync refresh runs on [applicationScope] so leaving the login screen
 * cannot cancel it.
 */
suspend fun verifyAndConnectYouTubeAccount(
    rawCookieHeader: String?,
    ytAuthManager: YtMusicAuthManager,
    innerTube: InnerTubeMusicApi,
    sessionPreferences: SessionPreferences,
    libraryManager: YtMusicLibraryManager,
    syncManager: YtMusicSyncManager,
    tasteProfileProvider: TasteProfileProvider,
    feedRepository: FeedRepository,
    applicationScope: CoroutineScope,
    readFreshCookies: (() -> String?)? = null,
    retryDelaysMs: LongArray = longArrayOf(0L, 1_000L, 2_000L),
): YtConnectOutcome {
    val normalized = try {
        CookieNormalizer.normalize(rawCookieHeader.orEmpty())
    } catch (e: Exception) {
        return YtConnectOutcome.Failed(
            YtFetchResult.Failure(
                YtSyncFailureKind.AUTH_EXPIRED,
                e.message ?: "Invalid cookies. Make sure YouTube Music session cookies are present.",
            ),
        )
    }
    var activeCookieHeader = normalized
    var activeCookieMap = YtMusicAuthManager.parseCookieHeader(activeCookieHeader)
    if (!YtMusicAuthManager.hasRequiredSessionTokens(activeCookieMap)) {
        return YtConnectOutcome.Failed(
            YtFetchResult.Failure(
                YtSyncFailureKind.AUTH_EXPIRED,
                "Sign-in incomplete — finish signing in on YouTube Music, then try again.",
            ),
        )
    }

    suspend fun connect(info: YtAccountInfo): YtConnectOutcome {
        feedRepository.clearAccountCache()
        tasteProfileProvider.invalidate()
        ytAuthManager.connect(
            rawCookieHeader = activeCookieHeader,
            accountName = info.accountName,
            channelHandle = info.channelHandle,
            photoUrl = info.photoUrl,
        )
        runCatching { sessionPreferences.exitGuestMode() }
        applicationScope.launch {
            runCatching { libraryManager.refresh() }
            runCatching { syncManager.syncNow("connected") }
        }
        return YtConnectOutcome.Connected(info)
    }

    var rejection: YtFetchResult.Failure? = null
    for ((attempt, waitMs) in retryDelaysMs.withIndex()) {
        if (waitMs > 0L) delay(waitMs)
        if (attempt > 0 && readFreshCookies != null) {
            val freshRaw = runCatching { readFreshCookies() }.getOrNull()
            if (!freshRaw.isNullOrBlank()) {
                val freshNormalized = runCatching { CookieNormalizer.normalize(freshRaw) }.getOrDefault(freshRaw)
                val freshMap = YtMusicAuthManager.parseCookieHeader(freshNormalized)
                if (YtMusicAuthManager.hasRequiredSessionTokens(freshMap)) {
                    activeCookieHeader = freshNormalized
                    activeCookieMap = freshMap
                }
            }
        }
        val candidate = YtConnection(
            cookies = activeCookieMap,
            accountName = YtMusicAuthManager.PLACEHOLDER_ACCOUNT_NAME,
        )
        val result = try {
            innerTube.fetchAccountInfoResult(account = candidate, checkAccountMatch = false)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            YtFetchResult.Failure(
                YtSyncFailureKind.NETWORK,
                "Couldn't reach YouTube Music to verify your account.",
            )
        }
        when (result) {
            is YtFetchResult.Success -> return connect(result.data)
            is YtFetchResult.Empty -> break
            is YtFetchResult.Failure -> {
                if (result.kind == YtSyncFailureKind.AUTH_EXPIRED) rejection = result
                val shouldRetry = result.kind == YtSyncFailureKind.NETWORK ||
                    (readFreshCookies != null && result.kind == YtSyncFailureKind.AUTH_EXPIRED)
                if (!shouldRetry) break
            }
        }
    }
    return rejection?.let { YtConnectOutcome.Failed(it) }
        ?: connect(YtAccountInfo(YtMusicAuthManager.PLACEHOLDER_ACCOUNT_NAME, null, null))
}
