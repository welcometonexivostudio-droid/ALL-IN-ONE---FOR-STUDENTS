package com.nexivo.allinone

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Seg(val start: Float, val end: Float, val text: String)

data class Transcript(val id: String, val name: String, val time: Long, val text: String, val segs: List<Seg>)

fun trStamp(t: Long = System.currentTimeMillis()): String =
    SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(Date(t))

object TrFmt {
    fun clock(t: Float): String {
        val s = t.toInt()
        return if (s >= 3600) String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
        else String.format(Locale.US, "%02d:%02d", s / 60, s % 60)
    }

    private fun srtTime(t: Float): String {
        val ms = (t * 1000).toLong()
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", ms / 3600000, ms / 60000 % 60, ms / 1000 % 60, ms % 1000)
    }

    fun stamped(segs: List<Seg>) = segs.joinToString("\n") { "[" + clock(it.start) + "] " + it.text }

    /** Joins segments into paragraphs: a new one after a pause or about 450 characters. */
    fun plain(segs: List<Seg>): String {
        val sb = StringBuilder()
        var len = 0
        segs.forEachIndexed { i, s ->
            if (i > 0) {
                if (s.start - segs[i - 1].end > 1.2f || len > 450) { sb.append("\n\n"); len = 0 } else sb.append(' ')
            }
            sb.append(s.text)
            len += s.text.length
        }
        return sb.toString()
    }

    fun srt(segs: List<Seg>) = segs.withIndex().joinToString("\n\n") { (i, s) ->
        "${i + 1}\n${srtTime(s.start)} --> ${srtTime(s.end)}\n${s.text}"
    } + "\n"
}

/** Speech to text through Groq's Whisper endpoint (OpenAI compatible). Free tier: files up to 25 MB. */
object Whisper {
    @Volatile private var conn: HttpURLConnection? = null

    fun cancel() { conn?.disconnect() }

    fun transcribe(key: String, file: File, fileName: String, mime: String, model: String, lang: String): Pair<String, List<Seg>> {
        val boundary = "----nx" + System.currentTimeMillis()
        val c = URL("https://api.groq.com/openai/v1/audio/transcriptions").openConnection() as HttpURLConnection
        conn = c
        try {
            val fields = mutableListOf("model" to model, "response_format" to "verbose_json", "temperature" to "0")
            if (lang != "auto") fields.add("language" to lang)
            val head = StringBuilder()
            fields.forEach { (k, v) -> head.append("--$boundary\r\nContent-Disposition: form-data; name=\"$k\"\r\n\r\n$v\r\n") }
            head.append("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"${fileName.replace("\"", "")}\"\r\nContent-Type: $mime\r\n\r\n")
            val h = head.toString().toByteArray()
            val t = "\r\n--$boundary--\r\n".toByteArray()
            c.requestMethod = "POST"
            c.doOutput = true
            c.connectTimeout = 20000
            c.readTimeout = 600000
            c.setRequestProperty("Authorization", "Bearer $key")
            c.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            c.setFixedLengthStreamingMode(h.size + file.length() + t.size)
            c.outputStream.use { o ->
                o.write(h)
                file.inputStream().use { it.copyTo(o) }
                o.write(t)
            }
            val code = c.responseCode
            val body = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                val msg = runCatching { JSONObject(body).getJSONObject("error").getString("message") }.getOrDefault(body.take(200))
                throw Exception(
                    when (code) {
                        401 -> "Invalid API key. Tap the key icon to fix it."
                        413 -> "File too large for your plan (25 MB on the free tier)."
                        429 -> "Rate limit reached. Try again later. $msg"
                        else -> "Error $code: $msg"
                    }
                )
            }
            val j = JSONObject(body)
            val arr = j.optJSONArray("segments") ?: JSONArray()
            val segs = (0 until arr.length()).map { i ->
                arr.getJSONObject(i).let { Seg(it.optDouble("start").toFloat(), it.optDouble("end").toFloat(), it.optString("text").trim()) }
            }.filter { it.text.isNotEmpty() }
            return j.optString("text").trim() to segs
        } finally {
            c.disconnect()
            conn = null
        }
    }
}

/** Copies a picked file into the cache so it can be uploaded. Returns file, name, mime type. */
fun copyPicked(ctx: Context, uri: Uri): Triple<File, String, String>? {
    var name = "audio.m4a"
    ctx.contentResolver.query(uri, null, null, null, null)?.use {
        if (it.moveToFirst()) {
            val i = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (i >= 0) name = it.getString(i) ?: name
        }
    }
    val mime = ctx.contentResolver.getType(uri) ?: "audio/mpeg"
    if (!name.contains('.')) name += "." + (MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "m4a")
    val f = File(ctx.cacheDir, "tr_in_" + System.currentTimeMillis())
    ctx.contentResolver.openInputStream(uri)?.use { i -> f.outputStream().use { i.copyTo(it) } } ?: return null
    return Triple(f, name, mime)
}

object TrStore {
    private fun dir(c: Context) = File(c.filesDir, "transcripts").also { it.mkdirs() }

    fun newId() = System.currentTimeMillis().toString(36) + (0..999).random()

    private fun parse(o: JSONObject): Transcript {
        val a = o.optJSONArray("segs") ?: JSONArray()
        val segs = (0 until a.length()).map { i ->
            a.getJSONObject(i).let { Seg(it.optDouble("s").toFloat(), it.optDouble("e").toFloat(), it.optString("t")) }
        }
        return Transcript(o.getString("id"), o.optString("name"), o.optLong("time"), o.optString("text"), segs)
    }

    fun list(c: Context): List<Transcript> =
        (dir(c).listFiles() ?: emptyArray()).filter { it.extension == "json" }
            .sortedByDescending { it.lastModified() }
            .mapNotNull { f -> runCatching { parse(JSONObject(f.readText())) }.getOrNull() }

    fun save(c: Context, t: Transcript) {
        val a = JSONArray()
        t.segs.forEach { a.put(JSONObject().put("s", it.start.toDouble()).put("e", it.end.toDouble()).put("t", it.text)) }
        val o = JSONObject().put("id", t.id).put("name", t.name).put("time", t.time).put("text", t.text).put("segs", a)
        File(dir(c), t.id + ".json").writeText(o.toString())
    }

    fun delete(c: Context, id: String) { File(dir(c), "$id.json").delete() }
}
