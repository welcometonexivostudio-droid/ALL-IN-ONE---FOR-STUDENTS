package com.nexivo.allinone

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

/** Keeps the calculation history on the phone (last 50 entries). */
object CalcStore {
    private const val KEY = "calc_history"
    private const val ITEM_SEP = '\u001F'
    private const val PART_SEP = '\u001E'

    fun load(prefs: SharedPreferences): List<HistoryItem> {
        val raw = prefs.getString(KEY, "") ?: ""
        if (raw.isEmpty()) return emptyList()
        return raw.split(ITEM_SEP).mapNotNull { entry ->
            val parts = entry.split(PART_SEP)
            if (parts.size == 2) HistoryItem(parts[0], parts[1]) else null
        }
    }

    fun save(prefs: SharedPreferences, items: List<HistoryItem>) {
        val raw = items.joinToString(ITEM_SEP.toString()) { it.expr + PART_SEP + it.result }
        prefs.edit().putString(KEY, raw).apply()
    }
}

private class Key(val label: String, val token: String = label)

@Composable
fun CalculatorScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("allinone", Context.MODE_PRIVATE) }
    val haptic = LocalHapticFeedback.current
    val clipboard = LocalClipboardManager.current

    var data by remember { mutableStateOf(CalcData(degrees = prefs.getBoolean("calc_deg", true))) }
    var indian by remember {
        mutableStateOf(prefs.getBoolean("calc_indian", Locale.getDefault().country == "IN"))
    }
    var scientific by remember { mutableStateOf(prefs.getBoolean("calc_sci", false)) }
    var inverse by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    val history = remember { mutableStateListOf<HistoryItem>().also { it.addAll(CalcStore.load(prefs)) } }

    val preview: String = remember(data.expr, data.degrees, data.justEvaluated) {
        if (data.justEvaluated || data.expr.isEmpty()) {
            ""
        } else {
            val value = CalcEngine.evaluate(data.expr, data.degrees).value
            val text = if (value == null) "" else CalcEngine.format(value)
            if (text == data.expr) "" else text
        }
    }

    val onKey: (String) -> Unit = { token ->
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        when (token) {
            "inv" -> {
                inverse = !inverse
            }
            else -> {
                val actual = if (inverse) {
                    when (token) {
                        "sin(" -> "asin("
                        "cos(" -> "acos("
                        "tan(" -> "atan("
                        else -> token
                    }
                } else token
                val result = CalcInput.press(data, actual)
                data = result.data
                result.history?.let { item ->
                    history.add(0, item)
                    while (history.size > 50) history.removeAt(history.lastIndex)
                    CalcStore.save(prefs, history)
                }
                if (actual != token) inverse = false
            }
        }
    }

    fun copyResult() {
        val text = if (preview.isNotEmpty()) preview else data.expr
        if (text.isNotEmpty()) {
            clipboard.setText(AnnotatedString(CalcFormat.plain(text)))
            FileUtils.toast(context, "Copied")
        }
    }

    ToolScaffold(
        title = "Calculator",
        onBack = onBack,
        actions = {
            IconButton(onClick = { showHistory = !showHistory }) {
                Icon(painterResource(R.drawable.ic_history), contentDescription = "History")
            }
        }
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth().weight(1f)) {
            val wide = maxWidth > maxHeight && maxWidth > 600.dp

            val utilityRow: @Composable () -> Unit = {
                UtilityRow(
                    scientific = scientific,
                    degrees = data.degrees,
                    indian = indian,
                    onScientific = {
                        scientific = !scientific
                        prefs.edit().putBoolean("calc_sci", scientific).apply()
                    },
                    onDegrees = {
                        data = data.copy(degrees = !data.degrees)
                        prefs.edit().putBoolean("calc_deg", data.degrees).apply()
                    },
                    onGrouping = {
                        indian = !indian
                        prefs.edit().putBoolean("calc_indian", indian).apply()
                    },
                    onCopy = { copyResult() }
                )
            }

            if (wide) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        if (showHistory) {
                            HistoryPanel(
                                history = history,
                                indian = indian,
                                modifier = Modifier.weight(1f),
                                onPick = { item ->
                                    data = data.copy(expr = item.expr, justEvaluated = false, error = null)
                                    showHistory = false
                                },
                                onClear = {
                                    history.clear()
                                    CalcStore.save(prefs, history)
                                }
                            )
                        } else {
                            DisplayArea(data, indian, preview, history.firstOrNull())
                        }
                        utilityRow()
                        MemoryRow(onKey, data.hasMemory)
                        SciKeys(onKey, inverse, keyHeight = 44.dp, always = true)
                    }
                    Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        MainKeys(onKey, keyHeight = 60.dp)
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .widthIn(max = 480.dp)
                        .fillMaxWidth()
                        .fillMaxHeight()
                        .align(Alignment.TopCenter)
                ) {
                    if (showHistory) {
                        HistoryPanel(
                            history = history,
                            indian = indian,
                            modifier = Modifier.weight(1f),
                            onPick = { item ->
                                data = data.copy(expr = item.expr, justEvaluated = false, error = null)
                                showHistory = false
                            },
                            onClear = {
                                history.clear()
                                CalcStore.save(prefs, history)
                            }
                        )
                    } else {
                        DisplayArea(data, indian, preview, history.firstOrNull())
                    }
                    utilityRow()
                    MemoryRow(onKey, data.hasMemory)
                    if (scientific) SciKeys(onKey, inverse, keyHeight = 44.dp, always = false)
                    MainKeys(onKey, keyHeight = if (scientific) 54.dp else 66.dp)
                    Spacer(modifier = Modifier.height(10.dp))
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.DisplayArea(
    data: CalcData,
    indian: Boolean,
    preview: String,
    lastEntry: HistoryItem?
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.Bottom,
        horizontalAlignment = Alignment.End
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                if (data.degrees) "DEG" else "RAD",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
            if (data.hasMemory) {
                Text(
                    "M",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Spacer(modifier = Modifier.weight(1f))
        if (lastEntry != null) {
            AutoSizeText(
                text = CalcFormat.pretty(lastEntry.expr, indian) + " = " + CalcFormat.pretty(lastEntry.result, indian),
                modifier = Modifier.fillMaxWidth().height(26.dp),
                maxFontSize = 16f,
                minFontSize = 11f,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        AutoSizeText(
            text = CalcFormat.pretty(data.expr, indian).ifEmpty { "0" },
            modifier = Modifier.fillMaxWidth(),
            maxFontSize = 52f,
            minFontSize = 24f
        )
        val secondLine = when {
            data.error != null -> data.error
            preview.isNotEmpty() -> "= " + CalcFormat.pretty(preview, indian)
            else -> " "
        }
        AutoSizeText(
            text = secondLine ?: " ",
            modifier = Modifier.fillMaxWidth().height(36.dp),
            maxFontSize = 26f,
            minFontSize = 14f,
            color = if (data.error != null) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun HistoryPanel(
    history: List<HistoryItem>,
    indian: Boolean,
    modifier: Modifier,
    onPick: (HistoryItem) -> Unit,
    onClear: () -> Unit
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("History", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (history.isNotEmpty()) {
                TextButton(onClick = onClear) { Text("Clear all") }
            }
        }
        if (history.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Your calculations will appear here", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                itemsIndexed(history) { _, item ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onPick(item) }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.End
                    ) {
                        Text(
                            CalcFormat.pretty(item.expr, indian),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            "= " + CalcFormat.pretty(item.result, indian),
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UtilityRow(
    scientific: Boolean,
    degrees: Boolean,
    indian: Boolean,
    onScientific: () -> Unit,
    onDegrees: () -> Unit,
    onGrouping: () -> Unit,
    onCopy: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Pill("Scientific", scientific) { onScientific() }
        Pill(if (degrees) "Degrees" else "Radians", false) { onDegrees() }
        Pill(if (indian) "1,00,000" else "100,000", false) { onGrouping() }
        Pill("Copy", false) { onCopy() }
    }
}

@Composable
private fun MemoryRow(onKey: (String) -> Unit, hasMemory: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        listOf("MC", "MR", "M+", "M−").forEach { label ->
            val dim = !hasMemory && (label == "MC" || label == "MR")
            CalcKey(
                key = Key(label),
                modifier = Modifier.weight(1f).height(36.dp),
                small = true,
                dimmed = dim,
                onClick = onKey
            )
        }
    }
}

@Composable
private fun SciKeys(onKey: (String) -> Unit, inverse: Boolean, keyHeight: androidx.compose.ui.unit.Dp, always: Boolean) {
    val rows = listOf(
        listOf(
            Key("2nd", "inv"),
            Key(if (inverse) "sin⁻¹" else "sin", "sin("),
            Key(if (inverse) "cos⁻¹" else "cos", "cos("),
            Key(if (inverse) "tan⁻¹" else "tan", "tan("),
            Key("π")
        ),
        listOf(Key("("), Key(")"), Key("x²", "sq"), Key("xʸ", "^"), Key("√")),
        listOf(Key("log", "log("), Key("ln", "ln("), Key("e"), Key("x!", "!"), Key("Ans"))
    )
    rows.forEach { row ->
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            row.forEach { key ->
                CalcKey(
                    key = key,
                    modifier = Modifier.weight(1f).height(keyHeight),
                    small = true,
                    highlight = key.token == "inv" && inverse,
                    onClick = onKey
                )
            }
        }
    }
    if (always) Spacer(modifier = Modifier.height(4.dp))
}

@Composable
private fun MainKeys(onKey: (String) -> Unit, keyHeight: androidx.compose.ui.unit.Dp) {
    val rows = listOf(
        listOf("C", "←", "%", "÷"),
        listOf("7", "8", "9", "×"),
        listOf("4", "5", "6", "−"),
        listOf("1", "2", "3", "+"),
        listOf("±", "0", ".", "=")
    )
    rows.forEach { row ->
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            row.forEach { label ->
                CalcKey(
                    key = Key(label),
                    modifier = Modifier.weight(1f).height(keyHeight),
                    small = false,
                    onClick = onKey
                )
            }
        }
    }
}

@Composable
private fun CalcKey(
    key: Key,
    modifier: Modifier,
    small: Boolean,
    highlight: Boolean = false,
    dimmed: Boolean = false,
    onClick: (String) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val isOperator = key.token.length == 1 && key.token[0] in "+−×÷"
    val keyBackground: Color
    val keyForeground: Color
    when {
        key.token == "=" -> {
            keyBackground = BrandCoral
            keyForeground = Color.White
        }
        isOperator -> {
            keyBackground = BrandBlue
            keyForeground = Color.White
        }
        highlight -> {
            keyBackground = scheme.primary
            keyForeground = scheme.onPrimary
        }
        key.token in listOf("C", "←", "%", "±") -> {
            keyBackground = scheme.secondaryContainer
            keyForeground = scheme.onSecondaryContainer
        }
        small -> {
            keyBackground = scheme.surfaceVariant
            keyForeground = scheme.onSurfaceVariant
        }
        else -> {
            keyBackground = scheme.surfaceVariant
            keyForeground = scheme.onSurface
        }
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(if (small) 12.dp else 20.dp))
            .background(keyBackground)
            .clickable { onClick(key.token) },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = key.label,
            fontSize = if (small) 15.sp else 26.sp,
            color = if (dimmed) keyForeground.copy(alpha = 0.45f) else keyForeground,
            fontWeight = FontWeight.Medium
        )
    }
}
