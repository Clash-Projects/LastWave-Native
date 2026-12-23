@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

internal data class TvOption(val label: String, val selected: Boolean, val choose: () -> Unit)

/** One setting. With [options] it opens a list to pick from; without, [change] runs right away. */
internal data class TvPreference(
    val title: String,
    val value: String,
    val options: List<TvOption> = emptyList(),
    val hint: String? = null,
    val change: () -> Unit,
)

internal data class TvSettingsGroup(val title: String, val icon: ImageVector, val items: List<TvPreference>)

internal fun tvToggle(title: String, on: Boolean, hint: String? = null, set: (Boolean) -> Unit) =
    TvPreference(title, enabled(on), hint = hint) { set(!on) }

internal fun tvLink(title: String, value: String = "", hint: String? = null, open: () -> Unit) = TvPreference(title, value, hint = hint, change = open)

internal fun <T> tvChoice(title: String, current: T, values: List<T>, label: (T) -> String, hint: String? = null, set: (T) -> Unit) =
    TvPreference(title, label(current), values.map { value -> TvOption(label(value), value == current) { set(value) } }, hint) {}

/** The settings named like [query], or in a group named like it. */
internal fun tvFindSettings(groups: List<TvSettingsGroup>, query: String): List<TvPreference> {
    val words = query.trim()
    if (words.isEmpty()) return emptyList()
    return groups.flatMap { group -> group.items.filter { it.title.contains(words, true) || group.title.contains(words, true) } }.distinctBy { it.title }
}

/** Groups on the left, the focused group's settings on the right. */
@Composable
internal fun TvSettingsLayout(groups: List<TvSettingsGroup>) {
    var shown by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    val group = groups[shown.coerceIn(groups.indices)]
    // The last group is "Find a setting": it searches all the others.
    val searching = group === groups.last()
    val rows = if (searching) tvFindSettings(groups, query) else group.items
    // Left from the settings always lands on their own group.
    val current = remember { FocusRequester() }
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
        LazyColumn(Modifier.width(236.dp).focusRestorer(current), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(start = 6.dp, end = 6.dp, bottom = 40.dp)) {
            item(key = "title") { TvHeading("Settings") }
            itemsIndexed(groups, key = { _, item -> item.title }) { index, item ->
                TvButton(
                    item.title, { shown = index },
                    (if (index == shown) Modifier.focusRequester(current) else Modifier).fillMaxWidth().onFocusChanged { if (it.isFocused) shown = index },
                    item.icon, selected = index == shown,
                )
            }
        }
        // Each group is its own list, or a short one would open at the place a long one was scrolled to.
        key(group.title) {
            LazyColumn(Modifier.weight(1f).focusRestorer(), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(start = 6.dp, end = 6.dp, bottom = 40.dp)) {
                item(key = "group") { TvHeading(group.title) }
                if (searching) item(key = "query") {
                    TvTextField(query, { query = it }, "Name of the setting", icon = Icons.Rounded.Search)
                }
                if (searching && query.isNotBlank() && rows.isEmpty()) item(key = "none") { TvMessage("No setting has that name.") }
                items(rows, key = { "row:${it.title}" }) { TvPreferenceRow(it) }
            }
        }
    }
}

/** A setting's row, the line that explains it, and its list of options. */
@Composable
internal fun TvPreferenceRow(setting: TvPreference, modifier: Modifier = Modifier) {
    var choosing by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        TvSettingRow(setting.title, setting.value, { if (setting.options.isEmpty()) setting.change() else choosing = true }, modifier)
        setting.hint?.let {
            Text(it, Modifier.padding(start = 20.dp, end = 20.dp, bottom = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (choosing) TvOptionsDialog(setting.title, setting.options) { choosing = false }
}

/** Opens on the option in use. */
@Composable
internal fun TvOptionsDialog(title: String, options: List<TvOption>, onDismiss: () -> Unit) = TvPlayerDialog(title, onDismiss, options.indexOfFirst { it.selected }.coerceAtLeast(0)) {
    itemsIndexed(options, key = { index, _ -> index }) { _, option ->
        val current = remember { FocusRequester() }
        TvButton(
            option.label, { option.choose(); onDismiss() }, Modifier.fillMaxWidth().focusRequester(current),
            Icons.Rounded.Check.takeIf { option.selected }, option.selected,
        )
        if (option.selected) LaunchedEffect(Unit) {
            // After the panel has focused its first row.
            repeat(4) { withFrameNanos { } }
            current.requestFocus()
        }
    }
}

/** Short choices or actions side by side, the chosen ones marked. */
@Composable
internal fun TvPillRow(options: List<TvOption>) = TvButtonRow {
    itemsIndexed(options) { _, option -> TvButton(option.label, option.choose, selected = option.selected) }
}

internal fun tvAction(label: String, run: () -> Unit) = TvOption(label, false, run)

internal fun <T> tvChoices(values: List<T>, current: T, label: (T) -> String, set: (T) -> Unit) =
    values.map { value -> TvOption(label(value), value == current) { if (value != current) set(value) } }
