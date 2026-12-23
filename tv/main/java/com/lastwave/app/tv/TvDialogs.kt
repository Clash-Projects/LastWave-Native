package com.lastwave.app.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog

@Composable
internal fun TvNoticeDialog(message: String, onDismiss: () -> Unit) {
    val close = remember { FocusRequester() }
    Dialog(onDismissRequest = onDismiss) {
        Surface(Modifier.tvMediaKeys(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.fillMaxWidth().padding(32.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
                // A long message must never push the button off the screen.
                Text(message, Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), style = MaterialTheme.typography.titleLarge)
                TvButton("OK", onDismiss, Modifier.focusRequester(close))
            }
        }
        LaunchedEffect(Unit) { close.requestFocus() }
    }
}

/** Asks before something that cannot be undone. The safe answer has the focus, so OK pressed twice does no harm. */
@Composable
internal fun TvConfirmDialog(question: String, detail: String?, action: String, onDismiss: () -> Unit, onConfirm: () -> Unit) =
    TvPlayerDialog(question, onDismiss) {
        if (detail != null) item { Text(detail, Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodyLarge) }
        item { TvButton("Cancel", onDismiss, Modifier.fillMaxWidth()) }
        item { TvButton(action, { onConfirm(); onDismiss() }, Modifier.fillMaxWidth()) }
    }

/** What the page is busy with. [progress] runs from 0 to 1, or is null while the end is unknown. */
@Composable
internal fun TvWorkLine(text: String, progress: Float? = null) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text, style = MaterialTheme.typography.bodyLarge)
        if (progress == null) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        else LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
    }
}

/** The item that takes the focus when [gone] is deleted: the one after it, or before it at the end of the list. */
internal fun tvNeighbour(keys: List<Any>, gone: Any): Any? {
    val index = keys.indexOf(gone)
    return if (index < 0) null else keys.getOrNull(index + 1) ?: keys.getOrNull(index - 1)
}

/** Keeps the focus at the same place in a list when the item there is deleted. */
internal class TvDeletion {
    var gone by mutableStateOf<Any?>(null)
        private set
    var next by mutableStateOf<Any?>(null)
        private set
    val requester = FocusRequester()

    fun start(keys: List<Any>, key: Any) {
        next = tvNeighbour(keys, key)
        gone = key
    }

    fun finish() {
        gone = null
        next = null
    }

    fun mark(key: Any): Modifier = if (key == next) Modifier.focusRequester(requester) else Modifier
}

@Composable
internal fun rememberTvDeletion(keys: List<Any>): TvDeletion {
    val deletion = remember { TvDeletion() }
    LaunchedEffect(keys, deletion.gone) {
        val gone = deletion.gone
        if (gone == null || gone in keys) return@LaunchedEffect
        withFrameNanos { }
        if (deletion.next != null) deletion.requester.requestFocus()
        deletion.finish()
    }
    return deletion
}
