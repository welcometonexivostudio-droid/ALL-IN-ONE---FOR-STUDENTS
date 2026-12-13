package com.nexivo.allinone

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.util.Matrix
import java.io.File
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class NumStyle(val label: String) {
    ARABIC("1 2 3"), ROMAN_L("i ii iii"), ROMAN_U("I II III"), ALPHA_L("a b c"), ALPHA_U("A B C")
}
enum class NumFont(val label: String) { SANS("Sans"), SERIF("Serif"), MONO("Mono") }

/** slots = header left, centre, right, then footer left, centre, right. */
data class NumCfg(
    val slots: List<String> = listOf("", "", "", "", "Page {p} of {t}", ""),
    val style: NumStyle = NumStyle.ARABIC, val start: Int = 1, val from: Int = 1, val to: Int = 0,
    val skipFirst: Boolean = false, val mirror: Boolean = false, val rule: Boolean = false,
    val font: NumFont = NumFont.SANS, val bold: Boolean = false, val size: Float = 11f,
    val color: Int = 0xFF444444.toInt(), val vMargin: Float = 28f, val hMargin: Float = 40f
)

object NumFmt {
    private val R = listOf(1000 to "m", 900 to "cm", 500 to "d", 400 to "cd", 100 to "c", 90 to "xc",
        50 to "l", 40 to "xl", 10 to "x", 9 to "ix", 5 to "v", 4 to "iv", 1 to "i")

    fun roman(n: Int): String {
        var x = n
        val sb = StringBuilder()
        for ((v, s) in R) while (x >= v) { sb.append(s); x -= v }
        return sb.toString()
    }

    fun alpha(n: Int): String {
        var x = n
        val sb = StringBuilder()
        while (x > 0) { x--; sb.insert(0, 'a' + x % 26); x /= 26 }
        return sb.toString()
    }

    fun number(n: Int, s: NumStyle): String = if (n < 1 && s != NumStyle.ARABIC) "" else when (s) {
        NumStyle.ARABIC -> n.toString()
        NumStyle.ROMAN_L -> roman(n)
        NumStyle.ROMAN_U -> roman(n).uppercase()
        NumStyle.ALPHA_L -> alpha(n)
        NumStyle.ALPHA_U -> alpha(n).uppercase()
    }

    fun last(c: NumCfg, pages: Int) = if (c.to in c.from..pages) c.to else pages
    fun printed(c: NumCfg, i: Int, pages: Int) = (i + 1) in c.from..last(c, pages) && !(c.skipFirst && i == 0)

    /** Final text of the six slots for page index [i]. */
    fun texts(c: NumCfg, i: Int, pages: Int, name: String): List<String> {
        if (!printed(c, i, pages)) return List(6) { "" }
        val n = c.start + i - (c.from - 1)
        val t = c.start + last(c, pages) - c.from
        val date = SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date())
        val even = (i + 1) % 2 == 0
        return List(6) { s ->
            val col = if (c.mirror && even) 2 - s % 3 else s % 3
            c.slots[s / 3 * 3 + col].replace("{p}", number(n, c.style)).replace("{t}", number(t, c.style))
                .replace("{name}", name).replace("{date}", date)
        }
    }
}

class NumDraw(val text: String, val x: Float, val y: Float)
class NumLayout(val texts: List<NumDraw>, val rules: List<FloatArray>)

/** Positions in "visual" points, origin bottom-left, as the page looks when opened. */
fun numLayout(c: NumCfg, tx: List<String>, vw: Float, vh: Float, width: (String) -> Float): NumLayout {
    val ds = ArrayList<NumDraw>()
    val rules = ArrayList<FloatArray>()
    for (s in 0..5) {
        val t = tx[s]
        if (t.isBlank()) continue
        val w = width(t)
        val x = when (s % 3) { 0 -> c.hMargin; 1 -> (vw - w) / 2; else -> vw - c.hMargin - w }
        ds.add(NumDraw(t, x, if (s < 3) vh - c.vMargin - c.size * 0.8f else c.vMargin))
    }
    if (c.rule) for (row in 0..1) if ((0..2).any { tx[row * 3 + it].isNotBlank() }) {
        val y = if (row == 0) vh - c.vMargin - c.size * 1.15f else c.vMargin + c.size + 3f
        rules.add(floatArrayOf(c.hMargin, y, vw - c.hMargin, y))
    }
    return NumLayout(ds, rules)
}

object NumPreview {
    fun face(c: NumCfg): Typeface = Typeface.create(
        when (c.font) { NumFont.SANS -> Typeface.SANS_SERIF; NumFont.SERIF -> Typeface.SERIF; NumFont.MONO -> Typeface.MONOSPACE },
        if (c.bold) Typeface.BOLD else Typeface.NORMAL
    )

    fun draw(cv: Canvas, c: NumCfg, tx: List<String>, vw: Float, vh: Float, canvasW: Float) {
        val k = canvasW / vw
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = face(c); textSize = c.size * k; color = c.color; strokeWidth = maxOf(1f, k * 0.6f)
        }
        val lay = numLayout(c, tx, vw, vh) { p.measureText(it) / k }
        for (d in lay.texts) cv.drawText(d.text, d.x * k, (vh - d.y) * k, p)
        for (r in lay.rules) cv.drawLine(r[0] * k, (vh - r[1]) * k, r[2] * k, (vh - r[3]) * k, p)
    }
}

object NumApply {
    fun font(c: NumCfg): PDType1Font = when (c.font) {
        NumFont.SANS -> if (c.bold) PDType1Font.HELVETICA_BOLD else PDType1Font.HELVETICA
        NumFont.SERIF -> if (c.bold) PDType1Font.TIMES_BOLD else PDType1Font.TIMES_ROMAN
        NumFont.MONO -> if (c.bold) PDType1Font.COURIER_BOLD else PDType1Font.COURIER
    }

    /** The standard PDF fonts only cover Latin text; anything else becomes '?'. */
    fun clean(f: PDFont, t: String): String = buildString {
        for (ch in t) { try { f.encode(ch.toString()); append(ch) } catch (e: Exception) { append('?') } }
    }

    fun run(context: Context, src: File, c: NumCfg, name: String, out: OutputStream, tick: (Float) -> Unit) {
        PDFBoxResourceLoader.init(context.applicationContext)
        val f = font(c)
        val r = (c.color shr 16) and 255
        val g = (c.color shr 8) and 255
        val b = c.color and 255
        PDDocument.load(src).use { doc ->
            val n = doc.numberOfPages
            for (i in 0 until n) {
                tick(i / n.toFloat())
                val tx = NumFmt.texts(c, i, n, name).map { clean(f, it) }
                if (tx.all { it.isBlank() }) continue
                val pg = doc.getPage(i)
                val box = pg.cropBox
                val rot = ((pg.rotation % 360) + 360) % 360
                val cw = box.width
                val ch = box.height
                val vw = if (rot % 180 == 0) cw else ch
                val vh = if (rot % 180 == 0) ch else cw
                val lay = numLayout(c, tx, vw, vh) { f.getStringWidth(it) / 1000f * c.size }
                // visual point (origin bottom-left) -> page user space, undoing /Rotate
                fun user(x: Float, y: Float): FloatArray = when (rot) {
                    90 -> floatArrayOf(box.lowerLeftX + cw - y, box.lowerLeftY + x)
                    180 -> floatArrayOf(box.lowerLeftX + cw - x, box.lowerLeftY + ch - y)
                    270 -> floatArrayOf(box.lowerLeftX + y, box.lowerLeftY + ch - x)
                    else -> floatArrayOf(box.lowerLeftX + x, box.lowerLeftY + y)
                }
                PDPageContentStream(doc, pg, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    cs.setFont(f, c.size)
                    cs.setNonStrokingColor(r, g, b)
                    for (d in lay.texts) {
                        val u = user(d.x, d.y)
                        cs.beginText()
                        cs.setTextMatrix(Matrix.getRotateInstance(Math.toRadians(rot.toDouble()), u[0], u[1]))
                        cs.showText(d.text)
                        cs.endText()
                    }
                    cs.setStrokingColor(r, g, b)
                    cs.setLineWidth(0.5f)
                    for (l in lay.rules) {
                        val a = user(l[0], l[1])
                        val z = user(l[2], l[3])
                        cs.moveTo(a[0], a[1]); cs.lineTo(z[0], z[1]); cs.stroke()
                    }
                }
            }
            doc.save(out)
        }
    }
}
