package io.github.abrahamny.gitter.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.abrahamny.gitter.core.git.Patch

@Composable
fun ColumnScope.PatchReview(model: RepoViewModel, patch: Patch) {
    Text("This patch applies cleanly.", style = MaterialTheme.typography.titleMedium)
    Text("Check History first: an already applied patch can sometimes apply twice.",
        style = MaterialTheme.typography.bodySmall)
    if (patch.date.isNotEmpty()) Text(patch.date, style = MaterialTheme.typography.bodySmall)
    Field("Author name", model.patchAuthor) { model.patchAuthor = it }
    Field("Author email", model.patchEmail) { model.patchEmail = it }
    Field("Commit message", model.patchMessage) { model.patchMessage = it }
    Row {
        Button(onClick = { model.applyPatch(true) }, enabled = !model.busy &&
            listOf(model.patchAuthor, model.patchEmail, model.patchMessage).none { it.isBlank() }) { Text("Commit") }
        TextButton(onClick = { model.applyPatch(false) }, enabled = !model.busy) { Text("Files only") }
        TextButton(onClick = { model.patch = null }) { Text("Cancel") }
    }
    CodeView(patch.text)
}
