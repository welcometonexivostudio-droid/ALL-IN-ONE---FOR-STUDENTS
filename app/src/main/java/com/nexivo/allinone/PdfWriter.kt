package com.nexivo.allinone

import java.io.OutputStream
import java.util.Locale

/** One PDF page that shows one JPEG image. Coordinates are in points, measured from the top-left. */
class PdfPage(
    val pageWidth: Float,
    val pageHeight: Float,
    val jpeg: ByteArray,
    val imageWidth: Int,
    val imageHeight: Int,
    val drawLeft: Float,
    val drawTop: Float,
    val drawWidth: Float,
    val drawHeight: Float
)

/**
 * Minimal PDF writer. The JPEG bytes go into the file untouched (DCTDecode), so the file size
 * is exactly what the JPEG quality gives, which is much smaller than Android's PdfDocument.
 */
object PdfWriter {

    private class Out(private val target: OutputStream) {
        var count = 0L
        fun write(bytes: ByteArray) {
            target.write(bytes)
            count += bytes.size
        }
        fun text(s: String) = write(s.toByteArray(Charsets.ISO_8859_1))
        fun flush() = target.flush()
    }

    private fun f(v: Float): String = String.format(Locale.US, "%.2f", v)

    /** Writes the PDF and returns its size in bytes. */
    fun write(pages: List<PdfPage>, target: OutputStream): Long {
        require(pages.isNotEmpty()) { "No pages" }
        val out = Out(target)
        val n = pages.size
        val total = 2 + 3 * n
        val offsets = LongArray(total + 1)

        out.text("%PDF-1.4\n")
        out.write(byteArrayOf(0x25, 0xE2.toByte(), 0xE3.toByte(), 0xCF.toByte(), 0xD3.toByte(), 0x0A))

        offsets[1] = out.count
        out.text("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")

        offsets[2] = out.count
        val kids = (0 until n).joinToString(" ") { "${3 + 3 * it} 0 R" }
        out.text("2 0 obj\n<< /Type /Pages /Kids [$kids] /Count $n >>\nendobj\n")

        pages.forEachIndexed { i, p ->
            val pageObj = 3 + 3 * i
            val contentObj = pageObj + 1
            val imageObj = pageObj + 2

            offsets[pageObj] = out.count
            out.text(
                "$pageObj 0 obj\n<< /Type /Page /Parent 2 0 R " +
                    "/MediaBox [0 0 ${f(p.pageWidth)} ${f(p.pageHeight)}] " +
                    "/Resources << /XObject << /Im0 $imageObj 0 R >> >> " +
                    "/Contents $contentObj 0 R >>\nendobj\n"
            )

            val bottom = p.pageHeight - p.drawTop - p.drawHeight
            val content = "q ${f(p.drawWidth)} 0 0 ${f(p.drawHeight)} ${f(p.drawLeft)} ${f(bottom)} cm /Im0 Do Q\n"
            val contentBytes = content.toByteArray(Charsets.ISO_8859_1)
            offsets[contentObj] = out.count
            out.text("$contentObj 0 obj\n<< /Length ${contentBytes.size} >>\nstream\n")
            out.write(contentBytes)
            out.text("endstream\nendobj\n")

            offsets[imageObj] = out.count
            out.text(
                "$imageObj 0 obj\n<< /Type /XObject /Subtype /Image " +
                    "/Width ${p.imageWidth} /Height ${p.imageHeight} " +
                    "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode " +
                    "/Length ${p.jpeg.size} >>\nstream\n"
            )
            out.write(p.jpeg)
            out.text("\nendstream\nendobj\n")
        }

        val xrefPosition = out.count
        out.text("xref\n0 ${total + 1}\n")
        out.text("0000000000 65535 f \n")
        for (k in 1..total) out.text(String.format(Locale.US, "%010d 00000 n \n", offsets[k]))
        out.text("trailer\n<< /Size ${total + 1} /Root 1 0 R >>\nstartxref\n$xrefPosition\n%%EOF\n")
        out.flush()
        return out.count
    }
}
