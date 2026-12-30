package com.lastwave.app.ui.theme

import java.io.InputStream
import java.io.IOException
import android.os.Build
import android.content.Context
import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import java.io.DataInputStream
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Separate private files so the mixed preset never replaces a legacy personal font. */
internal class LocalFontFile(private val name: String) {
    companion object {
        val legacy = LocalFontFile("local-typeface")
        val iosBody = LocalFontFile("ios-body-typeface")
        private const val MAX_BYTES = 20 * 1024 * 1024
    }

    private fun file(context: Context) = File(context.noBackupFilesDir, name)
    private var loaded by mutableStateOf<FontFamily?>(null)

    val current get() = loaded

    private fun decode(source: File): FontFamily {
        DataInputStream(source.inputStream()).use {
            require(it.readInt() in listOf(0x00010000, 0x4f54544f, 0x74727565))
            val count = it.readUnsignedShort()
            require(count in 1..256 && source.length() >= 12L + 16L * count)
        }
        val face = if (Build.VERSION.SDK_INT >= 26) requireNotNull(Typeface.Builder(source).build())
            else Typeface.createFromFile(source)
        return FontFamily(androidx.compose.ui.text.font.Typeface(face))
    }

    fun restore(context: Context): FontFamily? = runCatching { decode(file(context)) }.getOrNull()

    suspend fun install(context: Context, open: () -> InputStream?) {
        val family = withContext(Dispatchers.IO) {
            val temp = File.createTempFile("font-", ".tmp", context.noBackupFilesDir)
            try {
                requireNotNull(open()).use { input ->
                    temp.outputStream().use { out ->
                        val buffer = ByteArray(16 * 1024)
                        var total = 0
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            total += n
                            require(total <= MAX_BYTES)
                            out.write(buffer, 0, n)
                        }
                    }
                }
                val decoded = decode(temp)
                if (!temp.renameTo(file(context))) throw IOException("Could not save local font")
                decoded
            } finally {
                temp.delete()
            }
        }
        loaded = family
    }

    @Composable
    fun family(): FontFamily? {
        val context = LocalContext.current.applicationContext
        val cached = loaded
        if (cached != null) return cached
        val restored by produceState<FontFamily?>(null, context) {
            value = withContext(Dispatchers.IO) {
                restore(context)
            }
            if (loaded == null) loaded = value
        }
        return restored
    }
}
