package com.lastwave.wear.tile

import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders
import androidx.wear.protolayout.DimensionBuilders
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.lastwave.core.sync.PlaybackCommand
import com.lastwave.wear.R
import com.lastwave.wear.WearApp
import com.lastwave.wear.data.OutputMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

private const val RES_PLAY = "ic_play"
private const val RES_PAUSE = "ic_pause"
private const val RES_PREV = "ic_prev"
private const val RES_NEXT = "ic_next"
private const val RES_VERSION = "2"

private const val ID_OPEN_APP = "tile_open_app"
private const val ID_PREV = "tile_prev"
private const val ID_PLAY_PAUSE = "tile_play_pause"
private const val ID_NEXT = "tile_next"

class NowPlayingTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> {
        val app = WearApp.instance
        val repo = app.repository
        var state = repo.getLatestSnapshot()
        val clickedId = requestParams.currentState.lastClickableId

        val action = when (clickedId) {
            ID_PREV -> PlaybackCommand.Action.SKIP_PREVIOUS
            ID_PLAY_PAUSE -> PlaybackCommand.Action.TOGGLE_PLAY_PAUSE
            ID_NEXT -> PlaybackCommand.Action.SKIP_NEXT
            else -> null
        }

        if (action != null) {
            if (action == PlaybackCommand.Action.TOGGLE_PLAY_PAUSE) {
                state = state.copy(isPlaying = !state.isPlaying)
                repo.updatePersistedSnapshot(state)
            }
            if (repo.outputMode.value == OutputMode.WATCH) {
                when (action) {
                    PlaybackCommand.Action.TOGGLE_PLAY_PAUSE -> app.watchPlayback.togglePlayPause()
                    PlaybackCommand.Action.SKIP_NEXT -> app.watchPlayback.skipNext()
                    PlaybackCommand.Action.SKIP_PREVIOUS -> app.watchPlayback.skipPrevious()
                    else -> Unit
                }
            } else {
                scope.launch {
                    app.syncClient.sendCommand(PlaybackCommand(action = action))
                }
            }
        }

        val title = state.title.ifBlank { "LastWave" }
        val artist = state.artist.ifBlank { "Tap to open player" }

        val openAppAction = ActionBuilders.LaunchAction.Builder()
            .setAndroidActivity(
                ActionBuilders.AndroidActivity.Builder()
                    .setPackageName(packageName)
                    .setClassName("com.lastwave.wear.ui.MainActivity")
                    .build()
            )
            .build()

        val root = LayoutElementBuilders.Box.Builder()
            .setWidth(DimensionBuilders.expand())
            .setHeight(DimensionBuilders.expand())
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .addContent(
                LayoutElementBuilders.Column.Builder()
                    .setWidth(DimensionBuilders.wrap())
                    .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
                    .addContent(
                        LayoutElementBuilders.Column.Builder()
                            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
                            .setModifiers(
                                ModifiersBuilders.Modifiers.Builder()
                                    .setClickable(
                                        ModifiersBuilders.Clickable.Builder()
                                            .setId(ID_OPEN_APP)
                                            .setOnClick(openAppAction)
                                            .build()
                                    )
                                    .setPadding(
                                        ModifiersBuilders.Padding.Builder()
                                            .setStart(DimensionBuilders.dp(18f))
                                            .setEnd(DimensionBuilders.dp(18f))
                                            .build()
                                    )
                                    .build()
                            )
                            .addContent(
                                LayoutElementBuilders.Text.Builder()
                                    .setText(title)
                                    .setMaxLines(1)
                                    .setFontStyle(
                                        LayoutElementBuilders.FontStyle.Builder()
                                            .setSize(DimensionBuilders.sp(15f))
                                            .setWeight(LayoutElementBuilders.FONT_WEIGHT_BOLD)
                                            .setColor(ColorBuilders.argb(0xFFF3F4F6.toInt()))
                                            .build()
                                    )
                                    .build()
                            )
                            .addContent(
                                LayoutElementBuilders.Spacer.Builder()
                                    .setHeight(DimensionBuilders.dp(3f))
                                    .build()
                            )
                            .addContent(
                                LayoutElementBuilders.Text.Builder()
                                    .setText(artist)
                                    .setMaxLines(1)
                                    .setFontStyle(
                                        LayoutElementBuilders.FontStyle.Builder()
                                            .setSize(DimensionBuilders.sp(12f))
                                            .setColor(ColorBuilders.argb(0xFFA6ACB6.toInt()))
                                            .build()
                                    )
                                    .build()
                            )
                            .build()
                    )
                    .addContent(
                        LayoutElementBuilders.Spacer.Builder()
                            .setHeight(DimensionBuilders.dp(14f))
                            .build()
                    )
                    .addContent(
                        LayoutElementBuilders.Row.Builder()
                            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
                            .addContent(transportButton(ID_PREV, RES_PREV, 44f, 22f, 0xFF22252B.toInt()))
                            .addContent(LayoutElementBuilders.Spacer.Builder().setWidth(DimensionBuilders.dp(10f)).build())
                            .addContent(
                                transportButton(
                                    ID_PLAY_PAUSE,
                                    if (state.isPlaying) RES_PAUSE else RES_PLAY,
                                    52f,
                                    26f,
                                    0xFFFF6B6B.toInt(),
                                )
                            )
                            .addContent(LayoutElementBuilders.Spacer.Builder().setWidth(DimensionBuilders.dp(10f)).build())
                            .addContent(transportButton(ID_NEXT, RES_NEXT, 44f, 22f, 0xFF22252B.toInt()))
                            .build()
                    )
                    .build()
            )
            .build()

        val timeline = TimelineBuilders.Timeline.Builder()
            .addTimelineEntry(
                TimelineBuilders.TimelineEntry.Builder()
                    .setLayout(LayoutElementBuilders.Layout.Builder().setRoot(root).build())
                    .build()
            )
            .build()

        return Futures.immediateFuture(
            TileBuilders.Tile.Builder()
                .setResourcesVersion(RES_VERSION)
                .setTileTimeline(timeline)
                .build()
        )
    }

    private fun transportButton(
        id: String,
        resId: String,
        sizeDp: Float,
        iconDp: Float,
        bgColor: Int,
    ): LayoutElementBuilders.LayoutElement {
        return LayoutElementBuilders.Box.Builder()
            .setWidth(DimensionBuilders.dp(sizeDp))
            .setHeight(DimensionBuilders.dp(sizeDp))
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setBackground(
                        ModifiersBuilders.Background.Builder()
                            .setColor(ColorBuilders.argb(bgColor))
                            .setCorner(
                                ModifiersBuilders.Corner.Builder()
                                    .setRadius(DimensionBuilders.dp(sizeDp / 2f))
                                    .build()
                            )
                            .build()
                    )
                    .setClickable(
                        ModifiersBuilders.Clickable.Builder()
                            .setId(id)
                            .setOnClick(ActionBuilders.LoadAction.Builder().build())
                            .build()
                    )
                    .build()
            )
            .addContent(
                LayoutElementBuilders.Image.Builder()
                    .setResourceId(resId)
                    .setWidth(DimensionBuilders.dp(iconDp))
                    .setHeight(DimensionBuilders.dp(iconDp))
                    .build()
            )
            .build()
    }

    override fun onTileResourcesRequest(requestParams: RequestBuilders.ResourcesRequest): ListenableFuture<ResourceBuilders.Resources> {
        val resources = ResourceBuilders.Resources.Builder()
            .setVersion(RES_VERSION)
            .addIdToImageMapping(RES_PLAY, androidDrawableResource(R.drawable.ic_play))
            .addIdToImageMapping(RES_PAUSE, androidDrawableResource(R.drawable.ic_pause))
            .addIdToImageMapping(RES_PREV, androidDrawableResource(R.drawable.ic_skip_previous))
            .addIdToImageMapping(RES_NEXT, androidDrawableResource(R.drawable.ic_skip_next))
            .build()
        return Futures.immediateFuture(resources)
    }

    private fun androidDrawableResource(resId: Int): ResourceBuilders.ImageResource {
        return ResourceBuilders.ImageResource.Builder()
            .setAndroidResourceByResId(
                ResourceBuilders.AndroidImageResourceByResId.Builder()
                    .setResourceId(resId)
                    .build()
            )
            .build()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
