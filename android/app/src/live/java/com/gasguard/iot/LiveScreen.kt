package com.gasguard.iot

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import android.app.Activity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

internal fun Exception.userMessage(): String = when (this) {
    is CancellationException -> throw this
    is VerificationRequired -> "Verify your email first. You can request another verification email below."
    is ApiFailure -> when (status) {
        400 -> "The service rejected the request. Check your sign-in details or site configuration."
        401 -> "Your session is no longer authorized. Sign in again."
        403 -> "Your site account does not have permission for this operation."
        429 -> "Too many requests. Wait before trying again."
        else -> "Service unavailable (HTTP $status)."
    }
    else -> "Cannot reach the service or interpret its response."
}

internal fun JSONObject.field(key: String) = if (isNull(key)) "Unavailable" else get(key).toString()

@Composable
fun LiveScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val origin = stringResource(R.string.gasguard_backend_origin)
    val publicKey = stringResource(R.string.gasguard_firebase_web_key)
    val client = remember(origin, publicKey) { runCatching { LiveApi(origin, publicKey) }.getOrNull() }
    var token by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("GasGuard  /  Live site", style = MaterialTheme.typography.labelLarge)
        if (client == null) {
            Text("Site configuration required", style = MaterialTheme.typography.headlineMedium)
            Text("The site administrator must configure the backend HTTPS origin and Firebase project in the live build before installation.")
        } else if (token.isEmpty()) {
            SignIn(client) { token = it }
        } else {
            key(token) {
                LivePushBinding(client, token)
                SiteView(client, token) { PushSession.clear(context); token = "" }
            }
        }
        TextButton(onClick = { PushSession.clear(context); onBack() }) { Text("Leave live monitoring") }
    }
}

@Composable
private fun SignIn(client: LiveApi, onToken: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    Text("Site sign-in", style = MaterialTheme.typography.headlineMedium)
    OutlinedTextField(email, { email = it }, label = { Text("Site email") }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
    OutlinedTextField(password, { password = it }, label = { Text("Password") }, singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
    Button(enabled = !busy && email.isNotBlank() && password.isNotEmpty(), onClick = {
        busy = true
        scope.launch {
            try { onToken(client.signIn(email.trim(), password)) }
            catch (error: Exception) { message = error.userMessage() }
            finally { password = ""; busy = false }
        }
    }) { Text(if (busy) "Signing in…" else "Sign in") }
    for (action in listOf("Create account", "Send verification email", "Reset password")) {
        TextButton(enabled = !busy && email.isNotBlank() && (action == "Reset password" || password.isNotEmpty()), onClick = {
            busy = true
            scope.launch {
                try {
                    when (action) {
                        "Reset password" -> {
                            client.resetPassword(email.trim())
                            message = "Check your email for password reset instructions."
                        }
                        else -> {
                            client.verifyEmail(email.trim(), password, create = action == "Create account")
                            message = "Check your email for verification. Site assignments come from your administrator."
                        }
                    }
                } catch (e: Exception) { message = e.userMessage() }
                finally { busy = false; password = "" }
            }
        }) { Text(action) }
    }
    if (message.isNotEmpty()) Text(message)
}

@Composable
private fun SiteView(client: LiveApi, token: String, signOut: () -> Unit) {
    var selected by remember { mutableStateOf<JSONObject?>(null) }
    var devices by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var events by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var revision by remember { mutableIntStateOf(0) }
    val activity = LocalContext.current as? Activity
    var tools by remember { mutableStateOf(activity?.intent?.action == "com.gasguard.iot.OPEN_ALERTS") }
    var history by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    LaunchedEffect(revision, history, selected, tools) {
        if (selected != null || tools) return@LaunchedEffect
        do {
            try {
                if (history) events = client.events(token) else devices = client.devices(token)
                message = if ((history && events.isEmpty()) || (!history && devices.isEmpty()))
                    "No records available for this account." else ""
            } catch (error: Exception) {
                message = error.userMessage()
                if (error is ApiFailure && error.status == 401) { signOut(); return@LaunchedEffect }
            }
            delay(15000)
        } while (true)
    }
    val device = selected
    if (tools) {
        SiteTools(client, token, devices)
        TextButton(onClick = { tools = false }) { Text("Return to devices") }
    } else if (device != null) {
        key(device) { DeviceView(client, token, device, signOut) }
        TextButton(onClick = { selected = null }) { Text("Back to devices") }
    } else {
        Text(if (history) "Event history" else "Assigned devices", style = MaterialTheme.typography.headlineMedium)
        Row {
            TextButton(onClick = { history = !history }) { Text(if (history) "Devices" else "Event history") }
            TextButton(onClick = { revision++ }) { Text("Refresh") }
        }
        OutlinedButton(onClick = { tools = true }) { Text("Site operations and alerts") }
        if (message.isNotEmpty()) Text(message)
        if (history) {
            val clock = remember { DateTimeFormatter.ofPattern("dd MMM HH:mm:ss z").withZone(ZoneId.systemDefault()) }
            events.forEach {
                val stamp = it.optLong("stamp", -1)
                Text(if (stamp >= 0) clock.format(Instant.ofEpochSecond(stamp)) else "Time unavailable",
                    style = MaterialTheme.typography.labelMedium)
                Text("${it.field("severity")} · ${it.field("detail")}")
                HorizontalDivider()
            }
        } else devices.forEach { item ->
            OutlinedButton(onClick = { selected = item }, modifier = Modifier.fillMaxWidth()) {
                Text("${item.field("name")} · ${item.field("kind")}")
            }
        }
    }
    TextButton(onClick = signOut) { Text("Sign out") }
}

@Composable
private fun DeviceView(client: LiveApi, token: String, device: JSONObject, signOut: () -> Unit) {
    val id = device.getString("id")
    val valve = device.optString("kind").equals("valve", ignoreCase = true)
    val scope = rememberCoroutineScope()
    var sample by remember { mutableStateOf<JSONObject?>(null) }
    var error by remember { mutableStateOf("") }
    var request by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var key by remember { mutableStateOf<String?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    LaunchedEffect(id, revision) {
        do {
            try { sample = client.status(token, id); error = "" }
            catch (e: Exception) {
                error = e.userMessage()
                if (e is ApiFailure && e.status == 401) { signOut(); return@LaunchedEffect }
            }
            delay(15000)
        } while (true)
    }
    Text(device.field("name"), style = MaterialTheme.typography.headlineMedium)
    val status = sample
    Text(when {
        error.isNotBlank() -> "Telemetry unavailable · $error"
        status == null -> "Retrieving telemetry…"
        status.isNull("online") -> "Device connectivity unknown"
        status.optBoolean("online") -> "Device reported online"
        else -> "Device reported offline"
    })
    status?.let {
        Text("Last cloud poll  ${it.field("observed_at")}")
        Text("Last reported value  ${it.field("reported_value")}")
        if (!valve) Text("Reported gas alarm  ${it.field("gas_alarm")}")
    }
    if (valve) {
        Text("Physical position unverified. The independent LED circuit is visible only on site.")
        Button(onClick = { confirm = true }, enabled = !busy && error.isBlank() && status?.optBoolean("online") == true) {
            Text(if (busy) "Request in progress…" else "Request valve closure")
        }
    }
    if (request.isNotEmpty()) Text(request)
    TextButton(onClick = { revision++ }) { Text("Refresh telemetry") }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text("Request live closure?") },
        text = { Text("Send a close-only request for ${device.field("name")} ($id). Verify isolation on site.") },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
        confirmButton = {
            Button(onClick = {
                confirm = false
                busy = true
                val commandKey = key ?: UUID.randomUUID().toString().also { key = it }
                scope.launch {
                    try {
                        val result = client.close(token, id, commandKey)
                        request = "Command ${result.field("state")} · ${result.field("id")}. Physical closure unverified."
                        key = null
                        revision++
                    } catch (e: Exception) {
                        request = "Command outcome unverified. ${e.userMessage()}"
                        if (e is ApiFailure && e.status == 401) signOut()
                    } finally { busy = false }
                }
            }) { Text("Send close request") }
        })
}
