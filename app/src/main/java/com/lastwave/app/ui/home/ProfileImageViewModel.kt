package com.lastwave.app.ui.home

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lastwave.app.data.local.ProfileImagePreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class ProfileImageViewModel @Inject constructor(
    private val preferences: ProfileImagePreferences,
) : ViewModel() {
    val image = preferences.image
    val displayName = preferences.displayName

    fun setImage(uri: String?) {
        viewModelScope.launch {
            withContext(NonCancellable) { preferences.setImage(uri) }
        }
    }

    fun setDisplayName(name: String?) {
        viewModelScope.launch {
            withContext(NonCancellable) { preferences.setDisplayName(name) }
        }
    }

    /** Copies the picked image into private storage so gallery/Photo Picker URIs never expire. */
    fun savePickedImage(context: Context, uri: Uri, onFailure: () -> Unit) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            val savedPath = withContext(NonCancellable + Dispatchers.IO) {
                runCatching {
                    val dest = File(appContext.filesDir, "custom_profile_avatar_${System.currentTimeMillis()}.jpg")
                    appContext.contentResolver.openInputStream(uri)?.use { input ->
                        dest.outputStream().use { output -> input.copyTo(output) }
                    } ?: return@runCatching null
                    appContext.filesDir.listFiles()?.forEach { existing ->
                        if (existing != dest && existing.name.startsWith("custom_profile_avatar_")) {
                            existing.delete()
                        }
                    }
                    Uri.fromFile(dest).toString()
                }.getOrNull()
            }
            if (savedPath != null) {
                withContext(NonCancellable) { preferences.setImage(savedPath) }
            } else {
                onFailure()
            }
        }
    }

    fun resetImage(context: Context) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            withContext(NonCancellable + Dispatchers.IO) {
                appContext.filesDir.listFiles()?.forEach { file ->
                    if (file.name.startsWith("custom_profile_avatar_")) file.delete()
                }
                preferences.setImage(null)
            }
        }
    }
}
