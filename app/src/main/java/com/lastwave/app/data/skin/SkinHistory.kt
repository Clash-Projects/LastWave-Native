package com.lastwave.app.data.skin

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject

/** The patch that puts [base] back after [patch] was merged into it. */
internal fun inversePatch(base: JsonObject, patch: JsonObject): JsonObject = JsonObject(
    patch.mapValues { (key, value) ->
        val before = base[key]
        if (before is JsonObject && value is JsonObject) inversePatch(before, value) else before ?: JsonNull
    },
)

/** The editor's undo and redo steps, each kept as the patch that takes it. */
internal class SkinHistory(private val limit: Int = 50) {
    private val undo = ArrayDeque<JsonObject>()
    private val redo = ArrayDeque<JsonObject>()

    val canUndo get() = undo.isNotEmpty()
    val canRedo get() = redo.isNotEmpty()

    /** [back] undoes [patch], which was just applied; one that changed nothing is its own inverse and no step. */
    fun record(patch: JsonObject, back: JsonObject) {
        if (back == patch) return
        undo.addLast(back)
        if (undo.size > limit) undo.removeFirst()
        redo.clear()
    }

    /** Takes one step; [apply] merges its patch and returns that patch's inverse. A step that fails stays. */
    suspend fun step(back: Boolean, apply: suspend (JsonObject) -> JsonObject) {
        val source = if (back) undo else redo
        val inverse = apply(source.lastOrNull() ?: return)
        source.removeLast()
        (if (back) redo else undo).addLast(inverse)
    }
}
