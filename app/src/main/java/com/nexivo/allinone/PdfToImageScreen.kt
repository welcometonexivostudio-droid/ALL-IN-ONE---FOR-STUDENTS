package com.nexivo.allinone

import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PdfToImageScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pdfUri by remember { mutableStateOf<Uri?>(null) }
    var pdfName by remember { mutableStateOf("") }
    var pageCount by remember { mutableIntStateOf(0) }
    var asPng by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var message by remember { mutableStateOf<String?>(null) }
    val supported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            message = null
            scope.launch {
                val info = withContext(Dispatchers.IO) { PdfTools.readPdfInfo(context, uri) }
                if (info == null) {
                    pdfUri = null
                    message = "This PDF can't be opened. It may be damaged or password protected."
                } else {
                    pdfUri = uri
                    pdfName = info.first
                    pageCount = info.second
                }
            }
        }
    }

    ToolScaffold(title = "PDF to Image", onBack = onBack) {
        Text(
            "Pick a PDF and save every page as a photo in your gallery.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(16.dp))

        OutlinedButton(
            onClick = { picker.launch(arrayOf("application/pdf")) },
            enabled = !working,
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (pdfUri == null) "Choose PDF" else "Choose a different PDF") }

        if (pdfUri != null) {
            Spacer(modifier = Modifier.height(16.dp))
            Text(pdfName, fontWeight = FontWeight.SemiBold)
            Text(
                "$pageCount page(s)",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(16.dp))
            Text("Save as", style = MaterialTheme.typography.titleSmall)
            FormatOption("JPG (smaller files)", selected = !asPng, enabled = !working) {
                asPng = false
            }
            FormatOption("PNG (best quality)", selected = asPng, enabled = !working) {
                asPng = true
            }
        }

        Box(modifier = Modifier.weight(1f))

        if (!supported) {
            Text(
                "Saving images needs Android 10 or newer.",
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(vertical = 8.dp)
            )
        }
        message?.let {
            Text(
                it,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(vertical = 8.dp)
            )
        }
        if (working) {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        Button(
            onClick = {
                val uri = pdfUri
                if (uri != null) {
                    working = true
                    progress = 0f
                    message = null
                    val baseName = pdfName
                        .substringBeforeLast('.')
                        .replace(Regex("[^A-Za-z0-9_-]"), "_")
                        .ifEmpty { "pdf" }
                    val png = asPng
                    scope.launch {
                        val saved = withContext(Dispatchers.IO) {
                            PdfTools.pdfToImages(context, uri, baseName, png) { done, total ->
                                progress = done.toFloat() / total
                            }
                        }
                        working = false
                        message = if (saved > 0) {
                            "Saved $saved image(s) to Pictures/All in One."
                        } else {
                            "Could not convert this PDF."
                        }
                    }
                }
            },
            enabled = pdfUri != null && !working && supported,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Convert to images") }
        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun FormatOption(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onSelect: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onSelect),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        Text(label, modifier = Modifier.padding(start = 8.dp))
    }
}
