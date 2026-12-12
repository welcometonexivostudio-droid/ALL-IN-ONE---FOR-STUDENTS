package com.nexivo.allinone

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class FlashCard(
    val id: Long, val q: String, val a: String, val hint: String = "",
    val box: Int = 0, val due: Long = 0L, val seen: Int = 0, val wrong: Int = 0
)

data class FlashDeck(val id: String, val name: String, val color: Int, val cards: List<FlashCard>, val nextId: Long = 1L)

object Flash {
    const val DAY = 86_400_000L
    private val gaps = longArrayOf(0, 1, 3, 7, 14, 30)
    val colors = listOf(
        0xFF5B6CF0.toInt(), 0xFF1FB5D6.toInt(), 0xFF2E9E4F.toInt(), 0xFFFF7A6B.toInt(),
        0xFFE08A2E.toInt(), 0xFF7B4DDB.toInt(), 0xFFD81B9A.toInt(), 0xFF334155.toInt()
    )

    fun due(d: FlashDeck, now: Long = System.currentTimeMillis()) = d.cards.filter { it.due <= now }
    fun mastered(d: FlashDeck) = d.cards.count { it.box >= 4 }
    fun weak(d: FlashDeck) = d.cards.filter { it.wrong > 0 && it.box < 2 }

    /** grade: 0 = again, 1 = good, 2 = easy. Leitner boxes with growing gaps. */
    fun rate(c: FlashCard, grade: Int, now: Long = System.currentTimeMillis()): FlashCard {
        val box = when (grade) { 0 -> 0; 1 -> minOf(c.box + 1, 5); else -> minOf(c.box + 2, 5) }
        return c.copy(
            box = box, due = if (grade == 0) now else now + gaps[box] * DAY,
            seen = c.seen + 1, wrong = c.wrong + if (grade == 0) 1 else 0
        )
    }

    /** One card per line: "question :: answer" (also accepts | or a tab). */
    fun parse(text: String): List<Pair<String, String>> = text.lines().mapNotNull { line ->
        val sep = listOf("::", "|", "\t").firstOrNull { line.contains(it) } ?: return@mapNotNull null
        val q = line.substringBefore(sep).trim()
        val a = line.substringAfter(sep).trim()
        if (q.isEmpty() || a.isEmpty()) null else q to a
    }

    fun export(d: FlashDeck) = d.cards.joinToString("\n") { it.q.replace('\n', ' ') + " :: " + it.a.replace('\n', ' ') }
}

fun FlashDeck.toJson(): JSONObject = JSONObject().put("id", id).put("name", name).put("color", color).put("nextId", nextId)
    .put("cards", JSONArray().also { arr ->
        cards.forEach { c ->
            arr.put(
                JSONObject().put("id", c.id).put("q", c.q).put("a", c.a).put("hint", c.hint)
                    .put("box", c.box).put("due", c.due).put("seen", c.seen).put("wrong", c.wrong)
            )
        }
    })

fun parseDeck(o: JSONObject): FlashDeck {
    val arr = o.optJSONArray("cards") ?: JSONArray()
    val cards = (0 until arr.length()).map { i ->
        arr.getJSONObject(i).let {
            FlashCard(it.getLong("id"), it.optString("q"), it.optString("a"), it.optString("hint"),
                it.optInt("box"), it.optLong("due"), it.optInt("seen"), it.optInt("wrong"))
        }
    }
    val next = maxOf(o.optLong("nextId", 1L), (cards.maxOfOrNull { it.id } ?: 0L) + 1)
    return FlashDeck(o.getString("id"), o.optString("name", "Deck"), o.optInt("color", Flash.colors[0]), cards, next)
}

object FlashStore {
    private fun dir(c: Context) = File(c.filesDir, "flashcards").also { it.mkdirs() }

    fun list(c: Context): List<FlashDeck> =
        (dir(c).listFiles() ?: emptyArray()).filter { it.extension == "json" }
            .sortedByDescending { it.lastModified() }
            .mapNotNull { f -> try { parseDeck(JSONObject(f.readText())) } catch (e: Exception) { null } }

    fun save(c: Context, d: FlashDeck) { File(dir(c), "${d.id}.json").writeText(d.toJson().toString()) }
    fun delete(c: Context, id: String) { File(dir(c), "$id.json").delete() }
    fun newId() = System.currentTimeMillis().toString(36) + (0..999).random()

    fun sample(): FlashDeck {
        val qa = listOf(
            "Newton's second law" to "F = m × a", "SI unit of force" to "Newton (N)",
            "Powerhouse of the cell" to "Mitochondria", "Chemical formula of water" to "H₂O",
            "Speed of light (approx.)" to "3 × 10⁸ m/s"
        )
        return FlashDeck(newId(), "Starter deck", Flash.colors[1], qa.mapIndexed { i, p -> FlashCard(i + 1L, p.first, p.second) }, qa.size + 1L)
    }
}
