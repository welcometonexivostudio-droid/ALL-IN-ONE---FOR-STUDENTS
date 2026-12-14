package com.nexivo.allinone

/** Offline helpers: understand a typed sentence, change the wording tone, tidy text. No internet, no AI model. */
object CParse {
    class Parsed(val cert: Cert, val filled: List<String>)

    private val KINDS = listOf(
        "first (?:prize|position|place|rank)|1st|winner of first|\\bfirst\\b" to "First Position",
        "second (?:prize|position|place|rank)|2nd|runner.?up" to "Second Position",
        "third (?:prize|position|place|rank)|3rd" to "Third Position",
        "science (?:exhibition|fair)" to "Science Exhibition",
        "workshop" to "Workshop", "internship|intern\\b" to "Internship", "training" to "Training",
        "course|completion of" to "Course Completion", "teacher" to "Teacher Appreciation",
        "volunteer" to "Volunteer", "leadership|captain|head boy|head girl|prefect" to "Leadership",
        "attendance" to "Attendance", "best performer|best student|best player" to "Best Performer",
        "sports?|football|cricket|kabaddi|athletic|race|badminton|chess|kho.?kho|volleyball|basketball" to "Sports Achievement",
        "academic|topper|top rank" to "Academic Excellence", "winner|won\\b|victory" to "Competition Winner",
        "project" to "Project Completion", "special recognition" to "Special Recognition",
        "appreciation|gratitude|thank" to "Appreciation", "merit" to "Merit", "excellence" to "Excellence",
        "participat|attended|took part" to "Participation", "achievement|award" to "Achievement"
    )
    private val ROLES = listOf("Principal", "Vice Principal", "Headmaster", "Headmistress", "Director", "Chairman", "Chairperson", "Class Teacher",
        "Coordinator", "Event Coordinator", "Head of Department", "Secretary", "Founder", "Manager", "Mentor", "Trainer")
    private val MONTHS = "January|February|March|April|May|June|July|August|September|October|November|December|Jan|Feb|Mar|Apr|Jun|Jul|Aug|Sep|Sept|Oct|Nov|Dec"
    private val STOP = setOf("Class", "Grade", "Science", "Annual", "The", "Principal", "School", "College", "First", "Second", "Third", "Certificate", "Prize", "Winner")

    fun title(s: String) = s.trim().split(Regex("\\s+")).joinToString(" ") { w -> w.lowercase().replaceFirstChar { it.uppercase() } }

    fun parse(text: String, base: Cert, today: String): Parsed {
        val t = text.trim().replace(Regex("\\s+"), " ")
        var c = base
        val got = ArrayList<String>()
        fun set(label: String, f: (Cert) -> Cert) { c = f(c); got += label }

        val dateRx = Regex("\\b(\\d{1,2}(?:st|nd|rd|th)?\\s+(?:$MONTHS)\\.?,?\\s+\\d{4}|(?:$MONTHS)\\.?\\s+\\d{1,2}(?:st|nd|rd|th)?,?\\s+\\d{4}|\\d{1,2}[/-]\\d{1,2}[/-]\\d{4})", RegexOption.IGNORE_CASE)
        val date = dateRx.find(t)?.value
        val tk = if (date != null) t.replace(date, " ") else t
        KINDS.firstOrNull { Regex(it.first, RegexOption.IGNORE_CASE).containsMatchIn(tk) }?.let { k ->
            val i = CKinds.all.indexOfFirst { it.label == k.second }
            if (i >= 0) set("type") { it.copy(kind = i) }
        }
        val orgs = Regex("((?:[A-Z][\\w&.'-]*\\s+){0,4}(?:School|College|Institute|Academy|University|Club|Foundation|Society|Association|Vidyalaya|Company|Pvt Ltd)(?:\\s+of\\s+[A-Z]\\w+)?)").findAll(t).toList()
        val org = (orgs.firstOrNull { m -> Regex("\\b(?:by|at|from|of)\\s+$").containsMatchIn(t.substring(0, m.range.first)) } ?: orgs.firstOrNull())?.value?.trim()
        if (org != null) set("organisation") { it.copy(org = org) }
        if (date != null) set("date") { it.copy(date = date.replace(Regex("(\\d)(st|nd|rd|th)"), "$1")) }
        else if (Regex("\\btoday\\b", RegexOption.IGNORE_CASE).containsMatchIn(t)) set("date") { it.copy(date = today) }
        Regex("\\b(?:class|grade|std)\\s*(\\d{1,2}|[ivx]+)\\s*([a-d])?\\b", RegexOption.IGNORE_CASE).find(t)?.let { m ->
            set("class") { it.copy(cls = "Class " + m.groupValues[1].uppercase() + m.groupValues[2].uppercase()) }
        }
        Regex("\\b(\\d+)\\s*(day|week|month|year|hour)s?\\b", RegexOption.IGNORE_CASE).find(t)?.let { m ->
            val n = m.groupValues[1].toInt()
            set("duration") { it.copy(duration = "$n ${m.groupValues[2].lowercase()}" + if (n == 1) "" else "s") }
        }
        Regex("(\\d{2,3}(?:\\.\\d+)?)\\s*%").find(t)?.let { m -> set("achievement") { it.copy(achievement = m.groupValues[1] + "%") } }
            ?: Regex("\\brank\\s*(\\d+)", RegexOption.IGNORE_CASE).find(t)?.let { m -> set("achievement") { it.copy(achievement = "Rank " + m.groupValues[1]) } }
            ?: Regex("\\bas\\s+((?:[A-Z][\\w-]*\\s?){1,3})").find(t)?.let { m -> set("achievement") { it.copy(achievement = m.groupValues[1].trim()) } }
        val named = Regex("(?:name\\s*[:=-]\\s*|\\b(?:to|for)\\s+)((?:[A-Z][a-zA-Z.'-]+)(?:\\s+[A-Z][a-zA-Z.'-]+){0,3})").findAll(t)
            .map { it.groupValues[1].split(" ").takeWhile { w -> w !in STOP }.joinToString(" ") }.firstOrNull { it.isNotBlank() }
            ?: Regex("\\b(?:to|for)\\s+([a-z][a-z.'-]+(?:\\s+[a-z][a-z.'-]+){0,2})\\b").findAll(t).map { it.groupValues[1].split(" ").takeWhile { w -> w !in setOf("in", "at", "on", "by", "from", "with", "during", "of", "and", "organised", "organized") }.joinToString(" ") }
                .firstOrNull { n -> n.split(" ").none { w -> w in setOf("the", "a", "an", "winning", "being", "securing", "first", "second", "third", "science", "his", "her", "my", "class") } }
        if (named != null) set("name") { it.copy(name = title(named)) }
        val end = "(?=\\s+\\d|\\s+(?:at|on|by|from|organi[sz]ed|held|signed|class|grade|dated|in|for|with|of|during)\\b|[,.;]|$)"
        val kindLabel = CKinds.all[c.kind.coerceIn(0, CKinds.all.size - 1)].label
        if (kindLabel in setOf("Course Completion", "Training", "Internship")) {
            Regex("\\b(?:course|training|internship)\\s+(?:in|on|of)\\s+([\\w+#. -]{2,40}?)$end", RegexOption.IGNORE_CASE).find(t)?.let { m ->
                set("course") { it.copy(course = title(m.groupValues[1])) }
            }
        } else {
            Regex("\\b(?:in|at|for)\\s+(?:the\\s+)?([A-Za-z0-9'-]+(?:\\s[A-Za-z0-9'-]+){0,5}?)$end").findAll(t).map { it.groupValues[1].trim() }
                .firstOrNull { e -> e.isNotEmpty() && (org == null || !org.contains(e)) && (named == null || !e.startsWith(named, true)) && !e.startsWith("Class", true) && e.length > 2 && !Regex("^\\d").containsMatchIn(e) }?.let { e ->
                    set("event") { it.copy(event = title(e)) }
                }
        }
        val roles = ROLES.filter { Regex("\\b$it\\b", RegexOption.IGNORE_CASE).containsMatchIn(t) }
            .filter { r -> roles2(t, r) }.take(2)
        if (roles.isNotEmpty()) set("signatory roles") { x -> x.copy(s1Role = roles[0], s2Role = roles.getOrNull(1) ?: x.s2Role) }
        return Parsed(c, got)
    }
    // "Principal" inside "Vice Principal" should not count twice
    private fun roles2(t: String, r: String): Boolean =
        r != "Principal" || Regex("(?<!Vice )Principal", RegexOption.IGNORE_CASE).containsMatchIn(t)
}

object CWords {
    val TONES = listOf("@formal" to "Formal", "@short" to "Short", "@warm" to "Warm", "@inspire" to "Inspiring")

    /** Wording for a tone marker saved in Cert.body (it keeps following the fields, so edits stay in sync). */
    fun tone(c: Cert): String {
        val plain = c.copy(body = "")
        return when (c.body.trim()) {
            "@short" -> CText.body(plain.copy(org = "", location = "", duration = "", cls = ""))
            "@warm" -> "Awarded with great pride " + CText.body(plain)
            "@inspire" -> CText.body(plain) + " Your dedication and hard work are an inspiration to everyone."
            else -> CText.body(plain)
        }
    }

    fun tidy(c: Cert): Cert {
        fun clean(s: String) = s.trim().replace(Regex("\\s+"), " ")
        fun cap(s: String) = clean(s).split(" ").joinToString(" ") { w -> if (w.length > 1 && w == w.uppercase() && w.any { it.isLetter() } && w.length <= 4) w else w.replaceFirstChar { it.uppercase() } }
        return c.copy(name = CParse.title(clean(c.name)), org = cap(c.org), event = cap(c.event), course = cap(c.course), location = cap(c.location),
            achievement = cap(c.achievement), s1Name = CParse.title(clean(c.s1Name)), s2Name = CParse.title(clean(c.s2Name)), s1Role = cap(c.s1Role), s2Role = cap(c.s2Role))
    }
}
