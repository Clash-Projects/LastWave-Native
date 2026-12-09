package com.lastwave.app.data.account

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.lastwave.app.data.jellyfin.JellyfinApi
import com.lastwave.app.data.jellyfin.JellyfinSession
import com.lastwave.app.data.jellyfin.JellyfinSessionStore
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.KeyStore
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * One account for every connection: Last.fm, Spotify, YouTube Music, ListenBrainz, Genius, DroppedNeedle and the JellyWave
 * settings are packed into one encrypted blob that lives on your own Jellyfin server (in your user's display preferences),
 * so a new phone only needs the Jellyfin sign-in. The server only ever sees ciphertext; the key comes from your Jellyfin
 * password (PBKDF2) and is kept on the phone wrapped by the Android Keystore, so the password itself is never stored.
 */
@Singleton
class AccountSync @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val dataStore: DataStore<Preferences>,
    private val api: JellyfinApi,
    private val store: JellyfinSessionStore,
) {
    enum class Pull { NONE, OK, WRONG_PASSWORD, FAILED }

    private val prefs get() = ctx.getSharedPreferences("jw_account", Context.MODE_PRIVATE)

    suspend fun session(): JellyfinSession? = store.session.first()
    fun hasKey() = prefs.getString("k", null) != null
    fun lastBackup() = prefs.getLong("last", 0L)

    // ---- what goes in ------------------------------------------------------------------------------------------

    private val dsPrefixes = listOf(
        "lw_apikey", "lw_apisecret", "lw_sessionkey", "lw_username", "lw_scrobbler", "lw_addon", "lw_http_addons", "lw_jam_",
        "lw_spotify", "spotify_", "ytm_", "dn_", "import_youtube_key",
    )
    private val dsSkip = listOf("cache", "ytm_connected_at", "ytm_last_sync_at")
    private val spNames = listOf(
        "jw_listenbrainz", "jw_genius", "jw_stats", "jw_map", "jw_places", "jw_dj", "jw_dj_drift", "jw_mood", "jw_voice", "jw_player",
        "jw_lyrics_look", "jw_follow_server", "jw_predict", "jw_shuffle", "jw_radio", "jw_awake", "jw_carlyrics", "jw_feed_order",
    )
    private val maxValue = 20_000

    private fun put(o: JSONObject, k: String, v: Any?) {
        when (v) {
            is String -> if (v.length <= maxValue) o.put(k, JSONArray().put("s").put(v))
            is Boolean -> o.put(k, JSONArray().put("b").put(v))
            is Int -> o.put(k, JSONArray().put("i").put(v))
            is Long -> o.put(k, JSONArray().put("l").put(v))
            is Float -> o.put(k, JSONArray().put("f").put(v.toDouble()))
            is Set<*> -> if (v.sumOf { (it as? String)?.length ?: 0 } <= maxValue) o.put(k, JSONArray().put("S").put(JSONArray(v.filterIsInstance<String>())))
        }
    }

    private suspend fun snapshot(): String {
        val root = JSONObject()
        val d = JSONObject()
        dataStore.data.first().asMap().forEach { (k, v) ->
            val n = k.name
            if (dsPrefixes.any { n.startsWith(it) } && dsSkip.none { n.contains(it) }) put(d, n, v)
        }
        root.put("d", d)
        val p = JSONObject()
        spNames.forEach { name ->
            val all = ctx.getSharedPreferences(name, Context.MODE_PRIVATE).all
            if (all.isEmpty()) return@forEach
            val o = JSONObject(); all.forEach { (k, v) -> put(o, k, v) }
            p.put(name, o)
        }
        root.put("p", p)
        return root.toString()
    }

    private fun applyTo(o: JSONObject, overwrite: Boolean, has: (String) -> Boolean, set: (String, String, Any) -> Unit) {
        o.keys().forEach { k ->
            if (!overwrite && has(k)) return@forEach
            val a = o.optJSONArray(k) ?: return@forEach
            val v: Any = when (a.optString(0)) {
                "s" -> a.getString(1); "b" -> a.getBoolean(1); "i" -> a.getInt(1); "l" -> a.getLong(1)
                "f" -> a.getDouble(1).toFloat()
                "S" -> a.getJSONArray(1).let { arr -> (0 until arr.length()).map { arr.getString(it) }.toSet() }
                else -> return@forEach
            }
            set(k, a.optString(0), v)
        }
    }

    private suspend fun apply(json: String, overwrite: Boolean) {
        val root = JSONObject(json)
        root.optJSONObject("d")?.let { d ->
            val have = dataStore.data.first().asMap().keys.map { it.name }.toSet()
            dataStore.edit { m ->
                applyTo(d, overwrite, { it in have }) { k, t, v ->
                    when (t) {
                        "s" -> m[stringPreferencesKey(k)] = v as String
                        "b" -> m[booleanPreferencesKey(k)] = v as Boolean
                        "i" -> m[intPreferencesKey(k)] = v as Int
                        "l" -> m[longPreferencesKey(k)] = v as Long
                        "f" -> m[floatPreferencesKey(k)] = v as Float
                        "S" -> m[stringSetPreferencesKey(k)] = (v as Set<*>).filterIsInstance<String>().toSet()
                    }
                }
            }
        }
        root.optJSONObject("p")?.let { p ->
            p.keys().forEach { name ->
                if (name !in spNames) return@forEach
                val sp = ctx.getSharedPreferences(name, Context.MODE_PRIVATE)
                val ed = sp.edit()
                applyTo(p.getJSONObject(name), overwrite, { sp.contains(it) }) { k, t, v ->
                    when (t) {
                        "s" -> ed.putString(k, v as String); "b" -> ed.putBoolean(k, v as Boolean); "i" -> ed.putInt(k, v as Int)
                        "l" -> ed.putLong(k, v as Long); "f" -> ed.putFloat(k, v as Float)
                        "S" -> ed.putStringSet(k, (v as Set<*>).filterIsInstance<String>().toSet())
                    }
                }
                ed.apply()
            }
        }
    }

    // ---- crypto ------------------------------------------------------------------------------------------------

    private fun derive(password: String, salt: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(password.toCharArray(), salt, 150_000, 256)).encoded

    private fun wrapKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey("jw_account_wrap", null) as? SecretKey)?.let { return it }
        val g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        g.init(
            KeyGenParameterSpec.Builder("jw_account_wrap", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build(),
        )
        return g.generateKey()
    }

    private fun cacheKey(key: ByteArray, salt: ByteArray) {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, wrapKey()) }
        val ct = c.doFinal(key + salt)
        prefs.edit().putString("k", Base64.encodeToString(c.iv + ct, Base64.NO_WRAP)).apply()
    }

    /** The cached (key, salt), or null when none is stored (or the Keystore lost it, e.g. after a lock-screen reset). */
    private fun cachedKey(): Pair<ByteArray, ByteArray>? = runCatching {
        val raw = Base64.decode(prefs.getString("k", null) ?: return null, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, wrapKey(), GCMParameterSpec(128, raw.copyOfRange(0, 12))) }
        val pt = c.doFinal(raw.copyOfRange(12, raw.size))
        pt.copyOfRange(0, 32) to pt.copyOfRange(32, 48)
    }.getOrNull()

    private fun seal(plain: ByteArray, key: ByteArray, salt: ByteArray): String {
        val gz = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(plain) } }.toByteArray()
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv)) }
        return "JW1." + Base64.encodeToString(salt + iv + c.doFinal(gz), Base64.NO_WRAP)
    }

    private fun open(blob: String, key: ByteArray): ByteArray {
        val raw = Base64.decode(blob.removePrefix("JW1."), Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, raw.copyOfRange(16, 28))) }
        return GZIPInputStream(ByteArrayInputStream(c.doFinal(raw.copyOfRange(28, raw.size)))).use { it.readBytes() }
    }

    // ---- server ------------------------------------------------------------------------------------------------

    private suspend fun readBlob(s: JellyfinSession): String? {
        val m = api.customPrefs(s)
        val n = m["jw.acc.n"]?.toIntOrNull() ?: return null
        val parts = (0 until n).map { m["jw.acc.$it"] ?: return null }
        return parts.joinToString("")
    }

    /**
     * Reads the account blob. [overwrite] false only fills in what this phone doesn't have yet (used when signing in);
     * true replaces it (the Restore button). Without a blob nothing is applied, but the key is set up so later backups work.
     */
    suspend fun pull(s: JellyfinSession, password: String, overwrite: Boolean): Pull = withContext(Dispatchers.IO) {
        try {
            val blob = readBlob(s)
            if (blob == null) {
                val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
                cacheKey(derive(password, salt), salt)
                return@withContext Pull.NONE
            }
            val salt = Base64.decode(blob.removePrefix("JW1."), Base64.NO_WRAP).copyOfRange(0, 16)
            val key = derive(password, salt)
            val json = try { String(open(blob, key)) } catch (_: Exception) { return@withContext Pull.WRONG_PASSWORD }
            apply(json, overwrite)
            cacheKey(key, salt)
            prefs.edit().putLong("last", System.currentTimeMillis()).putInt("h", json.hashCode()).apply()
            schedule()
            Pull.OK
        } catch (_: Exception) { Pull.FAILED }
    }

    /** Saves everything to the server. A [password] starts a fresh key (use it after changing your Jellyfin password). */
    suspend fun push(s: JellyfinSession, password: String? = null, force: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        try {
            val (key, salt) = if (password != null) {
                val sl = ByteArray(16).also { SecureRandom().nextBytes(it) }
                derive(password, sl).also { cacheKey(it, sl) } to sl
            } else cachedKey() ?: return@withContext false
            val json = snapshot()
            if (!force && password == null && json.hashCode() == prefs.getInt("h", 0)) return@withContext true
            val blob = seal(json.toByteArray(), key, salt)
            if (blob.length > 1_500_000) return@withContext false
            api.saveCustomPrefs(s, blob.chunked(4000))
            prefs.edit().putLong("last", System.currentTimeMillis()).putInt("h", json.hashCode()).apply()
            schedule()
            true
        } catch (_: Exception) { false }
    }

    fun schedule() {
        val req = PeriodicWorkRequestBuilder<AccountWorker>(12, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("jw-account", ExistingPeriodicWorkPolicy.KEEP, req)
    }

    @EntryPoint @InstallIn(SingletonComponent::class)
    interface Entry { fun account(): AccountSync }

    companion object {
        fun get(c: Context): AccountSync = EntryPointAccessors.fromApplication(c.applicationContext, Entry::class.java).account()
    }
}

/** Keeps the account blob up to date in the background (only uploads when something changed). */
class AccountWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val a = runCatching { AccountSync.get(applicationContext) }.getOrNull() ?: return Result.success()
        val s = a.session() ?: return Result.success()
        if (a.hasKey()) a.push(s)
        return Result.success()
    }
}
