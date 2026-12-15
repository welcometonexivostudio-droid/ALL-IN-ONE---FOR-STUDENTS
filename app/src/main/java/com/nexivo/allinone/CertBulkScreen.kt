package com.nexivo.allinone

import android.content.Context
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun pdfBytes(c: Cert): ByteArray {
    val (w, h) = CPage.pts(c.size, c.landscape)
    val doc = PdfDocument()
    try {
        val page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, 1).create())
        CertPaint.draw(page.canvas, CLayout.build(c), w / 1000f)
        doc.finishPage(page)
        return ByteArrayOutputStream().also { doc.writeTo(it) }.toByteArray()
    } finally { doc.close() }
}

@Composable
fun BulkCertScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    CLogos.init(context)
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("allinone", Context.MODE_PRIVATE) }
    val tpl = remember {
        try { CJson.decode(prefs.getString("cert_draft", "[]") ?: "[]").firstOrNull()?.let { Cert.fromMap(it) } ?: Cert() } catch (e: Exception) { Cert() }
    }
    var table by remember { mutableStateOf<List<List<String>>>(emptyList()) }
    var fileName by remember { mutableStateOf("") }
    var autoId by remember { mutableStateOf(true) }
    var idx by remember { mutableIntStateOf(0) }
    var done by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf<SavedFile?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var history by remember { mutableStateOf(ActivityLog.load(prefs, "certbulk")) }
    var showHistory by remember { mutableStateOf(false) }
    val hint = MaterialTheme.colorScheme.onSurfaceVariant
    val prefix = "CERT-" + java.text.SimpleDateFormat("yyyy", java.util.Locale.US).format(java.util.Date())
    val res = remember(table, autoId) { CBulk.build(table, tpl, autoId, prefix) }
    val noName = res.certs.count { it.name.isBlank() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) scope.launch {
            message = null; saved = null; idx = 0
            val name = FileUtils.displayName(context, u, "table")
            val t = withContext(Dispatchers.IO) {
                try {
                    val bytes = context.contentResolver.openInputStream(u)!!.use { it.readBytes() }
                    if (name.endsWith(".xlsx", true) || (bytes.size > 3 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()))
                        CBulk.parseXlsx(bytes.inputStream()) else CBulk.parseCsv(String(bytes, Charsets.UTF_8))
                } catch (e: Throwable) { null }
            }
            if (t == null || t.size < 2) message = "Couldn't read rows. Use a .csv or .xlsx file with a header row." else { table = t; fileName = name }
        }
    }
    val sampleSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { d ->
        if (d != null) scope.launch(Dispatchers.IO) { context.contentResolver.openOutputStream(d, "wt")?.use { it.write(CBulk.SAMPLE.toByteArray()) } }
    }
    val zipSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { d ->
        if (d != null) scope.launch {
            busy = true; saved = null; message = null; done = 0
            val certs = res.certs
            val names = CBulk.fileNames(certs) { a, b -> PdfTools.safeName(a, b) }
            val err = withContext(Dispatchers.IO) {
                try {
                    ZipOutputStream(context.contentResolver.openOutputStream(d, "wt")!!.buffered()).use { z ->
                        certs.forEachIndexed { i, c -> z.putNextEntry(ZipEntry(names[i])); z.write(pdfBytes(c)); z.closeEntry(); done = i + 1 }
                    }
                    null
                } catch (e: Throwable) { e }
            }
            if (err == null) {
                val size = FileUtils.sizeOf(context, d)
                FileUtils.keepAccess(context, d)
                CStore.register(prefs, certs)
                saved = SavedFile(d, "application/zip", certs.size, size)
                history = ActivityLog.add(prefs, LogEntry("certbulk", FileUtils.displayName(context, d, "certificates.zip"),
                    "${certs.size} certificates, ${FileUtils.formatSize(size)}", listOf(d.toString()), "application/zip", System.currentTimeMillis()))
            } else { FileUtils.deleteQuietly(context, d); message = "Couldn't create the ZIP. Try fewer rows." }
            busy = false
        }
    }

    ToolScaffold("Bulk Certificates", onBack, actions = {
        IconButton(onClick = { showHistory = !showHistory }) { Icon(painterResource(R.drawable.ic_history), "History") }
    }) {
        if (showHistory) {
            FileHistoryPanel(
                entries = history, iconRes = R.drawable.ic_zip, modifier = Modifier.weight(1f),
                onOpen = { e -> FileUtils.open(context, Uri.parse(e.uris.first()), e.mime) },
                onShare = { e -> FileUtils.share(context, e.uris.map { Uri.parse(it) }, e.mime) },
                onDelete = { e -> history = ActivityLog.remove(prefs, e) },
                onClear = { ActivityLog.clear(prefs, "certbulk"); history = emptyList() }
            )
        } else Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingsCard {
                Text("How it works", fontWeight = FontWeight.SemiBold)
                Text("1. Design one certificate in Certificate Maker (type, style, paper, signatories).\n2. Pick a CSV or Excel file. The first row must be headers such as Name, Achievement, Event, School, Date, Class.\n3. Every row becomes one PDF inside a ZIP.",
                    style = MaterialTheme.typography.bodySmall, color = hint)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton("Pick CSV / Excel", R.drawable.ic_open, Modifier.weight(1f), enabled = !busy) { picker.launch(arrayOf("*/*")) }
                ActionButton("Sample CSV", R.drawable.ic_download, Modifier.weight(1f), enabled = !busy, filled = false) { sampleSaver.launch("certificate_sample.csv") }
            }
            message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (res.certs.isNotEmpty()) {
                Text("$fileName: ${res.total} rows, columns used: ${res.mapped.joinToString(", ")}", style = MaterialTheme.typography.bodySmall, color = hint)
                if (res.skipped > 0) Text("✗ Only the first ${CBulk.MAX_ROWS} rows are used (${res.skipped} skipped).", color = Color(0xFFF5A623), style = MaterialTheme.typography.bodySmall)
                if ("name" !in res.mapped) Text("✗ No Name column found. Add a header called Name.", color = Color(0xFFF5A623), style = MaterialTheme.typography.bodySmall)
                else if (noName > 0) Text("✗ $noName row(s) have an empty name.", color = Color(0xFFF5A623), style = MaterialTheme.typography.bodySmall)
                val i = idx.coerceIn(0, res.certs.size - 1)
                val bmp = remember(res, i) { CertExport.preview(res.certs[i]) }
                Image(bmp.asImageBitmap(), "Preview", Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant), contentScale = ContentScale.FillWidth)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("‹ Prev", false, enabled = i > 0) { idx = i - 1 }
                    Text("${i + 1} / ${res.certs.size}", Modifier.weight(1f))
                    Pill("Next ›", false, enabled = i < res.certs.size - 1) { idx = i + 1 }
                }
                Row(verticalAlignment = Alignment.CenterVertically) { Text("Auto certificate IDs ($prefix-001...)", Modifier.weight(1f)); Switch(autoId, { autoId = it }) }
                if (busy) { LinearProgressIndicator(progress = { done / res.certs.size.toFloat() }, modifier = Modifier.fillMaxWidth()); Text("$done / ${res.certs.size}", style = MaterialTheme.typography.bodySmall) }
                saved?.let { s -> ResultCard("ZIP saved", "${s.count} PDFs, ${FileUtils.formatSize(s.bytes)}", null, { FileUtils.open(context, s.uri, s.mime) }, { FileUtils.share(context, listOf(s.uri), s.mime) }) }
                ActionButton("Create ZIP of ${res.certs.size} PDFs", R.drawable.ic_zip, Modifier.fillMaxWidth(), enabled = !busy) { zipSaver.launch("certificates_${res.certs.size}.zip") }
            }
        }
    }
}
