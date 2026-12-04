package com.lastwave.app.ui.voice

import android.content.Context
import androidx.lifecycle.ViewModel
import com.lastwave.app.data.dj.DjController
import com.lastwave.app.data.dj.DjRequest
import com.lastwave.app.playback.AndroidAutoMediaLibrary
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.ui.library.JellyNavigator
import com.lastwave.app.ui.navigation.AppRouteNavigator
import com.lastwave.app.ui.navigation.Screen
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Screens the voice commands can open; PlayerHost and FullPlayer listen for these. */
enum class VoiceUi { NOW_PLAYING, LYRICS, LYRICS_HALF, LYRICS_FULL, QUEUE, BEHIND, CLOSE }

/**
 * Voice control for the whole app. [handle] takes what was said and does it, returning a short line to show.
 * Playback: pause, play, next, previous, shuffle. Screens: now playing, lyrics (also half and full screen), queue, about
 * this song, close. Finding things: "search ...", "open artist ...", "open album ...", "play playlist ...", "play ..."
 * (moods, decades, genres, artists or songs go through the DJ).
 */
@Singleton
class VoiceControl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val player: MusicPlayer,
    private val library: AndroidAutoMediaLibrary,
    private val nav: JellyNavigator,
    private val routes: AppRouteNavigator,
) {
    private val _ui = MutableSharedFlow<VoiceUi>(extraBufferCapacity = 4)
    val ui: SharedFlow<VoiceUi> = _ui

    /** Set by "full screen lyrics"; the player takes it once the lyrics tab is showing. */
    val fullLyricsPending = kotlinx.coroutines.flow.MutableStateFlow(false)

    private fun open(c: VoiceUi, say: String): String {
        if (c == VoiceUi.LYRICS_FULL) fullLyricsPending.value = true
        _ui.tryEmit(c); return say
    }

    suspend fun handle(said: String): String {
        val n = VoiceGrammar.clean(said)
        if (n.isEmpty()) return "Didn't catch that"
        val dj = DjController.get(context)

        // Playback
        if (Regex("^(pause|stop|hold on|hold up|be quiet|silence|mute|quiet)( the)?( music| song| track| playback| it)?$").matches(n)) { player.pause(); return "Paused" }
        if (Regex("^(play|resume|continue|unpause|keep going|carry on|go on|start playing|play it|play again|play music|play the music)( the)?( music| song| track)?$").matches(n)) { player.resume(); return "Playing" }
        if (Regex("^(next|skip|forward|skip ahead|skip it|skip this|skip that|play next|play the next one|next one|next up|go next|go to the next( song| one)?)( the)?( song| track| one)?$").matches(n)) {
            player.next()
            return "Next"
        }
        if (Regex("^(previous|go back|back|last song|play previous|play the last one|play the previous one|play the previous song|go to the previous( song| one)?|previous one|last one|before|replay|play that again|play the last song)( song| track| one)?$").matches(n)) { player.previous(); return "Previous" }
        if (Regex("^(turn )?(shuffle|shuffle on|shuffle off|turn shuffle on|turn shuffle off)$").matches(n)) {
            val want = when { n.endsWith("off") -> false; n.endsWith("on") -> true; else -> !player.state.value.shuffleEnabled }
            if (want != player.state.value.shuffleEnabled) player.toggleShuffle()
            return if (want) "Shuffle on" else "Shuffle off"
        }
        Regex("^(turn )?(the )?(volume|sound) (up|down)( a (bit|little))?$|^(louder|quieter|turn it up|turn it down|turn up|turn down|lower the volume|raise the volume|volume up|volume down)$").find(n)?.let {
            val up = Regex("\\b(up|louder|raise)\\b").containsMatchIn(n)
            val v = (player.state.value.appVolume + if (up) 0.15f else -0.15f).coerceIn(0f, 1f)
            player.setAppVolume(v)
            return if (up) "Louder" else "Quieter"
        }
        if (Regex("^skip (the )?(dj|category|section)$").matches(n)) { dj.skipCategory(player); return "Skipped" }

        if (Regex("^(turn )?lyrics only( mode)?( on| off)?$|^(turn )?(on|off) lyrics only( mode)?$").matches(n)) {
            val on = if (Regex("\\boff\\b").containsMatchIn(n)) false else if (Regex("\\bon\\b").containsMatchIn(n)) true else !com.lastwave.app.ui.player.JwPlayerPrefs.lyricsOnlyTap
            com.lastwave.app.ui.player.JwPlayerPrefs.saveLyricsOnlyTap(on)
            return if (on) "Tapping a song now shows its lyrics" else "Tapping a song plays it again"
        }

        // Screens
        if (Regex("(full ?screen|fullscreen).*lyrics|lyrics.*(full ?screen|fullscreen)").containsMatchIn(n)) return open(VoiceUi.LYRICS_FULL, "Full-screen lyrics")
        if (Regex("(half|inline|split).*lyrics|lyrics.*(half|inline|split)").containsMatchIn(n)) return open(VoiceUi.LYRICS_HALF, "Lyrics")
        if (Regex("^(open |show |go to |bring up )?(the )?lyrics$").matches(n)) return open(VoiceUi.LYRICS, "Lyrics")
        if (Regex("^(open |show |go to )?(the )?(now playing|player)$").matches(n)) return open(VoiceUi.NOW_PLAYING, "Now playing")
        if (Regex("^(open |show |go to )?(the )?(queue|up next)$").matches(n)) return open(VoiceUi.QUEUE, "Queue")
        if (Regex("^(open |show )?(about (this |the )?song|behind the song|the song story|song story|tell me about (this |the )?song)$").matches(n)) return open(VoiceUi.BEHIND, "About this song")
        if (Regex("^(close|minimi[sz]e|collapse|go back to the app|hide the player)( the)?( player)?$").matches(n)) return open(VoiceUi.CLOSE, "Closed")

        // Finding things
        Regex("^search( for)? (.+)$").find(n)?.let { routes.navigateTo(Screen.Search.createRoute(it.groupValues[2])); return "Searching ${it.groupValues[2]}" }
        Regex("^(open|show|go to) (the )?artist (.+)$").find(n)?.let { m ->
            return if (nav.tryArtist(m.groupValues[3])) "Opened ${m.groupValues[3]}" else "Couldn't find that artist"
        }
        Regex("^(open|show|go to) (the )?album (.+)$").find(n)?.let { m ->
            return if (nav.tryAlbum(m.groupValues[3], null)) "Opened ${m.groupValues[3]}" else "Couldn't find that album"
        }
        Regex("^play (the )?playlist (.+)$").find(n)?.let { m ->
            return if (library.playSearch(m.groupValues[2], player)) "Playing ${m.groupValues[2]}" else "Couldn't find that playlist"
        }
        Regex("^play (the )?(album|artist|song|track|some|something|music by|songs by) ?(.*)$").find(n)?.let { m ->
            val what = m.groupValues[3].ifBlank { return "Say what to play" }
            return playByName(dj, what)
        }
        Regex("^(play|put on) (.+)$").find(n)?.let { return playByName(dj, it.groupValues[2]) }
        if (Regex("^dj( .*)?$").matches(n)) return playByName(dj, n.removePrefix("dj").trim())

        return "Didn't understand \"$said\""
    }

    /** A mood, decade, genre, artist or song: the DJ finds it in your library and keeps going from there. */
    private suspend fun playByName(dj: DjController, what: String): String {
        val req = runCatching { dj.engine.parse(what) }.getOrNull()
        if (req == null || req is DjRequest.Auto) return "Couldn't find $what"
        dj.start(player, req)
        return "Playing ${req.label}"
    }
}

@HiltViewModel
class VoiceHolder @Inject constructor(val control: VoiceControl) : ViewModel()
