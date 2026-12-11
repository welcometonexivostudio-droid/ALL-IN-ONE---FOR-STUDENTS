package com.nexivo.allinone

import android.content.ActivityNotFoundException
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private fun <T> List<T>.moved(from: Int, to: Int): List<T> {
    val list = toMutableList()
    val item = list.removeAt(from)
    list.add(to, item)
    return list
}

@Composable
fun ImageToPdfScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("allinone", Context.MODE_PRIVATE) }
    var history by remember { mutableStateOf(ActivityLog.load(prefs, "pdf")) }
    var showHistory by remember { mutableStateOf(false) }

    var pages by remember { mutableStateOf<List<PageItem>>(emptyList()) }
    var nextId by remember { mutableLongStateOf(1L) }

    var pageSize by remember { mutableStateOf(PageSizeOption.A4) }
    var orientation by remember { mutableStateOf(OrientationOption.AUTO) }
    var margin by remember { mutableStateOf(MarginOption.SMALL) }
    var quality by remember { mutableStateOf(QualityOption.MEDIUM) }
    var targetKb by remember { mutableStateOf("200") }
    var filter by remember { mutableStateOf(FilterOption.ORIGINAL) }
    var fileName by remember { mutableStateOf("Document") }
    var showSettings by remember { mutableStateOf(true) }

    var working by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var status by remember { mutableStateOf("") }
    var job by remember { mutableStateOf<Job?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<SavedFile?>(null) }
    var cameraUri by rememberSaveable { mutableStateOf<Uri?>(null) }

    fun addUris(uris: List<Uri>) {
        var id = nextId
        val added = uris.map { PageItem(id++, it, 0) }
        nextId = id
        pages = pages + added
        result = null
        message = null
    }

    fun startBuild(target: Uri) {
        val snapshot = pages
        val options = PdfOptions(
            pageSize = pageSize,
            orientation = orientation,
            margin = margin,
            quality = quality,
            targetKb = (targetKb.toIntOrNull() ?: 200).coerceIn(20, 20000),
            filter = filter
        )
        working = true
        progress = 0f
        status = "Starting…"
        message = null
        result = null
        job = scope.launch {
            try {
                val built = PdfTools.buildPdf(context, snapshot, options, target) { text, value ->
                    status = text
                    progress = value
                }
                if (built.ok) {
                    val size = FileUtils.sizeOf(context, target).let { if (it > 0) it else built.bytes }
                    result = SavedFile(target, "application/pdf", built.pages, size, built.note)
                    FileUtils.keepAccess(context, target)
                    history = ActivityLog.add(
                        prefs,
                        LogEntry(
                            tool = "pdf",
                            title = FileUtils.displayName(context, target, "document.pdf"),
                            detail = "${built.pages} page(s), ${FileUtils.formatSize(size)}",
                            uris = listOf(target.toString()),
                            mime = "application/pdf",
                            time = System.currentTimeMillis()
                        )
                    )
                } else {
                    message = built.note ?: "Could not create the PDF."
                    FileUtils.deleteQuietly(context, target)
                }
            } catch (e: CancellationException) {
                FileUtils.deleteQuietly(context, target)
                message = "Cancelled."
                throw e
            } catch (e: OutOfMemoryError) {
                FileUtils.deleteQuietly(context, target)
                message = "Not enough memory. Try Medium or Low quality, or fewer pages at a time."
            } catch (e: Exception) {
                FileUtils.deleteQuietly(context, target)
                message = "Something went wrong while creating the PDF."
            } finally {
                working = false
            }
        }
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris -> if (uris.isNotEmpty()) addUris(uris) }

    val camera = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { ok ->
        val uri = cameraUri
        if (ok && uri != null) addUris(listOf(uri))
    }

    val saver = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { target -> if (target != null) startBuild(target) }

    fun launchCamera() {
        try {
            val dir = File(context.cacheDir, "camera").apply { mkdirs() }
            val file = File(dir, "photo_" + System.currentTimeMillis() + ".jpg")
            val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
            cameraUri = uri
            camera.launch(uri)
        } catch (e: ActivityNotFoundException) {
            FileUtils.toast(context, "No camera app found")
        } catch (e: Exception) {
            FileUtils.toast(context, "Could not open the camera")
        }
    }

    ToolScaffold(
        title = "Image to PDF",
        onBack = onBack,
        actions = {
            if (!showHistory && pages.isNotEmpty() && !working) {
                IconButton(onClick = { pages = emptyList(); result = null; message = null }) {
                    Icon(painterResource(R.drawable.ic_trash), contentDescription = "Remove all")
                }
            }
            IconButton(onClick = { showHistory = !showHistory }) {
                Icon(painterResource(R.drawable.ic_history), contentDescription = "History")
            }
        }
    ) {
        if (showHistory) {
            FileHistoryPanel(
                entries = history,
                iconRes = R.drawable.ic_pdf_file,
                modifier = Modifier.weight(1f),
                onOpen = { e -> FileUtils.open(context, Uri.parse(e.uris.first()), e.mime) },
                onShare = { e -> FileUtils.share(context, e.uris.map { Uri.parse(it) }, e.mime) },
                onDelete = { e -> history = ActivityLog.remove(prefs, e) },
                onClear = {
                    ActivityLog.clear(prefs, "pdf")
                    history = emptyList()
                }
            )
        } else {
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                SettingsCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "PDF settings",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { showSettings = !showSettings }) {
                            Text(if (showSettings) "Hide" else "Show")
                        }
                    }
                    if (showSettings) {
                        OptionRow(
                            "Page size",
                            PageSizeOption.entries.map { it to it.label },
                            pageSize, enabled = !working
                        ) { pageSize = it }
                        if (pageSize != PageSizeOption.FIT) {
                            OptionRow(
                                "Orientation",
                                OrientationOption.entries.map { it to it.label },
                                orientation, enabled = !working
                            ) { orientation = it }
                        }
                        OptionRow(
                            "Margin",
                            MarginOption.entries.map { it to it.label },
                            margin, enabled = !working
                        ) { margin = it }
                        OptionRow(
                            "Quality (smaller file = lower quality)",
                            QualityOption.entries.map { it to it.label },
                            quality, enabled = !working
                        ) { quality = it }
                        if (quality == QualityOption.TARGET) {
                            OutlinedTextField(
                                value = targetKb,
                                onValueChange = { v -> targetKb = v.filter { it.isDigit() }.take(5) },
                                label = { Text("Keep the PDF under (KB)") },
                                singleLine = true,
                                enabled = !working,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        OptionRow(
                            "Look",
                            FilterOption.entries.map { it to it.label },
                            filter, enabled = !working
                        ) { filter = it }
                        OutlinedTextField(
                            value = fileName,
                            onValueChange = { fileName = it.take(60) },
                            label = { Text("File name") },
                            singleLine = true,
                            enabled = !working,
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                        )
                    }
                }
            }

            if (pages.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(140.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "Add photos or take one with the camera",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                item {
                    Text(
                        "${pages.size} page(s). Use the arrows to change the order.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                itemsIndexed(pages, key = { _, page -> page.id }) { index, page ->
                    PageRow(
                        index = index,
                        page = page,
                        isLast = index == pages.lastIndex,
                        enabled = !working,
                        onUp = { pages = pages.moved(index, index - 1) },
                        onDown = { pages = pages.moved(index, index + 1) },
                        onRotate = {
                            pages = pages.map {
                                if (it.id == page.id) it.copy(rotation = (it.rotation + 90) % 360) else it
                            }
                        },
                        onRemove = { pages = pages.filter { it.id != page.id } }
                    )
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    message?.let {
                        Text(it, color = MaterialTheme.colorScheme.primary)
                    }
                    if (working) {
                        ProgressPanel(status = status, progress = progress, onCancel = { job?.cancel() })
                    }
                    result?.let { saved ->
                        ResultCard(
                            title = "PDF saved",
                            detail = "${saved.count} page(s), ${FileUtils.formatSize(saved.bytes)}",
                            note = saved.note,
                            onOpen = { FileUtils.open(context, saved.uri, saved.mime) },
                            onShare = { FileUtils.share(context, listOf(saved.uri), saved.mime) }
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ActionButton(
                text = "Add photos",
                iconRes = R.drawable.ic_add,
                filled = false,
                enabled = !working,
                modifier = Modifier.weight(1f)
            ) { picker.launch("image/*") }
            ActionButton(
                text = "Camera",
                iconRes = R.drawable.ic_camera,
                filled = false,
                enabled = !working,
                modifier = Modifier.weight(1f)
            ) { launchCamera() }
        }
        Spacer(modifier = Modifier.height(8.dp))
        ActionButton(
            text = "Create PDF",
            iconRes = R.drawable.ic_image_to_pdf,
            enabled = pages.isNotEmpty() && !working,
            modifier = Modifier.fillMaxWidth()
        ) {
            val safe = fileName.trim()
                .replace(Regex("[\\\\/:*?\"<>|]"), "_")
                .ifEmpty { "Document" }
            saver.launch("$safe.pdf")
        }
        Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun PageRow(
    index: Int,
    page: PageItem,
    isLast: Boolean,
    enabled: Boolean,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onRotate: () -> Unit,
    onRemove: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Thumbnail(page)
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                "Page ${index + 1}",
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onUp, enabled = enabled && index > 0) {
                Icon(painterResource(R.drawable.ic_arrow_up), contentDescription = "Move up")
            }
            IconButton(onClick = onDown, enabled = enabled && !isLast) {
                Icon(painterResource(R.drawable.ic_arrow_down), contentDescription = "Move down")
            }
            IconButton(onClick = onRotate, enabled = enabled) {
                Icon(painterResource(R.drawable.ic_rotate), contentDescription = "Rotate")
            }
            IconButton(onClick = onRemove, enabled = enabled) {
                Icon(painterResource(R.drawable.ic_close), contentDescription = "Remove")
            }
        }
    }
}

@Composable
private fun Thumbnail(page: PageItem) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(initialValue = null, page.uri) {
        value = withContext(Dispatchers.IO) { PdfTools.decodeSampled(context, page.uri, 200) }
    }
    Box(
        modifier = Modifier
            .size(60.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        bitmap?.let {
            Image(
                bitmap = it.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize().rotate(page.rotation.toFloat()),
                contentScale = ContentScale.Fit
            )
        }
    }
}
