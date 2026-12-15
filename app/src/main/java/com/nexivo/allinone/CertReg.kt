package com.nexivo.allinone

/** Local registry of certificates issued from this phone, plus organisation profiles. Everything stays on the phone. */
object CReg {
    const val MAX = 2000
    class Verdict(val ok: Boolean, val title: String, val detail: String)

    fun add(list: List<Map<String, String>>, certs: List<Cert>, now: Long): List<Map<String, String>> {
        val fresh = certs.filter { it.certId.isNotBlank() }.map {
            mapOf("id" to it.certId.trim(), "name" to it.name.trim(), "kind" to CKinds.all[it.kind.coerceIn(0, CKinds.all.size - 1)].label, "org" to it.org.trim(),
                "date" to it.date.trim(), "code" to CQr.code(it.certId.trim(), it.name.trim(), it.date.trim(), it.org.trim()), "ts" to "$now")
        }
        val ids = fresh.map { it["id"]!!.lowercase() }.toSet()
        return (fresh + list.filter { it["id"].orEmpty().lowercase() !in ids }).take(MAX)
    }

    /** Accepts the text inside a QR code (CERT:id|name|date|code) or just a certificate ID. */
    fun verify(list: List<Map<String, String>>, input: String): Verdict {
        val t = input.trim()
        if (t.isEmpty()) return Verdict(false, "Nothing to check", "Type or paste a certificate ID or the QR text.")
        val body = t.removePrefix("CERT:")
        val parts = body.split("|")
        val id = parts[0].trim()
        val e = list.firstOrNull { it["id"].orEmpty().equals(id, true) }
            ?: return Verdict(false, "Not found", "No certificate with ID \"$id\" in this phone's registry. It may have been issued on another device, or it may not be genuine.")
        val info = "${e["name"]} · ${e["kind"]} · ${e["org"]} · ${e["date"]}"
        if (parts.size < 4) return Verdict(true, "ID found", "Issued from this phone: $info")
        val sameCode = parts[3].trim().equals(e["code"], true)
        val sameFields = parts[1].trim().equals(e["name"].orEmpty().take(parts[1].trim().length), true) && parts[2].trim().equals(e["date"], true)
        return if (sameCode && sameFields) Verdict(true, "Matches the registry", "Issued from this phone: $info")
        else Verdict(false, "Details do not match", "The ID exists, but the name, date or check code differs from the registry entry ($info). The certificate may have been changed.")
    }

    private fun q(s: String) = "\"" + s.replace("\"", "\"\"") + "\""
    fun csv(list: List<Map<String, String>>): String =
        "ID,Name,Type,Organisation,Date,Check code\n" + list.joinToString("\n") { e -> listOf("id", "name", "kind", "org", "date", "code").joinToString(",") { q(e[it].orEmpty()) } } + "\n"

    fun prefixOf(org: String): String =
        org.trim().split(Regex("\\s+")).filter { it.firstOrNull()?.isLetter() == true }.take(4).joinToString("") { it.first().uppercase() }.ifBlank { "CERT" }
    fun seqId(prefix: String, year: String, n: Int) = "$prefix-$year-%04d".format(n)
}

object COrg {
    fun save(list: List<Map<String, String>>, c: Cert): List<Map<String, String>> {
        val name = c.org.trim().ifBlank { return list }
        val m = mapOf("n" to name, "org" to c.org.trim(), "s1n" to c.s1Name, "s1r" to c.s1Role, "s2n" to c.s2Name, "s2r" to c.s2Role, "pre" to CReg.prefixOf(c.org),
            "style" to "${c.style}", "size" to c.size, "land" to "${c.landscape}", "seal" to "${c.seal}", "qr" to "${c.qr}")
        return (listOf(m) + list.filter { !it["n"].orEmpty().equals(name, true) }).take(12)
    }
    fun apply(c: Cert, m: Map<String, String>) = c.copy(org = m["org"] ?: c.org, s1Name = m["s1n"] ?: "", s1Role = m["s1r"] ?: "", s2Name = m["s2n"] ?: "", s2Role = m["s2r"] ?: "",
        style = m["style"]?.toIntOrNull() ?: c.style, size = m["size"] ?: c.size, landscape = m["land"] != "false", seal = m["seal"] != "false", qr = m["qr"] == "true")
}
