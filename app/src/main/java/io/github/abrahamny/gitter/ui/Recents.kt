package io.github.abrahamny.gitter.ui

import androidx.compose.foundation.clickable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import java.io.File

@Composable
fun Recents(onOpen: (String) -> Unit) {
    val context = LocalContext.current
    Text("Recent repositories", style = MaterialTheme.typography.titleMedium)
    if (Prefs.recents.isEmpty()) Text("Repositories you open appear here.")
    Prefs.recents.forEach { repo ->
        // Absolute paths are folders elsewhere on the device; plain names are private workspaces.
        val folder = if (repo.startsWith("/")) File(repo) else File(File(context.filesDir, "workspaces"), repo)
        val exists = File(folder, ".git").exists()
        ListItem(
            modifier = Modifier.clickable(enabled = exists) { onOpen(repo) },
            leadingContent = { FolderIcon(repo = true) },
            headlineContent = { Text(folder.name) },
            supportingContent = {
                Text(if (!exists) "Missing or not accessible"
                    else if (repo.startsWith("/")) folder.path else "Private workspace")
            },
            trailingContent = { TextButton(onClick = { Prefs.forgetRecent(repo) }) { Text("✕") } },
        )
    }
}
