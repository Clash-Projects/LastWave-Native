package com.lastwave.app.data.auth

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ArtifySessionStore @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val preferences by lazy {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "artify_secure_session",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    fun save(token: String, email: String, displayName: String?) {
        preferences.edit().putString(KEY_TOKEN, token).putString(KEY_EMAIL, email)
            .putString(KEY_NAME, displayName.orEmpty()).apply()
    }

    fun token(): String? = preferences.getString(KEY_TOKEN, null)
    fun email(): String = preferences.getString(KEY_EMAIL, "").orEmpty()
    fun displayName(): String = preferences.getString(KEY_NAME, "").orEmpty()
    fun clear() = preferences.edit().clear().apply()

    private companion object {
        const val KEY_TOKEN = "session_token"
        const val KEY_EMAIL = "email"
        const val KEY_NAME = "display_name"
    }
}
