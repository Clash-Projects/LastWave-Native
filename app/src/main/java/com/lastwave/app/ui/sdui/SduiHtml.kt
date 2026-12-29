package com.lastwave.app.ui.sdui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color as AndroidColor
import android.view.MotionEvent
import android.view.View
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.viewinterop.AndroidView
import com.lastwave.app.data.sdui.SDUI_HOST
import com.lastwave.app.data.sdui.SduiAction
import com.lastwave.app.data.sdui.SduiContent
import com.lastwave.app.data.sdui.SduiText
import com.lastwave.app.diagnostics.AppLog
import com.lastwave.app.ui.common.LocalAmbientAnimationsActive
import kotlinx.coroutines.delay

/**
 * HTML and CSS without JavaScript, files or any request that is not our own media.
 * [fallback] takes over when the phone has no working web view.
 */
@Composable
internal fun SduiHtml(
    content: SduiContent.Html,
    action: SduiAction?,
    context: SduiContext,
    modifier: Modifier,
    fallback: @Composable () -> Unit,
) {
    var ready by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    // Starting the web engine takes long enough to drop frames; let the screen settle first.
    LaunchedEffect(Unit) { delay(300L); ready = true }

    val scheme = MaterialTheme.colorScheme
    // CSS pixels follow the screen, so on a scaled artboard the page is zoomed to match.
    val zoom = LocalDensity.current.density / LocalContext.current.resources.displayMetrics.density
    val page = remember(content.html, scheme, context.dark, zoom) {
        val colors = SDUI_COLORS.entries.joinToString(";") { (name, color) ->
            "--${name.replace(Regex("[A-Z]")) { "-" + it.value.lowercase() }}:#%06X".format(scheme.color().toArgb() and 0xFFFFFF)
        }
        "<!doctype html><meta name=\"viewport\" content=\"width=device-width\"><style>:root{$colors;" +
            "color-scheme:${if (context.dark) "dark" else "light"};zoom:$zoom}html,body{margin:0;background:transparent;" +
            "overflow:hidden;color:var(--on-surface);font-family:Roboto,system-ui,sans-serif}</style>${content.html}"
    }
    val active = LocalAmbientAnimationsActive.current
    val follow by rememberUpdatedState<(String) -> Unit> { url ->
        context.act(SduiAction("url", mapOf("url" to SduiText(mapOf("default" to url))), dismiss = false))
    }
    Box(modifier) {
        if (failed) fallback()
        else if (ready) AndroidView(
            factory = { android ->
                try {
                    LockedWebView(android, touchable = action == null && "href" in content.html, onLink = { follow(it) }, onGone = { failed = true })
                } catch (e: Throwable) {
                    // No web view installed, or it is being updated right now.
                    AppLog.w("LastWaveSdui", "web view unavailable: ${e.javaClass.simpleName}")
                    failed = true
                    View(android)
                }
            },
            modifier = Modifier.fillMaxSize(),
            onRelease = { (it as? WebView)?.destroy() },
        ) { view ->
            (view as? LockedWebView)?.show(page)
            if (active) (view as? WebView)?.onResume() else (view as? WebView)?.onPause()
        }
        // Above the web view, which would keep the taps for itself.
        if (action != null) Box(Modifier.fillMaxSize().clickable(role = Role.Button) { context.act(action) })
    }
}

@SuppressLint("ViewConstructor")
private class LockedWebView(
    context: Context,
    private val touchable: Boolean,
    onLink: (String) -> Unit,
    onGone: () -> Unit,
) : WebView(context) {
    private var shown: String? = null

    init {
        setBackgroundColor(AndroidColor.TRANSPARENT)
        overScrollMode = OVER_SCROLL_NEVER
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        settings.apply {
            javaScriptEnabled = false
            allowFileAccess = false
            allowContentAccess = false
            setGeolocationEnabled(false)
            // The box has a fixed height; larger system fonts would be cut off.
            textZoom = 100
        }
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (request.hasGesture() && request.url.scheme == "https") onLink(request.url.toString())
                return true
            }

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                if (request.isForMainFrame || request.url.toString().startsWith("$SDUI_HOST/m/")) null
                else WebResourceResponse("text/plain", "utf-8", ByteArray(0).inputStream())

            // Not handling this would take the whole app down with the page.
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                onGone()
                return true
            }
        }
    }

    fun show(page: String) {
        if (page == shown) return
        shown = page
        loadDataWithBaseURL("$SDUI_HOST/", page, "text/html", "utf-8", null)
    }

    /** Without links there is nothing to touch, and Home must scroll through it. */
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean = touchable && super.onTouchEvent(event)
}
