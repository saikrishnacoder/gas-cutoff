package com.gasguard.iot

import android.content.SharedPreferences
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.ZoneId
import kotlin.math.*

@Composable internal fun Twin(s:DemoState) {
    val paper=MaterialTheme.colorScheme.background
    val steel=MaterialTheme.colorScheme.onSurfaceVariant
    val cyan=MaterialTheme.colorScheme.primary
    val alert=MaterialTheme.colorScheme.error
    val valid=s.valve in setOf("OPEN","CLOSED","CLOSING")
    var frame by remember {mutableLongStateOf(System.currentTimeMillis())}
    LaunchedEffect(s.movementEnds) {
        while(s.movementEnds!=null && frame<=s.movementEnds!!){frame=System.currentTimeMillis();kotlinx.coroutines.delay(50)}
    }
    val position=when(s.valve){
        "OPEN"->0f;"CLOSED"->1f;"CLOSING"->(1f-((s.movementEnds?:frame)-frame)/6000f).coerceIn(0f,1f);else->0f
    }
    Canvas(Modifier.fillMaxWidth().height(150.dp).background(paper,RoundedCornerShape(12.dp)).semantics{contentDescription="Simulated valve ${s.valve.lowercase()}. Digital twin, unmeasured gas flow."}){
        val w=size.width; val h=size.height
        val stroke=(w*.013f).coerceIn(3f,10f)
        val cx=w*.55f;val cy=h*.67f
        for(i in 1..15) drawLine(steel.copy(alpha=.09f),Offset(w*i/16,0f),Offset(w*i/16,h),1f)
        for(i in 1..5) drawLine(steel.copy(alpha=.09f),Offset(0f,h*i/6),Offset(w,h*i/6),1f)
        drawLine(steel,Offset(w*.045f,cy),Offset(w*.95f,cy),stroke*3.4f)
        drawLine(paper,Offset(w*.045f,cy),Offset(w*.95f,cy),stroke*1.7f)
        for(x in listOf(.15f,.37f,.72f,.89f))drawRoundRect(steel,Offset(x*w,cy-stroke*2.5f),Size(stroke,stroke*5),CornerRadius(2f))
        drawCircle(paper,h*.135f,Offset(cx,cy));drawCircle(steel,h*.135f,Offset(cx,cy),style=Stroke(stroke))
        val alarmColor=if(s.alarm)alert else cyan
        drawRoundRect(steel,Offset(w*.12f,h*.16f),Size(w*.15f,h*.22f),CornerRadius(8f),style=Stroke(stroke*.5f))
        drawCircle(alarmColor,stroke*.6f,Offset(w*.16f,h*.27f))
        for(i in 0..2)drawLine(steel,Offset(w*(.19f+i*.018f),h*.22f),Offset(w*(.19f+i*.018f),h*.32f),stroke*.35f)
        drawLine(steel,Offset(w*.195f,h*.38f),Offset(w*.195f,cy),stroke*.45f)
        drawRoundRect(cyan.copy(alpha=.26f),Offset(cx-w*.095f,h*.15f),Size(w*.19f,h*.19f),CornerRadius(8f))
        drawLine(steel,Offset(cx,h*.34f),Offset(cx,cy-h*.13f),stroke*.6f)
        if(valid)rotate(-90f*position,Offset(cx,cy)){drawLine(cyan,Offset(cx,cy),Offset(cx+w*.13f,cy),stroke*1.3f,StrokeCap.Round)}
        else drawCircle(alert,stroke,Offset(cx,cy))
    }
    Text(when(s.valve){"OPEN"->"0° · simulated open position";"CLOSED"->"90° · simulated closed position";"CLOSING"->"Closing · illustrative movement";else->"Position unavailable"},style=MaterialTheme.typography.labelMedium)
}

@Composable internal fun DeviceCards(prefs:SharedPreferences,s:DemoState,go:(String)->Unit) {
    listOf("Detector","Valve").forEach{device->
        var name by rememberSaveable(device){mutableStateOf(prefs.getString(device,device)!!)}
        var room by rememberSaveable(device){mutableStateOf(prefs.getString(device+"room","Training line 01")!!)}
        var edit by rememberSaveable(device){mutableStateOf(false)}
        Panel(name){
            Reading("Location",room); Reading("Demo device",if(device=="Detector")detector(s) else s.valve)
            Reading("Capability",if(device=="Detector")"Alarm flag" else "Close request and position report")
            Link("Inspect ${device.lowercase()}"){go(device)};TextButton(onClick={edit=true}){Text("Edit name and room")}
        }
        if(edit){
            var n by remember{mutableStateOf(name)};var r by remember{mutableStateOf(room)}
            AlertDialog(onDismissRequest={edit=false},title={Text("Edit demo device")},text={Column{
                OutlinedTextField(n,{n=it.take(50)},label={Text("Name")},singleLine=true)
                OutlinedTextField(r,{r=it.take(60)},label={Text("Room")},singleLine=true)
            }},confirmButton={TextButton(enabled=n.isNotBlank()&&r.isNotBlank(),onClick={name=n.trim();room=r.trim();prefs.edit().putString(device,name).putString(device+"room",room).apply();edit=false}){Text("Save")}},dismissButton={TextButton(onClick={edit=false}){Text("Cancel")}})
        }
    }
}
@Composable internal fun TimerScreen(e:Engine,s:DemoState,now:Long,zone:String){
    var value by rememberSaveable {mutableStateOf("5")}
    Panel("Close after a delay"){
        Reading("Remaining",remaining(s.countdownAt,now));s.countdownAt?.let{Reading("Due",stamp(it,zone))}
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(5.dp)){
            listOf(5,10,15,30,60).forEach{FilterChip(selected=value==it.toString(),onClick={value=it.toString()},label={Text("$it min")})}
        }
        OutlinedTextField(value,{value=it.take(5)},label={Text("Minutes (1–10,080)")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),singleLine=true)
        val minutes=value.toIntOrNull()
        Button(onClick={minutes?.let{e.countdown(it)}},enabled=minutes!=null && minutes in 1..10080){Text(if(s.countdownAt==null)"Start countdown" else "Replace countdown")}
        if(s.countdownAt!=null)TextButton(onClick={e.cancelCountdown()}){Text("Cancel countdown")}
        Text("Demo timing is evaluated while the simulator runs. Overdue operations are recorded on return.",style=MaterialTheme.typography.bodySmall)
    }
}
@Composable internal fun ScheduleScreen(e:Engine,s:DemoState,defaultZone:String){
    var hour by rememberSaveable{mutableStateOf("23")};var minute by rememberSaveable{mutableStateOf("00")}
    var days by rememberSaveable{mutableIntStateOf(127)};var zone by rememberSaveable{mutableStateOf(defaultZone)}
    val labels=listOf("Mon","Tue","Wed","Thu","Fri","Sat","Sun")
    var name by rememberSaveable{mutableStateOf("Daily closure")}
    var editing by rememberSaveable{mutableStateOf<String?>(null)}
    Panel(if(editing==null)"New recurring closure" else "Edit recurring closure"){
        OutlinedTextField(name,{name=it.take(60)},label={Text("Schedule name")},singleLine=true)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            OutlinedTextField(hour,{hour=it.take(2)},Modifier.weight(1f),label={Text("Hour (24h)")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))
            OutlinedTextField(minute,{minute=it.take(2)},Modifier.weight(1f),label={Text("Minute")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))
        }
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(5.dp)){
            labels.forEachIndexed{i,label->val bit=1 shl i;FilterChip(days and bit!=0,{days=days xor bit},label={Text(label)})}
        }
        ZoneSetting(zone){zone=it}
        val h=hour.toIntOrNull();val m=minute.toIntOrNull()
        Button(enabled=h!=null && h in 0..23 && m!=null && m in 0..59 && days!=0 && name.isNotBlank(),onClick={
            if(h!=null && m!=null)e.schedule(h,m,(1..7).filter{days and (1 shl (it-1))!=0}.toSet(),zone,name.trim(),editing)
            editing=null
        }){Text("Save recurring closure")}
    }
    if(s.schedules.isEmpty())Text("No recurring closures configured.")
    s.schedules.forEach{rule->Panel(rule.name){
        Reading("Local time","%02d:%02d".format(rule.hour,rule.minute));Toggle("Enabled",rule.enabled){e.enableSchedule(rule.id,it)};Reading("Last execution",rule.lastResult)
        Text(rule.days.sorted().joinToString(" "){labels[it-1]}); Reading("Time zone",rule.zone);Reading("Next execution",if(rule.enabled)stamp(rule.nextAt,rule.zone) else "Paused")
        TextButton(onClick={editing=rule.id;name=rule.name;hour=rule.hour.toString();minute="%02d".format(rule.minute);days=rule.days.fold(0){bits,day->bits or (1 shl (day-1))};zone=rule.zone}){Text("Edit schedule")}
        TextButton(onClick={if(editing==rule.id)editing=null;e.removeSchedule(rule.id)}){Text("Remove schedule")}
    }}
}
@Composable internal fun ZoneSetting(current:String,apply:(String)->Unit){
    var value by rememberSaveable(current){mutableStateOf(current)}
    val valid=remember(value){value in ZoneId.getAvailableZoneIds() || value=="UTC"}
    OutlinedTextField(value,{value=it},label={Text("Time zone")},isError=!valid,singleLine=true)
    if(value!=current)TextButton(onClick={apply(value)},enabled=valid){Text("Apply time zone")}
}
@Composable internal fun Diagnostics(e:Engine,s:DemoState,go:(String)->Unit){
    var reset by rememberSaveable{mutableStateOf(false)}
    Panel("Simulated failure inputs"){
        Toggle("Cloud connection",s.online,e::network);Toggle("Power supply",s.powered,e::power)
        Toggle("Detector network",s.detectorOnline,e::detectorNetwork);Toggle("Valve network",s.valveOnline,e::valveNetwork)
        Toggle("Jam actuator",s.jammed,e::jam);Toggle("Command timeout",s.timeoutEnabled,e::timeout)
        Button(onClick={e.leak();go("Emergency")},enabled=!s.alarm && s.powered){Text("Simulate gas leak")}
        OutlinedButton(onClick={e.reopenOnSite()},enabled=!s.alarm && s.valve=="CLOSED"){Text("Simulate on-site reopening")}
    }
    Panel("Demonstration recovery"){
        Reading("Backend / Tuya","Disconnected in demo");Reading("Last valve report",s.lastKnown)
        Text("Reset restores the virtual installation and removes active timers and schedules. Recorded events remain available.")
        OutlinedButton(onClick={reset=true}){Text("Reset demonstration")}
    }
    if(reset)AlertDialog(onDismissRequest={reset=false},title={Text("Reset demonstration?")},text={Text("Return the virtual valve and detector to their starting conditions.")},confirmButton={TextButton(onClick={reset=false;e.reset()}){Text("Reset")}},dismissButton={TextButton(onClick={reset=false}){Text("Cancel")}})
}
@Composable internal fun Safety(){
    Panel("Gas alarm response"){Text("Leave the affected area. Avoid ignition sources. Contact emergency services or the gas supplier from a safe location. Arrange qualified on-site verification before restoring service.")}
    Panel("Unverified closure"){Text("A cloud acknowledgement only records acceptance of a request. If the device is offline, jammed or without power, physical position can be unknown. The external limit switch and local LEDs are independently wired.")}
    Panel("Classroom demonstration"){Text("Use software scenarios or the detector manufacturer’s approved test procedure. The report’s PVC assembly is a non-pressurized demonstration model. Live installations require qualified personnel and certified components.")}
}
@Composable internal fun Architecture(){
    Panel("Hardware and supervisory layers"){
        listOf("Field" to "Combustible-gas detector and 12 V DC actuator on a quarter-turn valve","Network" to "2.4 GHz Wi-Fi router and internet connection","Automation" to "Tuya / Smart Life leak-to-close rule","Backend" to "Authorized device access, command tracking and event storage","Supervision" to "GasGuard Android interface").forEach{Reading(it.first,it.second)}
    }
    Panel("Position feedback"){Text("The SPDT roller switch drives red and green LEDs from a separate 9 V supply. Its indication is read locally. A device-reported position and a physical inspection are separate observations.")}
    Panel("BMS scope"){Text("The prototype demonstrates utility supervision. Metered consumption and commercial building-protocol integration require additional equipment and commissioning.")}
}
