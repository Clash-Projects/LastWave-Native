package com.lastwave.app.data.sound

import com.lastwave.app.data.skin.bool
import com.lastwave.app.data.skin.float
import com.lastwave.app.data.skin.string
import com.lastwave.app.playback.CrossfadeShape
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull

/** The message is for the maker: it says which part of the module is wrong. */
class InvalidSound(message: String) : Exception(message)

/** A knob the maker gives the listener. The engine only sees where it stands between [min] and [max], 0..1. */
data class SoundControl(val id: String, val label: String, val min: Float, val max: Float, val default: Float, val unit: String? = null) {
    fun position(value: Float): Float = ((value - min) / (max - min)).coerceIn(0f, 1f)
}

/** A sound module. [program] is what the native engine plays, see SoundProgram::decode in SoundGraph.cpp. */
class SoundSpec(
    val id: String,
    val name: String,
    val author: String?,
    val version: String?,
    /** One or two sentences for the list. */
    val about: String?,
    val controls: List<SoundControl>,
    val program: FloatArray,
    val transitions: SoundTransitions = SoundTransitions(),
) {
    /** Comes with the app, so it cannot be deleted. */
    var isBundled: Boolean = false
        internal set
}

/**
 * Reads `sound.json`. Unlike a skin, a module with a mistake is refused with
 * the reason: half a sound chain can sound far worse than none.
 */
object SoundParser {

    const val MANIFEST = "sound.json"
    const val FORMAT = 1

    /** The name of the untouched song, for `in`, `with` and `listen`. */
    private const val SONG = "song"
    private const val MIX = "mix"
    private const val PARAMS = 8
    private const val MIX_PARAM = 7
    private const val MOVER_PARAMS = 3

    private class Setting(val name: String, val default: Float, val choices: List<String>? = null)
    private class Kind(val name: String, vararg val settings: Setting)

    // Both lists are in the order of SoundBlock and SoundMover in SoundGraph.h.
    private val BLOCKS = listOf(
        Kind("mix", Setting("level", 1f), Setting("withLevel", 1f)),
        Kind("gain", Setting("level", 1f)),
        Kind(
            "filter",
            Setting("shape", 0f, listOf("lowpass", "highpass", "bandpass", "notch", "peak", "lowshelf", "highshelf")),
            Setting("freq", 1000f), Setting("q", 0.707f), Setting("gain", 0f),
        ),
        Kind("drive", Setting("amount", 6f)),
        Kind("crush", Setting("bits", 8f), Setting("rate", 12000f)),
        Kind("delay", Setting("time", 300f), Setting("feedback", 0.3f), Setting("damping", 8000f), Setting("cross", 0f)),
        Kind("phaser", Setting("freq", 800f), Setting("feedback", 0.3f)),
        Kind("pan", Setting("position", 0f)),
        Kind("width", Setting("centre", 1f), Setting("sides", 1f)),
        Kind(
            "compressor",
            Setting("threshold", -18f), Setting("ratio", 3f), Setting("attack", 10f), Setting("release", 150f), Setting("makeup", 0f),
        ),
        Kind("reverb", Setting("space", 1f, listOf("room", "hall", "plate")), Setting("amount", 0.35f)),
        Kind("pitch", Setting("semitones", 0f)),
        Kind("noise", Setting("level", 0.02f)),
        Kind("crackle", Setting("level", 0.1f), Setting("rate", 6f)),
        Kind("space", Setting("around", 0f), Setting("up", 0f), Setting("distance", 1f), Setting("spread", 60f)),
        Kind("formula", *SoundFormula.SETTINGS.map { Setting(it, 0f) }.toTypedArray()),
    )
    private const val KNOB = 0
    private val MOVERS = listOf(
        Kind("knob"),
        Kind("wave", Setting("shape", 0f, listOf("sine", "triangle", "circle", "square")), Setting("rate", 0.2f), Setting("phase", 0f)),
        Kind("drift", Setting("rate", 0.2f)),
        Kind("level", Setting("attack", 10f), Setting("release", 200f), Setting("gain", 1f)),
        Kind("beat", Setting("release", 200f)),
        Kind("math", Setting("x", 1f), Setting("y", 1f), Setting("add", 0f)),
        Kind("blend", Setting("when", 0f, listOf("leaving", "arriving"))),
    )

    private val ID = Regex("[A-Za-z][A-Za-z0-9_-]{0,31}")
    private val json = Json { isLenient = true }

    fun parse(text: String): SoundSpec {
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()
            ?: throw InvalidSound("$MANIFEST is not a JSON object")
        val format = root.float("format")?.toInt() ?: FORMAT
        if (format > FORMAT) throw InvalidSound("this module needs a newer LastWave (format $format)")
        val name = root.string("name")?.trim()?.take(48)?.takeIf { it.isNotEmpty() } ?: throw InvalidSound("the module has no name")
        val controls = objects(root["controls"], "controls").map(::control)
        controls.groupBy { it.id }.values.firstOrNull { it.size > 1 }?.let { throw InvalidSound("two controls are called ${it[0].id}") }
        return SoundSpec(
            id = root.string("id")?.takeIf(ID::matches) ?: throw InvalidSound("the module has no usable id"),
            name = name,
            author = root.string("author")?.take(48),
            version = root.string("version")?.take(16),
            about = root.string("about")?.trim()?.take(160)?.ifEmpty { null },
            controls = controls,
            program = Compiler(controls, root).compile(),
            transitions = transitions(root, controls),
        )
    }

    private fun control(o: JsonObject): SoundControl {
        val id = o.string("id")?.takeIf(ID::matches) ?: throw InvalidSound("a control has no usable id")
        val min = o.float("min") ?: 0f
        val max = o.float("max") ?: 1f
        if (max <= min) throw InvalidSound("control $id: max must be above min")
        return SoundControl(id, o.string("label")?.take(32) ?: id, min, max, (o.float("default") ?: min).coerceIn(min, max), o.string("unit")?.take(12))
    }

    private fun transitions(root: JsonObject, controls: List<SoundControl>): SoundTransitions {
        fun part(name: String, vararg keys: String): JsonObject? {
            val element = root[name] ?: return null
            val o = element as? JsonObject ?: throw InvalidSound("$name must be an object")
            o.keys.firstOrNull { it !in keys }?.let { throw InvalidSound("$name: there is no setting $it") }
            return o
        }
        fun seconds(o: JsonObject?, name: String): SoundNumber? {
            val text = o?.string("seconds")
            return when {
                o == null || "seconds" !in o -> null
                text == null -> SoundNumber(o.float("seconds") ?: throw InvalidSound("$name: seconds must be a number or a \$control"))
                else -> SoundNumber(0f, controls.firstOrNull { "$" + it.id == text } ?: throw InvalidSound("$name: there is no control $text"))
            }
        }
        fun switch(o: JsonObject?, name: String, key: String): Boolean? =
            if (o == null || key !in o) null else o.bool(key) ?: throw InvalidSound("$name: $key must be true or false")
        val crossfade = part("crossfade", "seconds", "curve")
        val autoMix = part("automix", "seconds", "bassSwap", "beatMatch")
        return SoundTransitions(
            crossfadeSeconds = seconds(crossfade, "crossfade"),
            crossfadeShape = crossfade?.get("curve")?.let { _ ->
                CrossfadeShape.entries.firstOrNull { it.name.lowercase() == crossfade.string("curve") }
                    ?: throw InvalidSound("crossfade: curve is one of ${CrossfadeShape.entries.joinToString { it.name.lowercase() }}")
            },
            autoMixSeconds = seconds(autoMix, "automix"),
            bassSwap = switch(autoMix, "automix", "bassSwap"),
            beatMatch = switch(autoMix, "automix", "beatMatch"),
        )
    }

    private fun objects(element: JsonElement?, key: String): List<JsonObject> {
        if (element == null) return emptyList()
        val list = element as? JsonArray ?: throw InvalidSound("$key must be a list")
        return list.map { it as? JsonObject ?: throw InvalidSound("$key holds something that is not an object") }
    }

    private class Compiler(private val controls: List<SoundControl>, private val root: JsonObject) {
        private val blocks = objects(root["blocks"], "blocks")
        private val movers = objects(root["movers"], "movers")
        private val blockIds = names(blocks, "block")
        private val moverIds = names(movers, "mover")
        private val out = ArrayList<Float>()

        fun compile(): FloatArray {
            // One that only changes how songs meet needs none.
            if (blocks.isEmpty() && "crossfade" !in root && "automix" !in root) throw InvalidSound("the module has no blocks")
            // The controls come first, as movers of their own.
            put(blocks.size, controls.size + movers.size, controls.size)
            blocks.forEachIndexed(::block)
            controls.indices.forEach { knob ->
                put(KNOB, 0)
                repeat(MOVER_PARAMS) { fixed(if (it == 0) knob.toFloat() else 0f) }
            }
            movers.forEachIndexed(::mover)
            controls.forEach { out += it.position(it.default) }
            return out.toFloatArray()
        }

        private fun names(parts: List<JsonObject>, what: String): List<String?> {
            val ids = parts.map { part ->
                part.string("id")?.also { if (!ID.matches(it) || it == SONG) throw InvalidSound("a $what cannot be called $it") }
            }
            ids.filterNotNull().groupBy { it }.values.firstOrNull { it.size > 1 }?.let { throw InvalidSound("two ${what}s are called ${it[0]}") }
            return ids
        }

        private fun block(index: Int, o: JsonObject) {
            val type = kind(BLOCKS, o, "block ${index + 1}")
            val where = "block ${blockIds[index] ?: (index + 1)} (${BLOCKS[type].name})"
            val formula = o.string("formula")
            if ((BLOCKS[type].name == "formula") != (formula != null)) throw InvalidSound("$where: only a formula block has a formula, and it needs one")
            checkKeys(o, BLOCKS[type], where, "in", "with", "formula", MIX)
            // Without `in`, a block follows the one written before it.
            put(type, o.string("in")?.let { source(it, index, where) } ?: index, o.string("with")?.let { source(it, index, where) } ?: -1)
            settings(o, BLOCKS[type], PARAMS, movers.size, where)
            val steps = formula?.let {
                try {
                    SoundFormula.compile(it)
                } catch (e: InvalidSound) {
                    throw InvalidSound("$where: ${e.message}")
                }
            }.orEmpty()
            put(steps.size / 2)
            out += steps
        }

        private fun mover(index: Int, o: JsonObject) {
            val type = kind(MOVERS, o, "mover ${index + 1}")
            val where = "mover ${moverIds[index] ?: (index + 1)} (${MOVERS[type].name})"
            checkKeys(o, MOVERS[type], where, "listen")
            put(type, o.string("listen")?.let { source(it, blocks.size, where) } ?: 0)
            settings(o, MOVERS[type], MOVER_PARAMS, index, where)
        }

        private fun kind(kinds: List<Kind>, o: JsonObject, where: String): Int {
            val name = o.string("type")
            val type = kinds.indexOfFirst { it.name == name }
            // A knob is made by a control, never by hand.
            if (type < 0 || kinds[type].name == "knob") throw InvalidSound("$where: there is no type ${name ?: "given"}")
            return type
        }

        private fun checkKeys(o: JsonObject, kind: Kind, where: String, vararg also: String) {
            o.keys.firstOrNull { key -> key != "id" && key != "type" && key !in also && kind.settings.none { it.name == key } }
                ?.let { throw InvalidSound("$where: there is no setting $it") }
        }

        /** 0 is the song and block n is n, counting from 1. Only the first [before] blocks can be heard. */
        private fun source(id: String, before: Int, where: String): Int {
            if (id == SONG) return 0
            val index = blockIds.indexOf(id)
            if (index < 0) throw InvalidSound("$where: there is no block $id")
            if (index >= before) throw InvalidSound("$where: $id must come before it")
            return index + 1
        }

        private fun settings(o: JsonObject, kind: Kind, count: Int, moversBefore: Int, where: String) {
            for (slot in 0 until count) {
                val setting = kind.settings.getOrNull(slot)
                    ?: if (count == PARAMS && slot == MIX_PARAM) Setting(MIX, 1f) else null
                val value = setting?.let { o[it.name] }
                if (setting == null || value == null) fixed(setting?.default ?: 0f) else write(value, setting, moversBefore, "$where, ${setting.name}")
            }
        }

        /** `0.5`, `"hall"`, `"$control"`, or `{ "from": 0, "to": 360, "by": "mover or $control" }`. */
        private fun write(value: JsonElement, setting: Setting, moversBefore: Int, where: String) {
            if (value is JsonObject) {
                value.keys.firstOrNull { it != "from" && it != "to" && it != "by" }?.let { throw InvalidSound("$where: there is no $it here") }
                val from = value.float("from") ?: throw InvalidSound("$where: from must be a number")
                val to = value.float("to") ?: throw InvalidSound("$where: to must be a number")
                val by = value.string("by") ?: throw InvalidSound("$where: by must name a mover or a \$control")
                val follows = if (by.startsWith('$')) {
                    knob(by, where)
                } else {
                    val index = moverIds.indexOf(by)
                    if (index < 0) throw InvalidSound("$where: there is no mover $by")
                    if (index >= moversBefore) throw InvalidSound("$where: mover $by must come before it")
                    controls.size + index
                }
                return follow(from, follows, to - from)
            }
            val primitive = value as? JsonPrimitive ?: throw InvalidSound("$where: this is not a value")
            val text = primitive.contentOrNull.orEmpty()
            if (primitive.isString && text.startsWith('$')) {
                val index = knob(text, where)
                return follow(controls[index].min, index, controls[index].max - controls[index].min)
            }
            if (setting.choices != null) {
                val choice = setting.choices.indexOf(text)
                if (choice < 0) throw InvalidSound("$where: choose one of ${setting.choices.joinToString()}")
                return fixed(choice.toFloat())
            }
            fixed(primitive.takeUnless { it.isString }?.floatOrNull?.takeIf { it.isFinite() } ?: throw InvalidSound("$where: $text is not a number"))
        }

        private fun knob(reference: String, where: String): Int {
            val index = controls.indexOfFirst { it.id == reference.drop(1) }
            if (index < 0) throw InvalidSound("$where: there is no control ${reference.drop(1)}")
            return index
        }

        private fun fixed(value: Float) = follow(value, -1, 0f)

        private fun follow(base: Float, mover: Int, depth: Float) {
            out += base
            out += mover.toFloat()
            out += depth
        }

        private fun put(vararg numbers: Int) = numbers.forEach { out += it.toFloat() }
    }
}
