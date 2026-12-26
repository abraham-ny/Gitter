package io.github.abrahamny.gitter.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

@Composable
fun Repositories(onOpen: (String) -> Unit, model: RepositoriesViewModel = viewModel()) {
    LaunchedEffect(Unit) { model.reload() }
    val state by model.state.collectAsStateWithLifecycle()
    var name by rememberSaveable { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Gitter workspaces", style = MaterialTheme.typography.titleMedium)
        Text("Stored inside the app. Uninstalling Gitter deletes them.",
            style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(),
            label = { Text("Repository name") }, singleLine = true)
        Button(onClick = { model.create(name); name = "" }, enabled = name.isNotBlank()) {
            Text("Create repository")
        }
        var url by rememberSaveable { mutableStateOf("") }
        var user by rememberSaveable { mutableStateOf("") }
        var token by remember { mutableStateOf("") }
        Text("Clone over HTTPS", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(url, { url = it }, Modifier.fillMaxWidth(), label = { Text("Repository URL") })
        var save by rememberSaveable { mutableStateOf(false) }
        Login(user, { user = it }, token, { token = it }, save, { save = it })
        Button(onClick = { model.clone(url, name.ifBlank { url.trimEnd('/').substringAfterLast('/')
            .removeSuffix(".git") }, user, token, save) }, enabled = url.isNotBlank() && !state.busy) { Text("Clone") }
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        state.repos.forEach { repo ->
            val changes = if (repo.changes.isEmpty()) "Clean" else "${repo.changes.size} changed"
            ListItem(modifier = Modifier.clickable { onOpen(repo.name) }, headlineContent = { Text(repo.name) },
                supportingContent = { Text("${repo.branch}, $changes") })
        }
    }
}

/** The token stays in memory only and is never written to disk. */
@Composable
fun Login(user: String, onUser: (String) -> Unit, token: String, onToken: (String) -> Unit,
    save: Boolean, onSave: (Boolean) -> Unit) {
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Checkbox(save, onSave)
        Text("Remember for this server. Leave the token empty to use a saved one.")
    }
    OutlinedTextField(user, onUser, Modifier.fillMaxWidth(), label = { Text("Username") }, singleLine = true)
    OutlinedTextField(token, onToken, Modifier.fillMaxWidth(), label = { Text("Access token") },
        singleLine = true, visualTransformation = PasswordVisualTransformation())
}
