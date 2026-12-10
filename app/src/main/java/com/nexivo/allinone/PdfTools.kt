package com.nexivo.allinone

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.annotation.RequiresApi
import androidx.exifinterface.media.ExifInterface
import kotlin.math.max
import kotlin.math.min

object PdfTools {

    /** Decode an image so its longest side is at most maxSide, applying EXIF rotation. */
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
                val rotated = Bitmap.createBitmap(
                    bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true
                )
                if (rotated !== bitmap) bitmap.recycle()
                rotated
            }
        } catch (e: Exception) {
            null
        }
    }

    /** One image per A4 page, centred and scaled to fit. Returns true on success. */
    fun imagesToPdf(context: Context, uris: List<Uri>, output: Uri): Boolean {
        val document = PdfDocument()
        return try {
            val pageWidth = 595
            val pageHeight = 842
            val margin = 24
            val paint = Paint(Paint.FILTER_BITMAP_FLAG)
            var pageNumber = 0

            for (uri in uris) {
                val bitmap = decodeSampled(context, uri, 2000) ?: continue
                pageNumber++
                val info = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
                val page = document.startPage(info)
                val canvas = page.canvas
                canvas.drawColor(Color.WHITE)

                val availableW = (pageWidth - 2 * margin).toFloat()
                val availableH = (pageHeight - 2 * margin).toFloat()
                val scale = min(availableW / bitmap.width, availableH / bitmap.height)
                val w = bitmap.width * scale
                val h = bitmap.height * scale
                val left = (pageWidth - w) / 2f
                val top = (pageHeight - h) / 2f
                canvas.drawBitmap(bitmap, null, RectF(left, top, left + w, top + h), paint)

                document.finishPage(page)
                bitmap.recycle()
            }

            if (pageNumber == 0) {
                false
            } else {
                val stream = context.contentResolver.openOutputStream(output)
                if (stream == null) {
                    false
                } else {
                    stream.use { document.writeTo(it) }
                    true
                }
            }
        } catch (e: Exception) {
            false
        } finally {
            document.close()
        }
    }

    /** Returns (file name, page count), or null if the PDF can't be opened. */
    fun readPdfInfo(context: Context, uri: Uri): Pair<String, Int>? {
        return try {
            var name = "document"
            context.contentResolver.query(
                uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) name = cursor.getString(index) ?: name
                }
            }
            val descriptor = context.contentResolver.openFileDescriptor(uri, "r") ?: return null
            val renderer = PdfRenderer(descriptor)
            val count = renderer.pageCount
            renderer.close()
            if (count <= 0) null else Pair(name, count)
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Renders every page and saves it to Pictures/All in One.
     * Needs Android 10+ (uses MediaStore, so no storage permission is required).
     * Returns the number of images saved.
     */
    fun pdfToImages(
        context: Context,
        uri: Uri,
        baseName: String,
        png: Boolean,
        onProgress: (Int, Int) -> Unit
    ): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return 0
        var saved = 0
        try {
            val descriptor = context.contentResolver.openFileDescriptor(uri, "r") ?: return 0
            val renderer = PdfRenderer(descriptor)
            try {
                val total = renderer.pageCount
                for (index in 0 until total) {
                    val page = renderer.openPage(index)
                    try {
                        val longest = max(page.width, page.height).toFloat()
                        val scale = min(3f, 3000f / longest)
                        val w = max(1, (page.width * scale).toInt())
                        val h = max(1, (page.height * scale).toInt())
                        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        if (saveBitmap(context, bitmap, "${baseName}_page_${index + 1}", png)) {
                            saved++
                        }
                        bitmap.recycle()
                    } finally {
                        page.close()
                    }
                    onProgress(index + 1, total)
                }
            } finally {
                renderer.close()
            }
        } catch (e: Exception) {
            // fall through and return what was saved so far
        }
        return saved
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun saveBitmap(context: Context, bitmap: Bitmap, name: String, png: Boolean): Boolean {
        val extension = if (png) "png" else "jpg"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$name.$extension")
            put(MediaStore.Images.Media.MIME_TYPE, if (png) "image/png" else "image/jpeg")
            put(
                MediaStore.Images.Media.RELATIVE_PATH,
                Environment.DIRECTORY_PICTURES + "/All in One"
            )
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val target = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return false
        return try {
            val format = if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
            val ok = resolver.openOutputStream(target)?.use { out ->
                bitmap.compress(format, 92, out)
            } ?: false
            val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
            resolver.update(target, done, null, null)
            if (!ok) resolver.delete(target, null, null)
            ok
        } catch (e: Exception) {
            resolver.delete(target, null, null)
            false
        }
    }
}
