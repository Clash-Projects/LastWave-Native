package com.lastwave.app.tv

import android.annotation.SuppressLint
import android.net.Uri
import android.view.KeyEvent
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lastwave.app.data.spotify.SpotifyLoginUrls
import kotlinx.coroutines.delay

internal enum class TvLoginProvider(val title: String, val loginUrl: String) {
    YOUTUBE("YouTube Music", "https://accounts.google.com/ServiceLogin?service=youtube&uilel=3&passive=true&continue=https%3A%2F%2Fwww.youtube.com%2Fsignin%3Faction_handle_signin%3Dtrue%26app%3Ddesktop%26hl%3Den%26next%3Dhttps%253A%252F%252Fmusic.youtube.com%252F&hl=en"),
    SPOTIFY("Spotify", SpotifyLoginUrls.LOGIN_URL),
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun TvBrowserLoginDialog(
    provider: TvLoginProvider,
    busy: Boolean,
    status: String?,
    onCookie: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var browser by remember { mutableStateOf<WebView?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var attemptedCookie by remember { mutableStateOf<String?>(null) }
    val busyNow by rememberUpdatedState(busy)
    val connect by rememberUpdatedState(onCookie)
    val controls = remember { FocusRequester() }

    fun capture(explicit: Boolean = false) {
        if (busyNow) return
        val cookie = runCatching { provider.readSession(browser?.url) }.getOrNull()
        if (cookie == null) {
            if (explicit) error = "Finish signing in on the page first, or choose Enter cookies."
        } else if (explicit || cookie != attemptedCookie) {
            attemptedCookie = cookie
            error = null
            connect(cookie)
        }
    }

    LaunchedEffect(browser, busy) {
        while (browser != null && !busyNow) { capture(); delay(1_200L) }
    }
    DisposableEffect(Unit) {
        onDispose {
            val view = browser
            browser = null
            view?.releaseLoginBrowser()
        }
    }
    Dialog(
        onDismissRequest = {
            if (browser?.hasFocus() == true) controls.requestFocus() else onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false),
    ) {
        Surface(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 27.dp), shape = MaterialTheme.shapes.large) {
            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Connect ${provider.title}", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TvButton("Close", onDismiss, Modifier.focusRequester(controls))
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(4.dp)) {
                    item { TvButton("Enter cookies", onDismiss) }
                    if (browser != null) {
                        item { TvButton("Page", { browser?.requestFocus() }) }
                        item { TvButton("Previous field", { browser?.traverseLoginField(true) }) }
                        item { TvButton("Next field", { browser?.traverseLoginField(false) }) }
                        item { TvButton("Back page", { browser?.let { if (it.canGoBack()) it.goBack() } }) }
                        if (!busy) {
                            item { TvButton("Reload", { error = null; browser?.reload() }) }
                            item { TvButton("Check login", { capture(true) }) }
                        }
                    }
                }
                Text("Select Page to use the D-pad. Press Back to return to these controls.", style = MaterialTheme.typography.bodyLarge)
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { context ->
                            val holder = FrameLayout(context)
                            var created: WebView? = null
                            try {
                                val view = WebView(context).also { created = it; browser = it }
                                view.settings.apply {
                                    javaScriptEnabled = true
                                    domStorageEnabled = true
                                    databaseEnabled = true
                                    allowFileAccess = false
                                    allowContentAccess = false
                                    setSupportMultipleWindows(false)
                                    if (provider == TvLoginProvider.YOUTUBE) {
                                        userAgentString = userAgentString.orEmpty().replace("; wv", "")
                                            .replace(Regex("Version/\\d+\\.\\d+\\s*"), "")
                                    }
                                }
                                view.webChromeClient = object : WebChromeClient() {
                                    override fun onProgressChanged(view: WebView?, progress: Int) { loading = progress < 100 }
                                }
                                view.webViewClient = object : WebViewClient() {
                                    override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) { capture() }
                                    override fun onPageFinished(view: WebView?, url: String?) { loading = false; capture() }
                                    override fun onReceivedError(view: WebView?, request: WebResourceRequest?, failure: WebResourceError?) {
                                        if (request?.isForMainFrame == true) {
                                            loading = false
                                            error = "Could not load sign-in. Reload the page or choose Enter cookies."
                                        }
                                    }
                                    override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                                        val active = view != null && browser === view
                                        if (active) browser = null
                                        view?.releaseLoginBrowser(rendererGone = true)
                                        if (active) {
                                            loading = false
                                            error = "The sign-in browser stopped. Close this window and retry, or enter cookies."
                                            controls.requestFocus()
                                        }
                                        return true
                                    }
                                }
                                holder.addView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                                val cookies = CookieManager.getInstance()
                                cookies.setAcceptCookie(true)
                                cookies.setAcceptThirdPartyCookies(view, true)
                                // Spotify's post-auth predicate assumes every cookie came from this sign-in.
                                cookies.removeAllCookies {
                                    if (browser === view) {
                                        runCatching {
                                            cookies.flush()
                                            WebStorage.getInstance().deleteAllData()
                                            view.loadUrl(provider.loginUrl)
                                        }.onFailure {
                                            browser = null
                                            view.releaseLoginBrowser()
                                            loading = false
                                            error = "Could not start sign-in. Close this window and enter cookies instead."
                                        }
                                    }
                                }
                            } catch (_: Exception) {
                                browser = null
                                created?.releaseLoginBrowser()
                                loading = false
                                error = "Android System WebView is unavailable. Close this window and enter cookies instead."
                            } catch (_: LinkageError) {
                                browser = null
                                created?.releaseLoginBrowser()
                                loading = false
                                error = "This TV's WebView is incompatible. Close this window and enter cookies instead."
                            }
                            holder
                        },
                    )
                    if (loading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                val message = if (busy) "Connecting…" else error ?: status
                if (message != null) Text(message, style = MaterialTheme.typography.bodyLarge)
            }
        }
        LaunchedEffect(Unit) { controls.requestFocus() }
    }
}

private fun WebView.traverseLoginField(previous: Boolean) {
    requestFocus()
    val meta = if (previous) KeyEvent.META_SHIFT_ON else 0
    dispatchKeyEvent(KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_TAB, 0, meta))
    dispatchKeyEvent(KeyEvent(0L, 0L, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_TAB, 0, meta))
}

private fun WebView.releaseLoginBrowser(rendererGone: Boolean = false) {
    runCatching { (parent as? ViewGroup)?.removeView(this) }
    if (!rendererGone) runCatching { stopLoading() }
    runCatching { destroy() }
}

private fun TvLoginProvider.readSession(url: String?): String? {
    if (url == null) return null
    val cookies = CookieManager.getInstance()
    cookies.flush()
    if (this == TvLoginProvider.SPOTIFY) {
        if (!SpotifyLoginUrls.isPostAuth(url)) return null
        return listOf(url, "https://accounts.spotify.com", "https://open.spotify.com")
            .flatMap { cookies.getCookie(it).orEmpty().split(';') }
            .firstNotNullOfOrNull { part ->
                val pair = part.trim().split('=', limit = 2)
                pair.getOrNull(1)?.trim()?.takeIf { pair[0].equals("sp_dc", true) && it.isNotBlank() }
            }
    }
    val uri = Uri.parse(url)
    if (uri.scheme != "https" || uri.host !in setOf("music.youtube.com", "www.youtube.com", "youtube.com")) return null
    val merged = linkedMapOf<String, String>()
    for (domain in listOf("https://music.youtube.com", "https://www.youtube.com", "https://accounts.google.com", "https://youtube.com")) {
        for (part in cookies.getCookie(domain).orEmpty().split(';')) {
            val pair = part.trim().split('=', limit = 2)
            if (pair.size == 2 && pair[0].isNotBlank() && pair[1].isNotBlank()) merged[pair[0]] = pair[1]
        }
    }
    if (merged.keys.none { it in setOf("SAPISID", "__Secure-3PAPISID") } ||
        merged.keys.none { it in setOf("SID", "__Secure-3PSID") }) return null
    return merged.entries.joinToString("; ") { "${it.key}=${it.value}" }
}
