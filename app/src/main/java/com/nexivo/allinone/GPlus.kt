package com.nexivo.allinone

import android.content.Context
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.StaticLayout
import android.text.TextPaint

/** Short "Rule:" lesson shown under each problem (Explain my mistake). */
object GExplain {
    private val TIPS = listOf(
        "Subject-verb agreement" to "Rule: a singular subject takes a singular verb (technology has, she goes). A plural subject takes a plural verb (students have).",
        "Tense:" to "Rule: when a sentence is about the past (yesterday, ago, last year) the verb must be in the past tense.",
        "Verb form:" to "Rule: have/has/had + past participle (have gone, has eaten). The simple past stands alone (I went).",
        "Everyday" to "Rule: everyday (one word) describes a noun: everyday life. Every day (two words) means each day.",
        "singular verb" to "Rule: everyone, somebody and nobody are singular. Everyone is happy.",
        "after he or she" to "Rule: he/she/it + verb with s or es. She goes. He plays.",
        "\"has\" with" to "Rule: he/she/it take has. I/you/we/they take have.",
        "\"have\" with" to "Rule: he/she/it take has. I/you/we/they take have.",
        "\"are\" or \"were\"" to "Rule: I am/was, he/she/it is/was, we/you/they are/were.",
        "\"is\" with" to "Rule: he/she/it take is. I am. We, you, they are.",
        "doesn't" to "Rule: he/she/it take doesn't. I/you/we/they take don't.",
        "\"don't\"" to "Rule: he/she/it take doesn't. I/you/we/they take don't.",
        "Repeated word" to "Rule: say each word once, unless it is truly meant (that that, had had).",
        "capital letter" to "Rule: every sentence starts with a capital letter.",
        "Capitalise" to "Rule: I, days, months, languages and places start with capitals.",
        "an\" before" to "Rule: a or an depends on the SOUND: an hour, a university.",
        "a\" before" to "Rule: a or an depends on the SOUND: an hour, a university.",
        "you're" to "Rule: you're = you are. your = belongs to you.",
        "it's" to "Rule: it's = it is. its = belongs to it.",
        "\"there\"" to "Rule: there = place or existence. their = belongs to them. they're = they are.",
        "\"their\"" to "Rule: there = place or existence. their = belongs to them. they're = they are.",
        "than" to "Rule: than compares (taller than). then = next in time.",
        "not \"of\"" to "Rule: say could have, should have, would have. Never could of.",
        "Double negative" to "Rule: one negative per idea. I don't have any money, not don't have no.",
        "Comma splice" to "Rule: a comma alone cannot join two full sentences. Use ; or a full stop, or and/but.",
        "After \"if\"" to "Rule: if + present, will + base verb. If it rains, I will stay.",
        "fragment" to "Rule: a sentence needs a subject, a main verb and a complete thought.",
        "question mark" to "Rule: a direct question ends with a question mark.",
        "-ing form" to "Rule: am/is/are + verb-ing shows an action happening now.",
        "modal verb" to "Rule: can, will, should + the base verb. He can go, not can goes.",
        "Say \"" to "Rule: some words need fixed prepositions: depend on, interested in, good at, proud of.",
        "Indian-English" to "Rule: drop the extra word. Say discuss (not discuss about), return (not return back).",
        "continuous form" to "Rule: verbs of state (know, want, like) are not used with -ing. I know, not I am knowing.",
        "base form" to "Rule: after did, didn't, can't use the base verb. I didn't go, not didn't went.",
        "fewer" to "Rule: fewer for things you can count, less for amounts. Fewer books, less water.",
        "\"much\"" to "Rule: much for amounts you cannot count, many for things you can.",
        "\"many\"" to "Rule: much for amounts you cannot count, many for things you can.",
        "Passive voice" to "Rule: active is clearer: The team wrote the report. Use passive only if the doer is unknown.",
        "Informal" to "Rule: academic writing avoids slang and short forms.",
        "Weak wording" to "Rule: replace very + plain word with one precise word (very big = enormous).",
        "Redundant" to "Rule: delete words that repeat the same meaning.",
        "Wordy" to "Rule: say it in fewer words. In order to = to.",
        "Long sentence" to "Rule: aim for under 25 words. One main idea per sentence.",
        "Filler" to "Rule: words like really and basically add little. Cut them.",
        "space" to "Rule: no space before , . ! ? ; : and one space after them.",
        "full stop" to "Rule: end every sentence with a full stop, question mark or exclamation mark.",
        "introductory" to "Rule: put a comma after an opening word like However, or Firstly,.",
        "spelling" to "Tip: check the word in a dictionary. English spelling has many exceptions."
    )
    fun rule(msg: String): String? = TIPS.firstOrNull { msg.contains(it.first, ignoreCase = true) }?.second
}

/** Extra readability numbers: grade level, word length, difficult words. */
object GStats {
    private fun syl(w: String): Int {
        val s = w.lowercase().replace(Regex("(?:[^laeiouy]es|ed|[^laeiouy]e)$"), "").replace(Regex("^y"), "")
        return maxOf(1, Regex("[aeiouy]{1,2}").findAll(s).count())
    }
    fun line(t: String): String {
        val ws = Regex("[A-Za-z']+").findAll(t).map { it.value }.toList()
        if (ws.isEmpty()) return ""
        val sy = ws.sumOf { syl(it) }
        val grade = (0.39 * ws.size / GText.sentences(t) + 11.8 * sy / ws.size - 15.59).coerceIn(0.0, 18.0)
        val avg = ws.sumOf { it.length }.toDouble() / ws.size
        return "Grade level %.1f · average word %.1f letters · %d difficult words".format(grade, avg, ws.count { syl(it) >= 3 })
    }
}

object GExport {
    /** Writes the text to a multi-page A4 PDF. */
    fun pdf(c: Context, uri: Uri, text: String) {
        val doc = PdfDocument()
        val w = 595; val h = 842; val m = 48
        val paint = TextPaint().apply { textSize = 12f; isAntiAlias = true }
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, w - 2 * m).setLineSpacing(3f, 1f).build()
        var line = 0; var page = 1
        while (line < layout.lineCount) {
            val p = doc.startPage(PdfDocument.PageInfo.Builder(w, h, page).create())
            val top = layout.getLineTop(line)
            var end = line
            while (end < layout.lineCount && layout.getLineBottom(end) - top <= h - 2 * m) end++
            if (end == line) end = line + 1
            p.canvas.translate(m.toFloat(), m.toFloat() - top)
            p.canvas.clipRect(0f, top.toFloat(), (w - 2 * m).toFloat(), layout.getLineBottom(end - 1).toFloat())
            layout.draw(p.canvas)
            doc.finishPage(p); line = end; page++
        }
        c.contentResolver.openOutputStream(uri, "wt")!!.use { doc.writeTo(it) }
        doc.close()
    }
}
