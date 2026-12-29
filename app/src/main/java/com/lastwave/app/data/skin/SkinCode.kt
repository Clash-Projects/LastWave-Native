package com.lastwave.app.data.skin

import android.content.Context
import android.content.SharedPreferences
import kotlinx.serialization.json.JsonObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.security.MessageDigest

/** Compiled code a skin brings: a dex file in its folder and the class in it to start. */
data class SkinCodeRef(val file: String, val className: String) {
    companion object {
        const val MAX_BYTES = 8 * 1024 * 1024
        private val ClassName = Regex("""[A-Za-z_]\w*(\.[A-Za-z_][\w$]*)*""")

        fun parse(o: JsonObject?): SkinCodeRef? {
            if (o == null) return null
            val file = o.path("file")?.takeIf { it.endsWith(".dex", ignoreCase = true) } ?: return null
            val name = o.string("class")?.takeIf { it.length <= 128 && ClassName.matches(it) } ?: return null
            return SkinCodeRef(file, name)
        }

        /** The whole file if it is one dex of a size the app takes, else null. */
        fun readDex(input: InputStream): ByteArray? {
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (out.size() + read > MAX_BYTES) return null
                out.write(buffer, 0, read)
            }
            val bytes = out.toByteArray()
            if (bytes.size < DEX_HEADER || String(bytes, 0, 4, Charsets.ISO_8859_1) != "dex\n") return null
            val declared = (3 downTo 0).fold(0) { size, i -> (size shl 8) or (bytes[DEX_SIZE_AT + i].toInt() and 0xFF) }
            return bytes.takeIf { declared == it.size }
        }

        fun fingerprint(dex: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(dex).joinToString("") { "%02x".format(it) }

        private const val DEX_HEADER = 112
        private const val DEX_SIZE_AT = 32
    }
}

enum class SkinCodeStatus { OFF, ON, STOPPED }

/**
 * Which skins' code the user allowed, kept as the fingerprint of the exact file they allowed.
 * Any other file, a new version of the skin included, stays off until they allow that one.
 */
class SkinCodeConsent(private val prefs: SharedPreferences) {
    constructor(context: Context) : this(context.getSharedPreferences("lastwave_skin_code", Context.MODE_PRIVATE))

    /** The skin's dex as it is on disk now, allowed or not. */
    fun read(skin: Skin): ByteArray? = skin.file(skin.code?.file)?.let { file ->
        runCatching { file.inputStream().use(SkinCodeRef::readDex) }.getOrNull()
    }

    /** The bytes to run, only if they are the ones the user allowed. Run these, never the file again. */
    fun allowedDex(skin: Skin): ByteArray? =
        read(skin)?.takeIf { status(skin.id, SkinCodeRef.fingerprint(it)) == SkinCodeStatus.ON }

    fun status(id: String, fingerprint: String): SkinCodeStatus = when {
        prefs.getInt(FAILURES + id, 0) >= MAX_FAILURES -> SkinCodeStatus.STOPPED
        fingerprint.isNotEmpty() && prefs.getString(ALLOWED + id, null) == fingerprint -> SkinCodeStatus.ON
        else -> SkinCodeStatus.OFF
    }

    fun allow(id: String, fingerprint: String) =
        prefs.edit().putString(ALLOWED + id, fingerprint).remove(FAILURES + id).apply()

    fun forget(id: String) = prefs.edit().remove(ALLOWED + id).remove(FAILURES + id).apply()

    /** After an import: what was allowed or stopped before only still counts for the very same code. */
    fun recheck(skin: Skin) {
        val now = read(skin)?.let(SkinCodeRef::fingerprint)
        if (now == null || prefs.getString(ALLOWED + skin.id, null) != now) forget(skin.id)
    }

    /** The code crashed or hung. After a few times it stays off until the user turns it on again. */
    fun recordFailure(id: String) =
        prefs.edit().putInt(FAILURES + id, prefs.getInt(FAILURES + id, 0) + 1).apply()

    fun clearFailures(id: String) = prefs.edit().remove(FAILURES + id).apply()

    /** The caller has to hold on to [listener]: preferences keep only a weak reference to it. */
    fun watch(listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs.registerOnSharedPreferenceChangeListener(listener)

    fun unwatch(listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs.unregisterOnSharedPreferenceChangeListener(listener)

    private companion object {
        const val ALLOWED = "allowed/"
        const val FAILURES = "failures/"
        const val MAX_FAILURES = 3
    }
}
