package com.lastwave.app.ui.theme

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

/** Read-only compatibility for users who previously selected a personal font. */
internal object LocalFontFile {
    private fun file(context: Context) = File(context.noBackupFilesDir, "local-typeface")
    private var loaded by mutableStateOf<FontFamily?>(null)

    private fun decode(source: File): FontFamily {
        DataInputStream(source.inputStream()).use {
            require(it.readInt() in listOf(0x00010000, 0x4f54544f, 0x74727565))
            val count = it.readUnsignedShort()
            require(count in 1..256 && source.length() >= 12L + 16L * count)
        }
        return FontFamily(androidx.compose.ui.text.font.Typeface(Typeface.createFromFile(source)))
    }

    @Composable
    fun family(): FontFamily? {
        val context = LocalContext.current.applicationContext
        val cached = loaded
        if (cached != null) return cached
        val restored by produceState<FontFamily?>(null, context) {
            value = withContext(Dispatchers.IO) {
                runCatching { decode(file(context)) }.getOrNull()
            }
            if (loaded == null) loaded = value
        }
        return restored
    }
}
