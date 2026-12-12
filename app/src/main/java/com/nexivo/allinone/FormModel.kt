package com.nexivo.allinone

import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.OutputStream
import kotlin.math.max

enum class FormKind { TEXT, CHECK, CROSS, SIGN }

// x, y = top-left corner, size = width. All are fractions of the page.
data class FormItem(
    val kind: FormKind, val x: Float, val y: Float, val size: Float,
    val text: String = "", val color: Int = Color.BLACK
)

object FormDraw {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    fun defaultSize(k: FormKind) = when (k) { FormKind.TEXT -> 0.028f; FormKind.SIGN -> 0.28f; else -> 0.03f }
    fun range(k: FormKind) = when (k) { FormKind.TEXT -> 0.012f..0.08f; FormKind.SIGN -> 0.08f..0.6f; else -> 0.015f..0.1f }

    fun bounds(a: FormItem, w: Float, h: Float, sig: Bitmap?): RectF {
        val l = a.x * w; val t = a.y * h; val s = a.size * w
        return when (a.kind) {
            FormKind.TEXT -> { p.reset(); p.textSize = s; RectF(l, t, l + max(p.measureText(a.text), s * 0.6f), t + s * 1.25f) }
            FormKind.SIGN -> RectF(l, t, l + s, t + s * (sig?.let { it.height / it.width.toFloat() } ?: 0.4f))
            else -> RectF(l, t, l + s, t + s)
        }
    }

    fun place(k: FormKind, q: PointF, asp: Float, sig: Bitmap?, text: String, color: Int): FormItem {
        val s = defaultSize(k)
        val hw = when (k) { FormKind.TEXT -> s * 1.25f; FormKind.SIGN -> s * (sig?.let { it.height / it.width.toFloat() } ?: 0.4f); else -> s }
        val wf = if (k == FormKind.TEXT) 0f else s
        return FormItem(k, (q.x - wf / 2).coerceIn(0f, 0.95f), (q.y - hw * asp / 2).coerceIn(0f, 0.97f), s, text, color)
    }

    fun hit(items: List<FormItem>, q: PointF, w: Float, h: Float, sig: Bitmap?): Int {
        val m = w * 0.02f
        for (i in items.indices.reversed()) {
            val b = bounds(items[i], w, h, sig)
            if (q.x * w in (b.left - m)..(b.right + m) && q.y * h in (b.top - m)..(b.bottom + m)) return i
        }
        return -1
    }

    fun all(c: Canvas, items: List<FormItem>, w: Float, h: Float, sig: Bitmap?, sel: Int = -1) {
        items.forEachIndexed { i, a ->
            val b = bounds(a, w, h, sig)
            val bw = b.width(); val bh = b.height()
            p.reset(); p.isAntiAlias = true; p.color = a.color
            when (a.kind) {
                FormKind.TEXT -> { p.textSize = a.size * w; c.drawText(a.text, b.left, b.top + a.size * w * 0.95f, p) }
                FormKind.CHECK, FormKind.CROSS -> {
                    p.style = Paint.Style.STROKE; p.strokeWidth = bw * 0.13f
                    p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
                    val path = Path()
                    if (a.kind == FormKind.CHECK) {
                        path.moveTo(b.left + bw * .1f, b.top + bh * .55f); path.lineTo(b.left + bw * .4f, b.bottom - bh * .1f)
                        path.lineTo(b.right - bw * .05f, b.top + bh * .1f)
                    } else {
                        path.moveTo(b.left + bw * .1f, b.top + bh * .1f); path.lineTo(b.right - bw * .1f, b.bottom - bh * .1f)
                        path.moveTo(b.right - bw * .1f, b.top + bh * .1f); path.lineTo(b.left + bw * .1f, b.bottom - bh * .1f)
                    }
                    c.drawPath(path, p)
                }
                FormKind.SIGN -> sig?.let {
                    p.isFilterBitmap = true; p.colorFilter = PorterDuffColorFilter(a.color, PorterDuff.Mode.SRC_IN)
                    c.drawBitmap(it, null, b, p)
                }
            }
            if (i == sel) {
                p.reset(); p.isAntiAlias = true; p.style = Paint.Style.STROKE; p.strokeWidth = max(2f, w * 0.003f)
                p.color = 0xFF1E88E5.toInt(); p.pathEffect = DashPathEffect(floatArrayOf(14f, 10f), 0f)
                c.drawRect(b.left - 6f, b.top - 6f, b.right + 6f, b.bottom + 6f, p)
            }
        }
    }
}

/** Turns signature strokes (pad pixels) into a tightly cropped transparent PNG-ready bitmap. */
fun signBitmap(strokes: List<List<PointF>>): Bitmap {
    val pts = strokes.flatten()
    val pad = 14f
    val l = pts.minOf { it.x } - pad
    val t = pts.minOf { it.y } - pad
    val bw = (pts.maxOf { it.x } - l + pad).toInt().coerceAtLeast(8)
    val bh = (pts.maxOf { it.y } - t + pad).toInt().coerceAtLeast(8)
    val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 6f; strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND; color = Color.BLACK
    }
    for (s in strokes) {
        if (s.size < 2) continue
        val path = Path().apply { moveTo(s[0].x - l, s[0].y - t); s.drop(1).forEach { lineTo(it.x - l, it.y - t) } }
        c.drawPath(path, p)
    }
    return bmp
}

object FormExport {
    /** Renders each page, draws the filled items on top and writes a new PDF. */
    fun save(src: File, marks: Map<Int, List<FormItem>>, sig: Bitmap?, quality: Float, out: OutputStream) {
        val fd = ParcelFileDescriptor.open(src, ParcelFileDescriptor.MODE_READ_ONLY)
        val r = PdfRenderer(fd)
        val doc = PdfDocument()
        try {
            for (i in 0 until r.pageCount) {
                r.openPage(i).use { pg ->
                    val w = pg.width
                    val h = pg.height
                    val s = minOf(quality, 2600f / max(w, h))
                    val bmp = Bitmap.createBitmap((w * s).toInt(), (h * s).toInt(), Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    pg.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                    FormDraw.all(Canvas(bmp), marks[i].orEmpty(), bmp.width.toFloat(), bmp.height.toFloat(), sig)
                    val page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, i + 1).create())
                    page.canvas.drawBitmap(bmp, null, RectF(0f, 0f, w.toFloat(), h.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
                    doc.finishPage(page)
                    bmp.recycle()
                }
            }
            doc.writeTo(out)
        } finally {
            doc.close(); r.close(); fd.close()
        }
    }
}
