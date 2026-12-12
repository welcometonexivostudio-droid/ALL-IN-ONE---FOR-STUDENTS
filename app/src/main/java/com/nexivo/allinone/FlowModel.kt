package com.nexivo.allinone

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.max

enum class NodeKind(val label: String, val defW: Float, val defH: Float) {
    TERMINAL("Start / End", 140f, 56f),
    PROCESS("Process", 150f, 64f),
    DECISION("Decision", 170f, 100f),
    IO("Input / Output", 160f, 64f),
    CONNECTOR("Connector", 56f, 56f),
    NOTE("Note", 150f, 80f)
}

/** x, y is the CENTER of the node, in world units. */
data class FlowNode(
    val id: Long, val kind: NodeKind, val text: String,
    val x: Float, val y: Float, val w: Float, val h: Float, val color: Int
)

data class FlowEdge(
    val id: Long, val from: Long, val to: Long,
    val label: String = "", val dashed: Boolean = false
)

data class Flowchart(
    val id: String, val name: String,
    val nodes: List<FlowNode>, val edges: List<FlowEdge>, val nextId: Long
)

object FlowPalette {
    val colors = listOf(
        0xFF5B6CF0.toInt(), 0xFF1FB5D6.toInt(), 0xFF2E9E4F.toInt(), 0xFFFF7A6B.toInt(),
        0xFFFFB36B.toInt(), 0xFF7B4DDB.toInt(), 0xFFD81B9A.toInt(), 0xFF334155.toInt(),
        0xFFFFE082.toInt(), 0xFFFFFFFF.toInt()
    )
    fun forKind(kind: NodeKind): Int = when (kind) {
        NodeKind.TERMINAL -> colors[2]
        NodeKind.PROCESS -> colors[0]
        NodeKind.DECISION -> colors[4]
        NodeKind.IO -> colors[1]
        NodeKind.CONNECTOR -> colors[7]
        NodeKind.NOTE -> colors[8]
    }
}

fun newFlowId(): String = System.currentTimeMillis().toString(36) + (0..999).random()

fun Flowchart.toJson(): JSONObject = JSONObject()
    .put("id", id).put("name", name).put("nextId", nextId)
    .put("nodes", JSONArray().also { arr ->
        nodes.forEach { n ->
            arr.put(
                JSONObject().put("id", n.id).put("kind", n.kind.name).put("text", n.text)
                    .put("x", n.x.toDouble()).put("y", n.y.toDouble())
                    .put("w", n.w.toDouble()).put("h", n.h.toDouble()).put("color", n.color)
            )
        }
    })
    .put("edges", JSONArray().also { arr ->
        edges.forEach { e ->
            arr.put(
                JSONObject().put("id", e.id).put("from", e.from).put("to", e.to)
                    .put("label", e.label).put("dashed", e.dashed)
            )
        }
    })

fun parseFlowchart(o: JSONObject): Flowchart {
    val nodes = ArrayList<FlowNode>()
    val na = o.optJSONArray("nodes") ?: JSONArray()
    for (i in 0 until na.length()) {
        val n = na.getJSONObject(i)
        val kind = try { NodeKind.valueOf(n.optString("kind")) } catch (e: Exception) { NodeKind.PROCESS }
        nodes.add(
            FlowNode(
                n.getLong("id"), kind, n.optString("text"),
                n.optDouble("x").toFloat(), n.optDouble("y").toFloat(),
                n.optDouble("w", kind.defW.toDouble()).toFloat(),
                n.optDouble("h", kind.defH.toDouble()).toFloat(),
                n.optInt("color", FlowPalette.forKind(kind))
            )
        )
    }
    val edges = ArrayList<FlowEdge>()
    val ea = o.optJSONArray("edges") ?: JSONArray()
    for (i in 0 until ea.length()) {
        val e = ea.getJSONObject(i)
        edges.add(FlowEdge(e.getLong("id"), e.getLong("from"), e.getLong("to"), e.optString("label"), e.optBoolean("dashed")))
    }
    val top = max(nodes.maxOfOrNull { it.id } ?: 0L, edges.maxOfOrNull { it.id } ?: 0L) + 1
    return Flowchart(o.optString("id", newFlowId()), o.optString("name", "Untitled"), nodes, edges, max(top, o.optLong("nextId", 1L)))
}

/** Charts are saved as small JSON files inside the app. */
object FlowStore {
    private fun dir(context: Context) = File(context.filesDir, "flowcharts").also { it.mkdirs() }

    fun list(context: Context): List<Flowchart> =
        (dir(context).listFiles() ?: emptyArray()).filter { it.extension == "json" }
            .sortedByDescending { it.lastModified() }
            .mapNotNull { f -> try { parseFlowchart(JSONObject(f.readText())) } catch (e: Exception) { null } }

    fun save(context: Context, chart: Flowchart) {
        File(dir(context), "${chart.id}.json").writeText(chart.toJson().toString())
    }

    fun delete(context: Context, id: String) {
        File(dir(context), "$id.json").delete()
    }
}

/** Arranges nodes top to bottom in layers following the arrows. */
fun autoLayout(c: Flowchart): Flowchart {
    if (c.nodes.isEmpty()) return c
    val out = HashMap<Long, MutableList<Long>>()
    val indeg = HashMap<Long, Int>()
    c.nodes.forEach { indeg[it.id] = 0 }
    c.edges.forEach {
        out.getOrPut(it.from) { ArrayList() }.add(it.to)
        indeg[it.to] = (indeg[it.to] ?: 0) + 1
    }
    val level = HashMap<Long, Int>()
    val queue = ArrayDeque<Long>()
    val roots = c.nodes.filter { indeg[it.id] == 0 }.ifEmpty { listOf(c.nodes.first()) }
    roots.forEach { level[it.id] = 0; queue.add(it.id) }
    while (queue.isNotEmpty()) {
        val v = queue.removeFirst()
        for (w in out[v].orEmpty()) if (w !in level) { level[w] = level[v]!! + 1; queue.add(w) }
    }
    var extra = (level.values.maxOrNull() ?: 0) + 1
    c.nodes.forEach { if (it.id !in level) level[it.id] = extra++ }

    val placed = HashMap<Long, Pair<Float, Float>>()
    var y = 0f
    val par = c.edges.groupBy { it.to }
    c.nodes.groupBy { level[it.id]!! }.toSortedMap().values.forEach { raw ->
        val row = raw.sortedBy { n ->
            val xs = par[n.id].orEmpty().mapNotNull { e -> placed[e.from]?.let { it.first + if (e.label == "No") 1f else 0f } }
            if (xs.isEmpty()) Float.MAX_VALUE else xs.average().toFloat()
        }
        val rowH = row.maxOf { it.h }
        val total = row.sumOf { it.w.toDouble() }.toFloat() + 70f * (row.size - 1)
        var x = -total / 2
        row.forEach { n -> placed[n.id] = (x + n.w / 2) to (y + rowH / 2); x += n.w + 70f }
        y += rowH + 80f
    }
    return c.copy(nodes = c.nodes.map { n -> placed[n.id]?.let { n.copy(x = it.first, y = it.second) } ?: n })
}

/** One line = one block. A "?" ends a decision. "| 5" jumps to line 5 (for a decision, that is the No branch). */
fun flowFromText(name: String, src: String): Flowchart {
    val b = Build()
    val rows = src.lines().map { it.trim() }.filter { it.isNotEmpty() }.take(40).map { line ->
        val m = Regex("^(.*?)\\s*\\|\\s*(\\d+)\\s*$").find(line)
        val text = (m?.groupValues?.get(1) ?: line).trim()
        val low = text.lowercase()
        val kind = when {
            text.endsWith("?") -> NodeKind.DECISION
            listOf("start", "begin", "end", "stop").any { low.startsWith(it) } -> NodeKind.TERMINAL
            listOf("input", "read", "print", "output", "display", "enter").any { low.startsWith(it) } -> NodeKind.IO
            else -> NodeKind.PROCESS
        }
        Triple(b.node(kind, text), kind, m?.groupValues?.get(2)?.toIntOrNull())
    }
    rows.forEachIndexed { i, (id, kind, jump) ->
        val next = rows.getOrNull(i + 1)?.first
        val target = jump?.let { rows.getOrNull(it - 1)?.first }
        val back = jump != null && jump <= i + 1
        if (kind == NodeKind.DECISION) {
            if (next != null) b.edge(id, next, "Yes")
            val no = target ?: rows.last().first
            if (no != id) b.edge(id, no, "No", back)
        } else {
            val to = target ?: next
            if (to != null) b.edge(id, to, "", back)
        }
    }
    return b.done(name.ifBlank { "My flowchart" })
}

private class Build {
    var n = 1L
    val nodes = ArrayList<FlowNode>()
    val edges = ArrayList<FlowEdge>()
    fun node(kind: NodeKind, text: String, color: Int = FlowPalette.forKind(kind)): Long {
        val id = n++
        nodes.add(FlowNode(id, kind, text, 0f, 0f, kind.defW, kind.defH, color))
        return id
    }
    fun edge(a: Long, b: Long, label: String = "", dashed: Boolean = false) {
        edges.add(FlowEdge(n++, a, b, label, dashed))
    }
    fun done(name: String) = autoLayout(Flowchart(newFlowId(), name, nodes, edges, n))
}

object FlowTemplates {
    val names = listOf("Scientific method", "Problem solving", "Even or odd (logic)", "Photosynthesis")

    fun create(index: Int): Flowchart {
        val b = Build()
        when (index) {
            0 -> {
                val a = b.node(NodeKind.TERMINAL, "Observation")
                val q = b.node(NodeKind.PROCESS, "Ask a question")
                val h = b.node(NodeKind.PROCESS, "Form a hypothesis")
                val e = b.node(NodeKind.PROCESS, "Run an experiment")
                val d = b.node(NodeKind.IO, "Record data")
                val s = b.node(NodeKind.DECISION, "Supports hypothesis?")
                val c = b.node(NodeKind.TERMINAL, "Conclusion")
                b.edge(a, q); b.edge(q, h); b.edge(h, e); b.edge(e, d); b.edge(d, s)
                b.edge(s, c, "Yes"); b.edge(s, h, "No", dashed = true)
                return b.done("Scientific method")
            }
            1 -> {
                val a = b.node(NodeKind.TERMINAL, "Start")
                val r = b.node(NodeKind.IO, "Read the problem")
                val p = b.node(NodeKind.PROCESS, "Plan the steps")
                val s = b.node(NodeKind.PROCESS, "Solve")
                val d = b.node(NodeKind.DECISION, "Answer correct?")
                val e = b.node(NodeKind.TERMINAL, "Done")
                b.edge(a, r); b.edge(r, p); b.edge(p, s); b.edge(s, d)
                b.edge(d, e, "Yes"); b.edge(d, p, "No", dashed = true)
                return b.done("Problem solving")
            }
            2 -> {
                val a = b.node(NodeKind.TERMINAL, "Start")
                val i = b.node(NodeKind.IO, "Input number n")
                val d = b.node(NodeKind.DECISION, "n mod 2 = 0 ?")
                val y = b.node(NodeKind.IO, "Print \"Even\"")
                val no = b.node(NodeKind.IO, "Print \"Odd\"")
                val e = b.node(NodeKind.TERMINAL, "End")
                b.edge(a, i); b.edge(i, d); b.edge(d, y, "Yes"); b.edge(d, no, "No")
                b.edge(y, e); b.edge(no, e)
                return b.done("Even or odd")
            }
            else -> {
                val l = b.node(NodeKind.IO, "Sunlight", FlowPalette.colors[4])
                val w = b.node(NodeKind.IO, "Water + CO2", FlowPalette.colors[1])
                val c = b.node(NodeKind.PROCESS, "Chlorophyll absorbs light", FlowPalette.colors[2])
                val r = b.node(NodeKind.PROCESS, "Light reaction", FlowPalette.colors[2])
                val k = b.node(NodeKind.PROCESS, "Calvin cycle", FlowPalette.colors[2])
                val g = b.node(NodeKind.TERMINAL, "Glucose + O2", FlowPalette.colors[5])
                b.edge(l, c); b.edge(w, r); b.edge(c, r); b.edge(r, k); b.edge(k, g)
                return b.done("Photosynthesis")
            }
        }
    }
}
