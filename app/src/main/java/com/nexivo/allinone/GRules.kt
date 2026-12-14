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
        out.addAll(GEngine.check(text))
        for (rule in RULES + RULES2 + RULES3) for (m in rule.re.findAll(text)) {
            val fx = rule.fix(m, text) ?: continue
            val gr = m.groups[rule.g] ?: continue
            out.add(GIssue(gr.range.first, gr.range.last + 1, rule.kind, rule.msg, fx))
        }
        for (m in Regex("[A-Za-z']+").findAll(text)) {
            val w = m.value.lowercase().trim('\'')
            val fix = GTypos.map[w] ?: GTypos2.map[w] ?: continue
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
        return dedupe(GEngine.suppress(text, out).filter { GText.key(text, it) !in ignored })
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

private val INDIAN = mapOf(
    "discuss about" to "discuss", "return back" to "return", "revert back" to "revert", "reply back" to "reply",
    "more better" to "better", "most best" to "best", "cope up with" to "cope with", "emphasize on" to "emphasize",
    "emphasise on" to "emphasise", "enter into" to "enter", "reach to" to "reach", "explain me" to "explain to me",
    "prepone" to "bring forward", "do the needful" to "do what is needed", "kindly revert" to "please reply",
    "cousin brother" to "cousin", "cousin sister" to "cousin", "out of station" to "out of town",
    "in regards to" to "regarding", "suppose to" to "supposed to", "different than" to "different from"
)
private val STATIVE = mapOf("knowing" to "know", "understanding" to "understand", "wanting" to "want", "liking" to "like",
    "loving" to "love", "hating" to "hate", "believing" to "believe", "needing" to "need", "owning" to "own")
private val REDUNDANT = mapOf("advance planning" to "planning", "past history" to "history", "future plans" to "plans",
    "end result" to "result", "final outcome" to "outcome", "close proximity" to "proximity", "completely finished" to "finished",
    "unexpected surprise" to "surprise", "free gift" to "gift", "join together" to "join", "added bonus" to "bonus",
    "basic fundamentals" to "fundamentals", "true fact" to "fact", "repeat again" to "repeat")
private val BASE = mapOf("went" to "go", "came" to "come", "saw" to "see", "ate" to "eat", "took" to "take", "gave" to "give",
    "wrote" to "write", "got" to "get", "made" to "make", "said" to "say", "knew" to "know", "thought" to "think")
private val ADJ = setOf("tired", "excited", "interested", "married", "surprised", "worried", "scared", "bored", "confused", "pleased",
    "satisfied", "concerned", "delighted", "disappointed", "determined", "relaxed", "crowded", "limited", "advanced", "talented",
    "experienced", "qualified", "supposed", "used", "related", "based", "located", "involved", "annoyed", "amazed", "shocked",
    "embarrassed", "exhausted", "stressed", "thrilled", "motivated", "prepared", "organized", "organised", "dedicated",
    "committed", "isolated", "detailed", "balanced", "skilled", "gifted", "blessed")

private fun thirdS(v: String) = when {
    v == "go" -> "goes"
    v.endsWith("y") && v.length > 2 && v[v.length - 2] !in "aeiou" -> v.dropLast(1) + "ies"
    else -> v + "s"
}

private val RULES2 = listOf(
    r(GRAMMAR, "\\b(${INDIAN.keys.joinToString("|")})\\b", "Common Indian-English wording. Standard English is clearer.", 1, true) { m, _ ->
        listOfNotNull(INDIAN[m.groupValues[1].lowercase()]?.let { GText.matchCase(m.groupValues[1], it) }) },
    r(GRAMMAR, "\\b(I am (${STATIVE.keys.joinToString("|")}))\\b", "These verbs are not used in the continuous form", 1, true) { m, _ ->
        listOf(GText.matchCase(m.groupValues[1], "I " + STATIVE[m.groupValues[2].lowercase()])) },
    r(GRAMMAR, "\\b(?:didn't|did not|doesn't|does not|don't|do not|can't|cannot|couldn't|won't|wouldn't)\\s+(${BASE.keys.joinToString("|")})\\b",
        "Use the base form of the verb here", 1, true) { m, _ -> listOf(BASE[m.groupValues[1].lowercase()]!!) },
    r(GRAMMAR, "\\b(?:everyone|everybody|someone|somebody|nobody|anyone|anybody)\\s+(are|were|have|do)\\b", "Use a singular verb here", 1, true) { m, _ ->
        listOf(GText.matchCase(m.groupValues[1], mapOf("are" to "is", "were" to "was", "have" to "has", "do" to "does")[m.groupValues[1].lowercase()]!!)) },
    r(GRAMMAR, "\\b(?:he|she)\\s+(go|come|want|need|like|know|think|say|make|take|get|see|live|work|play|study|read|write|eat|speak|feel|look|try|love|help|call)\\b",
        "Add -s or -es to the verb after he or she", 1, true) { m, _ -> listOf(thirdS(m.groupValues[1].lowercase())) },
    r(GRAMMAR, "\\bless\\s+(people|students|books|mistakes|errors|words|questions|things|items|friends|cars|marks)\\b",
        "Use \"fewer\" with things you can count", 0, true) { m, _ -> listOf("fewer " + m.groupValues[1]) },
    r(GRAMMAR, "\\b(many)\\s+(?:water|money|time|information|advice|furniture|homework|work|luggage|traffic|rice|knowledge)\\b",
        "Use \"much\" with uncountable nouns", 1, true) { m, _ -> listOf(GText.matchCase(m.groupValues[1], "much")) },
    r(GRAMMAR, "\\b(much)\\s+(?:people|students|books|friends|mistakes|things|questions|words|cars|marks)\\b",
        "Use \"many\" with things you can count", 1, true) { m, _ -> listOf(GText.matchCase(m.groupValues[1], "many")) },
    r(GRAMMAR, "\\bbetween you and\\s+(I)\\b", "Use \"me\" after a preposition", 1) { _, _ -> listOf("me") },
    r(GRAMMAR, "\\b(?:I|we|they|he|she|it|you)\\s+(use to)\\b", "Did you mean \"used to\"?", 1, true) { _, _ -> listOf("used to") },
    r(GRAMMAR, "\\b(informations|advices|furnitures|homeworks|equipments|knowledges|luggages|feedbacks)\\b",
        "This word has no plural form", 1, true) { m, _ -> listOf(GText.matchCase(m.groupValues[1], m.groupValues[1].lowercase().dropLast(1))) },
    r(STYLE, "\\b(${REDUNDANT.keys.joinToString("|")})\\b", "Redundant wording", 1, true) { m, _ ->
        listOfNotNull(REDUNDANT[m.groupValues[1].lowercase()]) },
    r(STYLE, "\\b((?:very|really|extremely|quite|basically|actually|literally|totally|honestly|obviously|simply)\\s+)(?=\\p{L})",
        "Filler word. Cutting it often makes the sentence stronger.", 1, true) { _, _ -> listOf("") },
    r(STYLE, "\\b((?:is|are|was|were|be|been|being)\\s+(?:\\w+ly\\s+)?(?:\\w+ed|written|taken|given|made|done|seen|known|shown|chosen|broken|spoken|driven|eaten|forgotten|hidden|stolen|built|sent|held|kept|found|told|brought|taught|caught))\\b",
        "Passive voice. An active sentence is usually clearer.", 1, true) { m, _ ->
        val w = m.groupValues[1].substringAfterLast(' ').lowercase()
        if (w in ADJ || (w.endsWith("ed") && w.length <= 3)) null else emptyList() }
)

object GTypos2 {
    val map: Map<String, String> = (
        "accross=across;agressive=aggressive;apparant=apparent;athelete=athlete;bizzare=bizarre;buisness=business;bussiness=business;" +
        "catagory=category;cemetary=cemetery;changable=changeable;cheif=chief;cieling=ceiling;comming=coming;comparision=comparison;" +
        "competion=competition;completly=completely;consistant=consistent;continous=continuous;critisism=criticism;curiousity=curiosity;" +
        "decison=decision;definitly=definitely;dissapear=disappear;dissapoint=disappoint;eigth=eighth;enviornment=environment;" +
        "equiptment=equipment;exagerate=exaggerate;excellant=excellent;familar=familiar;fourty=forty;fullfil=fulfil;garantee=guarantee;" +
        "harrass=harass;humourous=humorous;imediately=immediately;incidently=incidentally;intellegent=intelligent;intelligance=intelligence;" +
        "interupt=interrupt;jewelery=jewellery;lazyness=laziness;libary=library;lisence=license;maintainance=maintenance;" +
        "mischievious=mischievous;mispell=misspell;neice=niece;ocassion=occasion;occassionally=occasionally;pasttime=pastime;" +
        "percieve=perceive;perfom=perform;plesant=pleasant;politican=politician;practicle=practical;pronounciation=pronunciation;" +
        "publicaly=publicly;reccomend=recommend;reciept=receipt;religous=religious;remeber=remember;rember=remember;repitition=repetition;" +
        "resturant=restaurant;secratary=secretary;sience=science;scedule=schedule;speciallity=speciality;succesfully=successfully;" +
        "sucessful=successful;surprize=surprise;temperture=temperature;tommorrow=tomorrow;unforseen=unforeseen;unnecesary=unnecessary;" +
        "vegatable=vegetable;vehical=vehicle;visable=visible;wheather=weather;whereever=wherever;withold=withhold;yeild=yield;" +
        "yesturday=yesterday;teacer=teacher;homwork=homework;assigment=assignment;excercise=exercise;mathamatics=mathematics;chemestry=chemistry"
        ).split(';').associate { it.substringBefore('=') to it.substringAfter('=') }
}

private val NEG = mapOf("nothing" to "anything", "nobody" to "anybody", "nowhere" to "anywhere", "never" to "ever", "none" to "any", "no" to "any")
private val ING = mapOf("eat" to "eating", "play" to "playing", "study" to "studying", "walk" to "walking", "sleep" to "sleeping",
    "watch" to "watching", "sing" to "singing", "speak" to "speaking", "cook" to "cooking", "drink" to "drinking")
private val MODAL = mapOf("goes" to "go", "comes" to "come", "eats" to "eat", "plays" to "play", "studies" to "study", "knows" to "know",
    "wants" to "want", "needs" to "need", "likes" to "like", "makes" to "make", "takes" to "take", "does" to "do", "has" to "have",
    "says" to "say", "thinks" to "think")
private val INFORMAL = mapOf("gonna" to "going to", "wanna" to "want to", "gotta" to "have to", "kinda" to "kind of", "sorta" to "sort of",
    "dunno" to "do not know", "lemme" to "let me", "gimme" to "give me", "ain't" to "is not", "pls" to "please", "plz" to "please",
    "thx" to "thanks", "btw" to "by the way", "idk" to "I do not know", "ur" to "your", "bcoz" to "because", "cuz" to "because",
    "tho" to "though", "okay" to "all right", "stuff" to "things", "guys" to "everyone", "kids" to "children", "lots of" to "many")
private val WEAK = mapOf("very good" to "excellent", "very bad" to "terrible", "very big" to "enormous", "very small" to "tiny",
    "very happy" to "delighted", "very sad" to "miserable", "very important" to "crucial", "very tired" to "exhausted",
    "very hard" to "challenging", "very smart" to "brilliant", "very fast" to "rapid", "very old" to "ancient",
    "very beautiful" to "stunning", "very angry" to "furious", "very scared" to "terrified", "a lot of" to "many",
    "get better" to "improve", "look into" to "investigate", "find out" to "discover", "bring up" to "mention", "a bit" to "slightly")
private const val SUBJ = "you|he|she|we|they|I|it|there|this|that"

private val RULES3 = listOf(
    r(GRAMMAR, "\\b(?:don't|doesn't|didn't|can't|won't|isn't|aren't|wasn't|weren't|haven't|hasn't|hadn't|couldn't|wouldn't|shouldn't|cannot|do not|does not|did not)\\s+(?:\\w+\\s+)?(nothing|nobody|nowhere|never|none|no(?![.,!?]|\\s+(?:to|more|longer|matter|doubt|problem|way)\\b))\\b",
        "Double negative. Use only one negative word.", 1, true) { m, _ -> listOf(NEG[m.groupValues[1].lowercase()] ?: "any") },
    r(GRAMMAR, ",\\s+(however|therefore|moreover|furthermore|consequently|nevertheless|hence|thus)\\s+(?=(?:I|he|she|it|we|they|you|the|this|that|there|my|his|her|our|their)\\b)",
        "Comma splice. Join two full sentences with a semicolon, or start a new sentence.", 0, true) { m, _ ->
        listOf("; " + m.groupValues[1].lowercase() + ", ") },
    r(GRAMMAR, "(?m)(?:^|[.!?]\\s+)If\\s+(?:\\w+\\s+){1,3}?(will|would)\\s+(?!(?:like|prefer|care|mind|kindly|please|be|excuse|permit|allow)\\b)(?=\\w)",
        "After \"if\" use the present tense, not will or would. (If it rains, I will stay home.)", 1) { _, _ -> emptyList() },
    r(GRAMMAR, "(?m)(?:^|[.!?]\\s+)(?!Because of\\b)((?:Because|Although|Though|Whereas|While|Unless|Until)\\s+[^.!?,;\\n]{3,60})(?=[.!?])",
        "Possible sentence fragment. This clause needs a main clause to complete it.", 1) { _, _ -> emptyList() },
    r(PUNCT, "(?m)(?:^|[.!?]\\s+)(?!(?:Do|Have) (?:it|this|that)\\b)((?:(?:Do|Does|Did|Can|Could|Would|Should|Will|Is|Are|Was|Were|Have|Has)\\s+(?:$SUBJ)|(?:Why|How|Where|When|What|Who)\\s+(?:do|does|did|is|are|can|will|should|would|was|were)\\s+(?:$SUBJ|the|your|my))\\b[^.!?\\n]{2,100})(\\.)(?=\\s|$)",
        "This looks like a question. End it with a question mark.", 2) { _, _ -> listOf("?") },
    conf("\\bdepend(?:s|ed|ing)?\\s+(of|from)\\b", "on", "Say \"depend on\""),
    conf("\\binterested\\s+(on|about)\\b", "in", "Say \"interested in\""),
    conf("\\bmarried\\s+(with)\\b", "to", "Say \"married to\""),
    conf("\\b(?:angry|annoyed|upset)\\s+(on)\\b", "with", "Say \"angry with\" a person"),
    conf("\\bafraid\\s+(from|off)\\b", "of", "Say \"afraid of\""),
    conf("\\bproud\\s+(for|on)\\b", "of", "Say \"proud of\""),
    conf("\\bgood\\s+(in)(?=\\s+(?:math|maths|english|science|studies|sports|drawing|singing)\\b)", "at", "Say \"good at\""),
    conf("\\b(listen)(?=\\s+(?:music|songs?|radio|lectures?|him|her|me|them|us)\\b)", "listen to", "Use \"listen to\""),
    conf("(?m)(?:^|[.!?]\\s+)(Me)(?=\\s+and\\s+(?:my\\s+|his\\s+|her\\s+)?\\w+\\s+(?:went|are|were|have|had|will|did|can|do|play|study|go|got|saw)\\b)",
        "I", "Use \"I\" for the subject and put yourself last: \"My friend and I went\""),
    r(GRAMMAR, "\\b(?:am|is|are|was|were)\\s+(${ING.keys.joinToString("|")})\\b(?!\\s+(?:by|to)\\b)",
        "After am, is, are, was or were use the -ing form (is eating)", 1, true) { m, _ -> listOf(ING[m.groupValues[1].lowercase()]!!) },
    r(GRAMMAR, "\\b(?:can|could|will|would|should|must|may|might|shall)\\s+(${MODAL.keys.joinToString("|")})\\b",
        "After a modal verb use the base form (can go)", 1, true) { m, _ -> listOf(MODAL[m.groupValues[1].lowercase()]!!) },
    r(STYLE, "\\b(${INFORMAL.keys.joinToString("|")})\\b", "Informal word. Use formal language in academic writing.", 1, true) { m, _ ->
        listOf(GText.matchCase(m.groupValues[1], INFORMAL[m.groupValues[1].lowercase()]!!)) },
    r(STYLE, "\\b(${WEAK.keys.joinToString("|")})\\b", "Weak wording. A stronger word reads better.", 1, true) { m, _ ->
        listOf(GText.matchCase(m.groupValues[1], WEAK[m.groupValues[1].lowercase()]!!)) }
)
