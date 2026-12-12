package com.nexivo.allinone

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PointF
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
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class FormTool(val label: String) {
    PAN("Pan"), EDIT("Edit"), FIELDS("Fields"), TEXT("Text"), DATE("Date"), TICK("Tick"), CROSS("Cross"), SIGN("Sign")
}

private val FormInk = listOf(0xFF111111, 0xFF1A4FD6, 0xFFD32F2F).map { it.toInt() }
private fun nrm(o: Offset, s: IntSize) = PointF((o.x / s.width).coerceIn(0f, 1f), (o.y / s.height).coerceIn(0f, 1f))

@Composable
fun FormFillerScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("allinone", Context.MODE_PRIVATE) }
    var history by remember { mutableStateOf(ActivityLog.load(prefs, "formfill")) }
    var showHistory by remember { mutableStateOf(false) }
    var src by remember { mutableStateOf<File?>(null) }
    var name by remember { mutableStateOf("") }
    var pages by remember { mutableIntStateOf(0) }
    var cur by remember { mutableIntStateOf(0) }
    var page by remember { mutableStateOf<Bitmap?>(null) }
    var tool by remember { mutableStateOf(FormTool.TEXT) }
    var color by remember { mutableIntStateOf(FormInk[0]) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var quality by remember { mutableFloatStateOf(2f) }
    val marks = remember { mutableStateMapOf<Int, List<FormItem>>() }
    var sel by remember { mutableIntStateOf(-1) }
    var sig by remember { mutableStateOf<Bitmap?>(null) }
    var showPad by remember { mutableStateOf(false) }
    var signAt by remember { mutableStateOf<PointF?>(null) }
    var textAt by remember { mutableStateOf<PointF?>(null) }
    var dlg by remember { mutableIntStateOf(0) }
    var fields by remember { mutableStateOf<List<FieldBox>>(emptyList()) }
    var fieldAt by remember { mutableStateOf<FieldBox?>(null) }
    var quick by remember { mutableStateOf<String?>(null) }
    var profDlg by remember { mutableStateOf(false) }
    var prof by remember { mutableStateOf(listOf("name", "email", "phone", "addr").map { prefs.getString("ff_$it", "") ?: "" }) }
    var saving by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf<SavedFile?>(null) }
    val sigFile = remember { File(context.filesDir, "signature.png") }
    val today = remember { java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.getDefault()).format(java.util.Date()) }
    LaunchedEffect(Unit) {
        sig = withContext(Dispatchers.IO) { if (sigFile.exists()) BitmapFactory.decodeFile(sigFile.path) else null }
    }
    fun add(a: FormItem) { marks[cur] = marks[cur].orEmpty() + a; sel = marks[cur].orEmpty().lastIndex }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) scope.launch {
            val f = File(context.cacheDir, "form_${System.nanoTime()}.pdf")
            val n = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openInputStream(u)!!.use { i -> f.outputStream().use { i.copyTo(it) } }
                    ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { fd -> PdfRenderer(fd).use { it.pageCount } }
                } catch (e: Exception) { 0 }
            }
            if (n > 0) {
                src?.delete(); src = f; pages = n; cur = 0; page = null; sel = -1
                marks.clear(); saved = null; message = null
                fields = emptyList()
                scope.launch {
                    fields = withContext(Dispatchers.IO) { FormFields.load(context, f) }
                    if (fields.isNotEmpty()) tool = FormTool.FIELDS
                }
                name = FileUtils.displayName(context, u, "form.pdf")
            } else {
                f.delete(); message = "Couldn't open this PDF. It may be password protected."
            }
        }
    }

    LaunchedEffect(src, cur) {
        val f = src ?: return@LaunchedEffect
        val index = cur
        sel = -1
        page = null
        page = withContext(Dispatchers.IO) {
            try {
                ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                    PdfRenderer(fd).use { r ->
                        r.openPage(index).use { pg ->
                            val b = Bitmap.createBitmap(2200, (pg.height * 2200f / pg.width).toInt(), Bitmap.Config.ARGB_8888)
                            b.eraseColor(android.graphics.Color.WHITE)
                            pg.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            b
                        }
                    }
                }
            } catch (e: Exception) { null }
        }
    }

    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { dest ->
        val f = src
        if (dest != null && f != null) scope.launch {
            saving = true; message = null; saved = null
            val ok = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openOutputStream(dest, "wt")!!.buffered().use { FormExport.save(f, marks, sig, quality, it) }
                    true
                } catch (e: Throwable) { false }
            }
            if (ok) {
                val size = FileUtils.sizeOf(context, dest)
                FileUtils.keepAccess(context, dest)
                saved = SavedFile(dest, "application/pdf", 1, size)
                history = ActivityLog.add(prefs, LogEntry(
                    tool = "formfill", title = FileUtils.displayName(context, dest, "filled.pdf"),
                    detail = "${marks.values.sumOf { it.size }} items, ${FileUtils.formatSize(size)}",
                    uris = listOf(dest.toString()), mime = "application/pdf", time = System.currentTimeMillis()
                ))
            } else {
                FileUtils.deleteQuietly(context, dest); message = "Couldn't save the PDF."
            }
            saving = false
        }
    }

    val items = marks[cur].orEmpty()
    val asp = page?.let { it.width / it.height.toFloat() } ?: 0.7f
    fun fieldFill(f: FieldBox, t: String) {
        val s = minOf(f.h / asp * 0.62f, f.w / (0.55f * t.length.coerceAtLeast(1)), 0.08f)
        marks[cur] = marks[cur].orEmpty().filterNot {
            it.kind == FormKind.TEXT && it.x in (f.x - 0.01f)..(f.x + f.w) && it.y in (f.y - 0.02f)..(f.y + f.h)
        }
        add(FormItem(FormKind.TEXT, f.x + 0.004f, (f.y + (f.h - s * 1.25f * asp) / 2).coerceAtLeast(0f), s, t, color))
    }
    fun fieldTap(q: PointF) {
        val f = fields.firstOrNull { it.page == cur && q.x in it.x..(it.x + it.w) && q.y in it.y..(it.y + it.h) } ?: return
        if (f.checkbox) {
            val s = minOf(f.w, f.h / asp) * 0.9f
            val at = marks[cur].orEmpty()
            val ex = at.indexOfFirst {
                it.kind == FormKind.CHECK && it.x in (f.x - 0.01f)..(f.x + f.w) && it.y in (f.y - 0.01f)..(f.y + f.h)
            }
            marks[cur] = if (ex >= 0) at.filterIndexed { i, _ -> i != ex }
            else at + FormItem(FormKind.CHECK, f.x + (f.w - s) / 2, f.y + (f.h - s * asp) / 2, s, "", color)
        } else {
            val v = quick
            if (v != null) fieldFill(f, v) else { fieldAt = f; dlg = 3 }
        }
    }
    val hint = MaterialTheme.colorScheme.onSurfaceVariant
    DisposableEffect(Unit) { onDispose { src?.delete() } }

    ToolScaffold("PDF Form Filler", onBack, actions = {
        IconButton(onClick = { showHistory = !showHistory }) { Icon(painterResource(R.drawable.ic_history), "History") }
    }) {
        if (showHistory) {
            FileHistoryPanel(
                entries = history, iconRes = R.drawable.ic_pdf_file, modifier = Modifier.weight(1f),
                onOpen = { e -> FileUtils.open(context, Uri.parse(e.uris.first()), e.mime) },
                onShare = { e -> FileUtils.share(context, e.uris.map { Uri.parse(it) }, e.mime) },
                onDelete = { e -> history = ActivityLog.remove(prefs, e) },
                onClear = { ActivityLog.clear(prefs, "formfill"); history = emptyList() }
            )
        } else if (src == null) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ActionButton("Choose PDF form", R.drawable.ic_open, Modifier.fillMaxWidth()) { picker.launch(arrayOf("application/pdf")) }
                Text("Tap on the page to type text, add the date, tick boxes and insert your signature. Your original file is never changed. The saved copy is flattened, so its text can't be selected.", color = hint)
                message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        } else Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("$name  ·  page ${cur + 1} of $pages", fontWeight = FontWeight.SemiBold, maxLines = 1)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FormTool.entries.forEach { t -> Pill(t.label, tool == t) { tool = t } }
                Pill("New signature", false) { signAt = null; showPad = true }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FormInk.forEach { c ->
                    Box(Modifier.size(30.dp).clip(CircleShape).background(Color(c))
                        .border(if (c == color) 3.dp else 1.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                        .clickable {
                            color = c
                            if (sel in items.indices) marks[cur] = items.mapIndexed { i, a -> if (i == sel) a.copy(color = c) else a }
                        })
                }
                Spacer(Modifier.weight(1f))
                listOf(1f, 2f, 3f).forEach { z -> Pill("${z.toInt()}x", zoom == z) { zoom = z } }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Name", "Email", "Phone", "Address").forEachIndexed { i, l ->
                    if (prof[i].isNotBlank()) Pill(l, quick == prof[i]) {
                        quick = if (quick == prof[i]) null else prof[i]
                        if (quick != null && tool != FormTool.FIELDS && tool != FormTool.TEXT)
                            tool = if (fields.isEmpty()) FormTool.TEXT else FormTool.FIELDS
                    }
                }
                Pill("Quick fill details", false) { profDlg = true }
            }
            if (tool == FormTool.FIELDS) Text(
                if (fields.isEmpty()) "No fillable fields found in this PDF. Use Text, Date or Tick instead."
                else "${fields.count { it.page == cur }} fields on this page (${fields.size} in total). Tap one to fill it.",
                style = MaterialTheme.typography.bodySmall, color = hint
            )
            Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                val bmp = page
                if (bmp == null) CircularProgressIndicator(Modifier.align(Alignment.Center))
                else BoxWithConstraints(Modifier.fillMaxSize()) {
                    val w = maxWidth * zoom
                    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState())) {
                        Box(Modifier.width(w).aspectRatio(asp)) {
                            Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize())
                            Canvas(Modifier.fillMaxSize()
                                .then(if (tool == FormTool.PAN) Modifier else Modifier.pointerInput(tool, cur, sig, color) {
                                    detectTapGestures { o ->
                                        val q = nrm(o, size)
                                        when (tool) {
                                            FormTool.EDIT -> { sel = FormDraw.hit(marks[cur].orEmpty(), q, size.width.toFloat(), size.height.toFloat(), sig) }
                                            FormTool.TEXT -> { val v = quick; if (v != null) add(FormDraw.place(FormKind.TEXT, q, asp, sig, v, color)) else { textAt = q; dlg = 1 } }
                                            FormTool.FIELDS -> fieldTap(q)
                                            FormTool.DATE -> add(FormDraw.place(FormKind.TEXT, q, asp, sig, today, color))
                                            FormTool.TICK -> add(FormDraw.place(FormKind.CHECK, q, asp, sig, "", color))
                                            FormTool.CROSS -> add(FormDraw.place(FormKind.CROSS, q, asp, sig, "", color))
                                            FormTool.SIGN -> {
                                                if (sig == null) { signAt = q; showPad = true }
                                                else add(FormDraw.place(FormKind.SIGN, q, asp, sig, "", color))
                                            }
                                            else -> {}
                                        }
                                    }
                                })
                                .then(if (tool != FormTool.EDIT) Modifier else Modifier.pointerInput(cur, sig) {
                                    detectDragGestures(
                                        onDragStart = { o -> sel = FormDraw.hit(marks[cur].orEmpty(), nrm(o, size), size.width.toFloat(), size.height.toFloat(), sig) },
                                        onDrag = { ch, d ->
                                            ch.consume()
                                            val l = marks[cur].orEmpty()
                                            if (sel in l.indices) marks[cur] = l.mapIndexed { i, a ->
                                                if (i == sel) a.copy(x = a.x + d.x / size.width, y = a.y + d.y / size.height) else a
                                            }
                                        }
                                    )
                                })
                            ) {
                                if (tool == FormTool.FIELDS) fields.filter { it.page == cur }.forEach { f ->
                                    val tl = Offset(f.x * size.width, f.y * size.height)
                                    val sz = Size(f.w * size.width, f.h * size.height)
                                    drawRect(Color(0x331E88E5), tl, sz)
                                    drawRect(Color(0xFF1E88E5), tl, sz, style = Stroke(2f))
                                }
                                drawIntoCanvas { c ->
                                    FormDraw.all(c.nativeCanvas, items, size.width, size.height, sig, if (tool == FormTool.PAN) -1 else sel)
                                }
                            }
                        }
                    }
                }
            }
            val a = items.getOrNull(sel)
            if (a != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Slider(
                    a.size, { v -> marks[cur] = items.mapIndexed { i, x -> if (i == sel) x.copy(size = v) else x } },
                    Modifier.weight(1f), valueRange = FormDraw.range(a.kind)
                )
                if (a.kind == FormKind.TEXT) Pill("Edit text", false) { dlg = 2 }
                Pill("Delete", false) { marks[cur] = items.filterIndexed { i, _ -> i != sel }; sel = -1 }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("‹ Prev", false, cur > 0) { cur-- }
                Pill("Next ›", false, cur < pages - 1) { cur++ }
                Pill("Undo", false, items.isNotEmpty()) { marks[cur] = items.dropLast(1); sel = -1 }
                Pill("Duplicate", false, a != null) {
                    a?.let { add(it.copy(x = (it.x + 0.02f).coerceAtMost(0.9f), y = (it.y + 0.03f).coerceAtMost(0.95f))) }
                }
                Pill("All pages", false, a != null) {
                    a?.let { x -> for (p in 0 until pages) if (p != cur) marks[p] = marks[p].orEmpty() + x }
                }
                Pill("Small", quality == 1.2f) { quality = 1.2f }
                Pill("Standard", quality == 2f) { quality = 2f }
                Pill("Sharp", quality == 2.5f) { quality = 2.5f }
            }
            if (saving) LinearProgressIndicator(Modifier.fillMaxWidth())
            message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            saved?.let { s ->
                ResultCard("Saved", FileUtils.formatSize(s.bytes), null,
                    { FileUtils.open(context, s.uri, s.mime) }, { FileUtils.share(context, listOf(s.uri), s.mime) })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton("Save PDF", R.drawable.ic_download, Modifier.weight(1f), enabled = !saving) {
                    saver.launch(PdfTools.safeName(name.substringBeforeLast('.'), "form") + "_filled.pdf")
                }
                ActionButton("Open another", R.drawable.ic_open, Modifier.weight(1f), enabled = !saving, filled = false) {
                    picker.launch(arrayOf("application/pdf"))
                }
            }
        }
    }

    if (dlg != 0) {
        var text by remember(dlg) { mutableStateOf(if (dlg == 2) items.getOrNull(sel)?.text.orEmpty() else "") }
        AlertDialog(
            onDismissRequest = { dlg = 0 },
            title = { Text(if (dlg == 2) "Edit text" else "Add text") },
            text = { OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), placeholder = { Text("Type here") }, singleLine = true) },
            confirmButton = {
                TextButton(enabled = text.isNotBlank(), onClick = {
                    if (dlg == 2) marks[cur] = items.mapIndexed { i, x -> if (i == sel) x.copy(text = text) else x }
                    else if (dlg == 3) fieldAt?.let { fieldFill(it, text) } else textAt?.let { add(FormDraw.place(FormKind.TEXT, it, asp, sig, text, color)) }
                    dlg = 0
                }) { Text("Done") }
            },
            dismissButton = { TextButton(onClick = { dlg = 0 }) { Text("Cancel") } }
        )
    }

    if (profDlg) {
        var d by remember { mutableStateOf(prof) }
        AlertDialog(
            onDismissRequest = { profDlg = false },
            title = { Text("Your quick-fill details") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Name", "Email", "Phone", "Address").forEachIndexed { i, l ->
                        OutlinedTextField(d[i], { v -> d = d.toMutableList().also { it[i] = v } }, Modifier.fillMaxWidth(), label = { Text(l) }, singleLine = true)
                    }
                    Text("Saved only on this phone.", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    prof = d; quick = null
                    val ed = prefs.edit()
                    listOf("name", "email", "phone", "addr").forEachIndexed { i, k -> ed.putString("ff_$k", d[i]) }
                    ed.apply()
                    profDlg = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { profDlg = false }) { Text("Cancel") } }
        )
    }

    if (showPad) SignPad { strokes ->
        showPad = false
        if (strokes != null) {
            val b = signBitmap(strokes)
            sig = b
            scope.launch(Dispatchers.IO) {
                try { sigFile.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } } catch (e: Exception) {}
            }
            signAt?.let { add(FormDraw.place(FormKind.SIGN, it, asp, b, "", color)) }
        }
        signAt = null
    }
}
