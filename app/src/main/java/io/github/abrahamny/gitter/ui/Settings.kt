package io.github.abrahamny.gitter.ui

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext

@Composable
fun Settings() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("author", Context.MODE_PRIVATE) }
    val store = remember { AccountStore(context) }
    var name by rememberSaveable { mutableStateOf(prefs.getString("name", "") ?: "") }
    var email by rememberSaveable { mutableStateOf(prefs.getString("email", "") ?: "") }
    var accounts by remember { mutableStateOf(store.all()) }
    var default by remember { mutableStateOf(store.default) }
    var adding by remember { mutableStateOf(false) }
    Column {
        Text("Commit author", style = MaterialTheme.typography.titleMedium)
        Field("Name", name) { name = it; prefs.edit().putString("name", it).apply() }
        Field("Email", email) { email = it; prefs.edit().putString("email", it).apply() }
        Text("Credentials", style = MaterialTheme.typography.titleMedium)
        Text("Encrypted on this device. The default is used when a project has no choice of its own.")
        accounts.forEach { account ->
            ListItem(
                leadingContent = { RadioButton(default == account.name, { store.default = account.name; default = account.name }) },
                headlineContent = { Text(account.label) },
                supportingContent = { Text(account.host) },
                trailingContent = { TextButton(onClick = { store.remove(account.name); accounts = store.all() }) { Text("Remove") } },
            )
        }
        Button(onClick = { adding = true }) { Text("Add credential") }
        SshSettings()
        AppSettings()
    }
    if (adding) NewAccount("", { adding = false }) { accounts = store.all() }
}
