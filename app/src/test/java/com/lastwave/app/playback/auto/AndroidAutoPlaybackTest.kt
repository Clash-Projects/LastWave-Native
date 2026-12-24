package com.lastwave.app.playback.auto

import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.media.utils.MediaConstants
import androidx.media3.common.Player
import android.net.Uri
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.playback.ACTION_LYRICS
import com.lastwave.app.playback.MediaType
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.playback.NotificationRepeatAction
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.automix.api.BlendPhase
import com.lastwave.app.playback.automix.api.DeckBlendTelemetry
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.net.SocketTimeoutException

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class AndroidAutoPlaybackTest {
    private val track = PlayableTrack(title = "Song", artist = "Artist", videoId = "abcdefghijk")
    private val loaded = MusicPlayerState(current = track, queue = listOf(track), currentIndex = 0)

    @Test
    fun stateMappingDistinguishesIdlePausedBufferingPlayingAndError() {
        assertThat(AndroidAutoPlayback.stateOf(MusicPlayerState())).isEqualTo(PlaybackStateCompat.STATE_NONE)
        assertThat(AndroidAutoPlayback.stateOf(loaded)).isEqualTo(PlaybackStateCompat.STATE_PAUSED)
        assertThat(AndroidAutoPlayback.stateOf(loaded.copy(isPlaying = true)))
            .isEqualTo(PlaybackStateCompat.STATE_PLAYING)
        assertThat(AndroidAutoPlayback.stateOf(loaded.copy(isPlaying = true, isBuffering = true)))
            .isEqualTo(PlaybackStateCompat.STATE_BUFFERING)
        assertThat(AndroidAutoPlayback.stateOf(loaded.copy(error = "No internet", isBuffering = true)))
            .isEqualTo(PlaybackStateCompat.STATE_ERROR)
    }

    @Test
    fun errorsHaveCodesAndDriverSafeRecoveryMessages() {
        assertThat(AndroidAutoPlayback.error(null)).isNull()
        assertThat(AndroidAutoPlayback.error(" ")).isNull()
        val auth = AndroidAutoPlayback.error("Sign in to access your music")!!
        assertThat(auth.code).isEqualTo(PlaybackStateCompat.ERROR_CODE_AUTHENTICATION_EXPIRED)
        assertThat(auth.message).isEqualTo("Sign in on your phone")
        assertThat(AndroidAutoPlayback.error("Permission denied")!!.message)
            .isEqualTo("Allow audio access in LastWave on your phone")
        assertThat(AndroidAutoPlayback.error("No internet connection. Tap play to retry.")!!.message)
            .contains("Downloads")
        assertThat(AndroidAutoPlayback.error("Internal stack trace: token=secret")!!.message)
            .isEqualTo("Open LastWave on your phone and try again")
    }

    @Test
    fun wrappedFailuresRetainNetworkAndPermissionRecovery() {
        assertThat(AndroidAutoPlayback.failure(IOException("wrapper", SecurityException("private path"))).message)
            .contains("Allow audio access")
        assertThat(AndroidAutoPlayback.failure(IOException("wrapper", SocketTimeoutException())).message)
            .startsWith("No internet")
    }

    @Test
    fun erroredStateRetainsRetryTransportActionsAndQueueIdentity() {
        val mapped = AndroidAutoPlayback.playbackState(loaded.copy(error = "Track unavailable", positionMs = 123), false)
        assertThat(mapped.state).isEqualTo(PlaybackStateCompat.STATE_ERROR)
        assertThat(mapped.errorCode).isEqualTo(PlaybackStateCompat.ERROR_CODE_APP_ERROR)
        assertThat(mapped.errorMessage.toString()).contains("Choose another item")
        assertThat(mapped.actions and PlaybackStateCompat.ACTION_PLAY).isNotEqualTo(0L)
        assertThat(mapped.activeQueueItemId).isEqualTo(0L)
        assertThat(mapped.position).isEqualTo(123L)
        assertThat(mapped.playbackSpeed).isEqualTo(0f)
    }

    @Test
    fun playbackExposesPositionSpeedAndAllTransportControls() {
        val mapped = AndroidAutoPlayback.playbackState(
            loaded.copy(isPlaying = true, positionMs = 4_000, bufferedPositionMs = 8_000, speed = 1.25f), false,
        )
        listOf(
            PlaybackStateCompat.ACTION_PLAY, PlaybackStateCompat.ACTION_PAUSE,
            PlaybackStateCompat.ACTION_SKIP_TO_NEXT, PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS,
            PlaybackStateCompat.ACTION_SKIP_TO_QUEUE_ITEM, PlaybackStateCompat.ACTION_SEEK_TO,
            PlaybackStateCompat.ACTION_SET_SHUFFLE_MODE, PlaybackStateCompat.ACTION_SET_REPEAT_MODE,
            PlaybackStateCompat.ACTION_PLAY_FROM_MEDIA_ID, PlaybackStateCompat.ACTION_PLAY_FROM_SEARCH,
            PlaybackStateCompat.ACTION_SET_RATING,
        ).forEach { assertThat(mapped.actions and it).isEqualTo(it) }
        assertThat(mapped.position).isEqualTo(4_000L)
        assertThat(mapped.bufferedPosition).isEqualTo(8_000L)
        assertThat(mapped.playbackSpeed).isEqualTo(1.25f)
        assertThat(AndroidAutoPlayback.playbackState(MusicPlayerState(), false).activeQueueItemId)
            .isEqualTo(MediaSessionCompat.QueueItem.UNKNOWN_ID)
    }

    @Test
    fun customActionsReflectPhoneState() {
        val mapped = AndroidAutoPlayback.playbackState(
            loaded.copy(shuffleEnabled = true, repeatMode = Player.REPEAT_MODE_ONE), true,
        )
        assertThat(mapped.customActions.map { it.action }).containsExactly(
            NotificationRepeatAction.ACTION_LIKE,
            NotificationRepeatAction.ACTION_TOGGLE_REPEAT,
            AndroidAutoPlayback.ACTION_SHUFFLE,
            ACTION_LYRICS,
            AndroidAutoPlayback.ACTION_SPATIALISATION,
        ).inOrder()
        assertThat(mapped.customActions.map { it.name.toString() })
            .containsExactly("Unlike song", "Repeat one", "Shuffle on", "Lyrics off", "Spatialisation off").inOrder()
        assertThat(mapped.customActions.all { it.icon != 0 }).isTrue()
        assertThat(AndroidAutoPlayback.playbackState(MusicPlayerState(), false).customActions).isEmpty()
    }

    @Test
    fun episodesGetSkipAndSpeedInsteadOfMusicButtons() {
        val episode = track.copy(mediaType = MediaType.PODCAST_EPISODE)
        val mapped = AndroidAutoPlayback.playbackState(loaded.copy(current = episode, queue = listOf(episode)), false)
        assertThat(mapped.customActions.map { it.action }).containsExactly(
            AndroidAutoPlayback.ACTION_REWIND, AndroidAutoPlayback.ACTION_FORWARD, AndroidAutoPlayback.ACTION_SPEED,
        ).inOrder()
    }

    @Test
    fun subtitleAndPlayingRowReachTheCar() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val metadata = AndroidAutoPlayback.metadata(context, loaded, null, false, "Artist · 24/96kHz", "auto:track:x")
        assertThat(metadata.getString(android.support.v4.media.MediaMetadataCompat.METADATA_KEY_DISPLAY_TITLE)).isEqualTo("Song")
        assertThat(metadata.getString(android.support.v4.media.MediaMetadataCompat.METADATA_KEY_DISPLAY_SUBTITLE))
            .isEqualTo("Artist · 24/96kHz")
        assertThat(metadata.getString(MediaConstants.METADATA_KEY_CONTENT_ID)).isEqualTo("auto:track:x")
        val state = AndroidAutoPlayback.playbackState(loaded, false, itemId = "auto:track:x")
        assertThat(state.extras!!.getString(MediaConstants.PLAYBACK_STATE_EXTRAS_KEY_MEDIA_ID)).isEqualTo("auto:track:x")
    }

    @Test
    fun automixExposesStateWithoutLyricsVisualsOrConfigurationActions() {
        val mapped = AndroidAutoPlayback.playbackState(
            loaded.copy(isCrossfading = true, deckBlendTelemetry = DeckBlendTelemetry(phase = BlendPhase.BLENDING)), false,
        )
        assertThat(mapped.extras!!.getString(AndroidAutoPlayback.AUTOMIX_PHASE)).isEqualTo("BLENDING")
        assertThat(mapped.extras!!.getBoolean(AndroidAutoPlayback.CROSSFADE_ACTIVE)).isTrue()
        assertThat(mapped.extras!!.keySet()).containsExactly(
            AndroidAutoPlayback.AUTOMIX_PHASE, AndroidAutoPlayback.CROSSFADE_ACTIVE,
        )
    }

    @Test
    fun boundedQueueWindowAlwaysContainsCurrentItemIncludingAfterOneHundredSkips() {
        assertThat(AndroidAutoPlayback.queueWindow(0, -1)).isEmpty()
        assertThat(AndroidAutoPlayback.queueWindow(2, 1).toList()).containsExactly(0, 1).inOrder()
        listOf(-1, 0, 50, 99, 100, 150, 500, 999, 1_000).forEach { current ->
            val window = AndroidAutoPlayback.queueWindow(1_000, current)
            assertThat(window.count()).isAtMost(100)
            assertThat(window.contains(current.coerceIn(0, 999))).isTrue()
            assertThat(window.first).isAtLeast(0)
            assertThat(window.last).isLessThan(1_000)
        }
    }

    @Test
    fun artworkIsOpaqueReadOnlySquareContentAndNeverExceeds512Pixels() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val uri = AndroidAutoArtworkProvider.uriFor(context, "https://example.invalid/artwork.jpg")!!
        assertThat(uri.scheme).isEqualTo("content")
        assertThat(uri.authority).isEqualTo("${context.packageName}.auto.artwork")
        assertThat(uri.lastPathSegment).hasLength(64)
        assertThat(AndroidAutoArtworkProvider.artworkSide(2048, 1024)).isEqualTo(512)
        assertThat(AndroidAutoArtworkProvider.artworkSide(200, 300)).isEqualTo(300)
        assertThat(AndroidAutoArtworkProvider.artworkSide(0, 0)).isEqualTo(512)
        assertThat(AndroidAutoArtworkProvider.uriFor(context, "file:///data/private/secret.jpg")).isNotNull()
        assertThat(AndroidAutoArtworkProvider.uriFor(context, "javascript:alert(1)")).isNull()
        assertThat(AndroidAutoArtworkProvider.uriFor(context, null)).isNull()
    }

    @Test
    fun carMetadataUsesUriArtworkAndCompleteTrackFieldsWithoutBitmap() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val mapped = AndroidAutoPlayback.metadata(
            context,
            loaded.copy(durationMs = 42_000),
            "https://example.invalid/cover.jpg",
            isLiked = true,
        )
        assertThat(mapped.getString(android.support.v4.media.MediaMetadataCompat.METADATA_KEY_TITLE)).isEqualTo("Song")
        assertThat(mapped.getString(android.support.v4.media.MediaMetadataCompat.METADATA_KEY_ARTIST)).isEqualTo("Artist")
        assertThat(mapped.getString(android.support.v4.media.MediaMetadataCompat.METADATA_KEY_ALBUM)).isEmpty()
        assertThat(mapped.getLong(android.support.v4.media.MediaMetadataCompat.METADATA_KEY_DURATION)).isEqualTo(42_000L)
        assertThat(mapped.getRating(android.support.v4.media.MediaMetadataCompat.METADATA_KEY_RATING).hasHeart()).isTrue()
        assertThat(mapped.getRating(android.support.v4.media.MediaMetadataCompat.METADATA_KEY_USER_RATING).hasHeart()).isTrue()
        assertThat(Uri.parse(mapped.getString(android.support.v4.media.MediaMetadataCompat.METADATA_KEY_ALBUM_ART_URI)).scheme)
            .isEqualTo("content")
        assertThat(mapped.containsKey(android.support.v4.media.MediaMetadataCompat.METADATA_KEY_ALBUM_ART)).isFalse()
    }
}
