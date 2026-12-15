package com.nexivo.allinone

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun CField(label: String, value: String, lines: Int = 1, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = lines == 1, minLines = lines)
}

private fun loadList(prefs: SharedPreferences, key: String): List<Map<String, String>> =
    try { CJson.decode(prefs.getString(key, "[]") ?: "[]") } catch (e: Exception) { emptyList() }

@Composable
fun CertificateScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    CLogos.init(context)
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("allinone", Context.MODE_PRIVATE) }
    var cert by remember { mutableStateOf(loadList(prefs, "cert_draft").firstOrNull()?.let { Cert.fromMap(it) } ?: Cert()) }
    var projects by remember { mutableStateOf(loadList(prefs, "cert_projects")) }
    var history by remember { mutableStateOf(ActivityLog.load(prefs, "certificate")) }
    var dpi by remember { mutableIntStateOf(150) }
    var more by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var showProjects by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf<SavedFile?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    val hint = MaterialTheme.colorScheme.onSurfaceVariant

    LaunchedEffect(cert) { delay(600); prefs.edit().putString("cert_draft", CJson.encode(listOf(cert.toMap()))).apply() }
    val preview = remember(cert) { CertExport.preview(cert) }
    val warnings = remember(cert) { CQuality.check(cert) }
    val fileBase = PdfTools.safeName(cert.name.ifBlank { "certificate" }, "certificate")

    fun export(dest: Uri, fmt: String) {
        scope.launch {
            busy = true; saved = null; message = null; note = null
            val c = cert
            val err = withContext(Dispatchers.IO) {
                try {
                    when (fmt) {
                        "pdf" -> CertExport.pdf(context, dest, c)
                        "png" -> CertExport.image(context, dest, c, dpi, false)
                        else -> CertExport.image(context, dest, c, dpi, true)
                    }
                    null
                } catch (e: Throwable) { e }
            }
            if (err == null) {
                val mime = if (fmt == "pdf") "application/pdf" else if (fmt == "png") "image/png" else "image/jpeg"
                val size = FileUtils.sizeOf(context, dest)
                FileUtils.keepAccess(context, dest)
                CStore.register(prefs, listOf(c))
                saved = SavedFile(dest, mime, 1, size)
                history = ActivityLog.add(prefs, LogEntry(
                    tool = "certificate", title = FileUtils.displayName(context, dest, "certificate.$fmt"),
                    detail = "${CKinds.all[c.kind.coerceIn(0, CKinds.all.size - 1)].label}, ${FileUtils.formatSize(size)}",
                    uris = listOf(dest.toString()), mime = mime, time = System.currentTimeMillis()
                ))
            } else {
                FileUtils.deleteQuietly(context, dest)
                message = if (err is OutOfMemoryError) "Not enough memory. Try Standard quality." else "Couldn't save the certificate."
            }
            busy = false
        }
    }
    val pdfSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { d -> if (d != null) export(d, "pdf") }
    val pngSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { d -> if (d != null) export(d, "png") }
    val jpgSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/jpeg")) { d -> if (d != null) export(d, "jpg") }

    var editing by remember { mutableStateOf(false) }
    if (editing) { CertEditorScreen(cert, { cert = it }, { editing = false }); return }
    ToolScaffold("Certificate Maker", onBack, actions = {
        IconButton(onClick = { showHistory = !showHistory }) { Icon(painterResource(R.drawable.ic_history), "History") }
    }) {
        if (showHistory) {
            FileHistoryPanel(
                entries = history, iconRes = R.drawable.ic_pdf_file, modifier = Modifier.weight(1f),
                onOpen = { e -> FileUtils.open(context, Uri.parse(e.uris.first()), e.mime) },
                onShare = { e -> FileUtils.share(context, e.uris.map { Uri.parse(it) }, e.mime) },
                onDelete = { e -> history = ActivityLog.remove(prefs, e) },
                onClear = { ActivityLog.clear(prefs, "certificate"); history = emptyList() }
            )
        } else Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Image(preview.asImageBitmap(), "Certificate preview",
                Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant), contentScale = ContentScale.FillWidth)
            CertSmartPanel(cert) { cert = it }
            Pill("Layout editor: logos, shapes, text", false) { editing = true }
            CertOrgPanel(cert) { cert = it }
            Text("Certificate type", fontWeight = FontWeight.SemiBold)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CKinds.all.forEachIndexed { i, k -> Pill(k.label, cert.kind == i) { cert = cert.copy(kind = i) } }
            }
            Text("Style", fontWeight = FontWeight.SemiBold)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CStyles.all.forEachIndexed { i, s -> Pill(s.label, cert.style == i) { cert = cert.copy(style = i) } }
            }
            Text("Paper", fontWeight = FontWeight.SemiBold)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CPage.sizes.forEach { s -> Pill(s, cert.size == s) { cert = cert.copy(size = s) } }
                Pill("Landscape", cert.landscape) { cert = cert.copy(landscape = true) }
                Pill("Portrait", !cert.landscape) { cert = cert.copy(landscape = false) }
            }
            CField("Recipient name", cert.name) { cert = cert.copy(name = it) }
            CField("Achievement or position", cert.achievement) { cert = cert.copy(achievement = it) }
            CField("Event name", cert.event) { cert = cert.copy(event = it) }
            CField("School or organisation", cert.org) { cert = cert.copy(org = it) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) { CField("Date", cert.date) { cert = cert.copy(date = it) } }
                Pill("Today", false) { cert = cert.copy(date = SimpleDateFormat("d MMMM yyyy", Locale.getDefault()).format(Date())) }
            }
            CField("Signatory 1 name", cert.s1Name) { cert = cert.copy(s1Name = it) }
            CField("Signatory 1 role (for example Principal)", cert.s1Role) { cert = cert.copy(s1Role = it) }
            CField("Signatory 2 name", cert.s2Name) { cert = cert.copy(s2Name = it) }
            CField("Signatory 2 role (for example Class Teacher)", cert.s2Role) { cert = cert.copy(s2Role = it) }
            Pill(if (more) "Fewer details" else "More details", more) { more = !more }
            if (more) {
                CField("Heading (blank = CERTIFICATE)", cert.title) { cert = cert.copy(title = it) }
                CField("Course or programme", cert.course) { cert = cert.copy(course = it) }
                CField("Duration", cert.duration) { cert = cert.copy(duration = it) }
                CField("Location", cert.location) { cert = cert.copy(location = it) }
                CField("Class or grade", cert.cls) { cert = cert.copy(cls = it) }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) { CField("Certificate ID", cert.certId) { cert = cert.copy(certId = it) } }
                    Pill("Auto ID", false) {
                        cert = cert.copy(certId = "CERT-" + SimpleDateFormat("yyyy", Locale.US).format(Date()) + "-" + Random.nextInt(1000, 9999))
                    }
                }
                CField("Custom wording (blank = automatic)", if (cert.body.startsWith("@")) "" else cert.body, 3) { cert = cert.copy(body = it) }
                if (cert.body.isNotBlank()) Pill("Use automatic wording", false) { cert = cert.copy(body = "") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) { Text("Decorative seal", Modifier.weight(1f)); Switch(cert.seal, { cert = cert.copy(seal = it) }) }
            Text("The seal is only a decoration. It does not mean the certificate is officially issued or verified.",
                style = MaterialTheme.typography.bodySmall, color = hint)
            SettingsCard {
                Text("Quality check", fontWeight = FontWeight.SemiBold)
                if (warnings.isEmpty()) Text("✓ Ready to export", style = MaterialTheme.typography.bodySmall)
                else warnings.forEach { Text("✗ $it", style = MaterialTheme.typography.bodySmall, color = Color(0xFFF5A623)) }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Save project", false) {
                    val m = cert.toMap()
                    projects = (listOf(m) + projects.filter { it["name"] != m["name"] || it["kind"] != m["kind"] }).take(20)
                    prefs.edit().putString("cert_projects", CJson.encode(projects)).apply()
                    note = "Project saved"
                }
                Pill("Projects (${projects.size})", showProjects) { showProjects = !showProjects }
                Pill("New certificate", false) { cert = Cert() }
            }
            if (showProjects) projects.forEachIndexed { idx, m ->
                val pc = Cert.fromMap(m)
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(pc.name.ifBlank { "Untitled" }, fontWeight = FontWeight.SemiBold)
                            Text(CKinds.all[pc.kind.coerceIn(0, CKinds.all.size - 1)].label + " · " + CStyles.all[pc.style.coerceIn(0, CStyles.all.size - 1)].label,
                                style = MaterialTheme.typography.bodySmall, color = hint)
                        }
                        Pill("Open", true) { cert = pc; showProjects = false }
                        Pill("Delete", false) {
                            projects = projects.filterIndexed { i, _ -> i != idx }
                            prefs.edit().putString("cert_projects", CJson.encode(projects)).apply()
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Image quality", style = MaterialTheme.typography.bodySmall, color = hint)
                Pill("Standard 150 dpi", dpi == 150) { dpi = 150 }
                Pill("High 300 dpi", dpi == 300) { dpi = 300 }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = hint) }
            saved?.let { s ->
                ResultCard("Saved", FileUtils.formatSize(s.bytes), null,
                    { FileUtils.open(context, s.uri, s.mime) }, { FileUtils.share(context, listOf(s.uri), s.mime) })
            }
            ActionButton("Save PDF", R.drawable.ic_download, Modifier.fillMaxWidth(), enabled = !busy) { pdfSaver.launch("${fileBase}_certificate.pdf") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton("PNG", R.drawable.ic_gallery, Modifier.weight(1f), enabled = !busy, filled = false) { pngSaver.launch("${fileBase}_certificate.png") }
                ActionButton("JPG", R.drawable.ic_gallery, Modifier.weight(1f), enabled = !busy, filled = false) { jpgSaver.launch("${fileBase}_certificate.jpg") }
            }
        }
    }
}
