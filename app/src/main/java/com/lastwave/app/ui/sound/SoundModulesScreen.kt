package com.lastwave.app.ui.sound

import com.lastwave.app.ui.skin.MarketSegment
import com.lastwave.app.ui.skin.SkinSectionHeader
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.graphics.Color
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import com.lastwave.app.ui.theme.ThemedIconButton as IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import com.lastwave.app.ui.theme.ThemedTextButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.R
import com.lastwave.app.data.skin.OnlineSkin
import com.lastwave.app.data.skin.OnlineSkins
import com.lastwave.app.data.skin.OnlineSkinState
import com.lastwave.app.data.sound.SoundSpec
import com.lastwave.app.ui.player.MiniPlayerAwareSnackbarHost
import com.lastwave.app.ui.skin.AddPluginButton
import com.lastwave.app.ui.skin.GalleryButton
import com.lastwave.app.ui.skin.GalleryRow
import com.lastwave.app.ui.skin.GithubDialogs
import com.lastwave.app.ui.skin.MarketplaceTopBar
import com.lastwave.app.ui.skin.OnlineList
import com.lastwave.app.ui.skin.OnlineWords
import com.lastwave.app.ui.skin.PluginLogo
import com.lastwave.app.ui.skin.PluginRefreshBox
import com.lastwave.app.ui.skin.PluginSheet
import com.lastwave.app.ui.skin.SkinAlertDialog
import com.lastwave.app.ui.skin.byLine
import com.lastwave.app.ui.skin.isUpdate
import com.lastwave.app.ui.skin.onlineHeader
import com.lastwave.app.ui.skin.onlinePicture

/** Settings > Sound modules: pick the one that is on, add or delete one. */
@Composable
fun SoundModulesScreen(onBack: () -> Unit, tabs: @Composable () -> Unit, viewModel: SoundModulesViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val installed by viewModel.installed.collectAsStateWithLifecycle()
    val active by viewModel.active.collectAsStateWithLifecycle()
    val trouble by viewModel.trouble.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val trying by viewModel.trying.collectAsStateWithLifecycle()
    val market = viewModel.market
    val online by market.online.collectAsStateWithLifecycle()
    val refreshing by market.refreshing.collectAsStateWithLifecycle()
    val states by viewModel.states.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var pendingDelete by remember { mutableStateOf<SoundSpec?>(null) }
    var linking by rememberSaveable { mutableStateOf(false) }
    var looking by rememberSaveable { mutableStateOf<String?>(null) }

    // "*/*": file providers rarely know .json; the parser checks the contents.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.import(uri)
    }

    LaunchedEffect(notice) {
        val message = when (val n = notice ?: return@LaunchedEffect) {
            is SoundModulesViewModel.Notice.Installed -> context.getString(R.string.sound_installed, n.name).takeIf { n.version == null }
                ?: context.getString(R.string.skin_gallery_now_at, n.name, n.version)
            is SoundModulesViewModel.Notice.Failed -> n.reason?.let { context.getString(R.string.sound_import_failed_reason, it) }
                ?: context.getString(R.string.sound_import_failed)
            is SoundModulesViewModel.Notice.RepoAdded -> context.getString(R.string.plugin_repo_added, n.count)
            SoundModulesViewModel.Notice.RefreshFailed -> context.getString(R.string.plugin_refresh_failed)
        }
        // The sheet covers the snackbar.
        if (looking != null) Toast.makeText(context, message, Toast.LENGTH_SHORT).show() else snackbar.showSnackbar(message)
        // After, not before: clearing restarts this effect, which would take the message down at once.
        viewModel.clearNotice()
    }

    pendingDelete?.let { sound ->
        SkinAlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.skin_delete_title, sound.name)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.delete(sound.id)
                    pendingDelete = null
                }) { Text(stringResource(R.string.skin_delete)) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.common_cancel)) } },
        )
    }

    GithubDialogs(market, asking = linking, onAsked = { linking = false }, onLink = { viewModel.openLink(it) }, onPick = { viewModel.pick(it) })

    @Composable
    fun Button(sound: OnlineSkin) = GalleryButton(
        name = sound.name,
        state = states[sound.id],
        installing = busy == sound.id,
        enabled = busy == null,
        onInstall = { viewModel.install(sound, states[sound.id].isUpdate) },
    )

    (online as? OnlineList.Ready)?.skins?.firstOrNull { it.id == looking }?.let { sound ->
        val logo = onlinePicture(market, sound.logo ?: sound.preview)
        PluginSheet(
            sound,
            market,
            images = sound.images,
            logo = { PluginLogo(logo, sound.name) },
            note = if (trying == sound.id) stringResource(R.string.plugin_try_hint) else null,
            onDismiss = {
                looking = null
                viewModel.stopTrying()
            },
        ) {
            if (states[sound.id] == OnlineSkinState.AVAILABLE) {
                if (trying == sound.id) {
                    TextButton(onClick = { viewModel.stopTrying() }) { Text(stringResource(R.string.plugin_try_stop)) }
                } else {
                    TextButton(onClick = { viewModel.tryOut(sound) }, enabled = busy == null) { Text(stringResource(R.string.plugin_try)) }
                }
            }
            Button(sound)
        }
    }

    Scaffold(
        topBar = {
            MarketplaceTopBar(onBack, tabs) {
                AddPluginButton(
                    stringResource(R.string.sound_import),
                    busy = busy == "",
                    onFile = { picker.launch(arrayOf("application/zip", "*/*")) },
                    onLink = { linking = true },
                )
            }
        },
        snackbarHost = { MiniPlayerAwareSnackbarHost(snackbar) },
    ) { padding ->
        PluginRefreshBox(refreshing, viewModel::refresh, Modifier.fillMaxSize().padding(padding)) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
            ) {
                item(key = "header/installed") { SkinSectionHeader(stringResource(R.string.skin_gallery_installed_section)) }
                item(key = "off") {
                    MarketSegment(0, installed.size + 1) {
                        SoundRow(stringResource(R.string.sound_off), stringResource(R.string.sound_off_sub), active == null || trying != null, { viewModel.turnOn(null) })
                    }
                }
                itemsIndexed(installed, key = { _, sound -> "sound/${sound.id}" }) { index, sound ->
                    MarketSegment(index + 1, installed.size + 1) {
                        val on = active?.takeIf { it.id == sound.id && trying == null }
                        Column(Modifier.fillMaxWidth()) {
                            SoundRow(
                                title = sound.name,
                                subtitle = listOfNotNull(
                                    sound.about,
                                    listOfNotNull(sound.author, sound.version?.let { "v$it" }).joinToString(" · ").ifEmpty { null },
                                ).joinToString("\n").ifEmpty { null },
                                logo = { PluginLogo(viewModel.logoOf(sound.id), sound.name) },
                                selected = on != null,
                                onSelect = { if (on == null) viewModel.turnOn(sound.id) },
                                onDelete = { pendingDelete = sound },
                            )
                            if (on != null) {
                                trouble?.let {
                                    Text(
                                        stringResource(
                                            when (it) {
                                                SoundModulesViewModel.Trouble.BYPASSED -> R.string.sound_bypassed
                                                SoundModulesViewModel.Trouble.OVERLOADED -> R.string.sound_overloaded
                                            },
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                onlineHeader(online, refreshing, SoundWords, viewModel::refresh)
                // Updates first, then New / Popular by downloads.
                val listed = (online as? OnlineList.Ready)?.skins.orEmpty()
                val updates = listed.filter { states[it.id].isUpdate }
                val (newSounds, popularSounds) = OnlineSkins.splitNewAndPopular(listed.filterNot { states[it.id].isUpdate })
                if (newSounds.isNotEmpty()) {
                    if (updates.isNotEmpty()) {
                        itemsIndexed(updates, key = { _, sound -> "online/sound/update/${sound.id}" }) { index, sound ->
                            MarketSegment(index, updates.size) {
                                OnlineSoundRow(sound, market, { looking = sound.id }) { Button(sound) }
                            }
                        }
                    }
                    item(key = "online/sounds/new") {
                        SkinSectionHeader(stringResource(R.string.skin_gallery_new))
                    }
                    itemsIndexed(newSounds, key = { _, sound -> "online/sound/new/${sound.id}" }) { index, sound ->
                        MarketSegment(index, newSounds.size) {
                            OnlineSoundRow(sound, market, { looking = sound.id }) { Button(sound) }
                        }
                    }
                    if (popularSounds.isNotEmpty()) {
                        item(key = "online/sounds/popular") {
                            SkinSectionHeader(stringResource(R.string.skin_gallery_popular))
                        }
                    }
                    itemsIndexed(popularSounds, key = { _, sound -> "online/sound/${sound.id}" }) { index, sound ->
                        MarketSegment(index, popularSounds.size) {
                            OnlineSoundRow(sound, market, { looking = sound.id }) { Button(sound) }
                        }
                    }
                } else {
                    val flat = updates + popularSounds
                    itemsIndexed(flat, key = { _, sound -> "online/sound/${sound.id}" }) { index, sound ->
                        MarketSegment(index, flat.size) {
                            OnlineSoundRow(sound, market, { looking = sound.id }) { Button(sound) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OnlineSoundRow(
    sound: OnlineSkin,
    market: com.lastwave.app.ui.skin.PluginMarket,
    onOpen: () -> Unit,
    action: @Composable () -> Unit,
) {
    val logo = onlinePicture(market, sound.logo ?: sound.preview)
    GalleryRow(
        name = sound.name,
        by = byLine(sound.author, sound.version, sound.downloads),
        description = sound.description,
        preview = null,
        onOpen = onOpen,
        picture = { PluginLogo(logo, sound.name) },
        button = action,
    )
}

private val SoundWords = OnlineWords(
    check = R.string.sound_check,
    loading = R.string.sound_loading,
    offline = R.string.sound_offline,
    failed = R.string.sound_failed,
    empty = R.string.sound_none,
)

@Composable
private fun SoundRow(
    title: String,
    subtitle: String?,
    selected: Boolean,
    onSelect: () -> Unit,
    onDelete: (() -> Unit)? = null,
    logo: (@Composable () -> Unit)? = null,
) {
    ListItem(
        modifier = Modifier.fillMaxWidth().selectable(selected = selected, role = Role.RadioButton, onClick = onSelect),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = selected, onClick = null)
                logo?.invoke()
            }
        },
        headlineContent = { Text(title) },
        supportingContent = subtitle?.let { text -> @Composable { Text(text) } },
        trailingContent = onDelete?.let { delete ->
            @Composable {
                IconButton(onClick = delete) { Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.skin_delete)) }
            }
        },
    )
}
