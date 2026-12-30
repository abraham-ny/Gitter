package io.github.abrahamny.gitter.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.abrahamny.gitter.core.git.Patch

@Composable
fun ColumnScope.PatchReview(model: RepoViewModel, patch: Patch) {
    if (model.series.isNotEmpty()) {
        Text("${model.series.size} commits in this file", style = MaterialTheme.typography.titleMedium)
        model.series.forEach { Text("• ${it.message.lineSequence().first()} (${it.author})") }
        Row {
            Button(onClick = model::applySeries, enabled = !model.busy) { Text("Apply all") }
            TextButton(onClick = { model.patch = null }) { Text("Cancel") }
        }
        DiffView(model.series.joinToString("\n") { it.text })
        return
    }
    Text("This patch applies cleanly.", style = MaterialTheme.typography.titleMedium)
    model.applied?.let {
        Text("Commit $it already makes this change. Applying it again could duplicate lines.",
            color = MaterialTheme.colorScheme.error)
    }
    if (patch.date.isNotEmpty()) Text(patch.date, style = MaterialTheme.typography.bodySmall)
    Field("Author name", model.patchAuthor) { model.patchAuthor = it }
    Field("Author email", model.patchEmail) { model.patchEmail = it }
    OutlinedTextField(model.patchMessage, { model.patchMessage = it }, Modifier.fillMaxWidth(),
        label = { Text("Commit message") }, maxLines = 3)
    Row {
        Button(onClick = { model.applyPatch(true) }, enabled = !model.busy &&
            listOf(model.patchAuthor, model.patchEmail, model.patchMessage).none { it.isBlank() }) { Text("Commit") }
        TextButton(onClick = { model.applyPatch(false) }, enabled = !model.busy) { Text("Files only") }
        TextButton(onClick = { model.patch = null }) { Text("Cancel") }
    }
    TextButton(onClick = model::reversePatch, enabled = !model.busy) { Text("Reverse this patch") }
    DiffView(patch.text)
}
