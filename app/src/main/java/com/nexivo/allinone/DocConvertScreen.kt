package com.nexivo.allinone

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun DocConvertScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("allinone", Context.MODE_PRIVATE) }
    var history by remember { mutableStateOf(ActivityLog.load(prefs, "docconv")) }
    var showHistory by remember { mutableStateOf(false) }
    var uri by remember { mutableStateOf<Uri?>(null) }
    var name by remember { mutableStateOf("") }
    var ext by remember { mutableStateOf("") }
    var target by remember { mutableStateOf<DocTarget?>(null) }
    var letter by remember { mutableStateOf(false) }
    var ocr by remember { mutableStateOf(true) }
    var hindi by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var progress by remember { mutableFloatStateOf(0f) }
    var job by remember { mutableStateOf<Job?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var temp by remember { mutableStateOf<File?>(null) }
    var done by remember { mutableStateOf<DocTarget?>(null) }
    var saved by remember { mutableStateOf<SavedFile?>(null) }
    val hint = MaterialTheme.colorScheme.onSurfaceVariant
    DisposableEffect(Unit) { onDispose { temp?.delete() } }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) {
            val n = FileUtils.displayName(context, u, "file")
            val e = n.substringAfterLast('.', "").lowercase()
            temp?.delete(); temp = null; saved = null
            uri = u; name = n; ext = e
            val t = convTargets(e)
            target = t.firstOrNull()
            message = if (t.isNotEmpty()) null
            else if (e in listOf("doc", "ppt", "xls")) "Old .$e files aren't supported. Save as .${e}x first."
            else "This file type isn't supported."
        }
    }

    fun convert() {
        val u = uri ?: return
        val t = target ?: return
        temp?.delete(); temp = null; saved = null; message = null
        val out = File(context.cacheDir, "conv_${System.currentTimeMillis()}.${t.ext}")
        working = true; progress = 0f; status = "Starting…"
        job = scope.launch {
            try {
                DocConvert.run(context, u, ext, t, ConvOptions(letter, ocr, hindi), out) { s, f -> status = s; progress = f }
                temp = out; done = t
            } catch (e: CancellationException) {
                out.delete(); message = "Cancelled."; throw e
            } catch (e: OutOfMemoryError) {
                out.delete(); message = "Not enough memory for this file."
            } catch (e: Exception) {
                out.delete(); message = e.message ?: "Couldn't convert this file."
            } finally {
                working = false
            }
        }
    }

    val savers = DocTarget.entries.associateWith { c ->
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(c.mime)) { dest ->
            val f = temp
            if (dest != null && f != null) scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    try {
                        context.contentResolver.openOutputStream(dest, "wt")!!.use { o -> f.inputStream().use { it.copyTo(o) } }
                        true
                    } catch (e: Exception) { false }
                }
                if (ok) {
                    val size = FileUtils.sizeOf(context, dest)
                    saved = SavedFile(dest, c.mime, 1, size)
                    FileUtils.keepAccess(context, dest)
                    history = ActivityLog.add(prefs, LogEntry(
                        tool = "docconv", title = FileUtils.displayName(context, dest, "converted"),
                        detail = "${ext.uppercase()} → ${c.ext.uppercase()}, ${FileUtils.formatSize(size)}",
                        uris = listOf(dest.toString()), mime = c.mime, time = System.currentTimeMillis()
                    ))
                    f.delete(); temp = null
                } else {
                    FileUtils.deleteQuietly(context, dest); message = "Couldn't save the file."
                }
            }
        }
    }

    ToolScaffold("Document Converter", onBack, actions = {
        IconButton(onClick = { showHistory = !showHistory }) { Icon(painterResource(R.drawable.ic_history), "History") }
    }) {
        if (showHistory) {
            FileHistoryPanel(
                entries = history, iconRes = R.drawable.ic_pdf_file, modifier = Modifier.weight(1f),
                onOpen = { e -> FileUtils.open(context, Uri.parse(e.uris.first()), e.mime) },
                onShare = { e -> FileUtils.share(context, e.uris.map { Uri.parse(it) }, e.mime) },
                onDelete = { e -> history = ActivityLog.remove(prefs, e) },
                onClear = { ActivityLog.clear(prefs, "docconv"); history = emptyList() }
            )
        } else {
            val targets = convTargets(ext)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ActionButton(
                    if (uri == null) "Choose file" else "Choose a different file", R.drawable.ic_open,
                    Modifier.fillMaxWidth(), enabled = !working, filled = uri == null
                ) { picker.launch(arrayOf("*/*")) }
                if (uri == null) {
                    Text("DOCX, PPTX, XLSX, CSV, TXT → PDF\nPDF → DOCX or text (OCR for scanned pages)\nDOCX → text", color = hint)
                } else {
                    Text(name, fontWeight = FontWeight.SemiBold)
                    if (targets.isNotEmpty()) SettingsCard {
                        OptionRow("Convert to", targets.map { it to it.label }, target ?: targets.first(), !working) { target = it }
                        if (target == DocTarget.PDF) OptionRow("Page size", listOf(false to "A4", true to "Letter"), letter, !working) { letter = it }
                        if (ext == "pdf") {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Read scanned pages (OCR)", Modifier.weight(1f)); Switch(ocr, { ocr = it })
                            }
                            if (ocr) Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Hindi / Devanagari text", Modifier.weight(1f)); Switch(hindi, { hindi = it })
                            }
                        }
                    }
                    Text("Simplified conversion: text, headings, tables and pictures are kept. Complex layouts, charts and special fonts may differ.", style = MaterialTheme.typography.bodySmall, color = hint)
                    ActionButton("Convert", R.drawable.ic_check, Modifier.fillMaxWidth(), enabled = targets.isNotEmpty() && !working) { convert() }
                }
                message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (working) ProgressPanel(status, progress) { job?.cancel() }
                val d = done
                if (temp != null && d != null) {
                    ActionButton("Save ${d.label} file", R.drawable.ic_download, Modifier.fillMaxWidth()) {
                        savers.getValue(d).launch(PdfTools.safeName(name, "document") + "." + d.ext)
                    }
                }
                saved?.let { s ->
                    ResultCard("Saved", FileUtils.formatSize(s.bytes), null,
                        { FileUtils.open(context, s.uri, s.mime) }, { FileUtils.share(context, listOf(s.uri), s.mime) })
                }
            }
        }
    }
}
