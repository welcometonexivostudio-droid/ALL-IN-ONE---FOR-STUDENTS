package com.nexivo.allinone

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Smart assistant (offline): fills the form from one sentence, tidies text and changes the wording tone. */
@Composable
fun CertSmartPanel(cert: Cert, onChange: (Cert) -> Unit) {
    var prompt by remember { mutableStateOf("") }
    var info by remember { mutableStateOf<String?>(null) }
    val hint = MaterialTheme.colorScheme.onSurfaceVariant
    SettingsCard {
        Text("Smart assistant (works offline)", fontWeight = FontWeight.SemiBold)
        OutlinedTextField(
            prompt, { prompt = it }, Modifier.fillMaxWidth(), minLines = 2,
            label = { Text("Describe your certificate") },
            placeholder = { Text("First prize for Aarav Sharma in Science Fair at Nexivo Public School on 12 December 2026, signed by the Principal") }
        )
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("Fill from text", false, enabled = prompt.isNotBlank()) {
                val today = SimpleDateFormat("d MMMM yyyy", Locale.getDefault()).format(Date())
                val r = CParse.parse(prompt, cert, today)
                info = if (r.filled.isEmpty()) "I couldn't find any details. Mention a name, event, school or date."
                else "Filled: " + r.filled.joinToString(", ") + ". Check the fields below."
                onChange(r.cert)
            }
            Pill("Tidy text", false) { onChange(CWords.tidy(cert)); info = "Capitals and spaces fixed." }
        }
        info?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = hint) }
        Text("Wording tone", style = MaterialTheme.typography.bodySmall, color = hint)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CWords.TONES.forEachIndexed { i, (key, label) ->
                val on = if (i == 0) !cert.body.startsWith("@") || cert.body == key else cert.body == key
                Pill(label, on) { onChange(cert.copy(body = if (i == 0) "" else key)) }
            }
        }
    }
}
