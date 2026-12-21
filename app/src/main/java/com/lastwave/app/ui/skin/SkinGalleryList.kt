package com.lastwave.app.ui.skin

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.lastwave.app.R
import com.lastwave.app.data.skin.OnlineSkin
import com.lastwave.app.data.skin.OnlineSkinState
import com.lastwave.app.data.skin.Skin
import com.lastwave.app.ui.common.ExpressiveInlineLoadingIndicator
import com.lastwave.app.ui.skin.SkinAlertDialog as AlertDialog
import com.lastwave.app.ui.skin.SkinGalleryViewModel.OnlineList

/** The bundled and online skins, as sections for the Skins page's own list. */
@Composable
internal fun skinGallery(
    installed: List<Skin>,
    snackbar: SnackbarHostState,
    viewModel: SkinGalleryViewModel = hiltViewModel(),
): LazyListScope.() -> Unit {
    val context = LocalContext.current
    val samples by viewModel.samples.collectAsStateWithLifecycle()
    val online by viewModel.online.collectAsStateWithLifecycle()
    val states by viewModel.states.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    var overEdits by remember { mutableStateOf<OnlineSkin?>(null) }

    LaunchedEffect(notice) {
        val message = when (val n = notice ?: return@LaunchedEffect) {
            is SkinGalleryViewModel.Notice.Installed ->
                context.getString(if (n.update) R.string.skin_gallery_updated else R.string.skin_installed, n.name)
            is SkinGalleryViewModel.Notice.Failed -> n.reason?.let { context.getString(R.string.skin_import_failed_reason, it) }
                ?: context.getString(R.string.skin_gallery_install_failed)
        }
        snackbar.showSnackbar(message)
        viewModel.clearNotice()
    }

    overEdits?.let { skin ->
        AlertDialog(
            onDismissRequest = { overEdits = null },
            title = { Text(stringResource(R.string.skin_gallery_over_edits_title, skin.name)) },
            text = { Text(stringResource(R.string.skin_gallery_over_edits_text)) },
            confirmButton = {
                TextButton(onClick = {
                    overEdits = null
                    viewModel.install(skin, update = true)
                }) { Text(stringResource(R.string.update)) }
            },
            dismissButton = { TextButton(onClick = { overEdits = null }) { Text(stringResource(R.string.common_cancel)) } },
        )
    }

    return {
        item(key = "gallery/samples") { SkinSectionHeader(stringResource(R.string.skin_gallery_samples)) }
        items(samples, key = { "gallery/sample/${it.skin.id}" }) { sample ->
            GalleryRow(
                name = sample.skin.name,
                by = byLine(sample.skin.author, sample.skin.version),
                description = sample.description,
                preview = sample.preview,
                state = if (installed.any { it.id == sample.skin.id }) OnlineSkinState.INSTALLED else OnlineSkinState.AVAILABLE,
                installing = busy == sample.skin.id,
                enabled = busy == null,
                onInstall = { viewModel.install(sample) },
            )
        }
        item(key = "gallery/online") {
            SkinSectionHeader(stringResource(R.string.skin_gallery_online)) {
                if (online is OnlineList.Ready) {
                    IconButton(onClick = viewModel::browse) {
                        Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.skin_gallery_check))
                    }
                }
            }
        }
        when (val list = online) {
            OnlineList.Closed -> item(key = "gallery/browse") {
                ListItem(
                    modifier = Modifier.fillMaxWidth().clickable(onClick = viewModel::browse),
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background),
                    headlineContent = { Text(stringResource(R.string.skin_gallery_browse)) },
                    supportingContent = { Text(stringResource(R.string.skin_gallery_browse_sub)) },
                )
            }
            OnlineList.Loading -> item(key = "gallery/loading") {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ExpressiveInlineLoadingIndicator()
                    Text(stringResource(R.string.skin_gallery_loading), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            OnlineList.Offline -> item(key = "gallery/offline") {
                GalleryProblem(stringResource(R.string.skin_gallery_offline), viewModel::browse)
            }
            OnlineList.Failed -> item(key = "gallery/failed") {
                GalleryProblem(stringResource(R.string.skin_gallery_failed), viewModel::browse)
            }
            is OnlineList.Ready -> {
                if (list.skins.isEmpty()) {
                    item(key = "gallery/empty") {
                        Text(
                            stringResource(R.string.skin_gallery_empty),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
                items(list.skins.sortedByDescending { states[it.id].isUpdate }, key = { "gallery/skin/${it.id}" }) { skin ->
                    val preview by produceState<ByteArray?>(null, skin.preview) { value = viewModel.preview(skin) }
                    val state = states[skin.id]
                    GalleryRow(
                        name = skin.name,
                        by = byLine(skin.author, skin.version),
                        description = skin.description,
                        preview = preview,
                        state = state,
                        installing = busy == skin.id,
                        enabled = busy == null,
                        onInstall = {
                            if (state == OnlineSkinState.UPDATE_OVER_EDITS) overEdits = skin else viewModel.install(skin, state.isUpdate)
                        },
                    )
                }
            }
        }
    }
}

@Composable
internal fun SkinSectionHeader(title: String, action: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 16.dp, top = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.semantics { heading() },
        )
        action()
    }
}

private val OnlineSkinState?.isUpdate get() = this == OnlineSkinState.UPDATE || this == OnlineSkinState.UPDATE_OVER_EDITS

private fun byLine(author: String?, version: String?) = listOfNotNull(author, version?.let { "v$it" }).joinToString(" · ")

/** [preview] is anything Coil can draw; [state] is null until it is known, and then the row has no button. */
@Composable
private fun GalleryRow(
    name: String,
    by: String,
    description: String?,
    preview: Any?,
    state: OnlineSkinState?,
    installing: Boolean,
    enabled: Boolean,
    onInstall: () -> Unit,
) {
    ListItem(
        modifier = Modifier.fillMaxWidth(),
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background),
        leadingContent = {
            AsyncImage(
                model = preview,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(width = 56.dp, height = 96.dp)
                    .clip(SkinCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            )
        },
        headlineContent = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Column {
                Text(by, maxLines = 1, overflow = TextOverflow.Ellipsis)
                description?.let { Text(it, maxLines = 3, overflow = TextOverflow.Ellipsis) }
            }
        },
        trailingContent = {
            when {
                installing -> Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { ExpressiveInlineLoadingIndicator() }
                state == OnlineSkinState.INSTALLED -> GalleryNote(stringResource(R.string.skin_gallery_installed))
                state == OnlineSkinState.NEEDS_NEWER_APP -> GalleryNote(stringResource(R.string.skin_gallery_needs_newer))
                state != null -> {
                    val label = stringResource(if (state.isUpdate) R.string.update else R.string.skin_gallery_get)
                    FilledTonalButton(
                        onClick = onInstall,
                        enabled = enabled,
                        modifier = Modifier.semantics { contentDescription = "$label, $name" },
                    ) { Text(label) }
                }
            }
        },
    )
}

@Composable
private fun GalleryNote(text: String) = Text(
    text,
    style = MaterialTheme.typography.labelMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    textAlign = TextAlign.End,
    modifier = Modifier.widthIn(max = 96.dp),
)

@Composable
private fun GalleryProblem(text: String, onRetry: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        TextButton(onClick = onRetry) { Text(stringResource(R.string.feed_retry)) }
    }
}
