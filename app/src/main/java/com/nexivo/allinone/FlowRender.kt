package com.nexivo.allinone

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.graphics.ColorUtils
import java.io.OutputStream
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** All drawing lives here so the editor, PNG and PDF export look identical. */
object FlowRender {

    fun bounds(c: Flowchart): RectF {
        if (c.nodes.isEmpty()) return RectF(-200f, -150f, 200f, 150f)
        return RectF(
            c.nodes.minOf { it.x - it.w / 2 }, c.nodes.minOf { it.y - it.h / 2 },
            c.nodes.maxOf { it.x + it.w / 2 }, c.nodes.maxOf { it.y + it.h / 2 }
        )
    }

    fun hitNode(c: Flowchart, x: Float, y: Float): FlowNode? =
        c.nodes.lastOrNull { abs(x - it.x) <= it.w / 2 && abs(y - it.y) <= it.h / 2 }

    /** Back-arrows (target above source) bow out sideways instead of cutting through blocks. */
    fun bend(a: FlowNode, b: FlowNode): PointF? {
        if (b.y >= a.y - 10f) return null
        return PointF((a.x + b.x) / 2 + 2 * (max(a.w, b.w) / 2 + 70f), (a.y + b.y) / 2)
    }

    private fun curve(p: PointF, k: PointF, q: PointF, t: Float): PointF {
        val u = 1 - t
        return PointF(u * u * p.x + 2 * u * t * k.x + t * t * q.x, u * u * p.y + 2 * u * t * k.y + t * t * q.y)
    }

    fun hitEdge(c: Flowchart, x: Float, y: Float, tol: Float): FlowEdge? {
        val byId = c.nodes.associateBy { it.id }
        return c.edges.lastOrNull { e ->
            val a = byId[e.from] ?: return@lastOrNull false
            val b = byId[e.to] ?: return@lastOrNull false
            if (a.id == b.id) return@lastOrNull false
            val k = bend(a, b)
            val p = if (k != null) boundary(a, k.x, k.y) else boundary(a, b.x, b.y)
            val q = if (k != null) boundary(b, k.x, k.y) else boundary(b, a.x, a.y)
            if (k == null) distToSegment(x, y, p, q) <= tol
            else (0 until 20).any { i -> distToSegment(x, y, curve(p, k, q, i / 20f), curve(p, k, q, (i + 1) / 20f)) <= tol }
        }
    }

    private fun distToSegment(x: Float, y: Float, a: PointF, b: PointF): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val len2 = dx * dx + dy * dy
        val t = if (len2 == 0f) 0f else (((x - a.x) * dx + (y - a.y) * dy) / len2).coerceIn(0f, 1f)
        val px = a.x + t * dx
        val py = a.y + t * dy
        return sqrt((x - px) * (x - px) + (y - py) * (y - py))
    }

    /** Where a line from the node's centre towards (tx, ty) leaves the node's outline. */
    fun boundary(n: FlowNode, tx: Float, ty: Float): PointF {
        val dx = tx - n.x
        val dy = ty - n.y
        if (dx == 0f && dy == 0f) return PointF(n.x, n.y)
        val hw = n.w / 2
        val hh = n.h / 2
        val ax = abs(dx)
        val ay = abs(dy)
        val t = when (n.kind) {
            NodeKind.DECISION -> 1f / (ax / hw + ay / hh)
            NodeKind.CONNECTOR -> 1f / sqrt(dx * dx / (hw * hw) + dy * dy / (hh * hh))
            else -> min(if (ax > 0) hw / ax else Float.MAX_VALUE, if (ay > 0) hh / ay else Float.MAX_VALUE)
        }
        return PointF(n.x + dx * t, n.y + dy * t)
    }

    private fun path(n: FlowNode): Path {
        val l = n.x - n.w / 2
        val t = n.y - n.h / 2
        val r = n.x + n.w / 2
        val b = n.y + n.h / 2
        val p = Path()
        when (n.kind) {
            NodeKind.TERMINAL -> p.addRoundRect(RectF(l, t, r, b), n.h / 2, n.h / 2, Path.Direction.CW)
            NodeKind.PROCESS -> p.addRoundRect(RectF(l, t, r, b), 10f, 10f, Path.Direction.CW)
            NodeKind.NOTE -> p.addRoundRect(RectF(l, t, r, b), 4f, 4f, Path.Direction.CW)
            NodeKind.CONNECTOR -> p.addOval(RectF(l, t, r, b), Path.Direction.CW)
            NodeKind.DECISION -> {
                p.moveTo(n.x, t); p.lineTo(r, n.y); p.lineTo(n.x, b); p.lineTo(l, n.y); p.close()
            }
            NodeKind.IO -> {
                val s = n.h * 0.3f
                p.moveTo(l + s, t); p.lineTo(r, t); p.lineTo(r - s, b); p.lineTo(l, b); p.close()
            }
        }
        return p
    }

    private fun wrap(text: String, paint: Paint, maxW: Float): List<String> {
        val out = ArrayList<String>()
        for (para in text.split('\n')) {
            var line = ""
            for (word in para.split(' ')) {
                val t = if (line.isEmpty()) word else "$line $word"
                if (line.isEmpty() || paint.measureText(t) <= maxW) line = t else { out.add(line); line = word }
            }
            out.add(line)
        }
        return out
    }

    private fun drawNode(canvas: Canvas, n: FlowNode, dark: Boolean, selected: Boolean, linking: Boolean) {
        val outline = path(n)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        // soft shadow: the same shape, offset, translucent
        paint.style = Paint.Style.FILL
        paint.color = Color.argb(if (dark) 90 else 40, 0, 0, 0)
        canvas.save(); canvas.translate(0f, 4f); canvas.drawPath(outline, paint); canvas.restore()

        val top = ColorUtils.blendARGB(n.color, Color.WHITE, 0.28f)
        paint.shader = LinearGradient(0f, n.y - n.h / 2, 0f, n.y + n.h / 2, top, n.color, Shader.TileMode.CLAMP)
        canvas.drawPath(outline, paint)
        paint.shader = null

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = if (selected || linking) 4f else 1.5f
        paint.color = when {
            linking -> 0xFFFF9800.toInt()
            selected -> 0xFF22D3EE.toInt()
            else -> ColorUtils.blendARGB(n.color, Color.BLACK, 0.3f)
        }
        if (n.kind == NodeKind.NOTE && !selected && !linking) paint.pathEffect = DashPathEffect(floatArrayOf(8f, 6f), 0f)
        canvas.drawPath(outline, paint)

        // text, shrunk until it fits
        val light = ColorUtils.calculateLuminance(n.color) > 0.55
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (light) 0xFF1E293B.toInt() else Color.WHITE
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val wf = when (n.kind) { NodeKind.DECISION -> 0.6f; NodeKind.IO -> 0.74f; NodeKind.CONNECTOR -> 0.7f; else -> 0.88f }
        val hf = when (n.kind) { NodeKind.DECISION -> 0.6f; else -> 0.82f }
        var size = 16f
        var lines: List<String>
        while (true) {
            text.textSize = size
            lines = wrap(n.text.ifBlank { " " }, text, n.w * wf)
            if (lines.size * size * 1.2f <= n.h * hf || size <= 8f) break
            size -= 1f
        }
        val lh = size * 1.2f
        val fm = text.fontMetrics
        val start = n.y - lh * lines.size / 2
        lines.forEachIndexed { i, s ->
            canvas.drawText(s, n.x, start + i * lh + lh / 2 - (fm.ascent + fm.descent) / 2, text)
        }
    }

    private fun drawEdge(canvas: Canvas, e: FlowEdge, a: FlowNode, b: FlowNode, dark: Boolean, selected: Boolean) {
        val k = bend(a, b)
        val p = if (k != null) boundary(a, k.x, k.y) else boundary(a, b.x, b.y)
        val q = if (k != null) boundary(b, k.x, k.y) else boundary(b, a.x, a.y)
        val ink = when {
            selected -> 0xFF22D3EE.toInt()
            dark -> 0xFFCBD5E1.toInt()
            else -> 0xFF475569.toInt()
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink; style = Paint.Style.STROKE; strokeWidth = if (selected) 4f else 2.5f
            strokeCap = Paint.Cap.ROUND
            if (e.dashed) pathEffect = DashPathEffect(floatArrayOf(12f, 8f), 0f)
        }
        val angle = if (k != null) atan2(q.y - k.y, q.x - k.x) else atan2(q.y - p.y, q.x - p.x)
        val head = 13f
        val ex = q.x - cos(angle) * head * 0.6f
        val ey = q.y - sin(angle) * head * 0.6f
        if (k != null) canvas.drawPath(Path().apply { moveTo(p.x, p.y); quadTo(k.x, k.y, ex, ey) }, paint)
        else canvas.drawLine(p.x, p.y, ex, ey, paint)
        val arrow = Path().apply {
            moveTo(q.x, q.y)
            lineTo(q.x - head * cos(angle - 0.45f), q.y - head * sin(angle - 0.45f))
            lineTo(q.x - head * cos(angle + 0.45f), q.y - head * sin(angle + 0.45f))
            close()
        }
        canvas.drawPath(arrow, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; style = Paint.Style.FILL })

        if (e.label.isNotBlank()) {
            val t = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (dark) Color.WHITE else 0xFF1E293B.toInt(); textSize = 13f
                textAlign = Paint.Align.CENTER; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val m = if (k != null) curve(p, k, q, 0.5f) else PointF((p.x + q.x) / 2, (p.y + q.y) / 2)
            val w = t.measureText(e.label) / 2 + 8f
            val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (dark) 0xFF0F172A.toInt() else Color.WHITE }
            canvas.drawRoundRect(RectF(m.x - w, m.y - 11f, m.x + w, m.y + 11f), 11f, 11f, bg)
            canvas.drawText(e.label, m.x, m.y + 5f, t)
        }
    }

    fun draw(
        canvas: Canvas, c: Flowchart, dark: Boolean = false,
        selectedNode: Long? = null, selectedEdge: Long? = null, linkFrom: Long? = null
    ) {
        val byId = c.nodes.associateBy { it.id }
        c.edges.forEach { e ->
            val a = byId[e.from]
            val b = byId[e.to]
            if (a != null && b != null && a.id != b.id) drawEdge(canvas, e, a, b, dark, e.id == selectedEdge)
        }
        c.nodes.forEach { drawNode(canvas, it, dark, it.id == selectedNode, it.id == linkFrom) }
    }

    // ---------- export ----------

    fun exportBitmap(c: Flowchart, scale: Float = 2f, maxSide: Int = 4096): Bitmap {
        val b = bounds(c).apply { inset(-48f, -48f) }
        var s = scale
        val longest = max(b.width(), b.height()) * s
        if (longest > maxSide) s *= maxSide / longest
        val bmp = Bitmap.createBitmap(max(1, (b.width() * s).toInt()), max(1, (b.height() * s).toInt()), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        canvas.scale(s, s)
        canvas.translate(-b.left, -b.top)
        draw(canvas, c)
        return bmp
    }

    fun exportPdf(c: Flowchart, out: OutputStream) {
        val b = bounds(c).apply { inset(-48f, -48f) }
        val doc = PdfDocument()
        val page = doc.startPage(PdfDocument.PageInfo.Builder(max(1, b.width().toInt()), max(1, b.height().toInt()), 1).create())
        page.canvas.drawColor(Color.WHITE)
        page.canvas.translate(-b.left, -b.top)
        draw(page.canvas, c)
        doc.finishPage(page)
        try { doc.writeTo(out) } finally { doc.close() }
    }
}
