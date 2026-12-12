package com.lastwave.app.data.themeplugin

import android.content.Context
import android.net.Uri
import android.util.Log
import com.lastwave.app.data.local.ThemePreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages community & local theme/Liquid Glass plugins safely without executing JS.
 * Fetches the official Clash-Projects/lastwave-plugins registry and adapts theme
 * manifests/stylesheets into native Material 3 + Liquid Glass optical tokens.
 */
@Singleton
class ThemePluginRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val themePreferences: ThemePreferences,
) {
    private val _storePlugins = MutableStateFlow<List<StoreRegistryPluginItem>>(emptyList())
    val storePlugins: StateFlow<List<StoreRegistryPluginItem>> = _storePlugins.asStateFlow()

    private val _storeLoading = MutableStateFlow(false)
    val storeLoading: StateFlow<Boolean> = _storeLoading.asStateFlow()

    private val _storeError = MutableStateFlow<String?>(null)
    val storeError: StateFlow<String?> = _storeError.asStateFlow()

    suspend fun refreshStore(force: Boolean = false) {
        if (!force && _storePlugins.value.isNotEmpty()) return
        _storeLoading.value = true
        _storeError.value = null
        try {
            val raw = withContext(Dispatchers.IO) { fetchText(REGISTRY_URL, maxBytes = 1024 * 1024) }
            val parsed = ThemePluginParser.parseRegistryOrThrow(raw)
            _storePlugins.value = parsed
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Failed to fetch lastwave-plugins registry", e)
            _storeError.value = e.message ?: "Unable to reach plugin registry"
        } finally {
            _storeLoading.value = false
        }
    }

    suspend fun installFromStore(
        item: StoreRegistryPluginItem,
        activateImmediately: Boolean = true,
    ): Result<InstalledThemePlugin> = runCatching {
        val baseUrl = resolveStoreBaseUrl(item)
        val manifestText = withContext(Dispatchers.IO) {
            fetchText("$baseUrl/manifest.json", maxBytes = 512 * 1024)
        }
        val entryName = ThemePluginParser.extractManifestEntryPath(manifestText)
            ?: item.entry?.trimStart('/')?.takeIf { it.isNotEmpty() }
        val entryText = if (!entryName.isNullOrBlank()) {
            withContext(Dispatchers.IO) {
                fetchText("$baseUrl/$entryName", maxBytes = 512 * 1024)
            }
        } else null

        val plugin = ThemePluginParser.parseManifestAndEntry(
            manifestJson = manifestText,
            entryContent = entryText,
            sourceKind = InstalledThemePlugin.SOURCE_STORE,
            fallbackItem = item,
        ) ?: ThemePluginParser.fromRegistryOnly(item, InstalledThemePlugin.SOURCE_STORE)

        saveAndMaybeActivate(plugin, activateImmediately)
        plugin
    }

    suspend fun importFromUri(
        uri: Uri,
        activateImmediately: Boolean = true,
    ): Result<InstalledThemePlugin> = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
                ThemePluginParser.readBoundedBytes(stream, 2 * 1024 * 1024)
            } ?: error("Plugin file is unreadable or exceeds 2 MB limit")

            val plugin = if (bytes.size >= 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
                ThemePluginParser.parseZipBundle(bytes, InstalledThemePlugin.SOURCE_LOCAL)
            } else {
                ThemePluginParser.parseSingleJsonFile(
                    bytes.toString(Charsets.UTF_8),
                    InstalledThemePlugin.SOURCE_LOCAL,
                )
            } ?: error("Unsupported or invalid theme plugin file")

            saveAndMaybeActivate(plugin, activateImmediately)
            plugin
        }
    }

    suspend fun activatePlugin(pluginId: String, variantId: String? = null) {
        val plugins = availablePlugins()
        val target = plugins.firstOrNull { it.id == pluginId } ?: return
        val chosenVariant = variantId ?: target.variants.firstOrNull()?.id
        themePreferences.setActiveThemePlugin(target.id, chosenVariant)
        if (target.tokens.prefersLiquidGlass || target.id == ThemePluginParser.APPLE_LIQUID_GLASS_ID) {
            themePreferences.setLiquidGlass(true)
            themePreferences.syncGlassStyleFromPlugin(target.resolvedStyle(chosenVariant, com.lastwave.app.ui.theme.LiquidGlassStyle.REGULAR))
        }
    }

    suspend fun selectVariant(pluginId: String, variantId: String) {
        val target = availablePlugins().firstOrNull { it.id == pluginId } ?: return
        themePreferences.setActiveThemePlugin(target.id, variantId)
        val prefs = themePreferences.prefs.first()
        if (target.tokens.prefersLiquidGlass || prefs.liquidGlass) {
            themePreferences.syncGlassStyleFromPlugin(target.resolvedStyle(variantId, prefs.liquidGlassStyle))
        }
    }

    suspend fun deactivatePlugin() {
        themePreferences.setActiveThemePlugin(null, null)
    }

    suspend fun removePlugin(pluginId: String) {
        if (pluginId == ThemePluginParser.APPLE_LIQUID_GLASS_ID) return
        themePreferences.removeInstalledThemePlugin(pluginId)
    }

    private suspend fun availablePlugins(): List<InstalledThemePlugin> {
        val stored = themePreferences.prefs.first().installedThemePlugins
        val builtIn = ThemePluginParser.builtInAppleLiquidGlassPlugin()
        return if (stored.any { it.id == builtIn.id }) stored else listOf(builtIn) + stored
    }

    private suspend fun saveAndMaybeActivate(plugin: InstalledThemePlugin, activateImmediately: Boolean) {
        themePreferences.upsertInstalledThemePlugin(plugin)
        if (activateImmediately) {
            val firstVariant = plugin.variants.firstOrNull()?.id
            themePreferences.setActiveThemePlugin(plugin.id, firstVariant)
            if (plugin.tokens.prefersLiquidGlass) {
                themePreferences.setLiquidGlass(true)
                themePreferences.setLiquidGlassStyle(plugin.resolvedStyle(firstVariant, com.lastwave.app.ui.theme.LiquidGlassStyle.REGULAR))
            }
        }
    }

    private fun resolveStoreBaseUrl(item: StoreRegistryPluginItem): String {
        if (item.source == "external" && !item.repo.isNullOrBlank() && !item.commit.isNullOrBlank()) {
            val sub = item.subpath?.trim('/')?.takeIf { it.isNotEmpty() }
            return if (sub != null) {
                "https://raw.githubusercontent.com/${item.repo}/${item.commit}/$sub"
            } else {
                "https://raw.githubusercontent.com/${item.repo}/${item.commit}"
            }
        }
        val rel = item.path?.trim('/')?.takeIf { it.isNotEmpty() }
            ?: "themes/${item.id}"
        return "https://raw.githubusercontent.com/Clash-Projects/lastwave-plugins/main/$rel"
    }

    private fun fetchText(url: String, maxBytes: Int): String {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json, text/css, text/plain, */*")
            .build()
        okHttpClient.newCall(request).execute().use { resp ->
            check(resp.isSuccessful) { "HTTP ${resp.code} fetching $url" }
            val body = resp.body ?: error("Empty response from $url")
            val bytes = body.byteStream().use {
                ThemePluginParser.readBoundedBytes(it, maxBytes)
            } ?: error("Response too large from $url")
            return bytes.toString(Charsets.UTF_8)
        }
    }

    private companion object {
        const val TAG = "ThemePluginRepository"
        const val REGISTRY_URL =
            "https://raw.githubusercontent.com/Clash-Projects/lastwave-plugins/main/registry.json"
    }
}
