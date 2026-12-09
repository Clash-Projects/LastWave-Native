package com.lastwave.app.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.dj.DjController
import com.lastwave.app.data.dj.VoiceKind
import com.lastwave.app.data.network.DataMeter
import com.lastwave.app.data.taste.RadioSource
import com.lastwave.app.playback.CarLyrics

/** Sub-pages of the JellyWave settings entries. They open like the native settings tabs. */
enum class JwPage(val title: String) {
    DJ_VOICE("DJ voice"),
    PLAYER_LOOK("Player look"),
    LEARNED("What I've learned"),
    RADIO("Endless radio"),
    DATA_SAVER("Data saver"),
    CAR_LYRICS("Lyrics in Android Auto"),
    STREAM_QUALITY("Streaming quality"),
    DOWNLOAD_QUALITY("Download quality"),
}

/** Entries call this to open a page. Provided by SettingsScreen. */
val LocalJwOpen = compositionLocalOf<(JwPage) -> Unit> { {} }

private val QUALITIES = listOf(
    0 to "Original (no transcoding)", 320 to "320 kbps", 192 to "192 kbps", 128 to "128 kbps",
)

fun LazyListScope.jwPageContent(page: JwPage) {
    when (page) {
        JwPage.DJ_VOICE -> item { DjVoiceSettingsSection() }
        JwPage.PLAYER_LOOK -> item { PlayerLookPage() }
        JwPage.LEARNED -> item { LearnedPage() }
        JwPage.RADIO -> item { RadioPage() }
        JwPage.DATA_SAVER -> item { DataSaverPage() }
        JwPage.CAR_LYRICS -> item { CarLyricsPage() }
        JwPage.STREAM_QUALITY -> item { QualityPage(download = false) }
        JwPage.DOWNLOAD_QUALITY -> item { QualityPage(download = true) }
    }
}

/** Main-list entry for the DJ voice page. */
@Composable
fun DjVoiceEntry() {
    val open = LocalJwOpen.current
    val djCtx = LocalContext.current
    val voices = remember { DjController.get(djCtx).voices }
    val selected by voices.selected.collectAsStateWithLifecycle()
    val level by voices.level.collectAsStateWithLifecycle()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel("DJ")
        SettingsGroup(rowCount = 1) { _, position ->
            SettingsActionCard(
                icon = Icons.Filled.RecordVoiceOver,
                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                title = "DJ voice",
                subtitle = (if (selected == VoiceKind.SYSTEM) "Phone voice" else "Natural voice") +
                    " • " + listOf("Quiet", "Normal", "Loud").getOrElse(level) { "Normal" } + ". Voice, volume, timing, names",
                onClick = { open(JwPage.DJ_VOICE) }, position = position,
            )
        }
    }
}

@Composable
private fun LearnedPage(vm: TasteSettingsViewModel = hiltViewModel()) {
    TasteLearnedPanel(vm.taste)
}

@Composable
private fun RadioPage() {
    val ctx = LocalContext.current
    var source by remember { androidx.compose.runtime.mutableStateOf(RadioSource.get(ctx)) }
    val entries = RadioSource.entries
    ChoiceList(
        intro = "Where the endless radio picks its next songs once your queue runs out. Downloads are used automatically when you're offline.",
        labels = entries.map { it.label }, descriptions = entries.map { null },
        selected = entries.indexOf(source),
    ) { i -> RadioSource.set(ctx, entries[i]); source = entries[i] }
}

@Composable
private fun DataSaverPage() {
    val mode by DataMeter.mode.collectAsStateWithLifecycle()
    ChoiceList(
        intro = "While it's on: streaming is capped at 128 kbps, canvas and music videos are off, and YouTube shelves aren't loaded.",
        labels = listOf("Off", "On mobile data only", "Always on"),
        descriptions = listOf(null, "Turns itself on when you leave Wi-Fi", null),
        selected = mode.coerceIn(0, 2),
    ) { DataMeter.setMode(it) }
}

@Composable
private fun CarLyricsPage() {
    val ctx = LocalContext.current
    CarLyrics.load(ctx)
    val mode by CarLyrics.modeState.collectAsStateWithLifecycle()
    val values = listOf(CarLyrics.OFF, CarLyrics.ARTIST, CarLyrics.ALBUM)
    ChoiceList(
        intro = "Android Auto has no lyrics screen, so the current line replaces the artist or album text while the car is connected. Needs synced lyrics.",
        labels = listOf("Off", "In the artist line", "In the album line"),
        descriptions = listOf(null, null, null),
        selected = values.indexOf(mode).coerceAtLeast(0),
    ) { CarLyrics.setMode(ctx, values[it]) }
}

@Composable
private fun QualityPage(download: Boolean, vm: JellyfinSettingsViewModel = hiltViewModel()) {
    val stream by vm.streamKbps.collectAsStateWithLifecycle()
    val dl by vm.downloadKbps.collectAsStateWithLifecycle()
    val cur = if (download) dl else stream
    if (download) {
        // One list page: the switch sits above the quality choices.
        androidx.compose.foundation.layout.Column {
            val p = com.lastwave.app.ui.player.JwPlayerPrefs
            SwitchRow("Choose quality per album or playlist", "Asks which quality to use each time you download one, so a playlist can be original and another low. Change it later from its download button", p.askDownloadQuality) { p.saveAskDownloadQuality(it) }
        }
    }
    ChoiceList(
        intro = if (download) "Lower qualities are saved as MP3 to use less space. Songs already downloaded keep their quality."
        else "Applies to streaming on any network when Auto quality is off. Downloads always keep the original file unless set otherwise.",
        labels = QUALITIES.map { it.second }, descriptions = QUALITIES.map { null },
        selected = QUALITIES.indexOfFirst { it.first == cur },
    ) { i -> if (download) vm.setDownloadKbps(QUALITIES[i].first) else vm.setStreamKbps(QUALITIES[i].first) }
}

/** A native-looking list of radio options with an intro line. */
@Composable
internal fun ChoiceList(
    intro: String,
    labels: List<String>,
    descriptions: List<String?>,
    selected: Int,
    onPick: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            intro, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
            Column {
                labels.forEachIndexed { i, label ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onPick(i) }.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = i == selected, onClick = { onPick(i) })
                        Column(Modifier.padding(start = 6.dp)) {
                            Text(label, style = MaterialTheme.typography.bodyLarge)
                            descriptions.getOrNull(i)?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Main-list entry for the Now Playing look options. */
@Composable
fun PlayerLookEntry() {
    val open = LocalJwOpen.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SettingsGroup(rowCount = 1) { _, position ->
            SettingsActionCard(
                icon = Icons.Filled.Palette,
                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                title = "Player look",
                subtitle = "Fluid header, glass pills, DJ bar position",
                onClick = { open(JwPage.PLAYER_LOOK) }, position = position,
            )
        }
    }
}

@Composable
private fun PlayerLookPage() {
    val ctx = LocalContext.current
    com.lastwave.app.ui.player.JwPlayerPrefs.init(ctx)
    val p = com.lastwave.app.ui.player.JwPlayerPrefs
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Now Playing header", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 4.dp))
        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
            Column {
                SwitchRow("Fluid colours behind the header", "The track's colours behind the clock and title; the full-screen cover fades into them", p.fluidHeader) { p.saveFluidHeader(it) }
                SwitchRow("Glass behind \"Now playing\"", "A glass pill around the label, like the DJ bar", p.glassNowPlaying) { p.saveGlassNowPlaying(it) }
                SwitchRow("Glass behind the status bar", "A glass strip behind the clock and phone icons", p.glassStatusBar) { p.saveGlassStatusBar(it) }
                if (p.glassStatusBar) SwitchRow("Long, fading glass", "A tall soft pull that fades out downwards instead of a thin strip", p.glassStatusLong) { p.saveGlassStatusLong(it) }
                SwitchRow("Voice control mic", "A glass mic on the now playing bar (or above the menu bar): say pause, next, like, lyrics, search, play something chill", p.voiceButton) { p.saveVoiceButton(it) }
                SwitchRow("Review flag button", "A flag in the header to mark a song with a wrong cover, audio problem or wrong tags, to look at later (also in every song's menu)", p.reviewButton) { p.saveReviewButton(it) }
                com.lastwave.app.ui.voice.OfflineSpeechRow()
                SwitchRow("Tap a song to read its lyrics", "Library songs open full-screen lyrics instead of playing (works offline for downloads). Long-press > View lyrics works either way", p.lyricsOnlyTap) { p.saveLyricsOnlyTap(it) }
            }
        }
        Text("DJ bar position (when the DJ is on)", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 4.dp))
        ChoiceList(
            intro = "Where the DJ bar sits on Now Playing.",
            labels = listOf("Under the header (default)", "Under the seek bar", "Under the play controls"),
            descriptions = listOf(null, null, "Above shuffle, repeat, Connect and audio"),
            selected = listOf("top", "seek", "controls").indexOf(p.djBar).coerceAtLeast(0),
        ) { p.saveDjBar(listOf("top", "seek", "controls")[it]) }
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        androidx.compose.material3.Switch(checked = checked, onCheckedChange = onChange)
    }
}
