package com.lastwave.app.tv

import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.google.zxing.BarcodeFormat
import com.journeyapps.barcodescanner.BarcodeEncoder
import java.io.IOException
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

private const val SITE = "https://tvaddons.clashgram.org"
private const val IV_BYTES = 12
private const val CODE_LIFE_MS = 15 * 60_000L

private val http by lazy { OkHttpClient() }

private fun secret(bytes: Int): String =
    Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(bytes).also(SecureRandom()::nextBytes))

/** One QR code. The phone leaves its list under [id], locked with [key], which the server never sees. */
internal class TvPhoneLink(private val id: String = secret(16), private val key: String = secret(32)) {
    val address: String get() = "$SITE/#$id.$key"

    /** The addon addresses in [sealed], or null when it was not locked with this code's key. */
    fun open(sealed: ByteArray): List<String>? = runCatching {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(Base64.getUrlDecoder().decode(key), "AES"), GCMParameterSpec(128, sealed, 0, IV_BYTES))
        cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES).decodeToString().lines().filter(String::isNotBlank)
    }.getOrNull()

    /** What the phone has sent, or null while there is nothing yet. It stays on the server until [finish]. */
    fun collect(): List<String>? {
        val sealed = http.newCall(request().build()).execute().use { response ->
            when (response.code) {
                200 -> response.body?.bytes()
                204 -> null
                else -> throw IOException("HTTP ${response.code}")
            }
        } ?: return null
        // A list this code cannot open would block the next one.
        return open(sealed) ?: run { finish(); null }
    }

    /** Deletes the list from the server, which tells the page on the phone that the TV has it. Outlives the panel. */
    fun finish() = http.newCall(request().delete().build()).enqueue(object : Callback {
        override fun onResponse(call: Call, response: Response) = response.close()

        // The server drops the list by itself after ten minutes.
        override fun onFailure(call: Call, e: IOException) = Unit
    })

    private fun request() = Request.Builder().url("$SITE/api/$id")
}

@Composable
internal fun TvPhoneAddonsDialog(
    onDismiss: () -> Unit,
    collect: (TvPhoneLink) -> List<String>? = TvPhoneLink::collect,
    onAddons: (List<String>) -> Unit,
) {
    var link by remember { mutableStateOf(TvPhoneLink()) }
    var expired by remember(link) { mutableStateOf(false) }
    var offline by remember(link) { mutableStateOf(false) }
    val code = remember(link) { BarcodeEncoder().encodeBitmap(link.address, BarcodeFormat.QR_CODE, 720, 720).asImageBitmap() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val received by rememberUpdatedState(onAddons)
    LaunchedEffect(link, lifecycle) {
        val end = SystemClock.elapsedRealtime() + CODE_LIFE_MS
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (SystemClock.elapsedRealtime() < end) {
                val addons = try {
                    withContext(Dispatchers.IO) { collect(link) }.also { offline = false }
                } catch (_: IOException) {
                    offline = true
                    null
                }
                if (!addons.isNullOrEmpty()) {
                    // Only once the list is being saved: a TV sent to the background before this asks for it again.
                    received(addons)
                    link.finish()
                    return@repeatOnLifecycle
                }
                delay(2_500)
            }
            expired = true
        }
    }
    TvPlayerDialog("Add from your phone", onDismiss) {
        if (expired) {
            item { Text("This code is too old.", style = MaterialTheme.typography.bodyLarge) }
            item { TvButton("Show a new code", { link = TvPhoneLink() }, Modifier.fillMaxWidth()) }
            return@TvPlayerDialog
        }
        item { Text("Scan this with your phone's camera, then paste all your addons on the page that opens.", style = MaterialTheme.typography.bodyLarge) }
        item {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Image(code, "QR code", Modifier.size(260.dp).clip(RoundedCornerShape(20.dp)), filterQuality = FilterQuality.None)
            }
        }
        item {
            Text(
                if (offline) "Could not connect. Check the internet on this TV." else "Waiting for your phone…",
                style = MaterialTheme.typography.bodyLarge,
                color = if (offline) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
