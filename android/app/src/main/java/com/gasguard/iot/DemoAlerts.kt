package com.gasguard.iot

import android.Manifest
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.util.UUID

private fun key(e:DemoEvent)=UUID.nameUUIDFromBytes("${e.time}|${e.type}|${e.message}".toByteArray()).toString()
private fun severity(e:DemoEvent)=when(e.type){
    "CRITICAL"->"Critical";"FAILED","TIMEOUT","WARNING","MISSED"->"Warning";else->"Information"
}
private fun channel(e:DemoEvent)=when(e.type){
    "CRITICAL"->"gas_alarm";"CLOSED","COMMAND"->"closure";"FAILED","TIMEOUT"->"unverified"
    "WARNING"->"offline";"MISSED","TIMER","SCHEDULE"->"schedule";else->"general"
}
@Composable internal fun EventList(events:List<DemoEvent>,zone:String) {
    if(events.isEmpty())Text("No events recorded.",style=MaterialTheme.typography.bodySmall)
    events.forEach{e->
        Eyebrow("${stamp(e.time,zone)} · ${e.type}")
        Text(e.message,style=MaterialTheme.typography.bodyMedium);HorizontalDivider()
    }
}
@Composable internal fun LogScreen(context:Context,s:DemoState,alerts:Boolean,zone:String){
    val prefs=remember{context.getSharedPreferences("demo-read",Context.MODE_PRIVATE)}
    var read by remember {mutableStateOf(prefs.getStringSet("ids",emptySet())?.toSet()?:emptySet())}
    var filter by rememberSaveable{mutableStateOf("All")};var period by rememberSaveable{mutableIntStateOf(0)}
    var search by rememberSaveable{mutableStateOf("")};var selected by remember{mutableStateOf<DemoEvent?>(null)}
    var page by rememberSaveable{mutableIntStateOf(0)}
    val filtered=s.events.filter{ e->
        (filter=="All"||severity(e)==filter)&&(period==0||e.time>=System.currentTimeMillis()-period*86400000L)&&
            (e.type.contains(search,true)||e.message.contains(search,true))
    }
    var status by remember {mutableStateOf("")}
    val save=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")){uri->
        if(uri!=null)status=runCatching{
            requireNotNull(context.contentResolver.openOutputStream(uri)).bufferedWriter().use{out->
                out.appendLine("event_id,epoch_ms,severity,type,message")
                filtered.forEach{e->out.appendLine(listOf(key(e),e.time.toString(),severity(e),e.type,e.message).joinToString(","){v->"\""+v.replace("\"","\"\"")+"\""})}
            }; "Exported ${filtered.size} events."
        }.getOrElse{"Export failed. Choose a writable destination."}
    }
    Panel(if(alerts)"Notification centre" else "Recorded events"){
        if(alerts)Reading("Unread",s.events.count{key(it) !in read}.toString())
        OutlinedTextField(search,{search=it;page=0},label={Text("Search events")},singleLine=true)
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
            listOf("All","Critical","Warning","Information").forEach{FilterChip(filter==it,{filter=it;page=0},{Text(it)})}
        }
        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
            listOf(0,1,7,30).forEach{d->FilterChip(period==d,{period=d;page=0},{Text(if(d==0)"All time" else "${d}d")})}
        }
        if(!alerts)TextButton(onClick={save.launch("GasGuard-demo-events.csv")}){Text("Export filtered CSV")}
        if(status.isNotBlank())Text(status)
        if(filtered.isEmpty())Text("No matching events.")
    }
    val from=page.coerceIn(0,((filtered.size-1)/20).coerceAtLeast(0))*20
    filtered.drop(from).take(20).forEach{e->
        Panel("${e.type} · ${stamp(e.time,zone)}"){
            Text(e.message);TextButton(onClick={selected=e;if(alerts){read=(read+key(e)).intersect(s.events.map(::key).toSet());prefs.edit().putStringSet("ids",read).apply()}}){Text(if(alerts && key(e) !in read)"Read notification" else "Details")}
        }
    }
    if(filtered.size>20)Row{
        TextButton(enabled=from>0,onClick={page--}){Text("Previous")};TextButton(enabled=from+20<filtered.size,onClick={page++}){Text("Next")}
    }
    selected?.let{e->AlertDialog(onDismissRequest={selected=null},title={Text(e.type)},text={Column{Reading("Severity",severity(e));Reading("Timestamp",stamp(e.time,zone));Text(e.message);Text("Event ID ${key(e)}",style=MaterialTheme.typography.bodySmall)}},confirmButton={TextButton(onClick={selected=null}){Text("Done")}})}
}
@Composable internal fun NotificationPreference(context:Context){
    val prefs=remember{context.getSharedPreferences("demo-notices",Context.MODE_PRIVATE)}
    var enabled by remember{mutableStateOf(prefs.getBoolean("enabled",false))}
    val request=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){granted->enabled=granted;prefs.edit().putBoolean("enabled",granted).apply()}
    Toggle("Demo phone notifications",enabled){on->
        if(on && Build.VERSION.SDK_INT>=33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
            request.launch(Manifest.permission.POST_NOTIFICATIONS)
        else{enabled=on;prefs.edit().putBoolean("enabled",on).apply()}
    }
}
@Composable internal fun DemoNotifications(context:Context,s:DemoState){
    LaunchedEffect(s.events.firstOrNull()){
        val prefs=context.getSharedPreferences("demo-notices",Context.MODE_PRIVATE)
        val marker=prefs.getString("last",null)
        val latest=s.events.firstOrNull()?:return@LaunchedEffect
        if(key(latest)==marker)return@LaunchedEffect
        val fresh=s.events.takeWhile{key(it)!=marker}.take(8).reversed()
        prefs.edit().putString("last",key(latest)).apply()
        if(!prefs.getBoolean("enabled",false))return@LaunchedEffect
        if(Build.VERSION.SDK_INT>=33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return@LaunchedEffect
        val manager=context.getSystemService(NotificationManager::class.java) ?: return@LaunchedEffect
        fresh.forEach{e->
            val id=channel(e)
            val label=mapOf("gas_alarm" to "Gas alarms","closure" to "Valve closure","unverified" to "Unverified closure","offline" to "Device availability","schedule" to "Scheduled operations","general" to "General activity").getValue(id)
            manager.createNotificationChannel(NotificationChannel(id,"Demo · $label",if(e.type=="CRITICAL")NotificationManager.IMPORTANCE_HIGH else NotificationManager.IMPORTANCE_DEFAULT))
            val intent=Intent(context,MainActivity::class.java).apply { action="com.gasguard.iot.ALERTS"; flags=Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP }
            val tap=PendingIntent.getActivity(context,1,intent,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val n=Notification.Builder(context,id).setSmallIcon(R.drawable.ic_gasguard).setContentTitle("GasGuard demo · $label").setContentText(e.message).setContentIntent(tap).setAutoCancel(true).build()
            manager.notify(key(e).hashCode(),n)
        }
    }
}
