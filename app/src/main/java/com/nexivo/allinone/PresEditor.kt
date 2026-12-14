package com.nexivo.allinone

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** All editing logic. dlg: 1 edit text, 2 new slide, 3 theme, 4 background, 5 rename, 6 export. */
private class PmState(val ctx: Context, d0: PmDeck) {
    var deck by mutableStateOf(d0)
    var cur by mutableIntStateOf(0)
    var sel by mutableIntStateOf(-1)
    var undo by mutableStateOf<List<PmDeck>>(emptyList())
    var redo by mutableStateOf<List<PmDeck>>(emptyList())
    var dlg by mutableIntStateOf(0)
    var req by mutableIntStateOf(0)
    var replace by mutableStateOf(false)
    var editTxt by mutableStateOf("")
    var scale = 1f
    var ox = 0f
    var oy = 0f
    var density = 1f
    private var mode = 0

    val slide: PmSlide get() = deck.slides[cur.coerceIn(0, deck.slides.size - 1)]
    val theme: PmTheme get() = PmData.themes[deck.theme.coerceIn(0, PmData.themes.size - 1)]

    fun selEl(): PmEl? = slide.els.firstOrNull { it.id == sel }
    fun nextId(): Int = (slide.els.maxOfOrNull { it.id } ?: 0) + 1

    private fun setSlide(i: Int, s: PmSlide): PmDeck = deck.copy(slides = deck.slides.mapIndexed { k, v -> if (k == i) s else v })

    fun push() { undo = (undo + listOf(deck)).takeLast(60); redo = emptyList() }
    fun commit(d: PmDeck) { push(); deck = d }

    private fun fixSel() {
        cur = cur.coerceIn(0, deck.slides.size - 1)
        if (selEl() == null) sel = -1
    }

    fun undoLast() {
        if (undo.isEmpty()) return
        redo = redo + listOf(deck); deck = undo.last(); undo = undo.dropLast(1); fixSel()
    }

    fun redoLast() {
        if (redo.isEmpty()) return
        undo = undo + listOf(deck); deck = redo.last(); redo = redo.dropLast(1); fixSel()
    }

    // ----- slides -----
    fun addSlide(kind: Int) {
        val l = deck.slides.toMutableList()
        l.add(cur + 1, PmData.slideOf(kind))
        commit(deck.copy(slides = l)); cur += 1; sel = -1
    }

    fun dupSlide() {
        val l = deck.slides.toMutableList()
        l.add(cur + 1, slide)
        commit(deck.copy(slides = l)); cur += 1; sel = -1
    }

    fun delSlide() {
        if (deck.slides.size <= 1) {
            commit(deck.copy(slides = listOf(PmData.slideOf(6))))
        } else {
            val l = deck.slides.toMutableList()
            l.removeAt(cur)
            commit(deck.copy(slides = l))
            cur = cur.coerceAtMost(l.size - 1)
        }
        sel = -1
    }

    fun moveSlide(dir: Int) {
        val j = cur + dir
        if (j < 0 || j >= deck.slides.size) return
        val l = deck.slides.toMutableList()
        val s = l.removeAt(cur)
        l.add(j, s)
        commit(deck.copy(slides = l)); cur = j
    }

    fun setTheme(i: Int) { commit(deck.copy(theme = i)) }

    fun setBg(c: Int, all: Boolean) {
        commit(deck.copy(slides = deck.slides.mapIndexed { k, s -> if (all || k == cur) s.copy(bg = c) else s }))
    }

    fun rename(n: String) { if (n.isNotBlank()) deck = deck.copy(name = n.trim()) }

    // ----- elements -----
    fun editEl(id: Int, record: Boolean, f: (PmEl) -> PmEl) {
        val d = setSlide(cur, slide.copy(els = slide.els.map { if (it.id == id) f(it) else it }))
        if (record) commit(d) else deck = d
    }

    fun style(f: (PmEl) -> PmEl) { val e = selEl() ?: return; editEl(e.id, true, f) }

    fun add(e: PmEl) { commit(setSlide(cur, slide.copy(els = slide.els + e))); sel = e.id }

    fun addKind(kind: Int) {
        val id = nextId()
        add(
            when (kind) {
                0 -> PmEl(id, 0, 340f, 300f, 600f, 120f, "Tap to edit", 0, 40f)
                4, 6 -> PmEl(id, kind, 400f, 360f, 480f, 0f)
                else -> PmEl(id, kind, 480f, 240f, 320f, 240f)
            }
        )
    }

    fun putImage(name: String) {
        val e = selEl()
        if (replace && e != null && e.kind == 5) {
            editEl(e.id, true) { it.copy(img = name) }
        } else {
            val b = PmImg.get(ctx, name)
            val ar = if (b != null) b.width.toFloat() / b.height else 1.5f
            var w = 640f
            var h = w / ar
            if (h > 520f) { h = 520f; w = h * ar }
            add(PmEl(nextId(), 5, (PmData.W - w) / 2f, (PmData.H - h) / 2f, w, h, "", 0, 36f, 0, 0, false, false, 0, name))
        }
        replace = false
    }

    fun delEl() {
        val e = selEl() ?: return
        commit(setSlide(cur, slide.copy(els = slide.els.filter { it.id != e.id })))
        sel = -1
    }

    fun dupEl() {
        val e = selEl() ?: return
        add(e.copy(id = nextId(), x = e.x + 30f, y = e.y + 30f))
    }

    fun front() {
        val e = selEl() ?: return
        commit(setSlide(cur, slide.copy(els = slide.els.filter { it.id != e.id } + e)))
    }

    fun openEdit() {
        val e = selEl() ?: return
        editTxt = e.text
        dlg = 1
    }

    // ----- touch -----
    fun tap(px: Float, py: Float) {
        val x = (px - ox) / scale
        val y = (py - oy) / scale
        val h = PmRender.hit(slide, x, y, 12f * density / scale)
        if (h == null) { sel = -1; return }
        if (h.id == sel) {
            if (h.kind == 0) { openEdit() } else if (h.kind == 5) { replace = true; req = 1 }
        } else {
            sel = h.id
        }
    }

    fun dragStart(px: Float, py: Float) {
        val x = (px - ox) / scale
        val y = (py - oy) / scale
        val tol = 26f * density / scale
        mode = 0
        val e = selEl()
        if (e != null && abs(x - (e.x + e.w)) < tol && abs(y - (e.y + e.h)) < tol) { mode = 2; push(); return }
        val h = PmRender.hit(slide, x, y, 12f * density / scale)
        if (h != null) { sel = h.id; mode = 1; push() }
    }

    fun drag(dx: Float, dy: Float) {
        val e = selEl() ?: return
        val ux = dx / scale
        val uy = dy / scale
        if (mode == 1) {
            editEl(e.id, false) { it.copy(x = it.x + ux, y = it.y + uy) }
        } else if (mode == 2) {
            val m = if (e.kind == 4 || e.kind == 6) 0f else 30f
            editEl(e.id, false) { it.copy(w = maxOf(m, it.w + ux), h = maxOf(m, it.h + uy)) }
        }
    }

    fun dragEnd() { mode = 0 }
}

@Composable
private fun Dot(c: Int, on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(30.dp).clip(CircleShape)
            .background(if (c == 0) MaterialTheme.colorScheme.primary else Color(c))
            .border(if (on) 3.dp else 1.dp, MaterialTheme.colorScheme.outline, CircleShape)
            .clickable(onClick = onClick)
    )
}

@Composable
private fun PmPlayer(deck: PmDeck, start: Int, onExit: () -> Unit) {
    val ctx = LocalContext.current
    var i by remember { mutableIntStateOf(start.coerceIn(0, deck.slides.size - 1)) }
    var black by remember { mutableStateOf(false) }
    val th = PmData.themes[deck.theme.coerceIn(0, PmData.themes.size - 1)]
    BackHandler { onExit() }
    Box(
        Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) {
            detectTapGestures { p ->
                if (p.x < size.width / 3f) { i = maxOf(0, i - 1) } else { i = minOf(deck.slides.size - 1, i + 1) }
            }
        }
    ) {
        if (!black) {
            Canvas(Modifier.fillMaxSize()) {
                val sc = minOf(size.width / PmData.W, size.height / PmData.H)
                drawIntoCanvas { cv ->
                    val nc = cv.nativeCanvas
                    nc.save()
                    nc.translate((size.width - PmData.W * sc) / 2f, (size.height - PmData.H * sc) / 2f)
                    nc.scale(sc, sc)
                    PmRender.draw(nc, ctx, deck.slides[i.coerceIn(0, deck.slides.size - 1)], th, -1, false, 1f)
                    nc.restore()
                }
            }
        }
        Row(Modifier.align(Alignment.TopStart).padding(4.dp)) {
            TextButton(onClick = { onExit() }) { Text("Exit", color = Color.White) }
            TextButton(onClick = { black = !black }) { Text(if (black) "Show" else "Black", color = Color.White) }
        }
        Text(
            "" + (i + 1) + " / " + deck.slides.size,
            Modifier.align(Alignment.BottomCenter).padding(8.dp), color = Color.White.copy(alpha = 0.6f)
        )
    }
}

@Composable
fun PmEditor(d0: PmDeck, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val st = remember { PmState(ctx, d0) }
    st.density = LocalDensity.current.density
    var play by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    var renameTxt by remember { mutableStateOf("") }
    var bgAll by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { u ->
        if (u != null) {
            scope.launch {
                val name = withContext(Dispatchers.IO) { PmImg.import(ctx, u) }
                if (name == null) { msg = "Couldn't open that image." } else { st.putImage(name) }
            }
        }
    }
    val pdfOut = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { u ->
        if (u != null) {
            val snap = st.deck
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching { ctx.contentResolver.openOutputStream(u)!!.use { PmRender.pdf(ctx, snap, it) } }.isSuccess
                }
                msg = if (ok) "PDF saved." else "Couldn't save the PDF."
            }
        }
    }
    val pngOut = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { u ->
        if (u != null) {
            val s = st.slide
            val th = st.theme
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        val b = PmRender.bitmap(ctx, s, th)
                        ctx.contentResolver.openOutputStream(u)!!.use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    }.isSuccess
                }
                msg = if (ok) "Picture saved." else "Couldn't save the picture."
            }
        }
    }

    LaunchedEffect(st.deck) {
        delay(600)
        val snap = st.deck
        withContext(Dispatchers.IO) { runCatching { PmStore.save(ctx, snap) } }
    }
    LaunchedEffect(st.req) {
        if (st.req == 1) { st.req = 0; picker.launch("image/*") }
    }

    fun close() {
        runCatching { PmStore.save(ctx, st.deck) }
        onClose()
    }
    BackHandler(enabled = !play) { close() }

    if (play) {
        PmPlayer(st.deck, st.cur) { play = false }
    } else {
        ToolScaffold(
            st.deck.name, { close() },
            actions = {
                TextButton(onClick = { play = true }) { Text("Play") }
                TextButton(onClick = { st.dlg = 6 }) { Text("Export") }
            }
        ) {
            Box(Modifier.weight(1f).fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant)) {
                Canvas(
                    Modifier.fillMaxSize()
                        .pointerInput(Unit) { detectTapGestures(onTap = { p -> st.tap(p.x, p.y) }) }
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { p -> st.dragStart(p.x, p.y) },
                                onDrag = { ch, d -> ch.consume(); st.drag(d.x, d.y) },
                                onDragEnd = { st.dragEnd() },
                                onDragCancel = { st.dragEnd() }
                            )
                        }
                ) {
                    val sc = minOf(size.width / PmData.W, size.height / PmData.H) * 0.97f
                    st.scale = sc
                    st.ox = (size.width - PmData.W * sc) / 2f
                    st.oy = (size.height - PmData.H * sc) / 2f
                    drawRect(Color(0x33000000), Offset(st.ox - 2f, st.oy - 2f), Size(PmData.W * sc + 4f, PmData.H * sc + 4f))
                    drawIntoCanvas { cv ->
                        val nc = cv.nativeCanvas
                        nc.save()
                        nc.translate(st.ox, st.oy)
                        nc.scale(sc, sc)
                        PmRender.draw(nc, ctx, st.slide, st.theme, st.sel, true, 1f / sc)
                        nc.restore()
                    }
                }
            }
            if (msg.isNotBlank()) Text(msg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 8.dp))

            val e = st.selEl()
            if (e != null) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically
                ) {
                    if (e.kind == 0) {
                        Pill("Edit", false) { st.openEdit() }
                        Pill("A-", false) { st.style { it.copy(size = (it.size * 0.9f).coerceAtLeast(10f)) } }
                        Pill("A+", false) { st.style { it.copy(size = (it.size * 1.1f).coerceAtMost(200f)) } }
                        Pill("B", e.bold) { st.style { it.copy(bold = !it.bold) } }
                        Pill("I", e.italic) { st.style { it.copy(italic = !it.italic) } }
                        Pill("Left", e.align == 0) { st.style { it.copy(align = 0) } }
                        Pill("Center", e.align == 1) { st.style { it.copy(align = 1) } }
                        Pill("Right", e.align == 2) { st.style { it.copy(align = 2) } }
                    }
                    if (e.kind == 4 || e.kind == 6) {
                        Pill("Thinner", false) { st.style { it.copy(size = maxOf(8f, it.size - 8f)) } }
                        Pill("Thicker", false) { st.style { it.copy(size = it.size + 8f) } }
                    }
                    if (e.kind == 5) Pill("Replace image", false) { st.replace = true; st.req = 1 }
                    if (e.kind != 5) {
                        (listOf(0) + PmData.palette).forEach { c ->
                            Dot(c, (if (e.kind == 0) e.color else e.fill) == c) {
                                st.style { if (it.kind == 0) it.copy(color = c) else it.copy(fill = c) }
                            }
                        }
                    }
                    Pill("Center H", false) { st.style { it.copy(x = (PmData.W - it.w) / 2f) } }
                    Pill("Copy", false) { st.dupEl() }
                    Pill("Front", false) { st.front() }
                    Pill("Delete", false) { st.delEl() }
                }
            } else {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Pill("+ Text", false) { st.addKind(0) }
                    Pill("Rectangle", false) { st.addKind(1) }
                    Pill("Rounded", false) { st.addKind(2) }
                    Pill("Oval", false) { st.addKind(3) }
                    Pill("Line", false) { st.addKind(4) }
                    Pill("Arrow", false) { st.addKind(6) }
                    Pill("Image", false) { st.replace = false; st.req = 1 }
                }
            }
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Pill("Undo", false, st.undo.isNotEmpty()) { st.undoLast() }
                Pill("Redo", false, st.redo.isNotEmpty()) { st.redoLast() }
                Pill("+ Slide", false) { st.dlg = 2 }
                Pill("Duplicate", false) { st.dupSlide() }
                Pill("Delete slide", false) { st.delSlide() }
                Pill("Move left", false, st.cur > 0) { st.moveSlide(-1) }
                Pill("Move right", false, st.cur < st.deck.slides.size - 1) { st.moveSlide(1) }
                Pill("Theme", false) { st.dlg = 3 }
                Pill("Background", false) { st.dlg = 4 }
            }
            LazyRow(
                Modifier.fillMaxWidth().height(84.dp).padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(st.deck.slides) { i, s ->
                    Box(
                        Modifier.size(128.dp, 72.dp)
                            .border(
                                if (i == st.cur) 3.dp else 1.dp,
                                if (i == st.cur) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                            )
                            .clickable { st.cur = i; st.sel = -1 }
                    ) {
                        Canvas(Modifier.fillMaxSize()) {
                            val sc = size.width / PmData.W
                            drawIntoCanvas { cv ->
                                val nc = cv.nativeCanvas
                                nc.save()
                                nc.scale(sc, sc)
                                PmRender.draw(nc, ctx, s, st.theme, -1, false, 1f)
                                nc.restore()
                            }
                        }
                    }
                }
            }
        }
    }

    if (st.dlg == 1) {
        AlertDialog(
            onDismissRequest = { st.dlg = 0 }, title = { Text("Edit text") },
            text = { OutlinedTextField(st.editTxt, { st.editTxt = it }, Modifier.fillMaxWidth(), minLines = 4) },
            confirmButton = { TextButton({ st.style { it.copy(text = st.editTxt) }; st.dlg = 0 }) { Text("Done") } },
            dismissButton = { TextButton({ st.dlg = 0 }) { Text("Cancel") } }
        )
    }
    if (st.dlg == 2) {
        AlertDialog(
            onDismissRequest = { st.dlg = 0 }, title = { Text("New slide layout") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    PmData.layoutNames.forEachIndexed { i, n ->
                        TextButton({ st.addSlide(i); st.dlg = 0 }, Modifier.fillMaxWidth()) { Text(n) }
                    }
                }
            },
            confirmButton = { TextButton({ st.dlg = 0 }) { Text("Close") } }
        )
    }
    if (st.dlg == 3) {
        AlertDialog(
            onDismissRequest = { st.dlg = 0 }, title = { Text("Theme (applies to all slides)") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    PmData.themes.forEachIndexed { i, t ->
                        Row(
                            Modifier.fillMaxWidth().clickable { st.setTheme(i); st.dlg = 0 }.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(Modifier.size(28.dp).background(Color(t.bg)).border(1.dp, MaterialTheme.colorScheme.outline))
                            Box(Modifier.size(28.dp).background(Color(t.accent)))
                            Text(t.name + (if (i == st.deck.theme) "  (current)" else ""))
                        }
                    }
                }
            },
            confirmButton = { TextButton({ st.dlg = 0 }) { Text("Close") } }
        )
    }
    if (st.dlg == 4) {
        AlertDialog(
            onDismissRequest = { st.dlg = 0 }, title = { Text("Slide background") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Pill("Apply to all slides", bgAll) { bgAll = !bgAll }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        (listOf(0) + PmData.palette).forEach { c -> Dot(c, st.slide.bg == c) { st.setBg(c, bgAll); st.dlg = 0 } }
                    }
                    Text("The first dot is the theme's own background.", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton({ st.dlg = 0 }) { Text("Close") } }
        )
    }
    if (st.dlg == 5) {
        AlertDialog(
            onDismissRequest = { st.dlg = 0 }, title = { Text("Rename presentation") },
            text = { OutlinedTextField(renameTxt, { renameTxt = it }, Modifier.fillMaxWidth(), singleLine = true) },
            confirmButton = { TextButton({ st.rename(renameTxt); st.dlg = 0 }) { Text("Save") } },
            dismissButton = { TextButton({ st.dlg = 0 }) { Text("Cancel") } }
        )
    }
    if (st.dlg == 6) {
        AlertDialog(
            onDismissRequest = { st.dlg = 0 }, title = { Text("Export") },
            text = {
                Column {
                    TextButton({ st.dlg = 0; pdfOut.launch(PdfTools.safeName(st.deck.name, "presentation") + ".pdf") }) { Text("All slides as PDF") }
                    TextButton({ st.dlg = 0; pngOut.launch(PdfTools.safeName(st.deck.name, "slide") + "_" + (st.cur + 1) + ".png") }) { Text("This slide as a PNG picture") }
                    TextButton({ renameTxt = st.deck.name; st.dlg = 5 }) { Text("Rename presentation") }
                }
            },
            confirmButton = { TextButton({ st.dlg = 0 }) { Text("Close") } }
        )
    }
}
