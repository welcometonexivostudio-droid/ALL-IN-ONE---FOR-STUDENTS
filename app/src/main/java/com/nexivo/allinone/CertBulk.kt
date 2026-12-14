package com.nexivo.allinone

import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

/** Reads a CSV or XLSX table (offline) and turns every row into a certificate. */
object CBulk {
    const val MAX_ROWS = 500
    private val SYN = mapOf(
        "name" to listOf("name", "studentname", "student", "recipient", "recipientname", "fullname", "participant", "participantname"),
        "ach" to listOf("achievement", "position", "rank", "award", "result", "marks", "title"),
        "event" to listOf("event", "eventname", "competition", "workshop"),
        "org" to listOf("school", "schoolname", "organisation", "organization", "institute", "institution", "college", "company", "org"),
        "course" to listOf("course", "coursename", "programme", "program", "subject", "project"),
        "dur" to listOf("duration", "period", "term"),
        "loc" to listOf("location", "venue", "place", "city"),
        "cls" to listOf("class", "grade", "standard", "section", "year", "std"),
        "date" to listOf("date", "issuedate", "dateofissue", "eventdate"),
        "id" to listOf("id", "certificateid", "certid", "serial", "serialnumber", "number", "certificateno"),
        "body" to listOf("wording", "text", "description", "message", "body")
    )
    private fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    /** Which column feeds which certificate field. */
    fun mapColumns(header: List<String>): Map<String, Int> {
        val out = LinkedHashMap<String, Int>()
        for ((key, names) in SYN) {
            val i = header.indexOfFirst { norm(it) in names }
            if (i >= 0) out[key] = i
        }
        return out
    }

    fun parseCsv(raw: String): List<List<String>> {
        val s = raw.removePrefix("﻿")
        val first = s.lineSequence().firstOrNull { it.isNotBlank() } ?: return emptyList()
        val d = listOf(',', ';', '\t').maxByOrNull { ch -> first.count { it == ch } }!!
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>(); val cell = StringBuilder(); var q = false; var i = 0
        fun endCell() { row.add(cell.toString().trim()); cell.setLength(0) }
        fun endRow() { endCell(); if (row.any { it.isNotEmpty() }) rows.add(row); row = ArrayList() }
        while (i < s.length) {
            val ch = s[i]
            when {
                q && ch == '"' && i + 1 < s.length && s[i + 1] == '"' -> { cell.append('"'); i++ }
                ch == '"' -> q = !q
                !q && ch == d -> endCell()
                !q && ch == '\n' -> endRow()
                !q && ch == '\r' -> {}
                else -> cell.append(ch)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows
    }

    private fun unxml(s: String) = s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'")
        .replace(Regex("&#(\\d+);")) { it.groupValues[1].toInt().toChar().toString() }.replace("&amp;", "&")
    private fun texts(x: String) = Regex("<t[^>]*>([\\s\\S]*?)</t>").findAll(x).joinToString("") { unxml(it.groupValues[1]) }
    private fun col(ref: String): Int { var n = 0; for (ch in ref) { if (ch in 'A'..'Z') n = n * 26 + (ch - 'A' + 1) else break }; return n - 1 }

    private fun serialToDate(v: String): String {
        val n = v.toDoubleOrNull() ?: return v
        if (n < 20000 || n > 80000) return v
        val c = java.util.GregorianCalendar(java.util.TimeZone.getTimeZone("UTC")).apply { set(1899, 11, 30, 0, 0, 0); add(java.util.Calendar.DAY_OF_YEAR, n.toInt()) }
        val m = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")
        return "${c.get(java.util.Calendar.DAY_OF_MONTH)} ${m[c.get(java.util.Calendar.MONTH)]} ${c.get(java.util.Calendar.YEAR)}"
    }

    fun parseXlsx(input: InputStream): List<List<String>> {
        val files = HashMap<String, String>()
        ZipInputStream(input).use { z ->
            var e = z.nextEntry
            while (e != null) {
                if (e.name == "xl/sharedStrings.xml" || e.name.startsWith("xl/worksheets/sheet")) files[e.name] = String(z.readBytes(), Charsets.UTF_8)
                e = z.nextEntry
            }
        }
        val shared = Regex("<si[ >][\\s\\S]*?</si>|<si/>").findAll(files["xl/sharedStrings.xml"] ?: "").map { texts(it.value) }.toList()
        val sheet = files.keys.filter { it.endsWith(".xml") && it.startsWith("xl/worksheets/sheet") }.sortedWith(compareBy<String>({ it.length }, { it })).firstOrNull()?.let { files[it] } ?: return emptyList()
        val rows = ArrayList<List<String>>()
        for (r in Regex("<row[ >][\\s\\S]*?</row>").findAll(sheet)) {
            val cells = ArrayList<String>()
            for (c in Regex("<c ([^>]*?)(?:/>|>([\\s\\S]*?)</c>)").findAll(r.value)) {
                val at = c.groupValues[1]; val inner = c.groupValues[2]
                val idx = col(Regex("r=\"([A-Z]+)\\d+\"").find(at)?.groupValues?.get(1) ?: "")
                val t = Regex("t=\"(\\w+)\"").find(at)?.groupValues?.get(1) ?: ""
                val v = Regex("<v>([\\s\\S]*?)</v>").find(inner)?.groupValues?.get(1) ?: ""
                val txt = when (t) { "s" -> shared.getOrElse(v.toIntOrNull() ?: -1) { "" }; "inlineStr" -> texts(inner); "str" -> unxml(v); else -> unxml(v) }.trim()
                val at2 = if (idx >= 0) idx else cells.size
                while (cells.size < at2) cells.add("")
                if (cells.size == at2) cells.add(txt) else cells[at2] = txt
            }
            if (cells.any { it.isNotEmpty() }) rows.add(cells)
        }
        return rows
    }

    class Result(val certs: List<Cert>, val mapped: List<String>, val total: Int, val skipped: Int)

    /** First table row = headers. Cells fill the template; empty cells keep the template value. */
    fun build(table: List<List<String>>, tpl: Cert, autoId: Boolean, idPrefix: String): Result {
        if (table.size < 2) return Result(emptyList(), emptyList(), 0, 0)
        val map = mapColumns(table[0])
        val data = table.drop(1)
        val out = ArrayList<Cert>()
        for ((n, row) in data.withIndex()) {
            if (out.size >= MAX_ROWS) break
            fun g(k: String) = map[k]?.let { row.getOrNull(it) }?.trim().orEmpty()
            fun pick(k: String, old: String) = g(k).ifEmpty { old }
            val dateCell = map["date"]?.let { row.getOrNull(it) }.orEmpty()
            val c = tpl.copy(
                name = pick("name", ""), achievement = pick("ach", tpl.achievement), event = pick("event", tpl.event), org = pick("org", tpl.org),
                course = pick("course", tpl.course), duration = pick("dur", tpl.duration), location = pick("loc", tpl.location),
                cls = pick("cls", tpl.cls), date = if (dateCell.isNotBlank()) serialToDate(dateCell.trim()) else tpl.date,
                body = pick("body", tpl.body), certId = pick("id", if (autoId) "$idPrefix-%03d".format(n + 1) else tpl.certId)
            )
            out.add(c)
        }
        return Result(out, map.keys.toList(), data.size, data.size - out.size)
    }

    fun fileNames(certs: List<Cert>, safe: (String, String) -> String) =
        certs.mapIndexed { i, c -> "%03d_%s.pdf".format(i + 1, safe(c.name.ifBlank { "certificate" }, "certificate")) }

    const val SAMPLE = "Name,Achievement,Event,School,Date,Class\nAarav Sharma,First Prize,Annual Science Fair,Nexivo Public School,12 December 2026,Class 9\n\"Meera Iyer\",Second Prize,Annual Science Fair,Nexivo Public School,12 December 2026,Class 10\nRohan Das,Participation,Annual Science Fair,Nexivo Public School,12 December 2026,Class 9\n"
}
