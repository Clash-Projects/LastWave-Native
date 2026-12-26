package com.lastwave.app.ui.skin

import com.lastwave.app.data.network.NetworkMonitor
import com.lastwave.app.data.skin.GithubFind
import com.lastwave.app.data.skin.GithubPackage
import com.lastwave.app.data.skin.GithubRepo
import com.lastwave.app.data.skin.OnlineSkin
import com.lastwave.app.data.skin.PluginCatalog
import com.lastwave.app.data.skin.PluginKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import okhttp3.HttpUrl
import java.io.File

sealed interface OnlineList {
    data object Loading : OnlineList
    data object Offline : OnlineList
    data object Failed : OnlineList
    data class Ready(val skins: List<OnlineSkin>) : OnlineList
}

/** What a page of skins or sound modules knows about the online list and the repos behind it. Loads by itself. */
class PluginMarket(
    private val kind: PluginKind,
    private val catalog: PluginCatalog,
    private val network: NetworkMonitor,
    private val scope: CoroutineScope,
) {
    private val _online = MutableStateFlow<OnlineList>(OnlineList.Loading)
    val online: StateFlow<OnlineList> = _online.asStateFlow()

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    private val _repos = MutableStateFlow(catalog.repos(kind))
    val repos: StateFlow<List<GithubRepo>> = _repos.asStateFlow()

    /** What a pasted link offers, when it is more than one file. */
    private val _choice = MutableStateFlow<List<GithubPackage>>(emptyList())
    val choice: StateFlow<List<GithubPackage>> = _choice.asStateFlow()

    init {
        scope.launch {
            // The list of the last time shows at once; the new one takes its place when it is here.
            load(saved = true)?.let { _online.compareAndSet(OnlineList.Loading, OnlineList.Ready(it)) }
            update()
            network.isOnline.filter { it }.collect { if (_online.value == OnlineList.Offline) update() }
        }
    }

    /** [onFailed] is for when a list stays on the page, which then says nothing of it. */
    fun refresh(onFailed: () -> Unit = {}) {
        scope.launch { if (!update()) onFailed() }
    }

    private suspend fun update(): Boolean {
        if (!_refreshing.compareAndSet(expect = false, update = true)) return true
        try {
            if (_online.value !is OnlineList.Ready) _online.value = OnlineList.Loading
            val fresh = load(saved = false)
            when {
                fresh != null -> _online.value = OnlineList.Ready(fresh)
                _online.value is OnlineList.Ready -> return false
                else -> _online.value = if (network.isCurrentlyConnected()) OnlineList.Failed else OnlineList.Offline
            }
            return true
        } finally {
            _refreshing.value = false
        }
    }

    private suspend fun load(saved: Boolean): List<OnlineSkin>? = try {
        catalog.load(kind, saved)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** The one package behind [link], or null when the page now shows a [choice] or, told to [onRepo], a repo's list. */
    suspend fun open(link: String, onRepo: (Int) -> Unit): GithubPackage? {
        when (val found = catalog.find(kind, link)) {
            is GithubFind.Repo -> {
                _repos.value = catalog.repos(kind)
                refresh()
                onRepo(found.count)
            }
            is GithubFind.Packages -> found.all.singleOrNull()?.let { return it } ?: run { _choice.value = found.all }
        }
        return null
    }

    fun closeChoice() {
        _choice.value = emptyList()
    }

    suspend fun fetch(found: GithubPackage, target: File) = catalog.fetch(kind, found, target)

    fun removeRepo(repo: GithubRepo) {
        catalog.removeRepo(kind, repo)
        _repos.value = catalog.repos(kind)
        (_online.value as? OnlineList.Ready)?.let { list -> _online.value = OnlineList.Ready(list.skins.filter { it.repo != repo }) }
    }

    suspend fun picture(url: HttpUrl): ByteArray? = catalog.picture(url)
}
