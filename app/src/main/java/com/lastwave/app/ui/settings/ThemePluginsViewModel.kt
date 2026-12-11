package com.lastwave.app.ui.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lastwave.app.data.local.ThemePreferences
import com.lastwave.app.data.themeplugin.InstalledThemePlugin
import com.lastwave.app.data.themeplugin.StoreRegistryPluginItem
import com.lastwave.app.data.themeplugin.ThemePluginParser
import com.lastwave.app.data.themeplugin.ThemePluginRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ThemePluginsUiState(
    val installed: List<InstalledThemePlugin> = listOf(ThemePluginParser.builtInAppleLiquidGlassPlugin()),
    val activePluginId: String? = null,
    val activeVariantId: String? = null,
    val storePlugins: List<StoreRegistryPluginItem> = emptyList(),
    val storeLoading: Boolean = false,
    val storeError: String? = null,
    val busyId: String? = null,
    val importing: Boolean = false,
)

@HiltViewModel
class ThemePluginsViewModel @Inject constructor(
    private val repository: ThemePluginRepository,
    private val themePreferences: ThemePreferences,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val _busyId = MutableStateFlow<String?>(null)
    private val _importing = MutableStateFlow(false)
    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    val uiState: StateFlow<ThemePluginsUiState> = combine(
        themePreferences.prefs,
        repository.storePlugins,
        repository.storeLoading,
        repository.storeError,
        combine(_busyId, _importing) { b, i -> b to i },
    ) { prefs, store, loading, error, (busy, importing) ->
        val builtIn = ThemePluginParser.builtInAppleLiquidGlassPlugin()
        val installed = if (prefs.installedThemePlugins.any { it.id == builtIn.id }) {
            prefs.installedThemePlugins
        } else {
            listOf(builtIn) + prefs.installedThemePlugins
        }
        ThemePluginsUiState(
            installed = installed,
            activePluginId = prefs.activeThemePluginId,
            activeVariantId = prefs.activeThemeVariantId,
            storePlugins = store,
            storeLoading = loading,
            storeError = error,
            busyId = busy,
            importing = importing,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ThemePluginsUiState())

    init {
        viewModelScope.launch { repository.refreshStore(force = false) }
    }

    fun refreshStore() {
        viewModelScope.launch { repository.refreshStore(force = true) }
    }

    fun activate(pluginId: String, variantId: String? = null) {
        viewModelScope.launch {
            repository.activatePlugin(pluginId, variantId)
            _notice.value = "Applied theme plugin"
        }
    }

    fun selectVariant(pluginId: String, variantId: String) {
        viewModelScope.launch { repository.selectVariant(pluginId, variantId) }
    }

    fun deactivate() {
        viewModelScope.launch {
            repository.deactivatePlugin()
            _notice.value = "Restored default colors"
        }
    }

    fun remove(pluginId: String) {
        viewModelScope.launch {
            repository.removePlugin(pluginId)
            _notice.value = "Removed plugin"
        }
    }

    fun installFromStore(item: StoreRegistryPluginItem) {
        if (_busyId.value != null) return
        viewModelScope.launch {
            _busyId.value = item.id
            val result = repository.installFromStore(item, activateImmediately = true)
            _busyId.value = null
            _notice.value = result.fold(
                onSuccess = { "Installed & applied ${it.name}" },
                onFailure = { "Could not install ${item.name}: ${it.message ?: "error"}" },
            )
        }
    }

    fun importFromUri(uri: Uri) {
        if (_importing.value) return
        viewModelScope.launch {
            _importing.value = true
            val result = repository.importFromUri(uri, activateImmediately = true)
            _importing.value = false
            _notice.value = result.fold(
                onSuccess = { "Imported & applied ${it.name}" },
                onFailure = { it.message ?: "Invalid theme plugin file" },
            )
        }
    }

    fun clearNotice() {
        _notice.value = null
    }
}
