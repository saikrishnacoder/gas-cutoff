package com.gasguard.iot

import android.os.Bundle
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.compose.*
import androidx.navigation.NavHostController
import kotlinx.coroutines.delay
import java.time.*
import java.time.format.DateTimeFormatter

class MainActivity : ComponentActivity() {
    private var launchAction by mutableStateOf<Pair<String?,Int>>(null to 0)
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        launchAction=intent.action to (launchAction.second+1)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        launchAction=intent.action to 0
        setContent { GasGuard(this, launchAction) }
    }
}

private val dark = darkColorScheme(
    primary=Color(0xff46d8c5), onPrimary=Color(0xff002c28), secondary=Color(0xff69d8e8),
    background=Color(0xff0a111d), surface=Color(0xff131e2d), surfaceVariant=Color(0xff1c293a),
    onSurface=Color(0xfff1f5f9), onSurfaceVariant=Color(0xffbac5d4), outline=Color(0xff415168),
    error=Color(0xffffaca7)
)
private val light = lightColorScheme(primary=Color(0xff00695e), secondary=Color(0xff006978))
internal val sections = listOf("Home","Devices","Automation","History","Settings")
internal val destinations = sections + listOf("Digital twin","Valve","Detector","Countdown","Schedules","Emergency","Alerts","Analytics","Diagnostics","Safety","Architecture")
internal fun stamp(time:Long,zone:String):String = if(time<=0) "No record" else
    Instant.ofEpochMilli(time).atZone(ZoneId.of(zone)).format(DateTimeFormatter.ofPattern("dd MMM, HH:mm:ss"))

@Composable private fun GasGuard(context:Context, launchAction:Pair<String?,Int>) {
    val prefs=remember { context.getSharedPreferences("interface",Context.MODE_PRIVATE) }
    var bright by remember { mutableStateOf(prefs.getBoolean("light",false)) }
    val nav=rememberNavController()
    MaterialTheme(colorScheme=if(bright) light else dark) {
        Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background) {
            LaunchedEffect(launchAction){
                if(launchAction.second>0 && launchAction.first=="com.gasguard.iot.ALERTS" && BuildConfig.FLAVOR=="demo") nav.navigate("Alerts"){launchSingleTop=true}
                if(launchAction.second>0 && launchAction.first=="com.gasguard.iot.OPEN_ALERTS" && BuildConfig.FLAVOR=="live") nav.navigate("live"){launchSingleTop=true}
            }
            NavHost(nav,startDestination="splash") {
                composable("splash") {
                    Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally) {
                        androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(com.gasguard.iot.R.drawable.ic_gasguard),"GasGuard shield",Modifier.size(82.dp))
                        Text("GasGuard IoT",fontSize=34.sp,fontWeight=FontWeight.Bold)
                        Text("Monitor. Protect. Control.",color=MaterialTheme.colorScheme.primary)
                    }
                    LaunchedEffect(Unit) { delay(850); nav.navigate(when {
                            launchAction.first=="com.gasguard.iot.OPEN_ALERTS" && BuildConfig.FLAVOR=="live" -> "live"
                            launchAction.first=="com.gasguard.iot.ALERTS" && BuildConfig.FLAVOR=="demo" -> "Alerts"
                            prefs.getBoolean("intro",false) -> "modes"
                            else -> "intro"
                        }){popUpTo("splash"){inclusive=true}} }
                }
                composable("intro") {
                    var page by rememberSaveable { mutableIntStateOf(0) }
                    val titles=listOf("Monitor the line","Recognize an alarm","Track a shut-off")
                    val descriptions=listOf("Inspect the detector, actuator and connection at one installation.","Follow a simulated detector event through the independent leak-to-close rule.","Review the requested position, device report and event history separately.")
                    val finish={prefs.edit().putBoolean("intro",true).apply(); nav.navigate("modes"){popUpTo("intro"){inclusive=true}}}
                    Column(Modifier.fillMaxSize().padding(26.dp),verticalArrangement=Arrangement.Center) {
                        Eyebrow("GASGUARD  /  ${page+1} OF 3"); Heading(titles[page]); Text(descriptions[page])
                        Spacer(Modifier.height(28.dp))
                        Button(onClick={if(page<2) page++ else finish()}) {Text(if(page<2)"Next" else "Get started")}
                        TextButton(onClick=finish) {Text("Skip introduction")}
                    }
                }
                composable("modes") {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),verticalArrangement=Arrangement.Center) {
                        Eyebrow("GASGUARD IoT"); Heading("Choose an installation")
                        if(BuildConfig.FLAVOR=="demo") Panel("Offline demonstration") {
                            Text("Run a virtual detector and quarter-turn valve on this phone. No account is required.")
                            Button(onClick={nav.navigate("Home")}) {Text("Enter demo")}
                        }
                        Panel("Live IoT") {
                            Text("Requires the live build, a verified account and devices linked to an authorized backend.")
                            OutlinedButton(onClick={nav.navigate("live")}) {Text(if(BuildConfig.FLAVOR=="live")"Connect" else "Live setup")}
                        }
                    }
                }
                composable("live") { LiveScreen(onBack={nav.popBackStack()}) }
                destinations.forEach { screen -> composable(screen) {
                    DemoRoute(context,nav,screen,bright,{bright=it;prefs.edit().putBoolean("light",it).apply()})
                } }
            }
        }
    }
}

@Composable internal fun Heading(title:String) { Text(title,style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold,modifier=Modifier.padding(vertical=10.dp)) }
@Composable internal fun Eyebrow(text:String) { Text(text,style=MaterialTheme.typography.labelMedium,fontFamily=FontFamily.Monospace,color=MaterialTheme.colorScheme.primary) }
@Composable internal fun Panel(title:String,body:@Composable ColumnScope.()->Unit) {
    Surface(color=MaterialTheme.colorScheme.surface,shape=RoundedCornerShape(18.dp),border=BorderStroke(1.dp,MaterialTheme.colorScheme.outline.copy(alpha=.48f)),modifier=Modifier.fillMaxWidth().padding(bottom=12.dp)) {
        Column(Modifier.padding(17.dp),verticalArrangement=Arrangement.spacedBy(9.dp)) {
            Text(title,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold); body()
        }
    }
}
@Composable internal fun Reading(key:String,value:String) {
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        Text(key,Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value,Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium,fontWeight=FontWeight.Medium)
    }
}
@Composable internal fun Link(label:String,go:()->Unit) {
    OutlinedButton(onClick=go,modifier=Modifier.fillMaxWidth()) { Text(label) }
}
@Composable internal fun Toggle(label:String,on:Boolean,change:(Boolean)->Unit) {
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {Text(label,Modifier.weight(1f));Switch(on,change)}
}

@Composable private fun DemoRoute(context:Context,nav:NavHostController,screen:String,bright:Boolean,setBright:(Boolean)->Unit) {
    val engine=remember { DemoSession.engine(context) }
    val s by engine.state.collectAsState()
    val prefs=remember {context.getSharedPreferences("demo-ui",Context.MODE_PRIVATE)}
    var zone by remember {mutableStateOf(prefs.getString("zone","Asia/Kolkata")!!)}
    val go:(String)->Unit={ target-> nav.navigate(target){launchSingleTop=true} }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {while(true){now=System.currentTimeMillis();engine.tick();delay(500)}}
    DemoNotifications(context,s)
    Scaffold(containerColor=MaterialTheme.colorScheme.background,bottomBar={
        NavigationBar(windowInsets=NavigationBarDefaults.windowInsets) {
            sections.forEachIndexed { i,item -> NavigationBarItem(selected=screen==item,onClick={
                nav.navigate(item){ popUpTo("Home");launchSingleTop=true }
            },icon={Text(listOf("⌂","▣","◷","≡","⚙")[i],fontSize=21.sp)}, label={Text(item,fontSize=10.sp,maxLines=1)})}
        }
    }) { insets ->
        Column(Modifier.fillMaxSize().padding(insets).verticalScroll(rememberScrollState()).padding(horizontal=18.dp,vertical=12.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Eyebrow("GASGUARD  /  OFFLINE DEMO"); Text("Virtual training installation",style=MaterialTheme.typography.bodySmall) }
                TextButton(onClick={go("Alerts")}) {Text("Alerts")}
            }
            if(screen !in sections) TextButton(onClick={nav.popBackStack()}) {Text("‹  Back")}
            Heading(if(screen=="Home") "Pipeline overview" else screen)
            if(s.alarm && screen!="Emergency") Panel("⚠  Simulated gas leak") {
                Text(if(s.acknowledged)"Acknowledged · emergency lockout active" else "Emergency lockout active")
                Link("View emergency"){go("Emergency")}
            }
            when(screen){
                "Home" -> {
                    Panel("Training line 01") {Twin(s); Reading("System condition",condition(s)); Reading("Detector",detector(s));Reading("Valve report",s.valve); Reading("Demo connection",if(s.online)"Online" else "Offline");Reading("Leak-to-close rule","Enabled in simulator");Reading("Countdown",remaining(s.countdownAt,now));Reading("Last valve telemetry",stamp(s.lastTelemetry,zone));Link("Inspect digital twin"){go("Digital twin")}}
                    CloseControl(engine)
                    Panel("Recent activity"){EventList(s.events.sortedByDescending{it.time}.take(3),zone); Link("All events"){go("History")}}
                }
                "Digital twin","Valve" -> {
                    Panel("Motorized quarter-turn valve"){Twin(s);Reading("Device report",s.valve);Reading("Last device report",stamp(s.lastTelemetry,zone)); Reading("Commanded position",s.events.firstOrNull{it.type=="COMMAND"||it.type=="RESET"||it.type=="LOCAL"}?.let{if(it.type=="COMMAND") "Closed" else "Open (simulation)"}?:"No request");Reading("Actuator",if(s.powered)"Powered" else "Power offline"); Reading("Simulated obstruction",if(s.jammed)"Present" else "Clear");Reading("Physical confirmation","Unavailable in demo");Text("The animation illustrates valve travel. Gas flow is unmeasured.")}
                    CloseControl(engine);Link("Open scenario controls"){go("Diagnostics")}
                }
                "Detector" -> Panel("Combustible gas detector") {
                    Reading("Gas types","LPG / methane");Reading("Detector",detector(s));Reading("Alarm latch",if(s.alarm)"Active" else "Clear");Reading("Concentration","Unavailable")
                    Button(onClick={engine.leak();go("Emergency")},enabled=!s.alarm){Text("Simulate leak")}
                    EventList(s.events.filter{it.type in setOf("CRITICAL","ACK") || it.message.contains("leak",true)}.sortedByDescending{it.time}.take(8),zone)
                }
                "Devices" -> DeviceCards(prefs,s,go)
                "Automation" -> {
                    Panel("Leak-to-close rule"){Text("A simulated leak requests closure automatically. Loss of actuator power, connection or movement can leave closure unverified."); Reading("Current valve report",s.valve); Reading("Schedules",s.schedules.size.toString());Reading("Countdown",remaining(s.countdownAt,now))}
                    Link("Countdown"){go("Countdown")};Link("Recurring schedules"){go("Schedules")};Link("Automation event log"){go("History")}
                }
                "Countdown" -> TimerScreen(engine,s,now,zone)
                "Schedules" -> ScheduleScreen(engine,s,zone)
                "Emergency" -> {
                    Panel(if(s.alarm)"⚠  Simulated gas leak" else "No active simulated alarm"){
                        Reading("Detector",detector(s));Reading("Valve report",s.valve);Reading("Physical confirmation","Unavailable")
                        Text("For a real alarm, leave the affected area, avoid ignition sources and contact the gas supplier or emergency services from a safe location.")
                        if(s.alarm) Button(onClick={engine.acknowledge()},enabled=!s.acknowledged){Text(if(s.acknowledged)"Acknowledged" else "Acknowledge alert")}
                    };CloseControl(engine)
                }
                "Alerts","History" -> LogScreen(context,s,screen=="Alerts",zone)
                "Analytics" -> DemoReports(s)
                "Diagnostics" -> Diagnostics(engine,s,go)
                "Safety" -> Safety()
                "Architecture" -> Architecture()
                "Settings" -> {
                    Panel("Operator preferences"){Reading("Session","Guest · offline demo"); Toggle("Light theme",bright,setBright); ZoneSetting(zone){zone=it;prefs.edit().putString("zone",it).apply()};NotificationPreference(context)}
                    listOf("Diagnostics","Analytics","Safety","Architecture").forEach{Link(it){go(it)}}
                    Link("Choose operating mode"){nav.popBackStack("modes",false)}
                    Text("GasGuard IoT 1.0.0 · Demo records stay on this device until exported.",style=MaterialTheme.typography.bodySmall)
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

private object DemoSession {
    private var instance:Engine?=null
    fun engine(context:Context):Engine=instance?:Engine(context.applicationContext).also{instance=it}
}
internal fun condition(s:DemoState)=when{ s.alarm->"Emergency lockout"; !s.online||!s.powered->"System offline"; s.jammed->"Actuator fault";s.valve=="CLOSED"->"Valve closed";else->"Monitoring active" }
internal fun detector(s:DemoState)=when{!s.detectorAvailable->"Offline";s.alarm->"Alarm";else->"No alarm detected"}
internal fun remaining(at:Long?,now:Long):String {
    if(at==null) return "Inactive"
    val seconds=((at-now+999)/1000).coerceAtLeast(0)
    return "%d:%02d".format(seconds/60,seconds%60)
}
@Composable private fun CloseControl(engine:Engine) {
    var confirm by rememberSaveable {mutableStateOf(false)}
    Button(onClick={confirm=true},colors=ButtonDefaults.buttonColors(containerColor=Color(0xffa51c20),contentColor=Color.White),modifier=Modifier.fillMaxWidth().padding(bottom=12.dp)){Text("Request emergency shut-off")}
    if(confirm) AlertDialog(onDismissRequest={confirm=false},title={Text("Close the simulated valve?")},text={Text("The demo records a closure request and tracks the actuator report.")},confirmButton={TextButton(onClick={confirm=false;engine.close()}){Text("Request closure")}},dismissButton={TextButton(onClick={confirm=false}){Text("Cancel")}})
}
