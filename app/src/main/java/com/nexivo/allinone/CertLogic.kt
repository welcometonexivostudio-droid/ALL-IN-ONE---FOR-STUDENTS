package com.nexivo.allinone

/** Builds the certificate sentence from the chosen type and the filled fields. */
object CText {
    private val FIELD = Regex("\\{(\\w+)(?:\\|([^}]*))?\\}")
    private val OPTIONAL = Regex("\\[([^\\]]*)\\]")

    fun value(c: Cert, k: String): String = when (k) {
        "name" -> c.name; "achievement" -> c.achievement; "event" -> c.event; "org" -> c.org; "course" -> c.course
        "duration" -> c.duration; "location" -> c.location; "cls" -> c.cls; "date" -> c.date; else -> ""
    }.trim()

    fun body(c: Cert): String {
        if (c.body.startsWith("@")) return CWords.tone(c)
        if (c.body.isNotBlank()) return c.body.trim()
        var t = CKinds.all[c.kind.coerceIn(0, CKinds.all.size - 1)].body
        t = OPTIONAL.replace(t) { m ->
            val seg = m.groupValues[1]
            if (FIELD.findAll(seg).any { value(c, it.groupValues[1]).isEmpty() }) ""
            else FIELD.replace(seg) { f -> value(c, f.groupValues[1]) }
        }
        t = FIELD.replace(t) { f -> value(c, f.groupValues[1]).ifEmpty { f.groupValues[2].ifEmpty { "____" } } }
        return t.replace(Regex("\\s+"), " ").replace(" .", ".").trim()
    }
}

/** Smart text fitting: shrinks the text and wraps it so it stays inside its box. */
object CFit {
    fun wrap(text: String, w: Float, size: Float, measure: (String, Float) -> Float): List<String> {
        val out = ArrayList<String>()
        for (para in text.split('\n')) {
            var line = ""
            for (word in para.split(' ').filter { it.isNotEmpty() }) {
                val t = if (line.isEmpty()) word else "$line $word"
                if (line.isNotEmpty() && measure(t, size) > w) { out.add(line); line = word } else line = t
            }
            out.add(line)
        }
        return out
    }

    fun layout(text: String, w: Float, h: Float, size: Float, minSize: Float, maxLines: Int, lh: Float,
               measure: (String, Float) -> Float): Pair<Float, List<String>> {
        var s = size
        while (true) {
            val lines = if (w > 0f) wrap(text, w, s, measure) else listOf(text)
            val fits = lines.size <= maxLines && (h <= 0f || lines.size * s * lh <= h) && (w <= 0f || lines.all { measure(it, s) <= w })
            if (fits || s <= minSize) return s to lines
            s = maxOf(minSize, s * 0.94f)
        }
    }
}

object CPage {
    val sizes = listOf("A4", "A5", "Letter", "Legal")
    /** Page size in PDF points (1/72 inch), already turned to the chosen orientation. */
    fun pts(size: String, landscape: Boolean): Pair<Int, Int> {
        val p = when (size) { "A5" -> 420 to 595; "Letter" -> 612 to 792; "Legal" -> 612 to 1008; else -> 595 to 842 }
        return if (landscape) p.second to p.first else p
    }
    fun height(size: String, landscape: Boolean): Float { val (w, h) = pts(size, landscape); return 1000f * h / w }
}

/** Tiny JSON writer and reader for lists of flat text maps (used to save projects). */
object CJson {
    private fun esc(s: String) = buildString {
        for (ch in s) when (ch) { '"' -> append("\\\""); '\\' -> append("\\\\"); '\n' -> append("\\n"); '\r' -> {}; else -> append(ch) }
    }
    fun encode(list: List<Map<String, String>>): String =
        list.joinToString(",", "[", "]") { m -> m.entries.joinToString(",", "{", "}") { "\"${esc(it.key)}\":\"${esc(it.value)}\"" } }

    fun decode(s: String): List<Map<String, String>> {
        val out = ArrayList<Map<String, String>>()
        var i = 0
        fun str(): String {
            val sb = StringBuilder(); i++
            while (i < s.length && s[i] != '"') {
                if (s[i] == '\\' && i + 1 < s.length) { i++; sb.append(if (s[i] == 'n') '\n' else s[i]) } else sb.append(s[i])
                i++
            }
            i++
            return sb.toString()
        }
        while (i < s.length) {
            if (s[i] == '{') {
                val m = LinkedHashMap<String, String>(); i++
                while (i < s.length && s[i] != '}') {
                    if (s[i] == '"') { val k = str(); while (i < s.length && s[i] != '"') i++; m[k] = str() } else i++
                }
                out.add(m)
            }
            i++
        }
        return out
    }
}

/** Offline quality checker: lists what to fix before exporting. */
object CQuality {
    fun check(c: Cert): List<String> {
        val out = ArrayList<String>()
        val body = CText.body(c)
        if (c.name.isBlank()) out += "Add the recipient name."
        if (c.org.isBlank()) out += "Add the school or organisation name."
        if (c.date.isBlank()) out += "Add the issue date."
        if (c.s1Name.isBlank() && c.s1Role.isBlank() && c.s2Name.isBlank() && c.s2Role.isBlank()) out += "Add a signatory name or role (for example Principal)."
        if ((c.s1Name.isNotBlank() && c.s1Role.isBlank()) || (c.s2Name.isNotBlank() && c.s2Role.isBlank())) out += "Add a role under each signatory name."
        if (body.contains("____")) out += "Fill in the blanks shown as ____ in the wording."
        if (c.qr && c.certId.isBlank()) out += "Add a certificate ID (tap Next ID) so the QR code can be checked."
        if (c.name.length > 40) out += "The name is very long, so it will be printed smaller."
        if (body.length > 260) out += "The wording is long, so it will be printed smaller."
        val g = GRules.check(body.replaceFirstChar { it.uppercase() }, emptySet(), emptySet()).count { it.kind != GKind.STYLE }
        if (g > 0) out += "The wording may have $g spelling or grammar problem(s). Check it in the Grammar Checker."
        return out
    }
}
