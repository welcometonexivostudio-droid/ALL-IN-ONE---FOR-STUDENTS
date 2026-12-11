package com.nexivo.allinone

import android.content.Context
import android.content.SharedPreferences
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val ResultGreenDark = Color(0xFF69F0AE)
private val ResultGreenLight = Color(0xFF15803D)
private val EqualsGreen = Color(0xFF16A34A)

/** Keeps the calculation history on the phone (last 100 entries, with the time of each). */
object CalcStore {
    private const val KEY = "calc_history"
    private const val ITEM_SEP = '\u001F'
    private const val PART_SEP = '\u001E'
    const val LIMIT = 100

    fun load(prefs: SharedPreferences): List<HistoryItem> {
        val raw = prefs.getString(KEY, "") ?: ""
        if (raw.isEmpty()) return emptyList()
        return raw.split(ITEM_SEP).mapNotNull { entry ->
            val parts = entry.split(PART_SEP)
            when (parts.size) {
                2 -> HistoryItem(parts[0], parts[1])
                3 -> HistoryItem(parts[0], parts[1], parts[2].toLongOrNull() ?: 0L)
                else -> null
            }
        }
    }

    fun save(prefs: SharedPreferences, items: List<HistoryItem>) {
        val raw = items.joinToString(ITEM_SEP.toString()) { it.expr + PART_SEP + it.result + PART_SEP + it.time }
        prefs.edit().putString(KEY, raw).apply()
    }
}

private class Key(val label: String, val token: String = label)

private fun dayLabel(time: Long): String = when {
    time <= 0L -> "Earlier"
    DateUtils.isToday(time) -> "Today"
    DateUtils.isToday(time + DateUtils.DAY_IN_MILLIS) -> "Yesterday"
    else -> SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(time))
}

@Composable
fun CalculatorScreen(onBack: () -> Unit, onConverter: () -> Unit) {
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

    BackHandler(enabled = showHistory) { showHistory = false }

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
            "deg" -> {
                data = data.copy(degrees = !data.degrees)
                prefs.edit().putBoolean("calc_deg", data.degrees).apply()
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
                    history.add(0, item.copy(time = System.currentTimeMillis()))
                    while (history.size > CalcStore.LIMIT) history.removeAt(history.lastIndex)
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
            Pill(if (indian) "1,00,000" else "100,000", false) {
                indian = !indian
                prefs.edit().putBoolean("calc_indian", indian).apply()
            }
            IconButton(onClick = { copyResult() }) {
                Icon(painterResource(R.drawable.ic_copy), contentDescription = "Copy result")
            }
        }
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth().weight(1f)) {
            val wide = maxWidth >= 600.dp
            val landscape = maxWidth > maxHeight
            val showScientific = wide || scientific

            Column(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .align(Alignment.TopCenter)
            ) {
                Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    DisplayBlock(
                        data = data,
                        indian = indian,
                        preview = preview,
                        lastEntry = history.firstOrNull(),
                        modifier = Modifier.fillMaxSize()
                    )
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showHistory,
                        enter = slideInVertically { -it } + fadeIn(),
                        exit = slideOutVertically { -it } + fadeOut()
                    ) {
                        HistorySheet(
                            entries = history,
                            indian = indian,
                            onUseExpression = { item ->
                                data = data.copy(expr = item.expr, justEvaluated = false, error = null)
                                showHistory = false
                            },
                            onUseResult = { item ->
                                data = if (data.justEvaluated || data.expr.isEmpty()) {
                                    data.copy(expr = item.result, justEvaluated = false, error = null)
                                } else {
                                    data.copy(expr = data.expr + item.result, error = null)
                                }
                                showHistory = false
                            },
                            onClear = {
                                history.clear()
                                CalcStore.save(prefs, history)
                            },
                            onClose = { showHistory = false }
                        )
                    }
                }

                ActionRow(
                    historyCount = history.size,
                    historyOpen = showHistory,
                    showScientificToggle = !wide,
                    scientific = scientific,
                    onHistory = { showHistory = !showHistory },
                    onScientific = {
                        scientific = !scientific
                        prefs.edit().putBoolean("calc_sci", scientific).apply()
                    },
                    onConverter = onConverter,
                    onBackspace = { onKey("←") }
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp))
                Spacer(modifier = Modifier.height(4.dp))

                Keypad(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(if (landscape) 0.74f else 0.56f),
                    showScientific = showScientific,
                    compact = showScientific && !wide,
                    inverse = inverse,
                    degrees = data.degrees,
                    onKey = onKey
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun DisplayBlock(
    data: CalcData,
    indian: Boolean,
    preview: String,
    lastEntry: HistoryItem?,
    modifier: Modifier
) {
    val green = if (isSystemInDarkTheme()) ResultGreenDark else ResultGreenLight
    val gray = MaterialTheme.colorScheme.onSurfaceVariant
    val showResult = data.error == null && data.justEvaluated && lastEntry != null && lastEntry.result == data.expr

    Column(
        modifier = modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.Bottom,
        horizontalAlignment = Alignment.End
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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

        if (showResult) {
            AutoSizeText(
                text = CalcFormat.pretty(lastEntry?.expr.orEmpty(), indian) + " =",
                modifier = Modifier.fillMaxWidth().height(32.dp),
                maxFontSize = 24f,
                minFontSize = 12f,
                color = gray
            )
            AutoSizeText(
                text = CalcFormat.pretty(data.expr, indian),
                modifier = Modifier.fillMaxWidth(),
                maxFontSize = 64f,
                minFontSize = 28f,
                color = green,
                fontWeight = FontWeight.Medium
            )
        } else {
            AutoSizeText(
                text = CalcFormat.pretty(data.expr, indian).ifEmpty { "0" },
                modifier = Modifier.fillMaxWidth(),
                maxFontSize = 56f,
                minFontSize = 26f
            )
            AutoSizeText(
                text = data.error ?: if (preview.isNotEmpty()) CalcFormat.pretty(preview, indian) else " ",
                modifier = Modifier.fillMaxWidth().height(44.dp),
                maxFontSize = 30f,
                minFontSize = 16f,
                color = if (data.error != null) MaterialTheme.colorScheme.error else gray
            )
        }
    }
}

@Composable
private fun ActionRow(
    historyCount: Int,
    historyOpen: Boolean,
    showScientificToggle: Boolean,
    scientific: Boolean,
    onHistory: () -> Unit,
    onScientific: () -> Unit,
    onConverter: () -> Unit,
    onBackspace: () -> Unit
) {
    val green = if (isSystemInDarkTheme()) ResultGreenDark else ResultGreenLight
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            IconButton(onClick = onHistory) {
                Icon(
                    painterResource(R.drawable.ic_history),
                    contentDescription = "History",
                    tint = if (historyOpen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                )
            }
            if (historyCount > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 9.dp, end = 9.dp)
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                )
            }
        }
        if (showScientificToggle) {
            Spacer(modifier = Modifier.width(8.dp))
            Pill("Scientific", scientific, onClick = onScientific)
        }
        Spacer(modifier = Modifier.weight(1f))
        IconButton(onClick = onConverter) {
            Icon(painterResource(R.drawable.ic_ruler), contentDescription = "Unit converter")
        }
        IconButton(onClick = onBackspace) {
            Icon(painterResource(R.drawable.ic_backspace), contentDescription = "Delete", tint = green)
        }
    }
}

@Composable
private fun HistorySheet(
    entries: List<HistoryItem>,
    indian: Boolean,
    onUseExpression: (HistoryItem) -> Unit,
    onUseResult: (HistoryItem) -> Unit,
    onClear: () -> Unit,
    onClose: () -> Unit
) {
    val green = if (isSystemInDarkTheme()) ResultGreenDark else ResultGreenLight
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("History", style = MaterialTheme.typography.titleMedium)
                    if (entries.isNotEmpty()) {
                        Text(
                            "${entries.size} calculation(s). Tap an expression to edit it, or a result to use it.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = onClose) {
                    Icon(painterResource(R.drawable.ic_close), contentDescription = "Close history")
                }
            }

            if (entries.isEmpty()) {
                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        painterResource(R.drawable.ic_history),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("No history yet", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Your calculations will appear here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                val groups = entries.groupBy { dayLabel(it.time) }
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    groups.forEach { (label, list) ->
                        item {
                            Text(
                                label,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 12.dp, bottom = 2.dp)
                            )
                        }
                        items(list) { entry ->
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                horizontalAlignment = Alignment.End
                            ) {
                                Text(
                                    CalcFormat.pretty(entry.expr, indian),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onUseExpression(entry) }
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                                Text(
                                    CalcFormat.pretty(entry.result, indian),
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = green,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onUseResult(entry) }
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
                TextButton(onClick = onClear, modifier = Modifier.fillMaxWidth()) {
                    Icon(
                        painterResource(R.drawable.ic_trash),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.error
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Clear history", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun Keypad(
    modifier: Modifier,
    showScientific: Boolean,
    compact: Boolean,
    inverse: Boolean,
    degrees: Boolean,
    onKey: (String) -> Unit
) {
    val scientificRows = listOf(
        listOf(Key("⇆", "inv"), Key(if (degrees) "Deg" else "Rad", "deg"), Key("√")),
        listOf(
            Key(if (inverse) "sin⁻¹" else "sin", "sin("),
            Key(if (inverse) "cos⁻¹" else "cos", "cos("),
            Key(if (inverse) "tan⁻¹" else "tan", "tan(")
        ),
        listOf(Key("ln", "ln("), Key("log", "log("), Key("1/x", "recip")),
        listOf(Key("eˣ", "exp("), Key("x²", "sq"), Key("xʸ", "^")),
        listOf(Key("|x|", "abs("), Key("π"), Key("e"))
    )
    val mainRows = listOf(
        listOf(Key("C"), Key("( )", "()"), Key("%"), Key("÷")),
        listOf(Key("7"), Key("8"), Key("9"), Key("×")),
        listOf(Key("4"), Key("5"), Key("6"), Key("−")),
        listOf(Key("1"), Key("2"), Key("3"), Key("+")),
        listOf(Key("+/−", "±"), Key("0"), Key("."), Key("="))
    )

    Column(modifier = modifier) {
        mainRows.forEachIndexed { rowIndex, mainRow ->
            Row(modifier = Modifier.fillMaxWidth().weight(1f)) {
                if (showScientific) {
                    scientificRows[rowIndex].forEach { key ->
                        RoundKey(
                            key = key,
                            style = KeyStyle.Scientific,
                            highlighted = key.token == "inv" && inverse,
                            compact = compact,
                            modifier = Modifier.weight(1f),
                            onKey = onKey
                        )
                    }
                }
                mainRow.forEach { key ->
                    val style = when {
                        key.token == "=" -> KeyStyle.Equals
                        key.token.length == 1 && key.token[0] in "+−×÷" -> KeyStyle.Operator
                        key.token in listOf("C", "()", "%") -> KeyStyle.Function
                        else -> KeyStyle.Number
                    }
                    RoundKey(
                        key = key,
                        style = style,
                        highlighted = false,
                        compact = compact,
                        modifier = Modifier.weight(1f),
                        onKey = onKey
                    )
                }
            }
        }
    }
}

private enum class KeyStyle { Number, Function, Operator, Equals, Scientific }

@Composable
private fun RoundKey(
    key: Key,
    style: KeyStyle,
    highlighted: Boolean,
    compact: Boolean,
    modifier: Modifier,
    onKey: (String) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val keyBackground: Color
    val keyForeground: Color
    when {
        highlighted -> {
            keyBackground = scheme.primary
            keyForeground = scheme.onPrimary
        }
        style == KeyStyle.Equals -> {
            keyBackground = EqualsGreen
            keyForeground = Color.White
        }
        style == KeyStyle.Operator -> {
            keyBackground = BrandBlue
            keyForeground = Color.White
        }
        style == KeyStyle.Function -> {
            keyBackground = scheme.secondaryContainer
            keyForeground = scheme.onSecondaryContainer
        }
        style == KeyStyle.Scientific -> {
            keyBackground = scheme.surfaceVariant.copy(alpha = 0.7f)
            keyForeground = scheme.onSurfaceVariant
        }
        else -> {
            keyBackground = scheme.surfaceVariant
            keyForeground = scheme.onSurface
        }
    }
    val fontSize = when (style) {
        KeyStyle.Scientific -> if (compact) 12.sp else 17.sp
        else -> if (compact) 19.sp else 26.sp
    }

    // The cell fills its share of the row; the round key inside is as big as fits.
    Box(
        modifier = modifier.fillMaxHeight().padding(if (compact) 2.dp else 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .aspectRatio(1f)
                .clip(CircleShape)
                .background(keyBackground)
                .clickable { onKey(key.token) },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = key.label,
                fontSize = fontSize,
                color = keyForeground,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}
