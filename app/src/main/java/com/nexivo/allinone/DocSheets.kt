package com.nexivo.allinone

import org.xmlpull.v1.XmlPullParser
import java.math.BigDecimal
import java.math.MathContext
import java.util.TreeMap

private fun num(v: String): String {
    val d = v.toDoubleOrNull() ?: return v
    if (d.isNaN() || d.isInfinite()) return v
    return BigDecimal(d).round(MathContext(10)).stripTrailingZeros().toPlainString()
}

private fun sheetFont(cols: Int) = if (cols > 14) 5.5f else if (cols > 9) 7f else if (cols > 5) 8.5f else 9.5f

fun readXlsx(files: Map<String, ByteArray>): List<Blk> {
    val shared = ArrayList<String>()
    files["xl/sharedStrings.xml"]?.let { b ->
        val p = Office.parser(b)
        var sb = StringBuilder()
        var inT = false
        while (p.next() != XmlPullParser.END_DOCUMENT) when (p.eventType) {
            XmlPullParser.START_TAG -> if (p.name == "si") sb = StringBuilder() else if (p.name == "t") inT = true
            XmlPullParser.TEXT -> if (inT) sb.append(p.text)
            XmlPullParser.END_TAG -> if (p.name == "t") inT = false else if (p.name == "si") shared.add(sb.toString())
        }
    }
    val names = ArrayList<String>()
    files["xl/workbook.xml"]?.let { b ->
        val p = Office.parser(b)
        while (p.next() != XmlPullParser.END_DOCUMENT)
            if (p.eventType == XmlPullParser.START_TAG && p.name == "sheet") names.add(p.att("name"))
    }
    val paths = files.keys.filter { Regex("xl/worksheets/sheet\\d+\\.xml").matches(it) }
        .sortedBy { n -> n.filter { it.isDigit() }.toInt() }
    if (paths.isEmpty()) throw Exception("No sheets found in this file.")
    val out = ArrayList<Blk>()
    paths.forEachIndexed { si, path ->
        val grid = TreeMap<Int, TreeMap<Int, String>>()
        val p = Office.parser(files.getValue(path))
        var ref = ""; var type = ""; var v = ""; var inV = false; var maxCol = 0
        while (p.next() != XmlPullParser.END_DOCUMENT) when (p.eventType) {
            XmlPullParser.START_TAG -> when (p.name) {
                "c" -> { ref = p.att("r"); type = p.att("t"); v = "" }
                "v", "t" -> inV = true
            }
            XmlPullParser.TEXT -> if (inV) v += p.text
            XmlPullParser.END_TAG -> when (p.name) {
                "v", "t" -> inV = false
                "c" -> if (v.isNotEmpty()) {
                    val text = when (type) {
                        "s" -> shared.getOrElse(v.toIntOrNull() ?: -1) { "" }
                        "b" -> if (v == "1") "TRUE" else "FALSE"
                        "str", "inlineStr", "e" -> v
                        else -> num(v)
                    }
                    val col = ref.takeWhile { it.isLetter() }.fold(0) { a, ch -> a * 26 + (ch.uppercaseChar() - 'A' + 1) } - 1
                    val row = ref.filter { it.isDigit() }.toIntOrNull() ?: 0
                    grid.getOrPut(row) { TreeMap() }[col.coerceAtLeast(0)] = text
                    maxCol = maxOf(maxCol, col)
                }
            }
        }
        if (grid.isNotEmpty()) {
            val cols = (maxCol + 1).coerceIn(1, 30)
            val rows = grid.values.take(3000).map { r -> (0 until cols).map { r[it] ?: "" } }
            if (out.isNotEmpty()) out.add(Blk.Break)
            out.add(Blk.Para(listOf(TextRun(names.getOrElse(si) { "Sheet ${si + 1}" }, bold = true, size = 15f)), gap = 8f))
            out.add(Blk.Table(rows, sheetFont(cols)))
            if (grid.size > 3000) out.add(Blk.Para(listOf(TextRun("(Showing the first 3000 rows)", italic = true, size = 9f))))
        }
    }
    return out
}

fun readCsv(text: String): List<Blk> {
    val first = text.lineSequence().firstOrNull() ?: ""
    val delim = if (first.count { it == ';' } > first.count { it == ',' }) ';' else ','
    val rows = ArrayList<List<String>>()
    var row = ArrayList<String>()
    val sb = StringBuilder()
    var quoted = false
    var i = 0
    while (i < text.length) {
        val ch = text[i]
        when {
            quoted && ch == '"' && i + 1 < text.length && text[i + 1] == '"' -> { sb.append('"'); i++ }
            ch == '"' -> quoted = !quoted
            !quoted && ch == delim -> { row.add(sb.toString()); sb.setLength(0) }
            !quoted && ch == '\n' -> { row.add(sb.toString().trimEnd('\r')); sb.setLength(0); rows.add(row); row = ArrayList() }
            else -> sb.append(ch)
        }
        i++
    }
    if (sb.isNotEmpty() || row.isNotEmpty()) { row.add(sb.toString()); rows.add(row) }
    val cols = rows.maxOfOrNull { it.size } ?: 1
    return listOf(Blk.Table(rows.take(5000), sheetFont(cols)))
}

fun readTxt(text: String): List<Blk> = text.lines().map { Blk.Para(listOf(TextRun(it, size = 11f)), gap = 2f) }
