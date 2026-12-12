package com.nexivo.allinone

import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.text.StaticLayout
import android.text.TextPaint
import java.io.File
import java.io.OutputStream
import kotlin.math.hypot
import kotlin.math.max

enum class AnnKind { HIGHLIGHT, UNDERLINE, DRAW, NOTE }

// Points are 0..1 fractions of the page, so the render size never matters.
class AnnItem(val kind: AnnKind, val color: Int, val pts: List<PointF>, val text: String = "")

object AnnDraw {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun all(c: Canvas, items: List<AnnItem>, w: Float, h: Float, firstNote: Int) {
        var n = firstNote
        val p = paint
        for (a in items) {
            val x = a.pts.map { it.x * w }
            val y = a.pts.map { it.y * h }
            p.reset(); p.isAntiAlias = true; p.color = a.color
            when (a.kind) {
                AnnKind.HIGHLIGHT -> { p.alpha = 100; c.drawRect(x.min(), y.min(), x.max(), y.max(), p) }
                AnnKind.UNDERLINE -> {
                    p.style = Paint.Style.STROKE; p.strokeWidth = max(2f, w * 0.004f)
                    c.drawLine(x.min(), y.max(), x.max(), y.max(), p)
                }
                AnnKind.DRAW -> {
                    p.style = Paint.Style.STROKE; p.strokeWidth = max(2f, w * 0.005f)
                    p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
                    val path = Path().apply { moveTo(x[0], y[0]); for (i in 1 until x.size) lineTo(x[i], y[i]) }
                    c.drawPath(path, p)
                }
                AnnKind.NOTE -> {
                    val r = w * 0.022f
                    c.drawCircle(x[0], y[0], r, p)
                    p.color = Color.BLACK; p.style = Paint.Style.STROKE; p.strokeWidth = r * 0.12f
                    c.drawCircle(x[0], y[0], r, p)
                    p.style = Paint.Style.FILL; p.textSize = r * 1.2f; p.textAlign = Paint.Align.CENTER
                    c.drawText("$n", x[0], y[0] + r * 0.42f, p); n++
                }
            }
        }
    }

    fun hit(a: AnnItem, q: PointF): Boolean = when (a.kind) {
        AnnKind.HIGHLIGHT, AnnKind.UNDERLINE ->
            q.x in (a.pts.minOf { it.x } - 0.02f)..(a.pts.maxOf { it.x } + 0.02f) &&
                q.y in (a.pts.minOf { it.y } - 0.02f)..(a.pts.maxOf { it.y } + 0.02f)
        else -> a.pts.any { hypot(it.x - q.x, it.y - q.y) < 0.035f }
    }
}

object AnnExport {
    /** Flattens the marks onto every page and writes a new PDF. Comments are listed on extra pages. */
    fun save(src: File, marks: Map<Int, List<AnnItem>>, out: OutputStream) {
        val fd = ParcelFileDescriptor.open(src, ParcelFileDescriptor.MODE_READ_ONLY)
        val r = PdfRenderer(fd)
        val doc = PdfDocument()
        val notes = ArrayList<String>()
        try {
            for (i in 0 until r.pageCount) {
                r.openPage(i).use { pg ->
                    val w = pg.width
                    val h = pg.height
                    val s = minOf(2f, 2600f / max(w, h))
                    val bmp = Bitmap.createBitmap((w * s).toInt(), (h * s).toInt(), Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    pg.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                    val items = marks[i].orEmpty()
                    AnnDraw.all(Canvas(bmp), items, bmp.width.toFloat(), bmp.height.toFloat(), notes.size + 1)
                    items.filter { it.kind == AnnKind.NOTE }.forEach { notes.add("(page ${i + 1}) ${it.text}") }
                    val page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, i + 1).create())
                    page.canvas.drawBitmap(bmp, null, RectF(0f, 0f, w.toFloat(), h.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
                    doc.finishPage(page)
                    bmp.recycle()
                }
            }
            notes.chunked(16).forEachIndexed { k, chunk ->
                val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, r.pageCount + k + 1).create())
                val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 13f; color = Color.BLACK }
                val txt = (if (k == 0) "Comments\n\n" else "") +
                    chunk.mapIndexed { j, t -> "${k * 16 + j + 1}. $t" }.joinToString("\n\n")
                page.canvas.translate(40f, 50f)
                StaticLayout.Builder.obtain(txt, 0, txt.length, tp, 515).build().draw(page.canvas)
                doc.finishPage(page)
            }
            doc.writeTo(out)
        } finally {
            doc.close(); r.close(); fd.close()
        }
    }
}
