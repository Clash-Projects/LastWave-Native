package com.lastwave.app.data.sound

/**
 * Turns a maker's formula into steps for the native engine, e.g.
 * `low = low + (in - low) * a; in - low`. In a block it runs once per sample for
 * each side; the last part is the new sample, and names given a value are
 * remembered until the next one.
 *
 * Order and limits match SoundOp and SoundFormula in SoundGraph.h.
 */
internal class SoundFormula private constructor(private val text: String) {

    private enum class Op {
        NUMBER, LOAD, STORE, ADD, SUBTRACT, MULTIPLY, DIVIDE, NEGATE,
        SIN, COS, TANH, EXP, LOG, SQRT, ABS, FLOOR, ROUND,
        MIN, MAX, POWER, MODULO, LESS, GREATER, CHOOSE, RANDOM,
    }

    private val tokens = TOKEN.findAll(text).map { it.value }.toList()
    private var at = 0
    private var nesting = 0
    private val steps = ArrayList<Float>()
    private val memory = ArrayList<String>()

    private fun compile(): List<Float> {
        if (text.length > MAX_LENGTH) fail("is too long")
        TOKEN.replace(text, "").trim().firstOrNull()?.let { fail("has a character it cannot use: $it") }
        // Known up front, so a name can be read before the line that sets it.
        memory += tokens.zipWithNext().filter { it.second == "=" }.map { it.first }.distinct()
        memory.firstOrNull { it in INPUTS || it in FUNCTIONS || it == "pi" || !it.first().isLetter() }
            ?.let { fail("cannot give $it a value") }
        if (memory.size > MAX_MEMORY) fail("remembers more than $MAX_MEMORY names")
        while (true) {
            if (tokens.getOrNull(at + 1) != "=") break
            val name = tokens[at]
            at += 2
            sum()
            emit(Op.STORE, variable(name))
            expect(";")
        }
        if (at == tokens.size) fail("must end with the new sample")
        sum()
        if (peek() == ";") at++
        if (at != tokens.size) fail("has something extra at ${tokens[at]}")
        if (steps.size / 2 > MAX_STEPS) fail("is too long")
        return steps
    }

    private fun sum() {
        if (++nesting > MAX_NESTING) fail("is nested too deeply")
        total()
        while (peek() == "<" || peek() == ">") {
            val op = if (tokens[at++] == "<") Op.LESS else Op.GREATER
            total()
            emit(op)
        }
        nesting--
    }

    private fun total() {
        product()
        while (peek() == "+" || peek() == "-") {
            val op = if (tokens[at++] == "+") Op.ADD else Op.SUBTRACT
            product()
            emit(op)
        }
    }

    private fun product() {
        signed()
        while (peek() == "*" || peek() == "/" || peek() == "%") {
            val op = when (tokens[at++]) {
                "*" -> Op.MULTIPLY
                "/" -> Op.DIVIDE
                else -> Op.MODULO
            }
            signed()
            emit(op)
        }
    }

    private fun signed() {
        var negative = false
        while (peek() == "-") {
            negative = !negative
            at++
        }
        value()
        if (peek() == "^") {
            at++
            if (++nesting > MAX_NESTING) fail("is nested too deeply")
            signed()
            nesting--
            emit(Op.POWER)
        }
        if (negative) emit(Op.NEGATE)
    }

    private fun value() {
        val token = peek() ?: fail("stops too early")
        at++
        when {
            token == "(" -> {
                sum()
                expect(")")
            }
            token == "pi" -> emit(Op.NUMBER, Math.PI.toFloat())
            token.first().isLetter() -> {
                val function = FUNCTIONS[token] ?: return emit(Op.LOAD, variable(token))
                expect("(")
                repeat(function.second) {
                    if (it > 0) expect(",")
                    sum()
                }
                expect(")")
                emit(function.first)
            }
            else -> emit(Op.NUMBER, token.toFloatOrNull()?.takeIf { it.isFinite() } ?: fail("does not understand $token"))
        }
    }

    private fun variable(name: String): Float {
        val input = INPUTS.indexOf(name)
        if (input >= 0) return input.toFloat()
        val slot = memory.indexOf(name)
        if (slot < 0) fail("does not know $name")
        return (INPUTS.size + slot).toFloat()
    }

    private fun emit(op: Op, value: Float = 0f) {
        steps += op.ordinal.toFloat()
        steps += value
    }

    private fun peek(): String? = tokens.getOrNull(at)

    private fun expect(token: String) {
        if (peek() != token) fail("needs $token ${peek()?.let { "before $it" } ?: "at the end"}")
        at++
    }

    private fun fail(what: String): Nothing = throw InvalidSound("the formula $what")

    companion object {
        /** The settings a formula block offers, by the names it uses for them. */
        val SETTINGS = listOf("a", "b", "c", "d", "e", "f")

        private val INPUTS = listOf("in", "other", "side", "rate") + SETTINGS
        private const val MAX_MEMORY = 16
        private const val MAX_STEPS = 256
        private const val MAX_LENGTH = 4000
        private const val MAX_NESTING = 16
        private val TOKEN = Regex("""\d+\.?\d*(?:[eE][+-]?\d+)?|\.\d+|[A-Za-z][A-Za-z0-9_]*|[-+*/%^<>=;(),]""")
        private val FUNCTIONS = mapOf(
            "sin" to (Op.SIN to 1), "cos" to (Op.COS to 1), "tanh" to (Op.TANH to 1), "exp" to (Op.EXP to 1),
            "log" to (Op.LOG to 1), "sqrt" to (Op.SQRT to 1), "abs" to (Op.ABS to 1), "floor" to (Op.FLOOR to 1),
            "round" to (Op.ROUND to 1), "min" to (Op.MIN to 2), "max" to (Op.MAX to 2), "if" to (Op.CHOOSE to 3),
            "random" to (Op.RANDOM to 0),
        )

        /** Pairs of step and value. Throws [InvalidSound] with what is wrong. */
        fun compile(text: String): List<Float> = SoundFormula(text).compile()
    }
}
