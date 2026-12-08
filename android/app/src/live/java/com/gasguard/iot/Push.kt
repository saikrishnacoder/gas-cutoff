package com.gasguard.iot

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.security.MessageDigest

internal object PushSession {
    val revision = MutableStateFlow(0)
    var status by mutableStateOf("")
    private fun prefs(c: Context) = c.getSharedPreferences("live_push", Context.MODE_PRIVATE)
    fun active(c: Context) = prefs(c).getString("recipient", null)
    fun enable(c: Context, recipient: String) {
        prefs(c).edit().putString("recipient", recipient).apply()
        revision.value++
    }
    fun clear(c: Context) {
        prefs(c).edit().remove("recipient").apply()
        c.getSystemService(NotificationManager::class.java)?.cancelAll()
        status = ""
        revision.value++
    }
    fun recipient(idToken: String): String? = runCatching {
        val payload = Base64.decode(idToken.split('.')[1], Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val uid = JSONObject(String(payload, Charsets.UTF_8)).getString("sub")
        MessageDigest.getInstance("SHA-256").digest(uid.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }.getOrNull()
}

private fun pushAllowed(c: Context) = Build.VERSION.SDK_INT < 33 ||
    c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

@Composable
internal fun LivePushBinding(client: LiveApi, token: String) {
    val context = LocalContext.current.applicationContext
    val version by PushSession.revision.collectAsState()
    val recipient = remember(token) { PushSession.recipient(token) }
    var tokenResult by remember(version,token) { mutableStateOf<String?>(null) }
    LaunchedEffect(version,token) {
        val active = PushSession.active(context) ?: return@LaunchedEffect
        if (active != recipient) { PushSession.clear(context); return@LaunchedEffect }
        if (!pushAllowed(context)) { PushSession.status="Android notifications are disabled."; return@LaunchedEffect }
        if (FirebaseApp.initializeApp(context) == null) {
            PushSession.status="Site push configuration is missing."; return@LaunchedEffect
        }
        FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
            if (task.isSuccessful) tokenResult = task.result
            else PushSession.status="Could not obtain a messaging token. Retry when connected."
        }
    }
    LaunchedEffect(tokenResult,token,version) {
        val installation = tokenResult ?: return@LaunchedEffect
        while (PushSession.active(context) == recipient && recipient != null) {
            try {
                client.register(token,installation)
                PushSession.status="This phone is registered for site alerts."
                break
            } catch (e: CancellationException) { throw e }
            catch (e: ApiFailure) {
                PushSession.status=e.userMessage()
                if (e.status in 400..499 && e.status != 429) break
            } catch (e: Exception) { PushSession.status="Push registration pending. Retrying when connected." }
            delay(60000)
        }
    }
}

@Composable
internal fun PushPreferences(client: LiveApi, token: String) {
    val context = LocalContext.current
    val version by PushSession.revision.collectAsState()
    val recipient = remember(token) { PushSession.recipient(token) }
    val enabled = remember(version,recipient) { recipient != null && PushSession.active(context) == recipient }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted && recipient != null) PushSession.enable(context,recipient)
        else PushSession.status="Android notification permission is required for site alerts."
    }
    OutlinedButton(onClick={
        if (enabled) PushSession.clear(context)
        else if (!pushAllowed(context) && Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        else if (recipient != null) PushSession.enable(context,recipient)
    }) { Text(if (enabled) "Disable site alerts on this phone" else "Enable site alerts on this phone") }
    if (PushSession.status.isNotEmpty()) Text(PushSession.status)
}

class GasGuardMessages : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        super.onNewToken(token)
        PushSession.revision.value++
    }
    override fun onMessageReceived(message: RemoteMessage) {
        val active = PushSession.active(this) ?: return
        if (message.data["recipient"] != active || !pushAllowed(this)) return
        val event = message.data["event_id"] ?: return
        val kind = message.data["kind"].orEmpty()
        val critical = message.data["severity"] == "CRITICAL"
        val channel = when {
            kind == "GAS_ALARM" -> "Gas leak alerts"
            kind == "CLOSE_FAILED" -> "Failed closure"
            kind == "CLOSE_UNVERIFIED" -> "Unconfirmed closure"
            kind.startsWith("CLOSE_") -> "Emergency closure"
            kind.startsWith("SCHEDULE_") -> "Schedule execution"
            kind == "CONNECTIVITY" -> "Device connectivity"
            kind == "SENSOR_FAULT" -> "Sensor faults"
            kind == "ACTUATOR_FAULT" -> "Actuator faults"
            else -> "Site events"
        }
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(NotificationChannel(channel,channel,
            if (critical) NotificationManager.IMPORTANCE_HIGH else NotificationManager.IMPORTANCE_DEFAULT))
        val launch = Intent(this,MainActivity::class.java).setAction("com.gasguard.iot.OPEN_ALERTS")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val open = PendingIntent.getActivity(this,0,launch,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notice = Notification.Builder(this,channel).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("GasGuard IoT").setContentText("An installation alert is available.")
            .setContentIntent(open).setAutoCancel(true).setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE).build()
        manager.notify(event,1,notice)
    }
}
