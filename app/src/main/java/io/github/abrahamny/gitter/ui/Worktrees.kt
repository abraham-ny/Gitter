package io.github.abrahamny.gitter.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*

@Composable
fun Worktrees(model: RepoViewModel, onOpen: (String) -> Unit) {
    var branch by remember { mutableStateOf("") }
    var doomed by remember { mutableStateOf<String?>(null) }
    Column {
        Text("A worktree checks out another branch in its own folder, beside this repository.")
        Field("Branch (new or existing)", branch) { branch = it }
        Button(onClick = { model.addWorktree(branch); branch = "" }, enabled = !model.busy && branch.isNotBlank()) {
            Text("Add worktree")
        }
        model.worktrees.forEach { tree ->
            ListItem(headlineContent = { Text(tree.name) }, supportingContent = { Text(tree.path) },
                trailingContent = {
                    Row {
                        TextButton(onClick = { onOpen(tree.path) }) { Text("Open") }
                        TextButton(onClick = { doomed = tree.name }, enabled = !model.busy) { Text("Remove") }
                    }
                })
        }
    }
    doomed?.let { name ->
        Confirm("Remove worktree $name?", "Its folder is deleted. The branch and its commits stay.",
            { doomed = null }) { model.removeWorktree(name) }
    }
}
