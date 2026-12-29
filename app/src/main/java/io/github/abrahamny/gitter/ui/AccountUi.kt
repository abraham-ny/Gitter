package io.github.abrahamny.gitter.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import io.github.abrahamny.gitter.core.git.Credentials

@Composable
fun NewAccount(server: String, onDismiss: () -> Unit, onSaved: (String) -> Unit) {
    val context = LocalContext.current
    val store = remember { AccountStore(context) }
    var name by remember { mutableStateOf("") }
    var host by remember { mutableStateOf(server) }
    var user by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New credential") },
        text = {
            Column {
                Field("Name, for example Work", name) { name = it }
                Field("Server, for example github.com", host) { host = it }
                Field("Username", user) { user = it }
                OutlinedTextField(token, { token = it }, label = { Text("Access token or password") },
                    singleLine = true, visualTransformation = PasswordVisualTransformation())
                if (store.all().any { it.name == name.trim() }) Text("This replaces the credential with that name.")
            }
        },
        confirmButton = {
            TextButton(enabled = listOf(name, host, token).none { it.isBlank() }, onClick = {
                runCatching { store.save(name, host, Credentials(user.trim(), token.trim())) }
                    .onSuccess { onSaved(name.trim()) }
                onDismiss()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Lists the credentials that belong to the URL's server. [repo] remembers the choice per project. */
@Composable
fun AccountPicker(url: String, repo: String = "", onPick: (String) -> Unit = {}) {
    val context = LocalContext.current
    val store = remember { AccountStore(context) }
    var open by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var version by remember { mutableIntStateOf(0) }
    var chosen by remember(url, repo, version) { mutableStateOf(store.pick(url, repo)) }
    Box {
        OutlinedButton(onClick = { open = true }) { Text((chosen?.label ?: "No credential") + " ▾") }
        DropdownMenu(open, { open = false }) {
            store.all().filter { it.host == hostOf(url) }.forEach { account ->
                DropdownMenuItem({ Text(account.label) }, {
                    open = false
                    chosen = account
                    if (repo.isNotEmpty()) store.choose(repo, account.name)
                    onPick(account.name)
                })
            }
            DropdownMenuItem({ Text("New credential…") }, { open = false; adding = true })
        }
    }
    if (adding) NewAccount(hostOf(url), { adding = false }) {
        if (repo.isNotEmpty()) store.choose(repo, it)
        onPick(it)
        version++
    }
}
