package com.nexivo.allinone

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

private fun loadPreview(context: Context, uri: Uri): Bitmap? = try {
    val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
} catch (e: Exception) {
    null
}

private fun recognizerFor(hindi: Boolean): TextRecognizer =
    if (hindi) TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
    else TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OcrScreen(onBack: (() -> Unit)? = null) {
    val context = LocalContext.current
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var imageCount by remember { mutableStateOf(0) }
    var text by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var hindi by remember { mutableStateOf(false) }
    var camUri by remember { mutableStateOf<Uri?>(null) }

    if (onBack != null) BackHandler { onBack() }

    fun runOcr(uris: List<Uri>) {
        if (uris.isEmpty()) return
        loading = true
        error = null
        text = ""
        imageCount = uris.size
        progress = 0
        preview = loadPreview(context, uris[0])
        val rec = recognizerFor(hindi)
        val sb = StringBuilder()
        var failed = 0

        fun finish() {
            rec.close()
            loading = false
            text = sb.toString().trim()
            error = when {
                text.isBlank() -> "No text found. Try a clearer, well-lit, straight photo."
                failed > 0 -> "$failed image(s) could not be read."
                else -> null
            }
        }

        fun next(i: Int) {
            if (i >= uris.size) { finish(); return }
            progress = i + 1
            val image = try {
                InputImage.fromFilePath(context, uris[i])
            } catch (e: Exception) {
                failed++; next(i + 1); return
            }
            rec.process(image)
                .addOnSuccessListener { r ->
                    if (uris.size > 1) sb.append("--- Image ${i + 1} ---\n")
                    sb.append(r.text.trim()).append("\n\n")
                    next(i + 1)
                }
                .addOnFailureListener { failed++; next(i + 1) }
        }
        next(0)
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris -> runOcr(uris) }

    val camLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { ok -> if (ok) camUri?.let { runOcr(listOf(it)) } }

    fun launchCamera() {
        try {
            val v = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "ocr_${System.currentTimeMillis()}.jpg")
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            }
            val u = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)
            camUri = u
            if (u != null) camLauncher.launch(u) else error = "Could not open the camera."
        } catch (e: Exception) {
            error = "Camera error: ${e.message}"
        }
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> if (granted) launchCamera() else error = "Camera permission denied." }

    fun openCamera() {
        val declared = try {
            context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
                .requestedPermissions?.contains(Manifest.permission.CAMERA) == true
        } catch (e: Exception) { false }
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (declared && !granted) permLauncher.launch(Manifest.permission.CAMERA) else launchCamera()
    }

    val saver = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) }
                Toast.makeText(context, "Saved", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                error = "Save failed: ${e.message}"
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Image to Text (OCR)") },
                navigationIcon = {
                    if (onBack != null) TextButton(onClick = { onBack() }) { Text("←") }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .padding(16.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                "Extract editable text from textbook photos, handwritten notes and documents.",
                style = MaterialTheme.typography.bodyMedium
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !hindi, onClick = { hindi = false }, label = { Text("English") })
                FilterChip(selected = hindi, onClick = { hindi = true }, label = { Text("Hindi / Devanagari") })
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = { openCamera() },
                    enabled = !loading,
                    modifier = Modifier.weight(1f)
                ) { Text("Camera") }
                Button(
                    onClick = { picker.launch("image/*") },
                    enabled = !loading,
                    modifier = Modifier.weight(1f)
                ) { Text("Gallery (multi)") }
            }

            preview?.let {
                Image(
                    bitmap = it.asImageBitmap(),
                    contentDescription = "Selected image",
                    modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp),
                    contentScale = ContentScale.Fit
                )
                if (imageCount > 1) Text("$imageCount images selected", style = MaterialTheme.typography.bodySmall)
            }

            if (loading) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                    Spacer(Modifier.width(12.dp))
                    Text("Reading image $progress of $imageCount...")
                }
            }

            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            if (text.isNotBlank()) {
                val words = text.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
                Text("$words words · ${text.length} characters", style = MaterialTheme.typography.labelMedium)

                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Extracted text (editable)") },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 220.dp)
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { text = text.replace(Regex("(?<![.:?!\\n])\\n(?!\\n)"), " ") },
                        modifier = Modifier.weight(1f)
                    ) { Text("Join lines") }
                    OutlinedButton(
                        onClick = { text = text.replace(Regex("[ \\t]+"), " ").replace(Regex("\\n{3,}"), "\n\n") },
                        modifier = Modifier.weight(1f)
                    ) { Text("Clean spaces") }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("OCR text", text))
                            Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Copy") }
                    Button(
                        onClick = {
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, text)
                            }
                            context.startActivity(Intent.createChooser(send, "Share text"))
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Share") }
                    Button(
                        onClick = { saver.launch("ocr_text.txt") },
                        modifier = Modifier.weight(1f)
                    ) { Text("Save .txt") }
                }

                TextButton(
                    onClick = { text = ""; preview = null; imageCount = 0; error = null },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Clear") }
            }
        }
    }
}
