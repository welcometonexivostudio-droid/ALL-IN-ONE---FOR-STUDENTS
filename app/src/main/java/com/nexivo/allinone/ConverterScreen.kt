package com.nexivo.allinone

import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

/** Keeps digits, one decimal point and a leading minus sign. */
private fun cleanNumber(text: String): String {
    val out = StringBuilder()
    var hasDot = false
    text.forEachIndexed { index, c ->
        if (c.isDigit()) {
            out.append(c)
        } else if (c == '.' && !hasDot) {
            hasDot = true
            out.append(c)
        } else if (c == '-' && index == 0) {
            out.append(c)
        }
    }
    return out.toString().take(18)
}

@Composable
fun ConverterScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val prefs = remember { context.getSharedPreferences("allinone", Context.MODE_PRIVATE) }
    val indian = remember { prefs.getBoolean("calc_indian", Locale.getDefault().country == "IN") }
    val green = if (isSystemInDarkTheme()) Color(0xFF69F0AE) else Color(0xFF15803D)

    var categoryIndex by remember { mutableIntStateOf(0) }
    var fromIndex by remember { mutableIntStateOf(0) }
    var toIndex by remember { mutableIntStateOf(1) }
    var input by remember { mutableStateOf("1") }

    val category = Converter.categories[categoryIndex]
    val from = category.units[fromIndex.coerceIn(0, category.units.lastIndex)]
    val to = category.units[toIndex.coerceIn(0, category.units.lastIndex)]
    val value = input.toDoubleOrNull()
    val resultText = if (value == null) {
        "—"
    } else {
        CalcFormat.pretty(CalcEngine.format(Converter.convert(value, from, to)), indian)
    }

    ToolScaffold(title = "Unit converter", onBack = onBack) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        ) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Converter.categories.forEachIndexed { index, item ->
                    Pill(item.name, index == categoryIndex) {
                        categoryIndex = index
                        fromIndex = 0
                        toIndex = 1
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))

            SettingsCard {
                Text(
                    "From",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = cleanNumber(it) },
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Medium),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Pill("+/−", false) {
                        input = if (input.startsWith("-")) input.drop(1) else "-$input"
                    }
                    category.units.forEachIndexed { index, unit ->
                        Pill(unit.symbol, index == fromIndex.coerceIn(0, category.units.lastIndex)) {
                            fromIndex = index
                        }
                    }
                }
                Text(
                    from.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }

            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                IconButton(
                    onClick = {
                        val oldFrom = fromIndex
                        fromIndex = toIndex
                        toIndex = oldFrom
                        if (value != null) {
                            input = CalcFormat.plain(
                                CalcEngine.format(Converter.convert(value, from, to))
                            ).filter { it.isDigit() || it == '.' || it == '-' }
                        }
                    }
                ) {
                    Icon(painterResource(R.drawable.ic_swap), contentDescription = "Swap units")
                }
            }

            SettingsCard {
                Text(
                    "To",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    AutoSizeText(
                        text = resultText,
                        modifier = Modifier.fillMaxWidth(),
                        maxFontSize = 44f,
                        minFontSize = 20f,
                        color = green,
                        fontWeight = FontWeight.Medium
                    )
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    category.units.forEachIndexed { index, unit ->
                        Pill(unit.symbol, index == toIndex.coerceIn(0, category.units.lastIndex)) {
                            toIndex = index
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        to.name,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            if (value != null) {
                                clipboard.setText(
                                    AnnotatedString(
                                        CalcFormat.plain(CalcEngine.format(Converter.convert(value, from, to)))
                                    )
                                )
                                FileUtils.toast(context, "Copied")
                            }
                        }
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_copy),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Copy")
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
