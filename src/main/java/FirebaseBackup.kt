package dev.suhaim.splitmate

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.*
import org.json.JSONObject
import java.net.URL
import javax.net.ssl.HttpsURLConnection

// Opt-in only. Supply project identifiers via local Gradle properties.
// Credentials and short-lived tokens never enter Room or SharedPreferences.
object FirebaseBackup {
    private val endpoint get() = BuildConfig.FIREBASE_DATABASE.trimEnd('/')
    private val key get() = BuildConfig.FIREBASE_KEY
    val enabled get() = key.isNotEmpty() && endpoint.isNotEmpty()

    private fun request(url: String, method: String, data: String? = null): String {
        val connection = URL(url).openConnection() as HttpsURLConnection
        return try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 12000
            connection.readTimeout = 20000
            connection.requestMethod = method
            if (data != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type","application/json")
                connection.outputStream.use { it.write(data.toByteArray()) }
            }
            check(connection.responseCode == 200)
            connection.inputStream.bufferedReader().use { it.readText() }
        } finally { connection.disconnect() }
    }

    fun transfer(email: String, password: String, group: Group?): Group? {
        check(enabled)
        val credentials = JSONObject().put("email",email.trim()).put("password",password).put("returnSecureToken",true)
        val auth = JSONObject(request("https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=$key",
            "POST",credentials.toString()))
        val path = endpoint + "/backups/" + auth.getString("localId") + ".json?auth=" + auth.getString("idToken")
        if (group != null) {
            request(path,"PUT",JSONObject().put("snapshot",Exchange.encode(group)).toString())
            return null
        }
        return Exchange.decode(JSONObject(request(path,"GET")).getString("snapshot"))
    }
}

@Composable fun ColumnScope.CloudPanel(group: Group?, onRestore: (Group)->Unit) {
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    fun run(save: Boolean) {
        if (working) return
        working = true
        status = "Connecting…"
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    FirebaseBackup.transfer(email,password,if(save) checkNotNull(group) else null)
                }
                if (result != null) onRestore(result)
                else status = "Backup saved"
            } catch (_: Exception) {
                status = "Check the account, network and database access."
            } finally {
                working = false
                password = ""
            }
        }
    }

    Title("Firebase backup")
    Note("Use your provisioned account. Saving replaces its one private backup with this group's names and activity.")
    Field(email,{email=it},"Email")
    OutlinedTextField(password,{password=it},label={Text("Password")},singleLine=true,visualTransformation=PasswordVisualTransformation())
    val enabled = email.isNotBlank() && password.isNotEmpty() && !working
    Button({run(true)}, enabled=enabled && group!=null){Text("Replace backup")}
    OutlinedButton({run(false)},enabled=enabled){Text("Restore and review")}
    Note(status)
}

