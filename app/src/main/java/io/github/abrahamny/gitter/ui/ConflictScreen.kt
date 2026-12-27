package io.github.abrahamny.gitter.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.abrahamny.gitter.core.git.Part
import io.github.abrahamny.gitter.core.git.ResolveOp
import io.github.abrahamny.gitter.core.git.Side

@Composable
fun MergeScreen(model: RepoViewModel) {
    val open = model.conflict
    if (open != null) {
        ConflictFile(model, open.first, open.second)
        return
    }
    var message by remember { mutableStateOf("Merge branch") }
    var aborting by remember { mutableStateOf(false) }
    val files = model.status?.changes.orEmpty().filter { it.flags and 32768 != 0 }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Text("Merge in progress", style = MaterialTheme.typography.titleMedium)
        Text(if (files.isEmpty()) "All conflicts are resolved." else "${files.size} files still have conflicts.")
        files.forEach {
            ListItem(modifier = Modifier.clickable { model.openConflict(it.path) },
                headlineContent = { Text(it.path) }, supportingContent = { Text("Tap to resolve") })
        }
        Field("Merge commit message", message) { message = it }
        if (model.author.isBlank() || model.email.isBlank()) Text("Set your name and email in Settings to finish.")
        Button(onClick = { model.finishMerge(message) }, enabled = !model.busy && files.isEmpty() &&
            listOf(message, model.author, model.email).none { it.isBlank() }) { Text("Finish merge") }
        TextButton(onClick = { aborting = true }, enabled = !model.busy) { Text("Abort merge") }
    }
    if (aborting) Confirm("Abort the merge?", "Your resolutions and any uncommitted changes are discarded.",
        { aborting = false }) { model.abortMerge() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConflictFile(model: RepoViewModel, file: String, parts: List<Part>?) {
    val conflicts = parts.orEmpty().filter { it.theirs != null }
    val choices = remember(file, parts) { mutableStateListOf<Side?>().apply { repeat(conflicts.size) { add(null) } } }
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(file, style = MaterialTheme.typography.titleMedium)
        Text("Ours is the current branch. Theirs is the branch being merged in.")
        Row {
            TextButton(onClick = { model.keep(file, ResolveOp.OURS) }, enabled = !model.busy) { Text("Keep our file") }
            TextButton(onClick = { model.keep(file, ResolveOp.THEIRS) }, enabled = !model.busy) { Text("Keep their file") }
        }
        if (conflicts.isEmpty()) Text("No text conflicts to show (binary, deleted or renamed file). Pick a whole version.")
        conflicts.forEachIndexed { i, part ->
            Text("Conflict ${i + 1} of ${conflicts.size}", style = MaterialTheme.typography.titleSmall)
            Snippet("Ours", part.ours)
            Snippet("Theirs", part.theirs.orEmpty())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Side.entries.forEach { side ->
                    FilterChip(choices.getOrNull(i) == side, { choices[i] = side },
                        label = { Text(side.name.lowercase().replaceFirstChar { it.uppercase() }) })
                }
            }
        }
        if (parts != null && conflicts.isNotEmpty()) Button(
            onClick = { model.saveResolution(file, parts, choices.filterNotNull()) },
            enabled = !model.busy && choices.size == conflicts.size && choices.none { it == null },
        ) { Text("Save resolution") }
    }
}

@Composable
private fun Snippet(label: String, code: String) = Surface(color = MaterialTheme.colorScheme.surfaceVariant) {
    Column(Modifier.fillMaxWidth().padding(8.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Text(code.trimEnd().ifEmpty { "(nothing)" }, Modifier.horizontalScroll(rememberScrollState()),
            fontFamily = FontFamily.Monospace, softWrap = false)
    }
}
