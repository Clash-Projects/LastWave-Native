/*
 * Copyright (C) 2026 LastWave Authors (https://github.com/Clash-Projects/LastWave-Native)
 *
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * This file is part of LastWave.
 *
 * LastWave is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3 of the License.
 *
 * LastWave is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with LastWave. If not, see <https://www.gnu.org/licenses/>.
 */

package com.lastwave.app.playback

import android.os.SystemClock
import java.util.concurrent.ConcurrentHashMap

/**
 * Retries a direct open that Android refused. Phones often have a single direct
 * output and free it a moment after the previous track is released, so one
 * refusal proves nothing. Only a format refused on [MAX_REFUSALS] separate songs
 * is left alone, so phones without a direct output don't pay the wait forever.
 */
internal class DirectOpenRetry(private val sleep: (Long) -> Unit = SystemClock::sleep) {
    private val refusals = ConcurrentHashMap<String, Int>()

    fun isBlocked(key: String): Boolean = (refusals[key] ?: 0) >= MAX_REFUSALS

    fun anyRefused(prefix: String): Boolean = refusals.keys.any { it.startsWith(prefix) }

    fun clear() = refusals.clear()

    /** Counts one refusal of [key]. True once it is blocked. */
    fun refuse(key: String): Boolean {
        refusals[key] = (refusals[key] ?: 0) + 1
        return isBlocked(key)
    }

    /** [key] opened: earlier refusals were temporary. */
    fun accept(key: String) {
        refusals.remove(key)
    }

    /** First non-null [attempt], waiting between tries. Null when refused, or no longer [stillWanted]. */
    fun <T : Any> open(key: String, stillWanted: () -> Boolean, attempt: () -> T?): T? {
        for (waitMs in WAITS_MS) {
            if (waitMs > 0L) sleep(waitMs)
            if (!stillWanted()) return null
            attempt()?.let {
                accept(key)
                return it
            }
        }
        refuse(key)
        return null
    }

    companion object {
        const val MAX_REFUSALS = 3
        private val WAITS_MS = longArrayOf(0L, 100L, 200L)
    }
}
