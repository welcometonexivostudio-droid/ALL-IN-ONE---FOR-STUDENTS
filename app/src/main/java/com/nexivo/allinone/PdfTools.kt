package com.nexivo.allinone

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.LruCache
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.concurrent.locks.ReentrantLock
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.concurrent.withLock
import kotlin.math.max
import kotlin.math.min

// ---------- Image to PDF: options ----------

enum class PageSizeOption(val label: String, val width: Float, val height: Float) {
    A4("A4", 595f, 842f),
    LETTER("Letter", 612f, 792f),
    FIT("Fit image", 0f, 0f)
}

enum class OrientationOption(val label: String) { AUTO("Auto"), PORTRAIT("Portrait"), LANDSCAPE("Landscape") }

enum class MarginOption(val label: String, val points: Float) {
    NONE("None", 0f), SMALL("Small", 18f), MEDIUM("Medium", 36f)
}

enum class QualityOption(val label: String) {
    HIGH("High"), MEDIUM("Medium"), LOW("Low"), TARGET("Max size")
}

enum class FilterOption(val label: String) { ORIGINAL("Original"), GRAY("Gray"), SCAN("Scan") }

data class PdfOptions(
    val pageSize: PageSizeOption,
    val orientation: OrientationOption,
    val margin: MarginOption,
    val quality: QualityOption,
    val targetKb: Int,
    val filter: FilterOption
)

data class PageItem(val id: Long, val uri: Uri, val rotation: Int)

data class BuildResult(val ok: Boolean, val pages: Int, val bytes: Long, val note: String?)

enum class ExportFormat(val label: String, val extension: String, val mime: String) {
    JPG("JPG", "jpg", "image/jpeg"),
    PNG("PNG", "png", "image/png")
}

object PdfTools {

    // ---------- Reading images ----------

    /** Decodes an image so its longest side is at most [maxSide], applying EXIF rotation. */
    fun decodeSampled(context: Context, uri: Uri, maxSide: Int): Bitmap? {
        val resolver = context.contentResolver
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / sample > maxSide) sample *= 2

            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            val bitmap = resolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, options)
            } ?: return null

            val orientation = try {
                resolver.openInputStream(uri)?.use {
                    ExifInterface(it).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                } ?: ExifInterface.ORIENTATION_NORMAL
            } catch (e: Exception) {
                ExifInterface.ORIENTATION_NORMAL
            }

            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            }
            if (matrix.isIdentity) {
                bitmap
            } else {
                val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
                if (rotated !== bitmap) bitmap.recycle()
                rotated
            }
        } catch (e: Exception) {
            null
        }
    }

    // ---------- Image to PDF: building ----------

    private fun scanFilter(): ColorMatrixColorFilter {
        val contrast = 1.8f
        val shift = 128f * (1f - contrast) + 30f
        val matrix = ColorMatrix()
        matrix.setSaturation(0f)
        matrix.postConcat(
            ColorMatrix(
                floatArrayOf(
                    contrast, 0f, 0f, 0f, shift,
                    0f, contrast, 0f, 0f, shift,
                    0f, 0f, contrast, 0f, shift,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )
        return ColorMatrixColorFilter(matrix)
    }

    private fun grayFilter(): ColorMatrixColorFilter {
        val matrix = ColorMatrix()
        matrix.setSaturation(0f)
        return ColorMatrixColorFilter(matrix)
    }

    /** Turns one picked image into a PDF page (JPEG bytes + layout). */
    private fun buildPage(
        context: Context,
        item: PageItem,
        options: PdfOptions,
        maxSide: Int,
        jpegQuality: Int
    ): PdfPage? {
        var bitmap = decodeSampled(context, item.uri, maxSide) ?: return null

        val turns = ((item.rotation % 360) + 360) % 360
        if (turns != 0) {
            val matrix = Matrix().apply { postRotate(turns.toFloat()) }
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (rotated !== bitmap) bitmap.recycle()
            bitmap = rotated
        }

        // Flatten onto white (JPEG has no transparency) and apply the chosen look.
        val flat = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(flat)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        when (options.filter) {
            FilterOption.GRAY -> paint.colorFilter = grayFilter()
            FilterOption.SCAN -> paint.colorFilter = scanFilter()
            FilterOption.ORIGINAL -> {}
        }
        canvas.drawBitmap(bitmap, 0f, 0f, paint)
        bitmap.recycle()

        val w = flat.width
        val h = flat.height
        val stream = ByteArrayOutputStream()
        flat.compress(Bitmap.CompressFormat.JPEG, jpegQuality, stream)
        flat.recycle()

        val margin = options.margin.points
        val pageW: Float
        val pageH: Float
        if (options.pageSize == PageSizeOption.FIT) {
            val s = 842f / max(w, h).toFloat()
            pageW = w * s + 2 * margin
            pageH = h * s + 2 * margin
        } else {
            val landscape = when (options.orientation) {
                OrientationOption.AUTO -> w > h
                OrientationOption.PORTRAIT -> false
                OrientationOption.LANDSCAPE -> true
            }
            pageW = if (landscape) options.pageSize.height else options.pageSize.width
            pageH = if (landscape) options.pageSize.width else options.pageSize.height
        }
        val availableW = pageW - 2 * margin
        val availableH = pageH - 2 * margin
        val scale = min(availableW / w, availableH / h)
        val drawW = w * scale
        val drawH = h * scale
        return PdfPage(
            pageWidth = pageW,
            pageHeight = pageH,
            jpeg = stream.toByteArray(),
            imageWidth = w,
            imageHeight = h,
            drawLeft = (pageW - drawW) / 2f,
            drawTop = (pageH - drawH) / 2f,
            drawWidth = drawW,
            drawHeight = drawH
        )
    }

    /** Builds the PDF and writes it to [output]. Reports progress as (status text, 0..1). */
    suspend fun buildPdf(
        context: Context,
        items: List<PageItem>,
        options: PdfOptions,
        output: Uri,
        onProgress: (String, Float) -> Unit
    ): BuildResult {
        // (longest side in pixels, JPEG quality) to try, best first.
        val attempts: List<Pair<Int, Int>> = when (options.quality) {
            QualityOption.HIGH -> listOf(2400 to 90)
            QualityOption.MEDIUM -> listOf(1800 to 78)
            QualityOption.LOW -> listOf(1200 to 60)
            QualityOption.TARGET -> listOf(
                2400 to 85, 2000 to 75, 1600 to 65, 1300 to 55, 1000 to 45, 800 to 35, 600 to 28
            )
        }

        var pages: List<PdfPage> = emptyList()
        var note: String? = null

        for ((attemptIndex, attempt) in attempts.withIndex()) {
            val built = ArrayList<PdfPage>()
            for ((index, item) in items.withIndex()) {
                currentCoroutineContext().ensureActive()
                val label = if (attempts.size > 1 && attemptIndex > 0) {
                    "Shrinking to fit ${options.targetKb} KB: page ${index + 1} of ${items.size}"
                } else {
                    "Processing page ${index + 1} of ${items.size}"
                }
                onProgress(label, index.toFloat() / items.size)
                val page = withContext(Dispatchers.Default) {
                    buildPage(context, item, options, attempt.first, attempt.second)
                }
                if (page != null) built.add(page)
            }
            pages = built
            if (options.quality != QualityOption.TARGET || built.isEmpty()) break
            val estimate = built.sumOf { it.jpeg.size.toLong() } + 1500L * built.size
            if (estimate <= options.targetKb * 1024L) break
            if (attemptIndex == attempts.lastIndex) {
                note = "Couldn't reach ${options.targetKb} KB, so it was saved at the smallest quality."
            }
        }

        if (pages.isEmpty()) return BuildResult(false, 0, 0, "None of the images could be read.")

        currentCoroutineContext().ensureActive()
        onProgress("Saving PDF…", 1f)
        val bytes = withContext(Dispatchers.IO) {
            val stream = context.contentResolver.openOutputStream(output, "w")
            if (stream == null) -1L else BufferedOutputStream(stream).use { PdfWriter.write(pages, it) }
        }
        return if (bytes < 0) BuildResult(false, 0, 0, "Could not write the file.")
        else BuildResult(true, pages.size, bytes, note)
    }

    // ---------- PDF to Image: saving ----------

    fun pageFileName(base: String, index: Int, total: Int, format: ExportFormat): String {
        val digits = total.toString().length
        val number = String.format(Locale.US, "%0${digits}d", index + 1)
        return "${base}_page_$number.${format.extension}"
    }

    fun safeName(name: String, fallback: String): String {
        val cleaned = name.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9_-]"), "_").trim('_')
        return cleaned.ifEmpty { fallback }
    }

    /** Saves a bitmap into Pictures/All in One/<folder> using MediaStore (Android 10+). */
    fun saveToGallery(
        context: Context,
        bitmap: Bitmap,
        folder: String,
        fileName: String,
        format: ExportFormat,
        quality: Int
    ): Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, format.mime)
            put(
                MediaStore.Images.Media.RELATIVE_PATH,
                Environment.DIRECTORY_PICTURES + "/All in One/" + folder
            )
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val target = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        return try {
            val compressFormat =
                if (format == ExportFormat.PNG) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
            val ok = resolver.openOutputStream(target)?.use { out ->
                bitmap.compress(compressFormat, quality, out)
            } ?: false
            val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
            resolver.update(target, done, null, null)
            if (ok) target else {
                resolver.delete(target, null, null)
                null
            }
        } catch (e: Exception) {
            resolver.delete(target, null, null)
            null
        }
    }

    /** Renders the chosen pages and saves each one to the gallery. Returns the saved image URIs. */
    suspend fun exportToGallery(
        context: Context,
        session: PdfSession,
        pages: List<Int>,
        baseName: String,
        format: ExportFormat,
        quality: Int,
        dpi: Int,
        onProgress: (Int, Int) -> Unit
    ): List<Uri> {
        val saved = ArrayList<Uri>()
        for ((position, pageIndex) in pages.withIndex()) {
            currentCoroutineContext().ensureActive()
            val bitmap = session.renderDpi(pageIndex, dpi) ?: continue
            val name = pageFileName(baseName, pageIndex, session.pageCount, format)
            val uri = withContext(Dispatchers.IO) { saveToGallery(context, bitmap, baseName, name, format, quality) }
            bitmap.recycle()
            if (uri != null) saved.add(uri)
            onProgress(position + 1, pages.size)
        }
        return saved
    }

    /** Renders the chosen pages into one ZIP file. Returns how many pages were written. */
    suspend fun exportToZip(
        context: Context,
        session: PdfSession,
        pages: List<Int>,
        baseName: String,
        format: ExportFormat,
        quality: Int,
        dpi: Int,
        target: Uri,
        onProgress: (Int, Int) -> Unit
    ): Int {
        var written = 0
        val stream = context.contentResolver.openOutputStream(target, "w") ?: return 0
        val compressFormat =
            if (format == ExportFormat.PNG) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
        ZipOutputStream(BufferedOutputStream(stream)).use { zip ->
            for ((position, pageIndex) in pages.withIndex()) {
                currentCoroutineContext().ensureActive()
                val bitmap = session.renderDpi(pageIndex, dpi) ?: continue
                withContext(Dispatchers.IO) {
                    zip.putNextEntry(ZipEntry(pageFileName(baseName, pageIndex, session.pageCount, format)))
                    bitmap.compress(compressFormat, quality, zip)
                    zip.closeEntry()
                }
                bitmap.recycle()
                written++
                onProgress(position + 1, pages.size)
            }
        }
        return written
    }
}

/**
 * An open PDF. PdfRenderer can only handle one page at a time, so every render takes a lock.
 * Thumbnails are cached so scrolling the page grid stays smooth.
 */
class PdfSession private constructor(
    private val descriptor: ParcelFileDescriptor,
    private val renderer: PdfRenderer,
    val name: String
) {
    val pageCount: Int = renderer.pageCount
    private val lock = ReentrantLock()
    private var closed = false

    private val cache = object : LruCache<Int, Bitmap>(24 * 1024) {
        override fun sizeOf(key: Int, value: Bitmap): Int = value.byteCount / 1024
    }

    private fun renderLocked(index: Int, widthFor: (Int, Int) -> Pair<Int, Int>): Bitmap? {
        if (closed || index < 0 || index >= pageCount) return null
        val page = renderer.openPage(index)
        try {
            val (w, h) = widthFor(page.width, page.height)
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            return bitmap
        } finally {
            page.close()
        }
    }

    suspend fun thumbnail(index: Int): Bitmap? {
        cache.get(index)?.let { return it }
        return withContext(Dispatchers.IO) {
            try {
                val bitmap = lock.withLock {
                    renderLocked(index) { pw, ph ->
                        val width = 240
                        Pair(width, max(1, (ph * (width.toFloat() / pw)).toInt()))
                    }
                }
                if (bitmap != null) cache.put(index, bitmap)
                bitmap
            } catch (e: Exception) {
                null
            }
        }
    }

    /** Renders a page at [dpi] (72 points per inch in PDF), capped so huge pages can't run out of memory. */
    suspend fun renderDpi(index: Int, dpi: Int): Bitmap? = withContext(Dispatchers.IO) {
        try {
            lock.withLock {
                renderLocked(index) { pw, ph ->
                    var scale = dpi / 72f
                    val longest = max(pw, ph) * scale
                    if (longest > 4000f) scale *= 4000f / longest
                    Pair(max(1, (pw * scale).toInt()), max(1, (ph * scale).toInt()))
                }
            }
        } catch (e: Exception) {
            null
        }
    }

    fun close() {
        lock.withLock {
            if (closed) return
            closed = true
            try {
                renderer.close()
            } catch (e: Exception) {
                // already closed
            }
            try {
                descriptor.close()
            } catch (e: Exception) {
                // already closed
            }
        }
        cache.evictAll()
    }

    companion object {
        /** Opens a PDF, or returns null if it is damaged or password protected. Call off the main thread. */
        fun open(context: Context, uri: Uri): PdfSession? {
            return try {
                val descriptor = context.contentResolver.openFileDescriptor(uri, "r") ?: return null
                val renderer = try {
                    PdfRenderer(descriptor)
                } catch (e: Exception) {
                    descriptor.close()
                    return null
                }
                if (renderer.pageCount <= 0) {
                    renderer.close()
                    descriptor.close()
                    return null
                }
                PdfSession(descriptor, renderer, FileUtils.displayName(context, uri, "document.pdf"))
            } catch (e: Exception) {
                null
            }
        }
    }
}
