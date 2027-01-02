package com.lastwave.app.data.local

import android.content.Context
import com.lastwave.app.BuildConfig

internal enum class SetupStep { WELCOME, NAME, ACCOUNT, SERVICES, TASTE, ARTISTS, SOUND, APPEARANCE, PLAYER, ACCESS, READY }

internal fun setupSteps(imported: Boolean) = SetupStep.entries.filterNot {
    imported && (it == SetupStep.SOUND || it == SetupStep.APPEARANCE || it == SetupStep.PLAYER)
}

internal fun needsSetup(saved: String?, installed: Long, updated: Long): Boolean =
    if (saved == null) installed > 0 && installed == updated
    else SetupStep.entries.any { it.name == saved }

internal fun canContinue(step: SetupStep, connected: Boolean, guest: Boolean) =
    step != SetupStep.ACCOUNT || connected || guest

internal class FirstRun(context: Context) {
    private val prefs = context.getSharedPreferences("first_wave", Context.MODE_PRIVATE)

    // Decide once. An update during setup must preserve the unfinished page.
    fun initialize(context: Context) {
        if (BuildConfig.ANDROID_TV || prefs.contains("step")) return
        val fresh = runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            needsSetup(null, info.firstInstallTime, info.lastUpdateTime)
        }.getOrDefault(false)
        prefs.edit().putString("step", if (fresh) SetupStep.WELCOME.name else "legacy").apply()
    }

    val step get() = SetupStep.entries.find { it.name == prefs.getString("step", null) }
    val completed get() = prefs.getString("step", null) == "done"
    val imported get() = prefs.getBoolean("imported", false)
    val guest get() = prefs.getBoolean("guest", false)
    val genres get() = prefs.getStringSet("genres", emptySet()).orEmpty()
    val moods get() = prefs.getStringSet("moods", emptySet()).orEmpty()
    // Newline separated: artist names may contain commas ("Tyler, The Creator").
    val artists get() = prefs.getString("artists", "").orEmpty().split('\n').filter { it.isNotBlank() }
    /** True only when the name was entered after setup disclosed that usage statistics include it. */
    val shareName get() = prefs.getBoolean("share_name", false)
    var name: String
        get() = prefs.getString("name", "").orEmpty()
        set(value) = prefs.edit()
            .putString("name", value.trim())
            .putBoolean("share_name", value.isNotBlank())
            .apply()

    fun move(step: SetupStep, guest: Boolean = this.guest) {
        prefs.edit().putString("step", step.name).putBoolean("guest", guest).apply()
    }

    fun importedSettings() {
        if (step == SetupStep.WELCOME) prefs.edit().putBoolean("imported", true).apply()
    }

    fun taste(genres: Set<String>, moods: Set<String>, artists: List<String>) {
        prefs.edit().putStringSet("genres", genres).putStringSet("moods", moods)
            .putString("artists", artists.joinToString("\n")).apply()
    }

    fun queries(): List<String> {
        val names = artists.take(5)
        val styles = genres.sorted()
        val types = moods.sorted()
        return buildList {
            names.forEach { add("$it songs") }
            repeat(maxOf(styles.size, types.size)) { i ->
                add(listOfNotNull(types.getOrNull(i), styles.getOrNull(i), "songs").joinToString(" "))
            }
        }
    }

    fun complete() = prefs.edit().putString("step", "done").apply()
}
