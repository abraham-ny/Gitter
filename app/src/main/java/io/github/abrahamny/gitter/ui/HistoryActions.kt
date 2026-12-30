package io.github.abrahamny.gitter.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import io.github.abrahamny.gitter.core.git.HistoryOp

@Composable
fun CommitActions(model: RepoViewModel) {
    var menu by remember { mutableStateOf(false) }
    var ask by remember { mutableStateOf<HistoryOp?>(null) }
    val id = model.selected
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        TextButton(onClick = { model.showDiff(commit = "HEAD..$id") }, enabled = !model.busy) { Text("Compare") }
        TextButton(onClick = { model.planRebase(id) }, enabled = !model.busy) { Text("Edit from here") }
        TextButton(onClick = { ask = HistoryOp.CHERRY_PICK }, enabled = !model.busy) { Text("Cherry-pick") }
        TextButton(onClick = { ask = HistoryOp.REVERT }, enabled = !model.busy) { Text("Revert") }
        Box {
            TextButton(onClick = { menu = true }, enabled = !model.busy) { Text("Reset to here ▾") }
            DropdownMenu(menu, { menu = false }) {
                listOf(HistoryOp.RESET_SOFT to "Soft: keep changes staged", HistoryOp.RESET_MIXED to "Mixed: keep changes",
                    HistoryOp.RESET_HARD to "Hard: discard changes").forEach { (op, label) ->
                    DropdownMenuItem({ Text(label) }, { menu = false; ask = op })
                }
            }
        }
    }
    ask?.let { op ->
        val detail = when (op) {
            HistoryOp.REVERT -> "Adds a new commit that undoes this one."
            HistoryOp.CHERRY_PICK -> "Copies this commit onto the current branch."
            HistoryOp.RESET_HARD -> "Uncommitted changes and later commits on this branch will be lost."
            else -> "Later commits leave this branch. Your files stay as they are."
        }
        Confirm(when (op) {
            HistoryOp.REVERT -> "Revert commit?"
            HistoryOp.CHERRY_PICK -> "Cherry-pick commit?"
            else -> "Reset branch?"
        }, detail, { ask = null }) {
            model.history(op, id)
        }
    }
}

@Composable
fun Stashes(model: RepoViewModel) {
    var doomed by remember { mutableStateOf<Int?>(null) }
    Column {
        Button(onClick = { model.history(HistoryOp.STASH) }, enabled = !model.busy &&
            model.status?.changes.orEmpty().isNotEmpty() && model.author.isNotBlank() && model.email.isNotBlank()) {
            Text("Stash all changes")
        }
        if (model.author.isBlank() || model.email.isBlank()) Text("Set your name and email in Settings first.")
        model.stashes.forEachIndexed { i, message ->
            ListItem(headlineContent = { Text(message) }, trailingContent = {
                Row {
                    TextButton(onClick = { model.history(HistoryOp.POP, "$i") }, enabled = !model.busy) { Text("Pop") }
                    TextButton(onClick = { doomed = i }, enabled = !model.busy) { Text("Drop") }
                }
            })
        }
    }
    doomed?.let { i ->
        Confirm("Drop this stash?", "Its changes are lost for good.", { doomed = null }) {
            model.history(HistoryOp.DROP, "$i")
        }
    }
}

/** A diff whose hunks can be left out of the next commit. */
@Composable
fun ColumnScope.Hunks(model: RepoViewModel, file: String, diff: String) {
    val hunks = remember(diff) { diff.split(Regex("(?m)^(?=@@)")).drop(1) }
    val off = model.partial[file]?.takeIf { it.first == diff }?.second.orEmpty()
    Text("Untick hunks to leave them out of the next commit.", style = MaterialTheme.typography.bodySmall)
    LazyColumn(Modifier.weight(1f)) {
        items(hunks.size) { i ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(i !in off, { on ->
                    val next = if (on) off - i else off + i
                    model.partial = model.partial + (file to (diff to next))
                    model.excluded = if (next.size == hunks.size) model.excluded + file else model.excluded - file
                })
                Text("Hunk ${i + 1} of ${hunks.size}")
            }
            Text(hunks[i].trimEnd(), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
        }
    }
}
