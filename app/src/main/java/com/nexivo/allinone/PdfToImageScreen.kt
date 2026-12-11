package com.nexivo.allinone

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PdfToImageScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val galleryOk = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
    val prefs = remember { context.getSharedPreferences("allinone", Context.MODE_PRIVATE) }
    var history by remember { mutableStateOf(ActivityLog.load(prefs, "pdf2img")) }
    var showHistory by remember { mutableStateOf(false) }

    var session by remember { mutableStateOf<PdfSession?>(null) }
    val sessionRef = rememberUpdatedState(session)
    DisposableEffect(Unit) {
        onDispose {
            sessionRef.value?.let { open -> Thread { open.close() }.start() }
        }
    }

    var selected by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var rangeText by remember { mutableStateOf("") }
    var format by remember { mutableStateOf(ExportFormat.JPG) }
    var jpegQuality by remember { mutableFloatStateOf(90f) }
    var dpi by remember { mutableIntStateOf(150) }

    var working by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var status by remember { mutableStateOf("") }
    var job by remember { mutableStateOf<Job?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var savedImages by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var savedZip by remember { mutableStateOf<SavedFile?>(null) }

    fun clearResults() {
        message = null
        savedImages = emptyList()
        savedZip = null
    }

    fun runExport(toZip: Uri?) {
        val current = session ?: return
        val pages = selected.sorted()
        if (pages.isEmpty()) return
        val baseName = PdfTools.safeName(current.name, "pdf")
        val chosenFormat = format
        val quality = jpegQuality.toInt()
        val chosenDpi = dpi
        clearResults()
        working = true
        progress = 0f
        status = "Starting…"
        job = scope.launch {
            try {
                val report: (Int, Int) -> Unit = { done, total ->
                    status = "Saving page $done of $total"
                    progress = done.toFloat() / total
                }
                if (toZip == null) {
                    val saved = PdfTools.exportToGallery(
                        context, current, pages, baseName, chosenFormat, quality, chosenDpi, report
                    )
                    savedImages = saved
                    message = if (saved.isEmpty()) "Could not save the images." else null
                    if (saved.isNotEmpty()) {
                        history = ActivityLog.add(
                            prefs,
                            LogEntry(
                                tool = "pdf2img",
                                title = current.name,
                                detail = "${saved.size} image(s) in your gallery, ${chosenFormat.label}",
                                uris = saved.map { it.toString() },
                                mime = chosenFormat.mime,
                                time = System.currentTimeMillis()
                            )
                        )
                    }
                } else {
                    val written = PdfTools.exportToZip(
                        context, current, pages, baseName, chosenFormat, quality, chosenDpi, toZip, report
                    )
                    if (written > 0) {
                        val size = FileUtils.sizeOf(context, toZip)
                        savedZip = SavedFile(toZip, "application/zip", written, size)
                        FileUtils.keepAccess(context, toZip)
                        history = ActivityLog.add(
                            prefs,
                            LogEntry(
                                tool = "pdf2img",
                                title = FileUtils.displayName(context, toZip, "images.zip"),
                                detail = "$written image(s) in a ZIP, ${FileUtils.formatSize(size)}",
                                uris = listOf(toZip.toString()),
                                mime = "application/zip",
                                time = System.currentTimeMillis()
                            )
                        )
                    } else {
                        message = "Could not create the ZIP file."
                        FileUtils.deleteQuietly(context, toZip)
                    }
                }
            } catch (e: CancellationException) {
                if (toZip != null) FileUtils.deleteQuietly(context, toZip)
                message = "Cancelled."
                throw e
            } catch (e: OutOfMemoryError) {
                if (toZip != null) FileUtils.deleteQuietly(context, toZip)
                message = "Not enough memory. Try a lower resolution."
            } catch (e: Exception) {
                if (toZip != null) FileUtils.deleteQuietly(context, toZip)
                message = "Something went wrong while converting."
            } finally {
                working = false
            }
        }
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                clearResults()
                val opened = withContext(Dispatchers.IO) { PdfSession.open(context, uri) }
                if (opened == null) {
                    message = "This PDF can't be opened. It may be damaged or password protected."
                } else {
                    session?.let { old -> Thread { old.close() }.start() }
                    session = opened
                    selected = (0 until opened.pageCount).toSet()
                    rangeText = ""
                }
            }
        }
    }

    val zipSaver = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { target -> if (target != null) runExport(target) }

    ToolScaffold(
        title = "PDF to Image",
        onBack = onBack,
        actions = {
            IconButton(onClick = { showHistory = !showHistory }) {
                Icon(painterResource(R.drawable.ic_history), contentDescription = "History")
            }
        }
    ) {
        val current = session
        if (showHistory) {
            FileHistoryPanel(
                entries = history,
                iconRes = R.drawable.ic_gallery,
                modifier = Modifier.weight(1f),
                onOpen = { e -> FileUtils.open(context, Uri.parse(e.uris.first()), e.mime) },
                onShare = { e -> FileUtils.share(context, e.uris.map { Uri.parse(it) }, e.mime) },
                onDelete = { e -> history = ActivityLog.remove(prefs, e) },
                onClear = {
                    ActivityLog.clear(prefs, "pdf2img")
                    history = emptyList()
                }
            )
        } else {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(104.dp),
            modifier = Modifier.weight(1f).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    ActionButton(
                        text = if (current == null) "Choose PDF" else "Choose a different PDF",
                        iconRes = R.drawable.ic_pdf_file,
                        filled = current == null,
                        enabled = !working,
                        modifier = Modifier.fillMaxWidth()
                    ) { picker.launch(arrayOf("application/pdf")) }

                    if (current == null) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            "Pick a PDF to see its pages. Choose the pages you want and save them as photos.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    } else {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(current.name, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${current.pageCount} page(s), ${selected.size} selected",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Pill("All", false, !working) { selected = (0 until current.pageCount).toSet() }
                            Pill("None", false, !working) { selected = emptySet() }
                            Pill("Odd pages", false, !working) {
                                selected = (0 until current.pageCount).filter { it % 2 == 0 }.toSet()
                            }
                            Pill("Even pages", false, !working) {
                                selected = (0 until current.pageCount).filter { it % 2 == 1 }.toSet()
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = rangeText,
                                onValueChange = { rangeText = it.take(40) },
                                label = { Text("Pages, e.g. 1-3, 5, 8-") },
                                singleLine = true,
                                enabled = !working,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                                modifier = Modifier.weight(1f)
                            )
                            Pill("Select", false, !working) {
                                val parsed = PageRange.parse(rangeText, current.pageCount)
                                if (parsed == null) {
                                    FileUtils.toast(context, "Enter pages like 1-3, 5 (1 to ${current.pageCount})")
                                } else {
                                    selected = parsed.toSet()
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        SettingsCard {
                            OptionRow(
                                "Format",
                                ExportFormat.entries.map { it to (if (it == ExportFormat.JPG) "JPG (smaller)" else "PNG (sharpest)") },
                                format, enabled = !working
                            ) { format = it }
                            if (format == ExportFormat.JPG) {
                                Text(
                                    "JPG quality: ${jpegQuality.toInt()}%",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Slider(
                                    value = jpegQuality,
                                    onValueChange = { jpegQuality = it },
                                    valueRange = 50f..100f,
                                    enabled = !working
                                )
                            }
                            OptionRow(
                                "Resolution",
                                listOf(
                                    100 to "Small (100 dpi)",
                                    150 to "Standard (150 dpi)",
                                    200 to "High (200 dpi)",
                                    300 to "Ultra (300 dpi)"
                                ),
                                dpi, enabled = !working
                            ) { dpi = it }
                        }
                    }

                    message?.let {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(it, color = MaterialTheme.colorScheme.primary)
                    }
                    if (!galleryOk && current != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            "On this Android version, pages can be saved as a ZIP file.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (working) {
                        Spacer(modifier = Modifier.height(8.dp))
                        ProgressPanel(status = status, progress = progress, onCancel = { job?.cancel() })
                    }
                    if (savedImages.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        ResultCard(
                            title = "Saved to your gallery",
                            detail = "${savedImages.size} image(s) in Pictures/All in One",
                            note = null,
                            onOpen = { FileUtils.open(context, savedImages.first(), format.mime) },
                            onShare = { FileUtils.share(context, savedImages, format.mime) }
                        )
                    }
                    savedZip?.let { zip ->
                        Spacer(modifier = Modifier.height(8.dp))
                        ResultCard(
                            title = "ZIP saved",
                            detail = "${zip.count} image(s), ${FileUtils.formatSize(zip.bytes)}",
                            note = null,
                            onOpen = null,
                            onShare = { FileUtils.share(context, listOf(zip.uri), zip.mime) }
                        )
                    }
                    if (current != null) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            "Tap pages to choose them",
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                }
            }

            if (current != null) {
                items(count = current.pageCount, key = { it }) { index ->
                    PageThumb(
                        session = current,
                        index = index,
                        selected = index in selected,
                        enabled = !working
                    ) {
                        selected = if (index in selected) selected - index else selected + index
                    }
                }
            }
        }

        if (current != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (galleryOk) {
                    ActionButton(
                        text = "Save to gallery",
                        iconRes = R.drawable.ic_gallery,
                        enabled = selected.isNotEmpty() && !working,
                        modifier = Modifier.weight(1f)
                    ) { runExport(null) }
                }
                ActionButton(
                    text = "Save as ZIP",
                    iconRes = R.drawable.ic_zip,
                    filled = !galleryOk,
                    enabled = selected.isNotEmpty() && !working,
                    modifier = Modifier.weight(1f)
                ) {
                    zipSaver.launch(PdfTools.safeName(current.name, "pdf") + "_images.zip")
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
        }
    }
}

@Composable
private fun PageThumb(
    session: PdfSession,
    index: Int,
    selected: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit
) {
    val bitmap by produceState<Bitmap?>(initialValue = null, session, index) {
        value = session.thumbnail(index)
    }
    val shape = RoundedCornerShape(10.dp)
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .aspectRatio(0.72f)
            .clip(shape)
            .background(Color.White)
            .border(
                width = if (selected) 3.dp else 1.dp,
                color = if (selected) scheme.primary else scheme.outlineVariant,
                shape = shape
            )
            .clickable(enabled = enabled, onClick = onToggle)
    ) {
        bitmap?.let {
            Image(
                bitmap = it.asImageBitmap(),
                contentDescription = "Page ${index + 1}",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit
            )
        }
        Text(
            text = "${index + 1}",
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(4.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xAA000000))
                .padding(horizontal = 6.dp, vertical = 2.dp)
        )
        if (selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(scheme.primary),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painterResource(R.drawable.ic_check),
                    contentDescription = null,
                    tint = scheme.onPrimary,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}
