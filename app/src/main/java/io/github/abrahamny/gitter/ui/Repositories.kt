package io.github.abrahamny.gitter.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

@Composable
fun Repositories(onOpen: (String) -> Unit, model: RepositoriesViewModel = viewModel()) {
    val task by Operations.task.collectAsState()
    LaunchedEffect(task?.finished) { model.reload() }
    val state by model.state.collectAsStateWithLifecycle()
    var name by rememberSaveable { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Gitter workspaces", style = MaterialTheme.typography.titleMedium)
        val context = LocalContext.current
        var public by rememberSaveable { mutableStateOf(Prefs.publicDefault) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(public, { public = it })
            Text("  Save new repositories in the public Gitter folder")
        }
        val allowed = !public || hasFileAccess(context)
        Text(if (!public) "Private to Gitter: other apps can't open these, and uninstalling deletes them."
            else if (allowed) "Saved in internal storage under Gitter, where your editors can open them."
            else "Allow file access on the Files tab first.", style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(),
            label = { Text("Repository name") }, singleLine = true)
        Button(onClick = { model.create(name, public); name = "" }, enabled = name.isNotBlank() && allowed) {
            Text("Create repository")
        }
        var url by rememberSaveable { mutableStateOf("") }
        var account by rememberSaveable { mutableStateOf<String?>(null) }
        Text("Clone over HTTPS or SSH", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(url, { url = it }, Modifier.fillMaxWidth(), label = { Text("Repository URL") })
        if (url.startsWith("https://")) AccountPicker(url) { account = it }
        Button(onClick = { model.clone(url, name.ifBlank { url.trimEnd('/').substringAfterLast('/')
            .removeSuffix(".git") }, account, public) }, enabled = url.isNotBlank() && allowed && task?.finished != false) { Text("Clone") }
        state.hostPrompt?.let { (host, hex) -> HostPrompt(host, hex) { model.dismissPrompt() } }
        OperationBar()
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        state.repos.forEach { repo ->
            val changes = if (repo.changes.isEmpty()) "Clean" else "${repo.changes.size} changed"
            ListItem(modifier = Modifier.clickable { onOpen(repo.name) }, headlineContent = { Text(repo.name.substringAfterLast('/')) },
                supportingContent = { Text("${repo.branch}, $changes" + if (repo.name.startsWith("/")) ", public" else "") })
        }
    }
}
