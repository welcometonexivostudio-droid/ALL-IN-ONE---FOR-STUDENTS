package com.nexivo.allinone

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Small storage helpers: lists of text maps kept in the app's private settings. */
object CStore {
    fun load(p: SharedPreferences, key: String): List<Map<String, String>> =
        try { CJson.decode(p.getString(key, "[]") ?: "[]") } catch (e: Exception) { emptyList() }
    fun save(p: SharedPreferences, key: String, l: List<Map<String, String>>) { p.edit().putString(key, CJson.encode(l)).apply() }
    /** Records exported certificates (only those with a certificate ID) in the local registry. */
    fun register(p: SharedPreferences, certs: List<Cert>) = save(p, "cert_registry", CReg.add(load(p, "cert_registry"), certs, System.currentTimeMillis()))
}

/** Organisation profiles, numbered certificate IDs and the QR switch. */
@Composable
fun CertOrgPanel(cert: Cert, onChange: (Cert) -> Unit) {
    val prefs = LocalContext.current.getSharedPreferences("allinone", Context.MODE_PRIVATE)
    var orgs by remember { mutableStateOf(CStore.load(prefs, "cert_orgs")) }
    var active by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    val hint = MaterialTheme.colorScheme.onSurfaceVariant
    SettingsCard {
        Text("Organisation, IDs and QR code", fontWeight = FontWeight.SemiBold)
        if (orgs.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            orgs.forEach { m -> Pill(m["n"].orEmpty(), active == m["n"]) { active = m["n"]; onChange(COrg.apply(cert, m)); info = "Profile applied." } }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("Save as profile", false, enabled = cert.org.isNotBlank()) {
                orgs = COrg.save(orgs, cert); CStore.save(prefs, "cert_orgs", orgs); active = cert.org.trim(); info = "Saved: organisation, signatories, style, paper."
            }
            Pill("Delete profile", false, enabled = active != null) {
                orgs = orgs.filter { it["n"] != active }; CStore.save(prefs, "cert_orgs", orgs); active = null; info = "Profile deleted."
            }
            Pill("Next ID", false) {
                val pre = orgs.firstOrNull { it["n"] == active }?.get("pre") ?: CReg.prefixOf(cert.org)
                val yr = SimpleDateFormat("yyyy", Locale.US).format(Date())
                val reg = CStore.load(prefs, "cert_registry")
                var n = prefs.getInt("cert_seq_${pre}_$yr", 0) + 1
                while (reg.any { it["id"].orEmpty().equals(CReg.seqId(pre, yr, n), true) }) n++
                prefs.edit().putInt("cert_seq_${pre}_$yr", n).apply()
                onChange(cert.copy(certId = CReg.seqId(pre, yr, n))); info = "ID ${CReg.seqId(pre, yr, n)} set."
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) { Text("QR code (replaces the seal)", Modifier.weight(1f)); Switch(cert.qr, { onChange(cert.copy(qr = it)) }) }
        info?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = hint) }
        Text("The QR code holds the ID, name, date and a check code. Exported certificates are recorded in Certificate Registry on this phone, where you can check them. A QR code alone does not prove a certificate is genuine to other people.",
            style = MaterialTheme.typography.bodySmall, color = hint)
    }
}
