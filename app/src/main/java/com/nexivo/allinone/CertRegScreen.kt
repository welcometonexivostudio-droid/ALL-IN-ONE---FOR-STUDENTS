package com.nexivo.allinone

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Composable
fun CertRegistryScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("allinone", Context.MODE_PRIVATE) }
    var reg by remember { mutableStateOf(CStore.load(prefs, "cert_registry")) }
    var query by remember { mutableStateOf("") }
    var check by remember { mutableStateOf("") }
    var verdict by remember { mutableStateOf<CReg.Verdict?>(null) }
    var confirm by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    val hint = MaterialTheme.colorScheme.onSurfaceVariant
    val csvSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { d ->
        if (d != null) scope.launch(Dispatchers.IO) {
            val ok = try { context.contentResolver.openOutputStream(d, "wt")!!.use { it.write(CReg.csv(reg).toByteArray()) }; true } catch (e: Exception) { false }
            note = if (ok) "CSV saved." else "Couldn't save the CSV."
        }
    }
    val shown = reg.filter { query.isBlank() || it.values.any { v -> v.contains(query, true) } }.take(100)
    ToolScaffold("Certificate Registry", onBack) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingsCard {
                Text("Check a certificate", fontWeight = FontWeight.SemiBold)
                OutlinedTextField(check, { check = it; verdict = null }, Modifier.fillMaxWidth(), label = { Text("Certificate ID or QR text") }, minLines = 1)
                Pill("Check", false, enabled = check.isNotBlank()) { verdict = CReg.verify(reg, check) }
                verdict?.let { v ->
                    Text((if (v.ok) "✓ " else "✗ ") + v.title, fontWeight = FontWeight.SemiBold, color = if (v.ok) Color(0xFF16A34A) else MaterialTheme.colorScheme.error)
                    Text(v.detail, style = MaterialTheme.typography.bodySmall)
                }
                Text("This only checks certificates issued from this phone. Paste the text from a QR code or type the ID.", style = MaterialTheme.typography.bodySmall, color = hint)
            }
            Text("${reg.size} certificates recorded", fontWeight = FontWeight.SemiBold)
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Search name, ID, type, date") }, singleLine = true)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Export CSV", false, enabled = reg.isNotEmpty()) { csvSaver.launch("certificate_registry.csv") }
                Pill(if (confirm) "Tap again to clear all" else "Clear all", confirm, enabled = reg.isNotEmpty()) {
                    if (confirm) { reg = emptyList(); CStore.save(prefs, "cert_registry", reg); confirm = false } else confirm = true
                }
            }
            note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = hint) }
            shown.forEach { e ->
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(e["name"].orEmpty().ifBlank { "(no name)" }, fontWeight = FontWeight.SemiBold)
                            Text("${e["id"]} · ${e["kind"]} · ${e["date"]}", style = MaterialTheme.typography.bodySmall, color = hint)
                        }
                        Pill("Delete", false) { reg = reg.filter { it["id"] != e["id"] }; CStore.save(prefs, "cert_registry", reg) }
                    }
                }
            }
            if (reg.size > shown.size && query.isBlank()) Text("Showing the first 100. Use search or export for the rest.", style = MaterialTheme.typography.bodySmall, color = hint)
        }
    }
}
