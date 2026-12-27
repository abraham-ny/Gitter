package io.github.abrahamny.gitter.ui

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import io.github.abrahamny.gitter.core.git.Credentials

@Composable
fun Settings() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("author", Context.MODE_PRIVATE) }
    val logins = remember { LoginStore(context) }
    var name by rememberSaveable { mutableStateOf(prefs.getString("name", "") ?: "") }
    var email by rememberSaveable { mutableStateOf(prefs.getString("email", "") ?: "") }
    var server by rememberSaveable { mutableStateOf("") }
    var user by rememberSaveable { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var hosts by remember { mutableStateOf(logins.hosts()) }
    var notice by remember { mutableStateOf("") }
    Column {
        Text("Commit author", style = MaterialTheme.typography.titleMedium)
        Field("Name", name) { name = it; prefs.edit().putString("name", it).apply() }
        Field("Email", email) { email = it; prefs.edit().putString("email", it).apply() }
        Text("Server logins", style = MaterialTheme.typography.titleMedium)
        Text("Saved once, encrypted on this device, and used for clone, pull and push.")
        Field("Server, for example github.com", server) { server = it }
        Field("Username", user) { user = it }
        OutlinedTextField(token, { token = it }, label = { Text("Access token or password") },
            singleLine = true, visualTransformation = PasswordVisualTransformation())
        Button(enabled = server.isNotBlank() && token.isNotBlank(), onClick = {
            val url = "https://" + server.trim().removePrefix("https://")
            notice = runCatching { logins.save(url, Credentials(user.trim(), token.trim())); "Login saved." }
                .getOrDefault("Couldn't save the login.")
            token = ""
            hosts = logins.hosts()
        }) { Text("Save login") }
        Text(notice)
        hosts.forEach { host ->
            ListItem(headlineContent = { Text(host) }, trailingContent = {
                TextButton(onClick = { logins.forget("https://$host"); hosts = logins.hosts() }) { Text("Remove") }
            })
        }
    }
}
