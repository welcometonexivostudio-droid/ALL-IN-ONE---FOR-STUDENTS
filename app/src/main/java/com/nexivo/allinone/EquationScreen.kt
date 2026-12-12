package com.nexivo.allinone

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.OutputStream
// =====================================================================
//  Symbol tables
// =====================================================================

private val eqGreekLower = mapOf(
    "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ", "epsilon" to "ε",
    "varepsilon" to "ϵ", "zeta" to "ζ", "eta" to "η", "theta" to "θ", "vartheta" to "ϑ",
    "iota" to "ι", "kappa" to "κ", "lambda" to "λ", "mu" to "μ", "nu" to "ν", "xi" to "ξ",
    "pi" to "π", "rho" to "ρ", "sigma" to "σ", "tau" to "τ", "upsilon" to "υ", "phi" to "φ",
    "varphi" to "ϕ", "chi" to "χ", "psi" to "ψ", "omega" to "ω"
)
private val eqGreekUpper = mapOf(
    "Gamma" to "Γ", "Delta" to "Δ", "Theta" to "Θ", "Lambda" to "Λ", "Xi" to "Ξ", "Pi" to "Π",
    "Sigma" to "Σ", "Upsilon" to "Υ", "Phi" to "Φ", "Psi" to "Ψ", "Omega" to "Ω"
)
private val eqOps = mapOf(
    "pm" to "±", "mp" to "∓", "times" to "×", "div" to "÷", "cdot" to "·", "ast" to "∗",
    "circ" to "∘", "oplus" to "⊕", "ominus" to "⊖", "otimes" to "⊗", "odot" to "⊙",
    "cup" to "∪", "cap" to "∩", "wedge" to "∧", "land" to "∧", "vee" to "∨", "lor" to "∨",
    "setminus" to "∖"
)
private val eqRels = mapOf(
    "leq" to "≤", "le" to "≤", "geq" to "≥", "ge" to "≥", "neq" to "≠", "ne" to "≠",
    "approx" to "≈", "equiv" to "≡", "sim" to "∼", "simeq" to "≃", "cong" to "≅",
    "propto" to "∝", "ll" to "≪", "gg" to "≫", "in" to "∈", "notin" to "∉", "ni" to "∋",
    "subset" to "⊂", "supset" to "⊃", "subseteq" to "⊆", "supseteq" to "⊇",
    "to" to "→", "rightarrow" to "→", "leftarrow" to "←", "uparrow" to "↑", "downarrow" to "↓",
    "Rightarrow" to "⇒", "Leftarrow" to "⇐", "leftrightarrow" to "↔", "Leftrightarrow" to "⇔",
    "mapsto" to "↦", "implies" to "⟹", "impliedby" to "⟸", "iff" to "⟺", "perp" to "⊥",
    "parallel" to "∥", "mid" to "∣", "vdash" to "⊢", "models" to "⊨",
    "rightleftharpoons" to "⇌", "longrightarrow" to "⟶"
)
private val eqSyms = mapOf(
    "infty" to "∞", "partial" to "∂", "nabla" to "∇", "forall" to "∀", "exists" to "∃",
    "nexists" to "∄", "emptyset" to "∅", "varnothing" to "∅", "angle" to "∠", "degree" to "°",
    "ldots" to "…", "dots" to "…", "cdots" to "⋯", "vdots" to "⋮", "ddots" to "⋱",
    "prime" to "′", "hbar" to "ħ", "ell" to "ℓ", "Re" to "ℜ", "Im" to "ℑ", "aleph" to "ℵ",
    "neg" to "¬", "triangle" to "△", "therefore" to "∴", "because" to "∵", "square" to "□",
    "top" to "⊤", "bot" to "⊥", "star" to "⋆", "dagger" to "†", "bullet" to "•"
)
private val eqBigSyms = mapOf(
    "sum" to "∑", "prod" to "∏", "coprod" to "∐", "int" to "∫", "iint" to "∬",
    "oint" to "∮", "bigcup" to "⋃", "bigcap" to "⋂"
)
private val eqLimFuncs = setOf("lim", "max", "min", "sup", "inf", "limsup", "liminf")
private val eqFuncs = setOf(
    "sin", "cos", "tan", "cot", "sec", "csc", "arcsin", "arccos", "arctan", "sinh", "cosh",
    "tanh", "coth", "log", "ln", "lg", "exp", "det", "dim", "ker", "gcd", "deg", "arg", "Pr", "mod"
)
private val eqBlackboard = mapOf(
    'R' to "ℝ", 'N' to "ℕ", 'Z' to "ℤ", 'Q' to "ℚ", 'C' to "ℂ", 'P' to "ℙ", 'H' to "ℍ"
)
// =====================================================================
//  Syntax tree
// =====================================================================

private sealed class EqNode
private class ERow(val items: List<EqNode>) : EqNode()
private class EAtom(val s: String, val kind: Int) : EqNode() // 0 var, 1 upright, 2 operator, 3 relation, 4 symbol, 5 function, 6 punctuation
private class EText(val s: String, val bold: Boolean) : EqNode()
private class ESpace(val em: Float) : EqNode()
private class EFrac(val n: EqNode, val d: EqNode, val bar: Boolean) : EqNode()
private class ESqrt(val body: EqNode, val idx: EqNode?) : EqNode()
private class EScript(val base: EqNode, val sup: EqNode?, val sub: EqNode?) : EqNode()
private class EBigOp(val sym: String, val sub: EqNode?, val sup: EqNode?) : EqNode()
private class EDelim(val l: String, val r: String, val body: EqNode) : EqNode()
private class EMatrix(val rows: List<List<EqNode>>, val l: String, val r: String, val left: Boolean) : EqNode()
private class EAccent(val body: EqNode, val kind: String) : EqNode()

// =====================================================================
//  Parser (a practical LaTeX subset)
// =====================================================================

private class EqParser(private val s: String) {
    private var i = 0

    fun parse(): EqNode {
        val parts = ArrayList<EqNode>()
        while (i < s.length) {
            parts.add(parseRow())
            if (i < s.length) {
                if (s.startsWith("\\\\", i)) i += 2
                else if (isCmd("right")) i += 6
                else if (isCmd("end")) i += 4
                else i++
            }
        }
        return ERow(parts)
    }

    private fun skipWs() {
        while (i < s.length && s[i].isWhitespace()) i++
    }

    private fun isCmd(name: String): Boolean {
        val k = i + 1 + name.length
        return s.startsWith("\\" + name, i) && (k >= s.length || !s[k].isLetter())
    }

    private fun parseRow(): EqNode {
        val items = ArrayList<EqNode>()
        while (true) {
            skipWs()
            if (i >= s.length) break
            val c = s[i]
            if (c == '}' || c == '&') break
            if (s.startsWith("\\\\", i) || isCmd("right") || isCmd("end")) break
            var atom: EqNode = parseAtom()
            var sup: EqNode? = null
            var sub: EqNode? = null
            var primes = 0
            while (true) {
                skipWs()
                if (i >= s.length) break
                if (s[i] == '^' && sup == null) {
                    i++
                    sup = parseArg()
                } else if (s[i] == '_' && sub == null) {
                    i++
                    sub = parseArg()
                } else if (s[i] == '\'') {
                    i++
                    primes++
                } else break
            }
            if (primes > 0) {
                val pr = EAtom("′".repeat(primes), 4)
                sup = if (sup == null) pr else ERow(listOf(pr, sup))
            }
            if (sup != null || sub != null) {
                atom = if (atom is EBigOp) EBigOp(atom.sym, sub ?: atom.sub, sup ?: atom.sup)
                else EScript(atom, sup, sub)
            }
            items.add(atom)
        }
        return ERow(items)
    }

    private fun parseArg(): EqNode {
        skipWs()
        if (i >= s.length) return ERow(emptyList())
        val c = s[i]
        if (c == '{') {
            i++
            val r = parseRow()
            if (i < s.length && s[i] == '}') i++
            return r
        }
        if (c == '}' || c == '^' || c == '_') return ERow(emptyList())
        if (c == '\\') return parseCommand()
        i++
        return when {
            c.isDigit() -> EAtom(c.toString(), 1)
            c.isLetter() -> EAtom(c.toString(), 0)
            c == '-' -> EAtom("−", 2)
            c == '+' -> EAtom("+", 2)
            else -> EAtom(c.toString(), 4)
        }
    }

    private fun parseAtom(): EqNode {
        val c = s[i]
        if (c == '{') {
            i++
            val r = parseRow()
            if (i < s.length && s[i] == '}') i++
            return r
        }
        if (c == '\\') return parseCommand()
        if (c == '^' || c == '_') return EAtom("", 1)
        if (c.isDigit() || (c == '.' && i + 1 < s.length && s[i + 1].isDigit())) {
            val st = i
            while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            return EAtom(s.substring(st, i), 1)
        }
        i++
        return when {
            c.isLetter() -> EAtom(c.toString(), 0)
            c == '+' -> EAtom("+", 2)
            c == '-' -> EAtom("−", 2)
            c == '*' -> EAtom("·", 2)
            c == '=' || c == '<' || c == '>' -> EAtom(c.toString(), 3)
            c == ',' || c == ';' -> EAtom(c.toString(), 6)
            else -> EAtom(c.toString(), 4)
        }
    }

    private fun readBraceRaw(): String {
        skipWs()
        if (i >= s.length || s[i] != '{') return ""
        var depth = 0
        val st = i + 1
        while (i < s.length) {
            if (s[i] == '{') depth++
            else if (s[i] == '}') {
                depth--
                if (depth == 0) {
                    val r = s.substring(st, i)
                    i++
                    return r
                }
            }
            i++
        }
        return s.substring(st)
    }

    private fun readDelim(): String {
        skipWs()
        if (i >= s.length) return "."
        val c = s[i]
        if (c == '\\') {
            i++
            if (i >= s.length) return "."
            if (s[i].isLetter()) {
                val st = i
                while (i < s.length && s[i].isLetter()) i++
                return when (s.substring(st, i)) {
                    "lbrace" -> "{"
                    "rbrace" -> "}"
                    "langle" -> "⟨"
                    "rangle" -> "⟩"
                    "lvert", "rvert" -> "|"
                    "lVert", "rVert" -> "‖"
                    "lfloor" -> "⌊"
                    "rfloor" -> "⌋"
                    "lceil" -> "⌈"
                    "rceil" -> "⌉"
                    else -> "."
                }
            }
            val d = s[i]
            i++
            return if (d == '|') "‖" else d.toString()
        }
        i++
        return c.toString()
    }

    private fun parseCommand(): EqNode {
        i++
        if (i >= s.length) return EAtom("\\", 4)
        val st = i
        while (i < s.length && s[i].isLetter()) i++
        if (i == st) {
            val ch = s[i]
            i++
            return when (ch) {
                ',' -> ESpace(0.17f)
                ':' -> ESpace(0.22f)
                ';' -> ESpace(0.28f)
                '!' -> ESpace(0f)
                ' ' -> ESpace(0.3f)
                '|' -> EAtom("‖", 4)
                else -> EAtom(ch.toString(), 4)
            }
        }
        return namedCommand(s.substring(st, i))
    }

    private fun parseEnv(): EqNode {
        val env = readBraceRaw()
        val rows = ArrayList<List<EqNode>>()
        var cur = ArrayList<EqNode>()
        while (true) {
            cur.add(parseRow())
            if (s.startsWith("\\\\", i)) {
                i += 2
                rows.add(cur)
                cur = ArrayList()
            } else if (i < s.length && s[i] == '&') {
                i++
            } else break
        }
        rows.add(cur)
        if (isCmd("end")) {
            i += 4
            readBraceRaw()
        }
        val last = rows[rows.size - 1]
        if (rows.size > 1 && last.size == 1) {
            val only = last[0]
            if (only is ERow && only.items.isEmpty()) rows.removeAt(rows.size - 1)
        }
        val l: String
        val r: String
        when (env) {
            "pmatrix" -> { l = "("; r = ")" }
            "bmatrix" -> { l = "["; r = "]" }
            "Bmatrix" -> { l = "{"; r = "}" }
            "vmatrix" -> { l = "|"; r = "|" }
            "Vmatrix" -> { l = "‖"; r = "‖" }
            "cases" -> { l = "{"; r = "." }
            else -> { l = "."; r = "." }
        }
        return EMatrix(rows, l, r, env == "cases")
    }
private fun namedCommand(name: String): EqNode {
        eqGreekLower[name]?.let { return EAtom(it, 0) }
        eqGreekUpper[name]?.let { return EAtom(it, 1) }
        eqOps[name]?.let { return EAtom(it, 2) }
        eqRels[name]?.let { return EAtom(it, 3) }
        eqSyms[name]?.let { return EAtom(it, 4) }
        eqBigSyms[name]?.let { return EBigOp(it, null, null) }
        if (name in eqLimFuncs) return EBigOp(name, null, null)
        if (name in eqFuncs) return EAtom(name, 5)
        return when (name) {
            "frac", "dfrac", "tfrac" -> {
                val a = parseArg()
                val b = parseArg()
                EFrac(a, b, true)
            }
            "binom" -> {
                val a = parseArg()
                val b = parseArg()
                EDelim("(", ")", EFrac(a, b, false))
            }
            "sqrt" -> {
                skipWs()
                var idx: EqNode? = null
                if (i < s.length && s[i] == '[') {
                    val end = s.indexOf(']', i)
                    if (end > 0) {
                        idx = EqParser(s.substring(i + 1, end)).parse()
                        i = end + 1
                    }
                }
                ESqrt(parseArg(), idx)
            }
            "left" -> {
                val l = readDelim()
                val body = parseRow()
                var r = "."
                if (isCmd("right")) {
                    i += 6
                    r = readDelim()
                }
                EDelim(l, r, body)
            }
            "begin" -> parseEnv()
            "text", "mathrm", "textrm", "mbox", "operatorname" -> EText(readBraceRaw(), false)
            "textbf", "mathbf", "boldsymbol", "bm" -> EText(readBraceRaw(), true)
            "mathbb" -> {
                val raw = readBraceRaw()
                val sb = StringBuilder()
                for (ch in raw) sb.append(eqBlackboard[ch] ?: ch.toString())
                EAtom(sb.toString(), 1)
            }
            "mathcal", "mathit", "mathsf", "mathtt", "mathscr" -> EqParser(readBraceRaw()).parse()
            "hat", "widehat", "bar", "overline", "vec", "overrightarrow", "dot", "ddot",
            "tilde", "widetilde", "underline" -> EAccent(parseArg(), name)
            "quad" -> ESpace(1f)
            "qquad" -> ESpace(2f)
            "displaystyle", "textstyle", "limits", "nolimits", "big", "Big", "bigl", "bigr" -> ESpace(0f)
            "lbrace" -> EAtom("{", 4)
            "rbrace" -> EAtom("}", 4)
            "langle" -> EAtom("⟨", 4)
            "rangle" -> EAtom("⟩", 4)
            "vert" -> EAtom("|", 4)
            "Vert" -> EAtom("‖", 4)
            else -> EText(name, false)
        }
    }
}
// =====================================================================
//  Layout engine
// =====================================================================

private class EqBox(
    val w: Float,
    val asc: Float,
    val desc: Float,
    val draw: (AndroidCanvas, Float, Float) -> Unit
)

private class EqMaker(private val ink: Int) {
    private val upright: Typeface = Typeface.SERIF
    private val italic: Typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
    private val bold: Typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)

    private fun paint(size: Float, tf: Typeface): Paint {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.typeface = tf
        p.textSize = size
        p.color = ink
        return p
    }

    private fun stroke(size: Float): Float = maxOf(1f, size * 0.055f)

    private fun strokePaint(size: Float): Paint {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.style = Paint.Style.STROKE
        p.color = ink
        p.strokeWidth = stroke(size)
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        return p
    }

    private fun text(s: String, size: Float, tf: Typeface, extra: Float = 0f): EqBox {
        val p = paint(size, tf)
        val w = p.measureText(s) + extra
        return EqBox(w, size * 0.78f, size * 0.22f) { c, x, y -> c.drawText(s, x, y, p) }
    }

    fun layout(n: EqNode, size: Float): EqBox = when (n) {
        is ERow -> row(n.items, size)
        is EAtom -> atom(n, size)
        is EText -> text(n.s, size, if (n.bold) bold else upright)
        is ESpace -> EqBox(n.em * size, 0f, 0f) { _, _, _ -> }
        is EFrac -> frac(n, size)
        is ESqrt -> sqrt(n, size)
        is EScript -> script(n, size)
        is EBigOp -> bigop(n, size)
        is EDelim -> wrap(layout(n.body, size), n.l, n.r, size)
        is EMatrix -> matrix(n, size)
        is EAccent -> accent(n, size)
    }

    private fun atom(a: EAtom, size: Float): EqBox {
        if (a.s.isEmpty()) return EqBox(0f, 0f, 0f) { _, _, _ -> }
        return if (a.kind == 0) text(a.s, size, italic, size * 0.06f) else text(a.s, size, upright)
    }

    private fun row(items: List<EqNode>, size: Float): EqBox {
        val boxes = ArrayList<EqBox>()
        val xs = ArrayList<Float>()
        var x = 0f
        var prev = -1
        var prevOpen = false
        for (node in items) {
            val b = layout(node, size)
            var kind = -2
            var pre = 0f
            var post = 0f
            var open = false
            if (node is EAtom) {
                kind = node.kind
                if (kind == 2) {
                    val unary = prev == -1 || prev == 2 || prev == 3 || prev == 6 || prevOpen
                    if (!unary) {
                        pre = size * 0.22f
                        post = size * 0.22f
                    }
                } else if (kind == 3) {
                    pre = size * 0.28f
                    post = size * 0.28f
                } else if (kind == 5) {
                    post = size * 0.17f
                } else if (kind == 6) {
                    post = size * 0.2f
                }
                open = node.s == "(" || node.s == "[" || node.s == "{"
            } else if (node is EBigOp) {
                post = size * 0.12f
            }
            x += pre
            xs.add(x)
            boxes.add(b)
            x += b.w + post
            prev = kind
            prevOpen = open
        }
        var asc = 0f
        var desc = 0f
        for (b in boxes) {
            if (b.asc > asc) asc = b.asc
            if (b.desc > desc) desc = b.desc
        }
        val total = x
        return EqBox(total, asc, desc) { c, ox, oy ->
            for (k in boxes.indices) boxes[k].draw(c, ox + xs[k], oy)
        }
    }

    private fun sqrt(sq: ESqrt, size: Float): EqBox {
        val b = layout(sq.body, size)
        val idx = sq.idx?.let { layout(it, size * 0.55f) }
        val gap = size * 0.12f
        val th = stroke(size)
        val rw = size * 0.62f
        val padR = size * 0.06f
        val total = b.asc + b.desc + gap + th
        val iw = idx?.w ?: 0f
        val lead = maxOf(0f, iw - rw * 0.45f)
        val w = lead + rw + padR + b.w + padR
        val upIdx = if (idx != null) total * 0.6f - b.desc + idx.asc else 0f
        val asc = maxOf(b.asc + gap + th, upIdx)
        val sp = strokePaint(size)
        return EqBox(w, asc, b.desc) { c, x, y ->
            val top = y - b.asc - gap
            val bottom = y + b.desc
            val h = bottom - top
            val x0 = x + lead
            val p = Path()
            p.moveTo(x0, bottom - h * 0.42f)
            p.lineTo(x0 + rw * 0.18f, bottom - h * 0.48f)
            p.lineTo(x0 + rw * 0.5f, bottom)
            p.lineTo(x0 + rw, top)
            p.lineTo(x0 + rw + padR + b.w + padR, top)
            c.drawPath(p, sp)
            b.draw(c, x0 + rw + padR, y)
            if (idx != null) idx.draw(c, x0 + rw * 0.45f - idx.w, bottom - h * 0.55f)
        }
    }

    private fun script(sc: EScript, size: Float): EqBox {
        val b = layout(sc.base, size)
        val ss = size * 0.7f
        val sup = sc.sup?.let { layout(it, ss) }
        val sub = sc.sub?.let { layout(it, ss) }
        val simple = sc.base is EAtom || sc.base is EText
        var up = if (simple) size * 0.40f else maxOf(size * 0.40f, b.asc - size * 0.3f)
        val down = if (simple) size * 0.2f else maxOf(size * 0.2f, b.desc + size * 0.05f)
        if (sup != null && sub != null) {
            val g = (up - sup.desc) - (sub.asc - down)
            if (g < size * 0.12f) up += size * 0.12f - g
        }
        val upF = up
        val sw = maxOf(sup?.w ?: 0f, sub?.w ?: 0f)
        val w = b.w + sw + size * 0.04f
        val asc = maxOf(b.asc, if (sup != null) upF + sup.asc else 0f)
        val desc = maxOf(b.desc, if (sub != null) down + sub.desc else 0f)
        return EqBox(w, asc, desc) { c, x, y ->
            b.draw(c, x, y)
            val sx = x + b.w + size * 0.02f
            if (sup != null) sup.draw(c, sx, y - upF)
            if (sub != null) sub.draw(c, sx, y + down)
        }
    }

    private fun bigGlyph(s: String, size: Float, scale: Float): EqBox {
        val sz = size * scale
        val p = paint(sz, upright)
        val r = Rect()
        p.getTextBounds(s, 0, s.length, r)
        val axis = size * 0.28f
        val cy = (r.top + r.bottom) / 2f
        val half = r.height() / 2f
        val w = p.measureText(s) + size * 0.05f
        return EqBox(w, axis + half, maxOf(0f, half - axis)) { c, x, y ->
            c.drawText(s, x, y - axis - cy, p)
        }
    }

    private fun bigop(o: EBigOp, size: Float): EqBox {
        val ss = size * 0.7f
        val sub = o.sub?.let { layout(it, ss) }
        val sup = o.sup?.let { layout(it, ss) }
        val isInt = o.sym == "∫" || o.sym == "∬" || o.sym == "∮"
        val isText = o.sym.length > 1 && o.sym[0].isLetter()
        val sym: EqBox = if (isText) text(o.sym, size, upright)
        else bigGlyph(o.sym, size, if (isInt) 1.7f else 1.45f)
        if (isInt) {
            val w = sym.w + maxOf(sup?.w ?: 0f, sub?.w ?: 0f) + size * 0.05f
            val supUp = if (sup != null) sym.asc - sup.asc + size * 0.1f else 0f
            val subDown = if (sub != null) sym.desc + size * 0.1f - sub.desc else 0f
            val asc = maxOf(sym.asc, if (sup != null) supUp + sup.asc else 0f)
            val desc = maxOf(sym.desc, if (sub != null) subDown + sub.desc else 0f)
            return EqBox(w, asc, desc) { c, x, y ->
                sym.draw(c, x, y)
                if (sup != null) sup.draw(c, x + sym.w, y - supUp)
                if (sub != null) sub.draw(c, x + sym.w - size * 0.25f, y + subDown)
            }
        }
        val w = maxOf(sym.w, maxOf(sup?.w ?: 0f, sub?.w ?: 0f))
        val gap = size * 0.1f
        val asc = sym.asc + (if (sup != null) gap + sup.asc + sup.desc else 0f)
        val desc = sym.desc + (if (sub != null) gap + sub.asc + sub.desc else 0f)
        return EqBox(w, asc, desc) { c, x, y ->
            sym.draw(c, x + (w - sym.w) / 2, y)
            if (sup != null) sup.draw(c, x + (w - sup.w) / 2, y - sym.asc - gap - sup.desc)
            if (sub != null) sub.draw(c, x + (w - sub.w) / 2, y + sym.desc + gap + sub.asc)
        }
    }

    private fun delimW(d: String, size: Float): Float = when (d) {
        "." -> 0f
        "|" -> size * 0.2f
        "‖" -> size * 0.32f
        "{", "}" -> size * 0.4f
        else -> size * 0.34f
    }

    private fun drawDelim(c: AndroidCanvas, d: String, x: Float, top: Float, bottom: Float, w: Float, sp: Paint) {
        if (d == ".") return
        val h = bottom - top
        val mid = (top + bottom) / 2
        val p = Path()
        when (d) {
            "(" -> {
                p.moveTo(x + w * 0.85f, top)
                p.cubicTo(x + w * 0.05f, top + h * 0.2f, x + w * 0.05f, bottom - h * 0.2f, x + w * 0.85f, bottom)
            }
            ")" -> {
                p.moveTo(x + w * 0.15f, top)
                p.cubicTo(x + w * 0.95f, top + h * 0.2f, x + w * 0.95f, bottom - h * 0.2f, x + w * 0.15f, bottom)
            }
            "[" -> {
                p.moveTo(x + w * 0.85f, top)
                p.lineTo(x + w * 0.2f, top)
                p.lineTo(x + w * 0.2f, bottom)
                p.lineTo(x + w * 0.85f, bottom)
            }
            "]" -> {
                p.moveTo(x + w * 0.15f, top)
                p.lineTo(x + w * 0.8f, top)
                p.lineTo(x + w * 0.8f, bottom)
                p.lineTo(x + w * 0.15f, bottom)
            }
            "{" -> {
                val m = x + w * 0.5f
                p.moveTo(x + w, top)
                p.quadTo(m, top, m, top + h * 0.15f)
                p.lineTo(m, mid - h * 0.08f)
                p.quadTo(m, mid, x, mid)
                p.quadTo(m, mid, m, mid + h * 0.08f)
                p.lineTo(m, bottom - h * 0.15f)
                p.quadTo(m, bottom, x + w, bottom)
            }
            "}" -> {
                val m = x + w * 0.5f
                p.moveTo(x, top)
                p.quadTo(m, top, m, top + h * 0.15f)
                p.lineTo(m, mid - h * 0.08f)
                p.quadTo(m, mid, x + w, mid)
                p.quadTo(m, mid, m, mid + h * 0.08f)
                p.lineTo(m, bottom - h * 0.15f)
                p.quadTo(m, bottom, x, bottom)
            }
            "|" -> {
                p.moveTo(x + w / 2, top)
                p.lineTo(x + w / 2, bottom)
            }
            "‖" -> {
                p.moveTo(x + w * 0.25f, top)
                p.lineTo(x + w * 0.25f, bottom)
                p.moveTo(x + w * 0.75f, top)
                p.lineTo(x + w * 0.75f, bottom)
            }
            "⟨" -> {
                p.moveTo(x + w * 0.85f, top)
                p.lineTo(x + w * 0.15f, mid)
                p.lineTo(x + w * 0.85f, bottom)
            }
            "⟩" -> {
                p.moveTo(x + w * 0.15f, top)
                p.lineTo(x + w * 0.85f, mid)
                p.lineTo(x + w * 0.15f, bottom)
            }
            "⌊" -> {
                p.moveTo(x + w * 0.2f, top)
                p.lineTo(x + w * 0.2f, bottom)
                p.lineTo(x + w * 0.85f, bottom)
            }
            "⌋" -> {
                p.moveTo(x + w * 0.15f, bottom)
                p.lineTo(x + w * 0.8f, bottom)
                p.lineTo(x + w * 0.8f, top)
            }
            "⌈" -> {
                p.moveTo(x + w * 0.2f, bottom)
                p.lineTo(x + w * 0.2f, top)
                p.lineTo(x + w * 0.85f, top)
            }
            "⌉" -> {
                p.moveTo(x + w * 0.15f, top)
                p.lineTo(x + w * 0.8f, top)
                p.lineTo(x + w * 0.8f, bottom)
            }
            else -> return
        }
        c.drawPath(p, sp)
    }
private fun wrap(b: EqBox, l: String, r: String, size: Float): EqBox {
        val pad = size * 0.1f
        val gap = size * 0.06f
        val lw = delimW(l, size)
        val rw = delimW(r, size)
        val sp = strokePaint(size)
        val w = lw + gap + b.w + gap + rw
        val asc = b.asc + pad
        val desc = b.desc + pad
        return EqBox(w, asc, desc) { c, x, y ->
            val top = y - asc
            val bottom = y + desc
            drawDelim(c, l, x, top, bottom, lw, sp)
            b.draw(c, x + lw + gap, y)
            drawDelim(c, r, x + lw + gap + b.w + gap, top, bottom, rw, sp)
        }
    }

    private fun matrix(m: EMatrix, size: Float): EqBox {
        val cells = m.rows.map { r -> r.map { layout(it, size) } }
        var nc = 0
        for (r in cells) if (r.size > nc) nc = r.size
        val colW = FloatArray(nc)
        for (r in cells) for (j in r.indices) colW[j] = maxOf(colW[j], r[j].w)
        val rowA = cells.map { r -> r.maxOfOrNull { it.asc } ?: (size * 0.78f) }
        val rowD = cells.map { r -> r.maxOfOrNull { it.desc } ?: (size * 0.22f) }
        val rg = size * 0.35f
        val cg = size * 0.9f
        var h = 0f
        for (k in cells.indices) h += rowA[k] + rowD[k] + (if (k > 0) rg else 0f)
        var tw = 0f
        for (j in 0 until nc) tw += colW[j] + (if (j > 0) cg else 0f)
        val axis = size * 0.28f
        val asc = h / 2 + axis
        val desc = maxOf(0f, h / 2 - axis)
        val total = h
        val inner = EqBox(tw, asc, desc) { c, x, y ->
            var by = y - axis - total / 2
            for (k in cells.indices) {
                by += rowA[k]
                var bx = x
                for (j in cells[k].indices) {
                    val cb = cells[k][j]
                    val off = if (m.left) 0f else (colW[j] - cb.w) / 2
                    cb.draw(c, bx + off, by)
                    bx += colW[j] + cg
                }
                by += rowD[k] + rg
            }
        }
        return wrap(inner, m.l, m.r, size)
    }

    private fun accent(a: EAccent, size: Float): EqBox {
        val b = layout(a.body, size)
        val sp = strokePaint(size)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        fill.color = ink
        val under = a.kind == "underline"
        val asc = if (under) b.asc else b.asc + size * 0.34f
        val desc = if (under) b.desc + size * 0.14f else b.desc
        return EqBox(b.w, asc, desc) { c, x, y ->
            b.draw(c, x, y)
            val cx = x + b.w / 2
            val ly = y - b.asc - size * 0.1f
            val wide = a.kind.startsWith("wide")
            val hw = if (wide) maxOf(b.w / 2, size * 0.2f) else minOf(maxOf(b.w / 2, size * 0.15f), size * 0.28f)
            val hh = hw * 0.8f
            when (a.kind) {
                "bar", "overline" -> c.drawLine(x, ly - size * 0.04f, x + b.w, ly - size * 0.04f, sp)
                "underline" -> {
                    val uy = y + b.desc + size * 0.08f
                    c.drawLine(x, uy, x + b.w, uy, sp)
                }
                "hat", "widehat" -> {
                    c.drawLine(cx - hw, ly, cx, ly - hh, sp)
                    c.drawLine(cx, ly - hh, cx + hw, ly, sp)
                }
                "tilde", "widetilde" -> {
                    val p = Path()
                    p.moveTo(cx - hw, ly)
                    p.quadTo(cx - hw / 2, ly - hh * 1.3f, cx, ly - hh * 0.5f)
                    p.quadTo(cx + hw / 2, ly + hh * 0.3f, cx + hw, ly - hh)
                    c.drawPath(p, sp)
                }
                "vec", "overrightarrow" -> {
                    val ay = ly - size * 0.04f
                    c.drawLine(x, ay, x + b.w, ay, sp)
                    c.drawLine(x + b.w, ay, x + b.w - size * 0.12f, ay - size * 0.08f, sp)
                    c.drawLine(x + b.w, ay, x + b.w - size * 0.12f, ay + size * 0.08f, sp)
                }
                "dot" -> c.drawCircle(cx, ly - size * 0.04f, size * 0.05f, fill)
                "ddot" -> {
                    c.drawCircle(cx - size * 0.1f, ly - size * 0.04f, size * 0.05f, fill)
                    c.drawCircle(cx + size * 0.1f, ly - size * 0.04f, size * 0.05f, fill)
                }
            }
        }
    }
}
// =====================================================================
//  Rendering and export helpers
// =====================================================================

private fun eqLayout(latex: String, size: Float, ink: Int): EqBox? = try {
    EqMaker(ink).layout(EqParser(latex).parse(), size)
} catch (e: Throwable) {
    null
}

private fun eqBitmap(latex: String, size: Float, ink: Int, pad: Float, white: Boolean): Bitmap? {
    if (latex.isBlank()) return null
    var sz = size
    var box = eqLayout(latex, sz, ink) ?: return null
    val maxW = 6000f
    if (box.w + 2 * pad > maxW) {
        sz = sz * (maxW - 2 * pad) / box.w
        box = eqLayout(latex, sz, ink) ?: return null
    }
    val w = (box.w + 2 * pad).toInt().coerceIn(1, 8000)
    val h = (box.asc + box.desc + 2 * pad).toInt().coerceIn(1, 8000)
    return try {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = AndroidCanvas(bmp)
        if (white) c.drawColor(android.graphics.Color.WHITE)
        box.draw(c, pad, pad + box.asc)
        bmp
    } catch (e: Throwable) {
        null
    }
}

private fun eqPdfSingle(latex: String, size: Float, ink: Int, white: Boolean, out: OutputStream): Boolean {
    if (latex.isBlank()) return false
    val box = eqLayout(latex, size, ink) ?: return false
    val pad = size * 0.4f
    val w = (box.w + 2 * pad).toInt().coerceAtLeast(1)
    val h = (box.asc + box.desc + 2 * pad).toInt().coerceAtLeast(1)
    val doc = PdfDocument()
    val page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, 1).create())
    if (white) page.canvas.drawColor(android.graphics.Color.WHITE)
    box.draw(page.canvas, pad, pad + box.asc)
    doc.finishPage(page)
    doc.writeTo(out)
    doc.close()
    return true
}

private fun eqPdfDoc(eqs: List<String>, title: String, ink: Int, out: OutputStream): Boolean {
    if (eqs.isEmpty()) return false
    val pw = 595
    val ph = 842
    val m = 56f
    val usable = pw - 2 * m
    val doc = PdfDocument()
    var pageNo = 1
    var page = doc.startPage(PdfDocument.PageInfo.Builder(pw, ph, pageNo).create())
    var c = page.canvas
    var y = m
    val tp = Paint(Paint.ANTI_ALIAS_FLAG)
    tp.color = ink
    tp.textSize = 20f
    tp.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    val np = Paint(Paint.ANTI_ALIAS_FLAG)
    np.color = ink
    np.textSize = 12f
    np.typeface = Typeface.SERIF
    if (title.isNotBlank()) {
        y += 20f
        c.drawText(title, m, y, tp)
        y += 30f
    }
    for ((n, e) in eqs.withIndex()) {
        var box = eqLayout(e, 22f, ink) ?: continue
        if (box.w > usable - 40f) {
            box = eqLayout(e, 22f * (usable - 40f) / box.w, ink) ?: continue
        }
        val h = box.asc + box.desc
        if (y + h > ph - m) {
            doc.finishPage(page)
            pageNo++
            page = doc.startPage(PdfDocument.PageInfo.Builder(pw, ph, pageNo).create())
            c = page.canvas
            y = m
        }
        box.draw(c, m + (usable - box.w) / 2, y + box.asc)
        val label = "(${n + 1})"
        c.drawText(label, pw - m - np.measureText(label), y + box.asc, np)
        y += h + 26f
    }
    doc.finishPage(page)
    doc.writeTo(out)
    doc.close()
    return true
}

private fun eqTex(eqs: List<String>, title: String): String = buildString {
    append("\\documentclass{article}\n\\usepackage{amsmath,amssymb}\n")
    if (title.isNotBlank()) append("\\title{").append(title).append("}\n\\date{}\n")
    append("\\begin{document}\n")
    if (title.isNotBlank()) append("\\maketitle\n")
    for (e in eqs) {
        append("\\begin{equation}\n").append(e.trim()).append("\n\\end{equation}\n\n")
    }
    append("\\end{document}\n")
}
// =====================================================================
//  Palette, examples
// =====================================================================

private val eqInks = listOf(
    Color(0xFF111111), Color(0xFF0D2B8F), Color(0xFF1565C0),
    Color(0xFFC62828), Color(0xFF2E7D32)
)

private val eqExamples: List<Pair<String, String>> = listOf(
    "Quadratic formula" to """x = \frac{-b \pm \sqrt{b^{2} - 4ac}}{2a}""",
    "Euler's identity" to """e^{i\pi} + 1 = 0""",
    "Gaussian integral" to """\int_{-\infty}^{\infty} e^{-x^2}\,dx = \sqrt{\pi}""",
    "Basel problem" to """\sum_{n=1}^{\infty} \frac{1}{n^2} = \frac{\pi^2}{6}""",
    "Derivative" to """f'(x) = \lim_{h \to 0} \frac{f(x+h) - f(x)}{h}""",
    "Kinematics" to """s = ut + \frac{1}{2}at^2""",
    "Binomial" to """\binom{n}{k} = \frac{n!}{k!\,(n-k)!}""",
    "Matrix" to """A = \begin{pmatrix} a & b \\ c & d \end{pmatrix}""",
    "Gauss's law" to """\nabla \cdot \vec{E} = \frac{\rho}{\varepsilon_0}""",
    "Schrödinger" to """i\hbar \frac{\partial}{\partial t}\Psi = \hat{H}\Psi""",
    "Normal curve" to """f(x) = \frac{1}{\sigma\sqrt{2\pi}} e^{-\frac{(x-\mu)^2}{2\sigma^2}}""",
    "Piecewise" to """f(x) = \begin{cases} x^2 & \text{if } x \geq 0 \\ -x & \text{otherwise} \end{cases}"""
)

private val eqGreekPal = (eqGreekLower + eqGreekUpper).map { (k, v) -> v to "\\$k " }
private val eqOpPal = (eqOps + eqRels).map { (k, v) -> v to "\\$k " }.distinctBy { it.first }

private val eqCats: List<Pair<String, List<Pair<String, String>>>> = listOf(
    "Basic" to listOf(
        "a/b" to """\frac{¦}{}""", "√" to """\sqrt{¦}""", "ⁿ√" to """\sqrt[n]{¦}""",
        "xⁿ" to "^{¦}", "xₙ" to "_{¦}", "( )" to """\left(¦\right)""",
        "[ ]" to """\left[¦\right]""", "{ }" to """\left\{¦\right\}""",
        "| |" to """\left|¦\right|""", "⟨ ⟩" to """\left\langle ¦\right\rangle""",
        "n!" to "!", "°" to """^{\circ}""", "±" to """\pm """, "×" to """\times """,
        "÷" to """\div """, "·" to """\cdot """, "=" to "=", "≠" to """\neq """,
        "≈" to """\approx """, "≤" to """\leq """, "≥" to """\geq """, "∞" to """\infty """
    ),
    "Calculus" to listOf(
        "∑" to """\sum_{i=1}^{n}¦""", "∏" to """\prod_{i=1}^{n}¦""",
        "∫" to """\int_{a}^{b}¦\,dx""", "∮" to """\oint ¦""", "lim" to """\lim_{x \to ¦}""",
        "d/dx" to """\frac{d}{dx}¦""", "∂/∂x" to """\frac{\partial ¦}{\partial x}""",
        "∂" to """\partial """, "∇" to """\nabla """, "dx" to """\,\mathrm{d}x""",
        "sin" to """\sin """, "cos" to """\cos """, "tan" to """\tan """, "log" to """\log """,
        "ln" to """\ln """, "eˣ" to "e^{¦}", "|x|" to """\left|¦\right|""", "∞" to """\infty """
    ),
    "Greek" to eqGreekPal,
    "Operators" to eqOpPal,
    "Sets" to listOf(
        "∈" to """\in """, "∉" to """\notin """, "⊂" to """\subset """, "⊆" to """\subseteq """,
        "∪" to """\cup """, "∩" to """\cap """, "∅" to """\emptyset """,
        "ℝ" to """\mathbb{R}""", "ℕ" to """\mathbb{N}""", "ℤ" to """\mathbb{Z}""",
        "ℚ" to """\mathbb{Q}""", "ℂ" to """\mathbb{C}""", "∀" to """\forall """,
        "∃" to """\exists """, "⇒" to """\Rightarrow """, "⇔" to """\Leftrightarrow """,
        "→" to """\to """, "∴" to """\therefore """, "¬" to """\neg """
    ),
    "Matrices" to listOf(
        "2×2 ( )" to """\begin{pmatrix} ¦ & \\ & \end{pmatrix}""",
        "3×3 ( )" to """\begin{pmatrix} ¦ & & \\ & & \\ & & \end{pmatrix}""",
        "2×2 [ ]" to """\begin{bmatrix} ¦ & \\ & \end{bmatrix}""",
        "det" to """\begin{vmatrix} ¦ & \\ & \end{vmatrix}""",
        "cases" to """\begin{cases} ¦ & \text{if } \\ & \text{otherwise} \end{cases}""",
        "&" to " & ", "\\\\" to """ \\ """, "⋯" to """\cdots """, "⋮" to """\vdots """, "⋱" to """\ddots """
    ),
    "Accents" to listOf(
        "x̂" to """\hat{¦}""", "x̄" to """\bar{¦}""", "v⃗" to """\vec{¦}""", "ẋ" to """\dot{¦}""",
        "ẍ" to """\ddot{¦}""", "x̃" to """\tilde{¦}""", "x̲" to """\underline{¦}""",
        "abc" to """\text{¦}""", "𝐱" to """\mathbf{¦}""", "gap" to """\quad """, "thin" to """\, """
    )
)

private fun eqInsert(v: TextFieldValue, snip: String): TextFieldValue {
    val m = snip.indexOf('¦')
    val clean = snip.replace("¦", "")
    val s = v.selection.min
    val e = v.selection.max
    val t = v.text.substring(0, s) + clean + v.text.substring(e)
    val pos = s + (if (m >= 0) m else clean.length)
    return TextFieldValue(t, TextRange(pos))
}
// =====================================================================
//  Screen
// =====================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EquationScreen(onBack: (() -> Unit)? = null) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("equations", Context.MODE_PRIVATE) }

    var tf by remember { mutableStateOf(TextFieldValue(eqExamples[0].second)) }
    var cat by remember { mutableStateOf(0) }
    var size by remember { mutableStateOf(64f) }
    var ink by remember { mutableStateOf(eqInks[0]) }
    var white by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf(prefs.getString("title", "") ?: "") }
    val docs = remember {
        mutableStateListOf<String>().also { l ->
            val raw = prefs.getString("docs", "") ?: ""
            if (raw.isNotEmpty()) l.addAll(raw.split('\u0001'))
        }
    }
    var msg by remember { mutableStateOf<String?>(null) }

    if (onBack != null) BackHandler { onBack() }

    fun persist() {
        prefs.edit().putString("docs", docs.joinToString("\u0001")).putString("title", title).apply()
    }

    val bmp = remember(tf.text, size, ink, white) {
        eqBitmap(tf.text, size, ink.toArgb(), 24f, white)
    }

    fun save(uri: Uri?, okMsg: String, block: (OutputStream) -> Unit) {
        if (uri == null) return
        try {
            context.contentResolver.openOutputStream(uri)?.use { block(it) }
            msg = null
            Toast.makeText(context, okMsg, Toast.LENGTH_SHORT).show()
        } catch (e: Throwable) {
            msg = "Save failed: ${e.message}"
        }
    }

    val pngSaver = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("image/png")
    ) { uri ->
        val b = bmp
        if (b != null) save(uri, "PNG saved") { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    val pdfSaver = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        save(uri, "PDF saved") {
            if (!eqPdfSingle(tf.text, size * 0.5f, ink.toArgb(), white, it)) {
                throw IllegalStateException("Nothing to export")
            }
        }
    }
    val docPdfSaver = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        save(uri, "Document saved") {
            if (!eqPdfDoc(docs.toList(), title, ink.toArgb(), it)) {
                throw IllegalStateException("No equations in the document")
            }
        }
    }
    val texSaver = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        save(uri, ".tex saved") { it.write(eqTex(docs.toList(), title).toByteArray()) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Equation Editor") },
                navigationIcon = {
                    if (onBack != null) TextButton(onClick = { onBack() }) { Text("←") }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // ---- live preview
            Box(
                Modifier.fillMaxWidth().heightIn(min = 120.dp)
                    .clip(RoundedCornerShape(14.dp)).background(Color.White)
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                    .padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                val b = bmp
                if (b != null) {
                    Image(
                        bitmap = b.asImageBitmap(),
                        contentDescription = "Equation preview",
                        modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp),
                        contentScale = ContentScale.Fit
                    )
                } else {
                    Text(
                        if (tf.text.isBlank()) "Type LaTeX or tap symbols below" else "Cannot render this yet",
                        color = Color.Gray
                    )
                }
            }
            bmp?.let {
                Text("${it.width} × ${it.height} px", style = MaterialTheme.typography.labelMedium)
            }

            // ---- input
            OutlinedTextField(
                value = tf,
                onValueChange = { tf = it },
                label = { Text("LaTeX") },
                textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace),
                modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        if (cm.hasPrimaryClip() && (cm.primaryClip?.itemCount ?: 0) > 0) {
                            val t = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString() ?: ""
                            if (t.isNotEmpty()) tf = eqInsert(tf, t.replace("¦", ""))
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Paste") }
                OutlinedButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("LaTeX", tf.text))
                        Toast.makeText(context, "LaTeX copied", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Copy LaTeX") }
                OutlinedButton(
                    onClick = { tf = TextFieldValue("") },
                    modifier = Modifier.weight(1f)
                ) { Text("Clear") }
            }

            // ---- palette
            Text("Symbols", style = MaterialTheme.typography.titleSmall)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                eqCats.forEachIndexed { i, c ->
                    FilterChip(selected = cat == i, onClick = { cat = i }, label = { Text(c.first) })
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                eqCats[cat].second.chunked(5).forEach { line ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        line.forEach { (label, snip) ->
                            OutlinedButton(
                                onClick = { tf = eqInsert(tf, snip) },
                                modifier = Modifier.weight(1f).height(46.dp),
                                contentPadding = PaddingValues(0.dp)
                            ) { Text(label, fontSize = 15.sp, maxLines = 1) }
                        }
                        repeat(5 - line.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }

            // ---- examples
            Text("Examples", style = MaterialTheme.typography.titleSmall)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                eqExamples.forEach { (name, latex) ->
                    AssistChip(
                        onClick = { tf = TextFieldValue(latex, TextRange(latex.length)) },
                        label = { Text(name) }
                    )
                }
            }

            // ---- style and export
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Style and export", style = MaterialTheme.typography.titleSmall)
                    Text("Size: ${size.toInt()} px")
                    Slider(value = size, onValueChange = { size = it }, valueRange = 24f..160f)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Ink")
                        eqInks.forEach { c ->
                            val sel = c == ink
                            Box(
                                Modifier.size(34.dp).clip(CircleShape).background(c)
                                    .border(
                                        if (sel) 3.dp else 1.dp,
                                        if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                        CircleShape
                                    )
                                    .clickable { ink = c }
                            )
                        }
                    }
Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("White background (off = transparent)", modifier = Modifier.weight(1f))
                        Switch(checked = white, onCheckedChange = { white = it })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { pngSaver.launch("equation_${System.currentTimeMillis()}.png") },
                            enabled = bmp != null,
                            modifier = Modifier.weight(1f).height(52.dp)
                        ) { Text("Save PNG") }
                        Button(
                            onClick = { pdfSaver.launch("equation_${System.currentTimeMillis()}.pdf") },
                            enabled = bmp != null,
                            modifier = Modifier.weight(1f).height(52.dp)
                        ) { Text("Save PDF") }
                    }
                }
            }

            msg?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            // ---- document builder
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Document (${docs.size} equations)", style = MaterialTheme.typography.titleSmall)
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it; persist() },
                        label = { Text("Document title (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            val t = tf.text.trim()
                            if (t.isNotEmpty() && bmp != null) {
                                docs.add(t)
                                persist()
                            }
                        },
                        enabled = bmp != null,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Add this equation to document") }

                    docs.forEachIndexed { i, e ->
                        val thumb = remember(e, ink) { eqBitmap(e, 36f, ink.toArgb(), 4f, true) }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("${i + 1}.", modifier = Modifier.width(28.dp))
                            if (thumb != null) {
                                Image(
                                    bitmap = thumb.asImageBitmap(),
                                    contentDescription = "Equation ${i + 1}",
                                    modifier = Modifier.weight(1f).heightIn(max = 48.dp),
                                    contentScale = ContentScale.Fit,
                                    alignment = Alignment.CenterStart
                                )
                            } else {
                                Text(e, modifier = Modifier.weight(1f), maxLines = 1)
                            }
                            TextButton(onClick = { tf = TextFieldValue(e, TextRange(e.length)) }) { Text("Edit") }
                            TextButton(onClick = { docs.removeAt(i); persist() }) { Text("✕") }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { docPdfSaver.launch("equations.pdf") },
                            enabled = docs.isNotEmpty(),
                            modifier = Modifier.weight(1f).height(52.dp)
                        ) { Text("Export PDF") }
                        Button(
                            onClick = { texSaver.launch("equations.tex") },
                            enabled = docs.isNotEmpty(),
                            modifier = Modifier.weight(1f).height(52.dp)
                        ) { Text("Export .tex") }
                    }
                    if (docs.isNotEmpty()) {
                        TextButton(
                            onClick = { docs.clear(); persist() },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Clear document") }
                    }
                }
            }
        }
    }
}
