package com.lastwave.app.ui.companion

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lastwave.app.R
import com.lastwave.app.data.companion.CompanionClient
import com.lastwave.app.data.companion.CompanionCredentials
import com.lastwave.app.data.companion.CompanionCredentialsStore
import com.lastwave.app.data.companion.CompanionInvite
import com.lastwave.app.data.companion.CompanionLibrary
import com.lastwave.app.data.companion.CompanionRequestException
import com.lastwave.app.data.companion.CompanionSnapshot
import com.lastwave.app.data.companion.CompanionSuggestion
import com.lastwave.app.data.companion.CompanionTrack
import com.lastwave.app.playback.MusicPlayer
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject
import javax.net.ssl.SSLException

internal data class CompanionUiState(
    val loading: Boolean = true,
    val address: String? = null,
    val online: Boolean = false,
    val snapshot: CompanionSnapshot? = null,
    val results: List<CompanionTrack> = emptyList(),
    val searched: Boolean = false,
    val pairing: Boolean = false,
    val searching: Boolean = false,
    val commanding: Boolean = false,
    val syncingLibrary: Boolean = false,
    val librarySyncComplete: Boolean = false,
    val connectionError: Int? = null,
    val actionError: Int? = null,
)

@HiltViewModel
internal class CompanionViewModel @Inject constructor(
    @ApplicationContext context: Context,
    private val library: CompanionLibrary,
    private val musicPlayer: MusicPlayer,
) : ViewModel() {
    private val store = CompanionCredentialsStore(context)
    private var client: CompanionClient? = null
    private val snapshotLock = Mutex()
    private val _ui = MutableStateFlow(CompanionUiState())
    val ui = _ui.asStateFlow()
    val syncingPlayback = musicPlayer.desktop.syncing
    val playbackSyncEnabled = musicPlayer.desktop.enabled
    /** The desktop volume as the synced player knows it, ahead of this screen's own polling. Null while not synced. */
    val syncedVolume = musicPlayer.state
        .map { state -> state.appVolume.takeIf { state.isDesktopSync } }
        .distinctUntilChanged()

    init {
        viewModelScope.launch {
            val credentials = withContext(Dispatchers.IO) { store.load() }
            if (credentials != null) useCredentials(credentials)
            _ui.update { it.copy(loading = false) }
        }
    }

    private fun useCredentials(credentials: CompanionCredentials) {
        client = CompanionClient(credentials.endpoint, credentials.token)
        val endpoint = credentials.endpoint
        _ui.value = CompanionUiState(loading = false, address = "${endpoint.host}:${endpoint.port}")
    }

    fun pair(code: String) {
        if (_ui.value.loading || _ui.value.pairing || client != null) return
        val invite = runCatching { CompanionInvite.parse(code) }.getOrNull()
        if (invite == null) {
            _ui.update { it.copy(actionError = R.string.companion_invalid_code) }
            return
        }
        _ui.update { it.copy(pairing = true, actionError = null) }
        viewModelScope.launch {
            try {
                val credentials = CompanionClient(invite.endpoint).pair(invite.ticket)
                withContext(Dispatchers.IO) { store.save(credentials) }
                useCredentials(credentials)
                client?.let { refresh(it) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                val message = if (error is CompanionRequestException && error.status == 401) {
                    R.string.companion_expired_code
                } else {
                    connectionMessage(error)
                }
                _ui.update { it.copy(actionError = message) }
            } finally {
                _ui.update { it.copy(pairing = false) }
            }
        }
    }

    fun setPlaybackSync(enabled: Boolean) {
        if (!enabled) return musicPlayer.desktop.setEnabled(false)
        val active = client ?: return
        val snapshot = _ui.value.snapshot ?: return
        val started = musicPlayer.desktop.start(active, snapshot)
        if (started) musicPlayer.desktop.setEnabled(true)
        _ui.update { it.copy(actionError = if (started) null else R.string.companion_playback_sync_busy) }
    }

    fun setSyncedVolume(volume: Double) = musicPlayer.setAppVolume(volume.toFloat())

    fun forget() {
        musicPlayer.desktop.setEnabled(false)
        client = null
        _ui.value = CompanionUiState()
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.clear() }
            _ui.update { it.copy(loading = false) }
        }
    }

    suspend fun monitor() {
        while (currentCoroutineContext().isActive) {
            client?.let { refresh(it) }
            delay(if (_ui.value.address != null && !_ui.value.online) 3000L else 1000L)
        }
    }

    private suspend fun refresh(active: CompanionClient) = snapshotLock.withLock {
        if (client !== active) return@withLock
        try {
            val next = active.snapshot(_ui.value.snapshot)
            if (client === active) {
                _ui.update { it.copy(snapshot = next, online = true, connectionError = null) }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            fail(active, error)
        }
    }

    private fun fail(active: CompanionClient, error: Exception) {
        if (client !== active) return
        if (error is CompanionRequestException && error.status == 401) {
            forget()
            _ui.update { it.copy(actionError = R.string.companion_pairing_revoked) }
        } else {
            _ui.update { it.copy(online = false, connectionError = connectionMessage(error)) }
        }
    }

    suspend fun suggestions(query: String): List<CompanionSuggestion> {
        val active = client ?: return emptyList()
        if (!_ui.value.online) return emptyList()
        return try {
            active.suggestions(query).takeIf { client === active }.orEmpty()
        } catch (error: CancellationException) {
            throw error
        } catch (_: java.io.IOException) {
            // Suggestions are optional. Search still works with older desktop hosts.
            emptyList()
        } catch (_: kotlinx.serialization.SerializationException) {
            emptyList()
        }
    }

    fun search(query: String) {
        val active = client ?: return
        if (query.isBlank() || !_ui.value.online || _ui.value.searching) return
        _ui.update { it.copy(results = emptyList(), searched = false, searching = true, actionError = null) }
        viewModelScope.launch {
            try {
                val results = active.search(query)
                if (client === active) _ui.update { it.copy(results = results, searched = true) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                fail(active, error)
            } finally {
                if (client === active) _ui.update { it.copy(searching = false) }
            }
        }
    }

    fun command(action: String, fields: JsonObjectBuilder.() -> Unit = {}) {
        val active = client ?: return
        if (!_ui.value.online || _ui.value.commanding) return
        _ui.update { it.copy(commanding = true, actionError = null) }
        viewModelScope.launch {
            try {
                active.command(buildJsonObject { put("action", action); fields() })
                refresh(active)
            } catch (error: CancellationException) {
                throw error
            } catch (error: CompanionRequestException) {
                if (error.status == 409 && client === active) {
                    refresh(active)
                    _ui.update { it.copy(actionError = R.string.companion_selection_changed) }
                } else {
                    fail(active, error)
                }
            } catch (error: Exception) {
                fail(active, error)
            } finally {
                if (client === active) _ui.update { it.copy(commanding = false) }
            }
        }
    }

    fun syncLibrary() {
        val active = client ?: return
        if (!_ui.value.online || _ui.value.snapshot?.librarySyncEnabled != true || _ui.value.syncingLibrary) return
        _ui.update { it.copy(syncingLibrary = true, librarySyncComplete = false, actionError = null) }
        viewModelScope.launch {
            try {
                val remote = withContext(Dispatchers.IO) { active.syncLibrary(library.snapshot()) }
                if (client === active) {
                    library.merge(remote)
                    if (client === active) _ui.update { it.copy(librarySyncComplete = true) }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (client === active) {
                    val status = (error as? CompanionRequestException)?.status
                    if (status == 401) fail(active, error)
                    else _ui.update { it.copy(actionError = when (status) {
                        403 -> R.string.companion_library_disabled
                        413 -> R.string.companion_library_too_large
                        else -> R.string.companion_library_failed
                    }) }
                }
            } finally {
                if (client === active) _ui.update { it.copy(syncingLibrary = false) }
            }
        }
    }

    private fun connectionMessage(error: Exception) = when (error) {
        is SSLException -> R.string.companion_certificate_changed
        else -> R.string.companion_desktop_unreachable
    }
}
