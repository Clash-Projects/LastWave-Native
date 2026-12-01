package com.lastwave.app.playback.auto

/** Demand-driven only: expiry is checked on access, with no timer or scope. */
internal class AutoBrowseCache<T>(
    private val capacity: Int,
    private val ttlMs: Long,
    private val clock: () -> Long,
) {
    private data class CacheEntry<T>(val value: T, val savedAt: Long)
    private val entries = object : LinkedHashMap<String, CacheEntry<T>>(capacity, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry<T>>?): Boolean =
            size > capacity
    }

    @Synchronized
    fun get(key: String): T? {
        val entry = entries[key] ?: return null
        if (clock() - entry.savedAt >= ttlMs) {
            entries.remove(key)
            return null
        }
        return entry.value
    }

    @Synchronized
    fun put(key: String, value: T) {
        entries[key] = CacheEntry(value, clock())
    }

    @Synchronized
    fun clear() = entries.clear()
}
