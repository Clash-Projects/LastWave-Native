package com.lastwave.app.ui.search

import android.graphics.drawable.BitmapDrawable
import android.util.LruCache
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.palette.graphics.Palette
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.lastwave.app.data.artwork.ArtworkNormalizer
import com.lastwave.app.data.repository.pickArtworkAccent
import com.lastwave.app.data.search.SearchResultItem
import com.lastwave.app.ui.common.ArtworkViewModel
import com.lastwave.app.ui.common.LocalArtworkViewModel
import com.lastwave.app.ui.common.rememberAmbientFloat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

private val topSongTints = LruCache<String, Color>(32)

@Composable
internal fun Modifier.topSongBackground(
    item: SearchResultItem,
    artworkViewModel: ArtworkViewModel = LocalArtworkViewModel.current ?: hiltViewModel(),
): Modifier {
    val context = LocalContext.current.applicationContext
    val key = remember(item.name, item.artist) { ArtworkNormalizer.cacheKey(item.name, item.artist.orEmpty()) }
    val resolved by remember(key, artworkViewModel) {
        artworkViewModel.resolved.map { it[key] }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = artworkViewModel.resolved.value[key])
    val coverUrl = item.artworkUrl?.takeIf { it.startsWith("file://") }
        ?: resolved?.takeIf(ArtworkNormalizer::isRealImage)
        ?: item.artworkUrl?.takeIf(ArtworkNormalizer::isRealImage)
    var tint by remember(key) { mutableStateOf<Color?>(coverUrl?.let(topSongTints::get)) }
    LaunchedEffect(coverUrl) {
        if (coverUrl == null) return@LaunchedEffect
        topSongTints.get(coverUrl)?.let { tint = it; return@LaunchedEffect }
        val extracted = withContext(Dispatchers.IO) {
            try {
                val request = ImageRequest.Builder(context).data(coverUrl)
                    .size(64, 64).allowHardware(false).build()
                val result = context.imageLoader.execute(request) as? SuccessResult
                val bitmap = (result?.drawable as? BitmapDrawable)?.bitmap ?: return@withContext null
                val palette = Palette.from(bitmap).clearFilters().maximumColorCount(24).generate()
                pickArtworkAccent(palette.swatches.map { it.rgb to it.population })?.seed
                    ?.let { Color(android.graphics.Color.parseColor(it)) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        }
        if (extracted != null) {
            topSongTints.put(coverUrl, extracted)
            tint = extracted
        }
    }
    val note = rememberVectorPainter(Icons.Rounded.MusicNote)
    val ink = MaterialTheme.colorScheme.onSurface
    val drift = rememberAmbientFloat(-1f, 1f,
        infiniteRepeatable(tween(4200, easing = FastOutSlowInEasing), RepeatMode.Reverse), "top song notes")
    return drawBehind {
        val color = tint ?: return@drawBehind
        drawRect(Brush.horizontalGradient(listOf(color.copy(alpha = 0.30f), color.copy(alpha = 0.14f))))
        val noteSize = 24.dp.toPx()
        repeat(9) { index ->
            val column = index % 3
            val row = index / 3
            val motion = drift.value * if (index % 2 == 0) 1f else -1f
            val x = size.width * (0.53f + column * 0.18f) + if (row % 2 == 0) 10.dp.toPx() else 0f
            val y = size.height * (row * 0.48f) - noteSize / 3 + motion * 3.dp.toPx()
            withTransform({
                translate(x, y)
                rotate(motion * 7f, Offset(noteSize / 2, noteSize / 2))
            }) {
                with(note) {
                    draw(Size(noteSize, noteSize), alpha = 0.12f, colorFilter = ColorFilter.tint(lerp(color, ink, 0.5f)))
                }
            }
        }
    }
}
