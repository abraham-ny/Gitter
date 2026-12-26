package io.github.abrahamny.gitter.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.abrahamny.gitter.core.git.Branch
import io.github.abrahamny.gitter.core.git.BranchOp

private data class Ask(val op: BranchOp, val target: String)

@Composable
fun BranchMenu(model: RepoViewModel, enabled: Boolean) {
    var open by remember { mutableStateOf(false) }
    var ask by remember { mutableStateOf<Ask?>(null) }
    fun choose(op: BranchOp, target: String) { open = false; ask = Ask(op, target) }
    Box {
        TextButton(onClick = { open = true }, enabled = enabled && !model.busy) {
            Text((model.status?.branch ?: "Branch") + " ▾")
        }
        DropdownMenu(open, { open = false }) {
            Column(Modifier.width(260.dp).heightIn(max = 240.dp).verticalScroll(rememberScrollState())) {
                model.branches.forEach { branch ->
                    BranchItem(branch,
                        onSwitch = {
                            if (branch.remote) choose(BranchOp.TRACK, branch.name)
                            else { open = false; model.branch(BranchOp.SWITCH, branch.name) }
                        },
                        onAction = { choose(it, branch.name) })
                }
            }
            HorizontalDivider()
            // Outside the scrolling column, so it stays put. A branch needs a commit to start from.
            DropdownMenuItem(text = { Text("+ New branch") }, enabled = model.history.isNotEmpty(),
                onClick = { choose(BranchOp.CREATE, "") })
        }
    }
    ask?.let { BranchDialog(it, model) { ask = null } }
}

@Composable
private fun BranchItem(branch: Branch, onSwitch: () -> Unit, onAction: (BranchOp) -> Unit) {
    var more by remember { mutableStateOf(false) }
    DropdownMenuItem(
        text = { Text((if (branch.current) "✓ " else "") + branch.name) },
        onClick = { if (!branch.current) onSwitch() },
        trailingIcon = {
            Box {
                TextButton(onClick = { more = true }) { Text("⋮") }
                DropdownMenu(more, { more = false }) {
                    @Composable fun Item(label: String, action: () -> Unit) {
                        DropdownMenuItem(text = { Text(label) }, onClick = { more = false; action() })
                    }
                    if (!branch.current) {
                        Item(if (branch.remote) "Check out" else "Switch", onSwitch)
                        Item("Merge into current") { onAction(BranchOp.MERGE) }
                    }
                    if (!branch.remote) Item("Rename") { onAction(BranchOp.RENAME) }
                    if (!branch.remote && !branch.current) Item("Delete") { onAction(BranchOp.DELETE) }
                }
            }
        },
    )
}

@Composable
private fun BranchDialog(ask: Ask, model: RepoViewModel, close: () -> Unit) {
    var text by remember {
        mutableStateOf(if (ask.op == BranchOp.TRACK) ask.target.substringAfter('/') else ask.target)
    }
    val needsName = ask.op in listOf(BranchOp.CREATE, BranchOp.RENAME, BranchOp.TRACK)
    val (title, detail) = when (ask.op) {
        BranchOp.CREATE -> "New branch" to "Starts from the current commit and switches to it."
        BranchOp.RENAME -> "Rename ${ask.target}" to "Only the local branch is renamed."
        BranchOp.TRACK -> "Check out ${ask.target}" to "Creates a local branch that tracks it."
        BranchOp.DELETE -> "Delete ${ask.target}?" to "Commits that exist only on this branch will be lost."
        else -> "Merge ${ask.target}?" to "Merges into the current branch. Uses your author details from the Changes tab."
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(title) },
        text = {
            Column {
                Text(detail)
                if (needsName) OutlinedTextField(text, { text = it }, label = { Text("Branch name") }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(enabled = !needsName || text.isNotBlank(), onClick = {
                if (ask.op == BranchOp.CREATE) model.branch(ask.op, text)
                else model.branch(ask.op, ask.target, if (needsName) text else "")
                close()
            }) { Text("Confirm") }
        },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
    )
}

@Composable
fun DiffView(patch: String, highlight: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    val lines = remember(patch) { patch.lines() }
    if (patch.isEmpty()) Text(if (highlight) "No text differences." else "Empty file.")
    LazyColumn(Modifier.fillMaxSize().horizontalScroll(rememberScrollState())) {
        items(lines.take(3000)) {
            val color = when {
                !highlight -> colors.onSurface
                it.startsWith("+") -> colors.tertiary
                it.startsWith("-") -> colors.error
                it.startsWith("@@") -> colors.primary
                else -> colors.onSurface
            }
            Text(it, color = color, fontFamily = FontFamily.Monospace, softWrap = false)
        }
        if (lines.size > 3000) item { Text("Cut off after 3000 lines.") }
    }
}

@Composable
fun CodeView(text: String) = DiffView(text, highlight = false)
