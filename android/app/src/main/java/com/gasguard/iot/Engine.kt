package com.gasguard.iot

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

data class DemoEvent(val time: Long, val type: String, val message: String)
data class DemoSchedule(val id: String, val hour: Int, val minute: Int, val days: Set<Int>, val zone: String, val nextAt: Long,
    val name: String = "Recurring closure", val enabled: Boolean = true, val lastResult: String = "NONE")
data class DemoState(
    val valve: String = "OPEN", val alarm: Boolean = false, val acknowledged: Boolean = false,
    val online: Boolean = true, val powered: Boolean = true, val jammed: Boolean = false,
    val countdownAt: Long? = null, val events: List<DemoEvent> = emptyList(),
    val schedules: List<DemoSchedule> = emptyList(), val movementEnds: Long? = null,
    val lastKnown: String = "OPEN", val lastTelemetry: Long = 0,
    val detectorOnline: Boolean = true, val valveOnline: Boolean = true, val timeoutEnabled: Boolean = false,
    val movementScheduleId: String? = null
) {
    val detectorAvailable get() = online && powered && detectorOnline
    val valveAvailable get() = online && powered && valveOnline
}

internal fun nextOccurrence(after: Long, hour: Int, minute: Int, days: Set<Int>, zone: String): Long {
    require(hour in 0..23 && minute in 0..59 && days.isNotEmpty() && days.all { it in 1..7 })
    val tz = ZoneId.of(zone)
    val today = Instant.ofEpochMilli(after).atZone(tz).toLocalDate()
    for (offset in 0L..7L) {
        val day = today.plusDays(offset)
        if (day.dayOfWeek.value !in days) continue
        val at = day.atTime(hour, minute).atZone(tz).toInstant().toEpochMilli()
        if (at > after) return at
    }
    error("No next occurrence")
}

internal fun DemoState.record(t: Long, type: String, message: String) =
    copy(events = (listOf(DemoEvent(t, type, message)) + events).take(1000))

internal fun DemoState.requestClose(t: Long, origin: String): DemoState {
    if (!valveAvailable) return record(t, "FAILED", "$origin: simulated equipment unavailable")
    if (valve == "CLOSING" || valve == "CLOSED") return record(t, "INFO", "$origin: valve already ${valve.lowercase()}")
    return copy(valve = "CLOSING", movementEnds = t + 6000, lastKnown = "CLOSING", lastTelemetry = t)
        .record(t, "COMMAND", "$origin: simulated valve moving")
}

private fun DemoState.endScheduledMovement(result: String): DemoState {
    val id = movementScheduleId ?: return this
    return copy(movementScheduleId = null, schedules = schedules.map {
        if (it.id == id) it.copy(lastResult = result) else it
    })
}

internal fun DemoState.connectionChanged(next: DemoState, t: Long, field: String, enabled: Boolean): DemoState {
    if (this == next) return this
    val status = if (enabled) "available" else "unavailable"
    var result = next.record(t, if (enabled) "INFO" else "WARNING", "Simulated $field $status")
    if (valveAvailable == next.valveAvailable) return result
    if (!next.valveAvailable) {
        if (movementEnds != null) result = result.record(t, "FAILED", "Closure interrupted; position unverified")
        return result.endScheduledMovement("UNVERIFIED").copy(valve = "UNKNOWN", movementEnds = null)
    }
    val observed = if (lastKnown == "CLOSING") "UNVERIFIED" else lastKnown
    return result.copy(lastKnown = observed, valve = observed, lastTelemetry = t)
}

internal fun DemoState.raiseAlarm(t: Long): DemoState {
    if (!powered) return record(t, "FAILED", "Detector unavailable during simulated power loss")
    if (alarm) return this
    val alerted = copy(alarm = true, acknowledged = false)
        .record(t, "CRITICAL", "Simulated local gas alarm; emergency lockout active")
    return if (detectorAvailable) alerted.requestClose(t, "Leak automation")
    else alerted.record(t, "FAILED", "Simulated detector alarm could not reach cloud automation")
}

internal fun DemoState.simulateLocalReopen(t: Long): DemoState {
    if (alarm || acknowledged) return record(t, "WARNING", "Simulated reopening blocked by emergency lockout")
    if (!valveAvailable || valve != "CLOSED")
        return record(t, "WARNING", "Local demonstration requires available, closed simulated valve")
    return copy(valve = "OPEN", lastKnown = "OPEN", lastTelemetry = t)
        .record(t, "LOCAL", "Simulated on-site operator reopened valve")
}

internal fun DemoState.advance(t: Long): DemoState {
    var s = this
    if (movementEnds != null && movementEnds <= t) {
        val outcome = when {
            timeoutEnabled -> "TIMEOUT"
            jammed -> "FAILED"
            else -> "CLOSED"
        }
        val result = if (outcome == "CLOSED") "CLOSED" else "UNVERIFIED"
        s = s.endScheduledMovement(outcome).copy(valve = result, movementEnds = null, lastKnown = result, lastTelemetry = t)
            .record(t, outcome, "Simulated closure: $outcome")
    }
    fun due(deadline: Long, origin: String): String {
        if (t - deadline >= 60000) {
            s = s.record(t, "MISSED", "$origin expired while simulator inactive")
            return "MISSED"
        }
        s = s.requestClose(t, origin)
        return when (s.events.first().type) {
            "COMMAND" -> "IN_PROGRESS"
            "FAILED" -> "FAILED"
            else -> if (s.valve == "CLOSED") "ALREADY_CLOSED" else "ALREADY_MOVING"
        }
    }
    if (countdownAt != null && countdownAt <= t) {
        s = s.copy(countdownAt = null)
        due(countdownAt, "Countdown")
    }
    for (rule in schedules.filter { it.enabled && it.nextAt <= t }) {
        val outcome = due(rule.nextAt, "Schedule: " + rule.name)
        if (outcome == "IN_PROGRESS") s = s.copy(movementScheduleId = rule.id)
        val next = nextOccurrence(t, rule.hour, rule.minute, rule.days, rule.zone)
        s = s.copy(schedules = s.schedules.map { if (it.id == rule.id) it.copy(nextAt = next, lastResult = outcome) else it })
    }
    return s
}

class Engine(context: Context) {
    private val store = context.applicationContext.getSharedPreferences("gasguard_demo_v1", Context.MODE_PRIVATE)
    private val mutable = MutableStateFlow(restore())
    private fun restore(): DemoState {
        val now = System.currentTimeMillis()
        val raw = store.getString("state", null)
        if (raw == null) {
            val fresh = DemoState(lastTelemetry = now).record(now, "RESET", "Demo initialized in normal state")
            store.edit().putString("state", encode(fresh).toString()).apply()
            return fresh
        }
        return try {
            decode(JSONObject(raw))
        } catch (ex: org.json.JSONException) {
            store.edit().putString("unreadable_snapshot", raw).apply()
            DemoState(valve = "UNKNOWN", lastKnown = "UNKNOWN", online = false)
                .record(now, "WARNING", "Saved simulation unreadable; reset demo to start again")
        }
    }
    val state: StateFlow<DemoState> = mutable
    @Synchronized private fun change(f: (DemoState, Long) -> DemoState) {
        val t = System.currentTimeMillis()
        val result = f(mutable.value.advance(t), t)
        if (result == mutable.value) return
        store.edit().putString("state", encode(result).toString()).apply()
        mutable.value = result
    }
    fun tick() = change { s, _ -> s }
    fun close() = change { s, t -> s.requestClose(t, "Manual shut-off") }
    fun leak() = change { s, t -> s.raiseAlarm(t) }
    fun reopenOnSite() = change { s, t -> s.simulateLocalReopen(t) }
    fun acknowledge() = change { s, t ->
        if (s.alarm && !s.acknowledged) s.copy(acknowledged = true).record(t, "ACK", "Alarm acknowledged; lockout retained") else s
    }
    fun reset() = change { s, t -> DemoState(lastTelemetry = t, events = s.events).record(t, "RESET", "Demo reset to normal") }
    fun network(enabled: Boolean) = change { s,t -> s.connectionChanged(s.copy(online = enabled), t, "Cloud", enabled) }
    fun power(enabled: Boolean) = change { s,t -> s.connectionChanged(s.copy(powered = enabled), t, "Power", enabled) }
    fun valveNetwork(enabled: Boolean) = change { s,t -> s.connectionChanged(s.copy(valveOnline = enabled), t, "Valve link", enabled) }
    fun detectorNetwork(enabled: Boolean) = change { s,t -> s.connectionChanged(s.copy(detectorOnline = enabled), t, "Detector link", enabled) }
    fun timeout(enabled: Boolean) = change { s,t ->
        s.copy(timeoutEnabled = enabled).record(t, "INFO", "Simulated timeout ${if (enabled) "enabled" else "cleared"}")
    }
    fun jam(enabled: Boolean) = change { s,t -> s.copy(jammed = enabled).record(t,"INFO","Simulated actuator fault ${if (enabled) "enabled" else "cleared"}") }
    fun countdown(minutes: Int) = change { s,t ->
        require(minutes in 1..10080)
        s.copy(countdownAt = t + minutes * 60000L).record(t,"TIMER","Countdown set for $minutes min")
    }
    fun cancelCountdown() = change { s,t -> s.copy(countdownAt = null).record(t,"TIMER","Countdown cancelled") }
    fun schedule(hour: Int, minute: Int, days: Set<Int>, zone: String, name: String = "Recurring closure", id: String? = null) = change { s,t ->
        val old = s.schedules.firstOrNull { it.id == id }
        val rule = DemoSchedule(id ?: UUID.randomUUID().toString(), hour, minute, days.toSet(), zone,
            nextOccurrence(t,hour,minute,days,zone), name.trim().take(80).ifBlank { "Recurring closure" },
            old?.enabled ?: true, old?.lastResult ?: "NONE")
        s.copy(schedules = s.schedules.filterNot { it.id == rule.id } + rule)
            .record(t, "SCHEDULE", "Schedule saved: ${rule.name}")
    }
    fun enableSchedule(id: String, enabled: Boolean) = change { s,t ->
        s.copy(schedules = s.schedules.map {
            if (it.id == id) it.copy(enabled = enabled, nextAt = nextOccurrence(t,it.hour,it.minute,it.days,it.zone)) else it
        }).record(t, "SCHEDULE", if (enabled) "Schedule enabled" else "Schedule paused")
    }
    fun removeSchedule(id: String) = change { s,t ->
        s.copy(schedules = s.schedules.filterNot { it.id == id }).record(t,"SCHEDULE","Schedule removed")
    }
}

private fun encode(s: DemoState) = JSONObject().apply {
    put("valve",s.valve); put("known",s.lastKnown); put("seen",s.lastTelemetry); put("alarm",s.alarm); put("ack",s.acknowledged)
    put("detectorOnline",s.detectorOnline); put("valveOnline",s.valveOnline); put("timeout",s.timeoutEnabled)
    put("online",s.online); put("powered",s.powered); put("jammed",s.jammed); put("movementRule",s.movementScheduleId); put("timer",s.countdownAt); put("movement",s.movementEnds)
    put("events",JSONArray().apply { s.events.forEach { put(JSONArray(listOf(it.time,it.type,it.message))) } })
    put("rules",JSONArray().apply { s.schedules.forEach { put(JSONObject().apply {
        put("name",it.name); put("enabled",it.enabled); put("result",it.lastResult); put("id",it.id); put("hour",it.hour); put("minute",it.minute); put("days",JSONArray(it.days.toList())); put("zone",it.zone); put("next",it.nextAt)
    }) } })
}

private fun decode(o: JSONObject): DemoState {
    val events = o.getJSONArray("events")
    val rules = o.getJSONArray("rules")
    return DemoState(valve=o.getString("valve"),alarm=o.getBoolean("alarm"),acknowledged=o.getBoolean("ack"),
        detectorOnline=o.optBoolean("detectorOnline",true), valveOnline=o.optBoolean("valveOnline",true), timeoutEnabled=o.optBoolean("timeout",false),
        online=o.getBoolean("online"),powered=o.getBoolean("powered"),jammed=o.getBoolean("jammed"),
        countdownAt=if(o.has("timer")) o.getLong("timer") else null,
        movementScheduleId=if(o.has("movementRule")) o.getString("movementRule") else null,
        movementEnds=if(o.has("movement")) o.getLong("movement") else null,
        lastKnown=o.getString("known"),lastTelemetry=o.getLong("seen"),
        events=List(events.length()) { i -> events.getJSONArray(i).let { DemoEvent(it.getLong(0),it.getString(1),it.getString(2)) } },
        schedules=List(rules.length()) { i -> rules.getJSONObject(i).let {
            val d = it.getJSONArray("days")
            DemoSchedule(it.getString("id"),it.getInt("hour"),it.getInt("minute"),List(d.length()) { n -> d.getInt(n) }.toSet(),it.getString("zone"),it.getLong("next"),it.optString("name","Recurring closure"),it.optBoolean("enabled",true),it.optString("result","NONE"))
        } })
}
