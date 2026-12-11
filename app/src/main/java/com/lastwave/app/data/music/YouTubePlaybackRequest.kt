package com.lastwave.app.data.music

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Always prefer the token-free, no-cipher fast client (VISIONOS) first, then
 * VISIONOS 1.02, then other healthy non-cipher clients (or last non-cipher
 * winner), then cipher/web clients (WEB_REMIX, WEB_CREATOR, TVHTML5_SIMPLY, etc.),
 * and keep progressive muxed fallback (IOS_PRODUCER) strictly last.
 */
internal fun playbackClientPriority(name: String, @Suppress("UNUSED_PARAMETER") connected: Boolean, lastSuccessful: String?): Int {
    val requiresCipher = name == "WEB_REMIX" || name == "WEB_CREATOR" || name == "TVHTML5_SIMPLY" ||
        name == "WEB_KIDS" || name == "TVHTML5" || name == "WEB_EMBEDDED_PLAYER" || name == "MWEB"
    return when {
        name == FAST_PREFERRED_CLIENT -> 0
        name == "VISIONOS_1_02" -> 1
        name == "IOS_PRODUCER" -> 4
        !requiresCipher && name == lastSuccessful -> 1
        !requiresCipher -> 2
        else -> 3
    }
}

/** Matches Metrolist InnerTube.buildPlayerBody() + player integrity fields. */
internal fun playbackPlayerBody(
    videoId: String,
    context: JsonObject,
    signatureTimestamp: Int?,
    playerPoToken: String?,
    useMusicPlayerEndpoint: Boolean = false,
    isEmbedded: Boolean = false,
): JsonObject = buildJsonObject {
    put("context", context)
    put("videoId", videoId)
    if (signatureTimestamp != null || isEmbedded) {
        put("playbackContext", buildJsonObject {
            put("contentPlaybackContext", buildJsonObject {
                if (!useMusicPlayerEndpoint) {
                    put("html5Preference", "HTML5_PREF_WANTS")
                }
                if (signatureTimestamp != null) {
                    put("signatureTimestamp", signatureTimestamp)
                }
            })
        })
    }
    if (isEmbedded) {
        put("thirdParty", buildJsonObject { put("embedUrl", "https://www.reddit.com/") })
    }
    if (!playerPoToken.isNullOrBlank()) {
        put("serviceIntegrityDimensions", buildJsonObject { put("poToken", playerPoToken) })
    }
    put("contentCheckOk", true)
    put("racyCheckOk", true)
    if (!useMusicPlayerEndpoint) {
        put("videoCheckOk", true)
    }
}
