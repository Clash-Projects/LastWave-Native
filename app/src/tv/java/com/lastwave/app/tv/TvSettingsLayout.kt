@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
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
    val change: () -> Unit,
)

internal data class TvSettingsGroup(val title: String, val icon: ImageVector, val items: List<TvPreference>)

internal fun tvToggle(title: String, on: Boolean, set: (Boolean) -> Unit) = TvPreference(title, enabled(on)) { set(!on) }

internal fun tvLink(title: String, open: () -> Unit) = TvPreference(title, "", change = open)

internal fun <T> tvChoice(title: String, current: T, values: List<T>, label: (T) -> String, set: (T) -> Unit) =
    TvPreference(title, label(current), values.map { value -> TvOption(label(value), value == current) { set(value) } }) {}

/** Groups on the left, the focused group's settings on the right. */
@Composable
internal fun TvSettingsLayout(groups: List<TvSettingsGroup>) {
    var shown by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var choosing by remember { mutableStateOf<String?>(null) }
    val group = groups[shown.coerceIn(groups.indices)]
    // The last group is "Find a setting": it searches all the others.
    val searching = group === groups.last()
    val items = if (!searching) group.items
        else if (query.isBlank()) emptyList()
        else groups.flatMap { it.items }.filter { it.title.contains(query, ignoreCase = true) }
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
        LazyColumn(Modifier.width(236.dp).focusRestorer(), verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = 40.dp)) {
            item(key = "title") { TvHeading("Settings") }
            itemsIndexed(groups, key = { _, item -> item.title }) { index, item ->
                TvButton(
                    item.title, { shown = index },
                    Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) shown = index },
                    item.icon, selected = index == shown,
                )
            }
        }
        LazyColumn(Modifier.weight(1f).focusRestorer(), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = 40.dp)) {
            item(key = "group") { TvHeading(group.title) }
            if (searching) item(key = "query") {
                OutlinedTextField(query, { query = it }, placeholder = { Text("Name of the setting") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
            if (searching && query.isNotBlank() && items.isEmpty()) item(key = "none") { TvMessage("No setting has that name.") }
            items(items, key = { "${group.title}:${it.title}" }) { setting ->
                TvSettingRow(setting.title, setting.value, { if (setting.options.isEmpty()) setting.change() else choosing = setting.title })
            }
        }
    }
    choosing?.let { title ->
        val setting = groups.flatMap { it.items }.firstOrNull { it.title == title } ?: return@let
        TvOptionsDialog(title, setting.options) { choosing = null }
    }
}

@Composable
internal fun TvOptionsDialog(title: String, options: List<TvOption>, onDismiss: () -> Unit) = TvPlayerDialog(title, onDismiss) {
    itemsIndexed(options, key = { index, _ -> index }) { _, option ->
        TvButton(option.label, { option.choose(); onDismiss() }, Modifier.fillMaxWidth(), Icons.Rounded.Check.takeIf { option.selected }, option.selected)
    }
}
