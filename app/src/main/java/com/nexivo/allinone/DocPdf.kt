package com.nexivo.allinone

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.OutputStream

data class TextRun(
    val text: String, val bold: Boolean = false, val italic: Boolean = false,
    val underline: Boolean = false, val size: Float = 11f, val color: Int = Color.BLACK
)

sealed class Blk {
    /** align: 0 left, 1 centre, 2 right */
    data class Para(val runs: List<TextRun>, val align: Int = 0, val bullet: Boolean = false, val gap: Float = 6f) : Blk()
    data class Table(val rows: List<List<String>>, val fontSize: Float = 9.5f) : Blk()
    data class Pic(val bmp: Bitmap) : Blk()
    object Break : Blk()
}

class PdfFlow(val w: Float, val h: Float, val margin: Float = 48f) {
    private val doc = PdfDocument()
    private var page: PdfDocument.Page? = null
    private var count = 0
    lateinit var canvas: Canvas
    var y = margin
    val cw get() = w - 2 * margin

    private fun newPage() {
        page?.let { doc.finishPage(it) }
        val p = doc.startPage(PdfDocument.PageInfo.Builder(w.toInt(), h.toInt(), ++count).create())
        page = p; canvas = p.canvas; y = margin
    }
    fun ensure(need: Float) { if (page == null || y + need > h - margin) newPage() }
    fun pageBreak() { if (page != null) y = h }

    private fun paintFor(r: TextRun) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = r.size; color = r.color; isUnderlineText = r.underline
        typeface = Typeface.create(
            Typeface.DEFAULT,
            if (r.bold && r.italic) Typeface.BOLD_ITALIC else if (r.bold) Typeface.BOLD else if (r.italic) Typeface.ITALIC else Typeface.NORMAL
        )
    }

    private class Word(val text: String, val paint: Paint, val size: Float) {
        val width = paint.measureText(text)
        val bare = paint.measureText(text.trimEnd())
    }

    fun para(p: Blk.Para) {
        val indent = if (p.bullet) 16f else 0f
        val avail = cw - indent
        val words = ArrayList<Word>()
        for (r in p.runs) {
            val paint = paintFor(r)
            r.text.split('\n').forEachIndexed { li, seg ->
                if (li > 0) words.add(Word("\n", paint, r.size))
                val parts = seg.split(' ')
                parts.forEachIndexed { i, part ->
                    var token = part
                    val tail = if (i < parts.size - 1) " " else ""
                    while (paint.measureText(token) > avail && token.length > 1) {
                        val k = paint.breakText(token, true, avail, null).coerceAtLeast(1)
                        words.add(Word(token.substring(0, k), paint, r.size)); token = token.substring(k)
                    }
                    if (token.isNotEmpty() || tail.isNotEmpty()) words.add(Word(token + tail, paint, r.size))
                }
            }
        }
        var line = ArrayList<Word>()
        var lw = 0f
        var first = true
        fun flush() {
            val size = line.maxOfOrNull { it.size } ?: (p.runs.firstOrNull()?.size ?: 11f)
            val lh = size * 1.25f
            ensure(lh)
            val shown = lw - (line.lastOrNull()?.let { it.width - it.bare } ?: 0f)
            var x = margin + indent + when (p.align) { 1 -> (avail - shown) / 2; 2 -> avail - shown; else -> 0f }
            if (p.bullet && first) canvas.drawText("•", margin + 2f, y + size, paintFor(p.runs.firstOrNull() ?: TextRun("")))
            for (wd in line) { canvas.drawText(wd.text, x, y + size, wd.paint); x += wd.width }
            y += lh; line = ArrayList(); lw = 0f; first = false
        }
        for (wd in words) {
            if (wd.text == "\n") { flush(); continue }
            if (line.isNotEmpty() && lw + wd.bare > avail) flush()
            line.add(wd); lw += wd.width
        }
        if (line.isNotEmpty() || first) flush()
        y += p.gap
    }

    fun pic(b: Bitmap) {
        val s = minOf(cw / b.width, (h - 2 * margin) / b.height, 0.75f)
        val dw = b.width * s
        val dh = b.height * s
        ensure(dh)
        canvas.drawBitmap(b, null, RectF(margin + (cw - dw) / 2, y, margin + (cw + dw) / 2, y + dh), Paint(Paint.FILTER_BITMAP_FLAG))
        y += dh + 8f
    }

    fun finish(out: OutputStream) {
        if (page == null) newPage()
        doc.finishPage(page!!)
        try { doc.writeTo(out) } finally { doc.close() }
    }
}

fun wrapText(text: String, paint: Paint, maxW: Float): List<String> {
    val out = ArrayList<String>()
    for (para in text.split('\n')) {
        var line = ""
        for (word in para.split(' ')) {
            var wd = word
            while (paint.measureText(wd) > maxW && wd.length > 1) {
                val k = paint.breakText(wd, true, maxW, null).coerceAtLeast(1)
                if (line.isNotEmpty()) { out.add(line); line = "" }
                out.add(wd.substring(0, k)); wd = wd.substring(k)
            }
            val t = if (line.isEmpty()) wd else "$line $wd"
            if (line.isEmpty() || paint.measureText(t) <= maxW) line = t else { out.add(line); line = wd }
        }
        out.add(line)
    }
    return out
}

fun PdfFlow.table(t: Blk.Table) {
    val cols = t.rows.maxOfOrNull { it.size } ?: return
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = t.fontSize; color = Color.BLACK }
    val head = Paint(paint).apply { typeface = Typeface.DEFAULT_BOLD }
    val weights = FloatArray(cols) { c -> t.rows.maxOf { (it.getOrNull(c) ?: "").length.coerceIn(4, 28) }.toFloat() }
    val total = weights.sum()
    val widths = weights.map { it / total * cw }
    val grid = Paint().apply { style = Paint.Style.STROKE; strokeWidth = 0.6f; color = 0xFF9AA0A6.toInt() }
    val shade = Paint().apply { color = 0xFFEFF1F5.toInt() }
    val lh = t.fontSize * 1.25f
    t.rows.forEachIndexed { ri, row ->
        val cells = (0 until cols).map { c -> wrapText(row.getOrNull(c) ?: "", paint, widths[c] - 8f) }
        val rh = cells.maxOf { it.size } * lh + 8f
        ensure(rh)
        var x = margin
        for (c in 0 until cols) {
            if (ri == 0 && t.rows.size > 1) canvas.drawRect(x, y, x + widths[c], y + rh, shade)
            canvas.drawRect(x, y, x + widths[c], y + rh, grid)
            cells[c].forEachIndexed { li, s -> canvas.drawText(s, x + 4f, y + 4f + (li + 1) * lh - 3f, if (ri == 0) head else paint) }
            x += widths[c]
        }
        y += rh
    }
    y += 8f
}

object DocPdf {
    fun write(
        blocks: List<Blk>, out: OutputStream, letter: Boolean = false, landscape: Boolean = false,
        tick: (Int, Int) -> Unit = { _, _ -> }
    ) {
        val base = if (letter) 612f to 792f else 595f to 842f
        val f = if (landscape) PdfFlow(base.second, base.first) else PdfFlow(base.first, base.second)
        blocks.forEachIndexed { i, b ->
            when (b) {
                is Blk.Para -> f.para(b)
                is Blk.Table -> f.table(b)
                is Blk.Pic -> f.pic(b.bmp)
                Blk.Break -> f.pageBreak()
            }
            tick(i + 1, blocks.size)
        }
        f.finish(out)
    }
}

fun blocksText(blocks: List<Blk>): String = blocks.joinToString("\n") { b ->
    when (b) {
        is Blk.Para -> b.runs.joinToString("") { it.text }
        is Blk.Table -> b.rows.joinToString("\n") { it.joinToString("\t") }
        else -> ""
    }
}
