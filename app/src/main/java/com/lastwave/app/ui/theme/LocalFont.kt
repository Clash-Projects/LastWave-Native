package com.lastwave.app.ui.theme

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import java.io.DataInputStream
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Personal fonts never enter backups, exported settings or the shared APK. */
internal object LocalFontFile {
    private const val limit = 16 * 1024 * 1024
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

    internal fun copyFont(input: InputStream, target: File) {
        target.outputStream().use { out ->
            val buffer = ByteArray(8192)
            var size = 0
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                size += read
                require(size <= limit)
                out.write(buffer, 0, read)
            }
        }
    }

    suspend fun install(context: Context, uri: Uri) {
        require(uri.scheme == "content")
        val family = withContext(Dispatchers.IO) {
            val temp = File.createTempFile("font", ".tmp", context.noBackupFilesDir)
            try {
                requireNotNull(context.contentResolver.openInputStream(uri)).use { copyFont(it, temp) }
                val result = decode(temp)
                android.system.Os.rename(temp.path, file(context).path)
                result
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
                runCatching { decode(file(context)) }.getOrNull()
            }
            if (loaded == null) loaded = value
        }
        return restored
    }
}
