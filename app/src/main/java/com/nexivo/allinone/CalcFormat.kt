package com.nexivo.allinone

object CalcFormat {

    /** Adds thousands separators: 1,234,567 (international) or 12,34,567 (Indian). */
    fun group(digits: String, indian: Boolean): String {
        if (digits.length <= 3) return digits
        val last3 = digits.takeLast(3)
        var rest = digits.dropLast(3)
        val size = if (indian) 2 else 3
        val parts = ArrayList<String>()
        while (rest.length > size) {
            parts.add(0, rest.takeLast(size))
            rest = rest.dropLast(size)
        }
        if (rest.isNotEmpty()) parts.add(0, rest)
        parts.add(last3)
        return parts.joinToString(",")
    }

    /** Display version of an expression: grouped digits and nicer function names. */
    fun pretty(expr: String, indian: Boolean): String {
        val sb = StringBuilder()
        var i = 0
        while (i < expr.length) {
            val c = expr[i]
            if (c.isDigit()) {
                var j = i
                while (j < expr.length && expr[j].isDigit()) j++
                val run = expr.substring(i, j)
                val afterDot = i > 0 && expr[i - 1] == '.'
                sb.append(if (afterDot) run else group(run, indian))
                i = j
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString()
            .replace("asin(", "sin⁻¹(")
            .replace("acos(", "cos⁻¹(")
            .replace("atan(", "tan⁻¹(")
            .replace("exp(", "e^(")
    }

    /** Plain text for the clipboard: no separators, ASCII minus. */
    fun plain(text: String): String = text.replace(',', ' ').replace(" ", "").replace('−', '-')
}
