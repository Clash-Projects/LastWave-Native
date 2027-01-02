package com.lastwave.app

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.lastwave.app.data.local.SettingsTransfer
import com.lastwave.app.data.skin.SkinStore
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

@AndroidEntryPoint
class SettingsFileActivity : ComponentActivity() {
    @Inject lateinit var settings: SettingsTransfer
    @Inject lateinit var skins: SkinStore
    private var pendingUri: String? = null
    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) finish() else open(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null && intent.action != EXPORT) {
            pendingUri = savedInstanceState.getString("pendingUri")
            pendingUri?.let { open(Uri.parse(it)) }
            return
        }
        when (intent.action) {
            EXPORT -> lifecycleScope.launch {
                try {
                    val uri = withContext(Dispatchers.IO) {
                        val file = File(cacheDir, "shared/settings.cplw")
                        file.parentFile?.mkdirs()
                        file.writeText(settings.export())
                        FileProvider.getUriForFile(this@SettingsFileActivity, "$packageName.provider", file)
                    }
                    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                        type = "application/vnd.lastwave.settings"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        clipData = android.content.ClipData.newRawUri("Settings", uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }, "Share settings"))
                } catch (e: Exception) { currentCoroutineContext().ensureActive(); error(e) }
                finally { finish() }
            }
            IMPORT -> picker.launch(arrayOf("*/*"))
            else -> intent.data?.let(::open) ?: finish()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("pendingUri", pendingUri)
        super.onSaveInstanceState(outState)
    }

    private fun open(uri: Uri) = lifecycleScope.launch {
        pendingUri = uri.toString()
        try {
            val file = withContext(Dispatchers.IO) {
                val name = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0) else null
                } ?: uri.lastPathSegment.orEmpty()
                require(name.endsWith(".cplw", true) || name.endsWith(".lwp", true)) { "Unsupported file" }
                val temp = File.createTempFile("incoming-", if (name.endsWith(".cplw", true)) ".cplw" else ".lwp", cacheDir)
                try {
                    contentResolver.openInputStream(uri)!!.use { input ->
                        temp.outputStream().use { output ->
                            val bytes = ByteArray(16384)
                            var total = 0L
                            while (true) {
                                val count = input.read(bytes)
                                if (count < 0) break
                                total += count
                                require(total <= 64L * 1024 * 1024) { "File is too large" }
                                output.write(bytes, 0, count)
                            }
                        }
                    }
                    temp
                } catch (e: Exception) { temp.delete(); throw e }
            }
            try {
                val text = if (file.extension == "cplw") withContext(Dispatchers.IO) {
                    require(file.length() <= 2 * 1024 * 1024) { "Settings file is too large" }
                    file.readText().also { settings.validate(it) }
                } else null
                val skin = if (text == null) skins.inspect(Uri.fromFile(file)) else null
                AlertDialog.Builder(this@SettingsFileActivity)
                    .setTitle(skin?.name ?: "Import Settings")
                    .setMessage(skin?.let { listOfNotNull(it.author, it.version, it.description).joinToString("\n") }
                        ?: "Replace supported settings? Missing preferences return to defaults. Accounts and playlists stay on this device.")
                    .setNegativeButton("Cancel") { _, _ -> file.delete(); finish() }
                    .setOnCancelListener { file.delete(); finish() }
                    .setPositiveButton(if (skin != null) "Import Theme" else "Import Settings") { _, _ ->
                        lifecycleScope.launch {
                            try {
                                if (text != null) {
                                    settings.apply(text)
                                    com.lastwave.app.data.local.FirstRun(this@SettingsFileActivity).importedSettings()
                                } else skins.import(Uri.fromFile(file))
                                Toast.makeText(this@SettingsFileActivity, "Imported", Toast.LENGTH_SHORT).show()
                                if (callingPackage == packageName && intent.action == IMPORT) setResult(RESULT_OK)
                                else startActivity(Intent(this@SettingsFileActivity, MainShellActivity::class.java))
                            } catch (e: Exception) { currentCoroutineContext().ensureActive(); error(e) }
                            finally { file.delete(); if (!isChangingConfigurations) finish() }
                        }
                    }.show()
            } catch (e: Exception) { file.delete(); throw e }
        } catch (e: Exception) { currentCoroutineContext().ensureActive(); error(e); finish() }
    }

    private fun error(e: Exception) {
        Toast.makeText(this, e.message ?: "Import failed", Toast.LENGTH_LONG).show()
    }

    companion object {
        const val EXPORT = "com.lastwave.app.EXPORT_SETTINGS"
        const val IMPORT = "com.lastwave.app.IMPORT_SETTINGS"
    }
}
