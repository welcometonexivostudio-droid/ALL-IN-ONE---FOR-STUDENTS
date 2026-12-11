package com.nexivo.allinone

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import kotlin.math.PI
import kotlin.math.E
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

class CalcException(message: String) : Exception(message)

/** value is set on success; error is set on failure; both null means "nothing to calculate". */
data class Outcome(val value: Double? = null, val error: String? = null)

/**
 * Expression evaluator.
 * Supports + - × ÷ ^ ! %, brackets, √, π, e, sin cos tan asin acos atan log ln,
 * implicit multiplication (2π, 3(4+5)), and phone-style percent (200+10% = 220).
 */
object CalcEngine {

    private val FUNCTIONS = listOf("asin", "acos", "atan", "sin", "cos", "tan", "log", "ln", "exp", "abs")

    fun evaluate(expr: String, degrees: Boolean = true): Outcome {
        var text = stripIncomplete(expr)
        if (text.isEmpty()) return Outcome()
        val missing = text.count { it == '(' } - text.count { it == ')' }
        if (missing > 0) text += ")".repeat(missing)
        val normalized = text.replace('×', '*').replace('÷', '/').replace('−', '-')
        return try {
            val value = Parser(normalized, degrees).parseAll()
            when {
                value.isNaN() -> Outcome(error = "Undefined")
                value.isInfinite() -> Outcome(error = "Number too large")
                else -> Outcome(value = value)
            }
        } catch (e: CalcException) {
            Outcome(error = e.message ?: "Invalid expression")
        }
    }

    /** Removes trailing operators, open brackets, and half-typed function names. */
    private fun stripIncomplete(s: String): String {
        var t = s
        while (true) {
            val before = t
            t = t.trimEnd('+', '−', '×', '÷', '^', '(', '√')
            for (fn in FUNCTIONS) {
                if (t.endsWith(fn) && (t.length == fn.length || !t[t.length - fn.length - 1].isLetter())) {
                    t = t.dropLast(fn.length)
                    break
                }
            }
            if (t == before) return t
        }
    }

    fun format(v: Double): String {
        if (v.isNaN()) return "Undefined"
        if (v.isInfinite()) return "Too large"
        if (v == 0.0) return "0"
        val magnitude = abs(v)
        if (v == floor(v) && magnitude < 1e15) return v.toLong().toString().replace('-', '−')
        val rounded = BigDecimal(v).round(MathContext(12, RoundingMode.HALF_UP)).stripTrailingZeros()
        val text = if (magnitude >= 1e15 || magnitude < 1e-9) rounded.toString() else rounded.toPlainString()
        return text.replace('-', '−')
    }

    private class Parser(private val s: String, private val degrees: Boolean) {
        private var i = 0
        private var lastFactorPercent = false
        private var termIsPercent = false

        fun parseAll(): Double {
            val v = parseExpression()
            if (i < s.length) throw CalcException("Invalid expression")
            return v
        }

        private fun peek(): Char = if (i < s.length) s[i] else '\u0000'

        private fun parseExpression(): Double {
            var value = parseTerm()
            while (true) {
                val c = peek()
                if (c == '+' || c == '-') {
                    i++
                    val t = parseTerm()
                    // "200 + 10%" means 10% of 200
                    val rhs = if (termIsPercent) value * t else t
                    value = if (c == '+') value + rhs else value - rhs
                } else {
                    return value
                }
            }
        }

        private fun startsPrimary(c: Char): Boolean =
            c.isDigit() || c == '.' || c == '(' || c == 'π' || c == '√' || (c.isLetter() && c != 'E')

        private fun parseTerm(): Double {
            var value = parseUnary()
            var factors = 1
            val firstPercent = lastFactorPercent
            while (true) {
                val c = peek()
                if (c == '*') {
                    i++
                    value *= parseUnary()
                    factors++
                } else if (c == '/') {
                    i++
                    val divisor = parseUnary()
                    if (divisor == 0.0) throw CalcException("Can't divide by zero")
                    value /= divisor
                    factors++
                } else if (startsPrimary(c)) {
                    value *= parseUnary()
                    factors++
                } else {
                    break
                }
            }
            termIsPercent = factors == 1 && firstPercent
            return value
        }

        private fun parseUnary(): Double {
            val c = peek()
            if (c == '-') {
                i++
                return -parseUnary()
            }
            if (c == '+') {
                i++
                return parseUnary()
            }
            return parsePower()
        }

        private fun parsePower(): Double {
            val base = parsePostfix()
            if (peek() == '^') {
                i++
                val exponent = parseUnary()
                lastFactorPercent = false
                return base.pow(exponent)
            }
            return base
        }

        private fun parsePostfix(): Double {
            var v = parsePrimary()
            var percent = false
            while (true) {
                val c = peek()
                if (c == '!') {
                    i++
                    v = factorial(v)
                    percent = false
                } else if (c == '%') {
                    i++
                    v /= 100.0
                    percent = true
                } else {
                    break
                }
            }
            lastFactorPercent = percent
            return v
        }

        private fun parsePrimary(): Double {
            val c = peek()
            if (c == '(') {
                i++
                val v = parseExpression()
                if (peek() != ')') throw CalcException("Invalid expression")
                i++
                return v
            }
            if (c == 'π') {
                i++
                return PI
            }
            if (c == '√') {
                i++
                val x = parsePrimary()
                if (x < 0) throw CalcException("Can't take √ of a negative number")
                return sqrt(x)
            }
            if (c.isDigit() || c == '.') return parseNumber()
            for (fn in FUNCTIONS) {
                if (s.startsWith("$fn(", i)) {
                    i += fn.length + 1
                    val arg = parseExpression()
                    if (peek() != ')') throw CalcException("Invalid expression")
                    i++
                    return applyFunction(fn, arg)
                }
            }
            if (c == 'e') {
                i++
                return E
            }
            throw CalcException("Invalid expression")
        }

        private fun parseNumber(): Double {
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            if (i < s.length && s[i] == 'E') {
                var j = i + 1
                if (j < s.length && (s[j] == '+' || s[j] == '-')) j++
                if (j < s.length && s[j].isDigit()) {
                    while (j < s.length && s[j].isDigit()) j++
                    i = j
                }
            }
            return s.substring(start, i).toDoubleOrNull() ?: throw CalcException("Invalid number")
        }

        private fun toRadians(x: Double) = if (degrees) x * PI / 180.0 else x
        private fun fromRadians(x: Double) = if (degrees) x * 180.0 / PI else x
        private fun tidy(x: Double) = if (abs(x) < 1e-12) 0.0 else x

        private fun applyFunction(name: String, x: Double): Double = when (name) {
            "sin" -> tidy(sin(toRadians(x)))
            "cos" -> tidy(cos(toRadians(x)))
            "tan" -> {
                val angle = toRadians(x)
                if (abs(cos(angle)) < 1e-12) throw CalcException("Undefined")
                tidy(tan(angle))
            }
            "asin" -> {
                if (x < -1 || x > 1) throw CalcException("Input must be between -1 and 1")
                fromRadians(asin(x))
            }
            "acos" -> {
                if (x < -1 || x > 1) throw CalcException("Input must be between -1 and 1")
                fromRadians(acos(x))
            }
            "atan" -> fromRadians(atan(x))
            "exp" -> exp(x)
            "abs" -> abs(x)
            "log" -> {
                if (x <= 0) throw CalcException("log needs a number above 0")
                log10(x)
            }
            "ln" -> {
                if (x <= 0) throw CalcException("ln needs a number above 0")
                ln(x)
            }
            else -> throw CalcException("Invalid expression")
        }

        private fun factorial(x: Double): Double {
            if (x < 0 || x != floor(x) || x > 170) {
                throw CalcException("Factorial needs a whole number from 0 to 170")
            }
            var r = 1.0
            for (k in 2..x.toInt()) r *= k
            return r
        }
    }
}
