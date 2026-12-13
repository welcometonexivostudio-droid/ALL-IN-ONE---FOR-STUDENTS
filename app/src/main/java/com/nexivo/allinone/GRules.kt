package com.nexivo.allinone

import com.nexivo.allinone.GKind.*

private class GRulesR(val kind: GKind, val re: Regex, val msg: String, val g: Int, val fix: (MatchResult, String) -> List<String>?)

// fix returns null = not a problem, empty list = problem without a suggestion
private fun r(kind: GKind, p: String, msg: String, g: Int = 0, ic: Boolean = false, fix: (MatchResult, String) -> List<String>?) =
    GRulesR(kind, Regex(p, if (ic) setOf(RegexOption.IGNORE_CASE) else emptySet()), msg, g, fix)

private fun conf(p: String, rep: String, msg: String) =
    r(GRAMMAR, p, msg, 1, true) { m, _ -> listOf(GText.matchCase(m.groupValues[1], rep)) }

private fun sv(p: String, msg: String, f: (String) -> String) =
    r(GRAMMAR, p, msg, 1, true) { m, _ -> listOf(GText.matchCase(m.groupValues[1], f(m.groupValues[1].lowercase()))) }

private val ABBR = setOf("e.g", "i.e", "etc", "vs", "mr", "mrs", "ms", "dr", "no", "fig", "approx", "st", "prof", "a.m", "p.m", "u.s")
private val KEEP = setOf("had", "that", "is", "very", "bye", "no", "so", "ha")
private val WORDY = mapOf(
    "in order to" to "to", "due to the fact that" to "because", "at this point in time" to "now",
    "at the present time" to "now", "in the event that" to "if", "a large number of" to "many",
    "the majority of" to "most", "for the purpose of" to "for", "has the ability to" to "can",
    "in spite of the fact that" to "although", "each and every" to "every", "first and foremost" to "first"
)
private val SOFT = listOf("univers", "unit", "unif", "union", "uniq", "unic", "use", "usu", "uten", "util", "utop", "euro", "eulog", "ubiq")
private val SILENT_H = listOf("hour", "honest", "honor", "honour", "heir")

private fun vowelSound(w: String): Boolean {
    val l = w.lowercase()
    if (w.length > 1 && w == w.uppercase()) return l[0] in "aefhilmnorsx"
    if (SILENT_H.any { l.startsWith(it) }) return true
    if (l in setOf("one", "once", "ones", "oneself") || SOFT.any { l.startsWith(it) }) return false
    return l[0] in "aeiou"
}

private val RULES = listOf(
    r(GRAMMAR, "\\b([A-Za-z']+)\\s+\\1\\b", "Repeated word", 0, true) { m, _ ->
        if (m.groupValues[1].lowercase() in KEEP) null else listOf(m.groupValues[1]) },
    r(PUNCT, "(?<=\\S) {2,}(?=\\S)", "Extra spaces") { _, _ -> listOf(" ") },
    r(PUNCT, "(?<=[\\p{L}\\p{N})\"”']) +([,.;:!?])(?=\\s|$)", "Remove the space before the punctuation mark") { m, _ -> listOf(m.groupValues[1]) },
    r(PUNCT, "(?<=\\p{L}),(?=\\p{L})", "Add a space after the comma") { _, _ -> listOf(", ") },
    r(PUNCT, "(?<=[a-z])[.!?](?=[A-Z][a-z])", "Add a space after the full stop") { m, _ -> listOf(m.value + " ") },
    r(GRAMMAR, "(?m)(?:^|[.!?]\\s+)([a-z])", "Start the sentence with a capital letter", 1) { m, t ->
        val before = t.substring(0, m.groups[1]!!.range.first).trimEnd()
        val w = before.dropLast(1).takeLastWhile { it.isLetter() || it == '.' }.lowercase()
        if (before.endsWith(".") && (w in ABBR || w.length == 1)) null else listOf(m.groupValues[1].uppercase()) },
    r(GRAMMAR, "(?<![\\w.(])i(?![\\w.)])", "Capitalise \"I\"") { _, _ -> listOf("I") },
    r(GRAMMAR, "\\b([Aa])\\s+([A-Za-z]+)", "Use \"an\" before a vowel sound", 1) { m, _ ->
        if (vowelSound(m.groupValues[2])) listOf(GText.matchCase(m.groupValues[1], "an")) else null },
    r(GRAMMAR, "\\b([Aa]n)\\s+([A-Za-z]+)", "Use \"a\" before a consonant sound", 1) { m, _ ->
        if (!vowelSound(m.groupValues[2])) listOf(GText.matchCase(m.groupValues[1], "a")) else null },
    conf("\\b(your)\\s+(?:going|doing|being|not|welcome|right|wrong|really|very|so|too|an?)\\b", "you're", "Did you mean \"you're\" (you are)?"),
    conf("\\b(you're)\\s+(?:own|car|house|name|books?|friends?|mother|father|work|job|phone|school|family)\\b", "your", "Did you mean \"your\"?"),
    conf("\\b(their)\\s+(?:is|are|was|were|will|has|have)\\b", "there", "Did you mean \"there\"?"),
    conf("\\b(there)\\s+(?:own|house|car|books?|friends?|work|names?|family|parents|teacher)\\b", "their", "Did you mean \"their\"?"),
    conf("\\b(its)\\s+(?:a|an|the|not|been|going|very|so|too)\\b", "it's", "Did you mean \"it's\" (it is)?"),
    conf("\\b(it's)\\s+(?:own|name|colou?r|size|way|purpose|owner)\\b", "its", "Did you mean \"its\" (belonging to it)?"),
    conf("\\b(?:more|less|better|worse|bigger|smaller|greater|rather|other|faster|slower|higher|lower|taller|older|younger|easier|harder)\\s+(then)\\b", "than", "Use \"than\" in comparisons"),
    conf("\\b(?:could|would|should|must|might)\\s+(of)\\b", "have", "Use \"have\", not \"of\""),
    conf("\\b(?:will|might|not|to)\\s+(loose)\\b", "lose", "Did you mean \"lose\"?"),
    conf("\\b(?:an?|the|no|any|side)\\s+(affect)\\b", "effect", "Did you mean the noun \"effect\"?"),
    conf("\\b(?:an?|the|some|good|any|my)\\s+(advise)\\b", "advice", "Did you mean the noun \"advice\"?"),
    conf("\\b(to)\\s+(?:much)\\b", "too", "Did you mean \"too\"?"),
    conf("\\b(lets)\\s+(?:go|do|see|try|start|get|make|take|have|talk)\\b", "let's", "Did you mean \"let's\" (let us)?"),
    sv("\\b(?:he|she|it)\\s+(don't|do not)\\b", "Use \"doesn't\" with he, she and it") { if (it.contains("not")) "does not" else "doesn't" },
    sv("\\b(?:I|you|we|they)\\s+(doesn't|does not)\\b", "Use \"don't\" with I, you, we and they") { if (it.contains("not")) "do not" else "don't" },
    sv("\\b(?:he|she|it)\\s+(have)\\b", "Use \"has\" with he, she and it") { "has" },
    sv("\\b(?:I|you|we|they)\\s+(has)\\b", "Use \"have\" with I, you, we and they") { "have" },
    sv("\\b(?:they|we|you)\\s+(is|was)\\b", "Use \"are\" or \"were\" with they, we and you") { if (it == "is") "are" else "were" },
    sv("\\b(?:he|she|it)\\s+(are)\\b", "Use \"is\" with he, she and it") { "is" },
    sv("\\b(?:these|those)\\s+(is|was)\\b", "Use \"are\" or \"were\" with plural words") { if (it == "is") "are" else "were" },
    r(GRAMMAR, "\\bI\\s+(is|are)\\b", "Use \"am\" with I", 1) { _, _ -> listOf("am") },
    r(PUNCT, "[!?]{2,}", "Use a single mark") { m, _ -> if (m.value == "?!" || m.value == "!?") null else listOf(m.value.take(1)) },
    r(PUNCT, "\\.{4,}", "Use three dots for an ellipsis") { _, _ -> listOf("...") },
    r(PUNCT, ",{2,}", "Repeated comma") { _, _ -> listOf(",") },
    r(PUNCT, "(?m)(?:^|[.!?]\\s+)(However|Therefore|Moreover|Furthermore|Nevertheless|Consequently|Additionally|Meanwhile|Firstly|Secondly|Thirdly)(?=\\s+(?!(?:hard|much|many|little|long|good|bad|fast|big|small)\\b)[A-Za-z])",
        "Add a comma after the introductory word", 1) { m, _ -> listOf(m.groupValues[1] + ",") },
    r(GRAMMAR, "\\b(monday|tuesday|wednesday|thursday|friday|saturday|sunday|january|february|april|june|july|august|september|october|november|december|india|indian|english|hindi)\\b",
        "Capitalise names of days, months, languages and places", 1) { m, _ -> listOf(m.groupValues[1].replaceFirstChar { it.uppercase() }) },
    r(STYLE, "\\b(${WORDY.keys.joinToString("|")})\\b", "Wordy phrase. Shorter is clearer.", 1, true) { m, _ ->
        listOfNotNull(WORDY[m.groupValues[1].lowercase()]) }
)

object GRules {
    fun check(text: String, ignored: Set<String>, dict: Set<String>): List<GIssue> {
        val out = ArrayList<GIssue>()
        for (rule in RULES) for (m in rule.re.findAll(text)) {
            val fx = rule.fix(m, text) ?: continue
            val gr = m.groups[rule.g] ?: continue
            out.add(GIssue(gr.range.first, gr.range.last + 1, rule.kind, rule.msg, fx))
        }
        for (m in Regex("[A-Za-z']+").findAll(text)) {
            val w = m.value.lowercase().trim('\'')
            val fix = GTypos.map[w] ?: continue
            if (w in dict) continue
            out.add(GIssue(m.range.first, m.range.last + 1, SPELLING, "Possible spelling mistake", listOf(GText.matchCase(m.value, fix))))
        }
        for (m in Regex("[^.!?\\n]+[.!?]*").findAll(text)) {
            val n = GText.words(m.value)
            if (n > 35) out.add(GIssue(m.range.first, m.range.last + 1, STYLE, "Long sentence ($n words). Consider splitting it.", emptyList()))
        }
        val t = text.trimEnd()
        val ll = t.substringAfterLast('\n')
        val lw = Regex("[A-Za-z]+$").find(ll)
        if (lw != null && GText.words(ll) >= 5 && ll.last().isLetterOrDigit())
            out.add(GIssue(t.length - lw.value.length, t.length, PUNCT, "Add a full stop or other end mark", listOf(lw.value + ".")))
        return dedupe(out.filter { GText.key(text, it) !in ignored })
    }

    /** Drops overlapping issues (deep-check results win). Long-sentence hints may overlap others. */
    fun dedupe(l: List<GIssue>): List<GIssue> {
        val (long, rest) = l.partition { it.msg.startsWith("Long sentence") }
        val res = ArrayList<GIssue>()
        var end = -1
        for (i in rest.sortedWith(compareBy({ it.start }, { if (it.online) 0 else 1 }, { -(it.end - it.start) }))) {
            if (i.start >= end) { res.add(i); end = i.end }
        }
        return (res + long).sortedBy { it.start }
    }
}
