package com.lastwave.app.ui.wrapped.slides

import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lastwave.app.ui.wrapped.components.*
import com.lastwave.app.ui.wrapped.theme.LocalWrappedPalette

/** Small tonal pill for chapter tags and match labels. */
@Composable
internal fun Pill(text: String, modifier: Modifier = Modifier, emphasis: Boolean = false) {
    val p = LocalWrappedPalette.current
    Text(
        text = text,
        style = Xp.label,
        color = p.onContainer(emphasis),
        maxLines = 1,
        modifier = modifier
            .clip(CircleShape)
            .background(p.container(emphasis))
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .basicMarquee(),
    )
}

/**
 * One ranked row: an expressive rank shape, artwork, two lines of text and a trailing value.
 * The first row is the hero and sits in the accent container.
 */
@Composable
internal fun RankedRow(
    rank: Int,
    title: String,
    subtitle: String,
    trailing: String,
    trailingCaption: String,
    animated: Boolean,
    clock: () -> Long,
    modifier: Modifier = Modifier,
    art: @Composable (Modifier) -> Unit,
) {
    val p = LocalWrappedPalette.current
    val hero = rank == 1
    val fg = p.onContainer(hero)
    val compact = LocalConfiguration.current.screenWidthDp < 400
    val gap = if (compact) 8.dp else 12.dp
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(Xp.Tile)
            .background(if (hero) p.accent else Color.Transparent)
            .padding(horizontal = gap, vertical = if (hero) 14.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ShapeBadge(
            shape = Xp.rank(rank - 1),
            color = if (hero) p.base else p.container(tone = rank),
            modifier = Modifier.size(if (compact) 32.dp else 44.dp),
        ) {
            Text("$rank", style = Xp.number(19.sp), color = if (hero) p.accent else p.fg)
        }
        Spacer(Modifier.width(gap))
        val artSize = if (hero) 72.dp else 60.dp
        art(Modifier.size(if (compact) artSize - 12.dp else artSize))
        Spacer(Modifier.width(gap))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = Xp.title.copy(fontSize = if (hero) 22.sp else 19.sp, lineHeight = 24.sp), color = fg, maxLines = 1, modifier = Modifier.basicMarquee())
            Text(subtitle, style = Xp.label, color = fg.copy(alpha = 0.7f), maxLines = 1, modifier = Modifier.basicMarquee())
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.widthIn(max = if (compact) 72.dp else 120.dp), horizontalAlignment = Alignment.End) {
            RollingNumber(trailing, Xp.number(if (hero) 26.sp else 21.sp), fg, animated,
                delayMs = 260 + (rank - 1) * 90, hapticOnLand = hero, elapsedMsProvider = clock)
            Text(trailingCaption, style = Xp.label.copy(fontSize = 12.sp), color = fg.copy(alpha = 0.7f))
        }
    }
}

@Composable
internal fun ScrollableSlideColumn(
    modifier: Modifier = Modifier,
    clearFooter: Boolean = true,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    content: @Composable ColumnScope.() -> Unit,
) {
    SlideColumn(modifier, clearFooter = clearFooter, horizontalAlignment = Alignment.CenterHorizontally) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 720.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight),
                verticalArrangement = verticalArrangement,
                content = content,
            )
        }
    }
}

@Composable
internal fun RankedSlide(
    title: String,
    subtitle: String,
    animated: Boolean,
    clock: () -> Long,
    modifier: Modifier,
    rows: @Composable () -> Unit,
) {
    val p = LocalWrappedPalette.current
    ScrollableSlideColumn(modifier, verticalArrangement = Arrangement.SpaceEvenly) {
        Column(Modifier.padding(bottom = 12.dp)) {
            Text(title, style = Xp.hero(56.sp), color = p.fg, modifier = Modifier.pop(clock, animated))
            Text(subtitle, style = Xp.soft(22.sp), color = p.accent, modifier = Modifier.pop(clock, animated, delayMs = 100L))
        }
        rows()
    }
}

@Composable
internal fun ArtworkSpotlight(
    label: String,
    clock: () -> Long,
    animated: Boolean,
    modifier: Modifier,
    artwork: @Composable (Modifier) -> Unit,
    details: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalWrappedPalette.current
    SlideColumn(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = Xp.title, color = palette.fgMuted, modifier = Modifier.pop(clock, animated))
        Spacer(Modifier.height(8.dp))
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val viewport = maxHeight
            val spacing = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
            if (maxWidth > viewport && maxWidth >= 440.dp) {
                val side = minOf(maxWidth * 0.43f, viewport, 480.dp)
                Row(
                    Modifier.widthIn(max = 1_120.dp).fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    artwork(Modifier.size(side))
                    Column(
                        Modifier.weight(1f).verticalScroll(rememberScrollState()),
                        verticalArrangement = spacing, horizontalAlignment = Alignment.CenterHorizontally,
                        content = details,
                    )
                }
            } else {
                val side = minOf(maxWidth, viewport * 0.57f, 520.dp)
                Column(
                    Modifier.widthIn(max = 600.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                        .heightIn(min = viewport),
                    verticalArrangement = spacing, horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    artwork(Modifier.size(side))
                    details()
                }
            }
        }
    }
}

@Composable
fun CaptionCard(text: String, modifier: Modifier = Modifier) {
    val p = LocalWrappedPalette.current
    Row(
        modifier.fillMaxWidth().clip(Xp.Card).background(p.container(tone = 1)).padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("\u201C", style = Xp.hero(36.sp), color = p.accent)
        Text(text, style = Xp.soft(if (text.length > 105) 16.sp else 18.sp), color = p.fg)
    }
}

/** "1 play" / "2 plays": labels always agree with their number. */
internal fun plural(n: Int, one: String, many: String): String = if (n == 1) one else many
