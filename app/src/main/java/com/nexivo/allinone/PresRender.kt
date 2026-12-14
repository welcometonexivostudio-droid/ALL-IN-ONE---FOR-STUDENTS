package com.nexivo.allinone

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.OutputStream
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

object PmRender {
    private fun face(font: Int, bold: Boolean, italic: Boolean): Typeface {
        val base = when (font) {
            1 -> Typeface.SERIF
            2 -> Typeface.MONOSPACE
            else -> Typeface.SANS_SERIF
        }
        val style = if (bold && italic) Typeface.BOLD_ITALIC else if (bold) Typeface.BOLD else if (italic) Typeface.ITALIC else Typeface.NORMAL
        return Typeface.create(base, style)
    }

    private fun layoutOf(e: PmEl, th: PmTheme, size: Float): StaticLayout {
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG)
        p.textSize = size
        p.color = PmData.textColor(e, th)
        p.typeface = face(th.font, e.bold, e.italic)
        val al = when (e.align) {
            1 -> Layout.Alignment.ALIGN_CENTER
            2 -> Layout.Alignment.ALIGN_OPPOSITE
            else -> Layout.Alignment.ALIGN_NORMAL
        }
        val txt = e.text
        return StaticLayout.Builder.obtain(txt, 0, txt.length, p, e.w.toInt().coerceAtLeast(10))
            .setAlignment(al).setLineSpacing(0f, 1.1f).build()
    }

    /** Text shrinks automatically until it fits inside its box. */
    private fun fit(e: PmEl, th: PmTheme): StaticLayout {
        var s = e.size
        var l = layoutOf(e, th, s)
        var n = 0
        while (l.height > e.h && s > 12f && n < 12) {
            s *= 0.92f
            l = layoutOf(e, th, s)
            n++
        }
        return l
    }

    private fun fillPaint(e: PmEl, th: PmTheme): Paint {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = PmData.fillColor(e, th)
        p.style = Paint.Style.FILL
        return p
    }

    private fun hint(c: Canvas, e: PmEl, msg: String) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 3f
        p.color = 0xFF9E9E9E.toInt()
        p.pathEffect = DashPathEffect(floatArrayOf(14f, 10f), 0f)
        c.drawRoundRect(RectF(e.x, e.y, e.x + e.w, e.y + e.h), 12f, 12f, p)
        val t = Paint(Paint.ANTI_ALIAS_FLAG)
        t.color = 0xFF9E9E9E.toInt()
        t.textSize = 28f
        t.textAlign = Paint.Align.CENTER
        c.drawText(msg, e.x + e.w / 2f, e.y + e.h / 2f + 10f, t)
    }

    private fun drawEl(c: Canvas, ctx: Context, e: PmEl, th: PmTheme, edit: Boolean) {
        when (e.kind) {
            0 -> {
                if (e.text.isEmpty()) {
                    if (edit) hint(c, e, "Tap to edit text")
                    return
                }
                val l = fit(e, th)
                val off = if (e.role == 3) maxOf(0f, (e.h - l.height) / 2f) else 0f
                c.save()
                c.translate(e.x, e.y + off)
                l.draw(c)
                c.restore()
            }
            1, 2, 3 -> {
                val p = fillPaint(e, th)
                val r = RectF(e.x, e.y, e.x + e.w, e.y + e.h)
                if (e.kind == 1) c.drawRect(r, p) else if (e.kind == 2) c.drawRoundRect(r, 28f, 28f, p) else c.drawOval(r, p)
            }
            4, 6 -> {
                val p = fillPaint(e, th)
                p.style = Paint.Style.STROKE
                val sw = maxOf(2f, e.size / 4f)
                p.strokeWidth = sw
                p.strokeCap = Paint.Cap.ROUND
                val x2 = e.x + e.w
                val y2 = e.y + e.h
                c.drawLine(e.x, e.y, x2, y2, p)
                if (e.kind == 6) {
                    val a = atan2(e.h, e.w)
                    val hl = 26f + sw * 2f
                    val path = Path()
                    path.moveTo(x2, y2)
                    path.lineTo(x2 - hl * cos(a - 0.45f), y2 - hl * sin(a - 0.45f))
                    path.lineTo(x2 - hl * cos(a + 0.45f), y2 - hl * sin(a + 0.45f))
                    path.close()
                    c.drawPath(path, fillPaint(e, th))
                }
            }
            5 -> {
                val b = PmImg.get(ctx, e.img)
                if (b == null) {
                    if (edit) hint(c, e, "Tap to add image")
                } else {
                    val k = minOf(e.w / b.width, e.h / b.height)
                    val dw = b.width * k
                    val dh = b.height * k
                    val dst = RectF(e.x + (e.w - dw) / 2f, e.y + (e.h - dh) / 2f, e.x + (e.w + dw) / 2f, e.y + (e.h + dh) / 2f)
                    c.drawBitmap(b, null, dst, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
                }
            }
        }
    }

    private fun drawSel(c: Canvas, e: PmEl, u: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.style = Paint.Style.STROKE
        p.color = 0xFF1E88E5.toInt()
        p.strokeWidth = 2.5f * u
        p.pathEffect = DashPathEffect(floatArrayOf(10f * u, 6f * u), 0f)
        c.drawRect(e.x - 4f * u, e.y - 4f * u, e.x + e.w + 4f * u, e.y + e.h + 4f * u, p)
        val f = Paint(Paint.ANTI_ALIAS_FLAG)
        f.color = 0xFF1E88E5.toInt()
        c.drawCircle(e.x + e.w, e.y + e.h, 9f * u, f)
    }

    /** Draws one slide in 1280 x 720 space. u = slide units per screen pixel (only used for selection marks). */
    fun draw(c: Canvas, ctx: Context, s: PmSlide, th: PmTheme, sel: Int, edit: Boolean, u: Float) {
        val bg = Paint()
        if (s.bg != 0) {
            bg.color = s.bg
        } else if (th.bg != th.bg2) {
            bg.shader = LinearGradient(0f, 0f, 0f, PmData.H, th.bg, th.bg2, Shader.TileMode.CLAMP)
        } else {
            bg.color = th.bg
        }
        c.drawRect(0f, 0f, PmData.W, PmData.H, bg)
        for (e in s.els) drawEl(c, ctx, e, th, edit)
        if (edit) {
            val e = s.els.firstOrNull { it.id == sel }
            if (e != null) drawSel(c, e, u)
        }
    }

    fun hit(s: PmSlide, x: Float, y: Float, pad: Float): PmEl? =
        s.els.lastOrNull { x >= it.x - pad && x <= it.x + it.w + pad && y >= it.y - pad && y <= it.y + it.h + pad }

    private fun themeOf(d: PmDeck): PmTheme = PmData.themes[d.theme.coerceIn(0, PmData.themes.size - 1)]

    /** All slides to a PDF (960 x 540 pages, text stays sharp). */
    fun pdf(ctx: Context, d: PmDeck, out: OutputStream) {
        val th = themeOf(d)
        val doc = PdfDocument()
        try {
            d.slides.forEachIndexed { i, s ->
                val pg = doc.startPage(PdfDocument.PageInfo.Builder(960, 540, i + 1).create())
                pg.canvas.scale(960f / PmData.W, 540f / PmData.H)
                draw(pg.canvas, ctx, s, th, -1, false, 1f)
                doc.finishPage(pg)
            }
            doc.writeTo(out)
        } finally {
            doc.close()
        }
    }

    /** One slide as a 1920 x 1080 picture. */
    fun bitmap(ctx: Context, s: PmSlide, th: PmTheme): Bitmap {
        val b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.scale(1920f / PmData.W, 1080f / PmData.H)
        draw(c, ctx, s, th, -1, false, 1f)
        return b
    }
}
