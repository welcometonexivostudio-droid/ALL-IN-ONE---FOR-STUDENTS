package com.nexivo.allinone

data class CalcData(
    val expr: String = "",
    val justEvaluated: Boolean = false,
    val error: String? = null,
    val memory: Double = 0.0,
    val hasMemory: Boolean = false,
    val lastAnswer: String = "",
    val degrees: Boolean = true
)

data class HistoryItem(val expr: String, val result: String, val time: Long = 0L)

data class PressResult(val data: CalcData, val history: HistoryItem? = null)

/** All key-press rules of the calculator, kept free of Android code so they can be tested. */
object CalcInput {
    private val FUNCTION_TOKENS = listOf("asin(", "acos(", "atan(", "sin(", "cos(", "tan(", "log(", "ln(", "exp(", "abs(")
    private const val OPS = "+−×÷^"
    private const val OPERAND_END = ")πe%!"   // characters after which %, !, ^ are allowed (plus digits)

    private fun endsWithOperand(e: String): Boolean =
        e.isNotEmpty() && (e.last().isDigit() || e.last() in OPERAND_END)

    private fun insert(d: CalcData, token: String): CalcData =
        if (d.justEvaluated) d.copy(expr = token, justEvaluated = false)
        else d.copy(expr = d.expr + token)

    private fun currentNumber(e: String): String {
        val start = e.indexOfLast { !(it.isDigit() || it == '.') } + 1
        return e.substring(start)
    }

    fun press(data: CalcData, key: String): PressResult {
        val d = data.copy(error = null)
        val e = d.expr
        return when (key) {
            "C" -> PressResult(d.copy(expr = "", justEvaluated = false))

            "←" -> {
                val fn = FUNCTION_TOKENS.firstOrNull { e.endsWith(it) }
                val shorter = when {
                    e.isEmpty() -> e
                    fn != null -> e.dropLast(fn.length)
                    else -> e.dropLast(1)
                }
                PressResult(d.copy(expr = shorter, justEvaluated = false))
            }

            "=" -> {
                if (e.isEmpty()) return PressResult(d)
                val out = CalcEngine.evaluate(e, d.degrees)
                val value = out.value
                if (value == null) {
                    PressResult(d.copy(error = out.error ?: "Invalid expression"))
                } else {
                    val text = CalcEngine.format(value)
                    val item = if (text == e) null else HistoryItem(e, text)
                    PressResult(d.copy(expr = text, justEvaluated = true, lastAnswer = text), item)
                }
            }

            "+", "×", "÷", "^" -> {
                val base = e.trimEnd('+', '−', '×', '÷', '^')
                if (base.isEmpty() || base.endsWith("(")) PressResult(d)
                else PressResult(d.copy(expr = base + key, justEvaluated = false))
            }

            "−" -> {
                val next = when {
                    e.isEmpty() -> "−"
                    e.last() == '+' -> e.dropLast(1) + "−"
                    e.last() == '−' -> e
                    else -> e + "−"
                }
                PressResult(d.copy(expr = next, justEvaluated = false))
            }

            "%", "!" -> {
                if (endsWithOperand(e)) PressResult(d.copy(expr = e + key, justEvaluated = false))
                else PressResult(d)
            }

            "sq" -> {
                if (endsWithOperand(e)) PressResult(d.copy(expr = "$e^2", justEvaluated = false))
                else PressResult(d)
            }

            "(" , "π", "e", "√" -> PressResult(insert(d, key))

            // Smart bracket key: closes a bracket when one is open, otherwise opens a new one.
            "()" -> {
                val open = e.count { it == '(' } - e.count { it == ')' }
                if (open > 0 && endsWithOperand(e)) PressResult(d.copy(expr = "$e)", justEvaluated = false))
                else PressResult(insert(d, "("))
            }

            // 1/x: wraps whatever is typed, so 4 becomes 1÷(4).
            "recip" -> PressResult(d.copy(expr = if (e.isEmpty()) "1÷(" else "1÷($e)", justEvaluated = false))

            ")" -> {
                val open = e.count { it == '(' } - e.count { it == ')' }
                if (open > 0 && e.isNotEmpty() && e.last() !in OPS && e.last() != '(') {
                    PressResult(d.copy(expr = e + ")", justEvaluated = false))
                } else PressResult(d)
            }

            "." -> {
                if (d.justEvaluated) {
                    PressResult(d.copy(expr = "0.", justEvaluated = false))
                } else {
                    val current = currentNumber(e)
                    when {
                        current.contains('.') -> PressResult(d)
                        current.isEmpty() -> PressResult(d.copy(expr = e + "0."))
                        else -> PressResult(d.copy(expr = "$e."))
                    }
                }
            }

            "±" -> PressResult(negate(d))

            "Ans" -> if (d.lastAnswer.isEmpty()) PressResult(d) else PressResult(insert(d, d.lastAnswer))

            "MC" -> PressResult(d.copy(memory = 0.0, hasMemory = false))
            "MR" -> {
                if (!d.hasMemory) PressResult(d)
                else {
                    val text = CalcEngine.format(d.memory)
                    PressResult(insert(d, if (d.memory < 0) "($text)" else text))
                }
            }
            "M+", "M−" -> {
                val current = if (e.isEmpty()) 0.0 else CalcEngine.evaluate(e, d.degrees).value
                if (current == null) PressResult(d)
                else {
                    val updated = if (key == "M+") d.memory + current else d.memory - current
                    PressResult(d.copy(memory = updated, hasMemory = true, justEvaluated = d.justEvaluated))
                }
            }

            else -> {
                if (key.length == 1 && key[0].isDigit()) {
                    if (d.justEvaluated) PressResult(d.copy(expr = key, justEvaluated = false))
                    else if (currentNumber(e) == "0") PressResult(d.copy(expr = e.dropLast(1) + key))
                    else PressResult(d.copy(expr = e + key))
                } else if (key in FUNCTION_TOKENS) {
                    PressResult(insert(d, key))
                } else PressResult(d)
            }
        }
    }

    /** Flips the sign of the number being typed. */
    private fun negate(d: CalcData): CalcData {
        val e = d.expr
        val start = e.indexOfLast { !(it.isDigit() || it == '.') } + 1
        if (start >= e.length) return d
        val p = start - 1
        val rebuilt = when {
            p < 0 -> "−$e"
            e[p] == '−' -> {
                val unary = p == 0 || e[p - 1] in "+−×÷^("
                if (unary) e.removeRange(p, p + 1) else e.substring(0, p) + "+" + e.substring(p + 1)
            }
            e[p] == '+' -> e.substring(0, p) + "−" + e.substring(p + 1)
            else -> e.substring(0, start) + "−" + e.substring(start)
        }
        return d.copy(expr = rebuilt, justEvaluated = false)
    }
}
