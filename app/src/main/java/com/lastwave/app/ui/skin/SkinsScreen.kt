package com.lastwave.app.ui.skin

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import com.lastwave.app.ui.skin.SkinAlertDialog as AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.lastwave.app.R
import com.lastwave.app.data.skin.Skin
import com.lastwave.app.data.skin.SkinPart
import com.lastwave.app.ui.player.MiniPlayerAwareSnackbarHost
import com.lastwave.app.ui.theme.LocalIsDarkTheme

/** Settings → Skins: import a skin zip, pick which one is on, remove one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SkinsScreen(
    onBack: () -> Unit,
    onEdit: (String) -> Unit,
    viewModel: SkinsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val installed by viewModel.installed.collectAsStateWithLifecycle()
    val active by viewModel.active.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var pendingDelete by remember { mutableStateOf<Skin?>(null) }

    // Saved: the app can be closed while the picture picker is in front of it.
    var settingsOpen by rememberSaveable { mutableStateOf<String?>(null) }
    installed.firstOrNull { it.id == settingsOpen && it.settings.isNotEmpty() }?.let { skin ->
        SkinSettingsSheet(skin, viewModel, onDismiss = { settingsOpen = null })
    }

    var wearing by remember { mutableStateOf<Skin?>(null) }
    wearing?.let { skin -> SkinWearSheet(skin, active, onWear = { viewModel.wear(skin.id, it) }, onDismiss = { wearing = null }) }
    var part by remember { mutableStateOf<SkinPart?>(null) }
    part?.let { SkinPartSheet(it, active, installed, onWear = { id -> viewModel.wear(id, setOf(it)) }, onDismiss = { part = null }) }

    var newName by remember { mutableStateOf<String?>(null) }
    newName?.let { name ->
        AlertDialog(
            onDismissRequest = { newName = null },
            title = { Text(stringResource(R.string.skin_new)) },
            text = {
                OutlinedTextField(name, { newName = it.take(48) }, singleLine = true, label = { Text(stringResource(R.string.skin_name)) })
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    newName = null
                    viewModel.create(name.trim(), onEdit)
                }) { Text(stringResource(R.string.common_create)) }
            },
            dismissButton = { TextButton(onClick = { newName = null }) { Text(stringResource(R.string.common_cancel)) } },
        )
    }

    // "*/*": file providers often report a .zip as octet-stream; the store checks the contents.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.import(uri)
    }

    LaunchedEffect(notice) {
        val message = when (val n = notice ?: return@LaunchedEffect) {
            is SkinsViewModel.ImportNotice.Installed -> context.getString(R.string.skin_installed, n.name)
            is SkinsViewModel.ImportNotice.Failed -> n.reason?.let { context.getString(R.string.skin_import_failed_reason, it) }
                ?: context.getString(R.string.skin_import_failed)
            SkinsViewModel.ImportNotice.PictureFailed -> {
                // The settings sheet covers the snackbar.
                Toast.makeText(context, R.string.skin_set_picture_failed, Toast.LENGTH_SHORT).show()
                viewModel.clearNotice()
                return@LaunchedEffect
            }
            SkinsViewModel.ImportNotice.TurnedOffAfterCrashes -> context.getString(R.string.skin_turned_off_after_crashes)
        }
        snackbar.showSnackbar(message)
        // After, not before: clearing restarts this effect, which would take the message down at once.
        viewModel.clearNotice()
    }

    pendingDelete?.let { skin ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.skin_delete_title, skin.name)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.delete(skin.id)
                    pendingDelete = null
                }) { Text(stringResource(R.string.skin_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.common_cancel)) }
            },
        )
    }

    var linking by rememberSaveable { mutableStateOf(false) }
    val galleryViewModel: SkinGalleryViewModel = hiltViewModel()
    val gallery = skinGallery(installed, snackbar, linking, onLinked = { linking = false }, viewModel = galleryViewModel)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.skin_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null)
                    }
                },
                actions = {
                    IconButton(onClick = { newName = "" }) {
                        Icon(Icons.Rounded.Brush, contentDescription = stringResource(R.string.skin_new))
                    }
                    AddPluginButton(
                        stringResource(R.string.skin_import),
                        busy = busy || gallery.busy,
                        onFile = { picker.launch(arrayOf("application/zip", "*/*")) },
                        onLink = { linking = true },
                    )
                },
            )
        },
        snackbarHost = { MiniPlayerAwareSnackbarHost(snackbar) },
    ) { padding ->
        PluginRefreshBox(gallery.refreshing, galleryViewModel::refresh, Modifier.fillMaxSize().padding(padding)) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
            ) {
                gallery.updates(this)
                if (installed.isNotEmpty()) skinParts(active) { part = it }
                item(key = "header/installed") { SkinSectionHeader(stringResource(R.string.skin_gallery_installed_section)) }
                item(key = "default") {
                    SkinRow(
                        title = stringResource(R.string.skin_default),
                        subtitle = stringResource(R.string.skin_default_sub),
                        selected = active.isEmpty,
                        onSelect = { viewModel.wear(null) },
                    )
                }
                items(installed, key = { it.id }) { skin ->
                    val worn = active.partsOf(skin.id)
                    SkinRow(
                        title = skin.name,
                        subtitle = listOfNotNull(
                            skin.author,
                            skin.version?.let { "v$it" },
                            // Said only when it is part of the app: a full skin needs no words.
                            if (worn.size in 1 until SkinPart.entries.size) worn.map { stringResource(it.label) }.joinToString(", ") else null,
                        ).joinToString(" · ").ifEmpty { null },
                        about = skin.description,
                        selected = worn.isNotEmpty(),
                        onSelect = { wearing = skin },
                        skin = skin,
                        onEdit = { onEdit(skin.id) },
                        onDelete = { pendingDelete = skin },
                    )
                    if (worn.isNotEmpty()) {
                        if (skin.settings.isNotEmpty()) {
                            ListItem(
                                modifier = Modifier.fillMaxWidth().clickable { settingsOpen = skin.id }.padding(start = 40.dp),
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background),
                                headlineContent = { Text(stringResource(R.string.skin_set_title)) },
                                trailingContent = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
                            )
                        }
                        skin.options.forEach { option ->
                            val toggle = { on: Boolean -> viewModel.setOption(skin.id, option.id, on); Unit }
                            ListItem(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .toggleable(value = option.on, role = Role.Switch, onValueChange = toggle)
                                    .padding(start = 40.dp),
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background),
                                headlineContent = { Text(option.name) },
                                trailingContent = { Switch(checked = option.on, onCheckedChange = null) },
                            )
                        }
                        SkinCodeRow(skin)
                        if (SkinPart.PLAYER in worn) SkinPlayersRow(skin)
                    }
                }
                if (installed.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            stringResource(R.string.skin_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
                gallery.offers(this)
            }
        }
    }
}

@Composable
private fun SkinRow(
    title: String,
    subtitle: String?,
    selected: Boolean,
    onSelect: () -> Unit,
    about: String? = null,
    skin: Skin? = null,
    onEdit: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
) {
    ListItem(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onSelect),
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background),
        leadingContent = { RadioButton(selected = selected, onClick = onSelect) },
        headlineContent = { Text(title) },
        supportingContent = if (subtitle == null && about == null) {
            null
        } else {
            @Composable {
                Column {
                    subtitle?.let { Text(it) }
                    about?.let { Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                }
            }
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                skin?.let {
                    val preview = remember(it) { it.file(it.preview) }
                    if (preview != null) {
                        AsyncImage(preview, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(48.dp).clip(SkinCornerShape(8.dp)))
                    } else {
                        SkinSwatch(it)
                    }
                }
                onEdit?.let {
                    IconButton(onClick = it) { Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.skin_edit)) }
                }
                onDelete?.let {
                    IconButton(onClick = it) {
                        Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.skin_delete))
                    }
                }
            }
        },
    )
}

/** The skin's background and accent for the current mode, so skins can be told apart at a glance. */
@Composable
private fun SkinSwatch(skin: Skin) {
    val colors = if (LocalIsDarkTheme.current) skin.theme.dark else skin.theme.light
    val swatch = listOfNotNull(colors.background, colors.accent ?: skin.player?.accent).map { it.toColor() }
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        swatch.forEach { color ->
            Box(
                Modifier
                    .size(20.dp)
                    .background(color, CircleShape)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
            )
        }
    }
}
