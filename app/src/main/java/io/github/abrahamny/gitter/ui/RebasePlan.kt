package io.github.abrahamny.gitter.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier

@Composable
fun ColumnScope.RebasePlan(model: RepoViewModel, steps: List<Step>) {
    var confirm by remember { mutableStateOf(false) }
    Text("Interactive rebase, oldest first", style = MaterialTheme.typography.titleMedium)
    Text("Tap the action to cycle Pick, Squash (into the one above) and Drop. ↑ moves a commit earlier.")
    LazyColumn(Modifier.weight(1f)) {
        items(steps.size) { i ->
            val step = steps[i]
            ListItem(
                headlineContent = { Text(step.commit.summary) },
                supportingContent = { Text(step.commit.id.take(7)) },
                leadingContent = {
                    TextButton(onClick = {
                        val next = when (step.action) { "Pick" -> "Squash"; "Squash" -> "Drop"; else -> "Pick" }
                        model.plan = steps.toMutableList().also { it[i] = step.copy(action = next) }
                    }) { Text(step.action) }
                },
                trailingContent = {
                    TextButton(enabled = i > 0, onClick = {
                        // The base stays fixed, so only the order of the list changes.
                        model.plan = steps.toMutableList().also { it[i] = steps[i - 1]; it[i - 1] = step }
                    }) { Text("↑") }
                },
            )
        }
    }
    Row {
        Button(onClick = { confirm = true }, enabled = !model.busy) { Text("Rewrite history") }
        TextButton(onClick = { model.plan = null }) { Text("Cancel") }
    }
    if (confirm) Confirm("Rewrite history?", "These commits are replaced. If they were pushed, the next push will be rejected.",
        { confirm = false }) { model.applyPlan() }
}
