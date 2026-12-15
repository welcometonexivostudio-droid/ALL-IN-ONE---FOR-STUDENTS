package com.nexivo.allinone

import java.security.MessageDigest

/** Small offline QR code maker (byte mode, error level M, versions 1 to 6 = up to 106 characters). */
object QrCode {
    private val DATA = intArrayOf(16, 28, 44, 64, 86, 108)
    private val BLOCKS = intArrayOf(1, 1, 1, 2, 2, 4)
    private val EC = intArrayOf(10, 16, 26, 18, 24, 16)
    const val MAX_BYTES = 106

    private fun mul(x: Int, y: Int): Int { var z = 0; for (i in 7 downTo 0) { z = (z shl 1) xor ((z ushr 7) * 0x11D); z = z xor (((y ushr i) and 1) * x) }; return z }
    private fun divisor(deg: Int): IntArray {
        val r = IntArray(deg); r[deg - 1] = 1; var root = 1
        repeat(deg) { for (j in r.indices) { r[j] = mul(r[j], root); if (j + 1 < r.size) r[j] = r[j] xor r[j + 1] }; root = mul(root, 2) }
        return r
    }
    private fun remainder(data: IntArray, div: IntArray): IntArray {
        val r = IntArray(div.size)
        for (b in data) { val f = b xor r[0]; for (i in 0 until r.size - 1) r[i] = r[i + 1]; r[r.size - 1] = 0; for (i in r.indices) r[i] = r[i] xor mul(div[i], f) }
        return r
    }

    /** Returns the dark/light grid (true = dark), or null if the text is longer than 106 bytes. */
    fun encode(text: String): Array<BooleanArray>? {
        val bytes = text.toByteArray(Charsets.UTF_8)
        val v = (1..6).firstOrNull { bytes.size <= DATA[it - 1] - 2 } ?: return null
        val cap = DATA[v - 1]
        val bits = ArrayList<Int>()
        fun put(x: Int, n: Int) { for (i in n - 1 downTo 0) bits.add((x ushr i) and 1) }
        put(4, 4); put(bytes.size, 8); bytes.forEach { put(it.toInt() and 255, 8) }
        put(0, minOf(4, cap * 8 - bits.size)); while (bits.size % 8 != 0) bits.add(0)
        val cw = IntArray(cap); for (i in 0 until bits.size / 8) for (k in 0..7) cw[i] = (cw[i] shl 1) or bits[i * 8 + k]
        var pad = 0xEC; for (i in bits.size / 8 until cap) { cw[i] = pad; pad = pad xor 0xFD }
        val nb = BLOCKS[v - 1]; val per = cap / nb; val div = divisor(EC[v - 1])
        val dBlocks = List(nb) { cw.copyOfRange(it * per, (it + 1) * per) }
        val eBlocks = dBlocks.map { remainder(it, div) }
        val all = ArrayList<Int>()
        for (i in 0 until per) dBlocks.forEach { all.add(it[i]) }
        for (i in 0 until EC[v - 1]) eBlocks.forEach { all.add(it[i]) }

        val n = 17 + 4 * v
        val m = Array(n) { BooleanArray(n) }; val fn = Array(n) { BooleanArray(n) }
        fun set(x: Int, y: Int, d: Boolean) { m[y][x] = d; fn[y][x] = true }
        for (i in 0 until n) { set(6, i, i % 2 == 0); set(i, 6, i % 2 == 0) }
        for ((cx, cy) in listOf(3 to 3, n - 4 to 3, 3 to n - 4)) for (dy in -4..4) for (dx in -4..4) {
            val d = maxOf(Math.abs(dx), Math.abs(dy)); val x = cx + dx; val y = cy + dy
            if (x in 0 until n && y in 0 until n) set(x, y, d != 2 && d != 4)
        }
        if (v >= 2) for (dy in -2..2) for (dx in -2..2) set(n - 7 + dx, n - 7 + dy, maxOf(Math.abs(dx), Math.abs(dy)) != 1)
        fun format(mask: Int) {
            val d = mask; var r = d; repeat(10) { r = (r shl 1) xor ((r ushr 9) * 0x537) }
            val b = ((d shl 10) or r) xor 0x5412
            fun bit(i: Int) = ((b ushr i) and 1) != 0
            for (i in 0..5) set(8, i, bit(i)); set(8, 7, bit(6)); set(8, 8, bit(7)); set(7, 8, bit(8))
            for (i in 9..14) set(14 - i, 8, bit(i))
            for (i in 0..7) set(n - 1 - i, 8, bit(i)); for (i in 8..14) set(8, n - 15 + i, bit(i))
            set(8, n - 8, true)
        }
        format(0)
        var i = 0; var right = n - 1
        while (right >= 1) {
            if (right == 6) right = 5
            for (vert in 0 until n) for (j in 0..1) {
                val x = right - j; val y = if (((right + 1) and 2) == 0) n - 1 - vert else vert
                if (!fn[y][x] && i < all.size * 8) { m[y][x] = ((all[i ushr 3] ushr (7 - (i and 7))) and 1) != 0; i++ }
            }
            right -= 2
        }
        fun masked(mask: Int, x: Int, y: Int) = when (mask) {
            0 -> (x + y) % 2 == 0; 1 -> y % 2 == 0; 2 -> x % 3 == 0; 3 -> (x + y) % 3 == 0; 4 -> (x / 3 + y / 2) % 2 == 0
            5 -> x * y % 2 + x * y % 3 == 0; 6 -> (x * y % 2 + x * y % 3) % 2 == 0; else -> ((x + y) % 2 + x * y % 3) % 2 == 0
        }
        fun apply(mask: Int) { for (y in 0 until n) for (x in 0 until n) if (!fn[y][x] && masked(mask, x, y)) m[y][x] = !m[y][x] }
        var best = 0; var bestP = Int.MAX_VALUE
        for (mask in 0..7) { apply(mask); format(mask); val p = penalty(m); if (p < bestP) { bestP = p; best = mask }; apply(mask) }
        apply(best); format(best)
        return m
    }

    private fun penalty(m: Array<BooleanArray>): Int {
        val n = m.size; var p = 0; var dark = 0
        val a = intArrayOf(1, 0, 1, 1, 1, 0, 1, 0, 0, 0, 0); val b = intArrayOf(0, 0, 0, 0, 1, 0, 1, 1, 1, 0, 1)
        for (t in 0..1) for (i in 0 until n) {
            fun g(k: Int) = if (t == 0) m[i][k] else m[k][i]
            var run = 1
            for (k in 1 until n) { if (g(k) == g(k - 1)) { run++; if (run == 5) p += 3 else if (run > 5) p++ } else run = 1 }
            for (k in 0..n - 11) { var ma = true; var mb = true; for (q in 0..10) { val x = if (g(k + q)) 1 else 0; if (x != a[q]) ma = false; if (x != b[q]) mb = false }; if (ma) p += 40; if (mb) p += 40 }
        }
        for (y in 0 until n) for (x in 0 until n) { if (m[y][x]) dark++; if (x + 1 < n && y + 1 < n && m[y][x] == m[y][x + 1] && m[y][x] == m[y + 1][x] && m[y][x] == m[y + 1][x + 1]) p += 3 }
        val k = (Math.abs(dark * 20 - n * n * 10) + n * n - 1) / (n * n) - 1
        return p + maxOf(k, 0) * 10
    }
}

/** Puts a QR code on the certificate. The text holds the ID, name, date and a short check code. */
object CQr {
    fun code(id: String, name: String, date: String, org: String): String =
        MessageDigest.getInstance("SHA-256").digest("$id|$name|$date|$org".toByteArray()).joinToString("") { "%02x".format(it) }.take(8).uppercase()

    fun payload(c: Cert): String {
        val id = c.certId.trim().ifBlank { "NO-ID" }
        var nm = c.name.trim().replace("|", " ")
        while (true) {
            val t = "CERT:$id|$nm|${c.date.trim().replace("|", " ")}|${code(id, c.name.trim(), c.date.trim(), c.org.trim())}"
            if (t.toByteArray().size <= QrCode.MAX_BYTES || nm.length <= 3) return t
            nm = nm.dropLast(2)
        }
    }

    /** Drawing elements: white square with dark modules, centred at cx,cy (page units). */
    fun els(text: String, cx: Float, cy: Float, size: Float): List<CEl> {
        val g = QrCode.encode(text) ?: return emptyList()
        val n = g.size; val u = size / (n + 8); val x0 = cx - size / 2; val y0 = cy - size / 2
        val o = ArrayList<CEl>()
        o += CEl(CShape.RECT, x0, y0, size, size, fill = 0xFFFFFFFF.toInt())
        for (y in 0 until n) { var x = 0
            while (x < n) { if (!g[y][x]) { x++; continue }; var e = x; while (e < n && g[y][e]) e++
                o += CEl(CShape.RECT, x0 + (x + 4) * u, y0 + (y + 4) * u, (e - x) * u + 0.3f, u + 0.3f, fill = 0xFF000000.toInt()); x = e } }
        return o
    }
}
