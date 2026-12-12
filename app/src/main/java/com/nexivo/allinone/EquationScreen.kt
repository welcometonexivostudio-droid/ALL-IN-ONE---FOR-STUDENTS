package com.nexivo.allinone

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val SUP = "0123456789+-=()nix".zip("⁰¹²³⁴⁵⁶⁷⁸⁹⁺⁻⁼⁽⁾ⁿⁱˣ").toMap()
private val SUB = "0123456789+-=()nixae".zip("₀₁₂₃₄₅₆₇₈₉₊₋₌₍₎ₙᵢₓₐₑ").toMap()
private val SYM = mapOf(
    "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ", "theta" to "θ",
    "lambda" to "λ", "mu" to "μ", "pi" to "π", "sigma" to "σ", "phi" to "φ", "omega" to "ω",
    "Delta" to "Δ", "Sigma" to "Σ", "Omega" to "Ω", "infty" to "∞", "pm" to "±",
    "times" to "×", "div" to "÷", "cdot" to "·", "leq" to "≤", "geq" to "≥", "neq" to "≠",
    "approx" to "≈", "to" to "→", "Rightarrow" to "⇒", "sum" to "∑", "int" to "∫",
    "prod" to "∏", "partial" to "∂", "nabla" to "∇", "sqrt" to "√", "in" to "∈",
    "forall" to "∀", "exists" to "∃", "left" to "", "right" to "", "quad" to "  "
)

private fun conv(t: String, m: Map<Char, Char>) = t.map { m[it] ?: it }.joinToString("")

private fun pretty(src: String): String {
    var s = src
    val fr = Regex("""\\frac\{([^{}]*)\}\{([^{}]*)\}""")
    while (true) {
        val n = fr.replace(s) { "(${it.groupValues[1]})/(${it.groupValues[2]})" }
        if (n == s) break
        s = n
    }
    s = Regex("""\\sqrt\{([^{}]*)\}""").replace(s) { "√(${it.groupValues[1]})" }
    s = Regex("""\^\{([^{}]*)\}""").replace(s) { conv(it.groupValues[1], SUP) }
    s = Regex("""_\{([^{}]*)\}""").replace(s) { conv(it.groupValues[1], SUB) }
    s = Regex("""\^(.)""").replace(s) { conv(it.groupValues[1], SUP) }
    s = Regex("""_(.)""").replace(s) { conv(it.groupValues[1], SUB) }
    s = Regex("""\\([A-Za-z]+)""").replace(s) { SYM[it.groupValues[1]] ?: it.groupValues[1] }
    return s.replace("{", "").replace("}", "").replace("\\,", " ")
}

private fun render(text: String, size: Float, white: Boolean): Bitmap? {
    val lines = pretty(text).split("\n").filter { it.isNotBlank() }
    if (lines.isEmpty()) return null
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.textSize = size
    p.typeface = Typeface.SERIF
    p.color = Color.BLACK
    val lh = (size * 1.5f).toInt()
    val w = (lines.maxOf { p.measureText(it) } + 60).toInt().coerceIn(1, 6000)
    val h = lh * lines.size + 40
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    if (white) c.drawColor(Color.WHITE)
    lines.forEachIndexed { i, l -> c.drawText(l, 30f, 20f + lh * i + size * 1.1f, p) }
    return bmp
}

private val KEYS = listOf(
    "\\frac{}{}", "\\sqrt{}", "^{}", "_{}", "\\sum", "\\int", "\\pi", "\\theta", "\\alpha",
    "\\beta", "\\lambda", "\\sigma", "\\Delta", "\\infty", "\\pm", "\\times", "\\leq",
    "\\geq", "\\neq", "\\to", "\\partial", "\\nabla"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EquationScreen(onBack: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    var text by remember { mutableStateOf("x = \\frac{-b \\pm \\sqrt{b^2 - 4ac}}{2a}") }
    var size by remember { mutableStateOf(60f) }
    var white by remember { mutableStateOf(true) }
    if (onBack != null) BackHandler { onBack() }
    val bmp = remember(text, size, white) { render(text, size, white) }

    val png = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { u ->
        if (u != null && bmp != null) try {
            ctx.contentResolver.openOutputStream(u)?.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            Toast.makeText(ctx, "Saved", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) { Toast.makeText(ctx, "Failed", Toast.LENGTH_SHORT).show() }
    }
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { u ->
        if (u != null && bmp != null) try {
            val d = PdfDocument()
            val pg = d.startPage(PdfDocument.PageInfo.Builder(bmp.width, bmp.height, 1).create())
            pg.canvas.drawColor(Color.WHITE)
            pg.canvas.drawBitmap(bmp, 0f, 0f, null)
            d.finishPage(pg)
            ctx.contentResolver.openOutputStream(u)?.use { d.writeTo(it) }
            d.close()
            Toast.makeText(ctx, "Saved", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) { Toast.makeText(ctx, "Failed", Toast.LENGTH_SHORT).show() }
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Equation Editor") },
            navigationIcon = { if (onBack != null) TextButton(onClick = { onBack() }) { Text("←") } }
        )
    }) { pad ->
        Column(
            Modifier.padding(pad).padding(16.dp).fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            bmp?.let {
                Surface(color = androidx.compose.ui.graphics.Color.White, modifier = Modifier.fillMaxWidth()) {
                    Image(it.asImageBitmap(), "Preview", Modifier.fillMaxWidth().heightIn(max = 240.dp))
                }
            }
            OutlinedTextField(
                value = text, onValueChange = { text = it },
                label = { Text("LaTeX (new line = new row)") },
                modifier = Modifier.fillMaxWidth().heightIn(min = 100.dp)
            )
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                KEYS.forEach { k ->
                    AssistChip(onClick = { text += k }, label = { Text(pretty(k).ifBlank { k }) })
                }
            }
            Text("Size: ${size.toInt()}")
            Slider(size, { size = it }, valueRange = 30f..140f)
            Row(Modifier.fillMaxWidth()) {
                Text("White background", Modifier.weight(1f))
                Switch(white, { white = it })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button({ png.launch("equation.png") }, enabled = bmp != null, modifier = Modifier.weight(1f)) { Text("Save PNG") }
                Button({ pdf.launch("equation.pdf") }, enabled = bmp != null, modifier = Modifier.weight(1f)) { Text("Save PDF") }
            }
        }
    }
}
