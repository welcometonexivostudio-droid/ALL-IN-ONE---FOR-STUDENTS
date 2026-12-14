package com.nexivo.allinone

import com.nexivo.allinone.GKind.*

/** Grammar Engine 2.0: subject-verb agreement, tense, verb forms. Pure Kotlin, offline, tiny memory. */
object GEngine {
    private class Tok(val w: String, val s: Int, val e: Int, val sent: Int, val brk: Boolean) {
        val lw = w.lowercase().replace('’', '\'')
    }

    private fun set(s: String) = s.split(' ').toSet()

    private val PLURAL_V = mapOf("are" to "is", "were" to "was", "have" to "has", "do" to "does", "don't" to "doesn't",
        "aren't" to "isn't", "weren't" to "wasn't", "haven't" to "hasn't")
    private val SING_V = mapOf("is" to "are", "was" to "were", "has" to "have", "does" to "do", "doesn't" to "don't",
        "isn't" to "aren't", "wasn't" to "weren't", "hasn't" to "haven't")
    private val INVERT = set("does did can could will would should may might must shall to do what which whose how why when where who whom " +
        "there here whether make makes made let lets help helps see watch hear than as like")
    private val CONJ = set("that because since while when as so though although unless if think thinks believe believes say says said " +
        "know knows feel feels hope hopes agree find found show shows prove proves mean means but then")
    private val DETADJ = set("the a an this that these those my our your his her its their each every another many some all most several few both " +
        "other various different new modern good bad great big small young old current rapid advanced digital social global important " +
        "main whole same only first second third last next one two three four five six seven eight nine ten")
    private val SINGDET = set("a an this each every another one")
    private val FUNC = set("i you he she it we they who whom which that there here what this these those is are was were am be been " +
        "has have had do does did not very also just too so then now more most less much many such own same other another")
    private val PLURAL_IRR = set("people children men women police teeth feet mice geese")
    private val NOT_PLURAL = set("news always sometimes perhaps thus besides towards afterwards regardless whereas does goes says makes takes " +
        "yes gas bus lens chaos bias atlas series species means physics mathematics economics politics ethics this his its as us plus " +
        "kids's was has is")
    private val COLLECTIVE = set("government audience committee management team staff family class group public council board company " +
        "crew jury band data media criteria phenomena police majority minority rest number couple army club")
    private val NOMINAL = set("rich poor young old elderly sick injured wounded unemployed homeless disabled blind deaf dead living brave " +
        "other first second third last best worst most few following above former latter same only whole main next")
    private val SING_NOUNS = set("technology education information knowledge advice homework health pollution music news research software " +
        "equipment furniture traffic weather money water happiness life society science internet environment economy electricity " +
        "mathematics physics economics progress employment unemployment poverty crime violence freedom democracy culture history " +
        "nature air food agriculture industry transport transportation entertainment communication development growth learning " +
        "teaching training exercise sleep stress pressure competition behaviour behavior work travel tourism fashion media")
    private val PLURAL_COMMON = set("students teachers parents friends children people books computers phones mobiles games exams tests " +
        "subjects classes schools colleges universities scientists doctors farmers workers animals trees plants cities countries " +
        "societies governments companies teenagers youngsters adults kids boys girls men women humans machines devices applications " +
        "websites jobs problems benefits advantages disadvantages things ideas points reasons studies skills habits parents " +
        "mothers fathers brothers sisters players citizens leaders customers patients engineers drivers artists writers movies " +
        "songs cars bikes buses trains birds dogs cats")

    private fun tokens(t: String): List<Tok> {
        val out = ArrayList<Tok>()
        var sent = 0
        var prev = 0
        for (m in Regex("[A-Za-z]+(?:['’][A-Za-z]+)?").findAll(t)) {
            val gap = t.substring(prev, m.range.first)
            if (out.isNotEmpty() && gap.any { it == '.' || it == '!' || it == '?' || it == '\n' }) sent++
            out.add(Tok(m.value, m.range.first, m.range.last + 1, sent, gap.any { it in ",;:()\"" }))
            prev = m.range.last + 1
        }
        return out
    }

    // ---------- verb forms ----------
    private val IRREG = mapOf("go" to ("went" to "gone"), "come" to ("came" to "come"), "see" to ("saw" to "seen"), "eat" to ("ate" to "eaten"),
        "buy" to ("bought" to "bought"), "take" to ("took" to "taken"), "give" to ("gave" to "given"), "make" to ("made" to "made"),
        "get" to ("got" to "got"), "have" to ("had" to "had"), "do" to ("did" to "done"), "say" to ("said" to "said"),
        "know" to ("knew" to "known"), "think" to ("thought" to "thought"), "write" to ("wrote" to "written"), "run" to ("ran" to "run"),
        "sit" to ("sat" to "sat"), "stand" to ("stood" to "stood"), "bring" to ("brought" to "brought"), "leave" to ("left" to "left"),
        "meet" to ("met" to "met"), "tell" to ("told" to "told"), "find" to ("found" to "found"), "feel" to ("felt" to "felt"),
        "keep" to ("kept" to "kept"), "begin" to ("began" to "begun"), "drink" to ("drank" to "drunk"), "drive" to ("drove" to "driven"),
        "fall" to ("fell" to "fallen"), "forget" to ("forgot" to "forgotten"), "hold" to ("held" to "held"), "lose" to ("lost" to "lost"),
        "pay" to ("paid" to "paid"), "sleep" to ("slept" to "slept"), "speak" to ("spoke" to "spoken"), "spend" to ("spent" to "spent"),
        "swim" to ("swam" to "swum"), "teach" to ("taught" to "taught"), "wear" to ("wore" to "worn"), "win" to ("won" to "won"),
        "sing" to ("sang" to "sung"), "sell" to ("sold" to "sold"), "send" to ("sent" to "sent"), "build" to ("built" to "built"),
        "catch" to ("caught" to "caught"), "choose" to ("chose" to "chosen"), "draw" to ("drew" to "drawn"), "fly" to ("flew" to "flown"),
        "grow" to ("grew" to "grown"), "hear" to ("heard" to "heard"), "hide" to ("hid" to "hidden"), "ride" to ("rode" to "ridden"),
        "ring" to ("rang" to "rung"), "rise" to ("rose" to "risen"), "shake" to ("shook" to "shaken"), "steal" to ("stole" to "stolen"),
        "throw" to ("threw" to "thrown"), "wake" to ("woke" to "woken"), "understand" to ("understood" to "understood"),
        "become" to ("became" to "become"), "break" to ("broke" to "broken"))
    private val REGULAR = ("visit walk play watch study work call ask help want need like love start stay talk try use open listen learn wait " +
        "look live move cook clean enjoy finish happen invite join jump laugh pass plan reach return show smile travel turn wash celebrate " +
        "arrive decide discuss explain answer attend climb collect complete create dance end fix follow improve offer paint prepare push " +
        "receive remember repeat save shop stop drop").split(' ')

    private fun thirdS(v: String) = when {
        v == "go" || v == "do" -> v + "es"
        v == "have" -> "has"
        v.endsWith("y") && v.length > 2 && v[v.length - 2] !in "aeiou" -> v.dropLast(1) + "ies"
        v.endsWith("s") || v.endsWith("sh") || v.endsWith("ch") || v.endsWith("x") || v.endsWith("z") -> v + "es"
        else -> v + "s"
    }
    private fun regPast(v: String) = when {
        v in setOf("stop", "shop", "drop", "plan") -> v + v.last() + "ed"
        v.endsWith("e") -> v + "d"
        v.endsWith("y") && v.length > 2 && v[v.length - 2] !in "aeiou" -> v.dropLast(1) + "ied"
        else -> v + "ed"
    }
    /** present form (base or he/she form) -> past tense. */
    private val PAST: Map<String, String> = HashMap<String, String>().also { m ->
        for ((b, p) in IRREG) { m[b] = p.first; m[thirdS(b)] = p.first }
        for (b in REGULAR) { m[b] = regPast(b); m[thirdS(b)] = regPast(b) }
    }
    private val BASE_OF_PAST: Map<String, String> = IRREG.entries.associate { it.value.first to it.key } +
        REGULAR.associate { regPast(it) to it }
    private val PP_FIX: Map<String, String> = IRREG.filter { it.value.first != it.value.second }.entries.associate { it.value.first to it.value.second }
    private val PP_AS_PAST: Map<String, String> = IRREG.filter { it.value.first != it.value.second }.entries.associate { it.value.second to it.value.first }
    private val PAST_MARK = Regex("\\b(yesterday|last\\s+(?:night|week|month|year|summer|winter|monday|tuesday|wednesday|thursday|friday|saturday|sunday)|\\w+\\s+(?:days?|weeks?|months?|years?)\\s+ago|ago)\\b", RegexOption.IGNORE_CASE)
    private val NOT_PAST_CTX = Regex("\\b(will|would|shall|going\\s+to|if|whenever|every|usually|always|used\\s+to|tomorrow|next)\\b", RegexOption.IGNORE_CASE)
    private val SUBJ_PRON = set("i he she we they you")
    private val ADV = set("always never often usually really just also then quickly slowly sometimes already")
    fun check(text: String): List<GIssue> {
        val t = tokens(text)
        val out = ArrayList<GIssue>()
        agreement(t, out)
        tense(t, text, out)
        verbForms(t, out)
        for (m in Regex("\\b(everyday)\\b(?=\\s*(?:[.,!?;]|$|\\s(?:and|but|at|in|after|before|by|to|from|for)\\b))", RegexOption.IGNORE_CASE).findAll(text))
            out.add(GIssue(m.range.first, m.range.last + 1, GRAMMAR, "\"Everyday\" is an adjective. For frequency use \"every day\".",
                listOf(GText.matchCase(m.value, "every day"), GText.matchCase(m.value, "daily"))))
        for (m in Regex("\\bthere\\s+(is|was)\\s+(?=(?:many|several|few|numerous|various|two|three|four|five|six|seven|eight|nine|ten|a\\s+few|a\\s+lot\\s+of|lots\\s+of)\\b)", RegexOption.IGNORE_CASE).findAll(text)) {
            val g = m.groups[1]!!
            out.add(GIssue(g.range.first, g.range.last + 1, GRAMMAR, "Subject-verb agreement: use a plural verb with a plural noun after \"there\".",
                listOf(GText.matchCase(g.value, if (g.value.lowercase() == "is") "are" else "were"))))
        }
        return out
    }

    // ---------- subject-verb agreement ----------
    private fun agreement(t: List<Tok>, out: MutableList<GIssue>) {
        for (i in 1 until t.size) {
            val v = t[i]
            val toSing = PLURAL_V[v.lw]
            val toPlur = SING_V[v.lw]
            val pronFix = if (v.lw == "does" && t[i - 1].lw in setOf("they", "we", "you")) "do"
                else if (v.lw == "do" && t[i - 1].lw in setOf("he", "she", "it")) "does" else null
            if (toSing == null && toPlur == null && pronFix == null) continue
            val p = t[i - 1]
            if (p.sent != v.sent || v.brk || p.lw.contains('\'')) continue
            var st = i - 1
            while (st > 0 && t[st - 1].sent == v.sent && !t[st].brk && t[st - 1].lw in DETADJ) st--
            val before = if (st > 0 && t[st - 1].sent == v.sent) t[st - 1] else null
            if (before != null && before.lw in INVERT) continue
            if (pronFix != null) { flag(v, p, pronFix, out); continue }
            if (before != null && before.lw in setOf("and", "or", "nor", "&")) continue
            var ofHead: String? = null
            val singular: Boolean = if (before?.lw == "of") {
                val h = if (st >= 2 && t[st - 2].sent == v.sent) t[st - 2].lw else ""
                if (h in setOf("one", "each", "either", "neither")) { ofHead = h; true } else continue
            } else {
                val ctx = (st < i - 1) || before == null || t[st].brk || before.lw in CONJ
                when {
                    isPlural(p, st, i, ctx, before == null) -> false
                    isSingular(t, p, st, i, ctx) -> true
                    else -> continue
                }
            }
            if (singular && toSing != null && ofHead != null)
                out.add(GIssue(v.s, v.e, GRAMMAR, "Subject-verb agreement: \"$ofHead of\" takes a singular verb, so use \"$toSing\".", listOf(GText.matchCase(v.w, toSing))))
            else if (singular && toSing != null) flag(v, p, toSing, out, true)
            else if (!singular && toPlur != null) flag(v, p, toPlur, out, false)
        }
    }

    private fun flag(v: Tok, p: Tok, fix: String, out: MutableList<GIssue>, singular: Boolean? = null) {
        val msg = if (singular == null) "Subject-verb agreement: use \"$fix\" after \"${p.w}\"."
            else "Subject-verb agreement: \"${p.w}\" is ${if (singular) "singular" else "plural"}, so use \"$fix\"."
        out.add(GIssue(v.s, v.e, GRAMMAR, msg, listOf(GText.matchCase(v.w, fix))))
    }

    private fun isPlural(p: Tok, st: Int, i: Int, ctx: Boolean, first: Boolean): Boolean {
        val w = p.lw
        if (w in PLURAL_IRR) return ctx
        val withDet = st < i - 1
        if (w in PLURAL_COMMON) return ctx
        if (!withDet || p.w[0].isUpperCase() && st == i - 1) return false
        return w.length > 3 && w.endsWith("s") && !w.endsWith("ss") && !w.endsWith("us") && !w.endsWith("is") &&
            !w.endsWith("ous") && !w.endsWith("ics") && w !in NOT_PLURAL && w !in COLLECTIVE && w !in NOMINAL && w !in FUNC
    }

    private fun isSingular(t: List<Tok>, p: Tok, st: Int, i: Int, ctx: Boolean): Boolean {
        val w = p.lw
        if (w == "this") return ctx
        if (w in FUNC || w in COLLECTIVE || w in NOMINAL || w.endsWith("ly") || w.endsWith("ed") || w.endsWith("ing")) return false
        if (w in SING_NOUNS) return ctx
        val sfx = listOf("tion", "sion", "ment", "ness", "ity", "ogy", "ship", "ism", "hood")
        if (!w.endsWith("s") && sfx.any { w.endsWith(it) }) return ctx
        if ((w.endsWith("s") && !(w.endsWith("ss") || w.endsWith("us") || w.endsWith("is"))) || w.endsWith("ous") ||
            w in PLURAL_IRR || w in PLURAL_COMMON || w.length < 3) return false
        if (p.w[0].isUpperCase() && st == i - 1) return false
        // a / this / each / every + noun, or the / my / his ... + noun
        for (k in st until i - 1) if (t[k].lw in SINGDET) return true
        return st < i - 1 && t[st].lw in set("the my his her our your their") && st == i - 2
    }

    // ---------- tense ----------
    private fun tense(t: List<Tok>, text: String, out: MutableList<GIssue>) {
        var a = 0
        while (a < t.size) {
            var b = a
            while (b + 1 < t.size && t[b + 1].sent == t[a].sent) b++
            val seg = text.substring(t[a].s, t[b].e)
            if (PAST_MARK.containsMatchIn(seg) && !NOT_PAST_CTX.containsMatchIn(seg)) {
                for (i in a until b) {
                    val isPron = t[i].lw in SUBJ_PRON
                    val isNoun = !isPron && i + 2 <= b && t[i].lw in set("the my his her our their") && t[i + 1].lw !in FUNC
                    if (!isPron && !isNoun) continue
                    if (i > a && t[i - 1].lw in INVERT) continue
                    if (isNoun && i > a && t[i - 1].lw in set("that which who where when how what if because whether as")) continue
                    var j = if (isPron) i + 1 else i + 2
                    if (isPron && j <= b && t[j].lw in ADV) j++
                    if (j > b) continue
                    val w = t[j].lw
                    val fix = when (w) {
                        "am", "is" -> "was"; "are" -> "were"; "has", "have" -> "had"; "does", "do" -> "did"
                        else -> PAST[w]
                    } ?: continue
                    if ((w == "have" || w == "has") && j + 1 <= b && t[j + 1].lw.endsWith("ed")) continue
                    out.add(GIssue(t[j].s, t[j].e, GRAMMAR, "Tense: this sentence is about the past, so use the past tense.", listOf(GText.matchCase(t[j].w, fix))))
                }
            }
            a = b + 1
        }
    }
    // ---------- irregular verb forms ----------
    private fun verbForms(t: List<Tok>, out: MutableList<GIssue>) {
        val aux = set("have has had haven't hasn't hadn't i've you've we've they've he's she's")
        for (i in 1 until t.size) {
            val w = t[i].lw
            if (t[i].sent != t[i - 1].sent) continue
            // have went -> have gone
            if (w in PP_FIX) {
                var k = i - 1
                if (t[k].lw in set("already just never ever not also") && k > 0) k--
                if (t[k].lw in aux && t[k].sent == t[i].sent)
                    out.add(GIssue(t[i].s, t[i].e, GRAMMAR, "Verb form: after \"${t[k].w}\" use the past participle (\"${PP_FIX[w]}\").", listOf(PP_FIX[w]!!)))
            }
            // I seen / I done -> I saw / I have seen
            if (w in PP_AS_PAST && t[i - 1].lw in set("i we you they he she")) {
                val has = if (t[i - 1].lw in setOf("he", "she")) "has" else "have"
                if (i < 2 || t[i - 2].lw !in INVERT)
                    out.add(GIssue(t[i].s, t[i].e, GRAMMAR, "Verb form: \"${t[i].w}\" needs \"$has\" before it, or use the simple past.",
                        listOf(PP_AS_PAST[w]!!, "$has $w")))
            }
            // Did he went -> Did he go ; she doesn't goes -> doesn't go
            val a1 = t[i - 1].lw
            val aux: String? = when {
                a1 in setOf("didn't", "doesn't", "don't") -> a1
                i >= 2 && t[i - 2].sent == t[i].sent && a1 in set("i he she we they you it") && t[i - 2].lw in setOf("did", "does", "do") -> t[i - 2].lw
                else -> null
            }
            if (aux != null) {
                val base = BASE_OF_PAST[w]?.takeIf { it != w } ?: thirdSBase(w)
                if (base != null) {
                    val shown = if (a1 == aux) t[i - 1].w else t[i - 2].w
                    out.add(GIssue(t[i].s, t[i].e, GRAMMAR, "Use the base form of the verb after \"$shown\".", listOf(base)))
                }
            }
        }
    }

    /** Removes false alarms from the older regex rules: questions like "Does he have...?" and "Did you use to...?". */
    private val SUPPRESS = listOf("Use \"has\" with he", "Add -s or -es to the verb", "Use a singular verb here", "Did you mean \"used to\"")
    private val LEAD = set("does did do can could will would should may might must shall to let make help not didn't doesn't don't")
    fun suppress(text: String, list: List<GIssue>): List<GIssue> = list.filter { i ->
        if (SUPPRESS.none { i.msg.startsWith(it) }) return@filter true
        val ws = Regex("[A-Za-z']+").findAll(text.substring(0, i.start)).map { it.value.lowercase() }.toList()
        val lead = if (ws.size >= 2) ws[ws.size - 2] else ""
        val subj = i.msg.startsWith("Did you mean")
        !(lead in LEAD || (subj && ws.isNotEmpty() && ws.last() == "you" && lead in LEAD))
    }
    private fun thirdSBase(w: String): String? = (IRREG.keys + REGULAR).firstOrNull { thirdS(it) == w && it != w }

    // ---------- sentence analyser ----------
    class Sent(val text: String, val type: String, val tense: String, val voice: String, val subject: String, val verb: String, val note: String?)

    private val SUB = set("because although though while whereas if unless until when whenever since after before as that which who whom whose where")
    private val AUXV = set("is am are was were be been being have has had do does did will would shall should can could may might must")
    private val VERBLIKE: Set<String> by lazy { (IRREG.keys + REGULAR + PAST.keys + BASE_OF_PAST.keys + IRREG.values.map { it.second }).toSet() }

    fun analyse(text: String): List<Sent> =
        Regex("[^.!?\\n]+[.!?]*").findAll(text).map { it.value.trim() }.filter { it.any { c -> c.isLetter() } }.take(40).map { s ->
            val w = Regex("[A-Za-z']+").findAll(s).map { it.value.lowercase() }.toList()
            val vi = w.indexOfFirst { it in AUXV || it in VERBLIKE || (it.length > 4 && it.endsWith("ed")) }
            val sub = w.any { it in SUB }
            val comp = Regex(",\\s*(and|but|or|so|yet)\\b|;", RegexOption.IGNORE_CASE).containsMatchIn(s)
            val type = when { sub && comp -> "Compound-complex"; sub -> "Complex"; comp -> "Compound"; else -> "Simple" }
            val tense = when {
                w.any { it == "will" || it == "shall" } || Regex("going to").containsMatchIn(s.lowercase()) -> "Future"
                Regex("\\b(have|has)\\s+\\w+(ed|en|ne|wn)\\b").containsMatchIn(s.lowercase()) -> "Present perfect"
                Regex("\\bhad\\s+\\w+").containsMatchIn(s.lowercase()) -> "Past perfect"
                w.any { it == "was" || it == "were" || it == "did" || it in BASE_OF_PAST } || w.any { it.length > 4 && it.endsWith("ed") } -> "Past"
                w.any { it == "am" || it == "is" || it == "are" } && w.any { it.endsWith("ing") } -> "Present continuous"
                else -> "Present"
            }
            val pas = Regex("\\b(is|are|was|were|be|been|being)\\s+(\\w+ly\\s+)?(\\w+ed|written|taken|given|made|done|seen|known|shown|chosen|broken|spoken|built|sent|held|kept|found|told|brought|taught|caught)\\b", RegexOption.IGNORE_CASE)
            val voice = if (pas.containsMatchIn(s)) "Passive" else "Active"
            val subject = if (vi <= 0) "(none found)" else w.take(vi).joinToString(" ").take(40)
            val note = when {
                vi < 0 -> "Possible fragment: no verb found."
                sub && !comp && w.firstOrNull() in SUB && !Regex(",").containsMatchIn(s) -> "Possible fragment: starts a dependent clause."
                w.size > 35 -> "Long sentence: consider splitting it."
                else -> null
            }
            Sent(s, type, tense, voice, subject, if (vi >= 0) w[vi] else "-", note)
        }.toList()
}
