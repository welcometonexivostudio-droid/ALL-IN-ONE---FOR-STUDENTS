package com.nexivo.allinone

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.AbsoluteSizeSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import androidx.core.graphics.ColorUtils
import org.xmlpull.v1.XmlPullParser
import java.io.OutputStream
import kotlin.math.min

class SlideItem(val x: Float, val y: Float, val w: Float, val h: Float, val fill: Int?, val bmp: Bitmap?, val paras: List<Blk.Para>)
class SlideDeck(val w: Float, val h: Float, val pages: List<List<SlideItem>>)

fun readPptx(files: Map<String, ByteArray>): SlideDeck {
    var sw = 960f
    var sh = 540f
    files["ppt/presentation.xml"]?.let { b ->
        val p = Office.parser(b)
        while (p.next() != XmlPullParser.END_DOCUMENT)
            if (p.eventType == XmlPullParser.START_TAG && p.name == "p:sldSz") {
                sw = (p.att("cx").toFloatOrNull() ?: 12192000f) / 12700f
                sh = (p.att("cy").toFloatOrNull() ?: 6858000f) / 12700f
            }
    }
    val names = files.keys.filter { Regex("ppt/slides/slide\\d+\\.xml").matches(it) }
        .sortedBy { n -> n.filter { it.isDigit() }.toInt() }
    if (names.isEmpty()) throw Exception("No slides found in this file.")
    val pages = names.map { name ->
        val rel = Office.rels(files, name.replace("slides/", "slides/_rels/") + ".rels")
        val items = ArrayList<SlideItem>()
        val p = Office.parser(files.getValue(name))
        var inShape = false; var title = false; var hasOff = false
        var x = 0f; var y = 0f; var cw = 0f; var ch = 0f
        var fill: Int? = null
        var bmp: Bitmap? = null
        var paras = ArrayList<Blk.Para>(); var runs = ArrayList<TextRun>(); var align = 0; var bullet = false
        var inRPr = false; var inLn = false; var inSpPr = false; var inText = false
        var bold = false; var ital = false; var sz = 0f; var rcol = Color.BLACK
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            when (p.eventType) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "p:sp", "p:pic" -> { inShape = true; title = false; hasOff = false; fill = null; bmp = null; paras = ArrayList() }
                    "p:ph" -> title = p.att("type") == "title" || p.att("type") == "ctrTitle"
                    "p:spPr" -> inSpPr = true
                    "a:ln" -> inLn = true
                    "a:off" -> if (inShape && !hasOff) {
                        x = (p.att("x").toFloatOrNull() ?: 0f) / 12700f; y = (p.att("y").toFloatOrNull() ?: 0f) / 12700f; hasOff = true
                    }
                    "a:ext" -> if (inShape && p.att("cx").isNotEmpty()) {
                        cw = (p.att("cx").toFloatOrNull() ?: 0f) / 12700f; ch = (p.att("cy").toFloatOrNull() ?: 0f) / 12700f
                    }
                    "a:srgbClr" -> { val c = Office.color(p.att("val")); if (inRPr) rcol = c else if (inSpPr && !inLn) fill = c }
                    "a:blip" -> if (inShape) bmp = Office.bitmap(files["ppt/" + (rel[p.att("r:embed")] ?: "").removePrefix("../")])
                    "a:p" -> { runs = ArrayList(); align = 0; bullet = false }
                    "a:pPr" -> align = when (p.att("algn")) { "ctr" -> 1; "r" -> 2; else -> 0 }
                    "a:buChar" -> bullet = true
                    "a:r" -> { bold = false; ital = false; sz = 0f; rcol = Color.BLACK }
                    "a:rPr" -> { inRPr = true; sz = (p.att("sz").toFloatOrNull() ?: 0f) / 100f; bold = p.att("b") == "1"; ital = p.att("i") == "1" }
                    "a:t" -> inText = true
                    "a:br" -> runs.add(TextRun("\n"))
                }
                XmlPullParser.TEXT -> if (inText && inShape)
                    runs.add(TextRun(p.text, bold, ital, false, if (sz > 0f) sz else if (title) 32f else 18f, rcol))
                XmlPullParser.END_TAG -> when (p.name) {
                    "a:t" -> inText = false
                    "a:rPr" -> inRPr = false
                    "a:ln" -> inLn = false
                    "p:spPr" -> inSpPr = false
                    "a:p" -> if (inShape) paras.add(Blk.Para(runs, align, bullet, 4f))
                    "p:sp", "p:pic" -> if (inShape) {
                        if (bmp != null || fill != null || paras.any { pa -> pa.runs.any { it.text.isNotBlank() } }) {
                            val f = fill
                            val ps = if (f != null && ColorUtils.calculateLuminance(f) < 0.4)
                                paras.map { pa -> pa.copy(runs = pa.runs.map { r -> if (r.color == Color.BLACK) r.copy(color = Color.WHITE) else r }) }
                            else paras
                            items.add(SlideItem(
                                if (hasOff) x else sw * 0.06f,
                                if (hasOff) y else if (title) sh * 0.05f else sh * 0.24f,
                                if (hasOff) cw else sw * 0.88f,
                                if (hasOff) ch else if (title) sh * 0.16f else sh * 0.66f,
                                f, bmp, ps
                            ))
                        }
                        inShape = false
                    }
                }
            }
        }
        items
    }
    return SlideDeck(sw, sh, pages)
}

object PptxPdf {
    private fun layoutFor(item: SlideItem, k: Float): StaticLayout {
        val sb = SpannableStringBuilder()
        item.paras.forEachIndexed { pi, para ->
            if (pi > 0) sb.append('\n')
            if (para.bullet) sb.append("• ")
            for (r in para.runs) {
                val s = sb.length
                sb.append(r.text)
                val e = sb.length
                if (e > s) {
                    sb.setSpan(AbsoluteSizeSpan((r.size * k).coerceAtLeast(5f).toInt(), false), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    sb.setSpan(ForegroundColorSpan(r.color), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    val st = if (r.bold && r.italic) Typeface.BOLD_ITALIC else if (r.bold) Typeface.BOLD else if (r.italic) Typeface.ITALIC else Typeface.NORMAL
                    if (st != Typeface.NORMAL) sb.setSpan(StyleSpan(st), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
        }
        val align = when (item.paras.firstOrNull()?.align) {
            1 -> Layout.Alignment.ALIGN_CENTER; 2 -> Layout.Alignment.ALIGN_OPPOSITE; else -> Layout.Alignment.ALIGN_NORMAL
        }
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 18f }
        return StaticLayout.Builder.obtain(sb, 0, sb.length, paint, (item.w - 8f).toInt().coerceAtLeast(10)).setAlignment(align).build()
    }

    fun write(deck: SlideDeck, out: OutputStream, tick: (Int, Int) -> Unit) {
        val doc = PdfDocument()
        deck.pages.forEachIndexed { i, items ->
            val page = doc.startPage(PdfDocument.PageInfo.Builder(deck.w.toInt(), deck.h.toInt(), i + 1).create())
            val c = page.canvas
            c.drawColor(Color.WHITE)
            for (item in items) {
                item.fill?.let { col -> c.drawRect(item.x, item.y, item.x + item.w, item.y + item.h, Paint().apply { color = col }) }
                item.bmp?.let { b ->
                    val k = min(item.w / b.width, item.h / b.height)
                    val dw = b.width * k
                    val dh = b.height * k
                    c.drawBitmap(b, null, RectF(item.x + (item.w - dw) / 2, item.y + (item.h - dh) / 2, item.x + (item.w + dw) / 2, item.y + (item.h + dh) / 2), Paint(Paint.FILTER_BITMAP_FLAG))
                }
                if (item.paras.any { pa -> pa.runs.any { it.text.isNotBlank() } }) {
                    var k = 1f
                    var layout = layoutFor(item, k)
                    repeat(4) {
                        if (item.h > 0f && layout.height > item.h) { k *= item.h / layout.height * 0.95f; layout = layoutFor(item, k) }
                    }
                    c.save(); c.translate(item.x + 4f, item.y + 2f); layout.draw(c); c.restore()
                }
            }
            doc.finishPage(page)
            tick(i + 1, deck.pages.size)
        }
        try { doc.writeTo(out) } finally { doc.close() }
    }
}
