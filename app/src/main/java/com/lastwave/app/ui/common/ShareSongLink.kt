package com.lastwave.app.ui.common

import android.content.Context
import android.content.Intent
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Shares a song as one link the receiver opens on THEIR platform (Spotify, Apple Music, YouTube Music, Tidal, Deezer...).
 * Your files are private, so the song is found in Apple's free public catalogue (iTunes Search, no key) and wrapped in a
 * song.link page (Odesli), which shows the receiver buttons for every service. One small request, no account.
 * If the song can't be found, it shares "Title - Artist" as plain text instead.
 */
object ShareSongLink {
    private val http by lazy { OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS).build() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private fun norm(s: String) = s.lowercase().replace(Regex("\\(.*?\\)|\\[.*?]"), " ").replace(Regex("[^a-z0-9]+"), " ").trim()

    fun share(context: Context, title: String, artist: String) {
        Toast.makeText(context, "Making a link…", Toast.LENGTH_SHORT).show()
        scope.launch {
            val url = withContext(Dispatchers.IO) { runCatching { find(title, artist) }.getOrNull() }
            val text = if (url != null) "$title – $artist\nhttps://song.link/$url" else "$title – $artist"
            val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text) }
            context.startActivity(Intent.createChooser(send, "Share song").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /** Same as [share], for an album (Apple's album page wrapped in a song.link page). */
    fun shareAlbum(context: Context, album: String, artist: String) {
        Toast.makeText(context, "Making a link…", Toast.LENGTH_SHORT).show()
        scope.launch {
            val url = withContext(Dispatchers.IO) { runCatching { findAlbum(album, artist) }.getOrNull() }
            val text = if (url != null) "$album – $artist\nhttps://song.link/$url" else "$album – $artist"
            val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text) }
            context.startActivity(Intent.createChooser(send, "Share album").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun findAlbum(album: String, artist: String): String? {
        val term = URLEncoder.encode("$album $artist", "UTF-8")
        val req = Request.Builder().url("https://itunes.apple.com/search?media=music&entity=album&limit=10&term=$term").build()
        val body = http.newCall(req).execute().use { if (it.isSuccessful) it.body?.string() else null } ?: return null
        val arr = JSONObject(body).optJSONArray("results") ?: return null
        val t = norm(album); val a = norm(artist)
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val link = o.optString("collectionViewUrl").ifBlank { continue }
            val cn = norm(o.optString("collectionName")); val an = norm(o.optString("artistName"))
            if ((cn == t || cn.contains(t) || t.contains(cn)) && (a.isBlank() || an.contains(a) || a.contains(an))) return link
        }
        return null
    }

    private fun find(title: String, artist: String): String? {
        val term = URLEncoder.encode("$title $artist", "UTF-8")
        val req = Request.Builder().url("https://itunes.apple.com/search?media=music&entity=song&limit=10&term=$term").build()
        val body = http.newCall(req).execute().use { if (it.isSuccessful) it.body?.string() else null } ?: return null
        val arr = JSONObject(body).optJSONArray("results") ?: return null
        val t = norm(title); val a = norm(artist)
        var fallback: String? = null
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val link = o.optString("trackViewUrl").ifBlank { continue }
            val tn = norm(o.optString("trackName")); val an = norm(o.optString("artistName"))
            val titleOk = tn == t || tn.contains(t) || t.contains(tn)
            val artistOk = an.contains(a) || a.contains(an) || a.split(' ').any { it.length > 2 && an.contains(it) }
            if (titleOk && artistOk) return link
            if (fallback == null && titleOk) fallback = link
        }
        return null.also { /* a title match with the wrong artist is more likely a different song, so don't guess */ }
    }
}
