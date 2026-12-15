package com.nexivo.allinone

import android.net.Uri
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private val SWATCH = listOf(0xFF111111, 0xFFFFFFFF, 0xFF1F2A55, 0xFF0F766E, 0xFF1D4ED8, 0xFF5B3FD1, 0xFFF25F4C, 0xFFE8A317, 0xFFB8892B, 0xFF7A1F2B, 0xFF16A34A, 0xFF888888)

/** Layout editor: add text, shapes, logos and signature pictures, drag them, resize, rotate, undo and redo. */
@Composable
fun CertEditorScreen(cert: Cert, onChange: (Cert) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val hist = remember { CHistory(cert.extra) }
    var layers by remember { mutableStateOf(CLayers.decode(cert.extra)) }
    var sel by remember { mutableIntStateOf(-1) }
    var grid by remember { mutableStateOf(true) }
    var tick by remember { mutableIntStateOf(0) }
    var boxW by remember { mutableIntStateOf(1) }
    var msg by remember { mutableStateOf<String?>(null) }
    val pageH = CPage.height(cert.size, cert.landscape)
    val cur = cert.copy(extra = CLayers.encode(layers))
    val bmp = remember(cur) { CertExport.bitmap(cur, 700) }
    val hint = MaterialTheme.colorScheme.onSurfaceVariant

    fun commit(l: List<CLayer>) { layers = l; hist.push(CLayers.encode(l)); tick++; onChange(cert.copy(extra = CLayers.encode(l))) }
    fun live(l: List<CLayer>) { layers = l }
    fun edit(f: (CLayer) -> CLayer) { if (sel in layers.indices) commit(layers.mapIndexed { i, x -> if (i == sel) f(x) else x }) }
    fun add(l: CLayer) { if (layers.size >= CLayers.MAX) msg = "Maximum ${CLayers.MAX} layers." else { commit(layers + l); sel = layers.size - 1 } }
    val logoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u: Uri? ->
        if (u != null) scope.launch {
            val r = CLogos.import(context, u)
            if (r == null) msg = "Couldn't read that picture." else add(CLayers.create("image", pageH, r.first, r.second))
        }
    }
    fun restore(s: String?) { if (s != null) { layers = CLayers.decode(s); sel = -1; tick++; onChange(cert.copy(extra = s)) } }

    ToolScaffold("Layout Editor", onClose, actions = {
        val canU = tick >= 0 && hist.canUndo
        val canR = tick >= 0 && hist.canRedo
        IconButton(onClick = { restore(hist.undo()) }, enabled = canU) { Icon(painterResource(R.drawable.ic_undo), "Undo") }
        IconButton(onClick = { restore(hist.redo()) }, enabled = canR) { Icon(painterResource(R.drawable.ic_undo), "Redo", Modifier.graphicsLayer(scaleX = -1f)) }
    }) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.fillMaxWidth().onSizeChanged { boxW = maxOf(1, it.width) }.border(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                Image(bmp.asImageBitmap(), "Certificate", Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
                Canvas(Modifier.matchParentSize().pointerInput(Unit) {
                    detectTapGestures { o -> sel = CLayers.hit(layers, o.x * 1000f / boxW, o.y * 1000f / boxW) }
                }.pointerInput(Unit) {
                    var moving = false
                    detectDragGestures(
                        onDragStart = { o -> val i = CLayers.hit(layers, o.x * 1000f / boxW, o.y * 1000f / boxW); moving = i >= 0; if (moving) sel = i },
                        onDrag = { ch, d ->
                            if (moving && sel in layers.indices) { ch.consume(); val k = 1000f / boxW
                                live(layers.mapIndexed { i, l -> if (i == sel) l.copy(x = l.x + d.x * k, y = l.y + d.y * k) else l }) }
                        },
                        onDragEnd = { if (moving) commit(layers.mapIndexed { i, l -> if (i == sel) l.copy(x = CLayers.snap(l.x, grid), y = CLayers.snap(l.y, grid)) else l }) }
                    )
                }) {
                    val k = size.width / 1000f
                    if (grid) { var g = 0f; while (g <= 1000f) { drawLine(Color(0x2200AAFF), Offset(g * k, 0f), Offset(g * k, size.height)); g += 50f }
                        g = 0f; while (g <= pageH) { drawLine(Color(0x2200AAFF), Offset(0f, g * k), Offset(size.width, g * k)); g += 50f } }
                    layers.getOrNull(sel)?.let { l ->
                        val (hw, hh) = CLayers.half(l)
                        rotate(l.rot, Offset(l.x * k, l.y * k)) {
                            drawRect(Color(0xFF1D9BF0), Offset((l.x - hw) * k, (l.y - hh) * k), Size(hw * 2 * k, hh * 2 * k), style = Stroke(3f))
                        }
                    }
                }
            }
            Text("Tap a layer to select it. Drag to move it.", style = MaterialTheme.typography.bodySmall, color = hint)
            msg?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("+ Text", false) { add(CLayers.create("text", pageH)) }
                Pill("+ Box", false) { add(CLayers.create("rect", pageH)) }
                Pill("+ Circle", false) { add(CLayers.create("circle", pageH)) }
                Pill("+ Star", false) { add(CLayers.create("star", pageH)) }
                Pill("+ Line", false) { add(CLayers.create("line", pageH)) }
                Pill("+ Logo / signature", false) { logoPicker.launch(arrayOf("image/*")) }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(if (grid) "Grid on" else "Grid off", grid) { grid = !grid }
                Pill("Duplicate", false, enabled = sel >= 0) { layers.getOrNull(sel)?.let { add(it.copy(id = "n" + System.nanoTime(), x = it.x + 30f, y = it.y + 30f)) } }
                Pill("Delete", false, enabled = sel >= 0) { commit(layers.filterIndexed { i, _ -> i != sel }); sel = -1 }
                Pill("Bring front", false, enabled = sel in 0 until layers.size - 1) { val l = layers[sel]; commit(layers.filterIndexed { i, _ -> i != sel } + l); sel = layers.size - 1 }
                Pill("Send back", false, enabled = sel > 0) { val l = layers[sel]; commit(listOf(l) + layers.filterIndexed { i, _ -> i != sel }); sel = 0 }
            }
            layers.getOrNull(sel)?.let { l ->
                SettingsCard {
                    Text("Selected: ${l.type}", fontWeight = FontWeight.SemiBold)
                    if (l.type == "text") {
                        OutlinedTextField(l.text, { t -> edit { it.copy(text = t) } }, Modifier.fillMaxWidth(), label = { Text("Text") }, minLines = 1)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Pill("Bold", l.bold) { edit { it.copy(bold = !it.bold) } }
                            Pill("Italic", l.italic) { edit { it.copy(italic = !it.italic) } }
                        }
                        Slide("Text size", l.size, 14f..120f, { v -> live(layers.mapIndexed { i, x -> if (i == sel) x.copy(size = v) else x }) }) { commit(layers) }
                    }
                    Slide(if (l.type == "text") "Width" else "Size", l.w, 20f..1000f, { v ->
                        live(layers.mapIndexed { i, x -> if (i != sel) x else if (x.type == "image") x.copy(w = v, h = v * x.h / x.w) else if (x.type == "circle" || x.type == "star") x.copy(w = v, h = v) else x.copy(w = v) }) }) { commit(layers) }
                    if (l.type == "rect" || l.type == "line") Slide(if (l.type == "line") "Thickness" else "Height", l.h, 2f..700f, { v -> live(layers.mapIndexed { i, x -> if (i == sel) x.copy(h = v) else x }) }) { commit(layers) }
                    Slide("Rotate", l.rot, -180f..180f, { v -> live(layers.mapIndexed { i, x -> if (i == sel) x.copy(rot = v) else x }) }) { commit(layers) }
                    if (l.type == "rect" || l.type == "circle") Pill(if (l.sw > 0f) "Outline only" else "Filled", l.sw > 0f) { edit { it.copy(sw = if (it.sw > 0f) 0f else 6f) } }
                    if (l.type != "image") Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SWATCH.forEach { c ->
                            Box(Modifier.size(34.dp).clip(CircleShape).background(Color(c)).border(if (l.color == c.toInt()) 3.dp else 1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                .clickable { edit { it.copy(color = c.toInt()) } })
                        }
                    }
                }
            }
            ActionButton("Done", R.drawable.ic_check, Modifier.fillMaxWidth()) { onClose() }
        }
    }
}

@Composable
private fun Slide(label: String, v: Float, range: ClosedFloatingPointRange<Float>, onLive: (Float) -> Unit, onDone: () -> Unit) {
    Column { Text("$label ${v.toInt()}", style = MaterialTheme.typography.bodySmall); Slider(v.coerceIn(range), onLive, valueRange = range, onValueChangeFinished = onDone) }
}
