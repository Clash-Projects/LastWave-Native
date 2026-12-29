package com.lastwave.app.util

// Lazy: Regex compilation in <clinit> stalled the main thread on low-end devices.
private val topicSuffix by lazy { Regex("""(?i)\s*-\s*topic$""") }
private val vevoSuffix by lazy { Regex("""(?i)\s*vevo$""") }
private val titleSuffix by lazy {
    Regex(
        """(?i)\s*[\(\[](official\s*(music\s*)?video|official\s*audio|visualizer|audio|lyric\s*video|lyrics|hd|4k|remastered|hq)[\)\]]""",
    )
}

private val extraTitleSuffix by lazy {
    Regex(
        """(?i)\s*[\(\[](?:feat\.?|ft\.?|featuring|with|explicit|clean|live|acoustic|version|edit|mix|remaster(?:ed)?|radio\s*edit|mono|stereo)[^\)\]]*[\)\]]""",
    )
}
private val dashRemasterSuffix by lazy { Regex("""(?i)\s+-\s+(?:\d{4}\s+)?remaster(?:ed)?(?:\s+\d{4})?$""") }
private val collapseSpaces by lazy { Regex("""\s+""") }

/** Playback submissions and local history must identify metadata in exactly the same way. */
fun cleanScrobbleMetadata(title: String, artist: String): Pair<String, String> {
    var cleanArtist = artist.trim().replace(topicSuffix, "").replace(vevoSuffix, "").trim()
    if (ArtistHelper.isPlayCountOrStat(cleanArtist)) cleanArtist = ""
    val cleanTitle = title.trim().replace(titleSuffix, "").trim()
    return cleanTitle.ifBlank { title } to cleanArtist.ifBlank { artist }
}

/** Normalized key matching equivalent track/artist variants across YouTube Music, Local and scrobblers. */
fun normalizedDiscoveryKey(title: String, artist: String): String {
    val (cleanedTitle, cleanedArtist) = cleanScrobbleMetadata(title, artist)
    val strippedTitle = cleanedTitle
        .replace(extraTitleSuffix, "")
        .replace(dashRemasterSuffix, "")
        .trim()
        .ifBlank { cleanedTitle }
        .replace(collapseSpaces, " ")
        .lowercase()
    val primary = ArtistHelper.primaryArtist(cleanedArtist).ifBlank { cleanedArtist }
        .trim()
        .replace(collapseSpaces, " ")
        .lowercase()
    return "$strippedTitle|$primary"
}
