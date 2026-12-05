package com.lastwave.app.playback

internal fun queueDisplayNumbers(keys: List<String>, originalOrder: List<String>?): List<Int> {
    if (originalOrder == null) return keys.indices.map { it + 1 }
    val positions = mutableMapOf<String, ArrayDeque<Int>>()
    originalOrder.forEachIndexed { index, key -> positions.getOrPut(key) { ArrayDeque() }.addLast(index + 1) }
    var nextNumber = originalOrder.size + 1
    return keys.map { key -> positions[key]?.removeFirstOrNull() ?: nextNumber++ }
}
