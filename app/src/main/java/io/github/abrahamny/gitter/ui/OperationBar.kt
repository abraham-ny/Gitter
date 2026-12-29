package io.github.abrahamny.gitter.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun OperationBar() {
    val current by Operations.task.collectAsState()
    val task = current ?: return
    Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.padding(8.dp)) {
            Text(if (!task.finished) "${task.title}: ${task.detail}"
                else task.error?.let { "${task.title} failed: $it" } ?: "${task.title} finished.")
            if (!task.finished) {
                val fraction = task.fraction
                if (fraction == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                else LinearProgressIndicator({ fraction }, Modifier.fillMaxWidth())
            }
            TextButton(onClick = { if (task.finished) Operations.dismiss() else Operations.cancel() }) {
                Text(if (task.finished) "Dismiss" else "Cancel")
            }
        }
    }
}
