package com.nexivo.allinone

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

fun XmlPullParser.att(name: String): String = getAttributeValue(null, name) ?: ""

object Office {
    /** Reads the wanted entries of a DOCX/PPTX/XLSX (they are all ZIP files). */
    fun unzip(context: Context, uri: Uri, want: (String) -> Boolean): Map<String, ByteArray> {
        val map = HashMap<String, ByteArray>()
        val input = context.contentResolver.openInputStream(uri) ?: throw Exception("Couldn't open the file.")
        ZipInputStream(input.buffered()).use { z ->
            var e = z.nextEntry
            while (e != null) {
                if (!e.isDirectory && want(e.name)) map[e.name] = z.readBytes()
                e = z.nextEntry
            }
        }
        if (map.isEmpty()) throw Exception("This isn't a valid Office file.")
        return map
    }

    fun parser(bytes: ByteArray): XmlPullParser = Xml.newPullParser().apply {
        setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        setInput(ByteArrayInputStream(bytes), "UTF-8")
    }

    fun rels(files: Map<String, ByteArray>, path: String): Map<String, String> {
        val out = HashMap<String, String>()
        val p = parser(files[path] ?: return out)
        while (p.next() != XmlPullParser.END_DOCUMENT)
            if (p.eventType == XmlPullParser.START_TAG && p.name == "Relationship") out[p.att("Id")] = p.att("Target")
        return out
    }

    fun bitmap(bytes: ByteArray?, maxSide: Int = 1600): Bitmap? {
        if (bytes == null) return null
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        var s = 1
        while (maxOf(o.outWidth, o.outHeight) / s > maxSide) s *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = s })
    }

    fun color(hex: String, fallback: Int = Color.BLACK): Int =
        try { Color.parseColor("#$hex") } catch (e: Exception) { fallback }
}

fun readDocx(files: Map<String, ByteArray>): List<Blk> {
    val out = ArrayList<Blk>()
    val rel = Office.rels(files, "word/_rels/document.xml.rels")
    val p = Office.parser(files["word/document.xml"] ?: throw Exception("This isn't a valid DOCX file."))
    var runs = ArrayList<TextRun>()
    var heading = 0; var bullet = false; var align = 0; var pageBreak = false
    var bold = false; var ital = false; var und = false; var size = 11f; var col = Color.BLACK
    var inText = false
    val pics = ArrayList<Bitmap>()
    var depth = 0
    var rows = ArrayList<List<String>>(); var cells = ArrayList<String>(); var cell = StringBuilder()
    fun flag(v: String) = v != "0" && v != "false"
    while (p.next() != XmlPullParser.END_DOCUMENT) {
        when (p.eventType) {
            XmlPullParser.START_TAG -> when (p.name) {
                "w:p" -> { runs = ArrayList(); heading = 0; bullet = false; align = 0; pageBreak = false }
                "w:pStyle" -> {
                    val v = p.att("w:val")
                    heading = if (v.startsWith("Heading")) (v.drop(7).toIntOrNull() ?: 1) else if (v == "Title") 1 else 0
                }
                "w:numPr" -> bullet = true
                "w:jc" -> align = when (p.att("w:val")) { "center" -> 1; "right", "end" -> 2; else -> 0 }
                "w:r" -> { bold = false; ital = false; und = false; size = 11f; col = Color.BLACK }
                "w:b" -> bold = flag(p.att("w:val"))
                "w:i" -> ital = flag(p.att("w:val"))
                "w:u" -> und = p.att("w:val") != "none"
                "w:sz" -> size = (p.att("w:val").toFloatOrNull() ?: 22f) / 2f
                "w:color" -> col = Office.color(p.att("w:val"))
                "w:t" -> inText = true
                "w:tab" -> if (depth == 0) runs.add(TextRun("    ", size = size))
                "w:br" -> if (p.att("w:type") == "page") pageBreak = true else if (depth == 0) runs.add(TextRun("\n", size = size))
                "a:blip" -> if (depth == 0) Office.bitmap(files["word/" + (rel[p.att("r:embed")] ?: "")])?.let { pics.add(it) }
                "w:tbl" -> depth++
                "w:tr" -> if (depth == 1) cells = ArrayList()
                "w:tc" -> if (depth == 1) cell = StringBuilder()
            }
            XmlPullParser.TEXT -> if (inText) {
                if (depth > 0) cell.append(p.text) else runs.add(TextRun(p.text, bold, ital, und, size, col))
            }
            XmlPullParser.END_TAG -> when (p.name) {
                "w:t" -> inText = false
                "w:p" -> if (depth > 0) cell.append('\n') else {
                    val hs = when (heading) { 0 -> 0f; 1 -> 20f; 2 -> 16f; 3 -> 14f; else -> 12f }
                    val rr = if (heading > 0) runs.map { it.copy(size = hs, bold = true) } else runs
                    out.add(Blk.Para(rr, align, bullet, if (heading > 0) 10f else 6f))
                    pics.forEach { out.add(Blk.Pic(it)) }
                    pics.clear()
                    if (pageBreak) out.add(Blk.Break)
                }
                "w:tc" -> if (depth == 1) cells.add(cell.toString().trim())
                "w:tr" -> if (depth == 1) rows.add(cells)
                "w:tbl" -> { depth--; if (depth == 0) { out.add(Blk.Table(rows)); rows = ArrayList() } }
            }
        }
    }
    return out
}
