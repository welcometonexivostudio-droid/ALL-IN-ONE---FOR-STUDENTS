package com.nexivo.allinone

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream

object ImageCompressor {

    /**
     * Resize to width x height, then find the highest JPEG quality
     * that keeps the file at or under maxKb. Returns null if even the
     * lowest quality is too big.
     */
    fun compressToTarget(source: Bitmap, width: Int, height: Int, maxKb: Int): ByteArray? {
        val resized = Bitmap.createScaledBitmap(source, width, height, true)
        val maxBytes = maxKb * 1024

        var low = 5
        var high = 100
        var best: ByteArray? = null

        while (low <= high) {
            val mid = (low + high) / 2
            val out = ByteArrayOutputStream()
            resized.compress(Bitmap.CompressFormat.JPEG, mid, out)
            val bytes = out.toByteArray()
            if (bytes.size <= maxBytes) {
                best = bytes
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return best
    }
}
