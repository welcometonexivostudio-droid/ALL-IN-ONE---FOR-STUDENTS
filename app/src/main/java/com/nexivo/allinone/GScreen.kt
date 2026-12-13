package com.nexivo.allinone

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class GHighlight(val issues: List<GIssue>) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val b = AnnotatedString.Builder(text)
        for (i in issues) if (i.start >= 0 && i.end <= text.length && i.end > i.start && i.end - i.start <= 80)
            b.addStyle(SpanStyle(background = Color(i.kind.color).copy(alpha = 0.2f), textDecoration = TextDecoration.Underline), i.start, i.end)
        return TransformedText(b.toAnnotatedString(), OffsetMapping.Identity)
    }
}

private fun snippet(t: String, i: GIssue) = buildAnnotatedString {
    val a = maxOf(0, i.start - 28)
    val b = minOf(t.length, i.end + 28)
    if (a > 0) append("…")
    append(t.substring(a, i.start))
    withStyle(SpanStyle(color = Color(i.kind.color), fontWeight = FontWeight.Bold, textDecoration = TextDecoration.Underline)) {
        append(t.substring(i.start, minOf(i.end, i.start + 80)))
    }
    if (i.end - i.start <= 80) append(t.substring(i.end, b))
    if (b < t.length) append("…")
}

@Composable
fun GrammarScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("allinone", Context.MODE_PRIVATE) }
    var text by remember { mutableStateOf(prefs.getString("gc_draft", "") ?: "") }
    var issues by remember { mutableStateOf<List<GIssue>>(emptyList()) }
    var undo by remember { mutableStateOf<List<String>>(emptyList()) }
    var ignored by remember { mutableStateOf<Set<String>>(prefs.getStringSet("gc_ignored", emptySet()) ?: emptySet()) }
    var dict by remember { mutableStateOf<Set<String>>(prefs.getStringSet("gc_dict", emptySet()) ?: emptySet()) }
    var filter by remember { mutableStateOf<GKind?>(null) }
    var lang by remember { mutableStateOf("en-US") }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var askOnline by remember { mutableStateOf(false) }
    var shown by remember { mutableIntStateOf(25) }
    var skipNext by remember { mutableStateOf(false) }
    val hint = MaterialTheme.colorScheme.onSurfaceVariant
    val valid = issues.filter { it.start >= 0 && it.end <= text.length && it.end > it.start }
    fun clip() = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    fun fix(i: GIssue, rep: String) {
        val (nt, rest) = GText.apply(text, i, rep, valid)
        undo = (undo + text).takeLast(30)
        if (nt != text) skipNext = true
        text = nt; issues = rest
    }
    fun ignore(i: GIssue) {
        ignored = ignored + GText.key(text, i)
        prefs.edit().putStringSet("gc_ignored", ignored).apply()
        issues = issues - i
    }
    fun addWord(i: GIssue) {
        dict = dict + text.substring(i.start, i.end).lowercase()
        prefs.edit().putStringSet("gc_dict", dict).apply()
        issues = valid.filterNot { it.kind == GKind.SPELLING && text.substring(it.start, it.end).lowercase() in dict }
    }

    // Offline checking while you type (rules + the phone's spell checker)
    LaunchedEffect(text) {
        if (skipNext) { skipNext = false; return@LaunchedEffect }
        val snap = text
        delay(600)
        prefs.edit().putString("gc_draft", snap).apply()
        val local = withContext(Dispatchers.Default) { GRules.check(snap, ignored, dict) }
        issues = local
        val sys = GSys.check(context, snap).filter {
            it.end <= snap.length && snap.substring(it.start, it.end).lowercase() !in dict && GText.key(snap, it) !in ignored
        }
        if (sys.isNotEmpty()) issues = GRules.dedupe(local + sys)
    }

    fun deep() {
        if (text.isBlank() || busy) return
        scope.launch {
            busy = true; err = null
            val snap = text
            try {
                val on = withContext(Dispatchers.IO) { GOnline.lt(snap, lang) }.filter { GText.key(snap, it) !in ignored }
                if (snap == text) issues = GRules.dedupe(on + issues.filter { !it.online })
            } catch (e: java.io.IOException) {
                err = "No internet connection, or the online checker is busy."
            } catch (e: Exception) {
                err = e.message ?: "The online check failed."
            }
            busy = false
        }
    }

    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) scope.launch {
            val s = withContext(Dispatchers.IO) {
                try { context.contentResolver.openInputStream(u)!!.use { it.readBytes().toString(Charsets.UTF_8) }.take(60000) }
                catch (e: Exception) { null }
            }
            if (s != null) { undo = (undo + text).takeLast(30); text = s } else err = "Couldn't read this file."
        }
    }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { d ->
        if (d != null) scope.launch(Dispatchers.IO) {
            try { context.contentResolver.openOutputStream(d, "wt")!!.use { it.write(text.toByteArray()) } } catch (e: Exception) {}
        }
    }

    val wordsN = GText.words(text)
    val score = GText.score(valid, wordsN)
    val ease = GText.ease(text)
    val scoreColor = if (score >= 85) Color(0xFF2E9E5B) else if (score >= 60) Color(0xFFF5A623) else Color(0xFFE53935)
    val list = valid.filter { filter == null || it.kind == filter }

    ToolScaffold("Grammar Checker", onBack) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(78.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        progress = { score / 100f }, modifier = Modifier.fillMaxSize(), color = scoreColor,
                        strokeWidth = 7.dp, trackColor = scoreColor.copy(alpha = 0.15f)
                    )
                    Text("$score", fontWeight = FontWeight.Bold, fontSize = 22.sp)
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        if (wordsN == 0) "Type or paste text to begin" else if (valid.isEmpty()) "No problems found" else "${valid.size} problems found",
                        fontWeight = FontWeight.SemiBold
                    )
                    Text("$wordsN words · ${GText.sentences(text)} sentences · ${maxOf(1, (wordsN + 199) / 200)} min read",
                        style = MaterialTheme.typography.bodySmall, color = hint)
                    if (wordsN > 0) Text("Readability: ${GText.easeLabel(ease)} ($ease)", style = MaterialTheme.typography.bodySmall, color = hint)
                    if (wordsN > 30) {
                        val ov = remember(text) { GInsight.overused(text) }
                        Text("Average sentence ${GInsight.avg(text)} words, longest ${GInsight.longest(text)}",
                            style = MaterialTheme.typography.bodySmall, color = hint)
                        if (ov.isNotEmpty()) Text("Often repeated: " + ov.joinToString(", ") { "${it.first} x${it.second}" },
                            style = MaterialTheme.typography.bodySmall, color = hint)
                    }
                }
            }
            val hl = remember(issues, text.length) { GHighlight(valid) }
            OutlinedTextField(
                text, { text = it }, Modifier.fillMaxWidth().heightIn(min = 220.dp), visualTransformation = hl,
                placeholder = { Text("Type or paste your text here…") }
            )
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Paste", false) {
                    clip().primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.let { undo = (undo + text).takeLast(30); text = it.take(60000) }
                }
                Pill("Open file", false) { opener.launch(arrayOf("text/*")) }
                Pill("Undo", false, undo.isNotEmpty()) { text = undo.last(); undo = undo.dropLast(1) }
                Pill("Clear", false, text.isNotEmpty()) { undo = (undo + text).takeLast(30); text = ""; issues = emptyList() }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton("Deep check (online)", R.drawable.ic_magic, Modifier.weight(1f), enabled = !busy && text.isNotBlank()) {
                    if (prefs.getBoolean("gc_consent", false)) deep() else askOnline = true
                }
                if (busy) CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Deep check language", style = MaterialTheme.typography.bodySmall, color = hint)
                Pill("US", lang == "en-US") { lang = "en-US" }
                Pill("UK", lang == "en-GB") { lang = "en-GB" }
                Pill("Auto", lang == "auto") { lang = "auto" }
            }
            Text("Offline checks run as you type. Deep check uses LanguageTool online for a much deeper grammar and style review.",
                style = MaterialTheme.typography.bodySmall, color = hint)
            err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (valid.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("All ${valid.size}", filter == null) { filter = null; shown = 25 }
                GKind.entries.forEach { k ->
                    val n = valid.count { it.kind == k }
                    if (n > 0) Pill("${k.label} $n", filter == k) { filter = k; shown = 25 }
                }
            }
            list.take(shown).forEach { i ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.size(10.dp).clip(CircleShape).background(Color(i.kind.color)))
                            Text(i.kind.label, fontWeight = FontWeight.SemiBold, color = Color(i.kind.color))
                            if (i.online) Text("deep check", style = MaterialTheme.typography.bodySmall, color = hint)
                        }
                        Text(i.msg)
                        Text(snippet(text, i), style = MaterialTheme.typography.bodySmall)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            i.fixes.take(4).forEach { f -> Pill(if (f.isBlank()) "remove" else f, true) { fix(i, f) } }
                            if (i.kind == GKind.SPELLING) Pill("Add to dictionary", false) { addWord(i) }
                            Pill("Ignore", false) { ignore(i) }
                        }
                    }
                }
            }
            if (list.size > shown) Pill("Show more (${list.size - shown})", false) { shown += 25 }
            val fixable = valid.count { it.fixes.isNotEmpty() && it.kind != GKind.STYLE }
            ActionButton("Fix all ($fixable)", R.drawable.ic_check, Modifier.fillMaxWidth(), enabled = fixable > 0) {
                val (nt, n) = GText.fixAll(text, valid)
                if (n > 0) { undo = (undo + text).takeLast(30); text = nt; note = "Fixed $n problems" }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Copy text", false, text.isNotEmpty()) { clip().setPrimaryClip(ClipData.newPlainText("text", text)); note = "Copied" }
                Pill("Share", false, text.isNotEmpty()) {
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text)
                    }, "Share text"))
                }
                Pill("Save .txt", false, text.isNotEmpty()) { saver.launch("checked-text.txt") }
            }
            note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = hint) }
        }
    }

    if (askOnline) AlertDialog(
        onDismissRequest = { askOnline = false },
        title = { Text("Send text for a deep check?") },
        text = { Text("Deep check sends your text over the internet to LanguageTool (api.languagetool.org). This app does not store it. Offline checks never leave your phone.") },
        confirmButton = {
            TextButton(onClick = { prefs.edit().putBoolean("gc_consent", true).apply(); askOnline = false; deep() }) { Text("Continue") }
        },
        dismissButton = { TextButton(onClick = { askOnline = false }) { Text("Cancel") } }
    )
}
