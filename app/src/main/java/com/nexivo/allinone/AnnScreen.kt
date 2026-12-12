package com.nexivo.allinone

import android.content.Context
import android.graphics.Bitmap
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class AnnTool(val label: String) {
    MOVE("Move"), HIGHLIGHT("Highlight"), UNDERLINE("Underline"), DRAW("Draw"), NOTE("Comment"), ERASE("Erase")
}

private val AnnColors = listOf(0xFFFFEB3B, 0xFF66BB6A, 0xFFF06292, 0xFF42A5F5, 0xFFE53935).map { it.toInt() }

@Composable
fun AnnotatorScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("allinone", Context.MODE_PRIVATE) }
    var history by remember { mutableStateOf(ActivityLog.load(prefs, "annotator")) }
    var showHistory by remember { mutableStateOf(false) }
    var src by remember { mutableStateOf<File?>(null) }
    var name by remember { mutableStateOf("") }
    var pages by remember { mutableIntStateOf(0) }
    var cur by remember { mutableIntStateOf(0) }
    var page by remember { mutableStateOf<Bitmap?>(null) }
    var tool by remember { mutableStateOf(AnnTool.HIGHLIGHT) }
    var color by remember { mutableIntStateOf(AnnColors[0]) }
    var zoom by remember { mutableFloatStateOf(1f) }
    val marks = remember { mutableStateMapOf<Int, List<AnnItem>>() }
    var live by remember { mutableStateOf<AnnItem?>(null) }
    var noteAt by remember { mutableStateOf<PointF?>(null) }
    var saving by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf<SavedFile?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) scope.launch {
            val f = File(context.cacheDir, "ann_${System.nanoTime()}.pdf")
            val n = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openInputStream(u)!!.use { i -> f.outputStream().use { i.copyTo(it) } }
                    ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { fd -> PdfRenderer(fd).use { it.pageCount } }
                } catch (e: Exception) { 0 }
            }
            if (n > 0) {
                src?.delete(); src = f; pages = n; cur = 0; page = null
                marks.clear(); saved = null; message = null
                name = FileUtils.displayName(context, u, "document.pdf")
            } else {
                f.delete(); message = "Couldn't open this PDF. It may be password protected."
            }
        }
    }

    LaunchedEffect(src, cur) {
        val f = src ?: return@LaunchedEffect
        val index = cur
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
                    context.contentResolver.openOutputStream(dest, "wt")!!.buffered().use { AnnExport.save(f, marks, it) }
                    true
                } catch (e: Throwable) { false }
            }
            if (ok) {
                val size = FileUtils.sizeOf(context, dest)
                FileUtils.keepAccess(context, dest)
                saved = SavedFile(dest, "application/pdf", 1, size)
                history = ActivityLog.add(prefs, LogEntry(
                    tool = "annotator", title = FileUtils.displayName(context, dest, "annotated.pdf"),
                    detail = "${marks.values.sumOf { it.size }} annotations, ${FileUtils.formatSize(size)}",
                    uris = listOf(dest.toString()), mime = "application/pdf", time = System.currentTimeMillis()
                ))
            } else {
                FileUtils.deleteQuietly(context, dest); message = "Couldn't save the PDF."
            }
            saving = false
        }
    }

    val items = marks[cur].orEmpty()
    val before = (0 until cur).sumOf { p -> marks[p].orEmpty().count { it.kind == AnnKind.NOTE } }
    val hint = MaterialTheme.colorScheme.onSurfaceVariant
    DisposableEffect(Unit) { onDispose { src?.delete() } }

    ToolScaffold("PDF Annotator", onBack, actions = {
        IconButton(onClick = { showHistory = !showHistory }) { Icon(painterResource(R.drawable.ic_history), "History") }
    }) {
        if (showHistory) {
            FileHistoryPanel(
                entries = history, iconRes = R.drawable.ic_pdf_file, modifier = Modifier.weight(1f),
                onOpen = { e -> FileUtils.open(context, Uri.parse(e.uris.first()), e.mime) },
                onShare = { e -> FileUtils.share(context, e.uris.map { Uri.parse(it) }, e.mime) },
                onDelete = { e -> history = ActivityLog.remove(prefs, e) },
                onClear = { ActivityLog.clear(prefs, "annotator"); history = emptyList() }
            )
        } else if (src == null) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ActionButton("Choose PDF", R.drawable.ic_open, Modifier.fillMaxWidth()) { picker.launch(arrayOf("application/pdf")) }
                Text("Highlight, underline, draw and add numbered comments. Your original file is never changed. The saved copy is flattened, so its text can't be selected.", color = hint)
                message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        } else Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("$name  ·  page ${cur + 1} of $pages", fontWeight = FontWeight.SemiBold, maxLines = 1)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AnnTool.entries.forEach { t -> Pill(t.label, tool == t) { tool = t } }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AnnColors.forEach { c ->
                    Box(Modifier.size(30.dp).clip(CircleShape).background(Color(c))
                        .border(if (c == color) 3.dp else 1.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                        .clickable { color = c })
                }
                Spacer(Modifier.weight(1f))
                listOf(1f, 2f, 3f).forEach { z -> Pill("${z.toInt()}x", zoom == z) { zoom = z } }
            }
            Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                val bmp = page
                if (bmp == null) CircularProgressIndicator(Modifier.align(Alignment.Center))
                else BoxWithConstraints(Modifier.fillMaxSize()) {
                    val w = maxWidth * zoom
                    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState())) {
                        Box(Modifier.width(w).aspectRatio(bmp.width / bmp.height.toFloat())) {
                            Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize())
                            Canvas(Modifier.fillMaxSize().then(if (tool == AnnTool.MOVE) Modifier else Modifier.pointerInput(tool, color, cur) {
                                val norm = { o: Offset -> PointF((o.x / size.width).coerceIn(0f, 1f), (o.y / size.height).coerceIn(0f, 1f)) }
                                if (tool == AnnTool.NOTE || tool == AnnTool.ERASE) detectTapGestures { o ->
                                    val q = norm(o)
                                    if (tool == AnnTool.NOTE) noteAt = q
                                    else marks[cur].orEmpty().lastOrNull { AnnDraw.hit(it, q) }?.let { h -> marks[cur] = marks[cur].orEmpty() - h }
                                } else detectDragGestures(
                                    onDragStart = { o -> live = AnnItem(AnnKind.valueOf(tool.name), color, listOf(norm(o))) },
                                    onDrag = { ch, _ -> ch.consume(); live = live?.let { AnnItem(it.kind, it.color, it.pts + norm(ch.position)) } },
                                    onDragEnd = {
                                        live?.let { a ->
                                            if (a.pts.size > 2) marks[cur] = marks[cur].orEmpty() +
                                                (if (a.kind == AnnKind.DRAW) a else AnnItem(a.kind, a.color, listOf(a.pts.first(), a.pts.last())))
                                        }
                                        live = null
                                    },
                                    onDragCancel = { live = null }
                                )
                            })) {
                                drawIntoCanvas { c -> AnnDraw.all(c.nativeCanvas, items + listOfNotNull(live), size.width, size.height, before + 1) }
                            }
                        }
                    }
                }
            }
            val cm = items.filter { it.kind == AnnKind.NOTE }
            if (cm.isNotEmpty()) Text(
                cm.mapIndexed { i, a -> "${before + i + 1}. ${a.text}" }.joinToString("   "),
                style = MaterialTheme.typography.bodySmall, color = hint, maxLines = 2
            )
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("‹ Prev", false, cur > 0) { cur-- }
                Pill("Next ›", false, cur < pages - 1) { cur++ }
                Pill("Undo", false, items.isNotEmpty()) { marks[cur] = items.dropLast(1) }
                Pill("Clear page", false, items.isNotEmpty()) { marks[cur] = emptyList() }
            }
            if (saving) LinearProgressIndicator(Modifier.fillMaxWidth())
            message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            saved?.let { s ->
                ResultCard("Saved", FileUtils.formatSize(s.bytes), null,
                    { FileUtils.open(context, s.uri, s.mime) }, { FileUtils.share(context, listOf(s.uri), s.mime) })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton("Save PDF", R.drawable.ic_download, Modifier.weight(1f), enabled = !saving) {
                    saver.launch(PdfTools.safeName(name.substringBeforeLast('.'), "document") + "_annotated.pdf")
                }
                ActionButton("Open another", R.drawable.ic_open, Modifier.weight(1f), enabled = !saving, filled = false) {
                    picker.launch(arrayOf("application/pdf"))
                }
            }
        }
    }

    noteAt?.let { q ->
        var text by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { noteAt = null },
            title = { Text("Add comment") },
            text = { OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), placeholder = { Text("Type your comment") }) },
            confirmButton = {
                TextButton(enabled = text.isNotBlank(), onClick = {
                    marks[cur] = marks[cur].orEmpty() + AnnItem(AnnKind.NOTE, color, listOf(q), text.trim())
                    noteAt = null
                }) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { noteAt = null }) { Text("Cancel") } }
        )
    }
}
