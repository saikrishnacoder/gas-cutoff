package com.gasguard.iot

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.time.Instant

internal data class RecordedStats(
    val alarms: Int, val manual: Int, val automatic: Int, val completed: Int,
    val failed: Int, val scheduled: Int, val meanTravelMs: Long?,
    val observedMs: Long, val onlineMs: Long, val interruptions: Int
)

internal fun summarizeDemo(history: List<DemoEvent>, start: Long, end: Long): RecordedStats {
    var alarms = 0
    var manual = 0
    var automatic = 0
    var completed = 0
    var failed = 0
    var scheduled = 0
    var pending: Long? = null
    val latencies = mutableListOf<Long>()
    val links = mutableMapOf<String, Boolean>()
    val channels = listOf("Cloud", "Power", "Valve link", "Detector link")
    var available: Boolean? = null
    var last = start
    var observed = 0L
    var online = 0L
    var interruptions = 0
    fun account(time: Long) {
        val boundary = time.coerceIn(start, end)
        if (available != null) observed += boundary - last
        if (available == true) online += boundary - last
        last = boundary
    }
    for (event in history.asReversed()) {
        if (event.time > end) continue
        val inRange = event.time >= start
        if (inRange) account(event.time)
        if (event.type == "RESET") {
            channels.forEach { links[it] = true }
            available = true
            pending = null
        } else {
            val channel = channels.find { event.message == "Simulated $it available" || event.message == "Simulated $it unavailable" }
            if (channel != null) {
                links[channel] = event.message.endsWith(" available")
                val up = when {
                    links.containsValue(false) -> false
                    links.size == channels.size -> true
                    else -> null
                }
                if (up == false && available != false && inRange) interruptions++
                if (channel != "Detector link" && links[channel] == false) pending = null
                available = up
            }
        }
        when (event.type) {
            "CRITICAL" -> if (inRange) alarms++
            "COMMAND" -> {
                pending = event.time
                if (inRange) {
                    if (event.message.startsWith("Manual")) manual++ else automatic++
                    if (event.message.startsWith("Schedule")) scheduled++
                }
            }
            "CLOSED" -> {
                if (inRange) {
                    completed++
                    pending?.let { latencies += (event.time - it).coerceAtLeast(0) }
                }
                pending = null
            }
            "FAILED", "TIMEOUT" -> {
                if (inRange && !event.message.startsWith("Detector unavailable")) failed++
                pending = null
            }
        }
    }
    account(end)
    return RecordedStats(alarms, manual, automatic, completed, failed, scheduled,
        latencies.takeIf { it.isNotEmpty() }?.average()?.toLong(), observed, online, interruptions)
}

internal fun demoCsv(events: List<DemoEvent>): String = buildString {
    append("mode,timestamp_utc,event,message\r\n")
    for (event in events) {
        val fields = listOf("SIMULATED", Instant.ofEpochMilli(event.time).toString(), event.type, event.message)
        append(fields.joinToString(",") { "\"" + it.replace("\"", "\"\"") + "\"" })
        append("\r\n")
    }
}

@Composable
fun DemoReports(state: DemoState) {
    val context = LocalContext.current
    var days by rememberSaveable { mutableIntStateOf(7) }
    val end = remember(days, state.events) { System.currentTimeMillis() }
    val start = end - days * 86400000L
    val rows = remember(state.events, start, end) { state.events.filter { it.time in start..end } }
    val stats = remember(state.events, start, end) { summarizeDemo(state.events, start, end) }
    var result by rememberSaveable { mutableStateOf("") }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) {
            result = runCatching {
                requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).bufferedWriter().use { it.write(demoCsv(rows)) }
                "CSV saved"
            }.getOrElse { "Could not write CSV" }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Simulated activity", style = MaterialTheme.typography.titleLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(1 to "Day", 7 to "Week", 30 to "Month").forEach { (value, label) ->
                FilterChip(selected = days == value, onClick = { days = value }, label = { Text(label) })
            }
        }
        Text("Last $days days · ${rows.size} recorded events")
        val metrics = listOf(
            "Gas alarms" to stats.alarms.toString(),
            "Manual closure attempts" to stats.manual.toString(),
            "Automatic closure attempts" to stats.automatic.toString(),
            "Completed simulated movements" to stats.completed.toString(),
            "Failed or timed-out operations" to stats.failed.toString(),
            "Schedule-initiated movements" to stats.scheduled.toString(),
            "Mean observed closure time" to (stats.meanTravelMs?.let { "${it / 1000.0} s" } ?: "No paired events"),
            "Installation interruptions" to stats.interruptions.toString(),
            "Installation availability" to (if (stats.observedMs > 0) "${(stats.onlineMs * 100 / stats.observedMs)}% of observed time" else "No observed interval")
        )
        metrics.forEach { (name, value) ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(name, Modifier.weight(1f))
                Text(value, style = MaterialTheme.typography.labelLarge)
            }
            HorizontalDivider()
        }
        Button(onClick = { save.launch("GasGuard-demo-${days}d.csv") }) { Text("Save event CSV") }
        OutlinedButton(onClick = {
            runCatching {
                val directory = java.io.File(context.cacheDir, "reports").apply { mkdirs() }
                val report = java.io.File(directory, "GasGuard-demo-${days}d.csv")
                report.writeText(demoCsv(rows))
                val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.reports", report)
                val intent = Intent(Intent.ACTION_SEND).setType("text/csv")
                    .putExtra(Intent.EXTRA_SUBJECT, "GasGuard simulated events")
                    .putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                intent.clipData = android.content.ClipData.newRawUri("Simulated events", uri)
                context.startActivity(Intent.createChooser(intent, "Share simulated events"))
            }.onFailure { result = "Could not share CSV" }
        }) { Text("Share event CSV") }
        if (result.isNotBlank()) Text(result)
    }
}
