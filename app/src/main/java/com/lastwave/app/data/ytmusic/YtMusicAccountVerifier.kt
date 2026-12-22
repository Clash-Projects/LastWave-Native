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
 * Verifies cookies against YouTube Music BEFORE mutating persisted auth state.
 * Keeps any existing session untouched if verification fails, and triggers
 * library/sync refresh on [applicationScope] so leaving the login screen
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

    var lastFailure = YtFetchResult.Failure(
        YtSyncFailureKind.AUTH_EXPIRED,
        "Couldn't verify your YouTube Music session. Please sign in again.",
    )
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
            is YtFetchResult.Success -> {
                feedRepository.clearAccountCache()
                tasteProfileProvider.invalidate()
                ytAuthManager.connect(
                    rawCookieHeader = activeCookieHeader,
                    accountName = result.data.accountName,
                    channelHandle = result.data.channelHandle,
                    photoUrl = result.data.photoUrl,
                )
                runCatching { sessionPreferences.exitGuestMode() }
                applicationScope.launch {
                    runCatching { libraryManager.refresh() }
                    runCatching { syncManager.syncNow("connected") }
                }
                return YtConnectOutcome.Connected(result.data)
            }
            is YtFetchResult.Empty -> {
                lastFailure = YtFetchResult.Failure(
                    YtSyncFailureKind.PARSE_ERROR,
                    "YouTube Music returned an empty profile response.",
                )
            }
            is YtFetchResult.Failure -> {
                lastFailure = result
                val shouldRetry = result.kind == YtSyncFailureKind.NETWORK ||
                    (readFreshCookies != null && result.kind == YtSyncFailureKind.AUTH_EXPIRED)
                if (!shouldRetry) break
            }
        }
    }
    return YtConnectOutcome.Failed(lastFailure)
}
