package com.nexivo.allinone

enum class CShape { RECT, LINE, CIRCLE, STAR, TEXT, IMAGE }

/** One drawing element on a 1000-unit-wide page. RECT/LINE use w,h as size/offset, CIRCLE uses w as radius,
 *  STAR uses w as outer and h as inner radius. fill is the colour (text colour for TEXT), stroke+sw the outline. */
class CEl(val shape: CShape, val x: Float, val y: Float, val w: Float = 0f, val h: Float = 0f, val fill: Int = 0, val stroke: Int = 0,
          val sw: Float = 0f, val text: String = "", val size: Float = 0f, val minSize: Float = 0f, val bold: Boolean = false,
          val italic: Boolean = false, val font: Int = 0, val align: Int = 1, val spacing: Float = 0f, val maxLines: Int = 1, val rot: Float = 0f, val px: Float = 0f, val py: Float = 0f)

object CLayout {
    const val W = 1000f

    private fun frame(o: MutableList<CEl>, s: CStyle, h: Float) {
        when (s.frame) {
            0 -> { o += CEl(CShape.RECT, 24f, 24f, W - 48f, h - 48f, stroke = s.primary, sw = 7f); o += CEl(CShape.RECT, 40f, 40f, W - 80f, h - 80f, stroke = s.accent, sw = 2f) }
            1 -> {
                o += CEl(CShape.RECT, 30f, 30f, W - 60f, h - 60f, stroke = s.muted, sw = 1.5f)
                for ((cx, cy) in listOf(30f to 30f, W - 30f to 30f, 30f to h - 30f, W - 30f to h - 30f)) {
                    val dx = if (cx < W / 2) 90f else -90f
                    val dy = if (cy < h / 2) 90f else -90f
                    o += CEl(CShape.LINE, cx, cy, dx, 0f, stroke = s.primary, sw = 9f)
                    o += CEl(CShape.LINE, cx, cy, 0f, dy, stroke = s.primary, sw = 9f)
                    o += CEl(CShape.CIRCLE, cx, cy, 8f, fill = s.accent)
                }
            }
            2 -> {
                o += CEl(CShape.RECT, 0f, 0f, W, h * 0.07f, fill = s.primary); o += CEl(CShape.RECT, 0f, h * 0.07f, W, 8f, fill = s.accent)
                o += CEl(CShape.RECT, 0f, h * 0.96f, W, h * 0.04f, fill = s.primary); o += CEl(CShape.RECT, 0f, h * 0.955f, W, 6f, fill = s.accent)
            }
            3 -> o += CEl(CShape.RECT, 36f, 36f, W - 72f, h - 72f, stroke = s.primary, sw = 2f)
            else -> {
                o += CEl(CShape.RECT, 20f, 20f, W - 40f, h - 40f, stroke = s.primary, sw = 10f)
                o += CEl(CShape.RECT, 38f, 38f, W - 76f, h - 76f, stroke = s.accent, sw = 3f)
                o += CEl(CShape.RECT, 50f, 50f, W - 100f, h - 100f, stroke = s.primary, sw = 1.5f)
                for ((cx, cy) in listOf(70f to 70f, W - 70f to 70f, 70f to h - 70f, W - 70f to h - 70f)) o += CEl(CShape.STAR, cx, cy, 16f, 7f, fill = s.accent)
            }
        }
    }

    private fun sign(o: MutableList<CEl>, s: CStyle, x: Float, y: Float, name: String, role: String) {
        if (name.isBlank() && role.isBlank()) return
        o += CEl(CShape.LINE, x - 125f, y, 250f, 0f, stroke = s.muted, sw = 1.5f)
        if (name.isNotBlank()) o += CEl(CShape.TEXT, x, y + 8f, w = 260f, text = name, fill = s.text, size = 21f, minSize = 13f, bold = true, font = 1)
        if (role.isNotBlank()) o += CEl(CShape.TEXT, x, y + 36f, w = 260f, text = role, fill = s.muted, size = 17f, minSize = 12f, font = 1)
    }

    fun build(c: Cert): List<CEl> {
        val s = CStyles.all[c.style.coerceIn(0, CStyles.all.size - 1)]
        val k = CKinds.all[c.kind.coerceIn(0, CKinds.all.size - 1)]
        val h = CPage.height(c.size, c.landscape)
        val cx = W / 2
        val cw = if (c.landscape) 700f else 740f
        val o = ArrayList<CEl>()
        o += CEl(CShape.RECT, 0f, 0f, W, h, fill = s.bg)
        if (s.deco == 1) {
            o += CEl(CShape.CIRCLE, 0f, 0f, 190f, fill = 0x26FF8A00); o += CEl(CShape.CIRCLE, W, h, 190f, fill = 0x265B3FD1)
            o += CEl(CShape.CIRCLE, W, 0f, 120f, fill = 0x1A5B3FD1); o += CEl(CShape.CIRCLE, 0f, h, 120f, fill = 0x1AFF8A00)
        }
        frame(o, s, h)
        o += CEl(CShape.TEXT, cx, h * 0.13f, w = cw + 80f, text = c.title.ifBlank { "CERTIFICATE" }.uppercase(), fill = s.primary, size = 76f, minSize = 34f, bold = true, spacing = 0.12f)
        o += CEl(CShape.TEXT, cx, h * 0.265f, w = cw, text = k.sub, fill = s.accent, size = 26f, minSize = 15f, bold = true, font = 1, spacing = 0.28f)
        o += CEl(CShape.TEXT, cx, h * 0.355f, w = cw, text = k.lead, fill = s.muted, size = 22f, minSize = 14f, italic = true)
        val nm = c.name.trim()
        o += CEl(CShape.TEXT, cx, h * 0.405f, w = cw, text = nm.ifEmpty { "Recipient Name" }, fill = if (nm.isEmpty()) s.muted else s.primary, size = 64f, minSize = 26f, bold = true, italic = true)
        o += CEl(CShape.LINE, cx - 280f, h * 0.405f + 90f, 560f, 0f, stroke = s.accent, sw = 2f)
        o += CEl(CShape.TEXT, cx, h * 0.55f, w = cw, h = h * 0.2f, text = CText.body(c), fill = s.text, size = 25f, minSize = 13f, maxLines = 4)
        val y = h * 0.86f
        sign(o, s, 250f, y, c.s1Name.trim(), c.s1Role.trim())
        sign(o, s, 750f, y, c.s2Name.trim(), c.s2Role.trim())
        if (c.seal && !c.qr) {   // decorative rosette only: it does not claim that the certificate is officially issued
            o += CEl(CShape.CIRCLE, cx, y - 20f, 46f, fill = s.accent); o += CEl(CShape.CIRCLE, cx, y - 20f, 38f, stroke = s.primary, sw = 3f)
            o += CEl(CShape.STAR, cx, y - 20f, 27f, 12f, fill = s.primary)
        }
        if (c.certId.isNotBlank()) o += CEl(CShape.TEXT, cx, h * 0.945f, w = cw, text = "Certificate ID: " + c.certId.trim(), fill = s.muted, size = 15f, minSize = 10f, font = 1)
        if (c.qr) o += CQr.els(CQr.payload(c), cx, y - 20f, 84f)
        o += CLayers.els(c.extra)
        return o
    }
}
