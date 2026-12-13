package com.nexivo.allinone

import kotlin.math.max

enum class GKind(val label: String, val color: Int) {
    SPELLING("Spelling", 0xFFE53935.toInt()), GRAMMAR("Grammar", 0xFF1E88E5.toInt()),
    PUNCT("Punctuation", 0xFFFB8C00.toInt()), STYLE("Style", 0xFF8E24AA.toInt())
}

class GIssue(val start: Int, val end: Int, val kind: GKind, val msg: String, val fixes: List<String>, val online: Boolean = false) {
    fun shifted(by: Int) = GIssue(start + by, end + by, kind, msg, fixes, online)
}

object GText {
    fun words(t: String) = Regex("[\\p{L}\\p{N}'’]+").findAll(t).count()
    fun sentences(t: String) = max(1, Regex("[.!?]+(\\s|$)").findAll(t).count())
    fun key(t: String, i: GIssue) = i.kind.name + ":" + t.substring(i.start, i.end).lowercase()

    fun matchCase(src: String, rep: String) = when {
        src.length > 1 && src == src.uppercase() && src.any { it.isLetter() } -> rep.uppercase()
        src.firstOrNull()?.isUpperCase() == true -> rep.replaceFirstChar { it.uppercase() }
        else -> rep
    }

    private fun syllables(w: String): Int {
        val s = w.lowercase().replace(Regex("(?:[^laeiouy]es|ed|[^laeiouy]e)$"), "").replace(Regex("^y"), "")
        return max(1, Regex("[aeiouy]{1,2}").findAll(s).count())
    }

    fun ease(t: String): Int {
        val w = max(1, words(t))
        val sy = Regex("[A-Za-z]+").findAll(t).sumOf { syllables(it.value) }
        return (206.835 - 1.015 * w / sentences(t) - 84.6 * sy / w).coerceIn(0.0, 100.0).toInt()
    }

    fun easeLabel(e: Int) = when { e >= 70 -> "Easy"; e >= 50 -> "Standard"; e >= 30 -> "Fairly difficult"; else -> "Difficult" }

    fun score(list: List<GIssue>, words: Int): Int {
        if (words == 0) return 100
        val pen = list.sumOf { when (it.kind) { GKind.SPELLING, GKind.GRAMMAR -> 1.0; GKind.PUNCT -> 0.6; GKind.STYLE -> 0.25 } }
        return (100 - pen * 100.0 / max(words, 30) * 3).coerceIn(0.0, 100.0).toInt()
    }

    fun apply(text: String, i: GIssue, rep: String, all: List<GIssue>): Pair<String, List<GIssue>> {
        val nt = text.substring(0, i.start) + rep + text.substring(i.end)
        val d = rep.length - (i.end - i.start)
        val rest = all.filter { it !== i && (it.end <= i.start || it.start >= i.end) }
            .map { if (it.start >= i.end) it.shifted(d) else it }
        return nt to rest
    }

    fun fixAll(text: String, list: List<GIssue>): Pair<String, Int> {
        var t = text
        var n = 0
        var floor = Int.MAX_VALUE
        for (i in list.filter { it.fixes.isNotEmpty() && it.kind != GKind.STYLE }.sortedByDescending { it.start }) {
            if (i.end > floor) continue
            t = t.substring(0, i.start) + i.fixes[0] + t.substring(i.end)
            floor = i.start; n++
        }
        return t to n
    }
}

object GTypos {
    val map: Map<String, String> = (
        "recieve=receive;definately=definitely;definatly=definitely;seperate=separate;occured=occurred;occurence=occurrence;" +
        "untill=until;wich=which;becuase=because;becasue=because;beleive=believe;freind=friend;goverment=government;" +
        "enviroment=environment;accomodate=accommodate;tommorow=tomorrow;tomorow=tomorrow;adress=address;neccessary=necessary;" +
        "necesary=necessary;acheive=achieve;wierd=weird;thier=their;teh=the;recomend=recommend;embarass=embarrass;truely=truly;" +
        "writting=writing;begining=beginning;sucess=success;succesful=successful;arguement=argument;calender=calendar;" +
        "collegue=colleague;commited=committed;concious=conscious;existance=existence;foriegn=foreign;gaurd=guard;happend=happened;" +
        "immediatly=immediately;independant=independent;knowlege=knowledge;liason=liaison;millenium=millennium;noticable=noticeable;" +
        "occassion=occasion;oppurtunity=opportunity;persistant=persistent;posession=possession;priviledge=privilege;publically=publicly;" +
        "questionaire=questionnaire;refered=referred;relevent=relevant;resistence=resistance;responsability=responsibility;" +
        "rythm=rhythm;shedule=schedule;sincerly=sincerely;speach=speech;strenght=strength;suprise=surprise;tendancy=tendency;" +
        "tounge=tongue;unfortunatly=unfortunately;vaccum=vacuum;wellcome=welcome;writen=written;excersize=exercise;grammer=grammar;" +
        "gramar=grammar;lenght=length;heigth=height;wensday=Wednesday;febuary=February;sieze=seize;experiance=experience;" +
        "intresting=interesting;interresting=interesting;diffrent=different;diffrence=difference;importent=important;" +
        "beautifull=beautiful;realy=really;probly=probably;usualy=usually;finaly=finally;basicly=basically;actualy=actually;" +
        "compleatly=completely;prefered=preferred;transfered=transferred;studing=studying;sentance=sentence;alot=a lot;" +
        "dont=don't;cant=can't;doesnt=doesn't;didnt=didn't;isnt=isn't;wasnt=wasn't;couldnt=couldn't;shouldnt=shouldn't;" +
        "wouldnt=wouldn't;havent=haven't;hasnt=hasn't;arent=aren't;werent=weren't;thats=that's;whats=what's;theres=there's;" +
        "youre=you're;theyre=they're;im=I'm;ive=I've;thankyou=thank you;infact=in fact;incase=in case;irregardless=regardless;noone=no one"
        ).split(';').associate { it.substringBefore('=') to it.substringAfter('=') }
}
