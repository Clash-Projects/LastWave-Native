package com.lastwave.app.data.skin

/**
 * When something in a skin applies: `liked`, `!playing`, `$mode=night`, `$mode!=night`.
 * A name with `$` is one of the skin's settings; the others are the player's state.
 */
data class SkinCondition(val name: String, val value: String? = null, val negate: Boolean = false) {

    /** [state] gives a name's current value, null for one it doesn't know, which counts as off. */
    fun holds(state: (String) -> String?): Boolean {
        val now = state(name)
        val matches = if (value != null) now.equals(value, ignoreCase = true)
        else !now.isNullOrEmpty() && now != "0" && !now.equals("false", ignoreCase = true)
        return matches != negate
    }

    companion object {
        private val Pattern = Regex("""(!?)\s*(\$?[A-Za-z][A-Za-z0-9_-]{0,31})\s*(?:(!?=)\s*(.{0,48}))?""")

        fun parse(raw: String?): SkinCondition? {
            val match = Pattern.matchEntire(raw?.trim() ?: return null) ?: return null
            val (not, name, sign, value) = match.destructured
            return SkinCondition(name.lowercase(), value.trim().takeIf { sign.isNotEmpty() }, (not == "!") != (sign == "!="))
        }
    }
}
