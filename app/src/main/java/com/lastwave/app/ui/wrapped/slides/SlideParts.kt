package com.lastwave.app.ui.wrapped.slides

import androidx.compose.foundation.basicMarquee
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
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(Xp.Tile)
            .background(if (hero) p.accent else Color.Transparent)
            .padding(horizontal = 12.dp, vertical = if (hero) 14.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ShapeBadge(
            shape = Xp.rank(rank - 1),
            color = if (hero) p.base else p.container(tone = rank),
            modifier = Modifier.size(44.dp),
        ) {
            Text("$rank", style = Xp.number(19.sp), color = if (hero) p.accent else p.fg)
        }
        Spacer(Modifier.width(12.dp))
        art(Modifier.size(if (hero) 72.dp else 60.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = Xp.title.copy(fontSize = if (hero) 22.sp else 19.sp, lineHeight = 24.sp), color = fg, maxLines = 1, modifier = Modifier.basicMarquee())
            Text(subtitle, style = Xp.label, color = fg.copy(alpha = 0.7f), maxLines = 1, modifier = Modifier.basicMarquee())
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            RollingNumber(trailing, Xp.number(if (hero) 26.sp else 21.sp), fg, animated,
                delayMs = 260 + (rank - 1) * 90, hapticOnLand = hero, elapsedMsProvider = clock)
            Text(trailingCaption, style = Xp.label.copy(fontSize = 12.sp), color = fg.copy(alpha = 0.7f))
        }
    }
}

/** The witty caption: a vivid tonal card with a large accent quote mark. */
@Composable
fun CaptionCard(text: String, modifier: Modifier = Modifier) {
    val p = LocalWrappedPalette.current
    Column(
        modifier
            .fillMaxWidth()
            .clip(Xp.Card)
            .background(p.container(tone = 1))
            .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 20.dp),
    ) {
        Text("“", style = Xp.hero(52.sp), color = p.accent, modifier = Modifier.height(40.dp))
        Text(text, style = Xp.soft(if (text.length > 105) 16.sp else 18.sp), color = p.fg)
    }
}

/** "1 play" / "2 plays": labels always agree with their number. */
internal fun plural(n: Int, one: String, many: String): String = if (n == 1) one else many

/** Smallest height a ranked row needs before a short window drops later rows. */
internal val ROW_MIN_HEIGHT = 84.dp
