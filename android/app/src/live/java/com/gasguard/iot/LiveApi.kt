package com.gasguard.iot

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URI
import java.net.URL
import javax.net.ssl.HttpsURLConnection

internal class VerificationRequired : IOException()
internal class ApiFailure(val status: Int) : IOException("Service returned HTTP $status")

internal class LiveApi(origin: String, private val webKey: String) {
    private val backend = URI(origin.trimEnd('/')).also {
        require(it.scheme == "https" && !it.host.isNullOrBlank() && it.userInfo == null &&
            it.query == null && it.fragment == null && it.path.isNullOrEmpty())
        require(webKey.isNotBlank())
    }

    suspend fun signIn(email: String, password: String): String {
        val body = JSONObject().put("email", email).put("password", password).put("returnSecureToken", true)
        val result = request(URL("https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=" + Uri.encode(webKey)), body)
        val token = JSONObject(result).getString("idToken")
        val account = identity("lookup", JSONObject().put("idToken", token))
            .getJSONArray("users").getJSONObject(0)
        if (!account.optBoolean("emailVerified")) throw VerificationRequired()
        return token
    }

    private suspend fun identity(action: String, body: JSONObject): JSONObject =
        JSONObject(request(URL("https://identitytoolkit.googleapis.com/v1/accounts:$action?key=" + Uri.encode(webKey)), body))

    suspend fun resetPassword(email: String) {
        identity("sendOobCode", JSONObject().put("requestType", "PASSWORD_RESET").put("email", email))
    }

    suspend fun verifyEmail(email: String, password: String, create: Boolean) {
        val session = identity(if (create) "signUp" else "signInWithPassword",
            JSONObject().put("email", email).put("password", password).put("returnSecureToken", true))
        identity("sendOobCode", JSONObject().put("requestType", "VERIFY_EMAIL").put("idToken", session.getString("idToken")))
    }

    suspend fun devices(token: String) = array("/api/v1/devices", token)
    suspend fun events(token: String) = array("/api/v1/events?limit=50", token)
    suspend fun notices(token: String) = array("/api/v1/notifications", token)
    suspend fun schedules(token: String) = array("/api/v1/schedules", token)
    suspend fun summary(token: String, resource: String) = JSONObject(request(backend.resolve("/api/v1/$resource").toURL(), token = token))
    suspend fun acknowledge(token: String, id: String) = request(backend.resolve("/api/v1/notifications/${Uri.encode(id)}/acknowledge").toURL(), JSONObject(), token)
    suspend fun register(token: String, installation: String) = request(backend.resolve("/api/v1/notifications/register").toURL(), JSONObject().put("token", installation), token)
    suspend fun schedule(token: String, spec: JSONObject) = request(backend.resolve("/api/v1/schedules").toURL(), spec, token)
    suspend fun cancel(token: String, id: String) = request(backend.resolve("/api/v1/schedules/${Uri.encode(id)}").toURL(), token = token, method = "DELETE")
    suspend fun status(token: String, id: String) =
        JSONObject(request(backend.resolve("/api/v1/devices/${Uri.encode(id)}/status").toURL(), token = token))

    suspend fun close(token: String, id: String, key: String) =
        JSONObject(request(backend.resolve("/api/v1/valves/${Uri.encode(id)}/close").toURL(), JSONObject(), token, key))

    private suspend fun array(path: String, token: String): List<JSONObject> {
        val items = JSONArray(request(backend.resolve(path).toURL(), token = token))
        return List(items.length()) { items.getJSONObject(it) }
    }

    private suspend fun request(url: URL, body: JSONObject? = null, token: String? = null, key: String? = null, method: String = "GET"): String =
        withContext(Dispatchers.IO) {
            val connection = url.openConnection() as HttpsURLConnection
            try {
                connection.requestMethod = method
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 8000
                connection.readTimeout = 10000
                connection.useCaches = false
                connection.setRequestProperty("Accept", "application/json")
                token?.let { connection.setRequestProperty("Authorization", "Bearer $it") }
                key?.let { connection.setRequestProperty("Idempotency-Key", it) }
                if (body != null) {
                    connection.requestMethod = "POST"
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/json")
                    connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                }
                val status = connection.responseCode
                if (status !in 200..299) throw ApiFailure(status)
                connection.inputStream.bufferedReader().use { it.readText() }
            } finally {
                connection.disconnect()
            }
        }
}
