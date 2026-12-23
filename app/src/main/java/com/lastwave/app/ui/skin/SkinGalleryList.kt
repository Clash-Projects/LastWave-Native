package com.lastwave.app.ui.skin

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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
import com.lastwave.app.data.skin.OnlineSkinVersion
import com.lastwave.app.data.skin.Skin
import com.lastwave.app.ui.common.ExpressiveInlineLoadingIndicator
import com.lastwave.app.ui.skin.SkinAlertDialog as AlertDialog
import com.lastwave.app.ui.skin.SkinGalleryViewModel.OnlineList

/** Sections for the Skins page's own list: [updates] goes on top, [offers] at the end. */
internal class SkinGallerySections(val updates: LazyListScope.() -> Unit, val offers: LazyListScope.() -> Unit)

/** The updates, the bundled and the online skins. */
@Composable
internal fun skinGallery(
    installed: List<Skin>,
    snackbar: SnackbarHostState,
    viewModel: SkinGalleryViewModel = hiltViewModel(),
): SkinGallerySections {
    val context = LocalContext.current
    val samples by viewModel.samples.collectAsStateWithLifecycle()
    val online by viewModel.online.collectAsStateWithLifecycle()
    val states by viewModel.states.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    // A skin whose update would undo the user's edits: its name, and what to do on a yes.
    var overEdits by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    var versionsOf by remember { mutableStateOf<OnlineSkin?>(null) }

    LaunchedEffect(notice) {
        val message = when (val n = notice ?: return@LaunchedEffect) {
            is SkinGalleryViewModel.Notice.Installed ->
                n.version?.let { context.getString(R.string.skin_gallery_now_at, n.name, it) } ?: context.getString(R.string.skin_installed, n.name)
            is SkinGalleryViewModel.Notice.AllUpdated ->
                if (n.failed == 0) context.resources.getQuantityString(R.plurals.skin_gallery_all_updated, n.done, n.done)
                else context.getString(R.string.skin_gallery_some_updated, n.done, n.failed)
            is SkinGalleryViewModel.Notice.Failed -> n.reason?.let { context.getString(R.string.skin_import_failed_reason, it) }
                ?: context.getString(R.string.skin_gallery_install_failed)
        }
        snackbar.showSnackbar(message)
        viewModel.clearNotice()
    }

    overEdits?.let { (name, update) ->
        AlertDialog(
            onDismissRequest = { overEdits = null },
            title = { Text(stringResource(R.string.skin_gallery_over_edits_title, name)) },
            text = { Text(stringResource(R.string.skin_gallery_over_edits_text)) },
            confirmButton = {
                TextButton(onClick = {
                    overEdits = null
                    update()
                }) { Text(stringResource(R.string.update)) }
            },
            dismissButton = { TextButton(onClick = { overEdits = null }) { Text(stringResource(R.string.common_cancel)) } },
        )
    }

    versionsOf?.let { skin ->
        SkinVersionsDialog(
            skin,
            current = installed.firstOrNull { it.id == skin.id }?.version,
            onPick = { past ->
                versionsOf = null
                if (past == null) viewModel.install(skin, update = true) else viewModel.goBack(skin, past)
            },
            onDismiss = { versionsOf = null },
        )
    }

    val listed = (online as? OnlineList.Ready)?.skins.orEmpty()
    val outdated = listed.filter { states[it.id].isUpdate }
    // Left out of "update all": the user is asked about each skin they changed.
    val safe = outdated.filter { states[it.id] == OnlineSkinState.UPDATE }

    @Composable
    fun OnlineRow(skin: OnlineSkin) {
        val preview by produceState<ByteArray?>(null, skin.preview) { value = viewModel.preview(skin) }
        val state = states[skin.id]
        val have = installed.firstOrNull { it.id == skin.id }?.version
        GalleryRow(
            name = skin.name,
            by = if (state.isUpdate && have != null) stringResource(R.string.skin_gallery_from_to, have, skin.version) else byLine(skin.author, skin.version),
            description = skin.description,
            preview = preview,
            state = state,
            installing = busy == skin.id,
            enabled = busy == null,
            onVersions = { versionsOf = skin }.takeIf { skin.older.isNotEmpty() && have != null },
            onInstall = {
                val install = { viewModel.install(skin, state.isUpdate) }
                if (state == OnlineSkinState.UPDATE_OVER_EDITS) overEdits = skin.name to install else install()
            },
        )
    }

    return SkinGallerySections(updates = {
        if (outdated.isNotEmpty()) {
            item(key = "updates") {
                SkinSectionHeader(pluralStringResource(R.plurals.skin_gallery_updates, outdated.size, outdated.size)) {
                    if (safe.isNotEmpty()) {
                        TextButton(onClick = { viewModel.updateAll(safe) }, enabled = busy == null) {
                            Text(stringResource(R.string.skin_gallery_update_all))
                        }
                    }
                }
            }
            items(outdated, key = { "update/${it.id}" }) { OnlineRow(it) }
        }
    }, offers = {
        item(key = "gallery/samples") { SkinSectionHeader(stringResource(R.string.skin_gallery_samples)) }
        items(samples, key = { "gallery/sample/${it.skin.id}" }) { sample ->
            val state = viewModel.stateOf(sample, installed)
            GalleryRow(
                name = sample.skin.name,
                by = byLine(sample.skin.author, sample.skin.version),
                description = sample.description,
                preview = sample.preview,
                state = state,
                installing = busy == sample.skin.id,
                enabled = busy == null,
                onInstall = {
                    if (state.isUpdate) overEdits = sample.skin.name to { viewModel.install(sample, update = true) }
                    else viewModel.install(sample, update = false)
                },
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
                val rest = list.skins.filterNot { states[it.id].isUpdate }
                if (list.skins.isEmpty()) {
                    item(key = "gallery/empty") {
                        Text(
                            stringResource(R.string.skin_gallery_empty),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
                items(rest, key = { "gallery/skin/${it.id}" }) { OnlineRow(it) }
            }
        }
    })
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

/** Every version that can be put on, newest first. [onPick] gets null for the newest. */
@Composable
private fun SkinVersionsDialog(skin: OnlineSkin, current: String?, onPick: (OnlineSkinVersion?) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.skin_gallery_versions_title, skin.name)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.skin_gallery_versions_text))
                (listOf<OnlineSkinVersion?>(null) + skin.older).forEach { past ->
                    val version = past?.version ?: skin.version
                    val on = version == current
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(selected = on, role = Role.RadioButton) { if (on) onDismiss() else onPick(past) },
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = on, onClick = null)
                        Text(if (past == null) stringResource(R.string.skin_gallery_version_newest, version) else "v$version")
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
}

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
    onVersions: (() -> Unit)? = null,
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
                state == OnlineSkinState.INSTALLED && onVersions != null -> {
                    val label = stringResource(R.string.skin_gallery_versions)
                    TextButton(onClick = onVersions, enabled = enabled, modifier = Modifier.semantics { contentDescription = "$label, $name" }) { Text(label) }
                }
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
