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
import com.lastwave.app.data.generate.LocalAudioFormats
import com.lastwave.app.data.generate.youtubeVideoIdOrNull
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
    private class Deck(track: PlayableTrack) {
        val key = track.mediaIdKey()
        var player: ExoPlayer? = null
        var prepare: Job? = null
        var fade: Job? = null
        var gain = 0f
        var rising = false

        fun releasePlayer() {
            val previous = player
            player = null
            previous?.release()
        }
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
    private val decks = mutableMapOf<String, Deck>()
    private var current: PlayableTrack? = null
    private var next: PlayableTrack? = null
    private var audible = false
    private var opened = false
    private var closed = false
    private var superseded = false
    private var resumeQueue: (() -> Unit)? = null
    private val relinquishFocus: () -> Unit = ::relinquishToQueue
    private var request: AudioFocusRequestCompat? = null
    private var focusGranted = false
    private var focusInterrupted = false
    private var requestDenied = false

    @MainThread
    fun update(current: PlayableTrack?, next: PlayableTrack?, audible: Boolean) {
        if (closed || superseded) return
        val ahead = next?.takeUnless { it.mediaIdKey() == current?.mediaIdKey() }
        if (this.current == current && this.next == ahead && this.audible == audible) return
        this.current = current
        this.next = ahead
        if (this.audible != audible) {
            this.audible = audible
            if (audible) requestDenied = false
        }
        if (!opened && current != null) {
            opened = true
            resumeQueue = music.holdQueueForWrapped()
            music.releaseWrappedFocus?.invoke()
            music.releaseWrappedFocus = relinquishFocus
            scope.launch {
                // A new command from a headset, a receiver, or the notification gets the transport back.
                music.state.dropWhile { it.isPlaying }.first { it.isPlaying }
                relinquishToQueue()
            }
        }
        reconcile()
        if (!audible) abandonFocus()
    }

    @MainThread
    fun onAudioBecomingNoisy() {
        update(current, next, audible = false)
        // The old queue was using the disconnected route too. Keep its position until the user presses play.
        resumeQueue = null
    }

    @MainThread
    fun close() {
        if (closed) return
        closed = true
        // A different app may have started while Wrapped was muted or in the background.
        val mayResume = !focusInterrupted && (audible || !audio.isMusicActive)
        scope.cancel()
        decks.values.toList().forEach(::discard)
        abandonFocus()
        if (music.releaseWrappedFocus === relinquishFocus) music.releaseWrappedFocus = null
        if (mayResume) resumeQueue?.invoke()
        resumeQueue = null
    }

    private fun relinquishToQueue() {
        superseded = true
        resumeQueue = null
        decks.values.toList().forEach(::discard)
        abandonFocus()
        if (music.releaseWrappedFocus === relinquishFocus) music.releaseWrappedFocus = null
    }

    private fun reconcile() {
        if (closed || superseded) return
        val selected = current?.mediaIdKey()
        val ready = selected?.let(decks::get)?.player != null
        if (audible && ready && request == null && !requestDenied) requestFocus()
        if (!ready && focusGranted && decks.values.none { it.player?.playWhenReady == true }) abandonFocus()
        val canPlay = audible && focusGranted
        val outgoing = if (canPlay) decks.values
            .filter { it.key != selected && it.gain > 0f && it.player?.playWhenReady == true }
            .maxByOrNull { it.gain }
        else null
        // During a crossfade the outgoing clip still owns the second decoder.
        val preload = next?.takeIf { outgoing == null || outgoing.key == it.mediaIdKey() }
        for (deck in decks.values.toList()) {
            when {
                deck == outgoing -> fade(deck, play = false)
                deck.key == selected && canPlay -> fade(deck, play = true)
                deck.key == selected || deck.key == preload?.mediaIdKey() -> silence(deck)
                else -> discard(deck)
            }
        }
        current?.let(::prepare)
        preload?.let(::prepare)
    }

    private fun prepare(track: PlayableTrack) {
        if (track.mediaIdKey() in decks) return
        val deck = Deck(track)
        decks[deck.key] = deck
        deck.prepare = scope.launch {
            try {
                val player = withTimeoutOrNull(25_000L) {
                    music.prepareWrappedPreview(playableTrack(track), cue).also { deck.player = it }
                } ?: run {
                    deck.releasePlayer()
                    return@launch
                }
                player.addListener(object : Player.Listener {
                    override fun onPlayerError(error: PlaybackException) {
                        if (deck.player !== player) return
                        silence(deck)
                        deck.releasePlayer()
                        reconcile()
                    }
                })
                reconcile()
            } catch (e: Exception) {
                if (e is CancellationException) currentCoroutineContext().ensureActive()
                Log.d("WrappedSoundtrack", "Preview unavailable for ${track.title}", e)
            } finally {
                if (deck.player == null && decks[deck.key] === deck) reconcile()
            }
        }
    }

    private suspend fun playableTrack(track: PlayableTrack): PlayableTrack {
        if (track.playbackUrl != null) return track
        val saved = GeneratedTrack(track.title, track.artist, url = track.videoId.orEmpty())
        val path = LocalAudioFormats.importedPathOrNull(saved.url.removePrefix("local:"))
        if (path != null) {
            return track.copy(videoId = null, playbackUrl = path, playbackMimeType = LocalAudioFormats.mimeFor(path))
        }
        val videoId = saved.youtubeVideoIdOrNull()
        if (videoId != null) return track.copy(videoId = videoId)
        return localSongs.await()[saved.key]?.toPlayableTrack() ?: track.copy(videoId = null)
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
        decks.remove(deck.key)
        deck.prepare?.cancel()
        deck.fade?.cancel()
        deck.releasePlayer()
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
