package com.nexivo.allinone

import android.content.Context
import android.view.textservice.SentenceSuggestionsInfo
import android.view.textservice.SpellCheckerSession
import android.view.textservice.SuggestionsInfo
import android.view.textservice.TextInfo
import android.view.textservice.TextServicesManager
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.coroutines.resume

object GOnline {
    private fun chunks(t: String, max: Int): List<String> {
        val out = ArrayList<String>()
        var i = 0
        while (i < t.length) {
            var e = minOf(t.length, i + max)
            if (e < t.length) {
                val cut = t.lastIndexOf('\n', e).takeIf { it > i } ?: t.lastIndexOf(' ', e).takeIf { it > i }
                if (cut != null) e = cut + 1
            }
            out.add(t.substring(i, e)); i = e
        }
        return out
    }

    /** LanguageTool public API. Sends the text over the internet. */
    fun lt(text: String, lang: String): List<GIssue> {
        val out = ArrayList<GIssue>()
        var base = 0
        for (chunk in chunks(text, 8000)) {
            val body = "text=" + URLEncoder.encode(chunk, "UTF-8") + "&language=" + lang
            val con = URL("https://api.languagetool.org/v2/check").openConnection() as HttpURLConnection
            try {
                con.requestMethod = "POST"; con.doOutput = true; con.connectTimeout = 10000; con.readTimeout = 25000
                con.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                con.outputStream.use { it.write(body.toByteArray()) }
                val code = con.responseCode
                if (code == 429) throw Exception("Too many online checks. Wait a minute and try again.")
                if (code != 200) throw Exception("The online checker is unavailable ($code).")
                val ms = JSONObject(con.inputStream.bufferedReader().use { it.readText() }).getJSONArray("matches")
                for (i in 0 until ms.length()) {
                    val m = ms.getJSONObject(i)
                    val s = base + m.getInt("offset")
                    val e = s + m.getInt("length")
                    if (e <= s || e > text.length) continue
                    val kind = when (m.getJSONObject("rule").getJSONObject("category").optString("id")) {
                        "TYPOS" -> GKind.SPELLING
                        "PUNCTUATION", "TYPOGRAPHY" -> GKind.PUNCT
                        "STYLE", "REDUNDANCY", "PLAIN_ENGLISH", "COLLOQUIALISMS", "REPETITIONS_STYLE" -> GKind.STYLE
                        else -> GKind.GRAMMAR
                    }
                    val reps = m.getJSONArray("replacements")
                    val fixes = (0 until minOf(5, reps.length())).map { reps.getJSONObject(it).getString("value") }
                    out.add(GIssue(s, e, kind, m.optString("message"), fixes, true))
                }
            } finally { con.disconnect() }
            base += chunk.length
        }
        return out
    }
}

object GSys {
    /** Spelling from the phone's own spell checker (the one your keyboard uses). Empty if none is enabled. */
    suspend fun check(context: Context, text: String): List<GIssue> {
        val tsm = context.getSystemService(Context.TEXT_SERVICES_MANAGER_SERVICE) as? TextServicesManager ?: return emptyList()
        val starts = ArrayList<Int>()
        val infos = ArrayList<TextInfo>()
        var pos = 0
        for (p in text.split('\n')) {
            if (p.isNotBlank() && infos.size < 150) { starts.add(pos); infos.add(TextInfo(p)) }
            pos += p.length + 1
        }
        if (infos.isEmpty()) return emptyList()
        return withTimeoutOrNull(5000) {
            suspendCancellableCoroutine<List<GIssue>> { cont ->
                val ref = arrayOfNulls<SpellCheckerSession>(1)
                val listener = object : SpellCheckerSession.SpellCheckerSessionListener {
                    override fun onGetSuggestions(r: Array<out SuggestionsInfo>?) {}
                    override fun onGetSentenceSuggestions(r: Array<out SentenceSuggestionsInfo>?) {
                        val out = ArrayList<GIssue>()
                        r?.forEachIndexed { pi, ssi ->
                            if (ssi == null || pi >= starts.size) return@forEachIndexed
                            for (k in 0 until ssi.suggestionsCount) {
                                val si = ssi.getSuggestionsInfoAt(k)
                                if (si.suggestionsAttributes and SuggestionsInfo.RESULT_ATTR_LOOKS_LIKE_TYPO == 0) continue
                                val s = starts[pi] + ssi.getOffsetAt(k)
                                val e = s + ssi.getLengthAt(k)
                                if (s < 0 || e > text.length || e - s < 2) continue
                                val w = text.substring(s, e)
                                if (w[0].isUpperCase() || w.any { it.isDigit() }) continue
                                val fx = (0 until minOf(5, si.suggestionsCount)).map { si.getSuggestionAt(it) }.filter { it.isNotBlank() }
                                out.add(GIssue(s, e, GKind.SPELLING, "Possible spelling mistake", fx))
                            }
                        }
                        ref[0]?.close()
                        if (cont.isActive) cont.resume(out)
                    }
                }
                val s = tsm.newSpellCheckerSession(null, Locale.US, listener, true)
                if (s == null) { cont.resume(emptyList()); return@suspendCancellableCoroutine }
                ref[0] = s
                cont.invokeOnCancellation { s.close() }
                s.getSentenceSuggestions(infos.toTypedArray(), 5)
            }
        } ?: emptyList()
    }
}
