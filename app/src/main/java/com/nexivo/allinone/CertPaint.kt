package com.nexivo.allinone

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri

/** Draws the certificate elements on any Android canvas (screen preview, PDF page or bitmap). */
object CertPaint {
    private fun has(color: Int) = (color ushr 24) != 0

    fun draw(cv: Canvas, els: List<CEl>, scale: Float) {
        cv.save()
        cv.scale(scale, scale)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val bp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        for (e in els) {
        if (e.rot != 0f) { cv.save(); cv.rotate(e.rot, e.px, e.py) }
        when (e.shape) {
            CShape.RECT -> {
                if (has(e.fill)) { p.style = Paint.Style.FILL; p.color = e.fill; cv.drawRect(e.x, e.y, e.x + e.w, e.y + e.h, p) }
                if (e.sw > 0f && has(e.stroke)) { p.style = Paint.Style.STROKE; p.strokeWidth = e.sw; p.color = e.stroke; cv.drawRect(e.x, e.y, e.x + e.w, e.y + e.h, p) }
            }
            CShape.LINE -> { p.style = Paint.Style.STROKE; p.strokeWidth = e.sw; p.color = e.stroke; cv.drawLine(e.x, e.y, e.x + e.w, e.y + e.h, p) }
            CShape.CIRCLE -> {
                if (has(e.fill)) { p.style = Paint.Style.FILL; p.color = e.fill; cv.drawCircle(e.x, e.y, e.w, p) }
                if (e.sw > 0f && has(e.stroke)) { p.style = Paint.Style.STROKE; p.strokeWidth = e.sw; p.color = e.stroke; cv.drawCircle(e.x, e.y, e.w, p) }
            }
            CShape.STAR -> {
                val path = Path()
                for (i in 0 until 10) {
                    val a = Math.toRadians(-90.0 + i * 36.0)
                    val r = if (i % 2 == 0) e.w else e.h
                    val px = (e.x + r * Math.cos(a)).toFloat()
                    val py = (e.y + r * Math.sin(a)).toFloat()
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
                p.style = Paint.Style.FILL; p.color = e.fill; cv.drawPath(path, p)
            }
            CShape.TEXT -> text(cv, p, e)
            CShape.IMAGE -> CLogos.get(e.text)?.let { cv.drawBitmap(it, null, RectF(e.x, e.y, e.x + e.w, e.y + e.h), bp) }
        }
        if (e.rot != 0f) cv.restore()
        }
        cv.restore()
    }

    private fun text(cv: Canvas, p: Paint, e: CEl) {
        val family = if (e.font == 1) Typeface.SANS_SERIF else Typeface.SERIF
        p.typeface = Typeface.create(family, (if (e.bold) Typeface.BOLD else 0) or (if (e.italic) Typeface.ITALIC else 0))
        p.style = Paint.Style.FILL
        p.color = e.fill
        p.letterSpacing = e.spacing
        p.textAlign = when (e.align) { 0 -> Paint.Align.LEFT; 2 -> Paint.Align.RIGHT; else -> Paint.Align.CENTER }
        val (size, lines) = CFit.layout(e.text, e.w, e.h, e.size, e.minSize, e.maxLines, 1.3f) { s, z -> p.textSize = z; p.measureText(s) }
        p.textSize = size
        var y = e.y - p.ascent()
        for (l in lines) { cv.drawText(l, e.x, y, p); y += size * 1.3f }
    }
}

object CertExport {
    fun bitmap(c: Cert, widthPx: Int): Bitmap {
        val (pw, ph) = CPage.pts(c.size, c.landscape)
        val bmp = Bitmap.createBitmap(widthPx, (widthPx.toLong() * ph / pw).toInt(), Bitmap.Config.ARGB_8888)
        bmp.eraseColor(0xFFFFFFFF.toInt())
        CertPaint.draw(Canvas(bmp), CLayout.build(c), widthPx / 1000f)
        return bmp
    }

    fun preview(c: Cert): Bitmap = bitmap(c, 1000)

    /** Vector PDF at the real paper size (text stays sharp at any zoom). */
    fun pdf(ctx: Context, uri: Uri, c: Cert) {
        val (w, h) = CPage.pts(c.size, c.landscape)
        val doc = PdfDocument()
        try {
            val page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, 1).create())
            CertPaint.draw(page.canvas, CLayout.build(c), w / 1000f)
            doc.finishPage(page)
            ctx.contentResolver.openOutputStream(uri, "wt")!!.use { doc.writeTo(it) }
        } finally { doc.close() }
    }

    fun image(ctx: Context, uri: Uri, c: Cert, dpi: Int, jpg: Boolean) {
        val (pw, _) = CPage.pts(c.size, c.landscape)
        val bmp = bitmap(c, (pw * dpi / 72f).toInt())
        try {
            ctx.contentResolver.openOutputStream(uri, "wt")!!.use {
                bmp.compress(if (jpg) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG, 95, it)
            }
        } finally { bmp.recycle() }
    }
}
