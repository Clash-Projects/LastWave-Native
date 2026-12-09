package com.lastwave.app.ui.common

import androidx.compose.ui.graphics.Color

/** A colour pair and an emoji for each DJ mood, shared by the DJ sheet and the radios shelf so they look related. */
object MoodStyle {
    class Look(val emoji: String, val a: Color, val b: Color)

    private val looks = mapOf(
        "happy" to Look("😊", Color(0xFFFFB347), Color(0xFFFF5E87)),
        "energetic" to Look("⚡", Color(0xFFFF5E3A), Color(0xFFF107A3)),
        "party" to Look("🎉", Color(0xFFB620E0), Color(0xFF4F6BFF)),
        "chill" to Look("🌊", Color(0xFF2EC4B6), Color(0xFF3A7BD5)),
        "focus" to Look("🎯", Color(0xFF4F6BFF), Color(0xFF1B2A6B)),
        "melancholy" to Look("🌧️", Color(0xFF5B6BA8), Color(0xFF2B1B7A)),
        "sleep" to Look("🌙", Color(0xFF6A4FD8), Color(0xFF14123A)),
    )
    private val fallback = Look("🎵", Color(0xFF7B2FF7), Color(0xFFF107A3))

    fun of(mood: String): Look = looks[mood.lowercase()] ?: fallback
}
