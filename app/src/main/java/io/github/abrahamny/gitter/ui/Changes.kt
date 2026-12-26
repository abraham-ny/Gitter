package io.github.abrahamny.gitter.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

@Composable
fun Changes(model: RepoViewModel) {
    var doomed by remember { mutableStateOf<String?>(null) }
    val changes = model.status?.changes.orEmpty()
    val chosen = changes.count { it.path !in model.excluded }
    Column {
        if (changes.isEmpty()) Text("Working tree is clean.")
        else Text("$chosen of ${changes.size} selected for the commit")
        changes.forEach { change ->
            ListItem(
                modifier = Modifier.clickable { model.showDiff(file = change.path) },
                leadingContent = {
                    Checkbox(change.path !in model.excluded, { on ->
                        model.excluded = if (on) model.excluded - change.path else model.excluded + change.path
                    })
                },
                headlineContent = { Text(change.path) },
                supportingContent = { Text(describe(change.flags)) },
                trailingContent = { TextButton(onClick = { doomed = change.path }, enabled = !model.busy) { Text("Discard") } },
            )
        }
        Field("Commit message", model.message) { model.message = it }
        Field("Author name", model.author) { model.author = it }
        Field("Author email", model.email) { model.email = it }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(model.amend, { model.amend = it }, enabled = model.history.isNotEmpty())
            Text("Amend last commit")
        }
        if (model.amend) Text("This rewrites the last commit. If it was already pushed, the next push will be rejected.",
            color = MaterialTheme.colorScheme.error)
        Button(onClick = model::commit, enabled = !model.busy && (chosen > 0 || model.amend) &&
            listOf(model.message, model.author, model.email).none { it.isBlank() }) {
            Text(if (model.amend) "Amend commit" else "Commit selected")
        }
    }
    doomed?.let { file ->
        Confirm("Discard changes to $file?", "The changes are lost for good. A new file is deleted.",
            { doomed = null }) { model.discard(file) }
    }
}
