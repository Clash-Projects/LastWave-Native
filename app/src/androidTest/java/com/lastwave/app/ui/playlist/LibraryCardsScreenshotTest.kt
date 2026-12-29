package com.lastwave.app.ui.playlist

import androidx.activity.compose.setContent
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.lastwave.app.MainShellActivity
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.playlist.LIKED_SONGS_MODE
import com.lastwave.app.data.playlist.LOCAL_SONGS_MODE
import com.lastwave.app.data.playlist.SavedLibraryCollections
import com.lastwave.app.data.playlist.SavedPlaylist
import com.lastwave.app.ui.common.GroupPosition
import com.lastwave.app.ui.theme.LocalIosTheme
import com.lastwave.app.ui.theme.LocalIsDarkTheme
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Focused screenshot test for Library cards (checks truncation fix + new Albums/Artists cards). */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 33)
class LibraryCardsScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<MainShellActivity>()

    @Test fun captureMaterialDark() = capture(ios = false, name = "library_cards_material_360dp.png")
    @Test fun captureIosDark() = capture(ios = true, name = "library_cards_ios_360dp.png")

    private fun capture(ios: Boolean, name: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val output = context.getExternalFilesDir("library-screenshots")!!.apply { mkdirs() }
        val localPlaylist = SavedPlaylist(
            id = 1L,
            title = "Local songs",
            subtitle = "",
            mode = LOCAL_SONGS_MODE,
            tracks = List(42) { GeneratedTrack("Track $it", "Artist", url = "/Music/$it.mp3") },
            createdAtMillis = 1700000000000L,
        )
        val likedPlaylist = SavedPlaylist(
            id = 2L,
            title = "Liked Songs",
            subtitle = "",
            mode = LIKED_SONGS_MODE,
            tracks = List(128) { GeneratedTrack("Song $it", "Artist", url = "https://music.youtube.com/watch?v=id$it") },
            createdAtMillis = 1700000000000L,
            isPinned = true,
        )
        val sampleAlbum = SavedLibraryCollections.SavedLibraryAlbum(
            id = "MPREb_sample",
            title = "Random Access Memories",
            artist = "Daft Punk",
            browseId = "MPREb_sample",
            year = "2013",
            fromYouTube = true,
        )
        val sampleArtist = SavedLibraryCollections.SavedLibraryArtist(
            id = "UC_sample",
            name = "The Chainsmokers",
            browseId = "UC_sample",
            fromYouTube = true,
        )

        compose.runOnUiThread {
            compose.activity.setContent {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    CompositionLocalProvider(LocalIosTheme provides ios, LocalIsDarkTheme provides true) {
                        Column(
                            modifier = Modifier
                                .width(360.dp)
                                .background(MaterialTheme.colorScheme.background)
                                .padding(horizontal = 16.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                LocalSongsHeroCard(
                                    playlist = localPlaylist,
                                    isPlaying = false,
                                    playbackSource = "",
                                    shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp, topEnd = 6.dp, bottomEnd = 6.dp),
                                    onClick = {},
                                    modifier = Modifier.weight(1f),
                                )
                                DownloadsHeroCard(
                                    downloadedCount = 18,
                                    shape = RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp, topEnd = 24.dp, bottomEnd = 24.dp),
                                    onClick = {},
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Text("Playlists", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            PlaylistCard(
                                playlist = likedPlaylist,
                                isNewest = false,
                                position = GroupPosition.SINGLE,
                                currentTrack = null,
                                isPlaying = false,
                                playbackSource = "",
                                onClick = {},
                                onExport = {},
                                onRename = {},
                                onEditCover = {},
                                onTogglePin = {},
                                onDownload = {},
                                onDelete = {},
                                onMakeLocal = {},
                                onPlay = {},
                            )
                            Text("Albums", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            SavedAlbumCard(
                                album = sampleAlbum,
                                position = GroupPosition.SINGLE,
                                onClick = {},
                                onRemove = {},
                            )
                            Text("Artists", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            SavedArtistCard(
                                artist = sampleArtist,
                                position = GroupPosition.SINGLE,
                                onClick = {},
                                onUnfollow = {},
                            )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(output, name).outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
