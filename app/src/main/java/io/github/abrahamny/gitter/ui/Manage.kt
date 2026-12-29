package io.github.abrahamny.gitter.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import io.github.abrahamny.gitter.core.git.ManageOp

@Composable
fun Confirm(title: String, detail: String, onDismiss: () -> Unit, onConfirm: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = { Text(detail) },
    confirmButton = { TextButton(onClick = { onDismiss(); onConfirm() }) { Text("Confirm") } },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
)

@Composable
fun Tags(model: RepoViewModel) {
    var name by remember { mutableStateOf("") }
    var doomed by remember { mutableStateOf<String?>(null) }
    Column {
        Field("New tag on the current commit", name) { name = it }
        Button(onClick = { model.manage(ManageOp.TAG, name); name = "" },
            enabled = !model.busy && name.isNotBlank()) { Text("Create tag") }
        Text("Pushing uses the origin remote and the login from the Remote tab.")
        model.notice?.let { Text(it) }
        model.tags.forEach { tag ->
            ListItem(headlineContent = { Text(tag) }, trailingContent = {
                Row {
                    TextButton(onClick = { model.pushTag(tag) }, enabled = !model.busy) { Text("Push") }
                    TextButton(onClick = { doomed = tag }) { Text("Delete") }
                }
            })
        }
    }
    doomed?.let { Confirm("Delete tag $it?", "Only the local tag is deleted.", { doomed = null }) {
        model.manage(ManageOp.DELETE_TAG, it) } }
}

@Composable
fun RemoteSettings(model: RepoViewModel) {
    var name by remember { mutableStateOf(if (model.remotes.isEmpty()) "origin" else "") }
    var url by remember { mutableStateOf("") }
    var doomed by remember { mutableStateOf<String?>(null) }
    Column {
        Text("Remotes (pull and push use origin, or your only remote)", style = MaterialTheme.typography.titleMedium)
        model.remotes.forEach { remote ->
            ListItem(headlineContent = { Text(remote.name) }, supportingContent = { Text(remote.url) },
                trailingContent = { TextButton(onClick = { name = remote.name; url = remote.url }) { Text("Edit") } })
        }
        Field("Remote name", name) { name = it }
        Field("Remote URL", url) { url = it }
        val exists = model.remotes.any { it.name == name }
        Row {
            Button(onClick = { model.manage(if (exists) ManageOp.SET_URL else ManageOp.ADD_REMOTE, name, url) },
                enabled = !model.busy && name.isNotBlank() && url.isNotBlank()) {
                Text(if (exists) "Save URL" else "Add remote")
            }
            if (exists) TextButton(onClick = { doomed = name }) { Text("Remove") }
        }
    }
    doomed?.let { Confirm("Remove remote $it?", "Its tracking branches are removed too.", { doomed = null }) {
        model.manage(ManageOp.REMOVE_REMOTE, it) } }
}
