package com.nexivo.allinone

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.LruCache
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** One object on a slide. Slide space is 1280 x 720. kind: 0 text, 1 rectangle, 2 rounded box, 3 oval, 4 line, 5 image, 6 arrow. */
data class PmEl(
    val id: Int, val kind: Int,
    val x: Float, val y: Float, val w: Float, val h: Float,
    val text: String = "", val role: Int = 0, val size: Float = 36f,
    val color: Int = 0, val fill: Int = 0,
    val bold: Boolean = false, val italic: Boolean = false,
    val align: Int = 0, val img: String = ""
)

data class PmSlide(val els: List<PmEl>, val bg: Int = 0, val notes: String = "")

data class PmDeck(val id: String, val name: String, val theme: Int, val slides: List<PmSlide>, val time: Long = 0L)

class PmTheme(val name: String, val bg: Int, val bg2: Int, val title: Int, val text: Int, val accent: Int, val font: Int)

object PmData {
    const val W = 1280f
    const val H = 720f

    private fun c(v: Long): Int = v.toInt()

    val themes = listOf(
        PmTheme("Clean", c(0xFFFFFFFF), c(0xFFEEF2FF), c(0xFF1A237E), c(0xFF263238), c(0xFF3949AB), 0),
        PmTheme("Midnight", c(0xFF0F172A), c(0xFF1E293B), c(0xFFFFFFFF), c(0xFFCBD5E1), c(0xFF38BDF8), 0),
        PmTheme("Ocean", c(0xFFE0F7FA), c(0xFFB2EBF2), c(0xFF006064), c(0xFF004D5A), c(0xFF00ACC1), 0),
        PmTheme("Sunset", c(0xFFFFF3E0), c(0xFFFFE0B2), c(0xFFBF360C), c(0xFF4E342E), c(0xFFFB8C00), 0),
        PmTheme("Forest", c(0xFFE8F5E9), c(0xFFC8E6C9), c(0xFF1B5E20), c(0xFF2E4F2F), c(0xFF43A047), 0),
        PmTheme("Chalkboard", c(0xFF263238), c(0xFF37474F), c(0xFFFFEB3B), c(0xFFECEFF1), c(0xFFFF7043), 1),
        PmTheme("Royal", c(0xFF311B92), c(0xFF512DA8), c(0xFFFFFFFF), c(0xFFEDE7F6), c(0xFFFFD54F), 0),
        PmTheme("Paper", c(0xFFFFFDE7), c(0xFFFFF9C4), c(0xFF3E2723), c(0xFF4E342E), c(0xFF8D6E63), 1),
        PmTheme("Mono", c(0xFFFFFFFF), c(0xFFFFFFFF), c(0xFF000000), c(0xFF424242), c(0xFF000000), 2)
    )

    val palette: List<Int> = listOf(
        0xFF111111, 0xFFFFFFFF, 0xFFE53935, 0xFFFB8C00, 0xFFFDD835, 0xFF43A047, 0xFF1E88E5, 0xFF8E24AA, 0xFF546E7A
    ).map { it.toInt() }

    val layoutNames = listOf(
        "Title", "Title + content", "Two columns", "Section", "Image + caption", "Quote", "Blank", "Thank you", "Comparison"
    )

    fun textColor(e: PmEl, th: PmTheme): Int =
        if (e.color != 0) e.color else if (e.role == 1 || e.role == 3) th.title else th.text

    fun fillColor(e: PmEl, th: PmTheme): Int = if (e.fill != 0) e.fill else th.accent

    /** Builds a slide from one of the layouts. Roles: 0 body, 1 title, 2 caption, 3 big centred title. */
    fun slideOf(kind: Int, title: String = "", body: String = ""): PmSlide {
        var n = 0
        fun t(x: Float, y: Float, w: Float, h: Float, s: String, size: Float, role: Int,
              bold: Boolean = false, italic: Boolean = false, align: Int = 0): PmEl {
            n++
            return PmEl(n, 0, x, y, w, h, s, role, size, 0, 0, bold, italic, align)
        }
        fun r(x: Float, y: Float, w: Float, h: Float, k: Int = 1): PmEl {
            n++
            return PmEl(n, k, x, y, w, h)
        }
        val els: List<PmEl> = when (kind) {
            0 -> listOf(
                t(100f, 220f, 1080f, 170f, title.ifEmpty { "Presentation title" }, 72f, 3, true, false, 1),
                t(140f, 410f, 1000f, 90f, body.ifEmpty { "Subtitle or your name" }, 34f, 2, false, false, 1)
            )
            1 -> listOf(
                t(70f, 40f, 1140f, 110f, title.ifEmpty { "Slide title" }, 52f, 1, true),
                r(70f, 150f, 160f, 8f),
                t(70f, 185f, 1140f, 480f, body.ifEmpty { "\u2022 First point\n\u2022 Second point\n\u2022 Third point" }, 36f, 0)
            )
            2 -> listOf(
                t(70f, 40f, 1140f, 110f, title.ifEmpty { "Slide title" }, 52f, 1, true),
                r(70f, 150f, 160f, 8f),
                t(70f, 185f, 550f, 480f, body.ifEmpty { "\u2022 Left point" }, 34f, 0),
                t(660f, 185f, 550f, 480f, "\u2022 Right point", 34f, 0)
            )
            3 -> listOf(
                r(0f, 0f, 40f, 720f),
                t(120f, 250f, 1040f, 220f, title.ifEmpty { "Section title" }, 64f, 3, true)
            )
            4 -> listOf(
                t(70f, 40f, 1140f, 110f, title.ifEmpty { "Slide title" }, 52f, 1, true),
                r(240f, 170f, 800f, 400f, 5),
                t(240f, 590f, 800f, 70f, "Caption", 28f, 2, false, false, 1)
            )
            5 -> listOf(
                t(140f, 170f, 1000f, 300f, "\u201C" + body.ifEmpty { "Your quote here" } + "\u201D", 46f, 3, false, true, 1),
                t(140f, 500f, 1000f, 70f, "\u2014 " + title.ifEmpty { "Author" }, 30f, 2, false, false, 1)
            )
            7 -> listOf(
                t(100f, 240f, 1080f, 170f, "Thank you", 84f, 3, true, false, 1),
                t(140f, 430f, 1000f, 90f, "Questions?", 36f, 2, false, false, 1)
            )
            8 -> listOf(
                t(70f, 40f, 1140f, 110f, title.ifEmpty { "Comparison" }, 52f, 1, true),
                t(70f, 175f, 550f, 70f, "Option A", 40f, 1, true),
                t(660f, 175f, 550f, 70f, "Option B", 40f, 1, true),
                t(70f, 255f, 550f, 410f, "\u2022 Point", 34f, 0),
                t(660f, 255f, 550f, 410f, "\u2022 Point", 34f, 0),
                r(639f, 180f, 3f, 480f)
            )
            else -> emptyList()
        }
        return PmSlide(els)
    }
}

object PmJson {
    fun enc(d: PmDeck): String {
        val sl = JSONArray()
        for (s in d.slides) {
            val es = JSONArray()
            for (e in s.els) {
                es.put(
                    JSONObject().put("i", e.id).put("k", e.kind)
                        .put("x", e.x.toDouble()).put("y", e.y.toDouble())
                        .put("w", e.w.toDouble()).put("h", e.h.toDouble())
                        .put("t", e.text).put("r", e.role).put("s", e.size.toDouble())
                        .put("c", e.color).put("f", e.fill).put("b", e.bold).put("it", e.italic)
                        .put("a", e.align).put("m", e.img)
                )
            }
            sl.put(JSONObject().put("bg", s.bg).put("n", s.notes).put("e", es))
        }
        return JSONObject().put("id", d.id).put("name", d.name).put("theme", d.theme)
            .put("time", d.time).put("slides", sl).toString()
    }

    fun dec(src: String): PmDeck? = try {
        val o = JSONObject(src)
        val sa = o.getJSONArray("slides")
        val slides = ArrayList<PmSlide>()
        for (i in 0 until sa.length()) {
            val so = sa.getJSONObject(i)
            val ea = so.optJSONArray("e") ?: JSONArray()
            val els = ArrayList<PmEl>()
            for (k in 0 until ea.length()) {
                val j = ea.getJSONObject(k)
                els.add(
                    PmEl(
                        j.optInt("i"), j.optInt("k"),
                        j.optDouble("x").toFloat(), j.optDouble("y").toFloat(),
                        j.optDouble("w").toFloat(), j.optDouble("h").toFloat(),
                        j.optString("t"), j.optInt("r"), j.optDouble("s", 36.0).toFloat(),
                        j.optInt("c"), j.optInt("f"), j.optBoolean("b"), j.optBoolean("it"),
                        j.optInt("a"), j.optString("m")
                    )
                )
            }
            slides.add(PmSlide(els, so.optInt("bg"), so.optString("n")))
        }
        if (slides.isEmpty()) slides.add(PmData.slideOf(6))
        PmDeck(o.getString("id"), o.optString("name", "Untitled"), o.optInt("theme"), slides, o.optLong("time"))
    } catch (e: Exception) {
        null
    }
}

object PmStore {
    private fun dir(c: Context) = File(c.filesDir, "pres").also { it.mkdirs() }

    fun imgDir(c: Context) = File(c.filesDir, "presimg").also { it.mkdirs() }

    fun newId() = System.currentTimeMillis().toString(36) + (0..99).random()

    fun list(c: Context): List<PmDeck> =
        (dir(c).listFiles() ?: emptyArray<File>()).filter { it.extension == "json" }
            .mapNotNull { f -> runCatching { PmJson.dec(f.readText()) }.getOrNull() }
            .sortedByDescending { it.time }

    fun save(c: Context, d: PmDeck) {
        val n = d.copy(time = System.currentTimeMillis())
        File(dir(c), n.id + ".json").writeText(PmJson.enc(n))
    }

    fun delete(c: Context, id: String) {
        File(dir(c), "$id.json").delete()
        gc(c)
    }

    /** Removes image files that no presentation uses any more. */
    private fun gc(c: Context) {
        val used = HashSet<String>()
        val rx = Regex("\"m\":\"([^\"]+)\"")
        (dir(c).listFiles() ?: emptyArray<File>()).forEach { f ->
            runCatching { rx.findAll(f.readText()).forEach { used.add(it.groupValues[1]) } }
        }
        (imgDir(c).listFiles() ?: emptyArray<File>()).forEach { if (it.name !in used) it.delete() }
    }
}

object PmImg {
    private val cache = object : LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 8).toInt().coerceAtLeast(8 * 1024 * 1024)
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun get(c: Context, name: String): Bitmap? {
        if (name.isEmpty()) return null
        val hit = cache.get(name)
        if (hit != null) return hit
        val b = runCatching { BitmapFactory.decodeFile(File(PmStore.imgDir(c), name).absolutePath) }.getOrNull() ?: return null
        cache.put(name, b)
        return b
    }

    /** Copies a picked image into the app (max 1800 px, camera rotation fixed). Returns its file name. */
    fun import(c: Context, u: Uri): String? {
        return try {
            val bo = BitmapFactory.Options()
            bo.inJustDecodeBounds = true
            c.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, bo) }
            var s = 1
            while (bo.outWidth / s > 1800 || bo.outHeight / s > 1800) s *= 2
            val o = BitmapFactory.Options()
            o.inSampleSize = s
            var bmp = c.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, o) } ?: return null
            val rot = runCatching {
                c.contentResolver.openInputStream(u)?.use { ins ->
                    when (ExifInterface(ins).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
                        6 -> 90f
                        3 -> 180f
                        8 -> 270f
                        else -> 0f
                    }
                } ?: 0f
            }.getOrDefault(0f)
            if (rot != 0f) {
                val m = Matrix()
                m.postRotate(rot)
                bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            }
            val png = bmp.hasAlpha()
            val name = "i" + System.currentTimeMillis() + (if (png) ".png" else ".jpg")
            File(PmStore.imgDir(c), name).outputStream().use {
                bmp.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 90, it)
            }
            name
        } catch (e: Throwable) {
            null
        }
    }
}

/** Offline "AI": turns an indented outline into a finished deck. */
object PmGen {
    val templates = listOf(
        "Science project" to "Science Project Title\n  Objective\n    What do we want to find out?\n  Materials Required\n    List the materials here\n  Methodology\n    Step 1\n    Step 2\n    Step 3\n  Observations\n    Write what you observed\n  Results\n    Summarise the results\n  Conclusion\n    What did we learn?\n  Bibliography\n    Books and websites used",
        "Social science" to "Project Title\n  Introduction\n    What is this topic about?\n  Background\n    Important background facts\n  Key Events or Facts\n    Point 1\n    Point 2\n    Point 3\n  Causes\n    Main causes\n  Effects and Impact\n    Main effects\n  Conclusion\n    Final thoughts\n  References\n    Sources used",
        "Chapter summary" to "Chapter Name\n  Overview\n    What the chapter covers\n  Key Concepts\n    Concept 1\n    Concept 2\n    Concept 3\n  Important Definitions\n    Term: meaning\n  Formulas or Dates\n    Add them here\n  Examples\n    Solved example\n  Summary\n    Quick recap\n  Revision Questions\n    Question 1\n    Question 2"
    )

    private fun indent(s: String) = s.length - s.trimStart().length

    private fun clean(s: String) = s.trim().trimStart('-', '*', '\u2022').trim()

    fun blank(name: String): PmDeck = PmDeck(PmStore.newId(), name, 0, listOf(PmData.slideOf(0)))

    fun fromOutline(name: String, outline: String, theme: Int): PmDeck {
        val lines = outline.lines().map { it.replace("\t", "  ") }.filter { it.isNotBlank() }
        if (lines.isEmpty()) return blank(name)
        val rest = lines.drop(1)
        val base = rest.minOfOrNull { indent(it) } ?: 0
        val titles = ArrayList<String>()
        val pts = ArrayList<ArrayList<String>>()
        for (l in rest) {
            val lvl = (indent(l) - base) / 2
            val t = clean(l)
            if (t.isEmpty()) continue
            if (lvl <= 0) {
                titles.add(t)
                pts.add(ArrayList())
            } else {
                if (titles.isEmpty()) {
                    titles.add("Overview")
                    pts.add(ArrayList())
                }
                pts[pts.size - 1].add((if (lvl == 1) "\u2022 " else "      \u2013 ") + t)
            }
        }
        val slides = ArrayList<PmSlide>()
        slides.add(PmData.slideOf(0, clean(lines[0]), ""))
        if (titles.size in 4..10) {
            slides.add(PmData.slideOf(1, "Contents", titles.mapIndexed { i, s -> "" + (i + 1) + ". " + s }.joinToString("\n")))
        }
        for (i in titles.indices) {
            val p = pts[i]
            if (p.isEmpty()) {
                slides.add(PmData.slideOf(3, titles[i]))
                continue
            }
            p.chunked(6).forEachIndexed { k, part ->
                slides.add(PmData.slideOf(1, if (k == 0) titles[i] else titles[i] + " (cont.)", part.joinToString("\n")))
            }
        }
        slides.add(PmData.slideOf(7))
        return PmDeck(PmStore.newId(), name, theme, slides)
    }
}
