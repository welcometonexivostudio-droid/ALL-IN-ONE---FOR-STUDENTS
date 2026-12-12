package com.nexivo.allinone

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Typeface
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

private class SigStroke(val pts: List<Offset>, val color: Int, val width: Float)

private val sigInks = listOf(
    Color(0xFF111111), Color(0xFF0D2B8F), Color(0xFF1565C0),
    Color(0xFFC62828), Color(0xFF2E7D32)
)

private val sigFonts: List<Pair<String, () -> Typeface>> = listOf(
    "Cursive" to { Typeface.create("cursive", Typeface.NORMAL) },
    "Casual" to { Typeface.create("casual", Typeface.NORMAL) },
    "Serif italic" to { Typeface.create(Typeface.SERIF, Typeface.ITALIC) },
    "Serif bold" to { Typeface.create(Typeface.SERIF, Typeface.BOLD_ITALIC) },
    "Sans italic" to { Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC) },
    "Mono" to { Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL) }
)

private val sigPadNames = listOf("None", "Normal", "Roomy")
private val sigPads = listOf(0, 4, 10)
private val sigWidthNames = listOf("600 px", "1000 px", "1600 px", "Original")
private val sigWidths = listOf(600, 1000, 1600, 0)

// ---------- drawing helpers ----------

private fun sigPath(pts: List<Offset>): Path {
    val p = Path()
    if (pts.isEmpty()) return p
    p.moveTo(pts[0].x, pts[0].y)
    if (pts.size == 1) {
        p.lineTo(pts[0].x + 0.1f, pts[0].y)
        return p
    }
    for (i in 1 until pts.size) {
        val a = pts[i - 1]
        val b = pts[i]
        p.quadTo(a.x, a.y, (a.x + b.x) / 2f, (a.y + b.y) / 2f)
    }
    p.lineTo(pts.last().x, pts.last().y)
    return p
}

private fun sigPaint(color: Int, w: Float): Paint {
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.style = Paint.Style.STROKE
    p.strokeCap = Paint.Cap.ROUND
    p.strokeJoin = Paint.Join.ROUND
    p.color = color
    p.strokeWidth = w
    return p
}

private fun sigDrawStrokes(c: AndroidCanvas, strokes: List<SigStroke>) {
    for (s in strokes) c.drawPath(sigPath(s.pts), sigPaint(s.color, s.width))
}

private fun sigRenderDrawn(strokes: List<SigStroke>, size: IntSize): Bitmap? {
    if (strokes.isEmpty() || size.width <= 0 || size.height <= 0) return null
    val k = 2f
    val bmp = Bitmap.createBitmap(
        (size.width * k).toInt(), (size.height * k).toInt(), Bitmap.Config.ARGB_8888
    )
    val c = AndroidCanvas(bmp)
    c.scale(k, k)
    sigDrawStrokes(c, strokes)
    return bmp
}

private fun sigRenderText(text: String, tf: Typeface, color: Int, slant: Float): Bitmap? {
    val t = text.trim()
    if (t.isEmpty()) return null
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = color
    paint.typeface = tf
    paint.textSize = 220f
    paint.textSkewX = -slant
    val fm = paint.fontMetrics
    val w = paint.measureText(t).toInt() + 240
    val h = (fm.descent - fm.ascent).toInt() + 160
    val bmp = Bitmap.createBitmap(w.coerceAtLeast(1), h.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    AndroidCanvas(bmp).drawText(t, 120f, 80f - fm.ascent, paint)
    return bmp
}

// ---------- upload helpers ----------

private fun sigLoad(context: Context, uri: Uri): Bitmap? = try {
    val bo = BitmapFactory.Options()
    bo.inJustDecodeBounds = true
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bo) }
    var s = 1
    while (bo.outWidth / s > 1200 || bo.outHeight / s > 1200) s *= 2
    val o = BitmapFactory.Options()
    o.inSampleSize = s
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
} catch (e: Exception) {
    null
}

private fun sigCutout(src: Bitmap, thr: Int, recolor: Boolean, ink: Int): Bitmap {
    val w = src.width
    val h = src.height
    val px = IntArray(w * h)
    src.getPixels(px, 0, w, 0, 0, w, h)
    val rgb = ink and 0xFFFFFF
    for (i in px.indices) {
        val p = px[i]
        val r = (p shr 16) and 0xFF
        val g = (p shr 8) and 0xFF
        val b = p and 0xFF
        val sa = p ushr 24
        val lum = (r * 299 + g * 587 + b * 114) / 1000
        val a = (((thr - lum) * 5).coerceIn(0, 255)) * sa / 255
        px[i] = (a shl 24) or (if (recolor) rgb else (p and 0xFFFFFF))
    }
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    out.setPixels(px, 0, w, 0, 0, w, h)
    return out
}

// ---------- export ----------

private fun sigFinish(raw: Bitmap, padPct: Int, targetW: Int, transparent: Boolean): Bitmap? {
    val w = raw.width
    val h = raw.height
    val px = IntArray(w * h)
    raw.getPixels(px, 0, w, 0, 0, w, h)
    var x0 = w
    var y0 = h
    var x1 = -1
    var y1 = -1
    for (y in 0 until h) {
        val row = y * w
        for (x in 0 until w) {
            if ((px[row + x] ushr 24) > 10) {
                if (x < x0) x0 = x
                if (x > x1) x1 = x
                if (y < y0) y0 = y
                if (y > y1) y1 = y
            }
        }
    }
    if (x1 < 0) return null
    val cw = x1 - x0 + 1
    val ch = y1 - y0 + 1
    val pad = maxOf(cw, ch) * padPct / 100
    var out = Bitmap.createBitmap(cw + 2 * pad, ch + 2 * pad, Bitmap.Config.ARGB_8888)
    AndroidCanvas(out).drawBitmap(
        raw, Rect(x0, y0, x1 + 1, y1 + 1), Rect(pad, pad, pad + cw, pad + ch), null
    )
    if (targetW > 0 && targetW != out.width) {
        val nh = (out.height.toLong() * targetW / out.width).toInt().coerceAtLeast(1)
        out = Bitmap.createScaledBitmap(out, targetW, nh, true)
    }
    if (!transparent) {
        val bg = Bitmap.createBitmap(out.width, out.height, Bitmap.Config.ARGB_8888)
        val c = AndroidCanvas(bg)
        c.drawColor(android.graphics.Color.WHITE)
        c.drawBitmap(out, 0f, 0f, null)
        out = bg
    }
    return out
}

private fun Modifier.sigChecker(): Modifier = this.drawBehind {
    val s = 12.dp.toPx()
    var y = 0f
    var r = 0
    while (y < size.height) {
        var x = 0f
        var c = r
        while (x < size.width) {
            drawRect(
                if (c % 2 == 0) Color(0xFFF2F2F2) else Color(0xFFD0D0D0),
                topLeft = Offset(x, y), size = Size(s, s)
            )
            x += s
            c++
        }
        y += s
        r++
    }
}

// ---------- screen ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SignatureScreen(onBack: (() -> Unit)? = null) {
    val context = LocalContext.current
    val dens = LocalDensity.current.density

    var tab by remember { mutableStateOf(0) }
    var ink by remember { mutableStateOf(sigInks[0]) }
    val strokes = remember { mutableStateListOf<SigStroke>() }
    val redo = remember { mutableStateListOf<SigStroke>() }
    val current = remember { mutableStateListOf<Offset>() }
    var penDp by remember { mutableStateOf(4f) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    var typed by remember { mutableStateOf("") }
    var fontIdx by remember { mutableStateOf(0) }
    var slant by remember { mutableStateOf(0.15f) }

    var source by remember { mutableStateOf<Bitmap?>(null) }
    var thr by remember { mutableStateOf(190f) }
    var recolor by remember { mutableStateOf(true) }

    var padSel by remember { mutableStateOf(1) }
    var widthSel by remember { mutableStateOf(1) }
    var transparent by remember { mutableStateOf(true) }
    var msg by remember { mutableStateOf<String?>(null) }

    if (onBack != null) BackHandler { onBack() }

    val drawnRaw = remember(strokes.size, canvasSize) { sigRenderDrawn(strokes.toList(), canvasSize) }
    val typedRaw = remember(typed, fontIdx, ink, slant) {
        sigRenderText(typed, sigFonts[fontIdx].second(), ink.toArgb(), slant)
    }
    val upRaw = remember(source, thr, recolor, ink) {
        source?.let { sigCutout(it, thr.toInt(), recolor, ink.toArgb()) }
    }
    val raw = when (tab) { 0 -> drawnRaw; 1 -> typedRaw; else -> upRaw }
    val result = remember(raw, padSel, widthSel, transparent) {
        raw?.let { sigFinish(it, sigPads[padSel], sigWidths[widthSel], transparent) }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val b = sigLoad(context, uri)
            if (b == null) msg = "Could not open that image." else { source = b; msg = null }
        }
    }

    val saver = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("image/png")
    ) { uri ->
        val bmp = result
        if (uri != null && bmp != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.use {
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
                msg = null
                Toast.makeText(context, "Signature saved", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                msg = "Save failed: ${e.message}"
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Signature Maker") },
                navigationIcon = {
                    if (onBack != null) TextButton(onClick = { onBack() }) { Text("←") }
                }
            )
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            TabRow(selectedTabIndex = tab) {
                listOf("Draw", "Type", "Upload").forEachIndexed { i, t ->
                    Tab(selected = tab == i, onClick = { tab = i; msg = null }, text = { Text(t) })
                }
            }

            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // ink colour
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Ink")
                    sigInks.forEach { c ->
                        val sel = c == ink
                        Box(
                            Modifier.size(34.dp).clip(CircleShape).background(c)
                                .border(
                                    if (sel) 3.dp else 1.dp,
                                    if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                    CircleShape
                                )
                                .clickable { ink = c }
                        )
                    }
                }

                when (tab) {
                    0 -> {
                        Box(
                            Modifier.fillMaxWidth().height(260.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White)
                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                                .onSizeChanged { canvasSize = it }
                        ) {
                            Canvas(
                                Modifier.fillMaxSize().pointerInput(ink, penDp) {
                                    detectDragGestures(
                                        onDragStart = { o ->
                                            current.clear(); current.add(o); redo.clear()
                                        },
                                        onDragEnd = {
                                            if (current.isNotEmpty()) {
                                                strokes.add(SigStroke(current.toList(), ink.toArgb(), penDp * dens))
                                                current.clear()
                                            }
                                        },
                                        onDragCancel = { current.clear() },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            current.add(change.position)
                                        }
                                    )
                                }
                            ) {
                                val gy = size.height * 0.72f
                                drawLine(
                                    Color(0x33000000), Offset(24.dp.toPx(), gy),
                                    Offset(size.width - 24.dp.toPx(), gy), strokeWidth = 1.dp.toPx()
                                )
                                drawIntoCanvas { cv ->
                                    val nc = cv.nativeCanvas
                                    sigDrawStrokes(nc, strokes.toList())
                                    if (current.isNotEmpty()) {
                                        nc.drawPath(sigPath(current.toList()), sigPaint(ink.toArgb(), penDp * dens))
                                    }
                                }
                            }
                            if (strokes.isEmpty() && current.isEmpty()) {
                                Text("Sign here", Modifier.align(Alignment.Center), color = Color(0x55000000))
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { if (strokes.isNotEmpty()) redo.add(strokes.removeAt(strokes.lastIndex)) },
                                enabled = strokes.isNotEmpty(), modifier = Modifier.weight(1f)
                            ) { Text("Undo") }
                            OutlinedButton(
                                onClick = { if (redo.isNotEmpty()) strokes.add(redo.removeAt(redo.lastIndex)) },
                                enabled = redo.isNotEmpty(), modifier = Modifier.weight(1f)
                            ) { Text("Redo") }
                            OutlinedButton(
                                onClick = { strokes.clear(); redo.clear(); current.clear() },
                                enabled = strokes.isNotEmpty(), modifier = Modifier.weight(1f)
                            ) { Text("Clear") }
                        }
                        Text("Pen thickness: ${"%.1f".format(penDp)}")
                        Slider(value = penDp, onValueChange = { penDp = it }, valueRange = 1.5f..12f)
                    }

                    1 -> {
                        OutlinedTextField(
                            value = typed,
                            onValueChange = { typed = it.take(40) },
                            label = { Text("Type your name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            sigFonts.forEachIndexed { i, f ->
                                FilterChip(selected = fontIdx == i, onClick = { fontIdx = i }, label = { Text(f.first) })
                            }
                        }
                        Text("Slant")
                        Slider(value = slant, onValueChange = { slant = it }, valueRange = 0f..0.5f)
                    }

                    else -> {
                        Text(
                            "Sign on plain white paper, take a bright, flat photo, then pick it here. The paper is removed automatically.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { picker.launch("image/*") }, modifier = Modifier.weight(1f)) {
                                Text(if (source == null) "Choose image" else "Change image")
                            }
                            if (source != null) {
                                OutlinedButton(onClick = { source = null }, modifier = Modifier.weight(1f)) { Text("Remove") }
                            }
                        }
                        if (source != null) {
                            Text("Background removal")
                            Slider(value = thr, onValueChange = { thr = it }, valueRange = 60f..250f)
                            Text(
                                "Slide right if paper marks remain, left if the signature looks thin.",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("Use ink colour above", modifier = Modifier.weight(1f))
                                Switch(checked = recolor, onCheckedChange = { recolor = it })
                            }
                        }
                    }
                }

                msg?.let { Text(it, color = MaterialTheme.colorScheme.error) }

                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Result", style = MaterialTheme.typography.titleSmall)
                        if (result == null) {
                            Text("Nothing to export yet. Add a signature above.")
                        } else {
                            Box(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).sigChecker(),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    bitmap = result.asImageBitmap(),
                                    contentDescription = "Signature preview",
                                    modifier = Modifier.fillMaxWidth().heightIn(max = 200.dp).padding(8.dp),
                                    contentScale = ContentScale.Fit
                                )
                            }
                            Text("${result.width} × ${result.height} px · PNG", style = MaterialTheme.typography.labelMedium)

                            Text("Padding")
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                sigPadNames.forEachIndexed { i, n ->
                                    FilterChip(selected = padSel == i, onClick = { padSel = i }, label = { Text(n) })
                                }
                            }
                            Text("Width")
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                sigWidthNames.forEachIndexed { i, n ->
                                    FilterChip(selected = widthSel == i, onClick = { widthSel = i }, label = { Text(n) })
                                }
                            }
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("Transparent background", modifier = Modifier.weight(1f))
                                Switch(checked = transparent, onCheckedChange = { transparent = it })
                            }
                            Button(
                                onClick = { saver.launch("signature_${System.currentTimeMillis()}.png") },
                                modifier = Modifier.fillMaxWidth().height(52.dp)
                            ) { Text("Save PNG") }
                        }
                    }
                }
            }
        }
    }
}
