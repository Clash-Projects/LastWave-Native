package com.lastwave.app.ui.settings

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.themeplugin.InstalledThemePlugin
import com.lastwave.app.data.themeplugin.StoreRegistryPluginItem
import com.lastwave.app.data.themeplugin.ThemePluginParser
import com.lastwave.app.ui.common.ExpressiveInlineLoadingIndicator
import com.lastwave.app.ui.common.LiquidGlassCard

@Stable
internal class ThemePluginsController(
    val state: ThemePluginsUiState,
    val storeQuery: String,
    val onStoreQueryChange: (String) -> Unit,
    val onImportFile: () -> Unit,
    val onActivate: (String, String?) -> Unit,
    val onSelectVariant: (String, String) -> Unit,
    val onDeactivate: () -> Unit,
    val onRequestRemove: (InstalledThemePlugin) -> Unit,
    val onRefreshStore: () -> Unit,
    val onInstallFromStore: (StoreRegistryPluginItem) -> Unit,
)

@Composable
internal fun rememberThemePluginsController(
    viewModel: ThemePluginsViewModel = hiltViewModel(),
): ThemePluginsController {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var storeQuery by rememberSaveable { mutableStateOf("") }
    var pendingRemove by remember { mutableStateOf<InstalledThemePlugin?>(null) }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importFromUri(uri)
    }

    LaunchedEffect(notice) {
        notice?.let { msg ->
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            viewModel.clearNotice()
        }
    }

    pendingRemove?.let { plugin ->
        AlertDialog(
            onDismissRequest = { pendingRemove = null },
            title = { Text("Remove theme plugin?") },
            text = { Text("Remove \"${plugin.name}\" from installed theme plugins?") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.remove(plugin.id)
                        pendingRemove = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) {
                    Text("Remove")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemove = null }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }

    return ThemePluginsController(
        state = state,
        storeQuery = storeQuery,
        onStoreQueryChange = { storeQuery = it },
        onImportFile = { if (!state.importing) com.lastwave.app.ui.common.launchSafely(filePicker, arrayOf("*/*"), context) },
        onActivate = viewModel::activate,
        onSelectVariant = viewModel::selectVariant,
        onDeactivate = viewModel::deactivate,
        onRequestRemove = { pendingRemove = it },
        onRefreshStore = viewModel::refreshStore,
        onInstallFromStore = viewModel::installFromStore,
    )
}

internal fun LazyListScope.themePluginsItems(controller: ThemePluginsController) {
    val state = controller.state
    val activePlugin = state.activePluginId?.let { id ->
        state.installed.firstOrNull { it.id == id }
    }

    item(key = "tp_active_banner", contentType = "tp_banner") {
        LiquidGlassCard(
            enabled = true,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (activePlugin != null) Icons.Rounded.AutoAwesome else Icons.Rounded.Extension,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = activePlugin?.name ?: "Default Material / Artwork Theme",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = if (activePlugin != null) {
                            "Active plugin v${activePlugin.version}"
                        } else {
                            "Activate Apple Liquid Glass or install themes from lastwave-plugins"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (activePlugin != null) {
                    TextButton(onClick = controller.onDeactivate) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Reset")
                    }
                }
            }
            if (activePlugin != null && activePlugin.variants.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    activePlugin.variants.forEach { variant ->
                        val selected = (state.activeVariantId ?: activePlugin.variants.first().id) == variant.id
                        FilterChip(
                            selected = selected,
                            onClick = { controller.onSelectVariant(activePlugin.id, variant.id) },
                            leadingIcon = if (selected) {
                                { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null,
                            label = { Text(variant.name) },
                        )
                    }
                }
            }
        }
    }

    item(key = "tp_import_card", contentType = "tp_import") {
        Card(
            onClick = controller.onImportFile,
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.importing) {
                    ExpressiveInlineLoadingIndicator(size = 22.dp)
                } else {
                    Icon(Icons.Rounded.FileOpen, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Import theme plugin file",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Text(
                        text = "Pick manifest.json, palette JSON, or a .zip theme bundle",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                    )
                }
            }
        }
    }

    item(key = "tp_installed_label", contentType = "tp_label") {
        SectionLabel("Installed Theme Plugins (${state.installed.size})")
    }

    items(
        items = state.installed,
        key = { "tp_inst_${it.id}" },
        contentType = { "tp_installed_card" },
    ) { plugin ->
        InstalledThemePluginCard(
            plugin = plugin,
            isActive = state.activePluginId == plugin.id,
            activeVariantId = state.activeVariantId,
            onActivate = {
                controller.onActivate(plugin.id, state.activeVariantId?.takeIf { state.activePluginId == plugin.id })
            },
            onSelectVariant = { variantId -> controller.onSelectVariant(plugin.id, variantId) },
            onDeactivate = controller.onDeactivate,
            onRemove = { controller.onRequestRemove(plugin) },
        )
    }

    item(key = "tp_store_header", contentType = "tp_store_header") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                SectionLabel("Community Store (lastwave-plugins)")
                IconButton(onClick = controller.onRefreshStore, enabled = !state.storeLoading) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh store")
                }
            }

            OutlinedTextField(
                value = controller.storeQuery,
                onValueChange = controller.onStoreQueryChange,
                placeholder = { Text("Search themes & palettes...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    if (state.storeLoading && state.storePlugins.isEmpty()) {
        item(key = "tp_store_loading", contentType = "tp_loading") {
            Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                ExpressiveInlineLoadingIndicator(size = 28.dp)
            }
        }
    } else if (state.storeError != null && state.storePlugins.isEmpty()) {
        item(key = "tp_store_error", contentType = "tp_error") {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(16.dp).fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Store offline", fontWeight = FontWeight.Bold)
                        Text(
                            state.storeError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OutlinedButton(onClick = controller.onRefreshStore) { Text("Retry") }
                }
            }
        }
    } else {
        val query = controller.storeQuery.trim()
        val filtered = state.storePlugins.filter { item ->
            query.isBlank() ||
                item.name.contains(query, ignoreCase = true) ||
                item.description.contains(query, ignoreCase = true) ||
                item.tags.any { it.contains(query, ignoreCase = true) } ||
                item.author.name.contains(query, ignoreCase = true)
        }
        if (filtered.isEmpty()) {
            item(key = "tp_store_empty", contentType = "tp_empty") {
                Text(
                    "No matching themes found.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            items(
                items = filtered,
                key = { "tp_store_${it.id}" },
                contentType = { "tp_store_card" },
            ) { item ->
                val installedMatch = state.installed.firstOrNull { it.id == item.id }
                StoreThemePluginCard(
                    item = item,
                    isInstalled = installedMatch != null,
                    isActive = state.activePluginId == item.id,
                    isBusy = state.busyId == item.id,
                    onInstall = { controller.onInstallFromStore(item) },
                    onApply = { controller.onActivate(item.id, null) },
                )
            }
        }
    }
}

@Composable
private fun InstalledThemePluginCard(
    plugin: InstalledThemePlugin,
    isActive: Boolean,
    activeVariantId: String?,
    onActivate: () -> Unit,
    onSelectVariant: (String) -> Unit,
    onDeactivate: () -> Unit,
    onRemove: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isActive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
            else MaterialTheme.colorScheme.surfaceContainer,
        ),
        border = if (isActive) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                SwatchDots(plugin.swatch)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = plugin.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = buildString {
                            append("v${plugin.version}")
                            if (plugin.author.isNotBlank()) append(" • ${plugin.author}")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (plugin.id != ThemePluginParser.APPLE_LIQUID_GLASS_ID) {
                    IconButton(onClick = onRemove, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove plugin", modifier = Modifier.size(20.dp))
                    }
                }
                if (isActive) {
                    OutlinedButton(
                        onClick = onDeactivate,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) { Text("Active") }
                } else {
                    Button(
                        onClick = onActivate,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    ) { Text("Apply") }
                }
            }
            if (plugin.description.isNotBlank()) {
                Text(
                    text = plugin.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (isActive && plugin.variants.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    plugin.variants.forEach { v ->
                        val selected = (activeVariantId ?: plugin.variants.first().id) == v.id
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectVariant(v.id) },
                            label = { Text(v.name) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StoreThemePluginCard(
    item: StoreRegistryPluginItem,
    isInstalled: Boolean,
    isActive: Boolean,
    isBusy: Boolean,
    onInstall: () -> Unit,
    onApply: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                SwatchDots(item.swatch)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = buildString {
                            append("v${item.version}")
                            val auth = item.author.name.ifBlank { item.author.github }
                            if (auth.isNotBlank()) append(" • $auth")
                            if (item.variants.isNotEmpty()) append(" • ${item.variants.size} styles")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                when {
                    isBusy -> ExpressiveInlineLoadingIndicator(size = 24.dp)
                    isActive -> Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Text(
                            "Active",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                    isInstalled -> OutlinedButton(
                        onClick = onApply,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    ) { Text("Apply") }
                    else -> Button(
                        onClick = onInstall,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Install")
                    }
                }
            }
            if (item.description.isNotBlank()) {
                Text(
                    text = item.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SwatchDots(swatch: List<String>) {
    val colors = swatch.take(4).mapNotNull { raw ->
        val hex = ThemePluginParser.normalizeHex(raw) ?: return@mapNotNull null
        runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrNull()
    }
    if (colors.isEmpty()) {
        Box(
            Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
        )
        return
    }
    Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
        colors.forEach { col ->
            Surface(
                shape = CircleShape,
                color = col,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.size(20.dp),
            ) {}
        }
    }
}
