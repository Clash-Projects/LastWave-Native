package com.lastwave.app.ui.skin

/** A number, vector or colour a shader asks to be told. */
internal data class SkinUniform(val components: Int, val isInt: Boolean = false, val isColor: Boolean = false)

/**
 * What an AGSL shader declares, and the same shader as GLSL ES 3.00 for Android without AGSL.
 * The translation renames types and the clashing names, and rewrites `main`; anything it can't
 * carry over is refused with a reason, and what slips through fails to compile on the GPU driver.
 */
internal class SkinShaderSource(agsl: String) {

    // Comments go, their line breaks stay, so a compiler's line numbers still match the skin's file.
    private val code = Comment.replace(agsl) { c -> " " + "\n".repeat(c.value.count { it == '\n' }) }
    private val tokens = Token.findAll(code).map { it.value }.toList()

    /** Uniforms that can be set, by name; matrices and arrays are left at zero. */
    val uniforms: Map<String, SkinUniform>

    /** True when the shader reads what it is drawn over as `content`. */
    val filters: Boolean

    init {
        val words = tokens.filter { it.isNotBlank() }
        val found = LinkedHashMap<String, SkinUniform>()
        val samplers = HashSet<String>()
        words.forEachIndexed { i, word ->
            if (word != "uniform") return@forEachIndexed
            val type = words.getOrNull(i + 1) ?: return@forEachIndexed
            val isColor = i >= 4 && words.subList(i - 4, i) == listOf("layout", "(", "color", ")")
            var at = i + 2
            while (true) {
                val name = words.getOrNull(at++) ?: break
                val isArray = words.getOrNull(at) == "["
                if (isArray) while (at < words.size && words[at++] != "]") Unit
                val components = componentsOf(type)
                when {
                    type == "shader" -> samplers += name
                    components > 0 && !isArray -> found[name] = SkinUniform(components, type.startsWith("int") || type.startsWith("ivec"), isColor)
                }
                if (words.getOrNull(at++) != ",") break
            }
        }
        require(samplers.isEmpty() || "content" in samplers) { "the only picture a shader can read is `uniform shader content`" }
        require(found.size <= MAX_UNIFORMS) { "more than $MAX_UNIFORMS uniforms" }
        uniforms = found
        filters = samplers.isNotEmpty()
    }

    /** Throws [IllegalArgumentException] with the reason when the shader can't be carried over. */
    fun toGlsl(): String {
        require(!filters) { "it reads `content`, which needs Android 13" }
        val main = Main.find(code)
        requireNotNull(main) { "main must be `half4 main(float2 p)`" }
        tokens.firstOrNull { it in Refused || it.startsWith("gl_") }?.let { throw IllegalArgumentException("`$it` is not supported before Android 13") }
        val body = Token.findAll(ColorLayout.replace(code, "")).map { it.value }.toList()
        require("layout" !in body) { "only layout(color) is supported" }
        return buildString {
            append("#version 300 es\nprecision highp float;\nprecision highp int;\nuniform vec3 skin_view;\nout vec4 skin_color;\n")
            Helpers.forEach { (name, source) -> if (name in body) append(source) }
            append("#line 1\n")
            floatLiterals(body).forEach { append(glslName(it)) }
            // AGSL counts pixels from the top, GL from the bottom; skin_view is pixel size x, y and the buffer's height.
            append("\nvoid main() { skin_color = skin_main(vec2(gl_FragCoord.x, skin_view.z - gl_FragCoord.y) * skin_view.xy); }\n")
        }
    }

    /** AGSL takes `x * 2` for a float x, GLSL ES does not: `2` becomes `2.0` in statements where no int is in play. */
    private fun floatLiterals(body: List<String>): List<String> {
        val words = body.filter { it.isNotBlank() }
        val ints = HashSet<String>()
        var intFunction = false
        words.forEachIndexed { i, word ->
            if (word !in IntTypes) return@forEachIndexed
            val name = words.getOrNull(i + 1)?.takeIf { it.isName() } ?: return@forEachIndexed
            ints += name
            if (words.getOrNull(i + 2) == "(") intFunction = true
            // `int a = 0, b = 1`: b is an int too. In a parameter list a type follows the comma instead.
            var depth = 0
            var at = i + 2
            while (at < words.size && depth >= 0 && words[at] !in StatementEnds) {
                when (words[at]) {
                    "(", "[" -> depth++
                    ")", "]" -> depth--
                    "," -> if (depth == 0 && words.getOrNull(at + 2) in DeclaratorEnds) ints += words[at + 1]
                }
                at++
            }
            // A function with an int parameter takes int literals where it is called.
            depth = 0
            at = i - 1
            while (at > 0 && words[at] !in StatementEnds) {
                if (words[at] == ")") depth++
                if (words[at] == "(" && depth-- == 0) {
                    words[at - 1].takeIf { it.isName() && it != "for" }?.let { ints += it }
                    break
                }
                at--
            }
        }
        val out = ArrayList<String>(body.size)
        var start = 0
        while (start < body.size) {
            val end = (start until body.size).firstOrNull { body[it] in StatementEnds } ?: (body.size - 1)
            val statement = body.subList(start, end + 1)
            val regions = regionsOf(statement)
            val noFloats = statement.indices.filter { i ->
                statement[i] in ints || statement[i] in IntTypes || statement[i] == "case" || statement[i] == "switch" ||
                    (intFunction && statement[i] == "return")
            }.mapTo(HashSet()) { regions[it] }
            statement.forEachIndexed { i, token ->
                out += if (regions[i] >= 0 && regions[i] !in noFloats && token.all { it.isDigit() }) "$token.0" else token
            }
            start = end + 1
        }
        return out
    }

    /**
     * Which part of a statement each token is in. What goes into `float(i)` or `float2(...)` says nothing
     * about the numbers around it, so each of those is its own part; an index is always an int, marked -1.
     */
    private fun regionsOf(statement: List<String>): List<Int> {
        val open = ArrayDeque<Int>()
        var region = 0
        var next = 1
        var before = ""
        return statement.map { token ->
            if (token == ")" || token == "]") region = open.removeLastOrNull() ?: 0
            val here = region
            if (token == "(" || token == "[") {
                open.addLast(region)
                if (token == "[") region = -1 else if (componentsOf(before) > 0 && before !in IntTypes) region = next++
            }
            if (token.isNotBlank()) before = token
            here
        }
    }

    companion object {
        const val MAX_UNIFORMS = 32

        /** A type or name as [toGlsl] writes it. */
        fun glslName(token: String): String = when {
            token == "main" -> "skin_main"
            token in Reserved -> "${token}_"
            else -> Types[token] ?: token
        }

        private fun componentsOf(type: String): Int =
            VectorType.matchEntire(type)?.let { it.groupValues[2].toIntOrNull() ?: 1 } ?: if (type in setOf("float", "half", "int")) 1 else 0

        private fun String.isName() = (first().isLetter() || first() == '_') && this !in Types && this !in IntTypes

        private val Comment = Regex("/\\*[\\s\\S]*?\\*/|//[^\\n]*")
        private val Token = Regex("[A-Za-z_]\\w*|0[xX][0-9a-fA-F]+|(?:\\d+\\.\\d*|\\.\\d+|\\d+)(?:[eE][+-]?\\d+)?|\\s+|.")
        private val Main = Regex("\\b(?:half4|float4|vec4)\\s+main\\s*\\(\\s*(?:const\\s+)?(?:in\\s+)?(?:float2|half2|vec2)\\s+\\w+\\s*\\)")
        private val ColorLayout = Regex("\\blayout\\s*\\(\\s*color\\s*\\)")
        private val VectorType = Regex("(float|half|int|vec|ivec)([234])")

        private val Types = buildMap {
            put("half", "float")
            for (n in 2..4) {
                for (scalar in listOf("float", "half")) {
                    put("$scalar$n", "vec$n")
                    put("$scalar${n}x$n", "mat$n")
                }
                put("int$n", "ivec$n")
                put("bool$n", "bvec$n")
            }
        }
        private val IntTypes = setOf("int", "int2", "int3", "int4", "ivec2", "ivec3", "ivec4")
        private val StatementEnds = setOf(";", "{", "}")
        private val DeclaratorEnds = setOf("=", ",", ";", "[")

        private val Refused = setOf("#", "$", "shader", "colorFilter", "blender", "toLinearSrgb", "fromLinearSrgb")

        // Free to use as names in AGSL, but words or functions of GLSL ES 3.00.
        private val Reserved = setOf(
            "active", "attribute", "common", "buffer", "centroid", "coherent", "external", "filter", "fixed", "flat", "goto",
            "image2D", "input", "output", "partition", "patch", "precise", "resource", "sample", "sampler", "sampler2D", "sampler3D",
            "samplerCube", "smooth", "subroutine", "superp", "template", "texture", "textureSize", "texelFetch", "this", "union",
            "using", "varying", "volatile", "round", "roundEven", "trunc", "modf", "sinh", "cosh", "tanh", "asinh", "acosh", "atanh",
            "isnan", "isinf", "transpose", "determinant", "outerProduct",
        )

        // Functions AGSL has and GLSL ES does not.
        private val Helpers = mapOf(
            "saturate" to listOf("float", "vec2", "vec3", "vec4").joinToString("") { "$it saturate($it x) { return clamp(x, 0.0, 1.0); }\n" },
            "unpremul" to "vec4 unpremul(vec4 c) { return vec4(c.rgb / max(c.a, 0.0001), c.a); }\n",
        )
    }
}
