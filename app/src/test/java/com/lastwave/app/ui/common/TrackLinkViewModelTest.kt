package com.lastwave.app.ui.common

import android.app.Application
import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.music.YouTubeMusicTrack
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkAll
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class TrackLinkViewModelTest {
    private val innerTube = mockk<InnerTubeMusicApi>()
    private val context = mockk<Context>()
    private val startedActivity = slot<Intent>()
    private val viewModel = TrackLinkViewModel(innerTube, context)

    @Before
    fun setUp() {
        every { context.getSystemService(Context.CLIPBOARD_SERVICE) } returns
            RuntimeEnvironment.getApplication().getSystemService(Context.CLIPBOARD_SERVICE)
        every { context.getString(any()) } returns "Share"
        every { context.startActivity(capture(startedActivity)) } just Runs
        mockkStatic(Toast::class)
        every { Toast.makeText(context, any<String>(), any()) } returns mockk(relaxed = true)
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun directVideoIdCopiesMusicLinkWithoutLookup() {
        viewModel.copyYouTubeLink("Song", "Artist", "12345678901", null)

        assertThat(clipboardText()).isEqualTo("https://music.youtube.com/watch?v=12345678901")
        coVerify(exactly = 0) { innerTube.findBestMatchOrNull(any(), any(), any(), any()) }
    }

    @Test
    fun existingYouTubeUrlSharesMusicLink() {
        viewModel.shareYouTubeLink(
            title = "Song",
            artist = "Artist",
            existingVideoId = null,
            url = "https://www.youtube.com/watch?v=12345678901",
        )

        val chooser = startedActivity.captured
        assertThat(chooser.action).isEqualTo(Intent.ACTION_CHOOSER)
        val shareIntent = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertThat(shareIntent.action).isEqualTo(Intent.ACTION_SEND)
        assertThat(shareIntent.type).isEqualTo("text/plain")
        assertThat(shareIntent.getStringExtra(Intent.EXTRA_SUBJECT)).isEqualTo("Song")
        assertThat(shareIntent.getStringExtra(Intent.EXTRA_TEXT)).isEqualTo(
            "Song\nArtist\nhttps://music.youtube.com/watch?v=12345678901",
        )
        coVerify(exactly = 0) { innerTube.findBestMatchOrNull(any(), any(), any(), any()) }
    }

    @Test
    fun invalidIdsAndUntrustedHostsFallBackToMusicSearch() {
        coEvery { innerTube.findBestMatchOrNull("Song", "Artist", false, any()) } returns null

        viewModel.copyYouTubeLink("Song", "Artist", "local-file", "content://media/audio/15")

        assertThat(clipboardText()).isEqualTo("https://music.youtube.com/search?q=Song+Artist")

        viewModel.copyYouTubeLink(
            "Song",
            "Artist",
            null,
            "https://youtube.com.evil.example/watch?v=12345678901",
        )
        assertThat(clipboardText()).isEqualTo("https://music.youtube.com/search?q=Song+Artist")

        viewModel.copyYouTubeLink("Song", "Artist", null, "https://youtu.be/not-valid!")
        assertThat(clipboardText()).isEqualTo("https://music.youtube.com/search?q=Song+Artist")
    }

    @Test
    fun matchedTrackUsesItsMusicLink() {
        coEvery { innerTube.findBestMatchOrNull("Song", "Artist", false, any()) } returns
            YouTubeMusicTrack("abcdefghijk", "Song", "Artist")

        viewModel.copyYouTubeLink("Song", "Artist", null, null)

        assertThat(clipboardText()).isEqualTo("https://music.youtube.com/watch?v=abcdefghijk")
    }

    @Test
    fun matchedInvalidIdFallsBackToMusicSearch() {
        coEvery { innerTube.findBestMatchOrNull("Song", "Artist", false, any()) } returns
            YouTubeMusicTrack("local-file", "Song", "Artist")

        viewModel.copyYouTubeLink("Song", "Artist", null, null)

        assertThat(clipboardText()).isEqualTo("https://music.youtube.com/search?q=Song+Artist")
    }

    @Test
    fun missingMatchFallsBackToMusicSearch() {
        coEvery { innerTube.findBestMatchOrNull("Song & more", "Artist", false, any()) } returns null

        viewModel.copyYouTubeLink("Song & more", "Artist", null, null)

        assertThat(clipboardText()).isEqualTo(
            "https://music.youtube.com/search?q=Song+%26+more+Artist",
        )
    }

    @Test
    fun failedLookupFallsBackToMusicSearch() {
        coEvery { innerTube.findBestMatchOrNull("Song", "Artist", false, any()) } throws
            IllegalStateException("Offline")

        viewModel.copyYouTubeLink("Song", "Artist", null, null)

        assertThat(clipboardText()).isEqualTo(
            "https://music.youtube.com/search?q=Song+Artist",
        )
    }

    private fun clipboardText(): String {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        return clipboard.primaryClip!!.getItemAt(0).text.toString()
    }
}
