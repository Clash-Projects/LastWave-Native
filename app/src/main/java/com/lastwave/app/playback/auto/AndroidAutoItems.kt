package com.lastwave.app.playback.auto

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.support.v4.media.MediaBrowserCompat.MediaItem
import android.support.v4.media.MediaDescriptionCompat
import androidx.annotation.DrawableRes
import androidx.media.utils.MediaConstants
import com.lastwave.app.R
import com.lastwave.app.playback.MediaType
import com.lastwave.app.playback.PlayableTrack

/** Builds the rows and tiles a car draws. The car owns the layout; these only carry its hints. */
internal class AndroidAutoItems(private val context: Context) {
    enum class Style(val value: Int) {
        LIST(MediaConstants.DESCRIPTION_EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM),
        GRID(MediaConstants.DESCRIPTION_EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM),
        /** A small icon with room around it, for rows that have no cover. */
        ICON_LIST(MediaConstants.DESCRIPTION_EXTRAS_VALUE_CONTENT_STYLE_CATEGORY_LIST_ITEM),
        ICON_GRID(MediaConstants.DESCRIPTION_EXTRAS_VALUE_CONTENT_STYLE_CATEGORY_GRID_ITEM),
    }

    fun folder(
        id: String,
        title: String,
        subtitle: String = "",
        artwork: String? = null,
        @DrawableRes icon: Int = R.drawable.ic_auto_playlist,
        group: String? = null,
        style: Style? = null,
        folders: Style = Style.GRID,
        songs: Style = Style.LIST,
    ): MediaItem {
        val cover = AndroidAutoArtworkProvider.uriFor(context, artwork)
        return MediaItem(
            MediaDescriptionCompat.Builder()
                .setMediaId(id)
                .setTitle(title.take(MAX_TEXT))
                .setSubtitle(subtitle.take(MAX_TEXT))
                .setIconUri(cover ?: iconUri(icon))
                .setExtras(
                    extras(group, if (cover == null && style == Style.GRID) Style.ICON_GRID else style).apply {
                        putInt(MediaConstants.DESCRIPTION_EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, folders.value)
                        putInt(MediaConstants.DESCRIPTION_EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, songs.value)
                    },
                )
                .build(),
            MediaItem.FLAG_BROWSABLE,
        )
    }

    /** "Play all" and "Shuffle": rows that start something instead of opening it. */
    fun action(id: String, title: String, @DrawableRes icon: Int) = MediaItem(
        MediaDescriptionCompat.Builder()
            .setMediaId(id)
            .setTitle(title)
            .setIconUri(iconUri(icon))
            .setExtras(extras(null, Style.ICON_LIST))
            .build(),
        MediaItem.FLAG_PLAYABLE,
    )

    fun track(
        id: String,
        track: PlayableTrack,
        group: String? = null,
        style: Style? = null,
        downloaded: Boolean = false,
        /** Share heard of an episode that was started and not finished, else null. */
        heard: Double? = null,
    ) = MediaItem(
        MediaDescriptionCompat.Builder()
            .setMediaId(id)
            .setTitle(track.title.take(MAX_TEXT))
            .setSubtitle(track.artist.take(MAX_TEXT))
            .setDescription(track.album?.take(MAX_TEXT))
            .setIconUri(
                AndroidAutoArtworkProvider.uriFor(
                    context,
                    track.artworkUrl ?: track.videoId?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" },
                ) ?: iconUri(R.drawable.ic_auto_song),
            )
            .setExtras(
                extras(group, style).apply {
                    if (downloaded) {
                        putLong(MediaDescriptionCompat.EXTRA_DOWNLOAD_STATUS, MediaDescriptionCompat.STATUS_DOWNLOADED)
                    }
                    if (track.mediaType == MediaType.PODCAST_EPISODE) {
                        heard?.takeIf { it > 0.0 }?.let {
                            putInt(
                                MediaConstants.DESCRIPTION_EXTRAS_KEY_COMPLETION_STATUS,
                                MediaConstants.DESCRIPTION_EXTRAS_VALUE_COMPLETION_STATUS_PARTIALLY_PLAYED,
                            )
                            putDouble(MediaConstants.DESCRIPTION_EXTRAS_KEY_COMPLETION_PERCENTAGE, it)
                        }
                    } else {
                        putStringArrayList(
                            MediaConstants.DESCRIPTION_EXTRAS_KEY_CUSTOM_BROWSER_ACTION_ID_LIST,
                            ArrayList(RowAction.entries.map { it.id }),
                        )
                    }
                },
            )
            .build(),
        MediaItem.FLAG_PLAYABLE,
    )

    /** The row buttons ("Play next"...), declared once for the whole tree. */
    fun rowActions(limit: Int): ArrayList<Bundle> = RowAction.entries.take(limit).mapTo(ArrayList()) { action ->
        Bundle().apply {
            putString(MediaConstants.EXTRAS_KEY_CUSTOM_BROWSER_ACTION_ID, action.id)
            putString(MediaConstants.EXTRAS_KEY_CUSTOM_BROWSER_ACTION_LABEL, action.label)
            putString(MediaConstants.EXTRAS_KEY_CUSTOM_BROWSER_ACTION_ICON_URI, iconUri(action.icon).toString())
        }
    }

    private fun extras(group: String?, style: Style?) = Bundle().apply {
        group?.let { putString(MediaConstants.DESCRIPTION_EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, it) }
        style?.let { putInt(MediaConstants.DESCRIPTION_EXTRAS_KEY_CONTENT_STYLE_SINGLE_ITEM, it.value) }
    }

    private fun iconUri(@DrawableRes icon: Int): Uri = iconUri(context, icon)

    enum class RowAction(val id: String, val label: String, @DrawableRes val icon: Int) {
        PLAY_NEXT("com.lastwave.app.auto.PLAY_NEXT", "Play next", R.drawable.ic_auto_play_next),
        QUEUE("com.lastwave.app.auto.QUEUE", "Add to queue", R.drawable.ic_auto_queue_add),
        MIX("com.lastwave.app.auto.MIX", "Start mix", R.drawable.ic_auto_mix),
    }

    companion object {
        private const val MAX_TEXT = 120

        /** By name: a car's media screen crashes on an address that ends in the icon's number. */
        fun iconUri(context: Context, @DrawableRes icon: Int): Uri =
            Uri.parse("android.resource://${context.packageName}/drawable/${context.resources.getResourceEntryName(icon)}")
    }
}
