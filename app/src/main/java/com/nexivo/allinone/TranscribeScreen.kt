package com.nexivo.allinone

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/** Uploads one audio file to Groq Whisper and returns plain text. Throws a readable message on failure. */
private fun groqTranscribe(key: String, file: File, name: String, mime: String, model: String, lang: String): String {
    val boundary = "----nx" + System.currentTimeMillis()
    val c = URL("https://api.groq.com/openai/v1/audio/transcriptions").openConnection() as HttpURLConnection
    try {
        val fields = mutableListOf("model" to model, "response_format" to "text")
        if (lang != "auto") fields.add("language" to lang)
        val sb = StringBuilder()
        for ((k, v) in fields) {
            sb.append("--").append(boundary).append("\r\nContent-Disposition: form-data; name=\"").append(k)
                .append("\"\r\n\r\n").append(v).append("\r\n")
        }
        sb.append("--").append(boundary).append("\r\nContent-Disposition: form-data; name=\"file\"; filename=\"")
            .append(name.replace("\"", "")).append("\"\r\nContent-Type: ").append(mime).append("\r\n\r\n")
        val head = sb.toString().toByteArray()
        val tail = ("\r\n--" + boundary + "--\r\n").toByteArray()
        c.requestMethod = "POST"
        c.doOutput = true
        c.connectTimeout = 20000
        c.readTimeout = 600000
        c.setRequestProperty("Authorization", "Bearer " + key)
        c.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary)
        c.setFixedLengthStreamingMode(head.size.toLong() + file.length() + tail.size.toLong())
        c.outputStream.use { o ->
            o.write(head)
            file.inputStream().use { it.copyTo(o) }
            o.write(tail)
        }
        val code = c.responseCode
        val body = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        if (code in 200..299) return body.trim()
        throw Exception(
            when (code) {
                401 -> "Invalid API key. Tap Key and paste it again."
                413 -> "File too large (25 MB limit on the free plan)."
                429 -> "Rate limit reached. Try again later."
                else -> "Error " + code + ": " + body.take(150)
            }
        )
    } finally {
        c.disconnect()
    }
}

/** Copies the picked file into the app cache. Returns file, display name, mime type. */
private fun copyIn(ctx: Context, uri: Uri): Triple<File, String, String>? {
    var name = "audio.m4a"
    try {
        ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (i >= 0) name = c.getString(i) ?: name
            }
        }
    } catch (e: Exception) {
    }
    val mime = ctx.contentResolver.getType(uri) ?: "audio/mpeg"
    if (!name.contains('.')) name += ".m4a"
    val f = File(ctx.cacheDir, "tr_" + System.currentTimeMillis())
    val ins = ctx.contentResolver.openInputStream(uri) ?: return null
    ins.use { i -> f.outputStream().use { o -> i.copyTo(o) } }
    return Triple(f, name, mime)
}

@Composable
fun TranscribeScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { ctx.getSharedPreferences("transcribe", Context.MODE_PRIVATE) }
    var key by remember { mutableStateOf(prefs.getString("key", "") ?: "") }
    var lang by remember { mutableStateOf("auto") }
    var fast by remember { mutableStateOf(true) }
    var text by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    var keyDlg by remember { mutableStateOf(false) }

    val speak = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            val t = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!t.isNullOrBlank()) {
                text = if (text.isBlank()) t else text.trimEnd() + " " + t
            }
        }
    }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) {
            if (key.isBlank()) {
                msg = "Add your free Groq key first (Key button, top right)."
                keyDlg = true
            } else {
                busy = true
                msg = ""
                val k = key
                val l = lang
                val model = if (fast) "whisper-large-v3-turbo" else "whisper-large-v3"
                scope.launch {
                    val res = withContext(Dispatchers.IO) {
                        runCatching {
                            val inp = copyIn(ctx, u) ?: throw Exception("Couldn't read that file.")
                            try {
                                groqTranscribe(k, inp.first, inp.second, inp.third, model, l)
                            } finally {
                                inp.first.delete()
                            }
                        }
                    }
                    busy = false
                    res.onSuccess { t ->
                        if (t.isBlank()) {
                            msg = "No speech found in that audio."
                        } else {
                            text = if (text.isBlank()) t else text.trimEnd() + "\n\n" + t
                        }
                    }
                    res.onFailure { e ->
                        msg = if (e is java.io.IOException) "No internet connection." else (e.message ?: "Transcription failed.")
                    }
                }
            }
        }
    }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { u ->
        if (u != null) {
            try {
                ctx.contentResolver.openOutputStream(u)?.use { it.write(text.toByteArray()) }
                Toast.makeText(ctx, "Saved", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                msg = "Couldn't save the file."
            }
        }
    }

    fun startSpeak() {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        i.putExtra(
            RecognizerIntent.EXTRA_LANGUAGE,
            if (lang == "hi") "hi-IN" else if (lang == "en") "en-IN" else Locale.getDefault().toLanguageTag()
        )
        try {
            speak.launch(i)
        } catch (e: ActivityNotFoundException) {
            msg = "No speech service found on this phone."
        }
    }

    ToolScaffold(
        "Audio Transcription", onBack,
        actions = { TextButton(onClick = { keyDlg = true }) { Text("Key") } }
    ) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Pill("Auto", lang == "auto") { lang = "auto" }
                Pill("English", lang == "en") { lang = "en" }
                Pill("Hindi", lang == "hi") { lang = "hi" }
                Pill(if (fast) "Fast" else "Accurate", false) { fast = !fast }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton("Audio file", R.drawable.ic_list_add, Modifier.weight(1f), enabled = !busy) {
                    pick.launch(arrayOf("audio/*", "video/mp4"))
                }
                ActionButton("Speak", R.drawable.ic_mic, Modifier.weight(1f), enabled = !busy, filled = false) {
                    startSpeak()
                }
            }
            if (busy) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(Modifier.size(24.dp))
                    Text("Transcribing... keep the app open")
                }
            }
            if (msg.isNotBlank()) Text(msg, color = MaterialTheme.colorScheme.error)
            OutlinedTextField(
                text, { text = it }, Modifier.fillMaxWidth().heightIn(min = 240.dp),
                label = { Text("Transcript (editable)") }
            )
            if (text.isNotBlank()) {
                Text(text.trim().split(Regex("\\s+")).size.toString() + " words", style = MaterialTheme.typography.labelMedium)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Pill("Copy", false, text.isNotBlank()) {
                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("Transcript", text))
                    Toast.makeText(ctx, "Copied", Toast.LENGTH_SHORT).show()
                }
                Pill("Share", false, text.isNotBlank()) {
                    val s = Intent(Intent.ACTION_SEND)
                    s.type = "text/plain"
                    s.putExtra(Intent.EXTRA_TEXT, text)
                    ctx.startActivity(Intent.createChooser(s, "Share transcript"))
                }
                Pill("Save .txt", false, text.isNotBlank()) { save.launch("transcript.txt") }
                Pill("Clear", false, text.isNotBlank()) { text = "" }
            }
        }
    }

    if (keyDlg) {
        var k by remember { mutableStateOf(key) }
        AlertDialog(
            onDismissRequest = { keyDlg = false },
            title = { Text("Groq API key") },
            text = {
                Column {
                    OutlinedTextField(
                        k, { k = it }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        label = { Text("gsk_...") }
                    )
                    Text(
                        "Free at console.groq.com. Stored only on this phone.",
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    key = k.trim()
                    prefs.edit().putString("key", key).apply()
                    keyDlg = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { keyDlg = false }) { Text("Cancel") } }
        )
    }
}
