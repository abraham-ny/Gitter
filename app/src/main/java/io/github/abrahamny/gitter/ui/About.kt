package io.github.abrahamny.gitter.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.io.File

/** The web page for a remote URL (https or SSH style), without any user info. */
fun webUrl(remote: String): String? {
    val match = Regex("^(?:(?:https?|ssh|git)://(?:[^/@]*@)?([^/:]+)(?::\\d+)?/|[^/@:]+@([^/:]+):)(.+?)(?:\\.git)?/?$")
        .find(remote.trim()) ?: return null
    val (host, scpHost, path) = match.destructured
    return "https://${host.ifEmpty { scpHost }}/$path"
}

@Composable
fun AboutRepository(model: RepoViewModel, repo: String, onClose: () -> Unit) {
    val context = LocalContext.current
    val folder = if (repo.startsWith("/")) File(repo) else File(File(context.filesDir, "workspaces"), repo)
    val remote = model.remotes.firstOrNull { it.name == "origin" } ?: model.remotes.firstOrNull()
    val web = remote?.let { webUrl(it.url) }
    val count = model.history.size
    val rows = listOfNotNull(
        "Location" to folder.path + if (repo.startsWith("/")) "" else "\n(private to Gitter)",
        "Branch" to (model.status?.branch ?: "Unknown"),
        "Commits" to if (count >= 200) "200 or more" else "$count",
        model.history.firstOrNull()?.let { "Latest commit" to "${it.summary}\n${it.author}, ${formatTime(it.time)}" },
        "Changed files" to "${model.status?.changes?.size ?: 0}",
        "Branches and tags" to "${model.branches.size} branches, ${model.tags.size} tags",
        "Remotes" to model.remotes.joinToString("\n") { "${it.name}: ${it.url}" }.ifEmpty { "None" },
    )
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(folder.name) },
        text = {
            SelectionContainer {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    rows.forEach { (label, value) ->
                        Column {
                            Text(label, style = MaterialTheme.typography.labelMedium)
                            Text(value)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } },
        dismissButton = {
            if (web != null) TextButton(onClick = {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(web))) }
            }) { Text("Open in browser") }
        },
    )
}
