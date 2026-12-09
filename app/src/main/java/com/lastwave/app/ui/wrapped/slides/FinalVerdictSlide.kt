package com.lastwave.app.ui.wrapped.slides

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lastwave.app.ui.wrapped.components.*
import com.lastwave.app.ui.wrapped.data.*
import com.lastwave.app.ui.wrapped.theme.LocalWrappedPalette
import androidx.compose.foundation.Image
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.lastwave.app.data.wrapped.CharacterMatchingMethod
import com.lastwave.app.data.wrapped.MusicAgeResultTier
import com.lastwave.app.data.wrapped.WrappedMusicAgeResult

@Composable
fun FinalVerdictSlide(
    stats: WrappedStats,
    animated: Boolean,
    ambientAnimated: Boolean = animated,
    elapsedMsProvider: () -> Long = { 0L },
    ambientElapsedMsProvider: () -> Long = elapsedMsProvider,
    modifier: Modifier = Modifier,
) {
    val p = LocalWrappedPalette.current
    val clock = elapsedMsProvider
    val v = stats.verdict
    val realAge = if (stats.isRealData) stats.musicAgeResult as? WrappedMusicAgeResult.Available else null
    val displayAge = if (stats.isRealData) realAge?.displayedMusicAge else v.musicAge
    val hasCharacter = !stats.isRealData || (v.characterAvailable && v.characterName.isNotBlank())

    SlideColumn(modifier) {
        Text(
            text = buildAnnotatedString {
                append(v.openingPrefix)
                append(" ")
                withStyle(SpanStyle(color = p.accent)) { append(v.openingAccent) }
            },
            style = Xp.soft(24.sp),
            color = p.fg,
            modifier = Modifier.pop(clock, animated),
        )
        Spacer(Modifier.height(20.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).pop(clock, animated, delayMs = 300L)) {
                Text(if (stats.isRealData) "MUSIC AGE" else "YOUR MUSIC AGE", style = Xp.overline, color = p.fgMuted)
                if (displayAge != null) {
                    RollingNumber(
                        value = displayAge,
                        textStyle = Xp.hero(if (displayAge >= 100) 92.sp else 116.sp, width = 78f),
                        color = p.fg,
                        animated = animated,
                        durationMs = 1400,
                        delayMs = 400,
                        staggerMs = 80,
                        cellHeightFactor = 1.0f,
                        elapsedMsProvider = clock,
                    )
                    Text("YEARS", style = Xp.overline, color = p.accent)
                    if (realAge != null && realAge.isEstimate) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            when (realAge.resultTier) {
                                MusicAgeResultTier.TOP_TRACKS_ESTIMATE -> "Estimated from your top tracks"
                                MusicAgeResultTier.LIMITED_DATA_ESTIMATE -> "Limited-data estimate"
                                else -> ""
                            },
                            style = Xp.label,
                            color = p.fgMuted,
                        )
                    }
                } else {
                    Text("\u2014", style = Xp.hero(96.sp), color = p.fg)
                    Text("Not enough release-year data.", style = Xp.body, color = p.fgMuted)
                }
            }
            if (hasCharacter) {
                CharacterPortrait(
                    stats = stats,
                    modifier = Modifier
                        .size(148.dp)
                        .pop(clock, animated, delayMs = 900L, fromScale = 0.6f)
                        .breathe(ambientElapsedMsProvider, ambientAnimated),
                )
            }
        }
        Spacer(Modifier.weight(1f))
        if (hasCharacter) {
            val matchLabel = if (stats.isRealData && v.matchingMethod == CharacterMatchingMethod.GENRE_BEHAVIOUR_FALLBACK) {
                "Genre & behaviour match"
            } else {
                "Your cinematic match"
            }
            Pill(matchLabel, Modifier.pop(clock, animated, delayMs = 1_100L), emphasis = true)
            Spacer(Modifier.height(12.dp))
            Text(
                v.characterName,
                style = Xp.hero(
                    when {
                        v.characterName.length > 22 -> 36.sp
                        v.characterName.length > 14 -> 44.sp
                        else -> 54.sp
                    },
                ),
                color = p.fg,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.pop(clock, animated, delayMs = 1_200L, rise = 40.dp),
            )
            if (v.movieMetadata.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(v.movieMetadata, style = Xp.label, color = p.fgMuted, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.pop(clock, animated, delayMs = 1_300L))
            }
            Spacer(Modifier.height(16.dp))
        } else {
            Pill("Listening edition \u00b7 ${stats.year}", Modifier.pop(clock, animated, delayMs = 1_100L))
            Spacer(Modifier.height(12.dp))
        }
        Text(
            v.caption,
            style = Xp.soft(if (v.caption.length > 105) 16.sp else 18.sp),
            color = p.fg,
            modifier = Modifier
                .fillMaxWidth()
                .pop(clock, animated, delayMs = 1_450L)
                .clip(Xp.Card)
                .background(p.container())
                .padding(20.dp),
        )
    }
}

@Composable
private fun CharacterPortrait(stats: WrappedStats, modifier: Modifier) {
    val p = LocalWrappedPalette.current
    val v = stats.verdict
    var remoteFailed by remember(v.artworkUrl) { mutableStateOf(false) }
    val url = v.artworkUrl?.takeIf { !remoteFailed && stats.isRealData }
    val shape = Xp.cookie()
    Box(modifier.clip(shape).background(p.container(emphasis = true)), contentAlignment = Alignment.Center) {
        when {
            url != null -> AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(url).crossfade(true).build(),
                contentDescription = v.characterName,
                contentScale = ContentScale.Crop,
                alignment = BiasAlignment(
                    horizontalBias = ((v.cropAnchorX - 0.5f) * 2f).coerceIn(-1f, 1f),
                    verticalBias = ((v.cropAnchorY - 0.5f) * 2f).coerceIn(-1f, 1f),
                ),
                onError = { remoteFailed = true },
                modifier = Modifier.fillMaxSize(),
            )
            !stats.isRealData && v.portraitRes != 0 -> Image(
                painter = painterResource(v.portraitRes),
                contentDescription = v.characterName,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxSize(),
            )
            else -> Text(
                v.characterName.trim().split(Regex("\\s+")).filter(String::isNotBlank).take(2)
                    .mapNotNull { it.firstOrNull()?.uppercaseChar() }.joinToString("").ifBlank { "\u2605" },
                style = Xp.hero(44.sp),
                color = p.base,
            )
        }
    }
}
