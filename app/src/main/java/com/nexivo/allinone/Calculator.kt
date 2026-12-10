package com.nexivo.allinone

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.math.BigDecimal
import java.math.RoundingMode

/** Small expression evaluator: + - × ÷ %, decimals, unary minus. */
object CalcEngine {

    fun evaluate(expr: String): Double? {
        val cleaned = expr.trimEnd('+', '−', '×', '÷')
        if (cleaned.isEmpty()) return null
        val normalized = cleaned
            .replace('×', '*')
            .replace('÷', '/')
            .replace('−', '-')
        return try {
            val parser = Parser(normalized)
            val value = parser.parseExpression()
            if (parser.atEnd()) value else null
        } catch (e: Exception) {
            null
        }
    }

    fun format(v: Double): String {
        if (v.isNaN() || v.isInfinite()) return "Error"
        val rounded = BigDecimal(v).setScale(10, RoundingMode.HALF_UP).stripTrailingZeros()
        val text = if (rounded.signum() == 0) "0" else rounded.toPlainString()
        return text.replace('-', '−')
    }

    private class Parser(private val s: String) {
        private var i = 0

        private fun skip() {
            while (i < s.length && s[i] == ' ') i++
        }

        fun atEnd(): Boolean {
            skip()
            return i >= s.length
        }

        fun parseExpression(): Double {
            var value = parseTerm()
            while (true) {
                skip()
                if (i < s.length && s[i] == '+') {
                    i++
                    value += parseTerm()
                } else if (i < s.length && s[i] == '-') {
                    i++
                    value -= parseTerm()
                } else {
                    return value
                }
            }
        }

        private fun parseTerm(): Double {
            var value = parseFactor()
            while (true) {
                skip()
                if (i < s.length && s[i] == '*') {
                    i++
                    value *= parseFactor()
                } else if (i < s.length && s[i] == '/') {
                    i++
                    val divisor = parseFactor()
                    if (divisor == 0.0) throw ArithmeticException("Divide by zero")
                    value /= divisor
                } else {
                    return value
                }
            }
        }

        private fun parseFactor(): Double {
            skip()
            if (i < s.length && s[i] == '-') {
                i++
                return -parseFactor()
            }
            if (i < s.length && s[i] == '+') {
                i++
                return parseFactor()
            }
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            if (start == i) throw IllegalArgumentException("Number expected")
            var value = s.substring(start, i).toDouble()
            skip()
            while (i < s.length && s[i] == '%') {
                i++
                value /= 100.0
                skip()
            }
            return value
        }
    }
}

private const val OPERATORS = "+−×÷"

@Composable
fun CalculatorScreen(onBack: () -> Unit) {
    var expr by remember { mutableStateOf("") }
    var justEvaluated by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }

    val endsWithOperator = expr.isNotEmpty() && expr.last() in OPERATORS
    val hasOperator = expr.drop(1).any { it in OPERATORS || it == '%' }
    val preview: String =
        if (hasOperator && !endsWithOperator) {
            CalcEngine.evaluate(expr)?.let { CalcEngine.format(it) } ?: ""
        } else {
            ""
        }

    fun press(key: String) {
        error = false
        when (key) {
            "C" -> {
                expr = ""
                justEvaluated = false
            }
            "←" -> {
                if (expr.isNotEmpty()) expr = expr.dropLast(1)
                justEvaluated = false
            }
            "=" -> {
                if (expr.isNotEmpty()) {
                    val v = CalcEngine.evaluate(expr)
                    if (v == null) {
                        error = true
                    } else {
                        expr = CalcEngine.format(v)
                        justEvaluated = true
                    }
                }
            }
            "+", "−", "×", "÷" -> {
                if (expr.isEmpty()) {
                    if (key == "−") expr = "−"
                } else if (expr == "−") {
                    // a lone minus sign: ignore other operators
                } else if (expr.last() in OPERATORS) {
                    expr = expr.dropLast(1) + key
                } else {
                    expr += key
                }
                justEvaluated = false
            }
            "%" -> {
                if (expr.isNotEmpty() && (expr.last().isDigit() || expr.last() == '%')) {
                    expr += "%"
                }
                justEvaluated = false
            }
            "." -> {
                if (justEvaluated) {
                    expr = "0."
                    justEvaluated = false
                } else {
                    val lastOp = expr.indexOfLast { it in OPERATORS }
                    val current = expr.substring(lastOp + 1)
                    if (!current.contains('.')) {
                        expr += if (current.isEmpty()) "0." else "."
                    }
                }
            }
            else -> {
                if (justEvaluated) {
                    expr = key
                    justEvaluated = false
                } else {
                    expr += key
                }
            }
        }
    }

    val rows = listOf(
        listOf("C", "←", "%", "÷"),
        listOf("7", "8", "9", "×"),
        listOf("4", "5", "6", "−"),
        listOf("1", "2", "3", "+"),
        listOf("0", ".", "=")
    )

    ToolScaffold(title = "Calculator", onBack = onBack) {
        Column(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .weight(1f)
                .align(Alignment.CenterHorizontally)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(vertical = 8.dp),
                verticalArrangement = Arrangement.Bottom,
                horizontalAlignment = Alignment.End
            ) {
                Text(
                    text = expr.ifEmpty { "0" },
                    fontSize = 44.sp,
                    maxLines = 2,
                    textAlign = TextAlign.End,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = if (error) "Error" else preview,
                    fontSize = 24.sp,
                    color = if (error) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            rows.forEach { row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    row.forEach { key ->
                        CalcKey(
                            label = key,
                            modifier = Modifier
                                .weight(if (key == "0") 2f else 1f)
                                .height(68.dp)
                        ) { press(key) }
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun CalcKey(label: String, modifier: Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val isOperator = label.length == 1 && label[0] in OPERATORS
    val keyBackground: Color
    val keyForeground: Color
    when {
        label == "=" -> {
            keyBackground = BrandCoral
            keyForeground = Color.White
        }
        isOperator -> {
            keyBackground = BrandBlue
            keyForeground = Color.White
        }
        label == "C" || label == "←" || label == "%" -> {
            keyBackground = scheme.secondaryContainer
            keyForeground = scheme.onSecondaryContainer
        }
        else -> {
            keyBackground = scheme.surfaceVariant
            keyForeground = scheme.onSurfaceVariant
        }
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(keyBackground)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 26.sp,
            color = keyForeground,
            fontWeight = FontWeight.Medium
        )
    }
}
