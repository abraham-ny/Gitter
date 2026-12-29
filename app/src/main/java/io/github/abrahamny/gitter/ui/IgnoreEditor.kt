package io.github.abrahamny.gitter.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun ColumnScope.IgnoreEditor(model: RepoViewModel, file: String) {
    var text by remember(file) { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    LaunchedEffect(file, model.busy) {
        if (!model.busy) text = runCatching { model.readIgnore(file) }.getOrNull()
    }
    val current = text
    if (current == null) {
        Text("Loading $file…")
        return
    }
    val lines = current.lines()
    fun save(next: String) { text = next; model.saveIgnore(file, next) }
    Text(file, style = MaterialTheme.typography.titleMedium)
    Text("Ignoring has no effect on files Git already tracks.", style = MaterialTheme.typography.bodySmall)
    Row {
        Button(onClick = { adding = true }, enabled = !model.busy) { Text("Add") }
        if (model.status?.changes.orEmpty().any { it.path == file })
            TextButton(onClick = { model.openFile(file) }) { Text("View changes") }
    }
    val entries = lines.indices.filter { lines[it].isNotBlank() && !lines[it].startsWith("#") }
    LazyColumn(Modifier.weight(1f)) {
        items(entries) { i ->
            val entry = lines[i]
            ListItem(
                leadingContent = {
                    if (entry.endsWith("/")) FolderIcon(repo = false) else FileIcon(entry.substringAfterLast('/'))
                },
                headlineContent = { Text(entry) },
                trailingContent = {
                    TextButton(enabled = !model.busy, onClick = {
                        save(lines.filterIndexed { n, _ -> n != i }.joinToString("\n"))
                    }) { Text("✕") }
                },
            )
        }
    }
    if (adding) AddEntry(model.files, { adding = false }) { entry ->
        val head = if (current.isEmpty() || current.endsWith("\n")) current else current + "\n"
        save(head + entry + "\n")
    }
}

@Composable
private fun AddEntry(files: List<String>, onDismiss: () -> Unit, onAdd: (String) -> Unit) {
    var entry by remember { mutableStateOf("") }
    var browsing by remember { mutableStateOf(false) }
    var folder by remember { mutableStateOf("") }
    // Picked names are literal, so glob characters have to be escaped.
    fun pick(path: String) { entry = "/" + path.replace(Regex("[\\[*?]"), "\\\\$0"); browsing = false }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ignore") },
        text = {
            if (!browsing) Column {
                Field("Name or pattern, for example *.log", entry) { entry = it }
                TextButton(onClick = { browsing = true }) { Text("Browse project") }
            } else {
                val prefix = if (folder.isEmpty()) "" else "$folder/"
                val here = files.filter { it.startsWith(prefix) }
                    .map { val rest = it.removePrefix(prefix); rest.substringBefore('/') to ('/' in rest) }
                    .distinct().sortedBy { !it.second }
                Column {
                    if (folder.isNotEmpty()) Row {
                        TextButton(onClick = { folder = folder.substringBeforeLast('/', "") }) { Text("Up") }
                        TextButton(onClick = { pick(prefix) }) { Text("Ignore this folder") }
                    }
                    LazyColumn(Modifier.heightIn(max = 320.dp)) {
                        items(here) { (name, isFolder) ->
                            ListItem(
                                modifier = Modifier.clickable { if (isFolder) folder = prefix + name else pick(prefix + name) },
                                leadingContent = { if (isFolder) FolderIcon(repo = false) else FileIcon(name) },
                                headlineContent = { Text(name) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = entry.isNotBlank() && !browsing, onClick = { onAdd(entry.trim()); onDismiss() }) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
