package com.nexivo.allinone

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences
import android.media.RingtoneManager
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

private val TmGreen = Color(0xFF43A047)
private val TmRed = Color(0xFFE53935)
private val TmBlue = Color(0xFF1E88E5)

private fun tmFmt(ms: Long, centis: Boolean): String {
    val t = ms.coerceAtLeast(0L)
    val h = t / 3600000
    val m = (t / 60000) % 60
    val s = (t / 1000) % 60
    val c = (t / 10) % 100
    val base = if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
    return if (centis) base + ".%02d".format(c) else base
}

private fun tmHm(ms: Long): String {
    val m = ms / 60000
    return if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m"
}

@Suppress("DEPRECATION")
private fun tmAlert(context: Context) {
    try {
        val v = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        val pattern = longArrayOf(0, 400, 200, 400, 200, 400)
        if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createWaveform(pattern, -1))
        else v.vibrate(pattern, -1)
    } catch (e: Exception) { }
    try {
        RingtoneManager.getRingtone(
            context, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        ).play()
    } catch (e: Exception) { }
}
// ---------- state holders (survive tab switches) ----------

private class TmWatch {
    var elapsed by mutableStateOf(0L)
    var running by mutableStateOf(false)
    val laps = mutableStateListOf<Long>()
    private var base = 0L
    private var startAt = 0L
    fun start() { base = elapsed; startAt = SystemClock.elapsedRealtime(); running = true }
    fun tick() { if (running) elapsed = base + SystemClock.elapsedRealtime() - startAt }
    fun pause() { tick(); running = false }
    fun lap() { tick(); laps.add(elapsed) }
    fun reset() { running = false; elapsed = 0L; base = 0L; laps.clear() }
}

private class TmClock {
    var total by mutableStateOf(0L)
    var remaining by mutableStateOf(0L)
    var running by mutableStateOf(false)
    private var endAt = 0L
    fun set(ms: Long) { running = false; total = ms; remaining = ms }
    fun start() { if (remaining <= 0L) return; endAt = SystemClock.elapsedRealtime() + remaining; running = true }
    fun pause() { tick(); running = false }
    fun reset() { running = false; remaining = total }
    fun add(ms: Long) { total += ms; remaining += ms; if (running) endAt += ms }
    /** true exactly when the countdown just reached zero */
    fun tick(): Boolean {
        if (!running) return false
        remaining = endAt - SystemClock.elapsedRealtime()
        if (remaining <= 0L) { remaining = 0L; running = false; return true }
        return false
    }
}

private class TmPomo(private val prefs: SharedPreferences) {
    val clock = TmClock()
    var focusMin by mutableStateOf(prefs.getInt("focus", 25))
    var shortMin by mutableStateOf(prefs.getInt("short", 5))
    var longMin by mutableStateOf(prefs.getInt("long", 15))
    var cycle by mutableStateOf(prefs.getInt("cycle", 4))
    var autoNext by mutableStateOf(prefs.getBoolean("auto", true))
    var phase by mutableStateOf(0) // 0 focus, 1 short break, 2 long break
    var done by mutableStateOf(prefs.getInt("s_" + day(), 0))
    var focusMs by mutableStateOf(prefs.getLong("f_" + day(), 0L))

    init { clock.set(phaseMs()) }

    private fun day(): String = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
    fun phaseMs(): Long = when (phase) { 0 -> focusMin; 1 -> shortMin; else -> longMin } * 60000L
    fun load(p: Int) { phase = p; clock.set(phaseMs()) }
    fun refresh() { if (!clock.running && clock.remaining == clock.total) clock.set(phaseMs()) }
    fun save() {
        prefs.edit().putInt("focus", focusMin).putInt("short", shortMin)
            .putInt("long", longMin).putInt("cycle", cycle).putBoolean("auto", autoNext).apply()
    }
    fun skip() { if (phase == 0) load(1) else load(0) }
    fun onFinish() {
        if (phase == 0) {
            done++
            focusMs += focusMin * 60000L
            prefs.edit().putInt("s_" + day(), done).putLong("f_" + day(), focusMs).apply()
            load(if (done % cycle == 0) 2 else 1)
        } else load(0)
        if (autoNext) clock.start()
    }
    fun resetToday() {
        done = 0; focusMs = 0L
        prefs.edit().remove("s_" + day()).remove("f_" + day()).apply()
        load(0)
    }
}
// ---------- small UI pieces ----------

@Composable
private fun TmRing(progress: Float, color: Color, content: @Composable () -> Unit) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    Box(Modifier.size(270.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val sw = 14.dp.toPx()
            val tl = Offset(sw / 2, sw / 2)
            val sz = Size(size.width - sw, size.height - sw)
            drawArc(track, 0f, 360f, false, topLeft = tl, size = sz, style = Stroke(sw))
            drawArc(
                color, -90f, 360f * progress.coerceIn(0f, 1f), false,
                topLeft = tl, size = sz, style = Stroke(sw, cap = StrokeCap.Round)
            )
        }
        content()
    }
}

@Composable
private fun TmStepper(
    label: String, value: Int, suffix: String,
    min: Int, max: Int, step: Int, onChange: (Int) -> Unit
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f))
        OutlinedButton(
            onClick = { onChange((value - step).coerceAtLeast(min)) },
            modifier = Modifier.size(40.dp), contentPadding = PaddingValues(0.dp)
        ) { Text("−") }
        Text("$value$suffix", modifier = Modifier.width(72.dp), textAlign = TextAlign.Center)
        OutlinedButton(
            onClick = { onChange((value + step).coerceAtMost(max)) },
            modifier = Modifier.size(40.dp), contentPadding = PaddingValues(0.dp)
        ) { Text("+") }
    }
}
// ---------- tabs ----------

@Composable
private fun StopwatchTab(w: TmWatch) {
    val context = LocalContext.current
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(Modifier.height(24.dp))
        Text(
            tmFmt(w.elapsed, true), fontSize = 54.sp,
            fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(
                onClick = { if (w.running) w.lap() else w.reset() },
                enabled = w.running || w.elapsed > 0L,
                modifier = Modifier.weight(1f).height(52.dp)
            ) { Text(if (w.running) "Lap" else "Reset") }
            Button(
                onClick = { if (w.running) w.pause() else w.start() },
                modifier = Modifier.weight(1f).height(52.dp)
            ) { Text(if (w.running) "Pause" else if (w.elapsed > 0L) "Resume" else "Start") }
        }

        if (w.laps.isNotEmpty()) {
            val totals = w.laps.toList()
            val splits = totals.mapIndexed { i, t -> t - (if (i == 0) 0L else totals[i - 1]) }
            val best = if (splits.size >= 2) splits.minOrNull() ?: -1L else -1L
            val worst = if (splits.size >= 2) splits.maxOrNull() ?: -1L else -1L

            Row(Modifier.fillMaxWidth()) {
                Text("Lap", modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                Text("Split", modifier = Modifier.weight(1.4f), style = MaterialTheme.typography.labelMedium)
                Text("Total", modifier = Modifier.weight(1.4f), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.End)
            }
            HorizontalDivider()
            for (i in totals.indices.reversed()) {
                val c = when (splits[i]) {
                    best -> TmGreen
                    worst -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurface
                }
                Row(Modifier.fillMaxWidth()) {
                    Text("#${i + 1}", modifier = Modifier.weight(1f))
                    Text(tmFmt(splits[i], true), modifier = Modifier.weight(1.4f), color = c, fontFamily = FontFamily.Monospace)
                    Text(tmFmt(totals[i], true), modifier = Modifier.weight(1.4f), textAlign = TextAlign.End, fontFamily = FontFamily.Monospace)
                }
            }
            OutlinedButton(
                onClick = {
                    val s = totals.indices.joinToString("\n") { i ->
                        "Lap ${i + 1}: ${tmFmt(splits[i], true)} (total ${tmFmt(totals[i], true)})"
                    }
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("Laps", s))
                    Toast.makeText(context, "Laps copied", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Copy laps") }
        }
    }
}

@Composable
private fun CountdownTab(c: TmClock) {
    val idle = !c.running && c.remaining == c.total
    val finished = c.remaining <= 0L
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (idle) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1, 5, 10, 15, 25, 30, 45, 60).forEach { m ->
                    FilterChip(
                        selected = c.total == m * 60000L,
                        onClick = { c.set(m * 60000L) },
                        label = { Text("$m min") }
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("-5m" to -300, "-1m" to -60, "-10s" to -10, "+10s" to 10, "+1m" to 60, "+5m" to 300)
                    .forEach { (label, secs) ->
                        OutlinedButton(
                            onClick = { c.set((c.total + secs * 1000L).coerceIn(10_000L, 86_400_000L)) },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(0.dp)
                        ) { Text(label, fontSize = 12.sp) }
                    }
            }
        } else Spacer(Modifier.height(44.dp))

        TmRing(
            progress = if (c.total > 0) c.remaining.toFloat() / c.total else 0f,
            color = if (finished) TmRed else TmBlue
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    tmFmt(((c.remaining + 999) / 1000) * 1000, false), fontSize = 46.sp,
                    fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold
                )
                if (finished) Text("Time's up!", color = TmRed)
            }
        }
Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = { c.reset() }, enabled = !idle,
                modifier = Modifier.weight(1f).height(52.dp)
            ) { Text("Reset") }
            Button(
                onClick = { if (c.running) c.pause() else c.start() },
                enabled = !finished,
                modifier = Modifier.weight(1f).height(52.dp)
            ) { Text(if (c.running) "Pause" else if (!idle) "Resume" else "Start") }
            OutlinedButton(
                onClick = { c.add(60000L) }, enabled = !idle,
                modifier = Modifier.weight(1f).height(52.dp)
            ) { Text("+1 min") }
        }
    }
}

@Composable
private fun PomodoroTab(p: TmPomo) {
    val c = p.clock
    val color = when (p.phase) { 0 -> TmRed; 1 -> TmGreen; else -> TmBlue }
    val idle = !c.running && c.remaining == c.total
    val pos = p.done % p.cycle
    val filled = if (p.phase == 2) p.cycle else pos

    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Focus", "Short break", "Long break").forEachIndexed { i, l ->
                FilterChip(selected = p.phase == i, onClick = { p.load(i) }, label = { Text(l) })
            }
        }

        TmRing(
            progress = if (c.total > 0) c.remaining.toFloat() / c.total else 0f,
            color = color
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    tmFmt(((c.remaining + 999) / 1000) * 1000, false), fontSize = 46.sp,
                    fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold
                )
                Text(
                    when (p.phase) { 0 -> "Focus time"; 1 -> "Short break"; else -> "Long break" },
                    color = color
                )
                Text(
                    (0 until p.cycle).joinToString(" ") { if (it < filled) "●" else "○" },
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = { c.reset() }, enabled = !idle,
                modifier = Modifier.weight(1f).height(52.dp)
            ) { Text("Reset") }
            Button(
                onClick = { if (c.running) c.pause() else c.start() },
                modifier = Modifier.weight(1f).height(52.dp)
            ) { Text(if (c.running) "Pause" else if (!idle) "Resume" else "Start") }
            OutlinedButton(
                onClick = { p.skip() },
                modifier = Modifier.weight(1f).height(52.dp)
            ) { Text("Skip") }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Today", style = MaterialTheme.typography.titleSmall)
                Text("${p.done} sessions · ${tmHm(p.focusMs)} focused")
                TextButton(onClick = { p.resetToday() }) { Text("Reset today's stats") }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Settings", style = MaterialTheme.typography.titleSmall)
                TmStepper("Focus", p.focusMin, " min", 5, 90, 5) { p.focusMin = it; p.save(); p.refresh() }
                TmStepper("Short break", p.shortMin, " min", 1, 30, 1) { p.shortMin = it; p.save(); p.refresh() }
                TmStepper("Long break", p.longMin, " min", 5, 60, 5) { p.longMin = it; p.save(); p.refresh() }
                TmStepper("Sessions before long break", p.cycle, "", 2, 8, 1) { p.cycle = it; p.save() }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Auto-start next phase", modifier = Modifier.weight(1f))
                    Switch(checked = p.autoNext, onCheckedChange = { p.autoNext = it; p.save() })
                }
            }
        }
    }
}// ---------- screen ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimerScreen(onBack: (() -> Unit)? = null) {
    val context = LocalContext.current
    val view = LocalView.current
    val watch = remember { TmWatch() }
    val cd = remember { TmClock().also { it.set(5 * 60000L) } }
    val pomo = remember { TmPomo(context.getSharedPreferences("timer", Context.MODE_PRIVATE)) }
    var tab by remember { mutableStateOf(0) }

    if (onBack != null) BackHandler { onBack() }

    // keep the screen on while anything is running
    val anyRunning = watch.running || cd.running || pomo.clock.running
    DisposableEffect(anyRunning) {
        view.keepScreenOn = anyRunning
        onDispose { view.keepScreenOn = false }
    }

    // one loop drives everything; times come from the system clock so they stay accurate
    LaunchedEffect(Unit) {
        while (true) {
            watch.tick()
            if (cd.tick()) tmAlert(context)
            if (pomo.clock.tick()) { pomo.onFinish(); tmAlert(context) }
            delay(30)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Stopwatch & Study Timer") },
                navigationIcon = {
                    if (onBack != null) TextButton(onClick = { onBack() }) { Text("←") }
                }
            )
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            TabRow(selectedTabIndex = tab) {
                listOf("Stopwatch", "Countdown", "Pomodoro").forEachIndexed { i, t ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) })
                }
            }
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)
            ) {
                when (tab) {
                    0 -> StopwatchTab(watch)
                    1 -> CountdownTab(cd)
                    else -> PomodoroTab(pomo)
                }
            }
        }
    }
}
cat > app/src/main/java/com/nexivo/allinone/TimerScreen.kt << 'EOF'
package com.nexivo.allinone

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences
import android.media.RingtoneManager
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

private val TmGreen = Color(0xFF43A047)
private val TmRed = Color(0xFFE53935)
private val TmBlue = Color(0xFF1E88E5)

private fun tmFmt(ms: Long, centis: Boolean): String {
    val t = ms.coerceAtLeast(0L)
    val h = t / 3600000
    val m = (t / 60000) % 60
    val s = (t / 1000) % 60
    val c = (t / 10) % 100
    val base = if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
    return if (centis) base + ".%02d".format(c) else base
}

private fun tmHm(ms: Long): String {
    val m = ms / 60000
    return if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m"
}

@Suppress("DEPRECATION")
private fun tmAlert(context: Context) {
    try {
        val v = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        val pattern = longArrayOf(0, 400, 200, 400, 200, 400)
        if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createWaveform(pattern, -1))
        else v.vibrate(pattern, -1)
    } catch (e: Exception) { }
    try {
        RingtoneManager.getRingtone(
            context, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        ).play()
    } catch (e: Exception) { }
}
// ---------- state holders (survive tab switches) ----------

private class TmWatch {
    var elapsed by mutableStateOf(0L)
    var running by mutableStateOf(false)
    val laps = mutableStateListOf<Long>()
    private var base = 0L
    private var startAt = 0L
    fun start() { base = elapsed; startAt = SystemClock.elapsedRealtime(); running = true }
    fun tick() { if (running) elapsed = base + SystemClock.elapsedRealtime() - startAt }
    fun pause() { tick(); running = false }
    fun lap() { tick(); laps.add(elapsed) }
    fun reset() { running = false; elapsed = 0L; base = 0L; laps.clear() }
}

private class TmClock {
    var total by mutableStateOf(0L)
    var remaining by mutableStateOf(0L)
    var running by mutableStateOf(false)
    private var endAt = 0L
    fun set(ms: Long) { running = false; total = ms; remaining = ms }
    fun start() { if (remaining <= 0L) return; endAt = SystemClock.elapsedRealtime() + remaining; running = true }
    fun pause() { tick(); running = false }
    fun reset() { running = false; remaining = total }
    fun add(ms: Long) { total += ms; remaining += ms; if (running) endAt += ms }
    /** true exactly when the countdown just reached zero */
    fun tick(): Boolean {
        if (!running) return false
        remaining = endAt - SystemClock.elapsedRealtime()
        if (remaining <= 0L) { remaining = 0L; running = false; return true }
        return false
    }
}

private class TmPomo(private val prefs: SharedPreferences) {
    val clock = TmClock()
    var focusMin by mutableStateOf(prefs.getInt("focus", 25))
    var shortMin by mutableStateOf(prefs.getInt("short", 5))
    var longMin by mutableStateOf(prefs.getInt("long", 15))
    var cycle by mutableStateOf(prefs.getInt("cycle", 4))
    var autoNext by mutableStateOf(prefs.getBoolean("auto", true))
    var phase by mutableStateOf(0) // 0 focus, 1 short break, 2 long break
    var done by mutableStateOf(prefs.getInt("s_" + day(), 0))
    var focusMs by mutableStateOf(prefs.getLong("f_" + day(), 0L))

    init { clock.set(phaseMs()) }

    private fun day(): String = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
    fun phaseMs(): Long = when (phase) { 0 -> focusMin; 1 -> shortMin; else -> longMin } * 60000L
    fun load(p: Int) { phase = p; clock.set(phaseMs()) }
    fun refresh() { if (!clock.running && clock.remaining == clock.total) clock.set(phaseMs()) }
    fun save() {
        prefs.edit().putInt("focus", focusMin).putInt("short", shortMin)
            .putInt("long", longMin).putInt("cycle", cycle).putBoolean("auto", autoNext).apply()
    }
    fun skip() { if (phase == 0) load(1) else load(0) }
    fun onFinish() {
        if (phase == 0) {
            done++
            focusMs += focusMin * 60000L
            prefs.edit().putInt("s_" + day(), done).putLong("f_" + day(), focusMs).apply()
            load(if (done % cycle == 0) 2 else 1)
        } else load(0)
        if (autoNext) clock.start()
    }
    fun resetToday() {
        done = 0; focusMs = 0L
        prefs.edit().remove("s_" + day()).remove("f_" + day()).apply()
        load(0)
    }
}
// ---------- small UI pieces ----------

@Composable
private fun TmRing(progress: Float, color: Color, content: @Composable () -> Unit) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    Box(Modifier.size(270.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val sw = 14.dp.toPx()
            val tl = Offset(sw / 2, sw / 2)
            val sz = Size(size.width - sw, size.height - sw)
            drawArc(track, 0f, 360f, false, topLeft = tl, size = sz, style = Stroke(sw))
            drawArc(
                color, -90f, 360f * progress.coerceIn(0f, 1f), false,
                topLeft = tl, size = sz, style = Stroke(sw, cap = StrokeCap.Round)
            )
        }
        content()
    }
}

@Composable
private fun TmStepper(
    label: String, value: Int, suffix: String,
    min: Int, max: Int, step: Int, onChange: (Int) -> Unit
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f))
        OutlinedButton(
            onClick = { onChange((value - step).coerceAtLeast(min)) },
            modifier = Modifier.size(40.dp), contentPadding = PaddingValues(0.dp)
        ) { Text("−") }
        Text("$value$suffix", modifier = Modifier.width(72.dp), textAlign = TextAlign.Center)
        OutlinedButton(
            onClick = { onChange((value + step).coerceAtMost(max)) },
            modifier = Modifier.size(40.dp), contentPadding = PaddingValues(0.dp)
        ) { Text("+") }
    }
}
// ---------- tabs ----------

@Composable
private fun StopwatchTab(w: TmWatch) {
    val context = LocalContext.current
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(Modifier.height(24.dp))
        Text(
            tmFmt(w.elapsed, true), fontSize = 54.sp,
            fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(
                onClick = { if (w.running) w.lap() else w.reset() },
                enabled = w.running || w.elapsed > 0L,
                modifier = Modifier.weight(1f).height(52.dp)
            ) { Text(if (w.running) "Lap" else "Reset") }
            Button(
                onClick = { if (w.running) w.pause() else w.start() },
                modifier = Modifier.weight(1f).height(52.dp)
            ) { Text(if (w.running) "Pause" else if (w.elapsed > 0L) "Resume" else "Start") }
        }

        if (w.laps.isNotEmpty()) {
            val totals = w.laps.toList()
            val splits = totals.mapIndexed { i, t -> t - (if (i == 0) 0L else totals[i - 1]) }
            val best = if (splits.size >= 2) splits.minOrNull() ?: -1L else -1L
            val worst = if (splits.size >= 2) splits.maxOrNull() ?: -1L else -1L

            Row(Modifier.fillMaxWidth()) {
                Text("Lap", modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                Text("Split", modifier = Modifier.weight(1.4f), style = MaterialTheme.typography.labelMedium)
                Text("Total", modifier = Modifier.weight(1.4f), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.End)
            }
            HorizontalDivider()
            for (i in totals.indices.reversed()) {
                val c = when (splits[i]) {
                    best -> TmGreen
                    worst -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurface
                }
                Row(Modifier.fillMaxWidth()) {
                    Text("#${i + 1}", modifier = Modifier.weight(1f))
                    Text(tmFmt(splits[i], true), modifier = Modifier.weight(1.4f), color = c, fontFamily = FontFamily.Monospace)
                    Text(tmFmt(totals[i], true), modifier = Modifier.weight(1.4f), textAlign = TextAlign.End, fontFamily = FontFamily.Monospace)
                }
            }
            OutlinedButton(
                onClick = {
                    val s = totals.indices.joinToString("\n") { i ->
                        "Lap ${i + 1}: ${tmFmt(splits[i], true)} (total ${tmFmt(totals[i], true)})"
                    }
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("Laps", s))
                    Toast.makeText(context, "Laps copied", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Copy laps") }
        }
    }
}

@Composable
private fun CountdownTab(c: TmClock) {
    val idle = !c.running && c.remaining == c.total
    val finished = c.remaining <= 0L
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (idle) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1, 5, 10, 15, 25, 30, 45, 60).forEach { m ->
                    FilterChip(
                        selected = c.total == m * 60000L,
                        onClick = { c.set(m * 60000L) },
                        label = { Text("$m min") }
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("-5m" to -300, "-1m" to -60, "-10s" to -10, "+10s" to 10, "+1m" to 60, "+5m" to 300)
                    .forEach { (label, secs) ->
                        OutlinedButton(
                            onClick = { c.set((c.total + secs * 1000L).coerceIn(10_000L, 86_400_000L)) },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(0.dp)
                        ) { Text(label, fontSize = 12.sp) }
                    }
            }
        } else Spacer(Modifier.height(44.dp))

        TmRing(
            progress = if (c.total > 0) c.remaining.toFloat() / c.total else 0f,
            color = if (finished) TmRed else TmBlue
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    tmFmt(((c.remaining + 999) / 1000) * 1000, false), fontSize = 46.sp,
                    fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold
                )
                if (finished) Text("Time's up!", color = TmRed)
            }
        }
Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = { c.reset() }, enabled = !idle,
                modifier = Modifier.weight(1f).height(52.dp)
            ) { Text("Reset") }
            Button(
                onClick = { if (c.running) c.pause() else c.start() },
                enabled = !finished,
                modifier = Modifier.weight(1f).height(52.dp)
            ) { Text(if (c.running) "Pause" else if (!idle) "Resume" else "Start") }
            OutlinedButton(
                onClick = { c.add(60000L) }, enabled = !idle,
                modifier = Modifier.weight(1f).height(52.dp)
            ) { Text("+1 min") }
        }
    }
}

@Composable
private fun PomodoroTab(p: TmPomo) {
    val c = p.clock
    val color = when (p.phase) { 0 -> TmRed; 1 -> TmGreen; else -> TmBlue }
    val idle = !c.running && c.remaining == c.total
    val pos = p.done % p.cycle
    val filled = if (p.phase == 2) p.cycle else pos

    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Focus", "Short break", "Long break").forEachIndexed { i, l ->
                FilterChip(selected = p.phase == i, onClick = { p.load(i) }, label = { Text(l) })
            }
        }

        TmRing(
            progress = if (c.total > 0) c.remaining.toFloat() / c.total else 0f,
            color = color
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    tmFmt(((c.remaining + 999) / 1000) * 1000, false), fontSize = 46.sp,
                    fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold
                )
                Text(
                    when (p.phase) { 0 -> "Focus time"; 1 -> "Short break"; else -> "Long break" },
                    color = color
                )
                Text(
                    (0 until p.cycle).joinToString(" ") { if (it < filled) "●" else "○" },
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = { c.reset() }, enabled = !idle,
                modifier = Modifier.weight(1f).height(52.dp)
            ) { Text("Reset") }
            Button(
                onClick = { if (c.running) c.pause() else c.start() },
                modifier = Modifier.weight(1f).height(52.dp)
            ) { Text(if (c.running) "Pause" else if (!idle) "Resume" else "Start") }
            OutlinedButton(
                onClick = { p.skip() },
                modifier = Modifier.weight(1f).height(52.dp)
            ) { Text("Skip") }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Today", style = MaterialTheme.typography.titleSmall)
                Text("${p.done} sessions · ${tmHm(p.focusMs)} focused")
                TextButton(onClick = { p.resetToday() }) { Text("Reset today's stats") }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Settings", style = MaterialTheme.typography.titleSmall)
                TmStepper("Focus", p.focusMin, " min", 5, 90, 5) { p.focusMin = it; p.save(); p.refresh() }
                TmStepper("Short break", p.shortMin, " min", 1, 30, 1) { p.shortMin = it; p.save(); p.refresh() }
                TmStepper("Long break", p.longMin, " min", 5, 60, 5) { p.longMin = it; p.save(); p.refresh() }
                TmStepper("Sessions before long break", p.cycle, "", 2, 8, 1) { p.cycle = it; p.save() }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Auto-start next phase", modifier = Modifier.weight(1f))
                    Switch(checked = p.autoNext, onCheckedChange = { p.autoNext = it; p.save() })
                }
            }
        }
    }
}// ---------- screen ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimerScreen(onBack: (() -> Unit)? = null) {
    val context = LocalContext.current
    val view = LocalView.current
    val watch = remember { TmWatch() }
    val cd = remember { TmClock().also { it.set(5 * 60000L) } }
    val pomo = remember { TmPomo(context.getSharedPreferences("timer", Context.MODE_PRIVATE)) }
    var tab by remember { mutableStateOf(0) }

    if (onBack != null) BackHandler { onBack() }

    // keep the screen on while anything is running
    val anyRunning = watch.running || cd.running || pomo.clock.running
    DisposableEffect(anyRunning) {
        view.keepScreenOn = anyRunning
        onDispose { view.keepScreenOn = false }
    }

    // one loop drives everything; times come from the system clock so they stay accurate
    LaunchedEffect(Unit) {
        while (true) {
            watch.tick()
            if (cd.tick()) tmAlert(context)
            if (pomo.clock.tick()) { pomo.onFinish(); tmAlert(context) }
            delay(30)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Stopwatch & Study Timer") },
                navigationIcon = {
                    if (onBack != null) TextButton(onClick = { onBack() }) { Text("←") }
                }
            )
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            TabRow(selectedTabIndex = tab) {
                listOf("Stopwatch", "Countdown", "Pomodoro").forEachIndexed { i, t ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) })
                }
            }
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)
            ) {
                when (tab) {
                    0 -> StopwatchTab(watch)
                    1 -> CountdownTab(cd)
                    else -> PomodoroTab(pomo)
                }
            }
        }
    }
}

