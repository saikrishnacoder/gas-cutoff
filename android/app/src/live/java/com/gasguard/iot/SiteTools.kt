package com.gasguard.iot

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId

@Composable
internal fun SiteTools(client: LiveApi, token: String, devices: List<JSONObject>) {
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf("Alerts") }
    var records by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var detail by remember { mutableStateOf<JSONObject?>(null) }
    var message by remember { mutableStateOf("") }
    var version by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(page, version) {
        records = emptyList(); detail = null; message = ""
        try {
            when (page) {
                "Alerts" -> records = client.notices(token)
                "Schedules" -> records = client.schedules(token)
                "Analytics", "Diagnostics", "Automation" -> detail = client.summary(token, page.lowercase())
            }
            if (records.isEmpty() && detail == null && page != "Push") message = "No records."
        } catch (e: Exception) { message = e.userMessage() }
    }
    Text("Site operations", style = MaterialTheme.typography.headlineMedium)
    for (group in listOf("Alerts","Schedules","Analytics","Diagnostics","Automation","Push").chunked(2)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            group.forEach { name ->
                OutlinedButton(onClick = { page = name }, enabled = name != page) { Text(name) }
            }
        }
    }
    Text(page, style = MaterialTheme.typography.titleLarge)
    if (message.isNotBlank()) Text(message)
    if (page == "Push") PushPreferences(client, token)
    if (page == "Schedules") ScheduleEditor(client, token, devices) { version++ }
    records.forEach { record ->
        if (page == "Schedules") {
            Text("${record.field("device")} · ${record.field("state")}")
            val due = record.optLong("due", -1)
            if (due > 0) Text("Due ${Instant.ofEpochSecond(due).atZone(ZoneId.systemDefault())}")
            if (record.optString("state") == "ACTIVE") TextButton(enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    try { client.cancel(token, record.getString("id")); version++ }
                    catch (e: Exception) { message = e.userMessage() } finally { busy = false }
                }
            }) { Text("Cancel this schedule") }
        }
        if (page == "Alerts") {
            Text("${record.field("severity")} · ${record.field("detail")}")
            if (record.optInt("acknowledged") == 0) TextButton(enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    try { client.acknowledge(token, record.getString("id")); version++ }
                    catch (e: Exception) { message = e.userMessage() } finally { busy = false }
                }
            }) { Text("Acknowledge alert") } else Text("Acknowledged")
        }
        HorizontalDivider()
    }
    detail?.let { report ->
        if (report.length() == 0) Text("No recorded events.")
        report.keys().forEach { key -> Text("${key.replace('_',' ')}   ${report.field(key)}") }
    }
    if (page != "Push") TextButton(onClick = { version++ }) { Text("Refresh $page") }
}

@Composable
private fun ScheduleEditor(client: LiveApi, token: String, devices: List<JSONObject>, saved: () -> Unit) {
    val valves = devices.filter { it.optString("kind") == "valve" }
    if (valves.isEmpty()) { Text("No assigned valves."); return }
    val scope = rememberCoroutineScope()
    var valve by remember { mutableStateOf(valves.first()) }
    var recurring by remember { mutableStateOf(false) }
    var minutes by remember { mutableStateOf("5") }
    var time by remember { mutableStateOf("18:00") }
    var zone by remember { mutableStateOf("Asia/Kolkata") }
    var days by remember { mutableStateOf(setOf(0,1,2,3,4,5,6)) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    Text("New scheduled closure", style = MaterialTheme.typography.titleMedium)
    valves.forEach { v -> TextButton(enabled = v != valve, onClick = { valve = v }) { Text(v.field("name")) } }
    TextButton(onClick = { recurring = !recurring }) { Text(if (recurring) "Change to countdown" else "Change to recurring") }
    if (recurring) {
        OutlinedTextField(time, { time = it }, label = { Text("Local time (HH:mm)") }, singleLine = true)
        OutlinedTextField(zone, { zone = it }, label = { Text("IANA time zone") }, singleLine = true)
        listOf("Mon","Tue","Wed","Thu","Fri","Sat","Sun").chunked(3).forEachIndexed { row, labels ->
            Row { labels.forEachIndexed { col, label ->
                val index = row * 3 + col
                FilterChip(selected = index in days, onClick = { days = if (index in days) days - index else days + index }, label = { Text(label) })
            } }
        }
    } else OutlinedTextField(minutes, { minutes = it }, label = { Text("Minutes until closure") }, singleLine = true)
    if (message.isNotBlank()) Text(message)
    Button(enabled = !busy, onClick = {
        val valid = if (recurring) runCatching { java.time.LocalTime.parse(time); ZoneId.of(zone); days.isNotEmpty() }.getOrDefault(false)
            else (minutes.toLongOrNull() ?: 0L) in 1L..10080L
        if (valid) confirm = true else message = "Enter a valid time and days or 1–10080 minutes."
    }) { Text("Review scheduled closure") }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("Schedule live closure?") },
        text = { Text(valve.field("name") + " · " + if (recurring) "$time $zone on selected weekdays" else "in $minutes minutes") },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
        confirmButton = { Button(onClick = {
            confirm = false; busy = true
            scope.launch {
                try {
                    val body = JSONObject().put("device",valve.getString("id"))
                    if (recurring) {
                        val t = java.time.LocalTime.parse(time)
                        body.put("hour",t.hour).put("minute",t.minute).put("zone",zone).put("weekdays",JSONArray(days.toList()))
                    } else body.put("run_at",Instant.now().plusSeconds(minutes.toLong() * 60).toString())
                    client.schedule(token, body)
                    message = "Schedule saved."; saved()
                } catch (e: Exception) { message = "Check the schedule list before retrying. ${e.userMessage()}" }
                finally { busy = false }
            }
        }) { Text("Save live schedule") } })
}
