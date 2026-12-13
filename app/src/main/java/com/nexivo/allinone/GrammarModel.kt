package com.nexivo.allinone

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** kind: 0 spelling, 1 grammar, 2 punctuation, 3 style */
data class GIssue(val id: Int, val start: Int, val len: Int, val kind: Int, val msg: String, val fixes: List<String>)

data class GStats(val words: Int, val sentences: Int, val minutes: Int, val ease: Int)

class GrammarLimit(msg: String) : Exception(msg)

object GrammarEngine {
    val kindNames = listOf("Spelling", "Grammar", "Punctuation", "Style")
    private const val CHUNK = 6000

    private fun kindOf(type: String, cat: String): Int = when {
        type == "misspelling" || cat == "TYPOS" -> 0
        cat == "PUNCTUATION" || cat == "TYPOGRAPHY" || type == "typographical" || type == "whitespace" -> 2
        cat == "STYLE" || cat == "REDUNDANCY" || cat == "PLAIN_ENGLISH" || cat.startsWith("REPETITION") || type == "style" -> 3
        else -> 1
    }

    // ---------- online check (LanguageTool public API, no key needed) ----------

    private fun post(text: String, lang: String, picky: Boolean): JSONObject {
        val c = URL("https://api.languagetool.org/v2/check").openConnection() as HttpURLConnection
        try {
            val body = "text=" + URLEncoder.encode(text, "UTF-8") + "&language=" + lang + (if (picky) "&level=picky" else "")
            val bytes = body.toByteArray()
            c.requestMethod = "POST"
            c.doOutput = true
            c.connectTimeout = 15000
            c.readTimeout = 40000
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            c.setRequestProperty("Accept", "application/json")
            c.setFixedLengthStreamingMode(bytes.size)
            c.outputStream.use { it.write(bytes) }
            val code = c.responseCode
            val resp = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            if (code == 429) throw GrammarLimit("Too many checks in a minute. Wait a little and try again.")
            if (code !in 200..299) throw GrammarLimit("The checker returned error " + code + ". Try again later.")
            return JSONObject(resp)
        } finally {
            c.disconnect()
        }
    }

    /** Sends the text in chunks (the free API allows about 20 KB per request). */
    fun check(text: String, lang: String, picky: Boolean): List<GIssue> {
        val out = ArrayList<GIssue>()
        var from = 0
        while (from < text.length) {
            var to = minOf(text.length, from + CHUNK)
            if (to < text.length) {
                val nl = text.lastIndexOf('\n', to - 1)
                if (nl > from) to = nl + 1
            }
            val part = text.substring(from, to)
            if (part.isNotBlank()) {
                val arr = post(part, lang, picky).optJSONArray("matches")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val m = arr.getJSONObject(i)
                        val rule = m.optJSONObject("rule")
                        val cat = rule?.optJSONObject("category")?.optString("id") ?: ""
                        val reps = m.optJSONArray("replacements")
                        val fixes = ArrayList<String>()
                        if (reps != null) {
                            for (k in 0 until minOf(reps.length(), 5)) fixes.add(reps.getJSONObject(k).optString("value"))
                        }
                        val kind = kindOf(rule?.optString("issueType") ?: "", cat)
                        out.add(GIssue(out.size, from + m.optInt("offset"), m.optInt("length"), kind, m.optString("message"), fixes))
                    }
                }
            }
            from = to
        }
        return out
    }

    // ---------- offline fallback: simple rules, no internet needed ----------

    private val typos: Map<String, String> = (
        "teh=the,recieve=receive,definately=definitely,seperate=separate,occured=occurred,untill=until," +
        "wich=which,becuase=because,adress=address,beleive=believe,freind=friend,wierd=weird,alot=a lot," +
        "thier=their,goverment=government,enviroment=environment,tommorow=tomorrow,tomorow=tomorrow," +
        "begining=beginning,accomodate=accommodate,acheive=achieve,arguement=argument,calender=calendar," +
        "collegue=colleague,comming=coming,diffrent=different,embarass=embarrass,existance=existence," +
        "foriegn=foreign,grammer=grammar,happend=happened,immediatly=immediately,independant=independent," +
        "knowlege=knowledge,libary=library,neccessary=necessary,noticable=noticeable,occassion=occasion," +
        "persistant=persistent,prefered=preferred,publically=publicly,realy=really,recomend=recommend," +
        "refered=referred,relevent=relevant,sucessful=successful,suprise=surprise,truely=truly," +
        "unfortunatly=unfortunately,wether=whether,writting=writing,dont=don't,cant=can't,wont=won't," +
        "doesnt=doesn't,didnt=didn't,isnt=isn't,wasnt=wasn't,couldnt=couldn't,shouldnt=shouldn't," +
        "wouldnt=wouldn't,havent=haven't,hasnt=hasn't,arent=aren't,im=I'm,ive=I've,youre=you're," +
        "theyre=they're,thats=that's,eventhough=even though,infact=in fact,incase=in case"
        ).split(",").associate { val p = it.split("="); p[0] to p[1] }

    fun offline(t: String): List<GIssue> {
        val raw = ArrayList<GIssue>()
        fun add(start: Int, len: Int, kind: Int, msg: String, fix: String?) {
            raw.add(GIssue(raw.size, start, len, kind, msg, if (fix == null) emptyList() else listOf(fix)))
        }
        Regex("\\b(\\w+)\\s+\\1\\b", RegexOption.IGNORE_CASE).findAll(t).forEach { m ->
            add(m.range.first, m.value.length, 1, "Repeated word.", m.groupValues[1])
        }
        Regex(" {2,}").findAll(t).forEach { m -> add(m.range.first, m.value.length, 2, "Extra spaces.", " ") }
        Regex(" +([,.;:!?])").findAll(t).forEach { m ->
            add(m.range.first, m.value.length, 2, "Remove the space before the punctuation.", m.groupValues[1])
        }
        Regex("([,;:!?])(?=[A-Za-z])").findAll(t).forEach { m ->
            add(m.range.first, 1, 2, "Add a space after the punctuation.", m.value + " ")
        }
        Regex("(?<=[a-z])\\.(?=[A-Z][a-z])").findAll(t).forEach { m ->
            add(m.range.first, 1, 2, "Add a space after the full stop.", ". ")
        }
        Regex("(?<![\\w.(])i(?![\\w.)])").findAll(t).forEach { m ->
            add(m.range.first, 1, 1, "Write the pronoun \"I\" with a capital letter.", "I")
        }
        val abbr = listOf("e.g.", "i.e.", "etc.", "vs.", "dr.", "mr.", "mrs.", "ms.", "no.", "approx.", "fig.")
        Regex("(?:^|[.!?]\\s+|\\n\\s*)([a-z])").findAll(t).forEach { m ->
            val g = m.groups[1] ?: return@forEach
            val before = t.substring(0, g.range.first).trimEnd().lowercase()
            if (abbr.none { before.endsWith(it) }) {
                add(g.range.first, 1, 1, "Start the sentence with a capital letter.", g.value.uppercase())
            }
        }
        Regex("\\b[A-Za-z']+\\b").findAll(t).forEach { m ->
            val fix = typos[m.value.lowercase()]
            if (fix != null) {
                val shown = if (m.value[0].isUpperCase()) fix.replaceFirstChar { it.uppercase() } else fix
                add(m.range.first, m.value.length, 0, "Possible spelling mistake.", shown)
            }
        }
        val quirkA = listOf("uni", "use", "usu", "uti", "eu", "one", "once", "ubi")
        val quirkAn = listOf("hour", "honest", "honor", "honour", "heir")
        Regex("\\b([Aa]n?)\\s+([A-Za-z][A-Za-z'-]*)").findAll(t).forEach { m ->
            val art = m.groupValues[1]
            val w = m.groupValues[2]
            val lw = w.lowercase()
            if (w.length > 1 && w == w.uppercase()) return@forEach
            val vowel = lw[0] in "aeiou"
            val needAn = if (vowel) quirkA.none { lw.startsWith(it) } else quirkAn.any { lw.startsWith(it) }
            val isAn = art.length == 2
            val at = m.groups[1]!!.range.first
            val cap = art[0].isUpperCase()
            if (needAn && !isAn) add(at, 1, 1, "Use \"an\" before a vowel sound.", if (cap) "An" else "an")
            if (!needAn && isAn) add(at, 2, 1, "Use \"a\" before a consonant sound.", if (cap) "A" else "a")
        }
        val sv = HashMap<String, String>()
        for (s in listOf("he", "she", "it")) {
            sv["$s are"] = "is"; sv["$s have"] = "has"; sv["$s don't"] = "doesn't"; sv["$s am"] = "is"
        }
        for (s in listOf("they", "we", "you")) {
            sv["$s is"] = "are"; sv["$s has"] = "have"; sv["$s doesn't"] = "don't"; sv["$s am"] = "are"; sv["$s was"] = "were"
        }
        sv["i is"] = "am"; sv["i are"] = "am"; sv["i has"] = "have"; sv["i doesn't"] = "don't"
        Regex("\\b(he|she|it|they|we|you|i)\\s+(are|is|am|was|have|has|don't|doesn't)\\b", RegexOption.IGNORE_CASE).findAll(t).forEach { m ->
            val fix = sv[m.groupValues[1].lowercase() + " " + m.groupValues[2].lowercase()]
            val g = m.groups[2]
            if (fix != null && g != null) add(g.range.first, g.value.length, 1, "Check subject-verb agreement.", fix)
        }
        val tt = t.trimEnd()
        if (tt.length > 25 && tt.last().isLetterOrDigit() && !tt.contains('\n')) {
            add(tt.length - 1, 1, 2, "Add punctuation at the end of the sentence.", tt.last() + ".")
        }
        val sorted = raw.sortedWith(compareBy({ it.start }, { -it.len }))
        val out = ArrayList<GIssue>()
        var end = -1
        for (i in sorted) {
            if (i.start >= end) {
                out.add(i.copy(id = out.size))
                end = i.start + maxOf(i.len, 1)
            }
        }
        return out
    }

    // ---------- reading statistics ----------

    fun stats(t: String): GStats {
        val ws = t.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (ws.isEmpty()) return GStats(0, 0, 0, 0)
        val sent = maxOf(1, Regex("[.!?]+(\\s|$)").findAll(t).count())
        var syl = 0
        for (w in ws) {
            val c = w.lowercase().filter { it.isLetter() }
            if (c.isEmpty()) continue
            var n = Regex("[aeiouy]+").findAll(c).count()
            if (c.endsWith("e") && n > 1) n--
            syl += maxOf(1, n)
        }
        val ease = (206.835 - 1.015 * ws.size / sent - 84.6 * syl / ws.size).toInt().coerceIn(0, 100)
        return GStats(ws.size, sent, (ws.size + 199) / 200, ease)
    }

    fun easeLabel(e: Int): String = when {
        e >= 90 -> "Very easy"
        e >= 80 -> "Easy"
        e >= 70 -> "Fairly easy"
        e >= 60 -> "Standard"
        e >= 50 -> "Fairly difficult"
        e >= 30 -> "Difficult"
        else -> "Very difficult"
    }
}
