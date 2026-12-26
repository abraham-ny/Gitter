package io.github.abrahamny.gitter.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.*
import androidx.compose.runtime.*
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Returns an error message, or null on success. Never overwrites. */
fun move(from: File, to: File): String? = when {
    to.exists() -> "${to.name} already exists there."
    to.path.startsWith(from.path + File.separator) -> "A folder can't be moved into itself."
    !from.renameTo(to) -> "Couldn't move ${from.name}."
    else -> null
}

@Composable
fun FileMenu(file: File, onMove: () -> Unit, onDone: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf(file.name) }
    val scope = rememberCoroutineScope()
    Box {
        TextButton(onClick = { open = true }) { Text("⋮") }
        DropdownMenu(open, { open = false }) {
            DropdownMenuItem(text = { Text("Rename") }, onClick = { open = false; renaming = true })
            DropdownMenuItem(text = { Text("Move") }, onClick = { open = false; onMove() })
            DropdownMenuItem(text = { Text("Delete") }, onClick = { open = false; deleting = true })
        }
    }
    if (renaming) AlertDialog(
        onDismissRequest = { renaming = false },
        title = { Text("Rename") },
        text = { OutlinedTextField(name, { name = it }, singleLine = true) },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && '/' !in name && name != "." && name != "..", onClick = {
                renaming = false
                onDone(move(file, File(file.parentFile, name)))
            }) { Text("Rename") }
        },
        dismissButton = { TextButton(onClick = { renaming = false }) { Text("Cancel") } },
    )
    if (deleting) Confirm("Delete ${file.name}?",
        "This permanently deletes it and everything inside, including any Git history.", { deleting = false }) {
        scope.launch {
            val ok = withContext(Dispatchers.IO) { file.deleteRecursively() }
            onDone(if (ok) null else "Some items couldn't be deleted.")
        }
    }
}
