package com.lastwave.app.data.sdui

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Collections
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Stops a campaign that kills the app. A key is written down before its first frame and wiped a few
 * seconds later. One still there at the next start means the app died in between; the second time
 * that happens, this phone never draws that revision again.
 */
@Singleton
class SduiGuard @Inject constructor(@ApplicationContext private val context: Context) {
    private val prefs by lazy { context.getSharedPreferences("sdui_guard", Context.MODE_PRIVATE) }
    private val safe: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())
    private var settled = false

    /** Survived earlier since the app started, so it can be drawn without waiting. */
    fun isSafe(campaign: SduiCampaign) = campaign.key in safe

    /** Keys of the campaigns this phone never draws again. Only a new start of the app adds to them. */
    fun blocked(): Set<String> = runCatching { synchronized(this) { settle(); keys(BLOCKED) } }.getOrDefault(emptySet())

    /** The campaigns that may be drawn. Returns once they are on record. */
    suspend fun arm(campaigns: List<SduiCampaign>): List<SduiCampaign> = withContext(Dispatchers.IO) {
        runCatching {
            synchronized(this@SduiGuard) {
                settle()
                val allowed = campaigns.filter { it.key !in keys(BLOCKED) }
                val fresh = allowed.map { it.key }.filter { it !in safe }
                if (fresh.isNotEmpty()) prefs.edit().putStringSet(ARMED, keys(ARMED) + fresh).commit()
                allowed
            }
        }.getOrDefault(emptyList())
    }

    fun survived(campaigns: List<SduiCampaign>) {
        val keys = campaigns.map { it.key }.filter(safe::add).toSet()
        if (keys.isNotEmpty()) forget(keys, ARMED, STRUCK)
    }

    /** The app is leaving the screen; the system may stop it now without anything being wrong. */
    fun release(campaigns: List<SduiCampaign>) = forget(campaigns.mapNotNull { c -> c.key.takeIf { it !in safe } }.toSet(), ARMED)

    private fun forget(gone: Set<String>, vararg sets: String) {
        if (gone.isEmpty()) return
        synchronized(this) {
            prefs.edit().apply { sets.forEach { putStringSet(it, keys(it) - gone) } }.apply()
        }
    }

    /** Turns what the previous run left behind into strikes. */
    private fun settle() {
        if (settled) return
        settled = true
        val left = keys(ARMED)
        if (left.isEmpty()) return
        val struck = keys(STRUCK)
        prefs.edit()
            .putStringSet(BLOCKED, keys(BLOCKED) + left.intersect(struck))
            .putStringSet(STRUCK, struck + left)
            .putStringSet(ARMED, emptySet())
            .commit()
    }

    private fun keys(name: String): Set<String> = prefs.getStringSet(name, null).orEmpty().toSet()

    private companion object {
        const val ARMED = "armed"
        const val STRUCK = "struck"
        const val BLOCKED = "blocked"
    }
}
