package com.nexivo.allinone

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val NumInk = listOf(0xFF000000, 0xFF444444, 0xFF1A4FD6, 0xFFD32F2F).map { it.toInt() }

private val NumPresets: List<Pair<String, (NumCfg) -> NumCfg>> = listOf(
    "1" to { c: NumCfg -> c.copy(slots = listOf("", "", "", "", "{p}", ""), mirror = false, rule = false) },
    "Page 1 of N" to { c: NumCfg -> c.copy(slots = listOf("", "", "", "", "Page {p} of {t}", ""), mirror = false, rule = false) },
    "- 1 -" to { c: NumCfg -> c.copy(slots = listOf("", "", "", "", "- {p} -", ""), mirror = false, rule = false) },
    "Book" to { c: NumCfg -> c.copy(slots = listOf("", "{name}", "", "", "", "{p}"), mirror = true, rule = false) },
    "Report" to { c: NumCfg -> c.copy(slots = listOf("{name}", "", "{date}", "", "Page {p} of {t}", ""), mirror = false, rule = true) },
    "Clear" to { c: NumCfg -> c.copy(slots = List(6) { "" }, mirror = false, rule = false) }
)

@Composable
private fun NumStepper(label: String, shown: String, onStep: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, Modifier.weight(1f))
        Pill("−", false) { onStep(-1) }
        Text(shown, Modifier.widthIn(min = 48.dp), fontWeight = FontWeight.SemiBold)
        Pill("+", false) { onStep(1) }
    }
}

@Composable
fun PageNumberScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    remember { PDFBoxResourceLoader.init(context.applicationContext) }
    val prefs = remember { context.getSharedPreferences("allinone", Context.MODE_PRIVATE) }
    var history by remember { mutableStateOf(ActivityLog.load(prefs, "pagenum")) }
    var showHistory by remember { mutableStateOf(false) }
    var src by remember { mutableStateOf<File?>(null) }
    var name by remember { mutableStateOf("") }
    var pages by remember { mutableIntStateOf(0) }
    var cur by remember { mutableIntStateOf(0) }
    var page by remember { mutableStateOf<Bitmap?>(null) }
    var ptW by remember { mutableFloatStateOf(595f) }
    var ptH by remember { mutableFloatStateOf(842f) }
    var cfg by remember { mutableStateOf(NumCfg()) }
    var saving by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var message by remember { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf<SavedFile?>(null) }
    val hint = MaterialTheme.colorScheme.onSurfaceVariant

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) scope.launch {
            val f = File(context.cacheDir, "num_${System.nanoTime()}.pdf")
            val n = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openInputStream(u)!!.use { i -> f.outputStream().use { i.copyTo(it) } }
                    ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { fd -> PdfRenderer(fd).use { it.pageCount } }
                } catch (e: Exception) { 0 }
            }
            if (n > 0) {
                src?.delete(); src = f; pages = n; cur = 0; page = null; saved = null; message = null
                cfg = cfg.copy(from = 1, to = 0)
                name = FileUtils.displayName(context, u, "document.pdf")
            } else {
                f.delete(); message = "Couldn't open this PDF. It may be password protected."
            }
        }
    }

    LaunchedEffect(src, cur) {
        val f = src ?: return@LaunchedEffect
        val index = cur
        val r: Triple<Bitmap, Float, Float>? = withContext(Dispatchers.IO) {
            try {
                ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                    PdfRenderer(fd).use { rd ->
                        rd.openPage(index).use { pg ->
                            val b = Bitmap.createBitmap(1100, (pg.height * 1100f / pg.width).toInt(), Bitmap.Config.ARGB_8888)
                            b.eraseColor(android.graphics.Color.WHITE)
                            pg.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            Triple(b, pg.width.toFloat(), pg.height.toFloat())
                        }
                    }
                }
            } catch (e: Exception) { null }
        }
        if (r != null) { ptW = r.second; ptH = r.third; page = r.first }
    }

    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { dest ->
        val f = src
        if (dest != null && f != null) scope.launch {
            saving = true; progress = 0f; message = null; saved = null
            val err = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openOutputStream(dest, "wt")!!.buffered().use { o ->
                        NumApply.run(context, f, cfg, name.substringBeforeLast('.'), o) { p -> progress = p }
                    }
                    null
                } catch (e: Throwable) { e }
            }
            if (err == null) {
                val size = FileUtils.sizeOf(context, dest)
                FileUtils.keepAccess(context, dest)
                saved = SavedFile(dest, "application/pdf", 1, size)
                history = ActivityLog.add(prefs, LogEntry(
                    tool = "pagenum", title = FileUtils.displayName(context, dest, "numbered.pdf"),
                    detail = "$pages pages, ${FileUtils.formatSize(size)}",
                    uris = listOf(dest.toString()), mime = "application/pdf", time = System.currentTimeMillis()
                ))
            } else {
                FileUtils.deleteQuietly(context, dest)
                message = if (err is InvalidPasswordException) "This PDF is password protected." else "Couldn't number this PDF."
            }
            saving = false
        }
    }
    DisposableEffect(Unit) { onDispose { src?.delete() } }

    ToolScaffold("Page Numbering", onBack, actions = {
        IconButton(onClick = { showHistory = !showHistory }) { Icon(painterResource(R.drawable.ic_history), "History") }
    }) {
        if (showHistory) {
            FileHistoryPanel(
                entries = history, iconRes = R.drawable.ic_pdf_file, modifier = Modifier.weight(1f),
                onOpen = { e -> FileUtils.open(context, Uri.parse(e.uris.first()), e.mime) },
                onShare = { e -> FileUtils.share(context, e.uris.map { Uri.parse(it) }, e.mime) },
                onDelete = { e -> history = ActivityLog.remove(prefs, e) },
                onClear = { ActivityLog.clear(prefs, "pagenum"); history = emptyList() }
            )
        } else if (src == null) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ActionButton("Choose PDF", R.drawable.ic_open, Modifier.fillMaxWidth()) { picker.launch(arrayOf("application/pdf")) }
                Text("Add page numbers, headers and footers. Your text stays selectable and the file stays small.", color = hint)
                message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        } else Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val font = NumApply.font(cfg)
            val base = name.substringBeforeLast('.')
            val tx = NumFmt.texts(cfg, cur, pages, base).map { NumApply.clean(font, it) }
            val asp = ptW / ptH
            Text("$name  ·  $pages pages", fontWeight = FontWeight.SemiBold, maxLines = 1)
            BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                val w = minOf(maxWidth, 340.dp * asp)
                Box(Modifier.width(w).aspectRatio(asp).border(1.dp, MaterialTheme.colorScheme.outline)) {
                    val bmp = page
                    if (bmp == null) CircularProgressIndicator(Modifier.align(Alignment.Center))
                    else {
                        Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize())
                        Canvas(Modifier.fillMaxSize()) {
                            drawIntoCanvas { c -> NumPreview.draw(c.nativeCanvas, cfg, tx, ptW, ptH, size.width) }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill("‹ Prev", false, cur > 0) { cur-- }
                Text("Page ${cur + 1} of $pages", Modifier.weight(1f), color = hint)
                Pill("Next ›", false, cur < pages - 1) { cur++ }
            }
            Text("Presets", fontWeight = FontWeight.SemiBold)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumPresets.forEach { (label, f) -> Pill(label, false) { cfg = f(cfg) } }
            }
            for (row in 0..1) {
                Text(if (row == 0) "Header" else "Footer", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (col in 0..2) OutlinedTextField(
                        cfg.slots[row * 3 + col],
                        { v -> cfg = cfg.copy(slots = cfg.slots.toMutableList().also { it[row * 3 + col] = v }) },
                        Modifier.weight(1f), singleLine = true,
                        placeholder = { Text(listOf("Left", "Centre", "Right")[col], fontSize = 12.sp) },
                        textStyle = LocalTextStyle.current.copy(fontSize = 13.sp)
                    )
                }
            }
            Text("Tokens:  {p} page number   {t} total   {name} file name   {date} today", style = MaterialTheme.typography.bodySmall, color = hint)
            if (cfg.slots.any { NumApply.clean(font, it) != it }) Text(
                "Some characters (for example Hindi) can't be written as selectable text and will appear as ?.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error
            )
            SettingsCard {
                OptionRow("Numbers", NumStyle.entries.map { it to it.label }, cfg.style, true) { cfg = cfg.copy(style = it) }
                OptionRow("Font", NumFont.entries.map { it to it.label }, cfg.font, true) { cfg = cfg.copy(font = it) }
                NumStepper("Start at", cfg.start.toString()) { cfg = cfg.copy(start = (cfg.start + it).coerceIn(-99, 9999)) }
                NumStepper("From page", cfg.from.toString()) { cfg = cfg.copy(from = (cfg.from + it).coerceIn(1, pages)) }
                NumStepper("To page", if (cfg.to < 1 || cfg.to >= pages) "Last" else cfg.to.toString()) {
                    val v = (if (cfg.to < 1) pages else cfg.to) + it
                    cfg = cfg.copy(to = if (v >= pages) 0 else v.coerceAtLeast(cfg.from))
                }
                Text("Text size ${cfg.size.toInt()} pt")
                Slider(cfg.size, { cfg = cfg.copy(size = it) }, valueRange = 8f..22f)
                Text("Distance from top / bottom edge ${cfg.vMargin.toInt()} pt")
                Slider(cfg.vMargin, { cfg = cfg.copy(vMargin = it) }, valueRange = 12f..90f)
                Text("Distance from left / right edge ${cfg.hMargin.toInt()} pt")
                Slider(cfg.hMargin, { cfg = cfg.copy(hMargin = it) }, valueRange = 20f..90f)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Colour", Modifier.weight(1f))
                    NumInk.forEach { c ->
                        Box(Modifier.size(30.dp).clip(CircleShape).background(Color(c))
                            .border(if (c == cfg.color) 3.dp else 1.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                            .clickable { cfg = cfg.copy(color = c) })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) { Text("Bold", Modifier.weight(1f)); Switch(cfg.bold, { cfg = cfg.copy(bold = it) }) }
                Row(verticalAlignment = Alignment.CenterVertically) { Text("Skip first page (cover)", Modifier.weight(1f)); Switch(cfg.skipFirst, { cfg = cfg.copy(skipFirst = it) }) }
                Row(verticalAlignment = Alignment.CenterVertically) { Text("Swap left / right on even pages", Modifier.weight(1f)); Switch(cfg.mirror, { cfg = cfg.copy(mirror = it) }) }
                Row(verticalAlignment = Alignment.CenterVertically) { Text("Divider lines", Modifier.weight(1f)); Switch(cfg.rule, { cfg = cfg.copy(rule = it) }) }
            }
            if (saving) LinearProgressIndicator({ progress }, Modifier.fillMaxWidth())
            message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            saved?.let { s ->
                ResultCard("Saved", FileUtils.formatSize(s.bytes), null,
                    { FileUtils.open(context, s.uri, s.mime) }, { FileUtils.share(context, listOf(s.uri), s.mime) })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton("Save PDF", R.drawable.ic_download, Modifier.weight(1f), enabled = !saving && cfg.slots.any { it.isNotBlank() }) {
                    saver.launch(PdfTools.safeName(name.substringBeforeLast('.'), "document") + "_numbered.pdf")
                }
                ActionButton("Open another", R.drawable.ic_open, Modifier.weight(1f), enabled = !saving, filled = false) {
                    picker.launch(arrayOf("application/pdf"))
                }
            }
        }
    }
}
