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
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

/** The message is for the maker: it says which part of the module is wrong. */
class InvalidSound(message: String) : Exception(message)

/** One answer of a choice. [number] or [text] is what `"$control"` gives a setting; without either it is the option's place in the list. */
class SoundOption(val label: String, val number: Float? = null, val text: String? = null)

/**
 * Something the listener can set. The engine only sees where it stands between
 * [min] and [max], 0..1. A choice stands at the number of its option, a switch at 0 or 1.
 */
data class SoundControl(
    val id: String,
    val label: String,
    val min: Float,
    val max: Float,
    val default: Float,
    val unit: String? = null,
    val options: List<SoundOption> = emptyList(),
    val isSwitch: Boolean = false,
    /** The slider covers each doubling evenly, as ears do. */
    val isLog: Boolean = false,
    val step: Float = 0f,
    val group: String? = null,
    val about: String? = null,
) {
    fun position(value: Float): Float = ((value - min) / (max - min)).coerceIn(0f, 1f)

    /** What a number outside the engine makes of it. */
    fun number(value: Float): Float = options.getOrNull(value.roundToInt())?.number ?: value

    /** Where the slider stands, 0..1. */
    fun along(value: Float): Float = if (isLog) (ln(value.coerceIn(min, max) / min) / ln(max / min)).coerceIn(0f, 1f) else position(value)

    fun valueAt(along: Float): Float {
        val value = if (isLog) min * exp(along * ln(max / min)) else min + along * (max - min)
        return (if (step > 0f) min + ((value - min) / step).roundToInt() * step else value).coerceIn(min, max)
    }
}

/** Every control's value, by id. */
class SoundPreset(val name: String, val values: Map<String, Float>)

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
    val presets: List<SoundPreset> = emptyList(),
    /** The name of its picture inside the package. */
    val logo: String? = null,
)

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
    private const val MOVER_PARAMS = 6
    private const val MAX_POINTS = 64
    private const val MAX_OPTIONS = 12
    private const val MAX_PRESETS = 16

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
        Kind("drive", Setting("amount", 6f), Setting("shape", 0f, listOf("soft", "tube", "tape", "clip", "fold")), Setting("bias", 0f)),
        Kind("crush", Setting("bits", 8f), Setting("rate", 12000f)),
        Kind(
            "delay",
            Setting("time", 300f), Setting("feedback", 0.3f), Setting("damping", 8000f), Setting("cross", 0f), Setting("offset", 0f),
        ),
        Kind("phaser", Setting("freq", 800f), Setting("feedback", 0.3f)),
        Kind("pan", Setting("position", 0f)),
        Kind("width", Setting("centre", 1f), Setting("sides", 1f)),
        Kind(
            "compressor",
            Setting("threshold", -18f), Setting("ratio", 3f), Setting("attack", 10f), Setting("release", 150f), Setting("makeup", 0f),
            Setting("knee", 0f),
        ),
        Kind("reverb", Setting("space", 1f, listOf("room", "hall", "plate")), Setting("amount", 0.35f)),
        Kind("pitch", Setting("semitones", 0f)),
        Kind("noise", Setting("level", 0.02f), Setting("colour", 0f, listOf("white", "pink", "brown"))),
        Kind("crackle", Setting("level", 0.1f), Setting("rate", 6f)),
        Kind("space", Setting("around", 0f), Setting("up", 0f), Setting("distance", 1f), Setting("spread", 60f)),
        Kind("formula", *SoundFormula.SETTINGS.map { Setting(it, 0f) }.toTypedArray()),
        Kind("gate", Setting("threshold", -40f), Setting("range", 60f), Setting("attack", 1f), Setting("release", 100f)),
        Kind("punch", Setting("attack", 0f), Setting("sustain", 0f)),
        Kind("tone", Setting("shape", 0f, listOf("sine", "triangle", "saw", "square")), Setting("freq", 220f), Setting("level", 0.1f), Setting("apart", 0f)),
        Kind(
            "ambience",
            Setting("size", 1f), Setting("decay", 2f), Setting("predelay", 10f), Setting("damping", 6000f), Setting("lowcut", 120f),
            Setting("motion", 0.3f), Setting("width", 1f),
        ),
        Kind("chorus", Setting("voices", 3f), Setting("rate", 0.6f), Setting("depth", 3f), Setting("delay", 12f), Setting("spread", 1f)),
        Kind("stutter", Setting("hold", 1f), Setting("time", 125f), Setting("reverse", 0f)),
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
        Kind("map", Setting("x", 0f), Setting("smooth", 1f)),
        Kind("formula", *SoundFormula.SETTINGS.map { Setting(it, 0f) }.toTypedArray()),
    )

    private val ID = Regex("[A-Za-z][A-Za-z0-9_-]{0,31}")
    private val LOGO = Regex("[A-Za-z0-9_-]{1,40}\\.(png|webp|jpe?g)")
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
            presets = presets(root, controls),
            logo = root["logo"]?.let { root.string("logo")?.takeIf(LOGO::matches) ?: throw InvalidSound("logo must name a .png, .webp or .jpg next to $MANIFEST") },
        )
    }

    private val CONTROL_KEYS = setOf("id", "label", "type", "min", "max", "default", "unit", "options", "scale", "step", "group", "about")

    private fun control(o: JsonObject): SoundControl {
        val id = o.string("id")?.takeIf(ID::matches) ?: throw InvalidSound("a control has no usable id")
        val where = "control $id"
        o.keys.firstOrNull { it !in CONTROL_KEYS }?.let { throw InvalidSound("$where: there is no setting $it") }
        val type = if ("type" in o) o.string("type") else "slider"
        if (type !in listOf("slider", "switch", "choice")) throw InvalidSound("$where: type is one of slider, switch, choice")
        val options = objectsOrNames(o["options"], where)
        if (type == "choice" && options.size !in 2..MAX_OPTIONS) throw InvalidSound("$where: a choice needs 2 to $MAX_OPTIONS options")
        if (type != "choice" && options.isNotEmpty()) throw InvalidSound("$where: only a choice has options")
        val slider = type == "slider"
        val min = if (slider) o.float("min") ?: 0f else 0f
        val max = if (slider) o.float("max") ?: 1f else if (type == "switch") 1f else options.size - 1f
        if (max <= min) throw InvalidSound("$where: max must be above min")
        val log = when (o["scale"]?.let { o.string("scale") }) {
            null -> if ("scale" in o) throw InvalidSound("$where: scale is linear or log") else false
            "linear" -> false
            "log" -> if (min > 0f) true else throw InvalidSound("$where: a log scale needs a min above 0")
            else -> throw InvalidSound("$where: scale is linear or log")
        }
        val control = SoundControl(
            id = id,
            label = o.string("label")?.take(32) ?: id,
            min = min,
            max = max,
            default = min,
            unit = o.string("unit")?.take(12),
            options = options,
            isSwitch = type == "switch",
            isLog = log,
            step = o.float("step")?.coerceAtLeast(0f) ?: 0f,
            group = o.string("group")?.trim()?.take(32)?.ifEmpty { null },
            about = o.string("about")?.trim()?.take(160)?.ifEmpty { null },
        )
        return o["default"]?.let { control.copy(default = control.read(it, "$where: default")) } ?: control
    }

    /** `["Small", { "label": "Big", "value": 3 }]` */
    private fun objectsOrNames(element: JsonElement?, where: String): List<SoundOption> {
        if (element == null) return emptyList()
        val list = element as? JsonArray ?: throw InvalidSound("$where: options must be a list")
        return list.map { option ->
            val o = option as? JsonObject
            val label = (if (o != null) o.string("label") else (option as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull)
                ?.trim()?.take(24)?.ifEmpty { null } ?: throw InvalidSound("$where: an option has no label")
            SoundOption(label, o?.float("value"), o?.string("value"))
        }.also { options ->
            if (options.distinctBy { it.label }.size < options.size) throw InvalidSound("$where: two options have the same label")
        }
    }

    /** A value as a maker writes it: a number, true or false, or the label of an option. */
    private fun SoundControl.read(element: JsonElement, where: String): Float {
        val primitive = element as? JsonPrimitive
        val value = when {
            primitive == null -> null
            isSwitch -> primitive.takeUnless { it.isString }?.booleanOrNull?.let { if (it) 1f else 0f }
            options.isNotEmpty() -> options.indexOfFirst { primitive.isString && it.label == primitive.contentOrNull }.takeIf { it >= 0 }?.toFloat()
            else -> primitive.takeUnless { it.isString }?.floatOrNull?.takeIf { it.isFinite() }
        }
        return value?.coerceIn(min, max) ?: throw InvalidSound(
            when {
                isSwitch -> "$where must be true or false"
                options.isNotEmpty() -> "$where is one of ${options.joinToString { it.label }}"
                else -> "$where must be a number"
            },
        )
    }

    private fun presets(root: JsonObject, controls: List<SoundControl>): List<SoundPreset> {
        val presets = objects(root["presets"], "presets").map { o ->
            val name = o.string("name")?.trim()?.take(24)?.ifEmpty { null } ?: throw InvalidSound("a preset has no name")
            val values = o["values"] as? JsonObject ?: throw InvalidSound("preset $name has no values")
            values.keys.firstOrNull { key -> controls.none { it.id == key } }?.let { throw InvalidSound("preset $name: there is no control $it") }
            SoundPreset(name, controls.associate { it.id to (values[it.id]?.let { value -> it.read(value, "preset $name: ${it.id}") } ?: it.default) })
        }
        if (presets.size > MAX_PRESETS) throw InvalidSound("there are more than $MAX_PRESETS presets")
        if (presets.distinctBy { it.name }.size < presets.size) throw InvalidSound("two presets have the same name")
        return presets
    }

    private fun transitions(root: JsonObject, controls: List<SoundControl>): SoundTransitions {
        fun part(name: String, vararg keys: String): JsonObject? {
            val element = root[name] ?: return null
            val o = element as? JsonObject ?: throw InvalidSound("$name must be an object")
            o.keys.firstOrNull { it !in keys }?.let { throw InvalidSound("$name: there is no setting $it") }
            return o
        }
        fun JsonObject.control(name: String, key: String): SoundControl? = string(key)?.takeIf { it.startsWith('$') }?.let { text ->
            controls.firstOrNull { "$" + it.id == text } ?: throw InvalidSound("$name: there is no control $text")
        }
        fun seconds(o: JsonObject?, name: String): SoundNumber? {
            if (o == null || "seconds" !in o) return null
            return SoundNumber(o.float("seconds") ?: 0f, o.control(name, "seconds").also {
                if (it == null && o.float("seconds") == null) throw InvalidSound("$name: seconds must be a number or a \$control")
            })
        }
        fun switch(o: JsonObject?, name: String, key: String): SoundNumber? {
            if (o == null || key !in o) return null
            o.control(name, key)?.let { return SoundNumber(0f, it) }
            return SoundNumber(if (o.bool(key) ?: throw InvalidSound("$name: $key must be true, false or a \$control")) 1f else 0f)
        }
        fun shape(name: String?): CrossfadeShape = CrossfadeShape.entries.firstOrNull { it.name.lowercase() == name }
            ?: throw InvalidSound("crossfade: curve is one of ${CrossfadeShape.entries.joinToString { it.name.lowercase() }}")
        val crossfade = part("crossfade", "seconds", "curve")
        val autoMix = part("automix", "seconds", "bassSwap", "beatMatch")
        val curve = crossfade?.control("crossfade", "curve")
        if (curve != null && curve.options.isEmpty()) throw InvalidSound("crossfade: curve can only follow a choice")
        return SoundTransitions(
            crossfadeSeconds = seconds(crossfade, "crossfade"),
            crossfadeCurve = curve,
            crossfadeShapes = when {
                crossfade == null || "curve" !in crossfade -> emptyList()
                curve == null -> listOf(shape(crossfade.string("curve")))
                else -> curve.options.map { shape(it.text) }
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

        /** Look-ups made for `pick` and for choices: which control, and the points. They play between the controls and the maker's movers. */
        private val picks = ArrayList<Pair<Int, List<Float>>>()
        private var pickCount = 0

        fun compile(): FloatArray {
            write()
            if (picks.isEmpty()) return out.toFloatArray()
            // Only now is it known how many there are, and so where the movers behind them stand.
            pickCount = picks.size
            picks.clear()
            out.clear()
            write()
            return out.toFloatArray()
        }

        private fun write() {
            // One that only changes how songs meet needs none.
            if (blocks.isEmpty() && "crossfade" !in root && "automix" !in root) throw InvalidSound("the module has no blocks")
            // The controls come first, as movers of their own.
            put(blocks.size, controls.size + pickCount + movers.size, controls.size)
            blocks.forEachIndexed(::block)
            controls.indices.forEach { knob ->
                put(KNOB, 0)
                repeat(MOVER_PARAMS) { fixed(if (it == 0) knob.toFloat() else 0f) }
                put(0, 0)
            }
            // Written with the blocks and movers that use them, so those are read first.
            val at = out.size
            movers.forEachIndexed(::mover)
            val after = out.subList(at, out.size).toList()
            while (out.size > at) out.removeAt(out.size - 1)
            picks.forEach { (knob, points) ->
                put(MOVERS.indexOfFirst { it.name == "map" }, 0)
                follow(0f, knob, 1f)
                repeat(MOVER_PARAMS - 1) { fixed(0f) }
                put(0, points.size)
                out += points
            }
            out += after
            controls.forEach { out += it.position(it.default) }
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
            steps(formula, where)
        }

        private fun steps(text: String?, where: String) {
            val steps = text?.let {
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
            val formula = o.string("formula")
            if ((MOVERS[type].name == "formula") != (formula != null)) throw InvalidSound("$where: only a formula mover has a formula, and it needs one")
            if ((MOVERS[type].name == "map") != ("points" in o)) throw InvalidSound("$where: only a map has points, and it needs them")
            checkKeys(o, MOVERS[type], where, "listen", "formula", "points")
            put(type, o.string("listen")?.let { source(it, blocks.size, where) } ?: 0)
            settings(o, MOVERS[type], MOVER_PARAMS, index, where)
            steps(formula, where)
            val points = (o["points"] as? JsonArray).orEmpty().map { point ->
                (point as? JsonPrimitive)?.takeUnless { it.isString }?.floatOrNull?.takeIf { it in 0f..1f } ?: throw InvalidSound("$where: points go from 0 to 1")
            }
            if ("points" in o && points.size !in 1..MAX_POINTS) throw InvalidSound("$where: it needs 1 to $MAX_POINTS points")
            put(points.size)
            out += points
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

        /**
         * `0.5`, `true`, `"hall"`, `"$control"`, `{ "from": 0, "to": 360, "by": "mover or $control" }`,
         * or `{ "pick": "$choice", "values": [1, 5, 9] }`.
         */
        private fun write(value: JsonElement, setting: Setting, moversBefore: Int, where: String) {
            if (value is JsonObject && "pick" in value) {
                value.keys.firstOrNull { it != "pick" && it != "values" }?.let { throw InvalidSound("$where: there is no $it here") }
                val index = knob(value.string("pick").orEmpty(), where)
                val count = if (controls[index].isSwitch) 2 else controls[index].options.size
                if (count == 0) throw InvalidSound("$where: only a choice or a switch can pick")
                val values = (value["values"] as? JsonArray).orEmpty()
                if (values.size != count) throw InvalidSound("$where: ${controls[index].id} needs $count values")
                return pick(index, values.map { plain(it, setting, where) })
            }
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
                    controls.size + pickCount + index
                }
                return follow(from, follows, to - from)
            }
            val primitive = value as? JsonPrimitive ?: throw InvalidSound("$where: this is not a value")
            val text = primitive.contentOrNull.orEmpty()
            if (primitive.isString && text.startsWith('$')) {
                val index = knob(text, where)
                val control = controls[index]
                if (control.options.isEmpty()) return follow(control.min, index, control.max - control.min)
                return pick(index, control.options.mapIndexed { place, option ->
                    when {
                        option.text != null -> plain(JsonPrimitive(option.text), setting, where)
                        else -> option.number ?: place.toFloat()
                    }
                })
            }
            fixed(plain(value, setting, where))
        }

        private fun plain(value: JsonElement, setting: Setting, where: String): Float {
            val primitive = value as? JsonPrimitive ?: throw InvalidSound("$where: this is not a value")
            val text = primitive.contentOrNull.orEmpty()
            if (setting.choices != null) {
                val choice = setting.choices.indexOf(text)
                if (choice < 0) throw InvalidSound("$where: choose one of ${setting.choices.joinToString()}")
                return choice.toFloat()
            }
            if (!primitive.isString) primitive.booleanOrNull?.let { return if (it) 1f else 0f }
            return primitive.takeUnless { it.isString }?.floatOrNull?.takeIf { it.isFinite() } ?: throw InvalidSound("$where: $text is not a number")
        }

        /** One value per option. The engine looks up 0..1, so what the setting covers goes with the setting. */
        private fun pick(control: Int, values: List<Float>) {
            val low = values.min()
            val span = values.max() - low
            follow(low, controls.size + picks.size, span)
            picks += control to values.map { if (span > 0f) ((it - low) / span).coerceIn(0f, 1f) else 0f }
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
