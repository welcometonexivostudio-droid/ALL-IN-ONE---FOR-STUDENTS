package com.nexivo.allinone

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/** All logic lives here; the screen below only draws it. */
private class TrState(val ctx: Context, val scope: CoroutineScope) {
    private val prefs = ctx.getSharedPreferences("transcribe", Context.MODE_PRIVATE)
    var key by mutableStateOf(prefs.getString("key", "") ?: "")
    var lang by mutableStateOf("auto")
    var accurate by mutableStateOf(false)
    var text by mutableStateOf("")
    var segs by mutableStateOf<List<Seg>>(emptyList())
    var stamps by mutableStateOf(false)
    var busy by mutableStateOf(false)
    var msg by mutableStateOf<String?>(null)
    var history by mutableStateOf(TrStore.list(ctx))
    var curId by mutableStateOf<String?>(null)
    var curName = ""
    var rec by mutableStateOf<MediaRecorder?>(null)
    var secs by mutableIntStateOf(0)
    var paused by mutableStateOf(false)
    var sr by mutableStateOf<SpeechRecognizer?>(null)
    var partial by mutableStateOf("")
    private var recFile: File? = null
    private var cancelled = false

    fun setKey(k: String) { key = k.trim(); prefs.edit().putString("key", key).apply() }
    fun render() { if (segs.isNotEmpty()) text = if (stamps) TrFmt.stamped(segs) else TrFmt.plain(segs) }
    fun persist() {
        val id = curId ?: return
        TrStore.save(ctx, Transcript(id, curName, System.currentTimeMillis(), text, segs))
    }
    fun begin(name: String) { curId = TrStore.newId(); curName = name; persist(); history = TrStore.list(ctx) }
    fun load(t: Transcript) {
        shutdown(); curId = t.id; curName = t.name; segs = t.segs; text = t.text; stamps = t.text.startsWith("["); msg = null
    }
    fun clear() { shutdown(); curId = null; text = ""; segs = emptyList(); msg = null; partial = "" }
    fun delete(t: Transcript) { TrStore.delete(ctx, t.id); if (curId == t.id) clear(); history = TrStore.list(ctx) }
    fun cancel() { cancelled = true; Whisper.cancel() }
    fun shutdown() { stopRec(false); stopLive(false) }

    fun write(u: Uri?, data: String) {
        if (u == null) return
        runCatching { ctx.contentResolver.openOutputStream(u)?.use { it.write(data.toByteArray()) } }
            .onSuccess { FileUtils.toast(ctx, "Saved") }
            .onFailure { msg = "Couldn't save the file." }
    }

    // ---------- file transcription ----------

    fun transcribe(f: File, name: String, mime: String, title: String) {
        if (busy) return
        if (key.isBlank()) { f.delete(); msg = "Add your Groq API key first (key icon, top right)."; return }
        busy = true; msg = null; cancelled = false
        val k = key
        val model = if (accurate) "whisper-large-v3" else "whisper-large-v3-turbo"
        val l = lang
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { Whisper.transcribe(k, f, name, mime, model, l) } }
            f.delete()
            busy = false
            r.onSuccess { (full, s) ->
                segs = s; stamps = false
                text = if (s.isEmpty()) full else TrFmt.plain(s)
                if (text.isBlank()) { msg = "No speech found in this audio." } else { begin(title) }
            }.onFailure {
                msg = when {
                    cancelled -> "Cancelled."
                    it is java.io.IOException -> "Network problem: " + (it.message ?: "check your connection")
                    else -> it.message ?: "Transcription failed."
                }
            }
        }
    }

    fun pick(u: Uri) {
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { copyPicked(ctx, u) }.getOrNull() }
            if (r == null) { msg = "Couldn't read that file." }
            else if (r.first.length() > 100L * 1024 * 1024) { r.first.delete(); msg = "That file is over 100 MB. Trim it first." }
            else { transcribe(r.first, r.second, r.third, r.second.substringBeforeLast('.')) }
        }
    }

    // ---------- recorder (16 kHz mono AAC, about 14 MB per hour) ----------

    @Suppress("DEPRECATION")
    private fun newRecorder(): MediaRecorder = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else MediaRecorder()

    fun startRec() {
        try {
            val f = File(ctx.cacheDir, "rec_" + System.currentTimeMillis() + ".m4a")
            val r = newRecorder()
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioChannels(1)
            r.setAudioSamplingRate(16000)
            r.setAudioEncodingBitRate(32000)
            r.setOutputFile(f.absolutePath)
            r.prepare(); r.start()
            recFile = f; secs = 0; paused = false; msg = null; rec = r
        } catch (e: Exception) {
            msg = "Can't start recording: " + (e.message ?: "unknown error")
        }
    }

    fun togglePause() {
        val r = rec ?: return
        if (Build.VERSION.SDK_INT >= 24) {
            runCatching { if (paused) r.resume() else r.pause() }
            paused = !paused
        }
    }

    fun stopRec(send: Boolean) {
        val r = rec ?: return
        rec = null; paused = false
        val ok = runCatching { r.stop() }.isSuccess
        runCatching { r.release() }
        val f = recFile
        recFile = null
        if (send && ok && f != null && f.length() > 0L) { transcribe(f, "recording.m4a", "audio/mp4", "Lecture " + trStamp()) }
        else { f?.delete(); if (send) msg = "That recording was too short." }
    }

    // ---------- live dictation (phone speech recogniser, works offline if the language pack is installed) ----------

    private fun again(r: SpeechRecognizer, i: Intent) {
        Handler(Looper.getMainLooper()).postDelayed({ if (sr === r) { runCatching { r.startListening(i) } } }, 300)
    }

    fun startLive() {
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) { msg = "Speech recognition isn't available on this phone."; return }
        clear()
        val r = SpeechRecognizer.createSpeechRecognizer(ctx)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, when (lang) { "hi" -> "hi-IN"; "en" -> "en-IN"; else -> Locale.getDefault().toLanguageTag() })
        }
        r.setRecognitionListener(object : RecognitionListener {
            override fun onResults(b: Bundle?) {
                val t = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!t.isNullOrBlank()) { text = if (text.isBlank()) t else text.trimEnd() + " " + t }
                partial = ""
                again(r, intent)
            }
            override fun onPartialResults(b: Bundle?) {
                partial = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: ""
            }
            override fun onError(e: Int) {
                partial = ""
                if (sr !== r) return
                if (e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT || e == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) {
                    again(r, intent)
                } else {
                    msg = if (e == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) "Microphone permission is needed." else "Dictation stopped (error $e)."
                    stopLive(true)
                }
            }
            override fun onReadyForSpeech(p: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(v: Float) {}
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(t: Int, p: Bundle?) {}
        })
        sr = r
        r.startListening(intent)
    }

    fun stopLive(keep: Boolean = true) {
        val r = sr ?: return
        sr = null; partial = ""
        runCatching { r.stopListening(); r.destroy() }
        if (keep && text.isNotBlank()) { if (curId == null) { begin("Dictation " + trStamp()) } else { persist() } }
    }
}

    // ---------- recorder (16 kHz mono AAC, about 14 MB per hour) ----------

    @Suppress("DEPRECATION")
    private fun newRecorder(): MediaRecorder = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else MediaRecorder()

    fun startRec() {
        try {
            val f = File(ctx.cacheDir, "rec_" + System.currentTimeMillis() + ".m4a")
            val r = newRecorder()
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioChannels(1)
            r.setAudioSamplingRate(16000)
            r.setAudioEncodingBitRate(32000)
            r.setOutputFile(f.absolutePath)
            r.prepare(); r.start()
            recFile = f; secs = 0; paused = false; msg = null; rec = r
        } catch (e: Exception) {
            msg = "Can't start recording: " + (e.message ?: "unknown error")
        }
    }

    fun togglePause() {
        val r = rec ?: return
        if (Build.VERSION.SDK_INT >= 24) {
            runCatching { if (paused) r.resume() else r.pause() }
            paused = !paused
        }
    }

    fun stopRec(send: Boolean) {
        val r = rec ?: return
        rec = null; paused = false
        val ok = runCatching { r.stop() }.isSuccess
        runCatching { r.release() }
        val f = recFile
        recFile = null
        if (send && ok && f != null && f.length() > 0L) { transcribe(f, "recording.m4a", "audio/mp4", "Lecture " + trStamp()) }
        else { f?.delete(); if (send) msg = "That recording was too short." }
    }

    // ---------- live dictation (phone speech recogniser, works offline if the language pack is installed) ----------

    private fun again(r: SpeechRecognizer, i: Intent) {
        Handler(Looper.getMainLooper()).postDelayed({ if (sr === r) { runCatching { r.startListening(i) } } }, 300)
    }

    fun startLive() {
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) { msg = "Speech recognition isn't available on this phone."; return }
        clear()
        val r = SpeechRecognizer.createSpeechRecognizer(ctx)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, when (lang) { "hi" -> "hi-IN"; "en" -> "en-IN"; else -> Locale.getDefault().toLanguageTag() })
        }
        r.setRecognitionListener(object : RecognitionListener {
            override fun onResults(b: Bundle?) {
                val t = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!t.isNullOrBlank()) { text = if (text.isBlank()) t else text.trimEnd() + " " + t }
                partial = ""
                again(r, intent)
            }
            override fun onPartialResults(b: Bundle?) {
                partial = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: ""
            }
            override fun onError(e: Int) {
                partial = ""
                if (sr !== r) return
                if (e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT || e == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) {
                    again(r, intent)
                } else {
                    msg = if (e == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) "Microphone permission is needed." else "Dictation stopped (error $e)."
                    stopLive(true)
                }
            }
            override fun onReadyForSpeech(p: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(v: Float) {}
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(t: Int, p: Bundle?) {}
        })
        sr = r
        r.startListening(intent)
    }

    fun stopLive(keep: Boolean = true) {
        val r = sr ?: return
        sr = null; partial = ""
        runCatching { r.stopListening(); r.destroy() }
        if (keep && text.isNotBlank()) { if (curId == null) { begin("Dictation " + trStamp()) } else { persist() } }
    }
}

@Composable
fun TranscribeScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val s = remember { TrState(context, scope) }
    var keyDlg by remember { mutableStateOf(false) }
    var after by remember { mutableStateOf<(() -> Unit)?>(null) }
    val hint = MaterialTheme.colorScheme.onSurfaceVariant

    fun leave() {
        if (s.rec != null || s.busy) { s.msg = "Stop, discard or cancel first." } else { onBack() }
    }
    BackHandler { leave() }

    val active = s.rec != null || s.sr != null || s.busy
    DisposableEffect(active) { view.keepScreenOn = active; onDispose { view.keepScreenOn = false } }
    DisposableEffect(Unit) { onDispose { s.shutdown() } }
    LaunchedEffect(s.text, s.segs) { delay(800); s.persist() }
    LaunchedEffect(s.rec, s.paused) {
        while (s.rec != null && !s.paused) {
            delay(1000)
            s.secs++
            if (s.secs >= 5700) s.stopRec(true)
        }
    }

    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) { after?.invoke() } else { s.msg = "Microphone permission is needed." }
        after = null
    }
    fun withMic(go: () -> Unit) {
        val has = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (has) { go() } else { after = go; perm.launch(Manifest.permission.RECORD_AUDIO) }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) s.pick(u) }
    val txtOut = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { u -> s.write(u, s.text) }
    val srtOut = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/x-subrip")) { u -> s.write(u, TrFmt.srt(s.segs)) }
    val fileBase = PdfTools.safeName(s.curName.ifBlank { "transcript" }, "transcript")

    ToolScaffold(
        "Audio Transcription", { leave() },
        actions = { IconButton(onClick = { keyDlg = true }) { Icon(painterResource(R.drawable.ic_key), "API key") } }
    ) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (s.key.isBlank()) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text("Audio files are transcribed with Whisper on Groq. Get a free key at console.groq.com and add it here.", style = MaterialTheme.typography.bodySmall)
                        TextButton({ keyDlg = true }) { Text("Add API key") }
                    }
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("auto" to "Auto", "en" to "English", "hi" to "Hindi").forEach { (c, n) -> Pill(n, s.lang == c) { s.lang = c } }
                Pill("Fast", !s.accurate) { s.accurate = false }
                Pill("Accurate", s.accurate) { s.accurate = true }
            }

            if (s.busy) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(Modifier.size(24.dp))
                    Text("Transcribing…", Modifier.weight(1f))
                    Pill("Cancel", false) { s.cancel() }
                }
            } else if (s.rec != null) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(TrFmt.clock(s.secs.toFloat()), fontSize = 40.sp, fontWeight = FontWeight.Bold)
                        Text(if (s.paused) "Paused" else "Recording… keep this screen open", style = MaterialTheme.typography.bodySmall, color = hint)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedButton(onClick = { s.togglePause() }) { Text(if (s.paused) "Resume" else "Pause") }
                            Button(onClick = { s.stopRec(true) }) { Text("Stop & transcribe") }
                            TextButton(onClick = { s.stopRec(false) }) { Text("Discard") }
                        }
                    }
                }
            } else if (s.sr != null) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Listening… speak now", fontWeight = FontWeight.SemiBold)
                        if (s.partial.isNotBlank()) Text(s.partial, color = hint)
                        Button(onClick = { s.stopLive() }) { Text("Stop dictation") }
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionButton("Record", R.drawable.ic_mic, Modifier.weight(1f)) { withMic { s.startRec() } }
                    ActionButton("Audio file", R.drawable.ic_list_add, Modifier.weight(1f), filled = false) { picker.launch(arrayOf("audio/*", "video/mp4")) }
                }
                ActionButton("Live dictation", R.drawable.ic_mic, Modifier.fillMaxWidth(), filled = false) { withMic { s.startLive() } }
            }

            s.msg?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            if (s.text.isNotBlank()) {
                val words = s.text.trim().split(Regex("\\s+")).size
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("$words words", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                    if (s.segs.isNotEmpty()) Pill("Timestamps", s.stamps) { s.stamps = !s.stamps; s.render() }
                }
                OutlinedTextField(s.text, { s.text = it }, Modifier.fillMaxWidth().heightIn(min = 220.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill("Copy", false) {
                        (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Transcript", s.text))
                        FileUtils.toast(context, "Copied")
                    }
                    Pill("Share", false) {
                        val i = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, s.text) }
                        context.startActivity(Intent.createChooser(i, "Share transcript"))
                    }
                    Pill("Save .txt", false) { txtOut.launch("$fileBase.txt") }
                    if (s.segs.isNotEmpty()) Pill("Save .srt", false) { srtOut.launch("$fileBase.srt") }
                    Pill("Clear", false) { s.clear() }
                }
            }

            if (s.history.isNotEmpty()) {
                Text("Saved transcripts", style = MaterialTheme.typography.titleSmall)
                s.history.forEach { t ->
                    key(t.id) {
                        Card(Modifier.fillMaxWidth().clickable { s.load(t) }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f).padding(12.dp)) {
                                    Text(t.name, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                    Text(trStamp(t.time) + " · " + t.text.take(50).replace('\n', ' '), style = MaterialTheme.typography.bodySmall, color = hint, maxLines = 1)
                                }
                                IconButton(onClick = { s.delete(t) }) { Icon(painterResource(R.drawable.ic_trash), "Delete") }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }

    if (keyDlg) {
        var k by remember { mutableStateOf(s.key) }
        AlertDialog(
            onDismissRequest = { keyDlg = false }, title = { Text("Groq API key") },
            text = {
                Column {
                    OutlinedTextField(k, { k = it }, Modifier.fillMaxWidth(), singleLine = true, visualTransformation = PasswordVisualTransformation(), label = { Text("gsk_...") })
                    Text("Free at console.groq.com. Stored only on this phone.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                }
            },
            confirmButton = { TextButton({ s.setKey(k); keyDlg = false }) { Text("Save") } },
            dismissButton = { TextButton({ keyDlg = false }) { Text("Cancel") } }
        )
    }
}
