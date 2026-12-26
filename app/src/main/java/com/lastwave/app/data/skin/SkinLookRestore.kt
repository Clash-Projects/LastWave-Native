package com.lastwave.app.data.skin

/**
 * What a skin's looks did to one app setting. [original] is the user's own value (null: never set),
 * [set] what the skin wants there, [prior] what the setting held just before that write. Until the
 * write is [confirmed], either [prior] or [set] still counts as the skin's doing. [released] means the
 * user changed the setting by hand while the skin held it: theirs stays, and nothing is put back.
 */
data class LookBackup(
    val original: String?,
    val set: String,
    val prior: String?,
    val confirmed: Boolean,
    val released: Boolean = false,
)

/** The app's settings, values tagged as in [SkinLooks]; null removes one. */
interface LookSettings {
    suspend fun read(keys: Set<String>): Map<String, String>
    suspend fun write(changes: Map<String, String?>)
}

/** Backups that survive process death: [put] is on disk when it returns; null forgets one. */
interface LookBackups {
    fun all(): Map<String, LookBackup>
    fun put(key: String, backup: LookBackup?)
}

/**
 * Brings the app's settings in line with what the skins on want, and puts the user's own values back
 * once no skin wants a setting. Every backup is written before the change it guards, so a crash at any
 * point leaves a state the next [sync] finishes; running it twice changes nothing.
 */
class SkinLookRestore(private val settings: LookSettings, private val backups: LookBackups) {

    suspend fun sync(desired: Map<String, String>) {
        val saved = backups.all()
        val now = settings.read(desired.keys + saved.keys)

        val gone = saved.filterKeys { it !in desired }
        val restores = gone.filter { (key, b) -> !b.released && b.ours(now[key]) }.mapValues { it.value.original }
        // Values first, then the backups: a crash between leaves backups whose value is already back.
        if (restores.isNotEmpty()) settings.write(restores)
        gone.keys.forEach { backups.put(it, null) }

        val writes = mutableMapOf<String, String?>()
        val pending = mutableMapOf<String, LookBackup>()
        for ((key, want) in desired) {
            val cur = now[key]
            val b = saved[key]
            val next = when {
                b == null || (b.released && b.set != want) -> LookBackup(cur, want, cur, confirmed = false)
                b.released -> null
                !b.ours(cur) -> { backups.put(key, b.copy(set = want, released = true)); null }
                b.confirmed && b.set == want && cur == want -> null
                else -> b.copy(set = want, prior = cur, confirmed = false)
            } ?: continue
            backups.put(key, next)
            pending[key] = next
            if (cur != want) writes[key] = want
        }
        if (writes.isNotEmpty()) settings.write(writes)
        pending.forEach { (key, b) -> backups.put(key, b.copy(confirmed = true)) }
    }

    private fun LookBackup.ours(cur: String?) = cur == set || (!confirmed && cur == prior)
}
