package com.nexivo.allinone

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizerOptionsInterface
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.coroutines.resume

object PdfText {
    private suspend fun recognize(bmp: Bitmap, hindi: Boolean): String = suspendCancellableCoroutine { cont ->
        val opts: TextRecognizerOptionsInterface =
            if (hindi) DevanagariTextRecognizerOptions.Builder().build() else TextRecognizerOptions.DEFAULT_OPTIONS
        val rec = TextRecognition.getClient(opts)
        rec.process(InputImage.fromBitmap(bmp, 0))
            .addOnSuccessListener { if (cont.isActive) cont.resume(it.text) }
            .addOnFailureListener { if (cont.isActive) cont.resume("") }
            .addOnCompleteListener { rec.close() }
    }

    /** Text of every page. Pages with almost no text are read with OCR when [ocr] is on. */
    suspend fun pages(context: Context, file: File, ocr: Boolean, hindi: Boolean, tick: (String, Float) -> Unit): List<String> {
        PDFBoxResourceLoader.init(context.applicationContext)
        val texts = ArrayList<String>()
        try {
            PDDocument.load(file).use { doc ->
                val n = doc.numberOfPages
                val st = PDFTextStripper().apply { sortByPosition = true }
                for (i in 1..n) {
                    currentCoroutineContext().ensureActive()
                    st.startPage = i
                    st.endPage = i
                    texts.add(st.getText(doc).trim())
                    tick("Reading page $i of $n", i / n.toFloat() * (if (ocr) 0.4f else 0.9f))
                }
            }
        } catch (e: InvalidPasswordException) {
            throw Exception("This PDF is password protected. Remove the password first.")
        }
        if (ocr && texts.any { it.length < 12 }) {
            val session = PdfSession.open(context, Uri.fromFile(file)) ?: return texts
            try {
                for (i in texts.indices) {
                    if (texts[i].length >= 12) continue
                    currentCoroutineContext().ensureActive()
                    tick("Recognising text on page ${i + 1} of ${texts.size}", 0.4f + 0.55f * (i + 1) / texts.size)
                    val bmp = session.renderDpi(i, 200) ?: continue
                    texts[i] = recognize(bmp, hindi)
                    bmp.recycle()
                }
            } finally {
                session.close()
            }
        }
        return texts
    }
}

object DocxWriter {
    private fun esc(s: String) = s.replace(Regex("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]"), "")
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    /** Joins wrapped PDF lines back into paragraphs. */
    fun paragraphs(page: String): List<String> {
        val out = ArrayList<String>()
        var cur = StringBuilder()
        for (raw in page.lines()) {
            val line = raw.trim()
            if (line.isEmpty()) {
                if (cur.isNotEmpty()) { out.add(cur.toString()); cur = StringBuilder() }
                continue
            }
            if (cur.isNotEmpty()) cur.append(' ')
            cur.append(line)
            if (line.length < 55 || line.last() in ".!?:;") { out.add(cur.toString()); cur = StringBuilder() }
        }
        if (cur.isNotEmpty()) out.add(cur.toString())
        return out
    }

    fun write(pages: List<String>, out: OutputStream) {
        ZipOutputStream(out).use { z ->
            fun put(name: String, text: String) { z.putNextEntry(ZipEntry(name)); z.write(text.toByteArray()); z.closeEntry() }
            val xml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>"""
            put("[Content_Types].xml", xml + """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/></Types>""")
            put("_rels/.rels", xml + """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/></Relationships>""")
            val body = StringBuilder()
            pages.forEachIndexed { i, page ->
                if (i > 0) body.append("""<w:p><w:r><w:br w:type="page"/></w:r></w:p>""")
                for (p in paragraphs(page)) {
                    val heading = p.length < 60 && p == p.uppercase() && p.any { it.isLetter() }
                    body.append("<w:p><w:r>")
                    if (heading) body.append("<w:rPr><w:b/><w:sz w:val=\"28\"/></w:rPr>")
                    body.append("<w:t xml:space=\"preserve\">").append(esc(p)).append("</w:t></w:r></w:p>")
                }
            }
            put("word/document.xml", xml + """<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>""" + body + "</w:body></w:document>")
        }
    }
}

class ConvOptions(val letter: Boolean, val ocr: Boolean, val hindi: Boolean)

enum class DocTarget(val label: String, val ext: String, val mime: String) {
    PDF("PDF", "pdf", "application/pdf"),
    DOCX("Word (DOCX)", "docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
    TXT("Plain text", "txt", "text/plain")
}

fun convTargets(ext: String): List<DocTarget> = when (ext) {
    "docx" -> listOf(DocTarget.PDF, DocTarget.TXT)
    "pptx", "xlsx", "csv", "txt", "md" -> listOf(DocTarget.PDF)
    "pdf" -> listOf(DocTarget.DOCX, DocTarget.TXT)
    else -> emptyList()
}

object DocConvert {
    suspend fun run(
        context: Context, uri: Uri, ext: String, to: DocTarget, opt: ConvOptions,
        out: File, tick: (String, Float) -> Unit
    ) {
        withContext(Dispatchers.IO) {
            tick("Reading file…", 0.05f)
            when (ext) {
                "pdf" -> {
                    val src = File(context.cacheDir, "src_${System.nanoTime()}.pdf")
                    try {
                        context.contentResolver.openInputStream(uri)!!.use { i -> src.outputStream().use { i.copyTo(it) } }
                        val pages = PdfText.pages(context, src, opt.ocr, opt.hindi, tick)
                        if (pages.all { it.isBlank() }) throw Exception("No text found. Turn on OCR for scanned PDFs.")
                        out.outputStream().buffered().use { o ->
                            if (to == DocTarget.DOCX) DocxWriter.write(pages, o) else o.write(pages.joinToString("\n\n").toByteArray())
                        }
                    } finally {
                        src.delete()
                    }
                }
                "docx" -> {
                    val blocks = readDocx(Office.unzip(context, uri) { it.startsWith("word/") })
                    out.outputStream().buffered().use { o ->
                        if (to == DocTarget.TXT) o.write(blocksText(blocks).toByteArray())
                        else DocPdf.write(blocks, o, opt.letter) { a, b -> tick("Laying out $a of $b", 0.3f + 0.7f * a / b) }
                    }
                }
                "pptx" -> {
                    val deck = readPptx(Office.unzip(context, uri) {
                        it.startsWith("ppt/slides/") || it.startsWith("ppt/media/") || it == "ppt/presentation.xml"
                    })
                    out.outputStream().buffered().use { o -> PptxPdf.write(deck, o) { a, b -> tick("Slide $a of $b", 0.2f + 0.8f * a / b) } }
                }
                "xlsx" -> {
                    val blocks = readXlsx(Office.unzip(context, uri) { it.startsWith("xl/") && !it.startsWith("xl/media") })
                    out.outputStream().buffered().use { o ->
                        DocPdf.write(blocks, o, opt.letter, landscape = true) { a, b -> tick("Laying out $a of $b", 0.3f + 0.7f * a / b) }
                    }
                }
                "csv", "txt", "md" -> {
                    val text = context.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
                    val blocks = if (ext == "csv") readCsv(text) else readTxt(text)
                    out.outputStream().buffered().use { o -> DocPdf.write(blocks, o, opt.letter, landscape = ext == "csv") }
                }
                else -> throw Exception("This file type isn't supported.")
            }
        }
    }
}
