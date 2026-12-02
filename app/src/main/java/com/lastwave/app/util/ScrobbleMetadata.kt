package com.lastwave.app.util

private val topicSuffix = Regex("""(?i)\s*-\s*topic$""")
private val vevoSuffix = Regex("""(?i)\s*vevo$""")
private val titleSuffix = Regex(
    """(?i)\s*[\(\[](official\s*(music\s*)?video|official\s*audio|visualizer|audio|lyric\s*video|lyrics|hd|4k|remastered|hq)[\)\]]""",
)

/** Playback submissions and local history must identify metadata in exactly the same way. */
fun cleanScrobbleMetadata(title: String, artist: String): Pair<String, String> {
    var cleanArtist = artist.trim().replace(topicSuffix, "").replace(vevoSuffix, "").trim()
    if (ArtistHelper.isPlayCountOrStat(cleanArtist)) cleanArtist = ""
    val cleanTitle = title.trim().replace(titleSuffix, "").trim()
    return cleanTitle.ifBlank { title } to cleanArtist.ifBlank { artist }
}
