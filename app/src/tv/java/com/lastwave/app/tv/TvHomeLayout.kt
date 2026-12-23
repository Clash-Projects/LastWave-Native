@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lastwave.app.data.music.HomeChip
import kotlinx.coroutines.delay

internal data class TvHomeRow(
    val title: String,
    val cards: List<TvBrowseCard>,
    val id: String,
    val style: TvRowStyle = TvRowStyle.COVERS,
)

/** The banner and the page's colours follow the focused card; the shelves scroll underneath. */
@Composable
internal fun TvHomeLayout(
    rows: List<TvHomeRow>,
    chips: List<HomeChip>,
    selectedChip: HomeChip?,
    status: String?,
    error: String?,
    onChip: (HomeChip?) -> Unit,
    onRadio: () -> Unit,
    onRefresh: () -> Unit,
    onMore: (() -> Unit)?,
    loading: Boolean = false,
) {
    var pointed by remember { mutableStateOf<Pair<String, TvBrowseCard>?>(null) }
    var shown by remember { mutableStateOf<Pair<String, TvBrowseCard>?>(null) }
    LaunchedEffect(pointed) {
        // Holding an arrow key flies past many cards; only the one it stops on changes the banner.
        delay(180)
        shown = pointed
    }
    val banner = shown ?: rows.firstOrNull { it.style != TvRowStyle.TILES }?.let { it.title to it.cards.first() }
    TvBackdrop(banner?.second?.artwork, strength = 0.55f)
    Column(Modifier.fillMaxSize().tvPage()) {
        TvHomeBanner(banner)
        LazyColumn(
            Modifier.weight(1f).focusRestorer(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(bottom = 40.dp),
        ) {
            item(key = "chips") {
                LazyRow(Modifier.focusRestorer(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically, contentPadding = PaddingValues(4.dp)) {
                    item(key = "all") { TvButton("For you", { onChip(null) }, selected = selectedChip == null) }
                    itemsIndexed(chips, key = { index, chip -> "$index:${chip.title}" }) { _, chip ->
                        TvButton(chip.title, { onChip(chip) }, selected = chip == selectedChip)
                    }
                    item(key = "radio") { TvButton("Infinite radio", onRadio, icon = Icons.Rounded.Radio) }
                    item(key = "refresh") { TvIconButton(Icons.Rounded.Refresh, "Refresh", onRefresh, size = 48.dp, filled = true) }
                }
            }
            if (error != null) item(key = "error") { TvMessage(error, onRefresh) }
            rows.forEachIndexed { index, row ->
                tvBrowseRow(row.title, row.cards, "${row.id}:$index", row.style) { pointed = row.title to it }
            }
            if (status != null) item(key = "status") { TvMessage(status) }
            if (loading) item(key = "loading") { TvLoading("Loading music", if (rows.isEmpty()) TvLoadingShape.SHELVES else TvLoadingShape.LINE) }
            if (onMore != null) item(key = "more") { TvButton("Load more", onMore) }
        }
    }
}

@Composable
private fun TvHomeBanner(banner: Pair<String, TvBrowseCard>?) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Row(Modifier.fillMaxWidth().height(164.dp).padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(32.dp), verticalAlignment = Alignment.CenterVertically) {
        if (banner == null) {
            Text("Good to see you", style = type.displaySmall, fontWeight = FontWeight.Bold)
            return@Row
        }
        val (shelf, card) = banner
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(shelf, style = type.labelLarge, fontWeight = FontWeight.SemiBold, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(card.title, style = type.headlineLarge, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!card.subtitle.isNullOrBlank()) Text(card.subtitle, style = type.titleMedium, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (card.playable != null) Text("OK to play · Hold OK for options", style = type.labelSmall, color = colors.onSurfaceVariant)
        }
        if (card.artwork != null) TvArtwork(card.artwork, Modifier.size(152.dp), RoundedCornerShape(16.dp), sizePx = 512)
    }
}
