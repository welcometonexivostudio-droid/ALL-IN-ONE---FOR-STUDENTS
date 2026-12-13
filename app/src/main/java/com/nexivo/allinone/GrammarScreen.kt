package com.nexivo.allinone

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun kindColor(k: Int): Color = when (k) {
    0 -> Color(0xFFE53935)
    1 -> Color(0xFF1E88E5)
    2 -> Color(0xFFFB8C00)
    else -> Color(0xFF8E24AA)
}

/** Underlines every issue inside the text box itself. Same length as the input, so cursor positions stay correct. */
private class Highlight(val issues: List<GIssue>) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val t = text.text
        val a = buildAnnotatedString {
            var p = 0
            for (i in issues.sortedBy { it.start }) {
                val s = i.start.coerceIn(0, t.length)
                if (s < p || s >= t.length) continue
                val e = maxOf(s + 1, i.start + i.len).coerceAtMost(t.length)
                append(t.substring(p, s))
                val c = kindColor(i.kind)
                withStyle(SpanStyle(color = c, textDecoration = TextDecoration.Underline, background = c.copy(alpha = 0.15f))) {
                    append(t.substring(s, e))
                }
                p = e
            }
            append(t.substring(p))
        }
        return TransformedText(a, OffsetMapping.Identity)
    }
}

private class GState(val ctx: Context, val scope: CoroutineScope) {
    var text by mutableStateOf("")
    var issues by mutableStateOf<List<GIssue>>(emptyList())
    var done by mutableStateOf(false)
    var busy by mutableStateOf(false)
    var note by mutableStateOf("")
    var lang by mutableStateOf("en-US")
    var picky by mutableStateOf(false)
    var filter by mutableIntStateOf(-1)
    var prev by mutableStateOf<String?>(null)

    /** Typing invalidates the positions of old results, so they are cleared. */
    fun edit(t: String) {
        text = t
        if (issues.isNotEmpty() || done) { issues = emptyList(); done = false }
    }

    fun applyFix(i: GIssue, fix: String) {
        val a = i.start.coerceIn(0, text.length)
        val b = (i.start + i.len).coerceIn(a, text.length)
        val delta = fix.length - (b - a)
        prev = text
        text = text.replaceRange(a, b, fix)
        issues = issues.filter { it.id != i.id && (it.start + it.len <= i.start || it.start >= i.start + i.len) }
            .map { if (it.start >= i.start + i.len) it.copy(start = it.start + delta) else it }
    }

    fun ignore(i: GIssue) { issues = issues.filter { it.id != i.id } }

    fun fixCount(): Int = issues.count { it.kind != 3 && it.fixes.isNotEmpty() }

    fun fixAll() {
        var t = text
        var last = Int.MAX_VALUE
        var n = 0
        for (i in issues.filter { it.kind != 3 && it.fixes.isNotEmpty() }.sortedByDescending { it.start }) {
            val a = i.start.coerceIn(0, t.length)
            val b = (i.start + i.len).coerceIn(a, t.length)
            if (b <= last) { t = t.replaceRange(a, b, i.fixes[0]); last = a; n++ }
        }
        if (n > 0) {
            prev = text; text = t; issues = emptyList(); done = false
            note = "Applied $n fixes. Tap Check again to re-scan."
        } else {
            note = "Nothing to fix automatically."
        }
    }

    fun undoFix() {
        val p = prev ?: return
        text = p; prev = null; issues = emptyList(); done = false; note = ""
    }

    fun clear() { text = ""; issues = emptyList(); done = false; note = ""; prev = null; filter = -1 }

    fun check() {
        if (busy) return
        val t = text
        if (t.isBlank()) { note = "Type or paste some text first."; return }
        busy = true; note = ""; filter = -1
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { GrammarEngine.check(t, lang, picky) } }
            busy = false
            if (text != t) { note = "The text changed while checking. Tap Check again."; return@launch }
            r.onSuccess {
                issues = it; done = true
                note = if (it.isEmpty()) "No problems found." else ""
            }
            r.onFailure { e ->
                if (e is java.io.IOException) {
                    issues = GrammarEngine.offline(t); done = true
                    note = "No internet. Showing basic offline checks only."
                } else {
                    note = e.message ?: "Couldn't check the text."
                }
            }
        }
    }

    fun paste() {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = cm.primaryClip
        val s = if (clip != null && clip.itemCount > 0) clip.getItemAt(0).coerceToText(ctx).toString() else ""
        if (s.isBlank()) { note = "The clipboard is empty."; return }
        edit(if (text.isBlank()) s else text + "\n" + s)
    }

    fun copyAll() {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Text", text))
        Toast.makeText(ctx, "Copied", Toast.LENGTH_SHORT).show()
    }

    fun share() {
        val i = Intent(Intent.ACTION_SEND)
        i.type = "text/plain"
        i.putExtra(Intent.EXTRA_TEXT, text)
        val c = Intent.createChooser(i, "Share text")
        c.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(c)
    }

    fun openSite() {
        val i = Intent(Intent.ACTION_VIEW, Uri.parse("https://languagetool.org"))
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(i) }
    }
}

@Composable
private fun IssueCard(s: GState, i: GIssue) {
    val a = i.start.coerceIn(0, s.text.length)
    val b = (i.start + i.len).coerceIn(a, s.text.length)
    val bad = s.text.substring(a, b)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(GrammarEngine.kindNames[i.kind], color = kindColor(i.kind), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
                if (bad.isNotBlank()) Text("\u201C" + bad.take(40) + "\u201D", fontWeight = FontWeight.Medium)
            }
            if (i.msg.isNotBlank()) Text(i.msg, style = MaterialTheme.typography.bodySmall)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                i.fixes.take(4).forEach { f -> Pill(if (f.isBlank()) "Remove" else f.take(30), true) { s.applyFix(i, f) } }
                Pill("Ignore", false) { s.ignore(i) }
            }
        }
    }
}

@Composable
fun GrammarScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s = remember { GState(ctx, scope) }
    val st = remember(s.text) { GrammarEngine.stats(s.text) }

    ToolScaffold("Grammar Checker", onBack) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Pill("US English", s.lang == "en-US") { s.lang = "en-US" }
                Pill("UK English", s.lang == "en-GB") { s.lang = "en-GB" }
                Pill("Auto-detect", s.lang == "auto") { s.lang = "auto" }
                Pill("Picky", s.picky) { s.picky = !s.picky }
            }
            OutlinedTextField(
                value = s.text,
                onValueChange = { s.edit(it) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 200.dp),
                label = { Text("Type or paste your text") },
                visualTransformation = Highlight(s.issues)
            )
            ActionButton("Check text", R.drawable.ic_check, Modifier.fillMaxWidth(), enabled = !s.busy && s.text.isNotBlank()) {
                s.check()
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Pill("Paste", false) { s.paste() }
                Pill("Copy", false, s.text.isNotBlank()) { s.copyAll() }
                Pill("Share", false, s.text.isNotBlank()) { s.share() }
                Pill("Clear", false, s.text.isNotBlank()) { s.clear() }
                if (s.prev != null) Pill("Undo last fix", false) { s.undoFix() }
            }
            if (s.busy) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(Modifier.size(24.dp))
                    Text("Checking...")
                }
            }
            if (s.note.isNotBlank()) Text(s.note, style = MaterialTheme.typography.bodyMedium)

            if (s.done && s.issues.isNotEmpty()) {
                val counts = IntArray(4)
                s.issues.forEach { counts[it.kind]++ }
                val score = (100 - s.issues.size * 100 / maxOf(st.words, 8)).coerceIn(0, 100)
                Text(
                    "Score " + score + "/100 · " + s.issues.size + " issue" + (if (s.issues.size == 1) "" else "s"),
                    style = MaterialTheme.typography.titleMedium
                )
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill("All (" + s.issues.size + ")", s.filter == -1) { s.filter = -1 }
                    for (k in 0..3) {
                        if (counts[k] > 0) Pill(GrammarEngine.kindNames[k] + " (" + counts[k] + ")", s.filter == k) { s.filter = k }
                    }
                    if (s.fixCount() > 0) Pill("Fix all (" + s.fixCount() + ")", false) { s.fixAll() }
                }
                for (i in s.issues.filter { s.filter < 0 || it.kind == s.filter }.sortedBy { it.start }) {
                    key(i.id) { IssueCard(s, i) }
                }
            }

            if (st.words > 0) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Text statistics", style = MaterialTheme.typography.titleSmall)
                        Text(
                            st.words.toString() + " words · " + st.sentences + " sentences · " + st.minutes + " min read",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            "Readability " + st.ease + "/100 (" + GrammarEngine.easeLabel(st.ease) + ", English only)",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
            Text(
                "Checks are made online with LanguageTool, so your text is sent to languagetool.org. Offline, only basic rules run.",
                style = MaterialTheme.typography.bodySmall
            )
            TextButton(onClick = { s.openSite() }) { Text("Powered by LanguageTool") }
            Spacer(Modifier.height(12.dp))
        }
    }
}
