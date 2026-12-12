package com.nexivo.allinone

import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDCheckBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTerminalField
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import java.io.File

/** A fillable field found in the PDF. Position and size are fractions of the page. */
class FieldBox(val page: Int, val x: Float, val y: Float, val w: Float, val h: Float, val checkbox: Boolean)

object FormFields {
    fun load(context: Context, file: File): List<FieldBox> = try {
        PDFBoxResourceLoader.init(context.applicationContext)
        PDDocument.load(file).use { doc ->
            val form = doc.documentCatalog.acroForm ?: return@use emptyList<FieldBox>()
            val annots = doc.pages.map { it.annotations }
            val out = ArrayList<FieldBox>()
            for (f in form.fieldTree) {
                val check = f is PDCheckBox
                if (f !is PDTextField && !check) continue
                for (wd in (f as PDTerminalField).widgets) {
                    val r = wd.rectangle ?: continue
                    val idx = annots.indexOfFirst { l -> l.any { it.cosObject == wd.cosObject } }
                    if (idx < 0 || r.width < 4f || r.height < 4f) continue
                    val pg = doc.getPage(idx)
                    if (pg.rotation != 0) continue
                    val b = pg.cropBox
                    out.add(FieldBox(
                        idx, (r.lowerLeftX - b.lowerLeftX) / b.width,
                        1f - (r.upperRightY - b.lowerLeftY) / b.height,
                        r.width / b.width, r.height / b.height, check
                    ))
                }
            }
            out
        }
    } catch (e: Throwable) { emptyList() }
}
