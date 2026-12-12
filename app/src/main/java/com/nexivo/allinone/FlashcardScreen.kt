package com.nexivo.allinone

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun FlashcardScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var decks by remember { mutableStateOf(FlashStore.list(context)) }
    var openId by remember { mutableStateOf<String?>(null) }
    var studying by remember { mutableStateOf(false) }
    var weak by remember { mutableStateOf(false) }
    fun save(d: FlashDeck) { FlashStore.save(context, d); decks = FlashStore.list(context) }

    val deck = decks.firstOrNull { it.id == openId }
    BackHandler(enabled = deck == null) { onBack() }
    when {
        deck != null && studying -> StudyScreen(deck, weak, { save(it) }) { studying = false }
        deck != null -> DeckScreen(deck, { save(it) }, { w -> weak = w; studying = true }) { openId = null }
        else -> DeckList(
            decks, { openId = it.id }, { save(it); openId = it.id },
            { FlashStore.delete(context, it.id); decks = FlashStore.list(context) }, onBack
        )
    }
}

@Composable
private fun DeckList(
    decks: List<FlashDeck>, onOpen: (FlashDeck) -> Unit, onCreate: (FlashDeck) -> Unit,
    onDelete: (FlashDeck) -> Unit, onBack: () -> Unit
) {
    var creating by remember { mutableStateOf(false) }
    var ask by remember { mutableStateOf<FlashDeck?>(null) }
    val hint = MaterialTheme.colorScheme.onSurfaceVariant
    ToolScaffold("Flashcard Creator", onBack) {
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { ActionButton("New deck", R.drawable.ic_add, Modifier.fillMaxWidth()) { creating = true } }
            if (decks.isEmpty()) item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Make decks of question and answer cards, then revise them with spaced repetition.", color = hint)
                    Pill("Try a starter deck", false) { onCreate(FlashStore.sample()) }
                }
            }
            items(decks, key = { it.id }) { d ->
                Card(Modifier.fillMaxWidth().clickable { onOpen(d) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(10.dp).height(72.dp).background(Color(d.color)))
                        Column(Modifier.weight(1f).padding(12.dp)) {
                            Text(d.name, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text(
                                "${d.cards.size} cards · ${Flash.due(d).size} due · ${Flash.mastered(d)} mastered",
                                style = MaterialTheme.typography.bodySmall, color = hint
                            )
                        }
                        IconButton(onClick = { ask = d }) { Icon(painterResource(R.drawable.ic_trash), "Delete") }
                    }
                }
            }
        }
    }
    if (creating) NewDeckDialog({ creating = false }) { onCreate(it); creating = false }
    ask?.let { d ->
        AlertDialog(
            onDismissRequest = { ask = null }, title = { Text("Delete \"${d.name}\"?") },
            text = { Text("All its cards will be removed.") },
            confirmButton = { TextButton({ onDelete(d); ask = null }) { Text("Delete") } },
            dismissButton = { TextButton({ ask = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun ColorRow(selected: Int, onPick: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Flash.colors.forEach { c ->
            Box(
                Modifier.size(32.dp).clip(CircleShape).background(Color(c))
                    .border(if (c == selected) 3.dp else 1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                    .clickable { onPick(c) }
            )
        }
    }
}

@Composable
private fun NewDeckDialog(dismiss: () -> Unit, create: (FlashDeck) -> Unit) {
    var name by remember { mutableStateOf("") }
    var color by remember { mutableIntStateOf(Flash.colors[0]) }
    AlertDialog(
        onDismissRequest = dismiss, title = { Text("New deck") },
        text = {
            Column {
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Deck name, e.g. Physics Ch 3") })
                ColorRow(color) { color = it }
            }
        },
        confirmButton = {
            TextButton(onClick = { create(FlashDeck(FlashStore.newId(), name.trim(), color, emptyList())) }, enabled = name.isNotBlank()) { Text("Create") }
        },
        dismissButton = { TextButton(dismiss) { Text("Cancel") } }
    )
}

@Composable
private fun CardDialog(initial: FlashCard?, dismiss: () -> Unit, save: (String, String, String) -> Unit) {
    var q by remember { mutableStateOf(initial?.q ?: "") }
    var a by remember { mutableStateOf(initial?.a ?: "") }
    var h by remember { mutableStateOf(initial?.hint ?: "") }
    AlertDialog(
        onDismissRequest = dismiss, title = { Text(if (initial == null) "New card" else "Edit card") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), label = { Text("Question") })
                OutlinedTextField(a, { a = it }, Modifier.fillMaxWidth(), label = { Text("Answer") })
                OutlinedTextField(h, { h = it }, Modifier.fillMaxWidth(), label = { Text("Hint (optional)") })
            }
        },
        confirmButton = {
            TextButton(onClick = { save(q.trim(), a.trim(), h.trim()) }, enabled = q.isNotBlank() && a.isNotBlank()) {
                Text(if (initial == null) "Save & next" else "Save")
            }
        },
        dismissButton = { TextButton(dismiss) { Text(if (initial == null) "Done" else "Cancel") } }
    )
}

@Composable
private fun ImportDialog(dismiss: () -> Unit, import: (List<Pair<String, String>>) -> Unit) {
    var text by remember { mutableStateOf("") }
    val found = Flash.parse(text)
    AlertDialog(
        onDismissRequest = dismiss, title = { Text("Add many cards") },
        text = {
            Column {
                Text("One card per line:  question :: answer", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().height(180.dp).padding(top = 8.dp))
                Text("${found.size} card(s) found", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 4.dp))
            }
        },
        confirmButton = { TextButton(onClick = { import(found) }, enabled = found.isNotEmpty()) { Text("Add ${found.size}") } },
        dismissButton = { TextButton(dismiss) { Text("Cancel") } }
    )
}

@Composable
private fun DeckScreen(deck: FlashDeck, save: (FlashDeck) -> Unit, study: (Boolean) -> Unit, back: () -> Unit) {
    val context = LocalContext.current
    var editing by remember { mutableStateOf<FlashCard?>(null) }
    var adding by remember { mutableStateOf(false) }
    var round by remember { mutableIntStateOf(0) }
    var bulk by remember { mutableStateOf(false) }
    BackHandler { back() }
    val due = Flash.due(deck).size
    var query by remember { mutableStateOf("") }
    var renaming by remember { mutableStateOf(false) }
    val shown = deck.cards.filter { query.isBlank() || it.q.contains(query, true) || it.a.contains(query, true) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { u ->
        if (u != null) {
            val pairs = runCatching { Flash.parse(context.contentResolver.openInputStream(u)!!.bufferedReader().use { it.readText() }) }.getOrDefault(emptyList())
            if (pairs.isEmpty()) FileUtils.toast(context, "No cards found. Use: question :: answer")
            else {
                var id = deck.nextId
                save(deck.copy(cards = deck.cards + pairs.map { FlashCard(id++, it.first, it.second) }, nextId = id))
                FileUtils.toast(context, "${pairs.size} cards added")
            }
        }
    }
    val hint = MaterialTheme.colorScheme.onSurfaceVariant

    ToolScaffold(deck.name, back) {
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            IconPill("Card", R.drawable.ic_add) { adding = true }
            IconPill("Add many", R.drawable.ic_list_add) { bulk = true }
            IconPill("Import file", R.drawable.ic_list_add) { pick.launch("text/*") }
            IconPill("Rename", R.drawable.ic_edit) { renaming = true }
            IconPill("Share", R.drawable.ic_share, enabled = deck.cards.isNotEmpty()) {
                val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(android.content.Intent.EXTRA_TEXT, Flash.export(deck))
                }
                context.startActivity(android.content.Intent.createChooser(send, "Share deck"))
            }
            IconPill("Reset progress", R.drawable.ic_reset, enabled = deck.cards.isNotEmpty()) {
                save(deck.copy(cards = deck.cards.map { it.copy(box = 0, due = 0L, seen = 0, wrong = 0) }))
            }
        }
        Text("${deck.cards.size} cards · $due due · ${Flash.mastered(deck)} mastered", style = MaterialTheme.typography.bodySmall, color = hint)
        LinearProgressIndicator(
            progress = { if (deck.cards.isEmpty()) 0f else Flash.mastered(deck) / deck.cards.size.toFloat() },
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
        )
        ActionButton(
            if (due > 0) "Study $due due card(s)" else "Study all cards", R.drawable.ic_check,
            Modifier.fillMaxWidth(), enabled = deck.cards.isNotEmpty(), onClick = { study(false) }
        )
        if (Flash.weak(deck).isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            ActionButton("Practice ${Flash.weak(deck).size} weak card(s)", R.drawable.ic_reset, Modifier.fillMaxWidth()) { study(true) }
        }
        if (deck.cards.size > 5) OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(top = 6.dp), singleLine = true, placeholder = { Text("Search cards") })
        LazyColumn(Modifier.weight(1f).padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (deck.cards.isEmpty()) item { Text("No cards yet. Tap Card or Add many.", color = hint) }
            items(shown, key = { it.id }) { c ->
                Card(Modifier.fillMaxWidth().clickable { editing = c }) {
                    Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                            Text(c.q, fontWeight = FontWeight.SemiBold, maxLines = 2)
                            Text(c.a, style = MaterialTheme.typography.bodySmall, color = hint, maxLines = 2)
                        }
                        Text("Lv ${c.box}", style = MaterialTheme.typography.labelSmall, color = hint)
                        IconButton(onClick = { save(deck.copy(cards = deck.cards.filterNot { it.id == c.id })) }) {
                            Icon(painterResource(R.drawable.ic_trash), "Delete")
                        }
                    }
                }
            }
        }
    }

    if (adding) key(round) {
        CardDialog(null, { adding = false }) { q, a, h ->
            save(deck.copy(cards = deck.cards + FlashCard(deck.nextId, q, a, h), nextId = deck.nextId + 1))
            FileUtils.toast(context, "Card added")
            round++
        }
    }
    editing?.let { c ->
        CardDialog(c, { editing = null }) { q, a, h ->
            save(deck.copy(cards = deck.cards.map { if (it.id == c.id) it.copy(q = q, a = a, hint = h) else it }))
            editing = null
        }
    }
    if (renaming) {
        var name by remember { mutableStateOf(deck.name) }
        var color by remember { mutableIntStateOf(deck.color) }
        AlertDialog(
            onDismissRequest = { renaming = false }, title = { Text("Edit deck") },
            text = { Column { OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true); ColorRow(color) { color = it } } },
            confirmButton = { TextButton({ save(deck.copy(name = name.trim(), color = color)); renaming = false }, enabled = name.isNotBlank()) { Text("Save") } },
            dismissButton = { TextButton({ renaming = false }) { Text("Cancel") } }
        )
    }
    if (bulk) ImportDialog({ bulk = false }) { pairs ->
        var id = deck.nextId
        val added = pairs.map { FlashCard(id++, it.first, it.second) }
        save(deck.copy(cards = deck.cards + added, nextId = id))
        bulk = false
    }
}

@Composable
private fun StudyScreen(deck: FlashDeck, weak: Boolean, save: (FlashDeck) -> Unit, back: () -> Unit) {
    val start = remember { (if (weak) Flash.weak(deck) else Flash.due(deck).ifEmpty { deck.cards }).shuffled().map { it.id } }
    var queue by remember { mutableStateOf(start) }
    var flipped by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf(false) }
    var rev by remember { mutableStateOf(false) }
    var good by remember { mutableIntStateOf(0) }
    var again by remember { mutableIntStateOf(0) }
    val rot by animateFloatAsState(if (flipped) 180f else 0f, tween(380), label = "flip")
    BackHandler { back() }
    val card = queue.firstOrNull()?.let { id -> deck.cards.firstOrNull { it.id == id } }

    fun rate(grade: Int) {
        val c = card ?: return
        save(deck.copy(cards = deck.cards.map { if (it.id == c.id) Flash.rate(it, grade) else it }))
        queue = if (grade == 0) queue.drop(1) + c.id else queue.drop(1)
        if (grade == 0) again++ else good++
        flipped = false
        hint = false
    }

    ToolScaffold("Study · ${deck.name}", back) {
        if (card == null) {
            Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (start.isEmpty()) "This deck has no cards yet." else "Session complete", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                if (start.isNotEmpty()) Text("Got it: $good   ·   Again: $again", modifier = Modifier.padding(top = 8.dp))
                Spacer(Modifier.height(16.dp))
                ActionButton("Back to deck", R.drawable.ic_back, onClick = back)
            }
        } else {
            LinearProgressIndicator(
                progress = { (start.size - queue.size).coerceAtLeast(0) / start.size.toFloat() },
                modifier = Modifier.fillMaxWidth()
            )
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${queue.size} left · Level ${card.box}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                Pill(if (rev) "Answer first" else "Question first", rev) { rev = !rev; flipped = false }
            }
            Card(
                Modifier.fillMaxWidth().weight(1f)
                    .graphicsLayer { rotationY = rot; cameraDistance = 14f * density }
                    .clickable { flipped = !flipped },
                colors = CardDefaults.cardColors(containerColor = Color(deck.color), contentColor = Color.White)
            ) {
                Box(
                    Modifier.fillMaxSize().padding(24.dp).graphicsLayer { rotationY = if (rot > 90f) 180f else 0f },
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        Modifier.verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(if ((rot > 90f) != rev) "ANSWER" else "QUESTION", style = MaterialTheme.typography.labelMedium)
                        Text(if ((rot > 90f) != rev) card.a else card.q, fontSize = 26.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                        if (hint && rot <= 90f && card.hint.isNotBlank()) Text("Hint: ${card.hint}", textAlign = TextAlign.Center)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            if (!flipped) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { hint = true }, enabled = card.hint.isNotBlank() && !hint) { Icon(painterResource(R.drawable.ic_hint), null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Hint") }
                    Button(onClick = { flipped = true }, modifier = Modifier.weight(1f)) { Text("Show answer") }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { rate(0) }, modifier = Modifier.weight(1f)) { Text("Again") }
                    Button(onClick = { rate(1) }, modifier = Modifier.weight(1f)) { Text("Good") }
                    Button(onClick = { rate(2) }, modifier = Modifier.weight(1f)) { Text("Easy") }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
