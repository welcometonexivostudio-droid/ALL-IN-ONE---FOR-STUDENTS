package com.nexivo.allinone

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val SAMPLE = "My Topic\n  Introduction\n    First point\n    Second point\n  Main Idea\n    Detail one\n    Detail two\n  Conclusion\n    Summary"

@Composable
fun PresentationScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var decks by remember { mutableStateOf(PmStore.list(ctx)) }
    var open by remember { mutableStateOf<PmDeck?>(null) }
    var dlg by remember { mutableIntStateOf(0) }
    var target by remember { mutableStateOf<PmDeck?>(null) }
    var txt by remember { mutableStateOf(SAMPLE) }
    var nameTxt by remember { mutableStateOf("My presentation") }
    var themeSel by remember { mutableIntStateOf(0) }

    fun reload() { decks = PmStore.list(ctx) }
    fun start(d: PmDeck) {
        val n = d.copy(theme = themeSel)
        PmStore.save(ctx, n)
        reload()
        open = n
    }

    val cur = open
    if (cur != null) {
        key(cur.id) { PmEditor(cur) { open = null; reload() } }
    } else {
        ToolScaffold("Presentation Maker", onBack) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Theme for new presentations", style = MaterialTheme.typography.titleSmall)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PmData.themes.forEachIndexed { i, t -> Pill(t.name, themeSel == i) { themeSel = i } }
                }
                ActionButton("New blank presentation", R.drawable.ic_add, Modifier.fillMaxWidth()) {
                    start(PmGen.blank("My presentation"))
                }
                ActionButton("Create from an outline", R.drawable.ic_magic, Modifier.fillMaxWidth(), filled = false) {
                    dlg = 1
                }
                Text("School templates", style = MaterialTheme.typography.titleSmall)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PmGen.templates.forEach { (n, o) -> Pill(n, false) { start(PmGen.fromOutline(n, o, themeSel)) } }
                }
                Text("My presentations", style = MaterialTheme.typography.titleSmall)
                if (decks.isEmpty()) Text("Nothing here yet. Create one above.", style = MaterialTheme.typography.bodySmall)
                decks.forEach { d ->
                    key(d.id) {
                        Card(Modifier.fillMaxWidth().clickable { open = d }) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(d.name, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                Text(
                                    "" + d.slides.size + " slides \u00B7 " + SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()).format(Date(d.time)),
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Pill("Open", false) { open = d }
                                    Pill("Rename", false) { target = d; nameTxt = d.name; dlg = 2 }
                                    Pill("Duplicate", false) {
                                        PmStore.save(ctx, d.copy(id = PmStore.newId(), name = d.name + " copy"))
                                        reload()
                                    }
                                    Pill("Delete", false) { target = d; dlg = 3 }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    if (dlg == 1) {
        AlertDialog(
            onDismissRequest = { dlg = 0 }, title = { Text("Create from an outline") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(nameTxt, { nameTxt = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Presentation name") })
                    OutlinedTextField(txt, { txt = it }, Modifier.fillMaxWidth(), minLines = 8, label = { Text("Outline") })
                    Text(
                        "First line = title. Lines after it = slide titles. Lines indented by 2 spaces = bullet points. Long slides are split automatically and a contents slide is added.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                TextButton({
                    dlg = 0
                    start(PmGen.fromOutline(nameTxt.ifBlank { "My presentation" }, txt, themeSel))
                }) { Text("Create") }
            },
            dismissButton = { TextButton({ dlg = 0 }) { Text("Cancel") } }
        )
    }
    val t = target
    if (dlg == 2 && t != null) {
        AlertDialog(
            onDismissRequest = { dlg = 0 }, title = { Text("Rename") },
            text = { OutlinedTextField(nameTxt, { nameTxt = it }, Modifier.fillMaxWidth(), singleLine = true) },
            confirmButton = {
                TextButton({
                    if (nameTxt.isNotBlank()) { PmStore.save(ctx, t.copy(name = nameTxt.trim())); reload() }
                    dlg = 0
                }) { Text("Save") }
            },
            dismissButton = { TextButton({ dlg = 0 }) { Text("Cancel") } }
        )
    }
    if (dlg == 3 && t != null) {
        AlertDialog(
            onDismissRequest = { dlg = 0 }, title = { Text("Delete presentation?") },
            text = { Text("\"" + t.name + "\" and its pictures will be removed from this phone.") },
            confirmButton = { TextButton({ PmStore.delete(ctx, t.id); reload(); dlg = 0 }) { Text("Delete") } },
            dismissButton = { TextButton({ dlg = 0 }) { Text("Cancel") } }
        )
    }
}
