package com.nexivo.allinone

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File

/** Logos and signature images added to certificates. They are copied into the app's private folder (nothing leaves the phone). */
object CLogos {
    private var dir: File? = null
    private val cache = HashMap<String, Bitmap>()

    fun init(ctx: Context) { if (dir == null) dir = File(ctx.filesDir, "cert_logos").also { it.mkdirs() } }

    @Synchronized fun get(id: String): Bitmap? {
        cache[id]?.let { return it }
        val f = File(dir ?: return null, "$id.png")
        if (!f.exists()) return null
        val b = BitmapFactory.decodeFile(f.path) ?: return null
        if (cache.size > 12) cache.clear()
        cache[id] = b
        return b
    }

    /** Copies the picked picture (max 1000 px, transparency kept). Returns its id and height/width ratio, or null if it can't be read. */
    fun import(ctx: Context, uri: Uri): Pair<String, Float>? = try {
        init(ctx)
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, o) }
        var s = 1
        while (maxOf(o.outWidth, o.outHeight) / s > 1000) s *= 2
        val bmp = ctx.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = s }) }!!
        val id = "L" + System.currentTimeMillis()
        File(dir!!, "$id.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        id to bmp.height.toFloat() / bmp.width
    } catch (e: Throwable) { null }
}
