package com.nexivo.allinone

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/** One editable layer on top of the certificate. x,y is the centre on the 1000-unit-wide page. type: text rect circle star line image. */
data class CLayer(val id: String, val type: String, val x: Float, val y: Float, val w: Float, val h: Float, val rot: Float = 0f,
                  val color: Int = 0xFF1F2A55.toInt(), val text: String = "", val size: Float = 32f, val bold: Boolean = false,
                  val italic: Boolean = false, val sw: Float = 0f, val img: String = "") {
    fun toMap() = mapOf("i" to id, "t" to type, "x" to "$x", "y" to "$y", "w" to "$w", "h" to "$h", "r" to "$rot", "c" to "$color", "tx" to text,
        "sz" to "$size", "b" to "$bold", "it" to "$italic", "sw" to "$sw", "im" to img)

    companion object {
        fun from(m: Map<String, String>) = CLayer(
            m["i"] ?: "", m["t"] ?: "rect", m["x"]?.toFloatOrNull() ?: 500f, m["y"]?.toFloatOrNull() ?: 300f, m["w"]?.toFloatOrNull() ?: 100f,
            m["h"]?.toFloatOrNull() ?: 100f, m["r"]?.toFloatOrNull() ?: 0f, m["c"]?.toIntOrNull() ?: 0xFF1F2A55.toInt(), m["tx"] ?: "",
            m["sz"]?.toFloatOrNull() ?: 32f, m["b"] == "true", m["it"] == "true", m["sw"]?.toFloatOrNull() ?: 0f, m["im"] ?: "")
    }
}

object CLayers {
    const val MAX = 40
    fun decode(s: String): List<CLayer> = if (s.isBlank()) emptyList() else try { CJson.decode(s).map { CLayer.from(it) }.take(MAX) } catch (e: Exception) { emptyList() }
    fun encode(l: List<CLayer>): String = if (l.isEmpty()) "" else CJson.encode(l.map { it.toMap() })

    /** Drawing elements for the layers (drawn above the certificate, first layer at the bottom). */
    fun els(extra: String): List<CEl> = decode(extra).map { toEl(it) }

    fun toEl(l: CLayer): CEl = when (l.type) {
        "circle" -> CEl(CShape.CIRCLE, l.x, l.y, l.w / 2, fill = if (l.sw > 0f) 0 else l.color, stroke = l.color, sw = l.sw, rot = l.rot, px = l.x, py = l.y)
        "star" -> CEl(CShape.STAR, l.x, l.y, l.w / 2, l.w / 4.2f, fill = l.color, rot = l.rot, px = l.x, py = l.y)
        "line" -> CEl(CShape.LINE, l.x - l.w / 2, l.y, l.w, 0f, stroke = l.color, sw = max(2f, l.h), rot = l.rot, px = l.x, py = l.y)
        "image" -> CEl(CShape.IMAGE, l.x - l.w / 2, l.y - l.h / 2, l.w, l.h, text = l.img, rot = l.rot, px = l.x, py = l.y)
        "text" -> CEl(CShape.TEXT, l.x, l.y - l.size * 0.7f, w = l.w, text = l.text.ifBlank { "Text" }, fill = l.color, size = l.size, minSize = l.size * 0.5f,
            bold = l.bold, italic = l.italic, maxLines = 4, rot = l.rot, px = l.x, py = l.y)
        else -> CEl(CShape.RECT, l.x - l.w / 2, l.y - l.h / 2, l.w, l.h, fill = if (l.sw > 0f) 0 else l.color, stroke = l.color, sw = l.sw, rot = l.rot, px = l.x, py = l.y)
    }

    /** Box half sizes used for touching: lines and text get a comfortable minimum. */
    fun half(l: CLayer): Pair<Float, Float> = when (l.type) {
        "circle", "star" -> l.w / 2 to l.w / 2
        "line" -> l.w / 2 to max(18f, l.h)
        "text" -> l.w / 2 to l.size * 0.8f
        else -> l.w / 2 to l.h / 2
    }

    /** Index of the top-most layer under the point, or -1. Rotation is taken into account. */
    fun hit(list: List<CLayer>, px: Float, py: Float): Int {
        for (i in list.indices.reversed()) {
            val l = list[i]
            val a = Math.toRadians(-l.rot.toDouble())
            val dx = px - l.x; val dy = py - l.y
            val rx = (dx * cos(a) - dy * sin(a)).toFloat(); val ry = (dx * sin(a) + dy * cos(a)).toFloat()
            val (hw, hh) = half(l)
            if (abs(rx) <= max(hw, 14f) && abs(ry) <= max(hh, 14f)) return i
        }
        return -1
    }

    fun snap(v: Float, on: Boolean, step: Float = 10f) = if (on) (v / step).roundToInt() * step else v

    fun create(type: String, pageH: Float, img: String = "", aspect: Float = 1f): CLayer {
        val id = "n" + System.nanoTime()
        val cx = 500f; val cy = pageH / 2
        return when (type) {
            "text" -> CLayer(id, type, cx, cy, 500f, 50f, text = "Your text", size = 36f, color = 0xFF222222.toInt())
            "circle" -> CLayer(id, type, cx, cy, 120f, 120f, color = 0xFFF25F4C.toInt())
            "star" -> CLayer(id, type, cx, cy, 100f, 100f, color = 0xFFE8A317.toInt())
            "line" -> CLayer(id, type, cx, cy, 300f, 3f, color = 0xFF222222.toInt())
            "image" -> CLayer(id, type, cx, cy, 180f, 180f * aspect, img = img)
            else -> CLayer(id, type, cx, cy, 200f, 100f, color = 0xFF0F766E.toInt())
        }
    }
}

/** Undo and redo for the editor: stores the saved layer text after every finished change. */
class CHistory(first: String) {
    private val stack = ArrayList<String>().apply { add(first) }
    private var pos = 0
    val canUndo get() = pos > 0
    val canRedo get() = pos < stack.size - 1
    fun push(s: String) {
        if (s == stack[pos]) return
        while (stack.size > pos + 1) stack.removeAt(stack.size - 1)
        stack.add(s); pos++
        if (stack.size > 60) { stack.removeAt(0); pos-- }
    }
    fun undo(): String? = if (canUndo) stack[--pos] else null
    fun redo(): String? = if (canRedo) stack[++pos] else null
}
