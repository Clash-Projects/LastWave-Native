package com.lastwave.app.widget.wave

import android.app.AlertDialog
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.lastwave.app.R
import com.lastwave.app.data.playlist.LIKED_SONGS_MODE
import com.lastwave.app.data.playlist.PlaylistRepository
import com.lastwave.app.data.playlist.SavedPlaylist
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Picks the playlist behind a Library widget's shortcut, when it is placed or from the launcher's widget settings. */
@AndroidEntryPoint
class WaveLibraryShortcutActivity : ComponentActivity() {
    @Inject lateinit var playlistRepository: PlaylistRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        // Launchers drop a widget whose setup is cancelled, but this one already works with Liked songs.
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        lifecycleScope.launch {
            val playlists = withContext(Dispatchers.IO) {
                try {
                    playlistRepository.getAll()
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Exception) {
                    Log.w("WaveLibraryShortcut", "Playlists unavailable", error)
                    emptyList()
                }
            }
            val options = WaveWidgetState.defaultShortcuts() + playlists
                .filter { playlist ->
                    playlist.mode != LIKED_SONGS_MODE && playlist.title.isNotBlank() &&
                        (playlist.tracks.isNotEmpty() || (playlist.remoteTrackCount ?: 0) > 0)
                }
                .sortedWith(
                    compareByDescending<SavedPlaylist> { it.isPinned }.thenByDescending { it.createdAtMillis },
                )
                .map { WavePlaylistShortcut(WaveWidgetActions.PLAYLIST_USER_PREFIX + it.id, it.title.trim()) }
            val context = applicationContext
            val current = WaveWidgetState.shortcut(context, widgetId).id
            AlertDialog.Builder(this@WaveLibraryShortcutActivity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(R.string.wave_widget_playlist_shortcut)
                .setSingleChoiceItems(
                    options.map { it.label(context) }.toTypedArray(),
                    options.indexOfFirst { it.id == current },
                ) { dialog, index ->
                    WaveWidgetState.saveShortcut(context, widgetId, options[index])
                    WaveWidgetUpdater.requestRefresh(context, intArrayOf(widgetId))
                    dialog.dismiss()
                }
                .setOnDismissListener { finish() }
                .show()
        }
    }
}
