package com.nexivo.allinone

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.min

@Composable
fun FlowchartScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var open by remember { mutableStateOf<Flowchart?>(null) }
    var charts by remember { mutableStateOf(FlowStore.list(context)) }
    var ask by remember { mutableStateOf<Flowchart?>(null) }
    var typing by remember { mutableStateOf(false) }
    BackHandler(enabled = open == null) { onBack() }
    val c = open
    if (c != null) {
        FlowEditor(c) { FlowStore.save(context, it); charts = FlowStore.list(context); open = null }
    } else {
        ToolScaffold("Flowchart Maker", onBack) {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    ActionButton("New blank flowchart", R.drawable.ic_add, Modifier.fillMaxWidth()) {
                        val start = FlowNode(1, NodeKind.TERMINAL, "Start", 0f, 0f, 140f, 56f, FlowPalette.forKind(NodeKind.TERMINAL))
                        open = Flowchart(newFlowId(), "Untitled flowchart", listOf(start), emptyList(), 2)
                    }
                }
                item {
                    ActionButton("Type steps, get a flowchart", R.drawable.ic_magic, Modifier.fillMaxWidth()) { typing = true }
                }
                item {
                    Text("Start from a template", style = MaterialTheme.typography.titleSmall)
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FlowTemplates.names.forEachIndexed { i, n -> Pill(n, false) { open = FlowTemplates.create(i) } }
                    }
                }
                item { Text("My flowcharts", style = MaterialTheme.typography.titleSmall) }
                if (charts.isEmpty()) item { Text("Nothing yet. Charts save automatically.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(charts, key = { it.id }) { ch ->
                    Card(Modifier.fillMaxWidth().clickable { open = ch }) {
                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Thumb(ch)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(ch.name, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                Text("${ch.nodes.size} blocks · ${ch.edges.size} arrows", style = MaterialTheme.typography.bodySmall)
                            }
                            IconButton(onClick = { ask = ch }) { Icon(painterResource(R.drawable.ic_trash), "Delete") }
                        }
                    }
                }
            }
        }
    }
    if (typing) {
        var src by remember { mutableStateOf("Start\nInput number n\nn mod 2 = 0? | 5\nPrint Even | 6\nPrint Odd\nEnd") }
        AlertDialog(
            onDismissRequest = { typing = false }, title = { Text("Type your steps") },
            text = {
                Column {
                    OutlinedTextField(src, { src = it }, Modifier.fillMaxWidth(), minLines = 6)
                    Text("One block per line. End a question with ?  Use | 5 to jump to line 5 (for a question, that is the No arrow).", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                }
            },
            confirmButton = { TextButton({ if (src.isNotBlank()) { open = flowFromText("My flowchart", src); typing = false } }) { Text("Create") } },
            dismissButton = { TextButton({ typing = false }) { Text("Cancel") } }
        )
    }
    ask?.let { d ->
        AlertDialog(onDismissRequest = { ask = null }, title = { Text("Delete \"${d.name}\"?") },
            confirmButton = { TextButton({ FlowStore.delete(context, d.id); charts = FlowStore.list(context); ask = null }) { Text("Delete") } },
            dismissButton = { TextButton({ ask = null }) { Text("Cancel") } })
    }
}

@Composable
private fun Thumb(c: Flowchart) {
    Canvas(Modifier.size(96.dp, 68.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFFF1F5F9))) {
        val b = FlowRender.bounds(c)
        val k = min(size.width / (b.width() + 30f), size.height / (b.height() + 30f))
        drawIntoCanvas {
            val n = it.nativeCanvas
            n.save(); n.translate(size.width / 2 - b.centerX() * k, size.height / 2 - b.centerY() * k); n.scale(k, k)
            FlowRender.draw(n, c); n.restore()
        }
    }
}

private class FlowState(initial: Flowchart) {
    var chart by mutableStateOf(initial)
    var undo by mutableStateOf<List<Flowchart>>(emptyList())
    var redo by mutableStateOf<List<Flowchart>>(emptyList())
    var sel by mutableStateOf<Long?>(null)
    var selEdge by mutableStateOf<Long?>(null)
    var link by mutableStateOf<Long?>(null)
    var zoom by mutableFloatStateOf(1f)
    var pan by mutableStateOf(Offset.Zero)
    var view by mutableStateOf(IntSize.Zero)

    fun push() { undo = (undo + chart).takeLast(60); redo = emptyList() }
    fun commit(c: Flowchart) { push(); chart = c }
    fun undoLast() {
        if (undo.isEmpty()) return
        redo = redo + chart
        chart = undo.last(); undo = undo.dropLast(1); sel = null; selEdge = null
    }
    fun redoLast() {
        if (redo.isEmpty()) return
        undo = undo + chart
        chart = redo.last(); redo = redo.dropLast(1); sel = null; selEdge = null
    }
    fun dup(id: Long) {
        val n = chart.nodes.firstOrNull { it.id == id } ?: return
        commit(chart.copy(nodes = chart.nodes + n.copy(id = chart.nextId, x = n.x + 40f, y = n.y + 40f), nextId = chart.nextId + 1))
        sel = chart.nextId - 1
    }
    fun fit(c: Flowchart = chart) {
        if (view.width == 0) return
        val b = FlowRender.bounds(c)
        zoom = min(view.width / (b.width() + 120f), view.height / (b.height() + 120f)).coerceIn(0.2f, 1.4f)
        pan = Offset(view.width / 2f - b.centerX() * zoom, view.height / 2f - b.centerY() * zoom)
    }
    private fun yesNo(from: Long): String =
        if (chart.nodes.firstOrNull { it.id == from }?.kind != NodeKind.DECISION) ""
        else when (chart.edges.count { it.from == from }) { 0 -> "Yes"; 1 -> "No"; else -> "" }

    fun connect(a: Long, b: Long) {
        if (a == b || chart.edges.any { it.from == a && it.to == b }) return
        commit(chart.copy(edges = chart.edges + FlowEdge(chart.nextId, a, b, yesNo(a)), nextId = chart.nextId + 1))
        sel = b; selEdge = null
    }
    fun add(kind: NodeKind) {
        val id = chart.nextId
        val p = chart.nodes.firstOrNull { it.id == sel }
        val x = p?.x ?: ((view.width / 2f - pan.x) / zoom)
        val y = if (p != null) p.y + p.h / 2 + 80f + kind.defH / 2 else (view.height / 2f - pan.y) / zoom
        val node = FlowNode(id, kind, kind.label, x, y, kind.defW, kind.defH, FlowPalette.forKind(kind))
        var next = chart.copy(nodes = chart.nodes + node, nextId = id + 1)
        if (p != null && kind != NodeKind.NOTE)
            next = next.copy(edges = next.edges + FlowEdge(next.nextId, p.id, id, yesNo(p.id)), nextId = next.nextId + 1)
        commit(next); sel = id; selEdge = null
    }
    fun edit(id: Long, f: (FlowNode) -> FlowNode) =
        commit(chart.copy(nodes = chart.nodes.map { if (it.id == id) f(it) else it }))
    fun editEdge(id: Long, f: (FlowEdge) -> FlowEdge) =
        commit(chart.copy(edges = chart.edges.map { if (it.id == id) f(it) else it }))
    fun remove(id: Long) {
        commit(chart.copy(nodes = chart.nodes.filterNot { it.id == id }, edges = chart.edges.filterNot { it.from == id || it.to == id }))
        sel = null
    }
    fun move(id: Long, d: Offset) {
        chart = chart.copy(nodes = chart.nodes.map { if (it.id == id) it.copy(x = it.x + d.x, y = it.y + d.y) else it })
    }
    /** Returns true when an already-selected block was tapped (open its editor). */
    fun tap(w: Offset, hit: FlowNode?): Boolean {
        val from = link
        if (from != null) { if (hit != null) connect(from, hit.id); link = null; return false }
        if (hit != null) { val again = hit.id == sel; sel = hit.id; selEdge = null; return again }
        selEdge = FlowRender.hitEdge(chart, w.x, w.y, 16f / zoom)?.id; sel = null
        return false
    }
}

@Composable
private fun FlowCanvas(s: FlowState, dark: Boolean, grid: Color, onEdit: () -> Unit) {
    Canvas(
        Modifier.fillMaxSize().onSizeChanged { s.view = it }.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val w0 = Offset((down.position.x - s.pan.x) / s.zoom, (down.position.y - s.pan.y) / s.zoom)
                val hit = FlowRender.hitNode(s.chart, w0.x, w0.y)
                var moved = false
                var multi = false
                var drag = false
                var last = down.position
                while (true) {
                    val ev = awaitPointerEvent()
                    val held = ev.changes.filter { it.pressed }
                    if (held.isEmpty()) break
                    if (held.size > 1) {
                        multi = true
                        val c = ev.calculateCentroid()
                        val z = (s.zoom * ev.calculateZoom()).coerceIn(0.2f, 4f)
                        s.pan = c - (c - s.pan) * (z / s.zoom) + ev.calculatePan()
                        s.zoom = z
                    } else if (!multi) {
                        val ch = held.first()
                        if (ch.positionChanged()) {
                            val d = ch.position - last
                            if (!moved && (ch.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                moved = true
                                if (hit != null && s.link == null) { drag = true; s.push(); s.sel = hit.id; s.selEdge = null }
                            }
                            if (moved) { if (drag && hit != null) s.move(hit.id, d / s.zoom) else s.pan += d }
                            last = ch.position
                        }
                    }
                    ev.changes.forEach { it.consume() }
                }
                if (!moved && !multi && s.tap(w0, hit)) onEdit()
            }
        }
    ) {
        if (s.zoom > 0.45f) {
            val g = 32f * s.zoom
            var x = ((s.pan.x % g) + g) % g
            while (x < size.width) {
                var y = ((s.pan.y % g) + g) % g
                while (y < size.height) { drawCircle(grid, 1.6f, Offset(x, y)); y += g }
                x += g
            }
        }
        drawIntoCanvas {
            val n = it.nativeCanvas
            n.save(); n.translate(s.pan.x, s.pan.y); n.scale(s.zoom, s.zoom)
            FlowRender.draw(n, s.chart, dark, s.sel, s.selEdge, s.link)
            n.restore()
        }
    }
}

@Composable
private fun EditDialogs(s: FlowState, dialog: Int, close: () -> Unit) {
    val node = s.chart.nodes.firstOrNull { it.id == s.sel }
    val edge = s.chart.edges.firstOrNull { it.id == s.selEdge }
    if (dialog == 1 && node != null) {
        var text by remember(node.id) { mutableStateOf(node.text) }
        var color by remember(node.id) { mutableIntStateOf(node.color) }
        AlertDialog(
            onDismissRequest = close, title = { Text("Edit block") },
            text = {
                Column {
                    OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text("Text") })
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FlowPalette.colors.forEach { c ->
                            Box(Modifier.size(32.dp).clip(CircleShape).background(Color(c))
                                .border(if (c == color) 3.dp else 1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                .clickable { color = c })
                        }
                    }
                }
            },
            confirmButton = { TextButton({ s.edit(node.id) { it.copy(text = text.trim(), color = color) }; close() }) { Text("Done") } },
            dismissButton = { TextButton(close) { Text("Cancel") } }
        )
    }
    if (dialog == 2 && edge != null) {
        var label by remember(edge.id) { mutableStateOf(edge.label) }
        AlertDialog(
            onDismissRequest = close, title = { Text("Arrow label") },
            text = { OutlinedTextField(label, { label = it }, Modifier.fillMaxWidth(), singleLine = true) },
            confirmButton = { TextButton({ s.editEdge(edge.id) { it.copy(label = label.trim()) }; close() }) { Text("Done") } },
            dismissButton = { TextButton(close) { Text("Cancel") } }
        )
    }
    if (dialog == 3) {
        var name by remember { mutableStateOf(s.chart.name) }
        AlertDialog(
            onDismissRequest = close, title = { Text("Rename flowchart") },
            text = { OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true) },
            confirmButton = { TextButton({ if (name.isNotBlank()) s.commit(s.chart.copy(name = name.trim())); close() }) { Text("Done") } },
            dismissButton = { TextButton(close) { Text("Cancel") } }
        )
    }
}

@Composable
private fun FlowEditor(initial: Flowchart, onClose: (Flowchart) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dark = isSystemInDarkTheme()
    val s = remember { FlowState(initial) }
    var dialog by remember { mutableIntStateOf(0) }
    var saved by remember { mutableStateOf<SavedFile?>(null) }
    BackHandler { onClose(s.chart) }
    LaunchedEffect(s.chart) {
        val snap = s.chart
        delay(700)
        withContext(Dispatchers.IO) { runCatching { FlowStore.save(context, snap) } }
    }
    val pdfOut = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { u ->
        if (u != null) {
            val snap = s.chart
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching { context.contentResolver.openOutputStream(u)!!.use { FlowRender.exportPdf(snap, it) } }.isSuccess
                }
                FileUtils.toast(context, if (ok) "PDF saved" else "Couldn't save the PDF")
            }
        }
    }
    LaunchedEffect(s.view) { if (s.view.width > 0 && s.zoom == 1f && s.pan == Offset.Zero) s.fit() }

    fun export() {
        val snap = s.chart
        scope.launch {
            val uri = withContext(Dispatchers.IO) {
                runCatching {
                    val bmp = FlowRender.exportBitmap(snap)
                    val u = PdfTools.saveToGallery(context, bmp, "Flowcharts", PdfTools.safeName(snap.name, "flowchart") + ".png", ExportFormat.PNG, 100)
                    bmp.recycle()
                    u
                }.getOrNull()
            }
            if (uri != null) saved = SavedFile(uri, "image/png", 1, 0L) else FileUtils.toast(context, "Couldn't save the image")
        }
    }
    val node = s.chart.nodes.firstOrNull { it.id == s.sel }
    val edge = s.chart.edges.firstOrNull { it.id == s.selEdge }
    val grid = if (dark) Color(0x33FFFFFF) else Color(0x22000000)
    val hint = MaterialTheme.colorScheme.onSurfaceVariant

    ToolScaffold(s.chart.name, { onClose(s.chart) }) {
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            IconPill("Undo", R.drawable.ic_undo, enabled = s.undo.isNotEmpty()) { s.undoLast() }
            Pill("Redo", false, s.redo.isNotEmpty()) { s.redoLast() }
            IconPill("Fit", R.drawable.ic_fit) { s.fit() }
            IconPill("Auto-layout", R.drawable.ic_magic) { val n = autoLayout(s.chart); s.commit(n); s.fit(n) }
            IconPill("Rename", R.drawable.ic_edit) { dialog = 3 }
            IconPill("Save image", R.drawable.ic_download) { export() }
            IconPill("Save PDF", R.drawable.ic_download) { pdfOut.launch(PdfTools.safeName(s.chart.name, "flowchart") + ".pdf") }
        }
        saved?.let { f ->
            ResultCard("Saved to gallery", "Pictures / All in One / Flowcharts", null,
                { FileUtils.open(context, f.uri, f.mime) }, { FileUtils.share(context, listOf(f.uri), f.mime) })
            Spacer(Modifier.height(6.dp))
        }
        Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (dark) Color(0xFF0F172A) else Color(0xFFF8FAFC))) {
            FlowCanvas(s, dark, grid) { dialog = 1 }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (s.link != null) {
                Text("Tap the block to connect to…", Modifier.padding(vertical = 8.dp))
                Pill("Cancel", false) { s.link = null }
            } else if (node != null) {
                IconPill("Edit", R.drawable.ic_edit) { dialog = 1 }
                IconPill("Connect", R.drawable.ic_link) { s.link = node.id }
                Pill("Duplicate", false) { s.dup(node.id) }
                IconPill("Delete", R.drawable.ic_trash) { s.remove(node.id) }
            } else if (edge != null) {
                IconPill("Label", R.drawable.ic_label) { dialog = 2 }
                IconPill(if (edge.dashed) "Solid" else "Dashed", R.drawable.ic_dash) { s.editEdge(edge.id) { it.copy(dashed = !it.dashed) } }
                IconPill("Delete", R.drawable.ic_trash) { s.commit(s.chart.copy(edges = s.chart.edges.filterNot { it.id == edge.id })); s.selEdge = null }
            } else {
                Text("Tap a block. Drag to move, pinch to zoom.", style = MaterialTheme.typography.bodySmall, color = hint, modifier = Modifier.padding(vertical = 8.dp))
            }
        }
        Text(if (node != null) "Add a block after the selected one" else "Add a block", style = MaterialTheme.typography.labelMedium, color = hint)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            NodeKind.entries.forEach { k -> Pill(k.label, false) { s.add(k) } }
        }
    }
    EditDialogs(s, dialog) { dialog = 0 }
}
