package com.lastwave.app.ui.player

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** JellyWave's Now Playing look options (Settings > Player look). Values are Compose state, so the player updates live. */
object JwPlayerPrefs {
    private var prefs: SharedPreferences? = null

    /** The track's fluid colours behind the header (and the full-screen cover fading into them). */
    var fluidHeader by mutableStateOf(true); private set
    /** A glass pill behind the "Now playing" label. */
    var glassNowPlaying by mutableStateOf(false); private set
    /** A glass strip behind the system status bar. */
    var glassStatusBar by mutableStateOf(false); private set
    /** The status-bar glass is a tall, soft pull that fades out downwards instead of a thin strip. */
    var glassStatusLong by mutableStateOf(false); private set
    /** Where the DJ bar sits on Now Playing: "top" (under the header), "seek" (under the seek bar) or "controls" (under the play controls). */
    var djBar by mutableStateOf("top"); private set
    /** The floating voice-control mic. */
    var voiceButton by mutableStateOf(true); private set
    /** Ask for a download quality each time an album or playlist is downloaded. */
    var askDownloadQuality by mutableStateOf(false); private set
    /** Tapping a library song opens its lyrics instead of playing it. */
    var lyricsOnlyTap by mutableStateOf(false); private set
    /** A flag button in the Now Playing header to mark the song for review (wrong cover, audio problem...). */
    var reviewButton by mutableStateOf(true); private set

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences("jw_player", Context.MODE_PRIVATE)
        prefs = p
        fluidHeader = p.getBoolean("fluid_header", true)
        glassNowPlaying = p.getBoolean("glass_now_playing", false)
        glassStatusBar = p.getBoolean("glass_status_bar", false)
        glassStatusLong = p.getBoolean("glass_status_long", false)
        djBar = p.getString("dj_bar", "top") ?: "top"
        voiceButton = p.getBoolean("voice_button", true)
        lyricsOnlyTap = p.getBoolean("lyrics_only_tap", false)
        askDownloadQuality = p.getBoolean("ask_dl_quality", false)
        reviewButton = p.getBoolean("review_button", true)
    }

    fun saveFluidHeader(v: Boolean) { fluidHeader = v; prefs?.edit()?.putBoolean("fluid_header", v)?.apply() }
    fun saveGlassNowPlaying(v: Boolean) { glassNowPlaying = v; prefs?.edit()?.putBoolean("glass_now_playing", v)?.apply() }
    fun saveGlassStatusLong(v: Boolean) { glassStatusLong = v; prefs?.edit()?.putBoolean("glass_status_long", v)?.apply() }
    fun saveGlassStatusBar(v: Boolean) { glassStatusBar = v; prefs?.edit()?.putBoolean("glass_status_bar", v)?.apply() }
    fun saveVoiceButton(v: Boolean) { voiceButton = v; prefs?.edit()?.putBoolean("voice_button", v)?.apply() }
    fun saveAskDownloadQuality(v: Boolean) { askDownloadQuality = v; prefs?.edit()?.putBoolean("ask_dl_quality", v)?.apply() }
    fun saveLyricsOnlyTap(v: Boolean) { lyricsOnlyTap = v; prefs?.edit()?.putBoolean("lyrics_only_tap", v)?.apply() }
    fun saveReviewButton(v: Boolean) { reviewButton = v; prefs?.edit()?.putBoolean("review_button", v)?.apply() }
    fun saveDjBar(v: String) { djBar = v; prefs?.edit()?.putString("dj_bar", v)?.apply() }
}
