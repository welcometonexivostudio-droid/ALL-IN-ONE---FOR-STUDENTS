package com.nexivo.allinone

/** Essay / letter / application / email checker. Works offline and only looks at structure and tone. */
object GDoc {
    private val CONTRACTION = Regex("\\b\\w+(?:n't|'m|'re|'ve|'ll|'d)\\b|\\bit's\\b", RegexOption.IGNORE_CASE)
    private val DATE = Regex("\\b\\d{1,2}\\s*[/.-]\\s*\\d{1,2}\\s*[/.-]\\s*\\d{2,4}\\b|\\b\\d{1,2}(?:st|nd|rd|th)?\\s+(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)\\w*\\b|\\b(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)\\w*\\s+\\d{1,2}\\b", RegexOption.IGNORE_CASE)
    private val LINKS = listOf("however", "moreover", "furthermore", "firstly", "secondly", "finally", "therefore", "in addition", "for example",
        "for instance", "as a result", "on the other hand", "in conclusion", "besides", "consequently", "in contrast", "similarly")
    private fun ok(b: Boolean, good: String, bad: String) = (if (b) "✓ " else "✗ ") + (if (b) good else bad)
    private fun has(t: String, p: String) = Regex(p, setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE)).containsMatchIn(t)

    fun check(kind: String, t: String): List<String> {
        if (t.isBlank()) return listOf("Type or paste your text first.")
        val w = GText.words(t)
        val out = ArrayList<String>()
        when (kind) {
            "Essay" -> essay(t, w, out)
            "Application" -> {
                out += ok(has(t, "^\\s*(?:subject|sub)\\s*:"), "Subject line found", "Add a subject line, e.g. Subject: Application for sick leave")
                out += ok(has(t, "\\b(?:respected|dear)\\s+(?:sir|madam|principal|sir/madam|sir or madam)"), "Salutation found", "Start with \"Respected Sir/Madam,\"")
                out += ok(has(t, "\\b(?:request|kindly|please|grant|permit|permission)\\b"), "Polite request found", "Make a polite request (I request you to grant me...)")
                out += ok(has(t, "\\b(?:yours\\s+(?:obediently|faithfully|sincerely|truly)|thanking\\s+you)\\b"), "Closing found", "End with \"Yours obediently,\" or \"Thanking you,\" and your name")
                out += ok(DATE.containsMatchIn(t), "Date found", "Add the date")
                out += ok(w in 40..220, "Good length ($w words)", "Keep an application between 40 and 220 words (now $w)")
                formal(t, out)
            }
            "Email" -> {
                out += ok(has(t, "^\\s*subject\\s*:"), "Subject line found", "Add a clear subject line")
                out += ok(has(t, "^\\s*(?:dear|hello|hi)\\b"), "Greeting found", "Start with a greeting (Dear Sir/Madam, Hello Ms. Rao,)")
                out += ok(has(t, "\\b(?:regards|sincerely|thanks|thank you|best wishes|yours)\\b"), "Closing found", "End with \"Best regards,\" and your name")
                out += ok(w in 30..250, "Good length ($w words)", "Keep an email short and clear (now $w words)")
                formal(t, out)
            }
            else -> {
                out += ok(DATE.containsMatchIn(t), "Date found", "Add the date at the top right")
                out += ok(has(t, "\\b(?:dear|respected)\\s+\\w+"), "Salutation found", "Start with \"Dear Sir/Madam,\"")
                out += ok(has(t, "\\b(?:subject|sub)\\s*:|\\bregarding\\b"), "Subject found", "Add a subject line")
                out += ok(has(t, "\\b(?:yours\\s+(?:faithfully|sincerely|truly|affectionately|lovingly)|with\\s+regards|best\\s+regards|regards)\\b"), "Closing found", "End with \"Yours sincerely,\" and your name")
                out += ok(w in 60..300, "Good length ($w words)", "A letter is usually 60 to 300 words (now $w)")
                formal(t, out)
            }
        }
        return out
    }

    private fun formal(t: String, out: MutableList<String>) {
        val c = CONTRACTION.findAll(t).map { it.value }.distinct().take(4).toList()
        out += ok(c.isEmpty(), "No contractions", "Avoid contractions in formal writing: " + c.joinToString(", "))
        out += ok(!has(t, "\\bi\\s+(?:want|need)\\s+to\\b"), "Polite tone", "Say \"I would like to\" instead of \"I want to\"")
        val inf = Regex("\\b(?:gonna|wanna|pls|plz|thx|btw|kids|stuff|guys)\\b", RegexOption.IGNORE_CASE).findAll(t).map { it.value }.distinct().toList()
        out += ok(inf.isEmpty(), "Formal words", "Replace informal words: " + inf.joinToString(", "))
    }

    private fun essay(t: String, w: Int, out: MutableList<String>) {
        val paras = t.split(Regex("\\n\\s*\\n")).map { it.trim() }.filter { it.isNotEmpty() }
        out += "Words: $w  ·  Paragraphs: ${paras.size}  ·  Sentences: ${GText.sentences(t)}"
        out += ok(paras.size >= 3 || w < 100, "Has several paragraphs", "Use 3 or more paragraphs: introduction, body, conclusion")
        out += ok(has(paras.last(), "\\b(?:in conclusion|to conclude|in summary|to sum up|overall|thus|finally)\\b") || w < 100, "Conclusion found",
            "No clear conclusion. End with \"In conclusion, ...\"")
        paras.forEachIndexed { k, p ->
            val n = GText.sentences(p); val pw = GText.words(p)
            if (paras.size > 1 && n < 3 && pw > 0) out += "✗ Paragraph ${k + 1} is short ($n sentences). Add detail or an example."
            if (pw > 150) out += "✗ Paragraph ${k + 1} is long ($pw words). Split it in two."
        }
        val low = t.lowercase()
        val links = LINKS.count { low.contains(it) }
        out += ok(links >= 2 || w < 80, "Linking words used ($links)", "Add linking words: however, moreover, for example, therefore")
        val starts = Regex("(?:^|[.!?]\\s+)([A-Za-z]+)").findAll(t).map { it.groupValues[1].lowercase() }.groupingBy { it }.eachCount().filter { it.value >= 3 }
        out += ok(starts.isEmpty(), "Varied sentence openings", "Many sentences start with \"${starts.maxByOrNull { it.value }?.key}\" (${starts.maxByOrNull { it.value }?.value}x). Vary them.")
        val ws = Regex("[A-Za-z']+").findAll(low).map { it.value }.toList()
        if (ws.size >= 80) out += ok(ws.toSet().size.toDouble() / ws.size > 0.45, "Good vocabulary variety", "Vocabulary is repetitive. Use synonyms.")
        val avg = GInsight.avg(t)
        out += ok(avg in 8..24, "Sentence length is comfortable ($avg words on average)", "Average sentence is $avg words. " + if (avg > 24) "Shorten them." else "Join some short sentences.")
        if (has(t, "\\b(?:i think|i feel|in my opinion)\\b")) out += "• Tip: in formal essays, state facts instead of \"I think\"."
    }
}
