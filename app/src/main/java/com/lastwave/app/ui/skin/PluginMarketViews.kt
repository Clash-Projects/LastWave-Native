package com.lastwave.app.ui.skin

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import com.lastwave.app.ui.theme.ThemedIconButton as IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import com.lastwave.app.ui.theme.ThemedTextButton as TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.lastwave.app.R
import com.lastwave.app.data.skin.GithubPackage
import com.lastwave.app.data.skin.OnlineSkin
import com.lastwave.app.ui.common.ExpressiveInlineLoadingIndicator
import okhttp3.HttpUrl

/** + in the top bar: a file from the phone, or a link. */
@Composable
internal fun AddPluginButton(label: String, busy: Boolean, onFile: () -> Unit, onLink: () -> Unit) {
    if (busy) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { ExpressiveInlineLoadingIndicator() }
        return
    }
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Rounded.Add, contentDescription = label) }
        SkinDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.plugin_add_file)) },
                leadingIcon = { Icon(Icons.Rounded.Folder, contentDescription = null) },
                onClick = {
                    open = false
                    onFile()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.plugin_add_link)) },
                leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null) },
                onClick = {
                    open = false
                    onLink()
                },
            )
        }
    }
}

/** Asks for a link and shows the repos already added; then, if the link holds several files, which one. */
@Composable
internal fun GithubDialogs(
    market: PluginMarket,
    asking: Boolean,
    onAsked: () -> Unit,
    onLink: (String) -> Unit,
    onPick: (GithubPackage) -> Unit,
) {
    val repos by market.repos.collectAsStateWithLifecycle()
    val choice by market.choice.collectAsStateWithLifecycle()
    if (asking) {
        var link by rememberSaveable { mutableStateOf("") }
        SkinAlertDialog(
            onDismissRequest = onAsked,
            title = { Text(stringResource(R.string.plugin_link_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.plugin_link_text))
                    OutlinedTextField(link, { link = it.take(500) }, singleLine = true, label = { Text(stringResource(R.string.plugin_link_label)) })
                    if (repos.isNotEmpty()) {
                        Text(stringResource(R.string.plugin_repos), style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
                    }
                    repos.forEach { repo ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(repo.toString(), Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            IconButton(onClick = { market.removeRepo(repo) }) {
                                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.plugin_repo_remove, repo.toString()))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = link.isNotBlank(), onClick = {
                    onAsked()
                    onLink(link)
                }) { Text(stringResource(R.string.plugin_link_add)) }
            },
            dismissButton = { TextButton(onClick = onAsked) { Text(stringResource(R.string.common_cancel)) } },
        )
    }
    if (choice.isNotEmpty()) {
        SkinAlertDialog(
            onDismissRequest = market::closeChoice,
            title = { Text(stringResource(R.string.plugin_choose)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    choice.forEach { found ->
                        Box(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable {
                                market.closeChoice()
                                onPick(found)
                            },
                            contentAlignment = Alignment.CenterStart,
                        ) { Text(found.name) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = market::closeChoice) { Text(stringResource(R.string.common_cancel)) } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PluginRefreshBox(refreshing: Boolean, onRefresh: () -> Unit, modifier: Modifier, content: @Composable () -> Unit) {
    // Only a pull shows the turning sign: a page that brings itself up to date stays still.
    var pulled by remember { mutableStateOf(false) }
    val turning = refreshing && pulled
    val state = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = turning,
        onRefresh = {
            pulled = true
            onRefresh()
        },
        state = state,
        indicator = { PullToRefreshDefaults.LoadingIndicator(state = state, isRefreshing = turning, modifier = Modifier.align(Alignment.TopCenter)) },
        modifier = modifier,
    ) { content() }
}

/** The header of the online section, and what stands there while it has no list. */
internal fun LazyListScope.onlineHeader(online: OnlineList, refreshing: Boolean, words: OnlineWords, onRefresh: () -> Unit) {
    item(key = "online/header") {
        SkinSectionHeader(stringResource(R.string.skin_gallery_online)) {
            if (online is OnlineList.Ready) {
                if (refreshing) {
                    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { ExpressiveInlineLoadingIndicator() }
                } else {
                    IconButton(onClick = onRefresh) { Icon(Icons.Rounded.Refresh, contentDescription = stringResource(words.check)) }
                }
            }
        }
    }
    when (online) {
        OnlineList.Loading -> item(key = "online/loading") {
            Row(
                Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ExpressiveInlineLoadingIndicator()
                Text(stringResource(words.loading), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        OnlineList.Offline -> item(key = "online/offline") { GalleryProblem(stringResource(words.offline), onRefresh) }
        OnlineList.Failed -> item(key = "online/failed") { GalleryProblem(stringResource(words.failed), onRefresh) }
        is OnlineList.Ready -> if (online.skins.isEmpty()) {
            item(key = "online/empty") {
                Text(stringResource(words.empty), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
            }
        }
    }
}

internal class OnlineWords(val check: Int, val loading: Int, val offline: Int, val failed: Int, val empty: Int)

@Composable
internal fun onlinePicture(market: PluginMarket, url: HttpUrl?): ByteArray? {
    val picture by produceState<ByteArray?>(null, url) { value = url?.let { market.picture(it) } }
    return picture
}

/** Everything about one plugin of the online list. [actions] are its buttons. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PluginSheet(
    plugin: OnlineSkin,
    market: PluginMarket,
    images: List<HttpUrl>,
    logo: (@Composable () -> Unit)?,
    note: String? = null,
    onDismiss: () -> Unit,
    actions: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val browser = LocalUriHandler.current
    SkinModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                logo?.invoke()
                Column(Modifier.weight(1f)) {
                    Text(plugin.name, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
                    plugin.author?.let { Text(stringResource(R.string.plugin_by, it), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            if (images.isNotEmpty()) {
                LazyRow(contentPadding = PaddingValues(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(images) { url ->
                        AsyncImage(
                            model = onlinePicture(market, url),
                            contentDescription = stringResource(R.string.plugin_picture, plugin.name),
                            contentScale = ContentScale.FillHeight,
                            modifier = Modifier
                                .height(360.dp)
                                .widthIn(min = 160.dp)
                                .clip(SkinCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        )
                    }
                }
            }
            Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                plugin.description?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
                Text(
                    listOf("v${plugin.version}", Formatter.formatShortFileSize(context, plugin.size), plugin.repo.toString()).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                note?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // No browser on the phone is no reason to crash.
                TextButton(onClick = { runCatching { browser.openUri(plugin.repo.page) } }) { Text(stringResource(R.string.plugin_github)) }
                actions()
            }
        }
    }
}

/** A logo over the first letter of the name, which shows when there is none. [logo] is anything Coil can draw. */
@Composable
internal fun PluginLogo(logo: Any?, name: String) {
    Box(
        Modifier.size(48.dp).clip(SkinCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        Text(name.take(1).uppercase(), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        AsyncImage(model = logo, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}
