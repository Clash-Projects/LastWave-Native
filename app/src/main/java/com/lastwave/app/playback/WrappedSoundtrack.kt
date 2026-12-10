@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.lastwave.app.playback

import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import android.util.Log
import androidx.annotation.MainThread
import androidx.media.AudioAttributesCompat
import androidx.media.AudioFocusRequestCompat
import androidx.media.AudioManagerCompat
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.playlist.PlaylistRepository
import com.lastwave.app.data.wrapped.WrappedPreviewCue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import kotlin.math.sqrt

/** One story owns its preview decks and one transient focus request. Nothing is published to a media session. */
class WrappedSoundtrack @Inject constructor(
    private val music: MusicPlayer,
    private val cue: WrappedPreviewCue,
    playlists: PlaylistRepository,
) {
    private class Deck(val track: PlayableTrack) {
        var player: ExoPlayer? = null
        var prepare: Job? = null
        var fade: Job? = null
        var gain = 0f
        var rising = false
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val audio = music.appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val localSongs = scope.async(Dispatchers.IO, start = CoroutineStart.LAZY) {
        try {
            playlists.getLocalSongs()?.tracks.orEmpty().associateBy { it.key }
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            emptyMap()
        }
    }
    private val decks = mutableMapOf<PlayableTrack, Deck>()
    private var current: PlayableTrack? = null
    private var next: PlayableTrack? = null
    private var audible = false
    private var opened = false
    private var closed = false
    private var superseded = false
    private var resumeQueue: (() -> Unit)? = null
    private var request: AudioFocusRequestCompat? = null
    private var focusGranted = false
    private var focusInterrupted = false
    private var requestDenied = false

    @MainThread
    fun update(current: PlayableTrack?, next: PlayableTrack?, audible: Boolean) {
        if (closed || superseded) return
        this.current = current
        this.next = next?.takeUnless { it == current }
        if (this.audible != audible) {
            this.audible = audible
            if (audible) requestDenied = false else abandonFocus()
        }
        if (!opened && current != null) {
            opened = true
            resumeQueue = music.holdQueueForWrapped()
            scope.launch {
                // A new command from a headset, a receiver, or the notification gets the transport back.
                music.state.dropWhile { it.isPlaying }.first { it.isPlaying }
                superseded = true
                resumeQueue = null
                abandonFocus()
                decks.values.toList().forEach(::discard)
            }
        }
        reconcile()
    }

    @MainThread
    fun close() {
        if (closed) return
        closed = true
        scope.cancel()
        decks.values.toList().forEach(::discard)
        abandonFocus()
        if (!focusInterrupted) resumeQueue?.invoke()
        resumeQueue = null
    }

    private fun reconcile() {
        if (closed || superseded) return
        if (audible && decks[current]?.player != null && request == null && !requestDenied) requestFocus()
        val canPlay = audible && focusGranted
        val outgoing = if (canPlay) decks.values
            .filter { it.track != current && it.gain > 0f && it.player?.playWhenReady == true }
            .maxByOrNull { it.gain }
        else null
        // During a crossfade the outgoing clip still owns the second decoder.
        val preload = next.takeIf { outgoing == null || outgoing.track == next }
        for (deck in decks.values.toList()) {
            when {
                deck == outgoing -> fade(deck, play = false)
                deck.track == current && canPlay -> fade(deck, play = true)
                deck.track == current || deck.track == preload -> silence(deck)
                else -> discard(deck)
            }
        }
        current?.let(::prepare)
        preload?.let(::prepare)
    }

    private fun prepare(track: PlayableTrack) {
        if (track in decks) return
        val deck = Deck(track)
        decks[track] = deck
        deck.prepare = scope.launch {
            try {
                val playable = if (track.videoId.isNullOrBlank() && track.playbackUrl.isNullOrBlank()) {
                    localSongs.await()[GeneratedTrack(track.title, track.artist).key]?.toPlayableTrack() ?: track
                } else track
                val player = withTimeoutOrNull(25_000L) { music.prepareWrappedPreview(playable, cue) } ?: return@launch
                deck.player = player
                player.addListener(object : Player.Listener {
                    override fun onPlayerError(error: PlaybackException) {
                        silence(deck)
                        deck.player = null
                        player.release()
                    }
                })
                reconcile()
            } catch (e: Exception) {
                if (e is CancellationException) currentCoroutineContext().ensureActive()
                Log.d("WrappedSoundtrack", "Preview unavailable for ${track.title}", e)
            }
        }
    }

    private fun fade(deck: Deck, play: Boolean) {
        val player = deck.player ?: return
        if (deck.rising == play) return
        deck.fade?.cancel()
        deck.rising = play
        if (play) player.play()
        val from = deck.gain * deck.gain
        val to = if (play) 1f else 0f
        deck.fade = scope.launch {
            val start = SystemClock.elapsedRealtime()
            while (true) {
                val t = ((SystemClock.elapsedRealtime() - start) / 600f).coerceAtMost(1f)
                deck.gain = sqrt(from * (1f - t) + to * t)
                player.volume = music.appVolume * deck.gain
                if (t == 1f) break
                delay(16)
            }
            if (!play) {
                player.pause()
                reconcile()
            }
        }
    }

    private fun silence(deck: Deck) {
        deck.fade?.cancel()
        deck.rising = false
        deck.gain = 0f
        deck.player?.let { player ->
            player.volume = 0f
            player.pause()
        }
    }

    private fun discard(deck: Deck) {
        decks.remove(deck.track)
        deck.prepare?.cancel()
        deck.fade?.cancel()
        deck.player?.release()
        deck.player = null
    }

    private fun requestFocus() {
        lateinit var pending: AudioFocusRequestCompat
        pending = AudioFocusRequestCompat.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(AudioAttributesCompat.Builder()
                .setUsage(AudioAttributesCompat.USAGE_MEDIA)
                .setContentType(AudioAttributesCompat.CONTENT_TYPE_MUSIC)
                .build())
            .setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener { change ->
                if (request !== pending) return@setOnAudioFocusChangeListener
                focusGranted = change == AudioManager.AUDIOFOCUS_GAIN
                focusInterrupted = !focusGranted
                if (change == AudioManager.AUDIOFOCUS_LOSS) {
                    requestDenied = true
                    resumeQueue = null
                    abandonFocus()
                }
                reconcile()
            }
            .build()
        request = pending
        focusGranted = AudioManagerCompat.requestAudioFocus(audio, pending) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        focusInterrupted = !focusGranted
        if (!focusGranted) {
            request = null
            requestDenied = true
        }
    }

    private fun abandonFocus() {
        val previous = request
        request = null
        focusGranted = false
        if (previous != null) AudioManagerCompat.abandonAudioFocusRequest(audio, previous)
    }
}
