package com.nexivo.allinone

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import java.io.OutputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import org.json.JSONArray
import org.json.JSONObject

private data class MmNode(
    val id: Int, val text: String, val parent: Int,
    val x: Float, val y: Float, val color: Int, val collapsed: Boolean = false
)

private val mmColors = listOf(
    0xFF1E88E5.toInt(), 0xFFE53935.toInt(), 0xFF43A047.toInt(), 0xFFFB8C00.toInt(),
    0xFF8E24AA.toInt(), 0xFF00897B.toInt(), 0xFFD81B60.toInt(), 0xFF546E7A.toInt()
)
private val mmRootColor = 0xFF283593.toInt()
private val mmPaint = Paint(Paint.ANTI_ALIAS_FLAG)

private class MmBox(val lines: List<String>, val w: Float, val h: Float, val size: Float)

private fun mmBox(n: MmNode): MmBox {
    val root = n.parent < 0
    val size = if (root) 38f else 30f
    mmPaint.textSize = size
    mmPaint.typeface = if (root) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    val lines = ArrayList<String>()
    for (para in n.text.split("\n")) {
        var cur = ""
        for (word in para.split(" ")) {
            val t = if (cur.isEmpty()) word else "$cur $word"
            if (cur.isEmpty() || mmPaint.measureText(t) <= 300f) cur = t
            else { lines.add(cur); cur = word }
        }
        lines.add(cur)
    }
    var w = 0f
    for (l in lines) w = maxOf(w, mmPaint.measureText(l))
    return MmBox(lines, w + 44f, lines.size * size * 1.25f + 28f, size)
}

private fun mmHit(n: MmNode, x: Float, y: Float): Boolean {
    val b = mmBox(n)
    return abs(x - n.x) <= b.w / 2 + 8f && abs(y - n.y) <= b.h / 2 + 8f
}

private fun mmHidden(nodes: List<MmNode>): Set<Int> {
    val byId = nodes.associateBy { it.id }
    val hid = HashSet<Int>()
    for (n in nodes) {
        var p = byId[n.parent]
        var guard = 0
        while (p != null && guard++ < 300) {
            if (p.collapsed) { hid.add(n.id); break }
            p = byId[p.parent]
        }
    }
    return hid
}

private fun mmBounds(nodes: List<MmNode>): RectF? {
    val hid = mmHidden(nodes)
    var r: RectF? = null
    for (n in nodes) {
        if (n.id in hid) continue
        val b = mmBox(n)
        val x0 = n.x - b.w / 2
        val y0 = n.y - b.h / 2
        val x1 = n.x + b.w / 2
        val y1 = n.y + b.h / 2
        if (r == null) r = RectF(x0, y0, x1, y1) else r.union(x0, y0, x1, y1)
    }
    return r
}

private fun mmDraw(c: AndroidCanvas, nodes: List<MmNode>, sel: Int) {
    val hid = mmHidden(nodes)
    val byId = nodes.associateBy { it.id }
    val parents = HashSet<Int>()
    for (n in nodes) parents.add(n.parent)

    val ln = Paint(Paint.ANTI_ALIAS_FLAG)
    ln.style = Paint.Style.STROKE
    ln.strokeCap = Paint.Cap.ROUND
    for (n in nodes) {
        if (n.id in hid) continue
        val p = byId[n.parent] ?: continue
        ln.color = n.color
        ln.strokeWidth = if (p.parent < 0) 9f else 5f
        val mx = (p.x + n.x) / 2f
        val path = Path()
        path.moveTo(p.x, p.y)
        path.cubicTo(mx, p.y, mx, n.y, n.x, n.y)
        c.drawPath(path, ln)
    }

    val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    val ring = Paint(Paint.ANTI_ALIAS_FLAG)
    ring.style = Paint.Style.STROKE
    val tp = Paint(Paint.ANTI_ALIAS_FLAG)
    tp.textAlign = Paint.Align.CENTER
    tp.color = android.graphics.Color.WHITE
    for (n in nodes) {
        if (n.id in hid) continue
        val b = mmBox(n)
        val r = RectF(n.x - b.w / 2, n.y - b.h / 2, n.x + b.w / 2, n.y + b.h / 2)
        fill.color = n.color
        c.drawRoundRect(r, 26f, 26f, fill)
        if (n.id == sel) {
            ring.color = 0xFFFFC107.toInt()
            ring.strokeWidth = 7f
            c.drawRoundRect(RectF(r.left - 6f, r.top - 6f, r.right + 6f, r.bottom + 6f), 30f, 30f, ring)
        }
        tp.textSize = b.size
        tp.typeface = if (n.parent < 0) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        val lh = b.size * 1.25f
        val top = n.y - b.lines.size * lh / 2f
        for ((i, l) in b.lines.withIndex()) c.drawText(l, n.x, top + i * lh + b.size * 0.95f, tp)
        if (n.collapsed && n.id in parents) {
            fill.color = 0xFF455A64.toInt()
            c.drawCircle(r.right + 18f, n.y, 16f, fill)
            tp.textSize = 26f
            c.drawText("+", r.right + 18f, n.y + 9f, tp)
        }
    }
}

private fun mmRadial(nodes: List<MmNode>): List<MmNode> {
    val root = nodes.firstOrNull { it.parent < 0 } ?: return nodes
    val kids = nodes.groupBy { it.parent }
    val memo = HashMap<Int, Int>()
    fun leaves(id: Int): Int = memo.getOrPut(id) {
        val k = kids[id]
        if (k.isNullOrEmpty()) 1 else k.sumOf { leaves(it.id) }
    }
    fun dep(id: Int): Int {
        val k = kids[id]
        return if (k.isNullOrEmpty()) 0 else 1 + k.maxOf { dep(it.id) }
    }
    val minR = leaves(root.id) * 115f / (2f * PI.toFloat())
    val sc = maxOf(1f, minR / (340f + maxOf(0, dep(root.id) - 1) * 320f))
    val pos = HashMap<Int, Pair<Float, Float>>()
    pos[root.id] = Pair(0f, 0f)
    fun go(id: Int, a0: Double, a1: Double, depth: Int) {
        val ch = kids[id].orEmpty()
        if (ch.isEmpty()) return
        val sum = ch.sumOf { leaves(it.id) }.toDouble()
        val r = (340f + (depth - 1) * 320f) * sc
        var a = a0
        for (k in ch) {
            val span = (a1 - a0) * leaves(k.id) / sum
            val mid = a + span / 2.0
            pos[k.id] = Pair((cos(mid) * r).toFloat(), (sin(mid) * r).toFloat())
            go(k.id, a, a + span, depth + 1)
            a += span
        }
    }
    go(root.id, 0.0, 2 * PI, 1)
    return nodes.map { val p = pos[it.id]; if (p == null) it else it.copy(x = p.first, y = p.second) }
}

private fun mmTree(nodes: List<MmNode>): List<MmNode> {
    val root = nodes.firstOrNull { it.parent < 0 } ?: return nodes
    val kids = nodes.groupBy { it.parent }
    val pos = HashMap<Int, Pair<Float, Float>>()
    var row = 0f
    fun go(n: MmNode, depth: Int) {
        val ch = kids[n.id].orEmpty()
        if (ch.isEmpty()) {
            pos[n.id] = Pair(depth * 400f, row * 130f)
            row += 1f
        } else {
            for (k in ch) go(k, depth + 1)
            pos[n.id] = Pair(depth * 400f, (pos[ch.first().id]!!.second + pos[ch.last().id]!!.second) / 2f)
        }
    }
    go(root, 0)
    return nodes.map { val p = pos[it.id]; if (p == null) it else it.copy(x = p.first, y = p.second) }
}

private fun mmParse(text: String): List<MmNode> {
    val out = ArrayList<MmNode>()
    val stack = ArrayList<Int>()
    val colorOf = HashMap<Int, Int>()
    var b1 = 0
    for (raw in text.lines()) {
        if (raw.isBlank()) continue
        val ex = raw.replace("\t", "  ")
        val lead = ex.length - ex.trimStart().length
        val t = ex.trim().trimStart('-', '*', '•').trim()
        if (t.isEmpty()) continue
        val d = if (out.isEmpty()) 0 else (lead / 2).coerceIn(1, stack.size)
        while (stack.size > d) stack.removeAt(stack.size - 1)
        val id = out.size
        val parent = if (d == 0) -1 else stack[d - 1]
        val col = when (d) {
            0 -> mmRootColor
            1 -> mmColors[b1++ % mmColors.size]
            else -> colorOf[parent] ?: mmColors[0]
        }
        colorOf[id] = col
        out.add(MmNode(id, t, parent, 0f, 0f, col))
        stack.add(id)
    }
    return out
}

private fun mmOutline(nodes: List<MmNode>): String {
    val kids = nodes.groupBy { it.parent }
    val sb = StringBuilder()
    fun go(n: MmNode, d: Int) {
        sb.append("  ".repeat(d)).append(n.text.replace("\n", " ")).append('\n')
        for (k in kids[n.id].orEmpty()) go(k, d + 1)
    }
    nodes.firstOrNull { it.parent < 0 }?.let { go(it, 0) }
    return sb.toString()
}

private fun mmToJson(nodes: List<MmNode>): String {
    val a = JSONArray()
    for (n in nodes) {
        a.put(
            JSONObject().put("i", n.id).put("t", n.text).put("p", n.parent)
                .put("x", n.x.toDouble()).put("y", n.y.toDouble())
                .put("c", n.color).put("o", n.collapsed)
        )
    }
    return a.toString()
}

private fun mmFromJson(s: String): List<MmNode> = try {
    val a = JSONArray(s)
    val l = ArrayList<MmNode>()
    for (k in 0 until a.length()) {
        val o = a.getJSONObject(k)
        l.add(
            MmNode(
                o.getInt("i"), o.getString("t"), o.getInt("p"),
                o.getDouble("x").toFloat(), o.getDouble("y").toFloat(),
                o.getInt("c"), o.optBoolean("o", false)
            )
        )
    }
    l
} catch (e: Exception) {
    emptyList()
}

private val mmTemplates = listOf(
    "Blank" to "Main topic",
    "Chapter revision" to "Chapter name\n  Key concepts\n    Concept 1\n    Concept 2\n    Concept 3\n  Formulas\n    Formula 1\n    Formula 2\n  Definitions\n  Solved examples\n  Common mistakes\n  Revision checklist",
    "Physics chapter" to "Physics chapter\n  Concepts\n  Laws and formulas\n  Derivations\n  Numericals\n    Easy\n    Medium\n    JEE level\n  Graphs and diagrams\n  Previous year questions",
    "Exam planner" to "Exam goal\n  Physics\n    Syllabus\n    Weak topics\n    Mock tests\n  Chemistry\n    Syllabus\n    Weak topics\n    Mock tests\n  Maths\n    Syllabus\n    Weak topics\n    Mock tests\n  Schedule\n  Resources",
    "Concept map" to "Concept\n  Definition\n  Types\n  Properties\n  Applications\n  Examples\n  Related concepts"
)

private fun mmBitmap(nodes: List<MmNode>, white: Boolean): Bitmap? {
    val r = mmBounds(nodes) ?: return null
    val w0 = r.width() + 120f
    val h0 = r.height() + 120f
    val s = minOf(2f, 5000f / maxOf(w0, h0))
    return try {
        val bmp = Bitmap.createBitmap(
            (w0 * s).toInt().coerceAtLeast(1), (h0 * s).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888
        )
        val c = AndroidCanvas(bmp)
        if (white) c.drawColor(android.graphics.Color.WHITE)
        c.scale(s, s)
        c.translate(60f - r.left, 60f - r.top)
        mmDraw(c, nodes, -1)
        bmp
    } catch (e: Throwable) {
        null
    }
}

private fun mmPdf(nodes: List<MmNode>, out: OutputStream): Boolean {
    val r = mmBounds(nodes) ?: return false
    val w = (r.width() + 120f).toInt().coerceAtLeast(1)
    val h = (r.height() + 120f).toInt().coerceAtLeast(1)
    val doc = PdfDocument()
    val pg = doc.startPage(PdfDocument.PageInfo.Builder(w, h, 1).create())
    pg.canvas.drawColor(android.graphics.Color.WHITE)
    pg.canvas.translate(60f - r.left, 60f - r.top)
    mmDraw(pg.canvas, nodes, -1)
    doc.finishPage(pg)
    doc.writeTo(out)
    doc.close()
    return true
}

@Composable
private fun MmCanvas(
    nodes: List<MmNode>, sel: Int, zoom: Float, off: Offset,
    onSelect: (Int) -> Unit, onDragStart: () -> Unit,
    onMove: (Int, Float, Float) -> Unit, onDragEnd: () -> Unit,
    onView: (Float, Offset) -> Unit
) {
    val nodesS by rememberUpdatedState(nodes)
    val zoomS by rememberUpdatedState(zoom)
    val offS by rememberUpdatedState(off)
    val selectS by rememberUpdatedState(onSelect)
    val startS by rememberUpdatedState(onDragStart)
    val moveS by rememberUpdatedState(onMove)
    val endS by rememberUpdatedState(onDragEnd)
    val viewS by rememberUpdatedState(onView)

    Canvas(
        Modifier.fillMaxSize().pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val wx = (down.position.x - offS.x) / zoomS
                val wy = (down.position.y - offS.y) / zoomS
                val hid = mmHidden(nodesS)
                val hit = nodesS.lastOrNull { it.id !in hid && mmHit(it, wx, wy) }
                var sc = zoomS
                var of = offS
                var moved = false
                var pinched = false
                var started = false
                var dist = 0f
                do {
                    val ev = awaitPointerEvent()
                    val n = ev.changes.count { it.pressed }
                    if (n >= 2) {
                        val z = ev.calculateZoom()
                        val pan = ev.calculatePan()
                        val ctr = ev.calculateCentroid()
                        val ns = (sc * z).coerceIn(0.15f, 4f)
                        val k = ns / sc
                        of = Offset(ctr.x - (ctr.x - of.x) * k + pan.x, ctr.y - (ctr.y - of.y) * k + pan.y)
                        sc = ns
                        pinched = true
                        moved = true
                        viewS(sc, of)
                        ev.changes.forEach { it.consume() }
                    } else if (n == 1) {
                        val pan = ev.calculatePan()
                        dist += pan.getDistance()
                        if (moved || dist > viewConfiguration.touchSlop) {
                            moved = true
                            if (hit != null && !pinched) {
                                if (!started) { started = true; startS() }
                                moveS(hit.id, pan.x / sc, pan.y / sc)
                            } else {
                                of = Offset(of.x + pan.x, of.y + pan.y)
                                viewS(sc, of)
                            }
                            ev.changes.forEach { it.consume() }
                        }
                    }
                } while (ev.changes.any { it.pressed })
                if (started) endS()
                if (!moved) selectS(hit?.id ?: -1)
            }
        }
    ) {
        drawIntoCanvas { cv ->
            val nc = cv.nativeCanvas
            nc.save()
            nc.translate(off.x, off.y)
            nc.scale(zoom, zoom)
            mmDraw(nc, nodes, sel)
            nc.restore()
        }
    }
}

private class MmActs(
    val addChild: () -> Unit, val addSib: () -> Unit, val edit: () -> Unit,
    val del: () -> Unit, val fold: () -> Unit, val color: (Int) -> Unit,
    val radial: () -> Unit, val tree: () -> Unit, val fit: () -> Unit,
    val maps: () -> Unit, val create: () -> Unit, val copyText: () -> Unit,
    val png: () -> Unit, val pngClear: () -> Unit, val pdf: () -> Unit
)

@Composable
private fun MmBar(sel: MmNode?, a: MmActs) {
    Surface(tonalElevation = 3.dp) {
        Column(Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (sel != null) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(onClick = a.addChild) { Text("+ Child") }
                    if (sel.parent >= 0) OutlinedButton(onClick = a.addSib) { Text("+ Sibling") }
                    OutlinedButton(onClick = a.edit) { Text("Edit") }
                    OutlinedButton(onClick = a.fold) { Text(if (sel.collapsed) "Expand" else "Collapse") }
                    if (sel.parent >= 0) OutlinedButton(onClick = a.del) { Text("Delete") }
                    mmColors.forEach { c ->
                        Box(Modifier.size(30.dp).clip(CircleShape).background(Color(c)).clickable { a.color(c) })
                    }
                }
            } else {
                Text(
                    "Tap a node to select it, tap again to edit. Drag to move, pinch to zoom.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AssistChip(onClick = a.radial, label = { Text("Radial") })
                AssistChip(onClick = a.tree, label = { Text("Tree") })
                AssistChip(onClick = a.fit, label = { Text("Fit") })
                AssistChip(onClick = a.maps, label = { Text("My maps") })
                AssistChip(onClick = a.create, label = { Text("New") })
                AssistChip(onClick = a.copyText, label = { Text("Copy outline") })
                AssistChip(onClick = a.png, label = { Text("PNG") })
                AssistChip(onClick = a.pngClear, label = { Text("PNG clear") })
                AssistChip(onClick = a.pdf, label = { Text("PDF") })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MindMapScreen(onBack: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("mindmaps", Context.MODE_PRIVATE) }
    var title by remember { mutableStateOf(prefs.getString("last", null) ?: "My mind map") }
    var nodes by remember {
        mutableStateOf(
            prefs.getString("m_" + (prefs.getString("last", null) ?: "My mind map"), null)
                ?.let { mmFromJson(it) }?.takeIf { it.isNotEmpty() }
                ?: mmRadial(mmParse(mmTemplates[1].second))
        )
    }
    var sel by remember { mutableStateOf(-1) }
    var zoom by remember { mutableStateOf(1f) }
    var off by remember { mutableStateOf(Offset.Zero) }
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    var fitted by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf(0) }
    var editTf by remember { mutableStateOf(TextFieldValue("")) }
    var buf by remember { mutableStateOf("") }
    var pngWhite by remember { mutableStateOf(true) }
    var msg by remember { mutableStateOf<String?>(null) }
    val undo = remember { mutableStateListOf<List<MmNode>>() }
    val redo = remember { mutableStateListOf<List<MmNode>>() }

    if (onBack != null) BackHandler { onBack() }

    fun names(): List<String> =
        (prefs.getString("names", "") ?: "").split('\u0001').filter { it.isNotEmpty() }

    fun save() {
        val l = (names() + title).distinct()
        prefs.edit().putString("m_$title", mmToJson(nodes)).putString("last", title)
            .putString("names", l.joinToString("\u0001")).apply()
    }

    fun fit() {
        val r = mmBounds(nodes)
        if (r == null || viewSize.width == 0) return
        val w = r.width() + 120f
        val h = r.height() + 120f
        val s = minOf(viewSize.width / w, viewSize.height / h).coerceIn(0.15f, 1.5f)
        zoom = s
        off = Offset(viewSize.width / 2f - r.centerX() * s, viewSize.height / 2f - r.centerY() * s)
    }

    fun pushUndo() {
        undo.add(nodes)
        if (undo.size > 60) undo.removeAt(0)
        redo.clear()
    }

    fun commit(l: List<MmNode>) {
        pushUndo()
        nodes = l
        save()
    }

    fun desc(id: Int): Set<Int> {
        val out = HashSet<Int>()
        val q = ArrayList<Int>()
        q.add(id)
        var i = 0
        while (i < q.size) {
            val cur = q[i++]
            for (n in nodes) if (n.parent == cur && out.add(n.id)) q.add(n.id)
        }
        return out
    }

    fun openEdit(id: Int) {
        val n = nodes.firstOrNull { it.id == id } ?: return
        editTf = TextFieldValue(n.text, TextRange(0, n.text.length))
        dialog = 1
    }

    fun doAdd(pid: Int) {
        val p = nodes.firstOrNull { it.id == pid } ?: return
        val k = nodes.count { it.parent == pid }
        val gp = nodes.firstOrNull { it.id == p.parent }
        val spread = ((k + 1) / 2) * 0.6 * (if (k % 2 == 1) 1 else -1)
        val ang = if (gp == null) k * 1.0
        else atan2((p.y - gp.y).toDouble(), (p.x - gp.x).toDouble()) + spread
        val id = (nodes.maxOfOrNull { it.id } ?: -1) + 1
        val col = if (p.parent < 0) mmColors[k % mmColors.size] else p.color
        val base = nodes.map { if (it.id == pid) it.copy(collapsed = false) else it }
        commit(
            base + MmNode(
                id, "New idea", pid,
                p.x + (cos(ang) * 330).toFloat(), p.y + (sin(ang) * 330).toFloat(), col
            )
        )
        sel = id
        openEdit(id)
    }

    fun newMap(name: String, outline: String) {
        save()
        var t = name
        var k = 2
        while (t in names()) { t = "$name $k"; k++ }
        title = t
        nodes = mmRadial(mmParse(outline))
        undo.clear(); redo.clear(); sel = -1
        save()
        fit()
    }

    fun openMap(n: String) {
        val l = prefs.getString("m_$n", null)?.let { mmFromJson(it) }
        if (l.isNullOrEmpty()) return
        save()
        title = n
        nodes = l
        undo.clear(); redo.clear(); sel = -1
        prefs.edit().putString("last", n).apply()
        fit()
    }

    fun zoomBy(f: Float) {
        val c = Offset(viewSize.width / 2f, viewSize.height / 2f)
        val ns = (zoom * f).coerceIn(0.15f, 4f)
        val k = ns / zoom
        off = Offset(c.x - (c.x - off.x) * k, c.y - (c.y - off.y) * k)
        zoom = ns
    }

    LaunchedEffect(viewSize) {
        if (!fitted && viewSize.width > 0) { fit(); fitted = true }
    }

    val pngSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { u ->
        if (u != null) {
            val b = mmBitmap(nodes, pngWhite)
            try {
                if (b == null) throw IllegalStateException("Nothing to export")
                ctx.contentResolver.openOutputStream(u)?.use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
                msg = null
                Toast.makeText(ctx, "PNG saved", Toast.LENGTH_SHORT).show()
            } catch (e: Throwable) { msg = "Save failed: ${e.message}" }
        }
    }
    val pdfSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { u ->
        if (u != null) {
            try {
                ctx.contentResolver.openOutputStream(u)?.use {
                    if (!mmPdf(nodes, it)) throw IllegalStateException("Nothing to export")
                }
                msg = null
                Toast.makeText(ctx, "PDF saved", Toast.LENGTH_SHORT).show()
            } catch (e: Throwable) { msg = "Save failed: ${e.message}" }
        }
    }

    val acts = MmActs(
        addChild = { if (sel >= 0) doAdd(sel) },
        addSib = {
            val p = nodes.firstOrNull { it.id == sel }
            if (p != null && p.parent >= 0) doAdd(p.parent)
        },
        edit = { if (sel >= 0) openEdit(sel) },
        del = {
            val ds = desc(sel) + sel
            commit(nodes.filter { it.id !in ds })
            sel = -1
        },
        fold = { commit(nodes.map { if (it.id == sel) it.copy(collapsed = !it.collapsed) else it }) },
        color = { c ->
            val s = nodes.firstOrNull { it.id == sel }
            val ids = if (s != null && s.parent < 0) setOf(sel) else desc(sel) + sel
            commit(nodes.map { if (it.id in ids) it.copy(color = c) else it })
        },
        radial = { commit(mmRadial(nodes)); fit() },
        tree = { commit(mmTree(nodes)); fit() },
        fit = { fit() },
        maps = { dialog = 3 },
        create = { dialog = 4 },
        copyText = {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Outline", mmOutline(nodes)))
            Toast.makeText(ctx, "Outline copied", Toast.LENGTH_SHORT).show()
        },
        png = { pngWhite = true; pngSaver.launch("mindmap_${System.currentTimeMillis()}.png") },
        pngClear = { pngWhite = false; pngSaver.launch("mindmap_${System.currentTimeMillis()}.png") },
        pdf = { pdfSaver.launch("mindmap_${System.currentTimeMillis()}.pdf") }
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, modifier = Modifier.clickable { buf = title; dialog = 2 }) },
                navigationIcon = { if (onBack != null) TextButton(onClick = { onBack() }) { Text("←") } },
                actions = {
                    TextButton(
                        onClick = {
                            if (undo.isNotEmpty()) {
                                redo.add(nodes)
                                nodes = undo.removeAt(undo.lastIndex)
                                if (nodes.none { it.id == sel }) sel = -1
                                save()
                            }
                        },
                        enabled = undo.isNotEmpty()
                    ) { Text("↶") }
                    TextButton(
                        onClick = {
                            if (redo.isNotEmpty()) {
                                undo.add(nodes)
                                nodes = redo.removeAt(redo.lastIndex)
                                if (nodes.none { it.id == sel }) sel = -1
                                save()
                            }
                        },
                        enabled = redo.isNotEmpty()
                    ) { Text("↷") }
                }
            )
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            Box(
                Modifier.weight(1f).fillMaxWidth().clipToBounds()
                    .background(MaterialTheme.colorScheme.surface)
                    .onSizeChanged { viewSize = it }
            ) {
                MmCanvas(
                    nodes = nodes, sel = sel, zoom = zoom, off = off,
                    onSelect = { id ->
                        if (id >= 0 && id == sel) openEdit(id) else sel = id
                    },
                    onDragStart = { pushUndo() },
                    onMove = { id, dx, dy ->
                        val ds = desc(id) + id
                        nodes = nodes.map { if (it.id in ds) it.copy(x = it.x + dx, y = it.y + dy) else it }
                    },
                    onDragEnd = { save() },
                    onView = { s, o -> zoom = s; off = o }
                )
                Column(Modifier.align(Alignment.BottomEnd).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilledTonalButton(
                        onClick = { zoomBy(1.25f) }, modifier = Modifier.size(44.dp),
                        contentPadding = PaddingValues(0.dp)
                    ) { Text("+") }
                    FilledTonalButton(
                        onClick = { zoomBy(0.8f) }, modifier = Modifier.size(44.dp),
                        contentPadding = PaddingValues(0.dp)
                    ) { Text("−") }
                }
            }
            msg?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 12.dp)) }
            MmBar(nodes.firstOrNull { it.id == sel }, acts)
        }
    }

    if (dialog == 1) {
        val fr = remember { FocusRequester() }
        AlertDialog(
            onDismissRequest = { dialog = 0 },
            title = { Text("Edit node") },
            text = {
                OutlinedTextField(
                    value = editTf, onValueChange = { editTf = it },
                    modifier = Modifier.fillMaxWidth().focusRequester(fr)
                )
                LaunchedEffect(Unit) { fr.requestFocus() }
            },
            confirmButton = {
                TextButton(onClick = {
                    val t = editTf.text.trim().ifEmpty { "Idea" }
                    commit(nodes.map { if (it.id == sel) it.copy(text = t) else it })
                    dialog = 0
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { dialog = 0 }) { Text("Cancel") } }
        )
    }

    if (dialog == 2) {
        AlertDialog(
            onDismissRequest = { dialog = 0 },
            title = { Text("Rename map") },
            text = { OutlinedTextField(value = buf, onValueChange = { buf = it }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    val nt = buf.trim()
                    if (nt.isNotEmpty() && nt != title && nt !in names()) {
                        val l = names().filter { it != title }
                        prefs.edit().remove("m_$title").putString("names", l.joinToString("\u0001")).apply()
                        title = nt
                        save()
                    }
                    dialog = 0
                }) { Text("Rename") }
            },
            dismissButton = { TextButton(onClick = { dialog = 0 }) { Text("Cancel") } }
        )
    }

    if (dialog == 3) {
        AlertDialog(
            onDismissRequest = { dialog = 0 },
            title = { Text("My mind maps") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    names().forEach { n ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { openMap(n); dialog = 0 }, modifier = Modifier.weight(1f)) {
                                Text(if (n == title) "$n (open)" else n, maxLines = 1)
                            }
                            if (n != title) {
                                TextButton(onClick = {
                                    prefs.edit().remove("m_$n")
                                        .putString("names", names().filter { it != n }.joinToString("\u0001")).apply()
                                    dialog = 0
                                }) { Text("✕") }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { dialog = 0 }) { Text("Close") } }
        )
    }

    if (dialog == 4) {
        AlertDialog(
            onDismissRequest = { dialog = 0 },
            title = { Text("New mind map") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    mmTemplates.forEach { (n, o) ->
                        TextButton(onClick = { newMap(n, o); dialog = 0 }, modifier = Modifier.fillMaxWidth()) { Text(n) }
                    }
                    TextButton(onClick = { buf = ""; dialog = 5 }, modifier = Modifier.fillMaxWidth()) {
                        Text("Paste an outline...")
                    }
                }
            },
            confirmButton = { TextButton(onClick = { dialog = 0 }) { Text("Cancel") } }
        )
    }

    if (dialog == 5) {
        AlertDialog(
            onDismissRequest = { dialog = 0 },
            title = { Text("From outline") },
            text = {
                OutlinedTextField(
                    value = buf, onValueChange = { buf = it },
                    label = { Text("First line = centre. Indent 2 spaces per level.") },
                    minLines = 6, modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (buf.isNotBlank()) newMap("Imported map", buf)
                    dialog = 0
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { dialog = 0 }) { Text("Cancel") } }
        )
    }
}
